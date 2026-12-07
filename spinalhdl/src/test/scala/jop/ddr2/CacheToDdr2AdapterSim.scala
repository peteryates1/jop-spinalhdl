// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.ddr2

import spinal.core._
import spinal.core.sim._
import spinal.lib._

import scala.collection.mutable
import scala.util.Random
import jop.utils.JopSimDefaults

/**
 * Functional check of CacheToDdr2Adapter against a behavioural model of the
 * ALTMEMPHY local interface.
 *
 * The model reproduces the two behaviours that make this interface different
 * from the MIG, because they are what the adapter has to get right:
 *  - `local_ready` de-asserts at random, covering command AND write data at once
 *  - read data returns some cycles later on `local_rdata_valid`, in order, and
 *    CANNOT be back-pressured — so if the adapter lets more reads run than its
 *    response FIFO can hold, data is silently lost and the test will see it
 *
 * Checks: every read returns the value previously written to that address,
 * responses arrive in order, byte enables are honoured (a masked write must
 * leave those bytes alone), and nothing is dropped when the consumer stalls.
 *
 * NOTE ON THE CONTRACT: every command gets exactly one response, WRITES
 * INCLUDED. That is LruCacheCore's requirement, not the DDR2 interface's — an
 * eviction is issued as a memCmd write and the cache then blocks in
 * WAIT_EVICT_RSP until a memRsp arrives. This test originally expected
 * responses only for reads, mirroring the local interface where a write is
 * fire-and-forget, and so passed while the first dirty eviction deadlocked on
 * hardware. See CacheDdr2EvictSim, which drives the real cache.
 */
object CacheToDdr2AdapterSim extends App {

  val ADDR_W = 30          // 1 GB byte address
  val DATA_W = 256
  val WORD_BYTES = DATA_W / 8
  val WORD_SHIFT = log2Up(WORD_BYTES)

