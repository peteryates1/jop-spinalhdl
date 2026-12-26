// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.file.{Files, Paths}
import scala.util.{Failure, Success, Try}
import org.scalatest.funsuite.AnyFunSuite
import jop.generate.ConstGenerator
import jop.io.IoAddressAllocator

/**
 * WHERE A DEVICE IS, AND WHETHER IT IS THERE -- status items 121 and 122.
 *
 * 121: Const.java gave every ABSENT device IO_BASE + 0 (0x80), the last
 * address the downward allocator hands out, so once the I/O space filled, a
 * driver for an absent device wrote into a real one; it found devices by NAME,
 * so a present device named otherwise got no address at all; and the HAS_*
 * flags that were to guard the drivers were read by nothing.
 *
 * 122: each core allocated over its OWN devices, Const.java over the union of
 * every system's, in Map order -- two answers that agree only while every
 * system has the same devices.
 */
class IoAllocationTest extends AnyFunSuite {

  private def src(p: String): String = new String(Files.readAllBytes(Paths.get(p)), "UTF-8")
  private def uart = "uart" -> DeviceInstance(DeviceType.Uart)
  private def withDevices(base: JopConfig, devs: Map[String, DeviceInstance]): JopConfig =
    base.copy(systems = Seq(base.system.copy(devices = devs)))

  /** The peripheral constants Const.java names by device type. */
  private val byType = Seq(
    DeviceType.Ethernet -> "IO_ETH", DeviceType.SdSpi -> "IO_SD_SPI", DeviceType.SdNative -> "IO_SD",
    DeviceType.VgaDma -> "IO_VGA_DMA", DeviceType.VgaText -> "IO_VGA")

  /** I/O byte address (0x80-0xFF) of each allocated device, as Const.java has it. */
  private def ioByte(v: Int): Int = v & 0xFF

  test("an absent device's address is never a present device's, even with the I/O space full") {
    // Six devices of 16 addresses fill the space down to 0x80, which Const.java
    // gave the absent Ethernet controller as well. (They were SD controllers,
    // of which a core may have one since item 220's step 3.8.)
    val full = withDevices(Presets("ep4cgx150Serial"),
      Map(uart) ++ (0 until 6).map(i => s"wide$i" -> DeviceInstance(SixteenAddresses)))
    Try(ConstGenerator.generate(full)) match {
      case Failure(e) =>
        // Refusing the configuration is a correct answer: there is no room
        // left that an absent device's driver could not reach.
        assert(e.getMessage.toLowerCase.contains("i/o space"), s"refused for another reason: ${e.getMessage}")
      case Success(k) =>
        val c = ConstValues(k)
        val placed = IoAddressAllocator.allocate(jop.io.DeviceTypes.toDescriptorsForAllocation(
          full.system.effectiveDevices, Some("uart")))
        val eth = ioByte(c("IO_ETH"))
        val hit = placed.filter(ad => eth >= ad.baseAddr && eth < ad.baseAddr + ad.descriptor.size)
        assert(hit.isEmpty, f"the absent Ethernet controller's IO_ETH (0x$eth%02X) is ${hit.map(_.descriptor.name)}")
    }
  }

  test("every preset gives each absent device an address no device answers") {
    val failures = for {
      (name, cfg) <- TestPresets.all
      c = ConstValues(ConstGenerator.generate(cfg))
      placed = cfg.systems.flatMap(s => IoAddressAllocator.allocate(
        jop.io.DeviceTypes.toDescriptorsForAllocation(s.effectiveDevices, jop.io.DeviceTypes.bootDeviceName(s.effectiveDevices))))
      (dt, k) <- byType if !cfg.systems.exists(_.hasDevice(dt))
      a = ioByte(c(k))
      d <- placed if a >= d.baseAddr && a < d.baseAddr + d.descriptor.size
    } yield f"$name: absent $k (0x$a%02X) is ${d.descriptor.name}'s"
    assert(failures.isEmpty, failures.mkString("\n"))
    // and the absent address is one the allocator never hands out
    for ((name, cfg) <- TestPresets.all) {
      val c = ConstValues(ConstGenerator.generate(cfg))
      assert(c.contains("IO_ABSENT"), s"$name: Const.java has no IO_ABSENT")
    }
  }

