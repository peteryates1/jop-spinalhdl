// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import org.scalatest.funsuite.AnyFunSuite
import scala.collection.mutable.ArrayBuffer
import spinal.core._
import spinal.core.sim._
import spinal.lib.bus.amba3.apb.Apb3

import hw.periph.{Apb3RegisterBus, RegisterBus, RegisterDevice, Uart}
import jop.utils.JopSimDefaults

/**
 * The peripherals that take their bus as a parameter (status item 220, step
 * 3.6, part 2), on both buses there are: JOP's I/O bus, which answers a read in
 * its one cycle, and APB3, whose RegIf adapter samples the data in the setup
 * cycle and pops a FIFO in the next. A driver relies on the same registers, and
 * so does every test here, whichever bus it is.
 *
 * GpioTest has the GPIO's behaviour in full, on JOP's bus.
 */
class PeripheralBusTest extends AnyFunSuite {
  import PeripheralBusTest._

  /** A bus as its master drives it. */
  private trait Bus { def read(word: Int): Long; def write(word: Int, v: Long): Unit }

  private def driver(port: Any, cd: ClockDomain): Bus = port match {
    case b: JopIoBus =>
      b.rd #= false; b.wr #= false; b.addr #= 0; b.wrData #= 0
      new Bus {
        def read(w: Int): Long = {
          sleep(1); b.addr #= w; b.rd #= true; sleep(1)
          val v = b.rdData.toLong
          cd.waitSampling(); sleep(1); b.rd #= false; v
        }
        def write(w: Int, v: Long): Unit = {
          sleep(1); b.addr #= w; b.wrData #= v; b.wr #= true
          cd.waitSampling(); sleep(1); b.wr #= false
        }
      }
    case b: Apb3 =>
      b.PSEL #= 0; b.PENABLE #= false; b.PWRITE #= false; b.PADDR #= 0; b.PWDATA #= 0
      new Bus {
        private def access(w: Int, write: Boolean, v: Long): Long = {
          sleep(1); b.PADDR #= 4 * w; b.PWRITE #= write; b.PWDATA #= v; b.PSEL #= 1; b.PENABLE #= false
          cd.waitSampling(); sleep(1); b.PENABLE #= true
          sleep(1); assert(b.PREADY.toBoolean)
          val r = b.PRDATA.toLong
          cd.waitSampling(); sleep(1); b.PSEL #= 0; b.PENABLE #= false
          r
        }
        def read(w: Int): Long = access(w, write = false, 0)
        def write(w: Int, v: Long): Unit = access(w, write = true, v)
      }
  }

  /** The far end of the line, by the clock alone: 8N1 at `bit` cycles a bit. */
  private class FarEnd(txd: Bool, rxd: Bool, cd: ClockDomain, bit: Int) {
    val heard = ArrayBuffer[Int]()
    var badStops = 0
    var lastStopEnds = 0L
    rxd #= true
    fork {
      while (true) {
        cd.waitSamplingWhere(!txd.toBoolean)
        cd.waitSampling(bit / 2)
        assert(!txd.toBoolean, "a start bit shorter than half a bit")
        var v = 0
        for (i <- 0 until 8) { cd.waitSampling(bit); if (txd.toBoolean) v |= 1 << i }
        cd.waitSampling(bit)
        if (txd.toBoolean) heard += v else badStops += 1
        lastStopEnds = simTime() + (bit - bit / 2) * 10L
      }
    }
    def send(v: Int, stop: Boolean = true): Unit = {
      for (b <- false +: (0 until 8).map(i => ((v >> i) & 1) == 1) :+ stop) { rxd #= b; cd.waitSampling(bit) }
      rxd #= true
    }
  }

  private def onBothBuses(name: String)(body: (UartPort, Bus, FarEnd, ClockDomain) => Unit): Unit =
    for ((bus, compiled) <- Seq("JOP's bus" -> jopUart, "APB3" -> apbUart))
      test(s"UART on $bus: $name") {
        compiled().doSim(s"$name on $bus".replaceAll("\\W+", "_"), seed = JopSimDefaults.seed()) { dut =>
          val port = dut.asInstanceOf[Component with UartPort]
          // A fault can leave a driver polling for what never comes: fail, not hang.
          SimTimeout(10L * BIT * 20000)
          dut.clockDomain.forkStimulus(10)
          val b = driver(port.busPort, dut.clockDomain)
          val far = new FarEnd(port.txd, port.rxd, dut.clockDomain, BIT)
          dut.clockDomain.waitSampling(20)
          body(port, b, far, dut.clockDomain)
        }
      }

