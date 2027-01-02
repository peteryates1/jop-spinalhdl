// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite
import scala.xml.{Elem, Node, XML}

import spinal.core._
import spinal.lib._
import spinal.lib.bus.regif.{AccessType, ClassName}

import hw.periph.{Apb3RegisterBus, CHeader, RegisterMap, SvdGenerator}
import jop.generate.{ConstGenerator, JavaDriver}
import jop.io.{DeviceTypes, JopIoBus, JopIoBusInterface, RegIfDevice, RegIfMap}

/**
 * What is generated from a RegIf device's registers (status item 220, step
 * 3.3.3): its map, its Java driver, Const.java's constants and the SVD. The
 * GPIO stands for the simple case; Odd, below, has the ones it lacks: a gap, a
 * full-width field, single bits, two FIFOs and every other access type.
 */
class RegIfGeneratorsTest extends AnyFunSuite {
  import RegIfGeneratorsTest._

  private lazy val gpio = DeviceType.Gpio.registerMap(Map("width" -> 11))
  private lazy val odd = RegIfMap.of("Odd")(new Odd)
  private def withDevice(name: String, inst: DeviceInstance): JopConfig = {
    val base = Presets("ep4cgx150Serial")
    base.copy(systems = Seq(base.system.copy(devices = base.system.devices + (name -> inst))))
  }
  /** Const.java's `name = value;` lines. */
  private def constants(src: String): Seq[(String, String)] =
    """public static final \w+ (\w+) = ([^;]+);""".r.findAllMatchIn(src).map(m => m.group(1) -> m.group(2)).toSeq

  // ---- the map ----

  test("the map is the device's registers, in address order") {
    assert(gpio.device == "Gpio" && gpio.words == 8)
    assert(gpio.regs.map(r => (r.name, r.word)) ==
      Seq("OUT" -> 0, "DIR" -> 1, "IN" -> 2, "CHANGED" -> 3, "INT_ENABLE" -> 4))
    assert(gpio.regs.flatMap(_.fields).forall(f => f.name == "PINS" && f.lo == 0 && f.width == 11 && !f.flag))
    assert(gpio.regs.map(_.fields.head.access) ==
      Seq(AccessType.RW, AccessType.RW, AccessType.RO, AccessType.W1C, AccessType.RW))
  }

  test("a device type's window is its registers'") {
    val m = intercept[IllegalArgumentException](WrongWindow.registerMap(Map.empty)).getMessage
    assert(m.contains("wrongwindow") && m.contains("16") && m.contains("8"), m)
  }

  // ---- the Java driver: a HardwareObject's field index IS its register address ----

  private def javaFields(src: String): Seq[String] =
    """(?m)^\s*(?:public|private) volatile int (\w+);""".r.findAllMatchIn(src).map(_.group(1)).toSeq

  test("the driver's fields are the registers, each at its address") {
    assert(javaFields(JavaDriver.generate(gpio)) == Seq("out", "dir", "in", "changed", "intEnable"))
  }

  test("a gap between registers is held by fields nobody can use") {
    val src = JavaDriver.generate(odd)
    val fields = javaFields(src)
    for (r <- odd.regs) assert(fields.indexOf(RegIfMap.javaField(r.name)) == r.word, s"${r.name}: $fields")
    assert(fields(2) == "reserved2" && src.contains("private volatile int reserved2;"))
  }

  test("a register's description cannot end the comment it is in") {
    val code = JavaDriver.generate(odd).replaceAll("(?s)/\\*.*?\\*/", "")
    assert(!code.contains("hidden"), code)
  }

  test("the driver keeps its whole handle in its first statics, and refuses an absent device") {
    val src = JavaDriver.generate(gpio)
    val firstInts = """static\s+int\s+([\w\s,]+);""".r.findFirstMatchIn(src).get.group(1).split(",").map(_.trim).toSeq
    assert(firstInts == "handle" +: (1 until jop.memory.HandleLayout.SIZE).map(i => s"handle$i"))
    assert(src.contains("if (!Const.HAS_GPIO) return null;"))
    assert(src.contains("Const.IO_GPIO, Native.rdIntMem(Const.RAM_CP)"))
  }

  test("a register whose Java name would be a keyword is refused") {
    val m = intercept[IllegalArgumentException](RegIfMap.javaField("INT")).getMessage
    assert(m.contains("INT") && m.contains("Java"), m)
  }