  test("Const.java finds a device by its type, whatever it is named") {
    val cfg = withDevices(Presets("ep4cgx150Serial"),
      Map(uart, "vga" -> DeviceInstance(DeviceType.VgaDma), "sdcard" -> DeviceInstance(DeviceType.SdSpi)))
    val c = ConstValues(ConstGenerator.generate(cfg))
    val placed = IoAddressAllocator.allocate(jop.io.DeviceTypes.toDescriptorsForAllocation(
      cfg.system.effectiveDevices, Some("uart"))).map(ad => ad.descriptor.name -> ad.baseAddr).toMap
    assert(ioByte(c("IO_VGA_DMA")) == placed("vga"),
      f"IO_VGA_DMA is 0x${ioByte(c("IO_VGA_DMA"))}%02X; the VGA DMA device named 'vga' is at 0x${placed("vga")}%02X")
    assert(ioByte(c("IO_SD_SPI")) == placed("sdcard"),
      f"IO_SD_SPI is 0x${ioByte(c("IO_SD_SPI"))}%02X; the SD SPI device named 'card' is at 0x${placed("sdcard")}%02X")
  }

  test("every driver checks that its device is present before it touches it") {
    val hw = "java/runtime/src/jop/com/jopdesign/hw/"
    val gates = Seq(hw + "EthMac.java" -> "HAS_ETHERNET", hw + "Mdio.java" -> "HAS_ETHERNET",
      hw + "SdSpi.java" -> "HAS_SD_SPI", hw + "SdNative.java" -> "HAS_SD_NATIVE",
      hw + "VgaDma.java" -> "HAS_VGA_DMA", hw + "VgaText.java" -> "HAS_VGA_TEXT",
      "java/net/src/com/jopdesign/net/EthDriver.java" -> "HAS_ETHERNET")
    val missing = gates.filterNot { case (f, flag) => src(f).contains(s"Const.$flag") }
    assert(missing.isEmpty, s"drivers that never check their device: ${missing.mkString(", ")}")
  }

  test("every system's cores place their devices where Const.java says") {
    // Two systems with DIFFERENT devices of the same size: the shape #122 is
    // about. Each core allocating over its own devices puts its one 16-address
    // device at 0xD0; the union can put only one of them there.
    val base = JopConfig.wukongDual
    val dual = base.copy(systems = Seq(
      base.systems(0).copy(devices = Map(uart, "eth" -> DeviceInstance(DeviceType.Ethernet))),
      base.systems(1).copy(devices = Map(uart, "sd" -> DeviceInstance(DeviceType.SdNative)))))
    val failures = for {
      (name, cfg) <- TestPresets.all :+ ("dual, different devices" -> dual)
      c = ConstValues(ConstGenerator.generate(cfg))
      sys <- cfg.resolvedSystems
      cc <- sys.coreConfigs.map(cc0 => cfg.builtCoreConfig(sys, cc0))
      (devName, addr) <- IoAddressAllocator.placement(cc)
      inst = cc.effectiveDevices(devName)
      k <- byType.collectFirst { case (dt, k) if dt == inst.deviceType => k }
      if ioByte(c(k)) != addr
    } yield f"$name/${sys.name}: $devName at 0x$addr%02X in the RTL, $k = 0x${ioByte(c(k))}%02X"
    assert(failures.isEmpty, failures.mkString("\n"))
    // JopCore takes its placement from that function, not from its own run
    assert(src("spinalhdl/src/main/scala/jop/system/JopCore.scala").contains("IoAddressAllocator.placement("),
      "JopCore does not place its devices with IoAddressAllocator.placement")
  }
}

/** Const.java's `int` constants, evaluated (`A`, `A + B`, `A - B`; names refer back). */
object ConstValues {
  def apply(k: String): Map[String, Int] = {
    val decl = """\s*public static final int (\w+)\s*=\s*([^;]+);.*""".r
    k.split("\n").foldLeft(Map.empty[String, Int]) {
      case (m, decl(n, e)) =>
        def term(t: String): Int = t.trim match {
          case h if h.startsWith("0x") => Integer.parseUnsignedInt(h.drop(2), 16)
          case d if d.matches("-?[0-9]+") => d.toInt
          case name => m(name)
        }
        Try {
          val parts = e.split("(?=[+-] )|(?<=[+-]) ").map(_.trim).filter(_.nonEmpty)
          var v = term(parts.head); var i = 1
          while (i < parts.length) { val t = term(parts(i + 1)); v = if (parts(i) == "+") v + t else v - t; i += 2 }
          v
        }.toOption.fold(m)(v => m + (n -> v))
      case (m, _) => m
    }
  }
}

/** A device of 16 addresses in the core's page, as many as fit. */
private object SixteenAddresses extends DeviceType {
  val key = "sixteen"
  val addrBits = 4
  val interruptCount = 0
  override val several = true
  def create(cfg: JopCoreConfig, p: Map[String, Any], ctx: jop.io.DeviceContext) =
    throw new UnsupportedOperationException("for its addresses alone")
}
