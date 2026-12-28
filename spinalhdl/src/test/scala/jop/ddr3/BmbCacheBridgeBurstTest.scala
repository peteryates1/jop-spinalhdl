// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.ddr3

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.sim._
import spinal.lib.bus.bmb._

import scala.collection.mutable
import scala.util.Random
import jop.utils.JopSimDefaults

/**
 * BmbCacheBridge between random transactions -- single words and bursts, both ways,
 * from any word -- and a cache that answers when it likes, sometimes with an error
 * (status item 228). Each transaction gets its answer once: its source and context,
 * a beat a word for a read and one for a write, its data, and whether a line of it
 * failed. The master takes answers only now and then.
 */
class BmbCacheBridgeBurstTest extends AnyFunSuite {
  private val MaxWords = 16

  private def params = BmbParameter(BmbAccessParameter(addressWidth = 18, dataWidth = 32).addSources(4,
    BmbSourceParameter(contextWidth = 4, lengthWidth = 6, canWrite = true, canRead = true,
      alignment = BmbParameter.BurstAlignement.WORD)), BmbInvalidationParameter())

  private case class Expected(source: Int, write: Boolean, data: mutable.Queue[Long], bad: mutable.Queue[Boolean])

  private def soak(lineBits: Int, outstanding: Int): Unit =
    JopSimDefaults.config.compile(new BmbCacheBridge(params, 16, lineBits, outstanding)).doSim(seed = 5) { dut =>
      val cd = dut.clockDomain
      val rnd = new Random(lineBits + outstanding)
      val lineWords = lineBits / 32
      val memory = Array.tabulate(256)(i => (i * 0x9E3779B1L) & 0xFFFFFFFFL)
      def badLine(l: Int) = l % 5 == 3
      cd.forkStimulus(10)
      SimTimeout(10L * 500000)      // a lost answer ends the run, red
      val (cmd, rsp, req, ans) = (dut.io.bmb.cmd, dut.io.bmb.rsp, dut.io.cache.req, dut.io.cache.rsp)
      cmd.valid #= false; rsp.ready #= false; req.ready #= false; ans.valid #= false
      cd.waitSampling(5)

      // ---- the cache: takes requests in order, answers in any if they have ids
      case class Answer(id: Int, data: BigInt, bad: Boolean, var delay: Int)
      val owed = mutable.ArrayBuffer[Answer]()
      var lines = 0
      cd.onSamplings {
        if (ans.valid.toBoolean && ans.ready.toBoolean) { owed.remove(0); ans.valid #= false }
        if (req.valid.toBoolean && req.ready.toBoolean) {
          lines += 1
          val line = req.payload.addr.toBigInt.toInt / (lineBits / 8)
          if (req.payload.write.toBoolean) {
            val (d, keep) = (req.payload.data.toBigInt, req.payload.mask.toBigInt)
            for (w <- 0 until lineWords) if (((keep >> (4 * w)) & 15) == 0)
              memory(line * lineWords + w) = ((d >> (32 * w)) & 0xFFFFFFFFL).toLong
            else assert(((keep >> (4 * w)) & 15) == 15, "half a word written")
          }
          val data = (0 until lineWords).map(w => BigInt(memory(line * lineWords + w)) << (32 * w)).reduce(_ | _)
          owed += Answer(if (outstanding > 1) req.payload.id.toInt else 0, data, badLine(line), rnd.nextInt(8))
        }
        owed.foreach(a => a.delay -= 1)
        if (!ans.valid.toBoolean || ans.ready.toBoolean) {
          val i = if (outstanding > 1) owed.indexWhere(_.delay <= 0) else if (owed.headOption.exists(_.delay <= 0)) 0 else -1
          if (i >= 0) {
            val a = owed.remove(i); owed.insert(0, a)
            ans.valid #= true; ans.payload.data #= a.data; ans.payload.error #= a.bad
            if (outstanding > 1) ans.payload.id #= a.id
          }
        }
        req.ready #= rnd.nextInt(3) > 0
      }

      // ---- the answers
      val expected = mutable.Map[Int, Expected]()
      var answered = 0
      cd.onSamplings {
        if (rsp.valid.toBoolean && rsp.ready.toBoolean) {
          val context = rsp.fragment.context.toInt
          val e = expected.getOrElse(context, fail(s"an answer for context $context, which has nothing open"))
          assert(rsp.fragment.source.toInt == e.source, "the answer went to another master")
          val bad = e.bad.dequeue()
          assert((rsp.fragment.opcode.toInt == 1) == bad, s"error not as the line's (write ${e.write})")
          if (!e.write) { val d = e.data.dequeue(); assert(rsp.fragment.data.toLong == d) }
          assert(rsp.last.toBoolean == e.bad.isEmpty, "last beat not marked, or marked early")
          if (e.bad.isEmpty) { expected -= context; answered += 1 }
        }
        rsp.ready #= rnd.nextInt(4) == 0
      }

      // ---- the transactions
      val golden = memory.clone()
      val Count = 1500
      for (n <- 0 until Count) {
        val context = n % 16
        cd.waitSamplingWhere(!expected.contains(context))
        val words = if (rnd.nextBoolean()) 1 else 1 + rnd.nextInt(MaxWords)
        val first = rnd.nextInt(256 - words)
        val write = rnd.nextBoolean()
        val source = rnd.nextInt(4)
        val bad = (first until first + words).map(w => badLine(w / lineWords))
        val data = Seq.fill(words)(rnd.nextInt().toLong & 0xFFFFFFFFL)
        expected(context) = Expected(source, write,
          mutable.Queue((if (write) Seq.empty[Long] else (first until first + words).map(golden(_))): _*),
          if (write) mutable.Queue(bad.exists(x => x)) else mutable.Queue(bad: _*))
        if (write) for (i <- 0 until words) golden(first + i) = data(i)
        for (beat <- 0 until (if (write) words else 1)) {
          if (rnd.nextInt(4) == 0) { cmd.valid #= false; cd.waitSampling(1 + rnd.nextInt(3)) }
          cmd.valid #= true
          cmd.last #= !write || beat == words - 1
          cmd.fragment.opcode #= (if (write) 1 else 0)
          cmd.fragment.address #= first * 4
          cmd.fragment.length #= words * 4 - 1
          cmd.fragment.source #= source
          cmd.fragment.context #= context
          cmd.fragment.data #= data(beat)
          cmd.fragment.mask #= 15
          cd.waitSamplingWhere(cmd.ready.toBoolean)
        }
        cmd.valid #= false
        if (rnd.nextInt(3) == 0) cd.waitSampling(rnd.nextInt(20))
      }
      for (_ <- 0 until 2000 if expected.nonEmpty) cd.waitSampling()
      assert(expected.isEmpty, s"${expected.size} transactions without an answer")
      assert(answered == Count && memory.sameElements(golden))
      assert(lines > Count, s"$lines lines")
    }

  for (lineBits <- Seq(128, 256); outstanding <- Seq(1, 4))
    test(s"$lineBits-bit lines, $outstanding single words at once: every transaction is answered once, and rightly") {
      soak(lineBits, outstanding)
    }
}
