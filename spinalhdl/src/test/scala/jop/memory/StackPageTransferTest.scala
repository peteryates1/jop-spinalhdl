// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

import org.scalatest.funsuite.AnyFunSuite
import spinal.core.sim._
import scala.collection.mutable
import scala.util.Random

import jop.config.{Presets, StackBurst}

/**
 * The stack cache's pages through the memory path of each kind of design (status
 * item 228): what they cost, and that every word lands where it belongs.
 */
class StackPageTransferTest extends AnyFunSuite {
  import StackPageBench._

  private val burst = 8

  // Each is a whole memory path, and a big model: the two tests of a memory share it.
  private val benches = mutable.Map[PageMemory, SimCompiled[StackPageBench]]()
  private def asBuilt(mem: PageMemory) = benches.getOrElseUpdate(mem, compiled(mem, burst = burst))

  // Before the bursts: 10.2, 8.0, 15.1 and 18.5 cycles a word to store, 10.1, 8.0,
  // 11.0 and 11.0 to load a page the L2 still holds.
  for ((mem, store, load) <- Seq((PageMemory.Sdr16, 3.4, 3.4), (PageMemory.Sdr16Registered, 3.6, 3.6), (PageMemory.Sdr32, 2.2, 2.2),
                                 (PageMemory.Ddr2, 2.8, 2.7), (PageMemory.Ddr3, 4.2, 3.6)))
    test(s"${mem.name}: a page is stored in $store cycles a word and loaded in $load") {
      val c = measure(mem, asBuilt(mem))
      assert(c.storeDirty / 192.0 <= store && c.store / 192.0 <= store, s"$c")
      assert(c.loadNear / 192.0 <= load, s"$c")
    }