  // ---- Const.java ----

  test("Const.java carries the map: addresses, flags as masks, fields as shift and mask") {
    val c = constants(ConstGenerator.generate(Presets("ep4cgx150Gpio"))).toMap
    assert(Seq("OUT", "DIR", "IN", "CHANGED", "INT_ENABLE").map(r => c(s"GPIO_REG_$r")) == Seq("0", "1", "2", "3", "4"))
    assert(c("GPIO_OUT_PINS_SHIFT") == "0" && c("GPIO_OUT_PINS_MASK") == "2047")
    assert(c("HAS_GPIO") == "true")
    val config = Presets("ep4cgx150Gpio")
    assert(c("IO_GPIO") == jop.memory.JopIoSpace.wordAddress(config.ioAddressMap("gpio")).toString)
  }

  test("a build without the device has its constants, at an address nothing answers") {
    val c = constants(ConstGenerator.generate(Presets("ep4cgx150Serial"))).toMap
    assert(c("HAS_GPIO") == "false" && c("IO_GPIO") == "IO_ABSENT_WIDE" && c("INT_GPIO") == "-1")
    assert(c("GPIO_REG_CHANGED") == "3")
  }

  test("a full-width field's mask is a Java int") {
    val c = constants(ConstGenerator.generate(withDevice("odd", DeviceInstance(OddType)))).toMap
    assert(c("ODD_WORD_ALL_MASK") == "-1")
    assert(c("ODD_FLAGS_TOP") == Int.MinValue.toString)
    assert(c("ODD_REG_FLAGS") == "1" && c("ODD_FLAGS_READY") == "1")
  }

  test("a RegIf type of a design's own gets its constants beside the built-in ones") {
    val c = constants(ConstGenerator.generate(withDevice("odd", DeviceInstance(OddType)))).toMap
    assert(c("HAS_ODD") == "true" && c("IO_ODD") == "-264" && c("HAS_GPIO") == "false")
    assert(ConstGenerator.drivers(withDevice("odd", DeviceInstance(OddType))).map(_.map.device) == Seq("Gpio", "Xadc", "Leds", "Buttons", "Odd"))
  }

  test("no constant is defined twice, in any design") {
    for ((name, c) <- AllConfigs.named) {
      val names = constants(ConstGenerator.generate(c)).map(_._1)
      assert(names.diff(names.distinct).isEmpty, s"$name: ${names.diff(names.distinct).mkString(", ")}")
    }
  }

  // OutsideDeviceTypeTest's device was named "gpio" until step 3.3.3, and its
  // IO_GPIO met the GPIO's own.
  test("a device whose name makes a constant that is taken is refused") {
    val m = intercept[IllegalArgumentException](ConstGenerator.generate(
      withDevice("gpio", DeviceInstance(DeviceType.SdSpi)))).getMessage
    assert(m.contains("IO_GPIO"), m)
  }

  // ---- interrupts ----

  // JopCore wires by the same function; the GpioTest app takes the interrupt on
  // the RTL, at this number.
  test("Const.java has the interrupt number DeviceTypes gives the device") {
    // More devices than a Scala Map keeps in insertion order (four).
    val config = Presets("ep4cgx150DbFull")
    val devices = config.system.devices + ("gpio" -> DeviceInstance(DeviceType.Gpio))
    assert(devices.size > 4)
    val numbers = DeviceTypes.interruptNumbers(devices)
    // Number 0 is the timer's; then every device's in turn, each its own.
    val all = devices.toSeq.flatMap { case (n, d) => (0 until d.deviceType.interruptCount).map(numbers(n) + _) }
    assert(all.sorted == (1 to all.size))
    val c = constants(ConstGenerator.generate(config.copy(systems = Seq(config.system.copy(devices = devices))))).toMap
    assert(c("INT_GPIO") == numbers("gpio").toString)
    assert(numbers("gpio") < c("NUM_INTERRUPTS").toInt)
  }

  // ---- the C header (step 3.6): the same description, for a C program ----

  private lazy val uart = RegisterMap.of("Uart")(new hw.periph.Uart(Apb3RegisterBus, 16, 42))

