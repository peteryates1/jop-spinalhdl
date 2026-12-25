// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spinal.lib.bus.regif.{AccessType, SymbolName}

import jop.utils.JopSimDefaults

/**
 * RegIf registers on JOP's I/O bus (status item 220, step 3.3): JopIoBusInterface.
 *
 * JOP's bus asks for what RegIf's other adapters do not give:
 *  - a read is answered IN the cycle of its strobe, and that answer is final
 *    (item 68: BmbMemoryController latches it once and never asks again);
 *  - a strobe lasts one cycle, and only a strobe may have an effect: the
 *    address lines carry other devices' accesses the rest of the time;
 *  - there is no wait state, so a RegIf block that needs one is refused.
 */
class JopIoBusInterfaceTest extends AnyFunSuite {

  /** One register of each kind a JOP device uses. */
  class Regs extends Component {
    val io = new Bundle {
      val bus = slave(JopIoBus(4))
      val inputs = in Bits(8 bits)
      val event = in Bool()
      val count = in Bool()
      val rx = slave(Stream(Bits(32 bits)))
      val rw = out Bits(32 bits)
      val go = out Bool()
      val secret = out Bits(16 bits)
      val tx = master(Flow(Bits(32 bits)))
    }
    val busif = JopIoBusInterface(io.bus)
    val RW = busif.newReg(doc = "read and write")
    val rwWord = RW.field(Bits(32 bits), AccessType.RW, 0x1234, "a word")
    io.rw := rwWord
    val RO = busif.newReg(doc = "read only")
    val inputs = RO.field(Bits(8 bits), AccessType.RO, "the input")
    inputs := io.inputs
    val STICKY = busif.newReg(doc = "write one to clear")
    val sticky = STICKY.field(Bool(), AccessType.W1C, "an event")
    when(io.event)(sticky := True)
    val TALLY = busif.newReg(doc = "read clears")
    val tally = TALLY.field(UInt(8 bits), AccessType.RC, "events since the last read")
    when(io.count)(tally := tally + 1)
    val CMD = busif.newReg(doc = "a command")
    val go = CMD.field(Bool(), AccessType.W1P, "go")
    io.go := go
    val SECRET = busif.newReg(doc = "write only")
    val secret = SECRET.field(Bits(16 bits), AccessType.WO, "reads as 0")
    io.secret := secret
    val RXD = busif.newRdFifo(doc = "a read pops")
    RXD.field(32, "data")("rxd")
    RXD.bus << io.rx
    val TXD = busif.newWrFifo(doc = "a write pushes")
    TXD.field(32, "data")("txd")
    io.tx << TXD.bus
    val SPLIT = busif.newRegAt(4 * 10, doc = "two fields and a gap")
    val low = SPLIT.field(UInt(4 bits), AccessType.RW, 3, "low")
    val high = SPLIT.fieldAt(12, UInt(4 bits), AccessType.RW, 5, "high")
  }

  private lazy val compiled = JopSimDefaults.config.compile(new Regs)

  /** Drives the bus as BmbMemoryController does: one-cycle strobes, the read
    * data taken in the strobe's own cycle. */
  private class Driver(dut: Regs) {
    val bus = dut.io.bus
    dut.clockDomain.forkStimulus(10)
    bus.rd #= false; bus.wr #= false; bus.addr #= 0; bus.wrData #= 0
    dut.io.inputs #= 0; dut.io.event #= false; dut.io.count #= false
    dut.io.rx.valid #= false; dut.io.rx.payload #= 0
    dut.clockDomain.waitSampling(2)

    def read(a: Int): Long = {
      sleep(1)
      bus.addr #= a; bus.rd #= true
      sleep(1)                       // combinational: before the next edge
      val v = bus.rdData.toLong
      dut.clockDomain.waitSampling()
      sleep(1); bus.rd #= false
      v
    }
    def write(a: Int, v: Long): Unit = {
      sleep(1)
      bus.addr #= a; bus.wrData #= v; bus.wr #= true
      dut.clockDomain.waitSampling()
      sleep(1); bus.wr #= false
    }
  }

  private def sim(name: String)(body: (Regs, Driver) => Unit): Unit =
    test(name) { compiled.doSim(name.replaceAll("\\W+", "_"), seed = JopSimDefaults.seed()) { dut => body(dut, new Driver(dut)) } }

  sim("a read is answered in its own cycle, at the device's word address") { (dut, d) =>
    assert(d.read(0) == 0x1234L)                 // the reset value
    d.write(0, 0xdeadbeefL)
    assert(d.read(0) == 0xdeadbeefL)
    dut.io.inputs #= 0xa5
    assert(d.read(1) == 0xa5L)
    assert(d.read(10) == 0x5003L)                // word 10, RegIf's byte 40
    d.write(10, 0xffffffffL)
    assert(d.read(10) == 0xf00fL)                // and only its fields are there
    assert(d.read(0) == 0xdeadbeefL)
  }

  sim("an address no register has reads 0, and a write to it does nothing") { (dut, d) =>
    for (a <- Seq(8, 9, 11, 15)) { d.write(a, 0xffffffffL); assert(d.read(a) == 0, s"word $a") }
    assert(d.read(0) == 0x1234L)
  }

