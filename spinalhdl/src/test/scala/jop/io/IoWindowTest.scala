// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.sim._
import spinal.lib._

import jop.config._
import jop.generate.ConstGenerator
import jop.memory.JopIoSpace
import jop.utils.JopSimDefaults

/**
 * The wide I/O window (status item 220, step 3.4). A device described with
 * RegIf sits at -32768..-257; the page -256..-1 stays the core's. A build with
 * such a device decodes 16 address bits, every other build 8, as before.
 *
 * The hazard is an ALIAS. With 8 bits, -264 is -8: a device's register at one
 * address would be Sys's at another. So every address is tried, in both widths.
 */
class IoWindowTest extends AnyFunSuite {

  private def gpio(width: Int) = DeviceInstance(DeviceType.Gpio, params = Map("width" -> width))
  private def withDevices(preset: String, more: (String, DeviceInstance)*): JopConfig = {
    val base = Presets(preset)
    base.copy(systems = Seq(base.system.copy(devices = base.system.devices ++ more)))
  }

  // ---- placement ----

  test("a RegIf device is in the wide window, and every other device in the core's page") {
    for ((name, c) <- AllConfigs.named; s <- c.systems; (dev, inst) <- s.effectiveDevices) {
      val base = c.ioAddressMap(dev)
      val size = 1 << inst.deviceType.addrBits
      if (inst.deviceType.isInstanceOf[RegIfDeviceType])
        assert(base >= 0x8000 && base + size - 1 <= 0xFEFF, f"$name: $dev at 0x$base%x")
      else assert(base >= 0x80 && base + size - 1 <= 0xFF, f"$name: $dev at 0x$base%x")
      assert(base % size == 0, s"$name: $dev is not aligned to its size")
    }
  }

  test("adding wide devices moves no other device") {
    val full = Presets("ep4cgx150DbFull")
    val more = withDevices("ep4cgx150DbFull", "a" -> gpio(3), "z" -> gpio(3)).ioAddressMap
    assert(full.ioAddressMap.size >= 4 && full.ioAddressMap.forall { case (n, b) => more(n) == b })
    assert(Seq("a", "z").map(more) == Seq(0xFEF8, 0xFEF0))     // from the top down, by name
  }

  test("the address in Java is the word address, negative in both windows") {
    assert(JopIoSpace.wordAddress(0x80) == -128 && JopIoSpace.wordAddress(0xF4) == -12)
    assert(JopIoSpace.wordAddress(0xFEF8) == -264 && JopIoSpace.wordAddress(0x8000) == -32768)
    val const = ConstGenerator.generate(Presets("ep4cgx150Gpio"))
    assert(const.contains("public static final int IO_GPIO = -264;"))
    assert(const.contains("public static final int IO_ADDR_BITS = 16;"))
  }

  // ---- width ----

  test("a build decodes 16 bits if it has a wide device, else 8, and every core the same") {
    for ((name, c) <- AllConfigs.named; s <- c.systems) {
      val wide = c.systems.exists(_.effectiveDevices.values.exists(_.deviceType.isInstanceOf[RegIfDeviceType]))
      for (cc <- s.coreConfigs)
        assert(c.builtCoreConfig(s, cc).ioAddrBits == (if (wide) 16 else 8), name)
    }
    // Core 1 has no devices. With 8 bits it would take a write meant for the
    // GPIO, at -264, as one to its own Sys, at -8.
    val smp = Presets("ep4cgx150Gpio", "cores=2")
    assert(smp.system.coreConfigs.map(_.effectiveDevices.size) == Seq(2, 0))
    assert(smp.system.coreConfigs.map(smp.builtCoreConfig(smp.system, _).ioAddrBits) == Seq(16, 16))
  }