  /** Transfers of any length from any word, single words among them, while another
    * master reads and writes words of the same L2 lines and the DRAM stalls. */
  private def soak(mem: PageMemory, burst: Int, mshrs: Int, seed: Int): Unit =
    (if (burst == this.burst && mshrs == 1) asBuilt(mem) else compiled(mem, burst = burst, mshrs = mshrs)).doSim("soak", seed = seed) { dut =>
      val cd = dut.clockDomain
      val rnd = new Random(seed)
      begin(dut)
      // Page p starts at 216p, or up to 3 words later where the memory path takes
      // that; the other master's eight words follow it, in a line the page shares.
      val shifts = if (dut.io.sdram == null || burst == 0) 4 else 1
      val memory = mutable.Map[Int, Long]()
      def rndWord() = rnd.nextInt().toLong & 0xFFFFFFFFL
      val pages = 60
      var running = true
      if (dut.io.sdram == null) fork { while (running) { dut.io.stall #= rnd.nextInt(4) == 0; cd.waitSampling() } }

      // What the memory owes each master: an answer for a write, however long, and a
      // beat a word for a read.
      val owed = Array(0, 0)
      cd.onSamplings {
        val (cmd, rsp) = (dut.bus.cmd, dut.bus.rsp)
        if (cmd.valid.toBoolean && cmd.ready.toBoolean && cmd.last.toBoolean)
          owed(cmd.fragment.source.toInt) += (if (cmd.fragment.opcode.toInt == 1) 1 else (cmd.fragment.length.toInt + 1) / 4)
        if (rsp.valid.toBoolean && rsp.ready.toBoolean) {
          owed(rsp.fragment.source.toInt) -= 1
          assert(owed(rsp.fragment.source.toInt) >= 0, "an answer nobody asked for")
        }
      }

      var others = 0
      val other = fork {
        while (running) {
          val a = rnd.nextInt(pages) * 216 + 196 + rnd.nextInt(8)
          val write = rnd.nextBoolean() || !memory.contains(a)
          val v = rndWord()
          dut.io.other.cmd.valid #= true
          dut.io.other.cmd.fragment.opcode #= (if (write) 1 else 0)
          dut.io.other.cmd.fragment.address #= a.toLong * 4
          dut.io.other.cmd.fragment.data #= v
          cd.waitSamplingWhere(dut.io.other.cmd.ready.toBoolean)
          dut.io.other.cmd.valid #= false
          cd.waitSamplingWhere(dut.io.other.rsp.valid.toBoolean)
          assert(dut.io.other.rsp.last.toBoolean, "a single word answered in several beats")
          if (write) memory(a) = v
          else assert(dut.io.other.rsp.fragment.data.toLong == memory(a), s"the other master read word $a wrongly")
          others += 1
          cd.waitSampling(rnd.nextInt(12))
        }
      }

      def run(address: Int, words: Int, spill: Boolean, single: Boolean, pause: Int = 1 + rnd.nextInt(3)): Unit = {
        dut.io.address #= address; dut.io.words #= words; dut.io.isSpill #= spill; dut.io.single #= single
        dut.io.start #= true; cd.waitSampling(); dut.io.start #= false
        var n = 0
        while (!dut.io.done.toBoolean) { cd.waitSampling(); n += 1; assert(n < 100000, "a transfer without an end") }
        if (pause > 0) cd.waitSampling(pause)
      }

      for (op <- 0 until 250) {
        val address = rnd.nextInt(pages) * 216 + rnd.nextInt(shifts)
        val words = rnd.nextInt(3) match { case 0 => 192; case 1 => 8 * (1 + rnd.nextInt(24)); case _ => 1 + rnd.nextInt(192) }
        rnd.nextInt(6) match {
          case 0 =>
            val v = rndWord(); dut.io.singleIn #= v
            run(address, 77, spill = true, single = true); memory(address) = v
          case 1 =>
            // The bank must stay as it is.
            dut.io.bankAddr #= 5; dut.io.bankIn #= 0x1234567L; dut.io.bankWrite #= true; cd.waitSampling(); dut.io.bankWrite #= false
            run(address, 77, spill = false, single = true)
            memory.get(address).foreach(v => assert(dut.io.singleOut.toLong == v, s"single word $address"))
            cd.waitSampling(2); assert(dut.io.bankOut.toLong == 0x1234567L, "a single word went into the bank")
          case 2 | 3 =>
            val page = Seq.fill(192)(rndWord())
            for (i <- 0 until 192) { dut.io.bankAddr #= i; dut.io.bankIn #= page(i); dut.io.bankWrite #= true; cd.waitSampling() }
            dut.io.bankWrite #= false
            run(address, words, spill = true, single = false)
            for (i <- 0 until words) memory(address + i) = page(i)
          case _ =>
            for (i <- 0 until 192) { dut.io.bankAddr #= i; dut.io.bankIn #= i; dut.io.bankWrite #= true; cd.waitSampling() }
            dut.io.bankWrite #= false
            // The stack stage goes straight from one transfer to the next: a word
            // too many from the first would land in the second.
            if (rnd.nextBoolean()) run(rnd.nextInt(pages) * 216, 1 + rnd.nextInt(words), spill = false, single = rnd.nextInt(4) == 0, pause = 0)
            run(address, words, spill = false, single = false)
            for (i <- 0 until 192) {
              dut.io.bankAddr #= i; cd.waitSampling(2)
              if (i >= words) assert(dut.io.bankOut.toLong == i, s"word $i of a $words-word page was written")
              else memory.get(address + i).foreach(v =>
                assert(dut.io.bankOut.toLong == v, s"op $op: word $i of $words from $address"))
            }
        }
      }
      running = false
      other.join()
      cd.waitSampling(50)
      assert(owed.forall(_ == 0), s"answers owed at the end: ${owed.mkString(", ")}")
      assert(others > 100, s"the other master moved only $others words")
    }

  for (mem <- PageMemory.all; b <- Seq(0, burst))
    test(s"${mem.name}, bursts of $b: every word of every transfer, beside another master") { soak(mem, b, 1, 7 + b) }

  for (mem <- Seq(PageMemory.Ddr2, PageMemory.Ddr3))
    test(s"${mem.name}, four misses at once: every word of every transfer") { soak(mem, burst, 4, 3) }

  test("a design with a stack cache moves its pages in bursts, and no other design's bus changes") {
    def built(p: String, s: String*) = { val c = Presets(p, s: _*); c.builtCoreConfig(c.system, c.system.coreConfig) }
    for ((p, s) <- Seq("wukongDdr3" -> Seq(), "wukongSdram" -> Seq(), "ae115fbDdr2" -> Seq("stackcache=8192"))) {
      val cc = built(p, s: _*)
      assert(cc.stackConfig.cacheConfig.get.burstLen == burst, p)
      assert(cc.memConfig.bmbParameter.access.lengthWidth == 5, p)
    }
    for (p <- Seq("ae115fbDdr2", "ep4cgx150Serial"))
      assert(built(p).memConfig.bmbParameter.access.lengthWidth == 2, p)
    assert(StackBurst.of(hw.MemoryType.BRAM) == 0)
  }

  test("pages that do not begin at a burst are refused") {
    def cache(base: Int) = jop.pipeline.StackCacheConfig(burstLen = burst, spillBaseAddr = base)
    cache(0x1000)
    assert(intercept[IllegalArgumentException](cache(0x1004)).getMessage.contains("burst"))
  }
}