  sim("a sticky bit is set by the hardware and cleared by writing one") { (dut, d) =>
    dut.io.event #= true; dut.clockDomain.waitSampling(); sleep(1); dut.io.event #= false
    assert(d.read(2) == 1); assert(d.read(2) == 1)
    d.write(2, 0); assert(d.read(2) == 1)
    d.write(2, 1); assert(d.read(2) == 0)
  }

  // The driver's read-then-clear: an event landing on the clear itself is a new
  // one, and must still be there afterwards.
  sim("an event in the cycle of its own clear is not lost") { (dut, d) =>
    dut.io.event #= true; dut.clockDomain.waitSampling(); sleep(1); dut.io.event #= false
    dut.io.event #= true; d.write(2, 1); dut.io.event #= false
    assert(d.read(2) == 1)
    d.write(2, 1); assert(d.read(2) == 0)
  }

  sim("a read-clears field is cleared once, by a read strobe at its own address") { (dut, d) =>
    dut.io.count #= true; dut.clockDomain.waitSampling(3); sleep(1); dut.io.count #= false
    // The address alone, with no strobe -- another device's access -- does nothing.
    d.bus.addr #= 3; dut.clockDomain.waitSampling(4)
    // Nor does a read or a write elsewhere.
    d.read(0); d.write(0, 7)
    assert(d.read(3) == 3)
    assert(d.read(3) == 0)
  }

  sim("a command bit pulses for one cycle") { (dut, d) =>
    var high = 0
    dut.clockDomain.onSamplings { if (dut.io.go.toBoolean) high += 1 }
    d.write(4, 1); dut.clockDomain.waitSampling(5)
    assert(high == 1, s"go was high for $high cycles")
    d.write(4, 0); dut.clockDomain.waitSampling(5)
    assert(high == 1)
    assert(d.read(4) == 0)
  }

  sim("a write-only field reads 0") { (dut, d) =>
    d.write(5, 0xbeef)
    assert(d.read(5) == 0)
    assert(dut.io.secret.toLong == 0xbeef)
  }

  sim("a read pops a FIFO once, and gives the entry it popped") { (dut, d) =>
    // Item 68's failure, on this bus: the entry AFTER the one popped.
    var popped = 0
    dut.clockDomain.onSamplings { if (dut.io.rx.valid.toBoolean && dut.io.rx.ready.toBoolean) popped += 1 }
    for (i <- 1 to 4) {
      dut.io.rx.valid #= true; dut.io.rx.payload #= 0x100 + i
      assert(d.read(6) == 0x100 + i)
      assert(popped == i, s"$popped pops after $i reads")
    }
    dut.io.rx.valid #= true
    d.bus.addr #= 6; dut.clockDomain.waitSampling(5)
    assert(popped == 4, "the address alone popped it")
  }

  sim("a write pushes a FIFO once") { (dut, d) =>
    val got = scala.collection.mutable.ArrayBuffer[Long]()
    dut.clockDomain.onSamplings { if (dut.io.tx.valid.toBoolean) got += dut.io.tx.payload.toLong }
    d.write(7, 11); d.write(7, 22); dut.clockDomain.waitSampling(3)
    assert(got == Seq(11L, 22L))
  }

  // ---- What this bus cannot do is refused, when the design is elaborated ----

  private def refused(body: JopIoBusInterface => Unit): String = {
    class Bad extends Component {
      val bus = slave(JopIoBus(2))
      body(JopIoBusInterface(bus))
    }
    def causes(t: Throwable): Seq[String] = if (t == null) Nil else String.valueOf(t.getMessage) +: causes(t.getCause)
    val dir = java.nio.file.Files.createTempDirectory("jopiobus").toString
    causes(intercept[Throwable](SpinalConfig(targetDirectory = dir).generateVerilog(new Bad))).mkString(" / ")
  }

  test("a RAM is refused: its data come a cycle late, and the bus has no wait") {
    val m = refused(b => b.newRAM(8, "a table"))
    assert(m.contains("RAM") && m.contains("read cycle"), m)
  }

  test("a halt is refused: the bus has no wait") {
    assert(refused(_.readHalt()).contains("wait"))
    assert(refused(_.writeHalt()).contains("wait"))
  }

  test("a register outside the device's window is refused") {
    val m = refused { b =>
      for (i <- 0 until 5) b.createReg(s"r$i", 4 * i, "").field(Bits(32 bits), AccessType.RW)(SymbolName(s"f$i"))
    }
    assert(m.contains("r4") && m.contains("4 words"), m)
  }

  // RegIf's own check misses this one: createReg records its running pointer
  // (`attachAddr(regPtr)`), not the address it was given.
  test("two registers at one address are refused") {
    val m = refused { b =>
      val A = b.newRegAt(8, "a"); A.field(Bits(32 bits), AccessType.RW)(SymbolName("fa"))
      val B = b.newRegAt(8, "b"); B.field(Bits(32 bits), AccessType.RW)(SymbolName("fb"))
    }
    assert(m.contains("A") && m.contains("B") && m.contains("word 2"), m)
  }
}