  // The apps that test the window run on core 0, so the board says nothing of
  // core 1: this is what does.
  test("in the RTL, both cores of a two-core build decode 16 bits, and one without a wide device 8") {
    def widths(c: JopConfig): Seq[Int] = {
      val top = TopElaboration.elaborate(s"${c.system.cpuCnt}cores-${c.ioAddressMap.size}", c, "IoWindowTest")
      def all(k: Component): Seq[Component] = k +: k.children.toSeq.flatMap(all)
      all(top).collect { case m: jop.memory.BmbMemoryController => m.io.ioAddr.getWidth }
    }
    assert(widths(Presets("ep4cgx150Gpio", "cores=2")) == Seq(16, 16))
    assert(widths(Presets("ep4cgx150Smp", "cores=2")) == Seq(8, 8))
  }

  test("a wide type this build lacks is where nothing answers, in either width") {
    val const = ConstGenerator.generate(Presets("ep4cgx150DbFull"))
    assert(const.contains("public static final int IO_GPIO = IO_ABSENT_WIDE;"))
    assert(const.contains("public static final int IO_ABSENT_WIDE = -256;"))
    assert(const.contains("public static final int IO_ADDR_BITS = 8;"))
    assert(JopIoSpace.ABSENT_WIDE_SIZE == 128)
    // ... and any RegIf type fits there.
    val big = new RegIfDeviceType {
      val key = "big"; val device = "Big"; val addrBits = 8; val interruptCount = 0
      def component(p: Map[String, Any]) = ???
    }
    val m = intercept[IllegalArgumentException](DeviceTypes.toDescriptorsForAllocation(Map("b" -> DeviceInstance(big)), None))
    assert(m.getMessage.contains("addrBits"), m.getMessage)
  }

  // ---- the decode, over every address ----

  /** Everything that answers an I/O address in a core with `devices`. */
  private class Decode(bits: Int, devices: Seq[AllocatedDevice]) extends Component {
    val a = in UInt(bits bits)
    val hit = out Bits(4 + devices.size bits)
    hit := (Seq(JopIoSpace.isSys(a), JopIoSpace.isUart(a), JopIoSpace.isZero(a), JopIoSpace.isCard(a)) ++
      devices.map(_.isSelected(a))).asBits()
  }

  /** The same, from the numbers: the first address and the size of each. */
  private def ranges(devices: Seq[AllocatedDevice]): Seq[(Int, Int)] =
    (Seq(0xF0 -> 16, 0xEE -> 2, 0xEC -> 2, 0xE0 -> 8) ++ devices.map(d => d.baseAddr -> d.descriptor.size))
      .map { case (b, n) => JopIoSpace.wordAddress(b) -> n }

  private def allocated(c: JopConfig): Seq[AllocatedDevice] = {
    val devs = c.system.effectiveDevices
    DeviceTypes.toDescriptorsForAllocation(devs, DeviceTypes.bootDeviceName(devs))
      .map(d => AllocatedDevice(d, c.ioAddressMap(d.name)))
  }

  for ((what, preset, bits) <- Seq(("16-bit", "ep4cgx150Gpio", 16), ("16-bit, many devices", "ep4cgx150DbFull", 16),
                                   ("8-bit", "ep4cgx150DbFull", 8)))
    test(s"every address reaches what is there and nothing else: $what") {
      val c = if (bits == 16 && preset == "ep4cgx150DbFull") withDevices(preset, "gpio" -> gpio(3), "more" -> gpio(3)) else Presets(preset)
      val devices = allocated(c)
      val want = ranges(devices)
      JopSimDefaults.config.compile(new Decode(bits, devices)).doSim(seed = JopSimDefaults.seed()) { dut =>
        for (addr <- -(1 << bits) until 0) {
          dut.a #= addr & ((1 << bits) - 1)
          sleep(1)
          // -65536..-32769 has no device: the window is the sipush range.
          val hits = want.zipWithIndex.collect { case ((b, n), i) if addr >= b && addr < b + n => 1 << i }.sum
          assert(dut.hit.toInt == hits, s"address $addr: ${dut.hit.toInt.toBinaryString}, expected ${hits.toBinaryString}")
        }
      }
    }
}
