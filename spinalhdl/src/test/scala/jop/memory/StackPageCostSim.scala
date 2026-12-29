// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spinal.lib.bus.bmb._
import spinal.lib.memory.sdram.sdr._
import spinal.lib.memory.sdram.sdr.sim.SdramModel

import hw.MemoryDevice
import hw.memory.SdramDeviceInfo
import jop.pipeline.StackCacheConfig
import jop.system.memory.MemoryControllerFactory
import jop.utils.JopSimDefaults

/** The memory behind the stack cache in a measurement. */
sealed abstract class PageMemory(val name: String, val mhz: Int)
object PageMemory {
  sealed trait Sdr
  /** 16-bit SDRAM, the EP4CGX150's and the Wukong's. */
  case object Sdr16 extends PageMemory("SDRAM, 16 bits", 100) with Sdr
  /** The same with the command register of an Altera build (status item 73). */
  case object Sdr16Registered extends PageMemory("SDRAM, 16 bits, registered", 100) with Sdr
  /** 32-bit SDRAM, the Colorlight i5's. */
  case object Sdr32 extends PageMemory("SDRAM, 32 bits", 40) with Sdr
  /** DDR2 behind the L2, the A-E115FB's. */
  case object Ddr2 extends PageMemory("DDR2 and L2", 75)
  /** DDR3 behind the L2, the Wukong's. */
  case object Ddr3 extends PageMemory("DDR3 and L2", 100)
  val all: Seq[PageMemory] = Seq(Sdr16, Sdr16Registered, Sdr32, Ddr2, Ddr3)
}

/**
 * The stack cache's transfer unit, a bank and the memory path of a design:
 * what a page costs to store and to load (status item 228).
 *
 * The DRAMs behind the L2s are a memory that answers a read `latency` cycles
 * after taking it and takes a command every cycle, so what is measured is the
 * path up to it. The SDRAMs are SpinalHDL's model on the real controller.
 */
class StackPageBench(mem: PageMemory, latency: Int, burst: Int = 0, mshrs: Int = 1) extends Component {
  val md = mem match {
    case PageMemory.Sdr32 => MemoryDevice.EM638325BK6H
    case _                => MemoryDevice.W9825G6JH6
  }
  def layout = SdramDeviceInfo.layoutFor(md)
  // 8 MB, and the lengths of a design with one core.
  val mc = JopMemoryConfig(addressWidth = 23, mainMemSize = 8 * 1024 * 1024, burstLen = 0,
    stackBurstLen = Some(burst))
  val p = mc.bmbParameter

  val io = new Bundle {
    val start = in Bool()
    val isSpill = in Bool()
    val address = in UInt(21 bits)     // in words
    val words = in UInt(8 bits)
    val single = in Bool()
    val singleIn = in Bits(32 bits)
    val singleOut = out Bits(32 bits)
    // Another master of the same memory, a word at a time: a core's.
    val other = slave(Bmb(p))
    // The DRAM takes no command.
    val stall = in Bool()
    val done = out Bool()
    val busy = out Bool()
    val bankAddr = in UInt(8 bits)
    val bankWrite = in Bool()
    val bankIn = in Bits(32 bits)
    val bankOut = out Bits(32 bits)
    val sdram = mem match {
      case _: PageMemory.Sdr => master(SdramInterface(SdramDeviceInfo.layoutFor(md)))
      case _ => null
    }
  }

  val dma = StackCacheDma(StackCacheConfig(burstLen = burst), p)
  dma.io.start := io.start
  dma.io.isSpill := io.isSpill
  dma.io.extAddr := (io.address << 2).resized
  dma.io.wordCount := io.words
  dma.io.bank := 0
  dma.io.single := io.single
  dma.io.singleWrData := io.singleIn
  io.singleOut := dma.io.singleRdData
  io.done := dma.io.done
  io.busy := dma.io.busy

