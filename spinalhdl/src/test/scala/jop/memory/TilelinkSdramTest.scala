// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

import org.scalatest.funsuite.AnyFunSuite
import scala.util.Random
import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spinal.lib.bus.misc.SizeMapping
import spinal.lib.bus.tilelink
import spinal.lib.bus.tilelink.sim.MasterAgent
import spinal.lib.memory.sdram.sdr.SdramInterface
import spinal.lib.memory.sdram.sdr.sim.SdramModel

import hw.{MemoryDevice, MemoryType, SystemAssembly}
import hw.memory.{SdramDeviceInfo, TilelinkSdram}
import jop.config.AllConfigs
import jop.utils.JopSimDefaults

/**
 * An SDR SDRAM as a RISC-V core uses one (status item 220, step 3.6, part 4):
 * bytes, halves, words and bursts, over TileLink, on the real controllers and a
 * model of the chip. On the Colorlight i5's chip the model's DQM is tied to
 * ground, as the module ties it, so a write stores all four bytes whatever the
 * controller asks.
 */
class TilelinkSdramTest extends AnyFunSuite {
  import TilelinkSdramTest._

  private def compile(h: => Harness) = JopSimDefaults.config
    .withConfig(SpinalConfig(defaultClockDomainFrequency = FixedFrequency(100 MHz))).compile(h)
  private lazy val i5 = compile(new Harness(MemoryDevice.EM638325BK6H, maskPinsWired = false, byteMasks = false))
  private lazy val masked16 = compile(new Harness(MemoryDevice.W9825G6JH6, maskPinsWired = true, byteMasks = true))
  private lazy val masked32 = compile(new Harness(MemoryDevice.EM638325BK6H, maskPinsWired = true, byteMasks = true))

  /** A memory of bytes beside the DUT's; every transaction goes to both. */
  private class Bench(dut: Harness) {
    dut.clockDomain.forkStimulus(10)
    SimTimeout(10L * 400000)
    val model = SdramModel(io = dut.io.sdram, layout = SdramDeviceInfo.layoutFor(dut.chip), clockDomain = dut.clockDomain)
    val cpu = new MasterAgent(dut.io.bus, dut.clockDomain)(null)
    val bytes = Array.fill[Byte](REGION)(0)
    dut.clockDomain.waitSampling(40000)               // the chip's power-up
    for (a <- 0 until REGION by 64) cpu.putFullData(0, a, Seq.fill(64)(0.toByte))

    def write(source: Int, a: Int, data: Seq[Byte]): Unit = {
      cpu.putFullData(source, a, data); data.copyToArray(bytes, a)
    }
    def writeSome(source: Int, a: Int, data: Seq[Byte], mask: Seq[Boolean]): Unit = {
      cpu.putPartialData(source, a, data, mask)
      for (i <- data.indices if mask(i)) bytes(a + i) = data(i)
    }
    def check(source: Int, a: Int, n: Int): Unit = {
      val got = cpu.get(source, a, n).data.toSeq
      val want = bytes.slice(a, a + n).toSeq
      assert(got == want, f"$n bytes at 0x$a%x: ${hex(got)}, expected ${hex(want)}")
    }
    def checkAll(): Unit = for (a <- 0 until REGION by 64) check(0, a, 64)
  }
  private def hex(b: Seq[Byte]) = b.map(x => f"${x & 0xff}%02x").mkString(" ")

