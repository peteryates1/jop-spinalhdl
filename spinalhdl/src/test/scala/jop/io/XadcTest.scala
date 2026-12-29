// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.sim._

import hw.periph.{XadcReader, XadcSensor}
import jop.utils.JopSimDefaults

/**
 * The FPGA's temperature and voltage sensor (status item 238): the reader, against a model
 * of the sensor's register port (UG480, chapter 3), and the device that shows what it reads.
 */
class XadcTest extends AnyFunSuite {
  import XadcTest._

  private lazy val reader = JopSimDefaults.config.compile(XadcReader(slot = SLOT, patience = PATIENCE))
  private lazy val device = JopSimDefaults.config.compile(Xadc())

  /** The sensor's port: answers a read `latency` cycles after it is asked, or not at all
    * while JTAG has it `locked`. A second read before the first is answered is a fault. */
  private class Sensor(dut: XadcReader) {
    val registers = scala.collection.mutable.Map[Int, Int]().withDefaultValue(0xDEAD)
    var latency = 4
    var locked = false
    /** Loses the next read, as a port that locks under it does. */
    var lose = false
    var reads = 0
    var overlapped = 0
    var whileLocked = 0
    private var due = -1
    private var asked = 0

    dut.clockDomain.forkStimulus(10)
    dut.port.dataReady #= false; dut.port.data #= 0; dut.port.locked #= false
    dut.clockDomain.onSamplings {
      val enable = dut.port.enable.toBoolean
      val address = dut.port.address.toInt
      val answer = due == 0
      if (due >= 0) due -= 1
      if (enable) {
        if (due >= 0) overlapped += 1
        if (locked) whileLocked += 1
        reads += 1
        asked = address
        if (lose) lose = false else if (!locked) due = latency
      }
      if (locked) due = -1
      dut.port.locked #= locked
      dut.port.dataReady #= answer
      dut.port.data #= (if (answer) registers(asked) else 0x5555)
    }
    def set(values: Seq[Int], flags: Int): Unit = {
      for ((a, v) <- ADDRESSES.zip(values)) registers(a) = v
      registers(0x3F) = flags
    }
    def wait(n: Int): Unit = dut.clockDomain.waitSampling(n)
    def round(): Unit = wait(9 * (SLOT + latency + 4) + SLOT)
    def read: Seq[Int] = dut.readings.values.map(_.toInt).toSeq
  }

  private def sim(name: String)(body: (XadcReader, Sensor) => Unit): Unit =
    test(name) { reader.doSim(name.replaceAll("\\W+", "_"), seed = JopSimDefaults.seed()) { dut => body(dut, new Sensor(dut)) } }

  sim("each register is read into its own place, and kept up to date") { (dut, s) =>
    s.set(FIRST, 0); s.round()
    assert(s.read == FIRST.map(_ >> 4))
    s.set(FIRST.map(_ ^ 0xFFFF), 0); s.round()
    assert(s.read == FIRST.map(v => (v ^ 0xFFFF) >> 4))
    assert(s.overlapped == 0)
  }

  sim("it is ready when every value has been read, and not before") { (dut, s) =>
    s.set(FIRST, 0)
    var early = false
    for (_ <- 0 until 9 * (SLOT + 8) + SLOT) {
      s.wait(1)
      if (dut.readings.ready.toBoolean && s.reads < 9) early = true
    }
    assert(!early && dut.readings.ready.toBoolean)
  }

  sim("each alarm is its own bit of the flags") { (dut, s) =>
    val r = dut.readings
    for ((bit, alarm) <- Seq(0 -> r.hot, 1 -> r.vccintBad, 2 -> r.vccauxBad, 3 -> r.overTemperature, 4 -> r.vccbramBad)) {
      s.set(FIRST, 1 << bit); s.round()
      val on = Seq(r.hot, r.vccintBad, r.vccauxBad, r.overTemperature, r.vccbramBad).filter(_.toBoolean)
      assert(on == Seq(alarm), s"bit $bit")
    }
  }

  sim("a late answer is waited for, and goes to the register that was asked") { (dut, s) =>
    s.set(FIRST, 0)
    s.latency = 5 * SLOT; s.round()
    assert(s.overlapped == 0 && s.read == FIRST.map(_ >> 4))
  }

