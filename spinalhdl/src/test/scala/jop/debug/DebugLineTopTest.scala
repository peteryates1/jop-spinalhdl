// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.debug

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.sim._
import jop.config._
import jop.system.JopTop
import jop.utils.{JopFileLoader, JopSimDefaults}

/**
 * The debugger's own serial line at the pins of the whole top (status item
 * 242): a question in at `dbg_rxd`, bit by bit, its answer out at `dbg_txd`,
 * and nothing of either on the console. DebugLineTest has the pins' places.
 */
class DebugLineTopTest extends AnyFunSuite {

  private def crc(bytes: Seq[Int]): Int = bytes.foldLeft(0) { (c, b) =>
    (0 until 8).foldLeft(c ^ b)((x, _) => if ((x & 1) != 0) (x >> 1) ^ 0x8c else x >> 1)
  }
  private def frame(kind: Int, core: Int, data: Int*): Seq[Int] = {
    val body = Seq(kind, 0, data.size, core) ++ data
    0xa5 +: body :+ crc(body)
  }

  test("a question on the debugger's own line is answered there, and the console hears nothing of it") {
    val config = {
      val c = JopConfig.wukongBramFull
      c.copy(systems = c.systems.map(s => s.copy(coreConfig = s.coreConfig.copy(
        debug = Some(DebugConfig(console = false, part = Some("PICO_UART0")))))))
    }
    val bit = (config.system.clkFreq.toLong / config.system.coreConfigs.head.uartBaudRate).toInt
    JopSimDefaults.config
      .withConfig(SpinalConfig(defaultClockDomainFrequency = FixedFrequency(100 MHz)))
      .compile(JopTop(config = config, romInit = JopFileLoader.loadMicrocodeRom(MicrocodePaths.simulationRom),
        ramInit = JopFileLoader.loadStackRam(MicrocodePaths.simulationRam),
        mainMemInit = Some(Seq.fill(16384)(BigInt(0))), mainMemSize = 65536, simulation = true))
      .doSim { dut =>
        val (rxd, txd) = (dut.io.dbg_rxd.get, dut.io.dbg_txd.get)
        rxd #= true
        dut.io.ser_rxd #= true
        dut.clockDomain.forkStimulus(10)
        dut.clockDomain.waitSampling(20)
        var consoleFell = false
        val heard = scala.collection.mutable.Buffer[Int]()
        fork { while (true) { dut.clockDomain.waitSampling(); consoleFell ||= !dut.io.ser_txd.toBoolean } }
        fork {
          while (true) {
            dut.clockDomain.waitSamplingWhere(!txd.toBoolean)
            dut.clockDomain.waitSampling(bit + bit / 2)
            heard += (0 until 8).map { i =>
              val b = if (txd.toBoolean) 1 << i else 0
              dut.clockDomain.waitSampling(bit)
              b
            }.sum
          }
        }
        def ask(kind: Int, core: Int): Seq[Int] = {
          heard.clear()
          for (b <- frame(kind, core)) {
            for (level <- false +: (0 until 8).map(i => (b >> i & 1) == 1) :+ true) {
              rxd #= level
              dut.clockDomain.waitSampling(bit)
            }
          }
          dut.clockDomain.waitSampling(40 * 10 * bit)
          heard.toSeq
        }
        consoleFell = false
        assert(ask(DebugMsgType.PING, 0) == frame(0x88, 0), "are you there")
        val info = ask(DebugMsgType.QUERY_INFO, 0)
        assert(info.take(2) == Seq(0xa5, 0x87) && crc(info.slice(1, info.size - 1)) == info.last, info)
        assert(!consoleFell, "the console's line moved")
      }
  }
}