  for ((what, dut) <- Seq[(String, () => SimCompiled[Harness])](
      ("the i5's chip, its masks tied to ground", () => i5),
      ("a 16-bit chip with its masks wired", () => masked16),
      ("a 32-bit chip with its masks wired", () => masked32))) {

    test(s"$what: a byte store leaves its neighbours alone") {
      dut().doSim(seed = JopSimDefaults.seed()) { d =>
        val b = new Bench(d)
        b.write(0, 0x40, "ABCD".getBytes.toSeq)
        b.write(0, 0x41, Seq('x'.toByte)); b.check(0, 0x40, 4)
        b.write(0, 0x42, "yz".getBytes.toSeq); b.check(0, 0x40, 4)
        assert(new String(b.bytes.slice(0x40, 0x44)) == "Axyz")
        // A string a byte at a time, as strcpy writes it.
        for ((c, i) <- "Hello, i5".zipWithIndex) b.write(0, 0x103 + i, Seq(c.toByte))
        b.checkAll()
      }
    }

    test(s"$what: any size, any mask, any order") {
      dut().doSim(seed = JopSimDefaults.seed()) { d =>
        val b = new Bench(d); val r = new Random(simRandom.nextInt())
        for (_ <- 0 until 1200) {
          val size = 1 << r.nextInt(7); val a = r.nextInt(REGION / size) * size
          val data = Seq.fill(size)(r.nextInt().toByte)
          r.nextInt(4) match {
            case 0 => b.write(0, a, data)
            case 1 => b.writeSome(0, a, data, Seq.fill(size)(r.nextBoolean()))
            case _ => b.check(0, a, size)
          }
        }
        b.checkAll()
      }
    }

    // Four bursts asked for, and nobody listening for longer than all of them
    // take. The controller has a place for two words of a stalled answer.
    test(s"$what: a master that stops listening loses nothing") {
      dut().doSim(seed = JopSimDefaults.seed()) { d =>
        val b = new Bench(d); val r = new Random(simRandom.nextInt())
        for (a <- 0 until REGION by 64) b.write(0, a, Seq.fill(64)(r.nextInt().toByte))
        for (round <- 0 until 6) {
          b.cpu.driver.driver.d.setFactor(0)
          val reads = for (s <- 0 until 4) yield fork { b.check(s, ((round * 4 + s) * 64) % REGION, 64) }
          d.clockDomain.waitSampling(400)
          b.cpu.driver.driver.d.setFactor(0.5f)
          reads.foreach(_.join())
        }
      }
    }

    // Four masters, each its own byte of the same words: a merge that another
    // write came between would put back the byte it had read.
    test(s"$what: four masters storing into the same words lose nothing") {
      dut().doSim(seed = JopSimDefaults.seed()) { d =>
        val b = new Bench(d)
        val threads = for (s <- 0 until 4) yield fork {
          val r = new Random(simRandom.nextInt())
          for (_ <- 0 until 250) {
            val a = r.nextInt(16) * 4 + s
            b.write(s, a, Seq(r.nextInt().toByte)); if (r.nextInt(3) == 0) b.check(s, a, 1)
          }
        }
        threads.foreach(_.join()); b.checkAll()
      }
    }
  }

  test("a board's byte masks are its chip's wiring, on every board with an SDR SDRAM") {
    val assemblies = AllConfigs.named.map(_._2.assembly).distinct
      .filter(_.memoryDevices.exists(_._2.memType == MemoryType.SDRAM_SDR))
    assert(assemblies.size >= 6)
    for (a <- assemblies) {
      assert(a.sdramByteMasks == !a.name.startsWith("colorlight"), a.name)
      // The other way it shows: a chip with no DQM has its ports parked.
      assert(a.sdramByteMasks == !a.boards.exists(_.parkedPins.keys.exists(_.startsWith("sdram_DQM"))), a.name)
    }
    assert(!SystemAssembly.named("colorlight-db-i5").sdramByteMasks)
    // And the memory made from the board has the board's.
    for ((a, chip, masks) <- Seq((SystemAssembly.named("colorlight-db-i5"), "EM638325BK6H", false), (SystemAssembly.named("wukong-xc7a100t"), "W9825G6JH6", true))) {
      var made: TilelinkSdram = null
      SpinalConfig(targetDirectory = java.nio.file.Files.createTempDirectory("sdram").toString,
        defaultClockDomainFrequency = FixedFrequency(40 MHz)).generateVerilog { made = TilelinkSdram.on(bus, a); made }
      assert(made.chip.name == chip && made.byteMasks == masks)
    }
  }
}

object TilelinkSdramTest {
  val REGION = 1024

  private object cpu extends Nameable
  val bus: tilelink.BusParameter = tilelink.M2sParameters(addressWidth = 23, dataWidth = 32,
    masters = List(tilelink.M2sAgent(name = cpu, mapping = List(tilelink.M2sSource(id = SizeMapping(0, 4),
      emits = tilelink.M2sTransfers(get = tilelink.SizeRange.upTo(64), putFull = tilelink.SizeRange.upTo(64),
        putPartial = tilelink.SizeRange.upTo(64))))))).toNodeParameters().toBusParameter()

  class Harness(val chip: MemoryDevice, maskPinsWired: Boolean, byteMasks: Boolean) extends Component {
    val memory = new TilelinkSdram(bus, chip, byteMasks)
    val io = new Bundle {
      val bus = slave(tilelink.Bus(TilelinkSdramTest.bus))
      val sdram = master(SdramInterface(SdramDeviceInfo.layoutFor(chip)))
    }
    memory.io.bus << io.bus
    io.sdram <> memory.io.sdram
    if (!maskPinsWired) { io.sdram.DQM.removeAssignments(); io.sdram.DQM := 0 }
  }
}
