// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spinal.lib.bus.misc.SizeMapping
import spinal.lib.bus.tilelink
import spinal.lib.bus.tilelink.sim.MasterAgent
import spinal.lib.io.TriState
import spinal.lib.misc.InterruptNode

import hw.SystemAssembly
import hw.binding.{BoardPins, PinKind, PortDir, PortRequest, Resource}
import hw.periph.{Apb3RegisterBus, Gpio, PeripheralFiber, RegisterMap, Uart}
import jop.utils.JopSimDefaults

/**
 * The generic peripherals in a TileLink system put together with Fiber, as the
 * RISC-V system is (status item 220, step 3.6, part 3), with a bus master of the
 * testbench's in the CPU's place and the pins the Colorlight i5's.
 */
class PeripheralFiberTest extends AnyFunSuite {
  import PeripheralFiberTest._

  private lazy val compiled = JopSimDefaults.config.compile(new Top)

  private def sim(name: String)(body: (Top, MasterAgent) => Unit): Unit =
    test(name) {
      compiled.doSim(name.replaceAll("\\W+", "_"), seed = JopSimDefaults.seed()) { dut =>
        SimTimeout(10L * 100000)
        dut.clockDomain.forkStimulus(10)
        // No IdAllocator: this bus carries no debug IDs.
        val cpu = new MasterAgent(dut.cpu.node.bus, dut.clockDomain)(null)
        dut.rxd #= true
        dut.leds.foreach(_.read #= false)
        dut.clockDomain.waitSampling(10)
        body(dut, cpu)
      }
    }

  sim("each peripheral answers at the address its `at` line gives, and only there") { (dut, cpu) =>
    cpu.putInt(0, GPIO + 0, 0x5); cpu.putInt(0, GPIO + 4, 0x3)
    cpu.putInt(0, UART + 12, 0x1234)
    assert(cpu.getInt(0, GPIO + 0) == 0x5 && cpu.getInt(0, GPIO + 4) == 0x3)
    assert(cpu.getInt(0, UART + 12) == 0x1234)
    assert(dut.leds.map(_.write.toBoolean) == Seq(true, false, true) && dut.leds.map(_.writeEnable.toBoolean) == Seq(true, true, false))
    // The rest of each window is reserved registers, not the other's.
    for (w <- 5 until 8) assert(cpu.getInt(0, GPIO + 4 * w) == 0 && cpu.getInt(0, UART + 4 * w) == 0)
  }

  sim("a byte load reads its own byte of a register") { (dut, cpu) =>
    cpu.putInt(0, UART + 12, 0x000a1b2c)
    val bytes = (0 until 4).map(i => cpu.get(0, UART + 12 + i, 1).data.map(_ & 0xff))
    assert(bytes.map(_.head) == Seq(0x2c, 0x1b, 0x0a, 0x00), bytes)
  }

  sim("a string goes out of the UART's pin, and one comes in") { (dut, cpu) =>
    val heard = new StringBuilder
    fork { while (true) {
      dut.clockDomain.waitSamplingWhere(!dut.txd.toBoolean); dut.clockDomain.waitSampling(BIT / 2)
      var v = 0; for (i <- 0 until 8) { dut.clockDomain.waitSampling(BIT); if (dut.txd.toBoolean) v |= 1 << i }
      dut.clockDomain.waitSampling(BIT); heard += v.toChar
    } }
    for (c <- "Hello, i5") { while ((cpu.getInt(0, UART + 8) & 1) == 0) {}; cpu.putInt(0, UART + 0, c) }
    while ((cpu.getInt(0, UART + 8) & 4) == 0) {}
    dut.clockDomain.waitSampling(BIT)
    assert(heard.toString == "Hello, i5")
    fork { for (c <- "ok"; b <- false +: (0 until 8).map(i => ((c >> i) & 1) == 1) :+ true) { dut.rxd #= b; dut.clockDomain.waitSampling(BIT) } }
    val got = for (_ <- 0 until 2) yield { while ((cpu.getInt(0, UART + 8) & 2) == 0) {}; cpu.getInt(0, UART + 4).toChar }
    assert(got.mkString == "ok")
  }

  sim("each interrupt is a level, on its own line, until its cause is cleared") { (dut, cpu) =>
    def lines = (dut.uartIrq.toBoolean, dut.gpioIrq.toBoolean)
    cpu.putInt(0, GPIO + 12, -1); cpu.putInt(0, GPIO + 16, 0x4)      // pin 2, an input
    dut.clockDomain.waitSampling(4); assert(lines == (false, false))
    dut.leds(2).read #= true
    dut.clockDomain.waitSampling(20); assert(lines == (false, true))
    dut.clockDomain.waitSampling(50); assert(lines == (false, true), "a level, not a pulse")
    cpu.putInt(0, GPIO + 12, 0x4); dut.clockDomain.waitSampling(4); assert(lines == (false, false))
    cpu.putInt(0, UART + 16, 2); dut.clockDomain.waitSampling(4); assert(lines == (true, false))   // TX_READY
  }

  test("the pins are the board's, and are what was asked for") {
    val at = compiled.dut.pins.bindings.map(b => b.port -> (b.ball, b.kind)).toMap
    val i5 = SystemAssembly.named("colorlight-db-i5")
    val console = i5.pinMapping("STAMP_CDC0"); val leds = i5.ledMapping
    assert(at("uart_txd") == (console("TXD"), PinKind.Device) && at("uart_rxd") == (console("RXD"), PinKind.Device))
    assert((0 until 3).map(i => at(s"led_$i")._1) == (0 until 3).map(i => i5.resolvePin(leds(s"led$i")).get))
    val ports = compiled.dut.getOrdredNodeIo.map(_.getName()).filter(n => n.startsWith("uart_") || n.startsWith("led_"))
    assert(ports.map(_.replaceAll("_(read|write|writeEnable)$", "")).toSet == at.keySet)
  }

  test("a signal the board has not, a port asked twice and a ball asked twice are refused") {
    def refused(body: BoardPins => Unit): String = {
      def causes(t: Throwable): Seq[String] = if (t == null) Nil else String.valueOf(t.getMessage) +: causes(t.getCause)
      class Bad extends Component { body(new BoardPins(SystemAssembly.named("colorlight-db-i5"))) }
      val dir = java.nio.file.Files.createTempDirectory("boardpins").toString
      causes(intercept[Throwable](SpinalConfig(targetDirectory = dir).generateVerilog(new Bad))).mkString(" / ")
    }
    val txd = PortRequest.bool("TXD", "uart_txd", PortDir.Out)
    assert(refused(_.request("STAMP_CDC0", Seq(PortRequest.bool("CTS", "uart_cts", PortDir.In)))).contains("wires no CTS"))
    assert(refused { p => p.request("STAMP_CDC0", Seq(txd)); p.request("STAMP_CDC0", Seq(txd)) }.contains("asked for twice"))
    val m = refused { p => p.request("STAMP_CDC0", Seq(txd)); p.request("STAMP_CDC0", Seq(txd.copy(port = "other"))) }
    // Our own words: an undriven port is refused too, and that names both.
    assert(m.contains("port other is on") && m.contains("where port uart_txd already is"), m)
  }

  // JOP lists its requests from its configuration; a fabric system asks as it is
  // built. For the same chip on the same board they must come to the same pins.
  test("an SDRAM asked for from inside a system is on the pins JOP binds, parked ones too") {
    for (preset <- Seq("colorlightDbI5Sdram", "colorlightDbI9PlusSdram", "wukongSdram", "ep4cgx150Serial", "cyc5000Serial")) {
      val jop = _root_.jop.config.Presets(preset)
      val want = _root_.jop.generate.PinResolver.bindings(jop).filter(_.port.startsWith("sdram_"))
      class Sdram extends Component {
        val pins = new BoardPins(jop.assembly)
        val (clock, interface) = pins.sdram()
        clock := False
        for ((_, d) <- interface.elements; b <- d.flatten if b.isOutput) b := b.getZero
      }
      var pins: BoardPins = null
      SpinalConfig(targetDirectory = java.nio.file.Files.createTempDirectory("sdrampins").toString)
        .generateVerilog { val s = new Sdram; pins = s.pins; s }
      assert(pins.bindings.toSet == want.toSet, preset)
    }
  }

  test("the register maps read off the built system are the peripherals'") {
    assert(RegisterMap.read("Uart", compiled.dut.uart.logic.device) == RegisterMap.of("Uart")(new Uart(Apb3RegisterBus, 4, 1)))
    assert(RegisterMap.read("Gpio", compiled.dut.gpio.logic.device) == RegisterMap.of("Gpio")(new Gpio(Apb3RegisterBus, 3)))
  }
}

object PeripheralFiberTest {
  val UART = 0x10001000L
  val GPIO = 0x10003000L
  val BIT = 16

  /** A CPU's bus, two peripherals and the i5's pins. */
  class Top extends Component {
    val pins = new BoardPins(SystemAssembly.named("colorlight-db-i5"))
    private val console = pins.request("STAMP_CDC0", Seq(
      PortRequest.bool("TXD", "uart_txd", PortDir.Out), PortRequest.bool("RXD", "uart_rxd", PortDir.In)))
    val txd = console("TXD"); val rxd = console("RXD")
    private val ledPorts = pins.make(Resource("LED", pins.assembly.ledMapping),
      (0 until 3).map(i => PortRequest.bool(s"led$i", s"led_$i", PortDir.InOut)), PinKind.Led)
    val leds = ledPorts.ordered.map(_._2.asInstanceOf[TriState[Bool]])

    val cpu = new tilelink.fabric.MasterBus(tilelink.M2sParameters(
      addressWidth = 32, dataWidth = 32,
      masters = List(tilelink.M2sAgent(name = this, mapping = List(tilelink.M2sSource(
        id = SizeMapping(0, 4), emits = tilelink.M2sTransfers(get = tilelink.SizeRange.upTo(4), putFull = tilelink.SizeRange(4))))))))
    val bus = tilelink.fabric.Node()
    bus << cpu.node

    val uart = new PeripheralFiber(new Uart(Apb3RegisterBus, 4, 1))(_.levelInterrupt)
    uart.node at UART of bus
    val gpio = new PeripheralFiber(new Gpio(Apb3RegisterBus, 3))(_.pending())
    gpio.node at GPIO of bus

    val uartIrq, gpioIrq = out Bool()
    private val uartLine, gpioLine = InterruptNode.slave()
    uartLine << uart.interrupt; gpioLine << gpio.interrupt
    spinal.core.fiber.Fiber build {
      uartIrq := uartLine.flag; gpioIrq := gpioLine.flag
      txd := uart.logic.device.io.txd; uart.logic.device.io.rxd := rxd
      val g = gpio.logic.device.io
      for ((l, i) <- leds.zipWithIndex) { l.write := g.pinsOut(i); l.writeEnable := g.pinsOe(i) }
      g.pinsIn := leds.map(_.read).asBits
    }
  }
}