  onBothBuses("what is written goes out, in order, and TX_IDLE waits for the last stop bit") { (dut, bus, far, cd) =>
    assert((bus.read(STATUS) & TX_IDLE) != 0)
    val bytes = Seq(0x55, 0x00, 0xff, 0xa3, 0x01, 0x80, 0x0d, 0x0a, 0x7e, 0xc5)
    for (b <- bytes) { while ((bus.read(STATUS) & TX_READY) == 0) {}; bus.write(TXDATA, b) }
    assert((bus.read(STATUS) & TX_IDLE) == 0)
    while ((bus.read(STATUS) & TX_IDLE) == 0) {}
    val idleAt = simTime()
    cd.waitSampling(BIT)
    assert(far.heard == bytes && far.badStops == 0)
    assert(idleAt >= far.lastStopEnds, s"idle ${far.lastStopEnds - idleAt} before the stop bit ended")
    assert(idleAt - far.lastStopEnds < 2 * BIT * 10)
  }

  onBothBuses("what arrives is read, in order, by a driver that polls") { (dut, bus, far, cd) =>
    val bytes = (0 until 40).map(i => (i * 37 + 11) & 0xff)
    fork { for (b <- bytes) far.send(b) }
    val got = for (_ <- bytes) yield { while ((bus.read(STATUS) & RX_VALID) == 0) {}; bus.read(RXDATA).toInt }
    assert(got == bytes)
    assert((bus.read(STATUS) & (RX_VALID | OVERRUN | FRAMING)) == 0)
  }

  // A read that begins before the byte is there and ends after. RegIf's APB3
  // samples the data in one cycle and pops the FIFO in the next: popped then,
  // the byte would be gone and nobody would have seen it.
  onBothBuses("a read as a byte arrives does not lose it") { (dut, bus, far, cd) =>
    var early, taken = 0
    for (offset <- 0 until 3 * BIT) {
      val b = 0x41 + offset % 64
      fork(far.send(b))
      cd.waitSampling(8 * BIT + offset)      // from the last data bits to past the stop bit
      val blind = bus.read(RXDATA).toInt & 0xff
      cd.waitSampling(3 * BIT)
      val still = (bus.read(STATUS) & RX_VALID) != 0
      if (still) { early += 1; assert(bus.read(RXDATA).toInt == b, s"offset $offset") }
      else { taken += 1; assert(blind == b, s"offset $offset: the byte $b was taken by a read that returned $blind") }
      cd.waitSampling(BIT)
    }
    assert(early > BIT / 2 && taken > BIT / 2, s"the sweep missed the arrival: $early early, $taken taken")
  }

  onBothBuses("a byte with no room is lost and says so, and the ones before it are kept") { (dut, bus, far, cd) =>
    for (i <- 0 until DEPTH + 3) far.send(0x30 + i)
    cd.waitSampling(2 * BIT)
    assert((bus.read(STATUS) & OVERRUN) != 0)
    val got = Iterator.continually(()).takeWhile(_ => (bus.read(STATUS) & RX_VALID) != 0).map(_ => bus.read(RXDATA).toInt).toList
    assert(got == (0 until got.size).map(0x30 + _) && got.size >= DEPTH, got)
    bus.write(STATUS, OVERRUN); assert((bus.read(STATUS) & OVERRUN) == 0)
  }

  onBothBuses("a missing stop bit says so, and the next byte is read") { (dut, bus, far, cd) =>
    far.send(0x3c, stop = false); cd.waitSampling(12 * BIT)
    assert((bus.read(STATUS) & FRAMING) != 0)
    while ((bus.read(STATUS) & RX_VALID) != 0) bus.read(RXDATA)
    bus.write(STATUS, FRAMING); assert((bus.read(STATUS) & FRAMING) == 0)
    far.send(0x3d); cd.waitSampling(BIT)
    assert(bus.read(RXDATA).toInt == 0x3d)
  }

  // spinal.lib's UartCtrl throws the bytes away here.
  onBothBuses("it sends while the receive line is held low") { (dut, bus, far, cd) =>
    dut.rxd #= false; cd.waitSampling(20 * BIT)
    for (b <- Seq(0x48, 0x69)) bus.write(TXDATA, b)
    cd.waitSampling(25 * BIT)
    assert(far.heard == Seq(0x48, 0x69))
  }