  /** Compiles `body` after the headers of `maps`; what the compiler says, "" if nothing. */
  private def compileC(maps: Seq[RegisterMap], body: String): String = {
    val dir = java.nio.file.Files.createTempDirectory("cheader")
    for (m <- maps) java.nio.file.Files.write(dir.resolve(s"${m.device}.h"), CHeader.generate(m).getBytes("UTF-8"))
    val src = maps.map(m => s"#include \"${m.device}.h\"").mkString("", "\n", "\n#include <stddef.h>\n") + body
    java.nio.file.Files.write(dir.resolve("t.c"), src.getBytes("UTF-8"))
    val said = new StringBuilder
    val rc = scala.sys.process.Process(Seq("gcc", "-std=c11", "-Wall", "-Wextra", "-Werror", "-fsyntax-only", "t.c"), dir.toFile)
      .!(scala.sys.process.ProcessLogger(l => said.append(l).append('\n')))
    Option(dir.toFile.listFiles).toSeq.flatten.foreach(_.delete()); dir.toFile.delete()
    if (rc == 0) said.toString else s"rc=$rc\n$said"
  }

  test("the C header lays each register at its byte offset, and the window is the struct's size") {
    val maps = Seq(gpio.description, odd.description, uart)
    val asserts = for (m <- maps; t = s"${m.device.toLowerCase}_regs_t"; line <-
      m.regs.map(r => s"_Static_assert(offsetof($t, ${CHeader.member(r.name)}) == ${4 * r.word}, \"${m.device} ${r.name}\");") :+
        s"_Static_assert(sizeof($t) == ${4 * m.words}, \"${m.device}\");") yield line
    assert(asserts.size == 5 + 4 + 5 + 3)
    assert(compileC(maps, asserts.mkString("\n")) == "")
  }

  test("the C header's constants: a full word's mask, the top bit, a field's shift") {
    assert(compileC(Seq(odd.description, uart), Seq(
      "ODD_WORD_ALL_MASK == 0xffffffffu", "ODD_FLAGS_TOP == 0x80000000u", "ODD_FLAGS_READY == 1",
      "ODD_FLAGS_TALLY_SHIFT == 1", "ODD_FLAGS_TALLY_MASK == 15", "UART_STATUS_RX_VALID == 2",
      "UART_DIVIDER_DIVIDER_MASK == 0xfffff").map(c => s"_Static_assert($c, \"$c\");").mkString("\n")) == "")
  }

  test("a C register's name that is a keyword is refused") {
    val m = intercept[IllegalArgumentException](CHeader.member("DEFAULT")).getMessage
    assert(m.contains("DEFAULT") && m.contains("C keyword"), m)
  }

  test("the UART's divider at reset is in its map") {
    assert(uart.regs.map(r => r.name -> r.word) ==
      Seq("TXDATA" -> 0, "RXDATA" -> 1, "STATUS" -> 2, "DIVIDER" -> 3, "INT_ENABLE" -> 4))
    assert(uart.regs.find(_.name == "DIVIDER").get.reset == 42)
  }

  // ---- the SVD ----

  private lazy val svd: Elem = XML.loadString(SvdGenerator.generate("test", "a test",
    Seq(SvdGenerator.Peripheral(gpio.description, BigInt("FFFFFFA8", 16), Some(3)), SvdGenerator.Peripheral(odd.description, BigInt(0x40), None)),
    addressUnitBits = 32))
  private def peripheral(name: String): Node = (svd \ "peripherals" \ "peripheral").find(p => (p \ "name").text == name).get
  private def register(p: String, name: String): Node =
    (peripheral(p) \ "registers" \ "register").find(r => (r \ "name").text == name).get
  private def field(p: String, r: String, f: String): Node =
    (register(p, r) \ "fields" \ "field").find(x => (x \ "name").text == f).get

  test("the SVD has each peripheral at its base, with its window and interrupt") {
    assert((svd \ "addressUnitBits").text == "32" && (svd \ "width").text == "32")
    val g = peripheral("GPIO")
    assert((g \ "baseAddress").text == "0xFFFFFFA8")
    assert((g \ "addressBlock" \ "size").text == "0x8")
    assert((g \ "interrupt" \ "value").text == "3")
    assert((peripheral("ODD") \ "interrupt").isEmpty)
  }

