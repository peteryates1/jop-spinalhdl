// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
package jop.io

import java.nio.file.{Files, Path, Paths}
import scala.jdk.CollectionConverters._
import org.scalatest.funsuite.AnyFunSuite
import jop.config.JopConfig
import jop.generate.ConstGenerator

/**
 * The Ethernet MAC, MDIO, VGA text and VGA DMA register maps have ONE
 * definition, jop.io.DeviceRegisters (status item 211). The RTL decodes by its
 * names, Const.java carries them, and each Java driver's registers -- its
 * `volatile int` fields, whose order IS the address map -- are held to it.
 * Text checks on the sources, as HandleLayoutTest does.
 */
class DeviceRegisterMapTest extends AnyFunSuite {
  private def src(p: String): String = new String(Files.readAllBytes(Paths.get(p)), "UTF-8")
  /** Without comments: a comment may quote a bit number. */
  private def code(s: String): String = s.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "")
  private val hw = "java/runtime/src/jop/com/jopdesign/hw/"

  test("each map's registers are contiguous from address 0") {
    for (m <- DeviceRegisters.all)
      assert(m.registers.map(_.addr) == m.registers.indices, s"${m.prefix}: ${m.registers}")
  }

  test("Const.java carries every device register map") {
    val k = ConstGenerator.generate(jop.config.Presets("ep4cgx150DbFull"))
    val missing = for (m <- DeviceRegisters.all; (n, v) <- m.javaConstants
                       if !k.contains(s"public static final int $n = $v;")) yield s"$n = $v"
    assert(missing.isEmpty, s"Const.java lacks: ${missing.mkString(", ")}")
  }

  test("each driver's registers are the map's, in address order") {
    for (m <- DeviceRegisters.all) {
      val fields = """public\s+volatile\s+int\s+(\w+)\s*;""".r.findAllMatchIn(code(src(hw + m.driver))).map(_.group(1)).toList
      assert(fields == m.registers.map(_.javaField),
        s"${m.driver}'s registers $fields are not the RTL's ${m.registers.map(_.javaField)}")
    }
  }

  test("the drivers take every register bit and field from Const") {
    for (m <- DeviceRegisters.all) {
      // EthMac.le() packs frame BYTES into a data word: the data format, not a register field.
      val body = code(src(hw + m.driver)).replaceAll("(?s)public static int le\\(.*?\\n\\t\\}", "")
      val bitByHand = """static\s+final\s+int\s+\w+\s*=\s*(\d|1\s*<<)""".r.findAllIn(body).toList
      val literalOp = """(<<|>>>|>>|&|\|)\s*\(?\s*(0x[0-9A-Fa-f]+|[1-9]\d*)\b""".r.findAllIn(body).toList
      val regs = m.registers.map(_.javaField).mkString("|")
      val literalWrite = s"""\\b($regs)\\s*=\\s*(0x[0-9A-Fa-f]+|[1-9]\\d*)\\s*;""".r.findAllIn(body).toList
      assert(bitByHand.isEmpty && literalOp.isEmpty && literalWrite.isEmpty,
        s"${m.driver} restates the map: ${(bitByHand ++ literalOp ++ literalWrite).mkString("; ")}")
    }
  }

  test("no Java source addresses these devices' registers by number") {
    val files = Files.walk(Paths.get("java")).iterator().asScala
      .filter(p => p.toString.endsWith(".java") && !p.toString.contains("/build/")).toList
    val bad = for {
      p <- files
      c = code(src(p.toString))
      hit <- ("""IO_(ETH|MDIO|VGA|VGA_DMA)\s*\+\s*\d""".r.findAllIn(c) ++
              """Native\.rd\(Const\.IO_(ETH|MDIO|VGA|VGA_DMA)[^)]*\)\s*\)?\s*&\s*(0x|\d)""".r.findAllIn(c))
    } yield s"$p: $hit"
    assert(bad.isEmpty, s"register offsets or bits by number:\n${bad.mkString("\n")}")
  }

  // HardwareObject.make builds a driver's handle -- two words, the device
  // address and the method table, which must never move -- in the static
  // fields of the class whose constant pool it is given (JVMHelp.makeHWObject).
  // It used to read the pool itself, i.e. HardwareObject's, which had no
  // statics: every handle went into the next class's static area and seven
  // drivers shared one. That held only while those words were dead constants;
  // item 212 removed them and the handles overwrote live statics. So each
  // driver owns its handle, and HardwareObject knows none of them.
  test("each hardware object's handle is a whole handle in its own driver's first static ints") {
    val ho = code(src(hw + "HardwareObject.java"))
    val hoStatics = """\bstatic\s+(?!final)[\w\[\]]+\s+\w+\s*[;=,]""".r.findAllIn(ho).toList
    assert(hoStatics.isEmpty, s"HardwareObject keeps static fields -- a handle table that knows its subclasses: $hoStatics")
    val files = Files.walk(Paths.get("java")).iterator().asScala
      .filter(p => p.toString.endsWith(".java") && !p.toString.contains("/build/")).map(_.toString).toList
    val callers = files.filter(f => """\bmake\(new \w+\(\)""".r.findFirstIn(code(src(f))).isDefined
                                    && code(src(f)).contains("extends HardwareObject"))
    assert(callers.size >= 8, s"expected the hw drivers among the make() callers, found $callers")
    for (f <- callers) {
      val c = code(src(f))
      val cls = c.substring(c.indexOf("extends HardwareObject"))
      // A handle is HANDLE_SIZE words, not two: checkcast reads its type word
      // (3), and with two words reserved that was the next static.
      val firstInts = """\bstatic\s+int\s+([\w\s,]+);""".r.findFirstMatchIn(cls).map(_.group(1).split(",").map(_.trim).toList)
      val want = "handle" :: (1 until jop.memory.HandleLayout.SIZE).map(i => s"handle$i").toList
      assert(firstInts.contains(want), s"$f: the first static ints are $firstInts, not a whole handle $want")
      val calls = """\bmake\(new \w+\(\),[^;]*;""".r.findAllIn(c).toList
      assert(calls.forall(_.contains("Native.rdIntMem(Const.RAM_CP)")),
        s"$f: make() not given the driver's own constant pool: $calls")
    }
    // JVMHelp writes every word of a handle, at idx * HANDLE_SIZE.
    val help = code(src("java/runtime/src/jop/com/jopdesign/sys/JVMHelp.java"))
    assert(help.contains("idx*Const.HANDLE_SIZE") && help.contains("p+Const.HANDLE_TYPE"),
      "JVMHelp's hardware handles are not whole handles at idx * HANDLE_SIZE")
  }

  test("the RTL decodes each map by name") {
    val rtl = Seq("Mac.scala", "Mdio.scala", "VgaText.scala", "VgaBmbDma.scala")
      .map(f => f -> code(src(s"spinalhdl/src/main/scala/jop/io/$f")))
    for ((f, c) <- rtl) {
      // every `switch(bus.addr) { ... }` block, by brace matching
      val blocks = "switch\\(bus\\.addr\\)".r.findAllMatchIn(c).map { m =>
        var i = c.indexOf('{', m.end); val start = i; var depth = 0
        do { if (c(i) == '{') depth += 1 else if (c(i) == '}') depth -= 1; i += 1 } while (depth > 0)
        c.substring(start, i)
      }.toList
      assert(blocks.nonEmpty, s"$f has no switch(bus.addr)")
      val literal = blocks.flatMap(b => """is\(\d+\)|(rdData|wrData)\(\d""".r.findAllIn(b))
      assert(literal.isEmpty, s"$f decodes by number: ${literal.mkString(", ")}")
    }
  }

  // It was made at IO_UART, the second of the two: `status` read the data
  // register, and `data` was the next device's (found 2027-01-02).
  test("SerialPort is at the console's first register, and has its two in order") {
    val c = code(src(hw + "SerialPort.java"))
    val at = """make\(new SerialPort\(\),\s*Const\.(\w+)""".r.findFirstMatchIn(c).map(_.group(1))
    val fields = """public\s+volatile\s+int\s+(\w+)\s*;""".r.findAllMatchIn(c).map(_.group(1)).toList
    assert(at.contains("IO_STATUS") && fields == List("status", "data"), s"made at $at, with $fields")
    assert(jop.memory.JopIoSpace.UART_DATA == jop.memory.JopIoSpace.UART_STATUS + 1)
  }
}