  val bank = Mem(Bits(32 bits), 256)
  bank.write(Mux(dma.io.busy, dma.io.bankWrAddr, io.bankAddr), Mux(dma.io.busy, dma.io.bankWrData, io.bankIn),
    enable = Mux(dma.io.busy, dma.io.bankWrEn, io.bankWrite))
  dma.io.bankRdData := bank.readSync(dma.io.bankRdAddr)
  io.bankOut := bank.readSync(io.bankAddr)

  // As JopCore passes it on.
  private val busP = p.copy(access = p.access.sourcesTransform(x => x).copy(
    sources = scala.collection.mutable.LinkedHashMap((0 until 2).map(_ -> p.access.sources.values.head): _*)))
  private val arbiter = BmbArbiter(Seq(p, p), busP, lowerFirstPriority = false)
  arbiter.io.inputs(0) << io.other
  arbiter.io.inputs(1) << dma.io.bmb.pipelined(rspValid = true)
  val bus = arbiter.io.output
  bus.simPublic()

  /** A DRAM of `words` lines: a read's data `latency` cycles after the command. */
  private def dram(addr: UInt, wr: Bool, rd: Bool, data: Bits, keep: Bits): (Bits, Bool) = {
    val m = Mem(Bits(data.getWidth bits), 1 << 14)
    m.simPublic()
    val a = addr.resize(14)
    m.write(a, data, enable = wr, mask = ~keep)
    (Delay(m.readSync(a, enable = rd), latency - 1), Delay(rd, latency, init = False))
  }

  mem match {
    case _: PageMemory.Sdr =>
      val ctrl: hw.memory.SdramBridge =
        if (mem == PageMemory.Sdr16Registered)
          hw.memory.BmbSdramCtrl32(busP, SdramDeviceInfo.layoutFor(md), SdramDeviceInfo.timingFor(md), md.casLatency,
            registerCmd = Some(true))
        else MemoryControllerFactory.createSdr(busP, SdramDeviceInfo.layoutFor(md), SdramDeviceInfo.timingFor(md),
          md.casLatency, useAlteraCtrl = false, clockFreqHz = mem.mhz * 1000000L).ctrl
      ctrl.bmbPort << bus
      ctrl.fillPort.cmd := False; ctrl.fillPort.start := 0; ctrl.fillPort.end := 0; ctrl.fillPort.value := 0
      io.sdram <> ctrl.sdramPort
    case PageMemory.Ddr2 =>
      val path = MemoryControllerFactory.createDdr2Path(busP, mshrCount = mshrs)
      path.bmbBridge.io.bmb << bus
      val a = path.adapter.io
      a.local_ready := !io.stall
      a.local_init_done := True
      val (d, v) = dram(a.local_address.asUInt, a.local_write_req && !io.stall, a.local_read_req && !io.stall, a.local_wdata, ~a.local_be)
      a.local_rdata := d; a.local_rdata_valid := v
    case PageMemory.Ddr3 =>
      val path = MemoryControllerFactory.createDdr3Path(busP, mshrCount = mshrs)
      path.bmbBridge.io.bmb << bus
      val a = path.adapter.io
      a.app_rdy := !io.stall
      a.app_wdf_rdy := !io.stall
      val rd = a.app_en && !io.stall && a.app_cmd === B"001"
      val wr = a.app_en && !io.stall && a.app_cmd === B"000"
      val (d, v) = dram(a.app_addr.asUInt >> log2Up(jop.ddr3.MigAddress.Burst), wr, rd, a.app_wdf_data, a.app_wdf_mask)
      a.app_rd_data := d; a.app_rd_data_valid := v
  }
}

object StackPageBench {
  /** Cycles for: a page stored where nothing is cached, the same one loaded
    * from the L2, one stored over dirty lines, and one loaded from the DRAM. */
  case class Cost(store: Int, loadNear: Int, storeDirty: Int, loadFar: Int)

  def idle(dut: StackPageBench): Unit = {
    dut.io.start #= false; dut.io.isSpill #= false; dut.io.address #= 0; dut.io.words #= 192
    dut.io.single #= false; dut.io.singleIn #= 0; dut.io.stall #= false
    dut.io.bankAddr #= 0; dut.io.bankWrite #= false; dut.io.bankIn #= 0
    dut.io.other.cmd.valid #= false; dut.io.other.cmd.last #= true; dut.io.other.rsp.ready #= true
    dut.io.other.cmd.fragment.length #= 3; dut.io.other.cmd.fragment.mask #= 15
    dut.io.other.cmd.fragment.context #= 0; dut.io.other.cmd.fragment.source #= 0
  }

