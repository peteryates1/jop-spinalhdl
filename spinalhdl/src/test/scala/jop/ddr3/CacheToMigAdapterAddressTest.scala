// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package jop.ddr3

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.sim._
import jop.utils.JopSimDefaults

import scala.collection.mutable

/**
 * Does every line of the memory have a place of its own in the DDR3 chip?
 * (status item 236)
 *
 * The adapter handed the MIG byte addresses, and the MIG counts 16-bit words:
 * a 256 MB chip was used as 128 MB, its upper half lying on its lower. A
 * program is wrong only when its live data passes the middle, so nothing here
 * saw it from the first DDR3 build until MemSoak filled a board's memory.
 *
 * PROVED RED 2026-12-29 on the adapter as it was: see the item's journal.
 */
class CacheToMigAdapterAddressTest extends AnyFunSuite {
  private val AddrWidth = 28

  /** The address each write reaches the MIG with, by the byte address it was asked for. */
  private def appAddrs(bytes: Seq[BigInt]): Map[BigInt, BigInt] = {
    val seen = mutable.ArrayBuffer[BigInt]()
    JopSimDefaults.config.compile(new CacheToMigAdapter(AddrWidth)).doSim("addresses") { dut =>
      dut.io.cmd.valid #= false
      dut.io.rsp.ready #= true
      dut.io.app_rdy #= true
      dut.io.app_wdf_rdy #= true
      dut.io.app_rd_data #= 0
      dut.io.app_rd_data_valid #= false
      dut.clockDomain.forkStimulus(10)
      dut.clockDomain.waitSampling(5)
      dut.clockDomain.onSamplings { if (dut.io.app_en.toBoolean && dut.io.app_rdy.toBoolean) seen += dut.io.app_addr.toBigInt }
      for (b <- bytes) {
        dut.io.cmd.valid #= true
        dut.io.cmd.payload.addr #= b
        dut.io.cmd.payload.write #= true
        dut.io.cmd.payload.wdata #= 0
        dut.io.cmd.payload.wmask #= 0
        dut.clockDomain.waitSamplingWhere(dut.io.cmd.ready.toBoolean)
      }
      dut.io.cmd.valid #= false
      dut.clockDomain.waitSampling(50)
    }
    assert(seen.size == bytes.size)
    bytes.zip(seen).toMap
  }

  // Each address bit alone, the first and last lines, and the middle's two sides.
  private val lines: Seq[BigInt] =
    (Seq(BigInt(0), MigAddress.bytes - 16, MigAddress.bytes / 2 - 16, MigAddress.bytes / 2 + 16) ++
      (4 until AddrWidth).map(BigInt(1) << _)).distinct

  test("the chip holds what the address can name") {
    assert(MigAddress.bytes == (BigInt(1) << AddrWidth))
  }

  test("every line of the memory is its own line of the chip") {
    val at = appAddrs(lines)
    val shared = at.toSeq.groupBy(x => MigAddress.line(x._2)).filter(_._2.size > 1)
      .map { case (l, xs) => s"line $l of the chip is ${xs.map(x => "0x" + x._1.toString(16)).sorted.mkString(" and ")}" }
    assert(shared.isEmpty, shared.toSeq.sorted.mkString("\n", "\n", ""))
  }

  test("lines that follow each other in memory do so in the chip") {
    val at = appAddrs(lines)
    for ((byte, app) <- at) assert(MigAddress.line(app) == byte / 16, s"byte 0x${byte.toString(16)}: app_addr 0x${app.toString(16)}")
  }
}