  onBothBuses("the divider sets the bit rate") { (dut, bus, far, cd) =>
    bus.write(DIVIDER, DIVIDER_RESET * 2 + 1)      // half the rate
    assert(bus.read(DIVIDER) == DIVIDER_RESET * 2 + 1)
    cd.waitSampling(4 * BIT)
    bus.write(TXDATA, 0xf0)                        // start and four zeros: five bit times low
    cd.waitSamplingWhere(!dut.txd.toBoolean); val from = simTime()
    cd.waitSamplingWhere(dut.txd.toBoolean)
    assert((simTime() - from) / 10 == 5 * 2 * BIT)
  }

  onBothBuses("it interrupts while an enabled condition holds, and not otherwise") { (dut, bus, far, cd) =>
    assert(!dut.irq.toBoolean)
    bus.write(INT_ENABLE, 1); cd.waitSampling(2); assert(!dut.irq.toBoolean)
    far.send(0x21); cd.waitSampling(BIT); assert(dut.irq.toBoolean)
    bus.read(RXDATA); cd.waitSampling(3); assert(!dut.irq.toBoolean)
    bus.write(INT_ENABLE, 2); cd.waitSampling(2); assert(dut.irq.toBoolean)
    for (i <- 0 to DEPTH + 1) bus.write(TXDATA, i)
    cd.waitSampling(2); assert(!dut.irq.toBoolean, "TX_READY with the FIFO full")
  }

  test("the divider for a baud rate is the nearest there is") {
    import spinal.core.IntToBuilder
    assert(Uart.divider(50 MHz, 1000000) == 5)     // 6.25 -> 6
    assert(Uart.divider(40 MHz, 1000000) == 4)
    assert(Uart.divider(40 MHz, 115200) == 42)     // 43.4 -> 43
  }

  // The GPIO, on APB3: GpioTest's registers and its interrupt, over the other bus.
  test("GPIO on APB3: its registers, its pins and its interrupt") {
    JopSimDefaults.config.compile(new hw.periph.Gpio(Apb3RegisterBus, 8)).doSim(seed = JopSimDefaults.seed()) { dut =>
      dut.clockDomain.forkStimulus(10)
      val bus = driver(dut.ioBus, dut.clockDomain)
      var outside = 0; var interrupts = 0
      dut.clockDomain.onSamplings {
        if (dut.changeInterrupt.toBoolean) interrupts += 1
        val oe = dut.io.pinsOe.toInt
        dut.io.pinsIn #= (dut.io.pinsOut.toInt & oe) | (outside & ~oe & 0xff)
      }
      dut.io.pinsIn #= 0
      dut.clockDomain.waitSampling(5)
      bus.write(0, 0x1a5); bus.write(1, 0x0f); dut.clockDomain.waitSampling(6)
      assert(bus.read(0) == 0xa5 && bus.read(1) == 0x0f && bus.read(2) == 0x05)
      bus.write(3, 0xff); assert(bus.read(3) == 0)
      bus.write(4, 0x10); outside = 0x30; dut.clockDomain.waitSampling(8)
      assert(bus.read(3) == 0x30 && interrupts == 1)
      bus.write(3, 0x10); assert(bus.read(3) == 0x20)
      assert(bus.read(6) == 0)
    }
  }
}

object PeripheralBusTest {
  val DEPTH = 4
  val DIVIDER_RESET = 1
  /** Clock cycles a bit. */
  val BIT: Int = 8 * (DIVIDER_RESET + 1)

  /** Restated on purpose: the map a driver of the UART relies on. */
  val TXDATA = 0; val RXDATA = 1; val STATUS = 2; val DIVIDER = 3; val INT_ENABLE = 4
  val TX_READY = 1; val RX_VALID = 2; val TX_IDLE = 4; val OVERRUN = 8; val FRAMING = 16

  trait UartPort { def busPort: Any; def txd: Bool; def rxd: Bool; def irq: Bool }
  class JopUart extends Uart(JopRegisterBus, DEPTH, DIVIDER_RESET) with UartPort {
    def busPort: Any = ioBus; def txd: Bool = io.txd; def rxd: Bool = io.rxd; def irq: Bool = levelInterrupt
  }
  class ApbUart extends Uart(Apb3RegisterBus, DEPTH, DIVIDER_RESET) with UartPort {
    def busPort: Any = ioBus; def txd: Bool = io.txd; def rxd: Bool = io.rxd; def irq: Bool = levelInterrupt
  }
  private lazy val jopCompiled = JopSimDefaults.config.compile(new JopUart)
  private lazy val apbCompiled = JopSimDefaults.config.compile(new ApbUart)
  val jopUart: () => SimCompiled[_ <: Component] = () => jopCompiled
  val apbUart: () => SimCompiled[_ <: Component] = () => apbCompiled
}