  test("the SVD's offsets count in its own address units") {
    assert((register("GPIO", "CHANGED") \ "addressOffset").text == "0x3")
    val bytes = XML.loadString(SvdGenerator.generate("t", "t",
      Seq(SvdGenerator.Peripheral(gpio.description, BigInt(0x1000), None)), addressUnitBits = 8))
    val changed = (bytes \\ "register").find(r => (r \ "name").text == "CHANGED").get
    assert((changed \ "addressOffset").text == "0xC" && (bytes \\ "addressBlock" \ "size").text == "0x20")
  }

  test("the SVD says what a write and a read of a field do") {
    def access(n: Node) = ((n \ "access").text, (n \ "modifiedWriteValues").text, (n \ "readAction").text)
    assert(access(field("GPIO", "OUT", "PINS")) == ("read-write", "", ""))
    assert(access(field("GPIO", "IN", "PINS")) == ("read-only", "", ""))
    assert(access(field("GPIO", "CHANGED", "PINS")) == ("read-write", "oneToClear", ""))
    assert(access(field("ODD", "FLAGS", "TALLY")) == ("read-only", "", "clear"))
    assert(access(field("ODD", "RX", "DATA")) == ("read-only", "", "modify"))
    assert(access(field("ODD", "TX", "DATA")) == ("write-only", "", ""))
  }

  test("the SVD gives each register its reset value, and leaves reserved bits out") {
    assert((register("ODD", "WORD") \ "resetValue").text == "0xCAFEF00D")
    assert((register("ODD", "FLAGS") \ "fields" \ "field").map(f => (f \ "name").text) == Seq("READY", "TALLY", "TOP"))
    assert((field("ODD", "FLAGS", "TOP") \ "bitOffset").text == "31")
  }

  test("every access type RegIf has is one the SVD can state") {
    import AccessType._
    val all = Seq(RO, RW, RC, RS, WRC, WRS, WC, WS, WSRC, WCRS, W1C, W1S, W1T, W0C, W0S, W0T, W1SRC, W1CRS,
      W0SRC, W0CRS, WO, WOC, WOS, W1, WO1, W1P, W1I, W0P, HSRW, RWHS, W1CHS, W1SHS, ROV)
    val accesses = Set("read-only", "write-only", "read-write", "writeOnce", "read-writeOnce")
    val writes = Set("oneToClear", "oneToSet", "oneToToggle", "zeroToClear", "zeroToSet", "zeroToToggle", "clear", "set", "modify")
    for (a <- all) {
      val s = SvdGenerator.semantics(a)
      assert(accesses(s.access) && s.write.forall(writes) && s.read.forall(Set("clear", "set", "modify")), s"$a: $s")
    }
  }
}

object RegIfGeneratorsTest {

  /** The cases a GPIO has not: words 0, 1, 3 and 5, with gaps at 2 and 4. */
  class Odd extends Component with RegIfDevice {
    val ioBus = slave(JopIoBus(3))
    val registers = JopIoBusInterface(ioBus)(ClassName("Odd"))
    val rx = slave(Stream(Bits(32 bits)))
    val tx = master(Flow(Bits(32 bits)))
    val WORD = registers.newReg("a whole word")
    val ALL = WORD.field(Bits(32 bits), AccessType.RW, BigInt("CAFEF00D", 16), "all of it")
    val FLAGS = registers.newReg("bits and a gap */ int hidden;")
    val READY = FLAGS.field(Bool(), AccessType.RW, "a flag")
    val TALLY = FLAGS.field(UInt(4 bits), AccessType.RC, "a read clears it")
    val TOP = FLAGS.fieldAt(31, Bool(), AccessType.RW, "the sign bit")
    val RX = registers.newRdFifoAt(4 * 3, "a read pops")
    RX.field(32, "a word")("DATA")
    RX.bus << rx
    val TX = registers.newWrFifoAt(4 * 5, "a write pushes")
    TX.field(32, "a word")("DATA")
    tx << TX.bus
  }

  object OddType extends RegIfDeviceType {
    val key = "odd"
    val device = "Odd"
    val addrBits = 3
    val interruptCount = 0
    def component(p: Map[String, Any]) = new Odd
  }

  /** A type whose window is not its component's. */
  object WrongWindow extends RegIfDeviceType {
    val key = "wrongwindow"
    val device = "Wrong"
    val addrBits = 4
    val interruptCount = 0
    def component(p: Map[String, Any]) = new Odd
  }
}