  def compiled(mem: PageMemory, latency: Int = 20, burst: Int = 0, mshrs: Int = 1): SimCompiled[StackPageBench] =
    JopSimDefaults.config
      .withConfig(SpinalConfig(defaultClockDomainFrequency = FixedFrequency(mem.mhz MHz)))
      .compile(new StackPageBench(mem, latency, burst, mshrs))

  /** Up to where the memory answers. */
  def begin(dut: StackPageBench): Unit = {
    dut.clockDomain.forkStimulus(10)
    idle(dut)
    if (dut.io.sdram != null) SdramModel(io = dut.io.sdram, layout = dut.layout, clockDomain = dut.clockDomain)
    dut.clockDomain.waitSampling(if (dut.io.sdram != null) 45000 else 2000)
  }

  def measure(mem: PageMemory, latency: Int = 20, burst: Int = 0, mshrs: Int = 1): Cost =
    measure(mem, compiled(mem, latency, burst, mshrs))

  def measure(mem: PageMemory, bench: SimCompiled[StackPageBench]): Cost = {
    var cost: Cost = null
    bench.doSim("cost", seed = 1) { dut =>
      val cd = dut.clockDomain
      begin(dut)

      def word(page: Int, i: Int): Long = ((page * 0x10001L + 0x55) * 2654435761L + i * 0x01000193L) & 0xFFFFFFFFL
      def fillBank(page: Int): Unit = {
        for (i <- 0 until 192) {
          dut.io.bankAddr #= i; dut.io.bankIn #= word(page, i); dut.io.bankWrite #= true; cd.waitSampling()
        }
        dut.io.bankWrite #= false
      }
      def checkBank(page: Int): Unit = for (i <- 0 until 192) {
        dut.io.bankAddr #= i; cd.waitSampling(2)
        assert(dut.io.bankOut.toLong == word(page, i), s"${mem.name}: page $page word $i")
      }
      def move(page: Int, spill: Boolean): Int = {
        dut.io.address #= page * 192; dut.io.isSpill #= spill; dut.io.start #= true
        cd.waitSampling(); dut.io.start #= false
        var n = 1
        while (!dut.io.done.toBoolean) { cd.waitSampling(); n += 1; assert(n < 100000, "no end") }
        cd.waitSampling(2)
        n
      }
      fillBank(1)
      val store = move(1, spill = true)
      fillBank(0) // so a load that does nothing is seen
      val near = move(1, spill = false); checkBank(1)
      // Enough pages to fill the L2 of 32 KB (42 pages) with dirty lines.
      var dirty = 0
      for (pg <- 2 until 62) { fillBank(pg); dirty = move(pg, spill = true) }
      fillBank(0)
      val far = move(1, spill = false); checkBank(1)
      for (pg <- Seq(2, 30, 61)) { move(pg, spill = false); checkBank(pg) }
      cost = Cost(store, near, dirty, far)
    }
    cost
  }
}

/** What a page of the stack cache costs, by memory (status item 228).
  *   sbt "Test / runMain jop.memory.StackPageCostSim" */
object StackPageCostSim extends App {
  println(f"${"cycles a word (page of 192)"}%-28s ${"burst"}%5s ${"store"}%8s ${"load"}%8s ${"store, L2 dirty"}%16s ${"load, not in L2"}%16s")
  for (m <- PageMemory.all; b <- Seq(0, 4, 8, 16)) {
    val c = StackPageBench.measure(m, burst = b)
    println(f"${m.name}%-28s $b%5d ${c.store / 192.0}%8.1f ${c.loadNear / 192.0}%8.1f ${c.storeDirty / 192.0}%16.1f ${c.loadFar / 192.0}%16.1f")
  }
  println("PASS: every page read back as it was stored")
}