  JopSimDefaults.config.compile(new CacheToDdr2Adapter(ADDR_W, DATA_W, rspDepth = 8)).doSim { dut =>
    dut.clockDomain.forkStimulus(10)

    dut.io.cmd.valid #= false
    dut.io.rsp.ready #= true
    dut.io.local_ready #= false
    dut.io.local_rdata #= 0
    dut.io.local_rdata_valid #= false
    dut.io.local_init_done #= false
    dut.clockDomain.waitSampling(5)

    // ---- behavioural DDR2 model -----------------------------------------
    val mem = mutable.Map[BigInt, BigInt]()      // local word address -> data
    val readPipe = mutable.Queue[(Int, BigInt)]() // (countdown, data)
    val rnd = new Random(1)
    var acceptedWrites = 0
    var acceptedReads = 0
    var returned = 0

    dut.io.local_init_done #= true

    dut.clockDomain.onSamplings {
      // Use the ready the DUT ACTUALLY SAW at this edge. Randomising first and
      // deciding acceptance with the new value makes the model accept commands
      // the DUT never saw accepted, which shows up as duplicated reads.
      val ready = dut.io.local_ready.toBoolean

      val wr = dut.io.local_write_req.toBoolean
      val rd = dut.io.local_read_req.toBoolean
      if (ready && (wr || rd)) {
        val a = dut.io.local_address.toBigInt
        if (wr) {
          val be = dut.io.local_be.toBigInt
          val wdata = dut.io.local_wdata.toBigInt
          val old = mem.getOrElse(a, BigInt(0))
          // byte enables: 1 = write this byte
          var merged = old
          for (b <- 0 until WORD_BYTES) {
            if (((be >> b) & 1) == 1) {
              val m = BigInt(0xFF) << (b * 8)
              merged = (merged & ~m) | (wdata & m)
            }
          }
          mem(a) = merged
          acceptedWrites += 1
        } else {
          // latency 3..9 cycles, returned strictly in order
          readPipe.enqueue((3 + rnd.nextInt(7), mem.getOrElse(a, BigInt(0))))
          acceptedReads += 1
        }
      }

      // advance the read pipeline; head pops when its countdown expires
      var fire = false
      if (readPipe.nonEmpty) {
        val (c, d) = readPipe.head
        if (c <= 0) {
          readPipe.dequeue()
          dut.io.local_rdata #= d
          fire = true
          returned += 1
        } else {
          readPipe.update(0, (c - 1, d))
        }
      }
      dut.io.local_rdata_valid #= fire

      // back-pressure for the NEXT edge
      dut.io.local_ready #= rnd.nextInt(100) < 70
    }

    // ---- stimulus --------------------------------------------------------
    def word(i: Int): BigInt = {
      var v = BigInt(0)
      for (k <- 0 until WORD_BYTES) v |= BigInt((i * 7 + k * 31) & 0xFF) << (k * 8)
      v
    }

    val N = 200
    // One entry per command, in issue order. None = a write acknowledgement,
    // whose payload is don't-care; Some(v) = a read that must return v.
    val expected = mutable.Queue[Option[BigInt]]()
    val golden = mutable.Map[BigInt, BigInt]()

    // consumer: sometimes stalls, to prove the response FIFO bound holds
    var got = 0
    var mismatches = 0
    val checker = fork {
      while (true) {
        dut.io.rsp.ready #= rnd.nextInt(100) < 60
        dut.clockDomain.waitSampling()
        if (dut.io.rsp.valid.toBoolean && dut.io.rsp.ready.toBoolean) {
          val d = dut.io.rsp.payload.data.toBigInt
          expected.dequeue() match {
            case Some(want) if d != want =>
              println(f"MISMATCH at response $got: got 0x$d%x want 0x$want%x")
              mismatches += 1
            case _ => // write ack, or a matching read
          }
          got += 1
        }
      }
    }

    def issue(addrWord: Int, isWrite: Boolean, data: BigInt, mask: BigInt): Unit = {
      dut.io.cmd.valid #= true
      dut.io.cmd.payload.addr #= BigInt(addrWord) << WORD_SHIFT
      dut.io.cmd.payload.write #= isWrite
      dut.io.cmd.payload.data #= data
      dut.io.cmd.payload.mask #= mask
      dut.clockDomain.waitSamplingWhere(dut.io.cmd.ready.toBoolean)
      dut.io.cmd.valid #= false
    }

    // 1. write a block, full-line (keep-mask all zero = write every byte)
    for (i <- 0 until N) {
      golden(BigInt(i)) = word(i)
      expected.enqueue(None)
      issue(i, isWrite = true, word(i), BigInt(0))
    }

    // 2. a masked write: keep the low 16 bytes, replace the top 16
    val maskedAddr = 5
    val keepMask = (BigInt(1) << (WORD_BYTES / 2)) - 1        // 1 = keep
    val newData = BigInt("A5", 16) * ((BigInt(1) << DATA_W) - 1) / 255
    expected.enqueue(None)
    issue(maskedAddr, isWrite = true, newData, keepMask)
    val oldV = golden(BigInt(maskedAddr))
    val lowMask = (BigInt(1) << (DATA_W / 2)) - 1
    golden(BigInt(maskedAddr)) = (oldV & lowMask) | (newData & ~lowMask)

    // 3. read everything back
    for (i <- 0 until N) {
      expected.enqueue(Some(golden(BigInt(i))))
      issue(i, isWrite = false, 0, BigInt(0))
    }

    // 4. INTERLEAVED reads and writes.
    //
    // Phases 1-3 issue all writes and then all reads, so a read and a write are
    // never in flight together -- and that is precisely the case that breaks.
    // The controller acknowledges a write the cycle it accepts it, while read
    // data comes back tens of cycles later, so a write issued AFTER a read will
    // have its acknowledgement ready first. The adapter has to hold it back:
    // LruCacheCore matches responses to commands by ORDER, and one response out
    // of place makes it install returned data into the wrong miss.
    //
    // The `expected` queue is in ISSUE order, so a write ack overtaking a read
    // lands where `Some(value)` is expected and the mismatch is caught.
    val interleaved = 80
    for (i <- 0 until interleaved) {
      if (i % 2 == 0) {
        // read a line written in phase 1 -- data must be the golden value
        val a = i % N
        expected.enqueue(Some(golden(BigInt(a))))
        issue(a, isWrite = false, 0, BigInt(0))
      } else {
        // write a line nothing reads back afterwards, so ordering is the only
        // thing under test here
        val a = N + i
        expected.enqueue(None)
        issue(a, isWrite = true, word(a), BigInt(0))
      }
    }

    // N writes + 1 masked write + N reads + the interleaved phase, each owed
    // exactly one response
    val totalRsp = N + 1 + N + interleaved

    // drain
    var guard = 0
    while (got < totalRsp && guard < 200000) { dut.clockDomain.waitSampling(); guard += 1 }

    println(s"writes accepted=$acceptedWrites reads accepted=$acceptedReads returned=$returned")
    println(s"responses checked=$got/$totalRsp mismatches=$mismatches")

    def fail(m: String): Unit = { println(s"FAIL: $m"); simFailure(m) }
    if (got != totalRsp) fail(s"expected $totalRsp responses, got $got (data lost?)")
    if (mismatches != 0) fail(s"$mismatches data mismatches")
    if (returned != acceptedReads) fail("read responses lost")
    println("PASS: CacheToDdr2Adapter — data, ordering (including reads and writes " +
            "in flight together), byte enables, per-command responses (writes " +
            "included) and the FIFO bound all hold")
  }
}