  sim("nothing is asked while JTAG has the port, and it goes on after") { (dut, s) =>
    s.set(FIRST, 0); s.round()
    s.locked = true; s.wait(6 * SLOT)
    // One may be asked in the cycles before it sees the lock.
    assert(s.whileLocked <= 1)
    val before = s.reads
    s.wait(20 * SLOT); assert(s.reads == before)
    s.set(FIRST.map(_ ^ 0xFFFF), 0)
    s.locked = false; s.round()
    assert(s.read == FIRST.map(v => (v ^ 0xFFFF) >> 4))
  }

  // The MIG's own monitor waits for ever here, and its temperature stands still.
  sim("a lost answer does not stop it") { (dut, s) =>
    s.set(FIRST, 0); s.round()
    s.lose = true
    s.set(FIRST.map(_ ^ 0xFFFF), 0)
    s.wait(PATIENCE); s.round()
    assert(!s.lose && s.read == FIRST.map(v => (v ^ 0xFFFF) >> 4))
  }

  test("the codes are the sensor's") {
    assert(XadcSensor.temperatureCode(125) == 0xCA3)       // UG480's own example
    assert(XadcSensor.supplyCode(1.0) == 0x555 && XadcSensor.supplyCode(1.8) == 0x999)
    assert(XadcSensor.divider(100000000) == 4 && XadcSensor.divider(104000001) == 5 && XadcSensor.divider(20000000) == 2)
    for (hz <- Seq(BigInt(1000000), BigInt(27000000) * 255)) intercept[IllegalArgumentException](XadcSensor.divider(hz))
  }

  test("the shutdown is on: its limit is armed, and its signal not turned off") {
    val r = XadcSensor.setup(100000000).toMap
    assert(r(0x53) == 0xCA33)
    assert((r(0x41) & 0x010F) == 0)          // shutdown, temperature, VCCINT, VCCAUX, VCCBRAM
    assert((r(0x41) >> 12) == 2 && (r(0x41) & 0xF0) == 0xF0)
    // Every value the reader takes is in the sequence, and averaged as the MIG asks.
    for (a <- Seq(0, 1, 2, 6)) assert((r(0x48) >> (a + 8) & 1) == 1 && (r(0x4A) >> (a + 8) & 1) == 1, a)
    assert((r(0x40) >> 12) == 1)
  }

  test("the device shows each reading in its register, and the alarms in STATUS") {
    device.doSim("device", seed = JopSimDefaults.seed()) { dut =>
      dut.clockDomain.forkStimulus(10)
      dut.ioBus.rd #= false; dut.ioBus.wr #= false; dut.ioBus.addr #= 0; dut.ioBus.wrData #= 0
      val r = dut.io.readings
      val status = Seq(r.ready, r.hot, r.overTemperature, r.vccintBad, r.vccauxBad, r.vccbramBad)
      for ((v, i) <- r.values.zipWithIndex) v #= 0x801 + 0x10 * i
      status.foreach(_ #= false)
      dut.clockDomain.waitSampling(5)
      def read(a: Int): Long = {
        sleep(2); dut.ioBus.addr #= a; dut.ioBus.rd #= true
        sleep(1); val v = dut.ioBus.rdData.toLong
        dut.clockDomain.waitSampling(); sleep(2); dut.ioBus.rd #= false
        v
      }
      for (i <- 0 until 8) assert(read(i) == 0x801 + 0x10 * i, s"register $i")
      assert(read(8) == 0)
      for ((flag, i) <- status.zipWithIndex) {
        status.foreach(_ #= false); flag #= true
        dut.clockDomain.waitSampling(2)
        assert(read(8) == (1 << i), s"STATUS bit $i")
      }
    }
  }
}

object XadcTest {
  val SLOT = 10
  val PATIENCE = 200
  /** Restated on purpose, from UG480's table 3-1, in the order the device has them. */
  val ADDRESSES = Seq(0x00, 0x20, 0x01, 0x25, 0x02, 0x26, 0x06, 0x27)
  val FIRST = Seq(0x9FA3, 0xA0B4, 0x55C5, 0x54D6, 0x99E7, 0x98F8, 0x5509, 0x541A)
}
