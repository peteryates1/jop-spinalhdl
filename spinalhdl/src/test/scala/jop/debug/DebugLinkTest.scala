// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.debug

import scala.collection.mutable.ArrayBuffer

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.sim._

import jop.io.Uart
import jop.utils.JopSimDefaults

/** A frame of the debug protocol, as the debugger sends and reads it. */
object DebugFrame {
  def crc(bytes: Seq[Int]): Int = bytes.foldLeft(0) { (c, b) =>
    (0 until 8).foldLeft(c ^ b)((x, _) => if ((x & 1) != 0) (x >> 1) ^ 0x8c else x >> 1)
  }

  def apply(kind: Int, core: Int, data: Int*): Seq[Int] = {
    val body = Seq(kind, data.size >> 8, data.size & 0xff, core) ++ data
    (0xa5 +: body) :+ crc(body)
  }

  /** The whole ones of what may end in the middle of one, from the first on. */
  def soFar(bytes: Seq[Int]): Seq[(Int, Seq[Int])] = {
    val from = bytes.indexOf(0xa5)
    val size = if (from < 0 || bytes.size < from + 6) Int.MaxValue else 6 + bytes(from + 3)
    if (size > bytes.size - from) Nil else read(bytes.slice(from, from + size)) ++ soFar(bytes.drop(from + size))
  }

  /** The frames in `bytes`, whose every byte has to belong to one: kind and data. */
  def read(bytes: Seq[Int]): Seq[(Int, Seq[Int])] =
    if (bytes.isEmpty) Nil
    else {
      assert(bytes.head == 0xa5, s"no frame begins at $bytes")
      val size = bytes(2) << 8 | bytes(3)
      val body = bytes.slice(1, 5 + size)
      assert(bytes.lift(5 + size).contains(crc(body)), s"a damaged frame: $bytes")
      (bytes(1), body.drop(4)) +: read(bytes.drop(6 + size))
    }
}

/**
 * The console's line, which a program and the debugger share (jop.debug.DebugLink):
 * bits at the UART's pins, a program at its registers, and the protocol behind it.
 */
class DebugLinkTest extends AnyFunSuite {
  import DebugMsgType._

  private val clocksPerBit = 10

  /** The protocol answers every command with an ACK that carries its data. */
  case class Dut() extends Component {
    val uart = Uart(baudRate = 100000000 / clocksPerBit, clkFreq = 100 MHz, debug = true)
    val proto = DebugProtocol()
    val io = new Bundle {
      val rxd = in Bool()
      val txd = out Bool()
      val addr = in UInt(1 bits)
      val rd, wr = in Bool()
      val wrData = in Bits(32 bits)
      val rdData = out Bits(32 bits)
      val news = in Bool()
      val active = out Bool()
    }
    uart.io.rxd := io.rxd
    io.txd := uart.io.txd
    uart.bus.addr := io.addr
    uart.bus.rd := io.rd
    uart.bus.wr := io.wr
    uart.bus.wrData := io.wrData
    io.rdData := uart.bus.rdData
    uart.link.transport <> proto.io.transport
    proto.io.console << uart.link.console
    proto.io.waiting := uart.link.waiting
    proto.io.active := uart.link.active
    proto.io.enter := uart.link.enter
    io.active := uart.link.active

    val at = Reg(UInt(4 bits)) init(0)
    // Or something to say that nobody asked for.
    val news = Reg(Bool()) init(False) setWhen(io.news)
    proto.io.answer.valid := proto.io.command.valid || news
    proto.io.answer.kind := Mux(proto.io.command.valid, B(ACK, 8 bits), B(HALTED, 8 bits))
    proto.io.answer.core := proto.io.command.core
    proto.io.answer.size := Mux(proto.io.command.valid, proto.io.command.size.resize(7), U(0, 7 bits))
    proto.io.data.valid := True
    proto.io.data.payload := proto.io.command.data(at)
    when(proto.io.data.fire) { at := at + 1 }
    when(proto.io.answer.fire) { at := 0 }
    when(proto.io.answer.fire && !proto.io.command.valid) { news := False }
    proto.io.command.ready := proto.io.answer.fire
    uart.link.leave := proto.io.answer.fire && proto.io.command.kind === LEAVE
  }

  /** The other end of the line, and the program. */
  private class Bench(dut: Dut) {
    val heard = ArrayBuffer[Int]()

    dut.io.rxd #= true
    dut.io.addr #= 0
    dut.io.rd #= false
    dut.io.wr #= false
    dut.io.wrData #= 0
    dut.io.news #= false
    dut.clockDomain.forkStimulus(10)
    dut.clockDomain.waitSampling(20)
    fork {
      while (true) {
        waitUntil(!dut.io.txd.toBoolean)
        dut.clockDomain.waitSampling(clocksPerBit * 3 / 2)
        var b = 0
        for (i <- 0 until 8) {
          if (dut.io.txd.toBoolean) b |= 1 << i
          dut.clockDomain.waitSampling(clocksPerBit)
        }
        assert(dut.io.txd.toBoolean, "no stop bit")
        heard += b
      }
    }

    def send(bytes: Int*): Unit = for (b <- bytes) {
      for (bit <- (0 +: (0 until 8).map(i => b >> i & 1)) :+ 1) {
        dut.io.rxd #= bit == 1
        dut.clockDomain.waitSampling(clocksPerBit)
      }
    }

    private var sawBreak = false
    def break(): Unit = {
      sawBreak = true
      dut.io.rxd #= false
      dut.clockDomain.waitSampling(clocksPerBit * 20)
      dut.io.rxd #= true
      dut.clockDomain.waitSampling(clocksPerBit * 3)
    }

    /** Sends a command, and waits for its answer, as a debugger does. */
    def ask(frame: Seq[Int]): Unit = {
      def answers = DebugFrame.soFar(heard.toSeq).count(_._1 == ACK)
      val before = answers
      send(frame: _*)
      while (answers == before) dut.clockDomain.waitSampling(clocksPerBit * 10)
    }

    def news(): Unit = {
      dut.io.news #= true
      dut.clockDomain.waitSampling()
      dut.io.news #= false
    }

    /** A long time without a byte. */
    def settle(): Unit = {
      var n = -1
      while (n != heard.size) { n = heard.size; dut.clockDomain.waitSampling(clocksPerBit * 40) }
    }

    private def bus(at: Int, write: Option[Int]): Int = {
      dut.io.addr #= at
      dut.io.wr #= write.isDefined
      dut.io.rd #= write.isEmpty
      write.foreach(b => dut.io.wrData #= b)
      dut.clockDomain.waitSampling()
      val got = dut.io.rdData.toLong.toInt
      dut.io.wr #= false
      dut.io.rd #= false
      got
    }

    def print(text: String): Unit = for (c <- text) {
      while ((bus(0, None) & 1) == 0) {}
      bus(1, Some(c))
    }

    def read(): String = {
      val got = new StringBuilder
      while ((bus(0, None) & 2) != 0) got += (bus(1, None) & 0xff).toChar
      // Before it is known for a break it reads as a zero or two, here and in every design.
      if (sawBreak) got.toString.dropWhile(_ == 0) else got.toString
    }
  }

  private lazy val compiled = JopSimDefaults.config
    .withConfig(SpinalConfig(defaultClockDomainFrequency = FixedFrequency(100 MHz))).compile(Dut())

  private def bench(name: String)(body: Bench => Unit): Unit =
    test(name)(compiled.doSim(name) { dut => SimTimeout(20000000); body(new Bench(dut)) })

  private def text(bytes: Seq[Int]) = bytes.map(_.toChar).mkString
  private def printed(frames: Seq[(Int, Seq[Int])]) = text(frames.filter(_._1 == CONSOLE).flatMap(_._2))

  bench("until it is asked for, the line is the program's") { b =>
    b.send(0xa5, 'D', 0x01, 0x00)
    b.print("as ever")
    b.settle()
    assert(b.read() == "¥D\u0001\u0000")
    assert(text(b.heard.toSeq) == "as ever")
  }

  bench("a break and a D make it the debugger's, and the program does not see them") { b =>
    b.break()
    b.send('D')
    b.send(DebugFrame(PING, 3): _*)
    b.settle()
    assert(DebugFrame.read(b.heard.toSeq) == Seq((ACK, Nil)))
    b.print("in a frame")
    b.settle()
    assert(printed(DebugFrame.read(b.heard.toSeq)) == "in a frame")
    assert(b.read() == "")
  }

  bench("a break and another byte do not") { b =>
    b.break()
    b.send('E', 'D')
    b.settle()
    assert(b.read() == "ED")
    b.print("x")
    b.settle()
    assert(text(b.heard.toSeq) == "x")
  }

  bench("what a program prints without a pause is whole, and so is every answer between") { b =>
    b.break()
    b.send('D')
    val said = (0 until 40).map(i => s"line $i of what it says; ").mkString
    val commands = fork(for (i <- 0 until 20) { b.ask(DebugFrame(WRITE_MEMORY, 0, 1, 2, 3, i)); sleep(b.heard.size * 7) })
    b.print(said)
    commands.join()
    b.settle()
    val frames = DebugFrame.read(b.heard.toSeq)
    assert(printed(frames) == said)
    assert(frames.filter(_._1 == ACK).map(_._2) == (0 until 20).map(i => Seq(1, 2, 3, i)))
  }

  bench("the line changes hands between two bytes, both ways") { b =>
    // Each time the program is in the middle of a word.
    val said = "The quick brown fox jumps over the lazy dog, again and again. " * 3
    val prints = fork(b.print(said))
    sleep(13330)
    b.break()
    b.send('D')
    b.ask(DebugFrame(PING, 0))
    b.ask(DebugFrame(LEAVE, 0))
    prints.join()
    b.settle()
    val bytes = b.heard.toSeq
    val from = bytes.indexOf(0xa5)
    // What it ends with is not in a frame any more: the last frame is the answer to LEAVE.
    def frames(at: Int, acks: Int): (Seq[(Int, Seq[Int])], Int) = {
      val size = 6 + (bytes(at + 2) << 8 | bytes(at + 3))
      val f = DebugFrame.read(bytes.slice(at, at + size))
      val left = acks - f.count(_._1 == ACK)
      if (left == 0) (f, at + size) else { val (more, end) = frames(at + size, left); (f ++ more, end) }
    }
    val (inside, end) = frames(from, 2)
    assert(end < bytes.size, "the program ended before the debugger left")
    assert(from > 10, "the debugger came before the program had said a thing")
    assert(text(bytes.take(from)) + printed(inside) + text(bytes.drop(end)) == said)
    b.send('k')
    b.settle()
    assert(b.read() == "k")
    // The next one is answered, and has no part of a frame before that.
    b.heard.clear()
    b.break()
    b.send('D')
    b.ask(DebugFrame(PING, 0))
    b.settle()
    assert(DebugFrame.read(b.heard.toSeq) == Seq((ACK, Nil)))
  }

  bench("a debugger that comes again is not held up by a command that was cut short") { b =>
    b.break()
    b.send('D')
    // Further from its end than what a break reads as.
    b.send(DebugFrame(WRITE_MEMORY, 0, 1, 2, 3, 4, 5, 6, 7, 8).dropRight(8): _*)
    b.break()
    b.send('D')
    b.send(DebugFrame(PING, 0): _*)
    b.settle()
    assert(DebugFrame.read(b.heard.toSeq) == Seq((ACK, Nil)))
  }

  bench("what there is to say waits until somebody listens") { b =>
    b.news()
    b.print("nobody does")
    b.settle()
    assert(text(b.heard.toSeq) == "nobody does")
    b.heard.clear()
    b.break()
    b.send('D')
    b.settle()
    assert(DebugFrame.read(b.heard.toSeq) == Seq((HALTED, Nil)))
  }

  bench("a damaged command is dropped, and one that is too long at once") { b =>
    b.break()
    b.send('D')
    b.send(DebugFrame(PING, 0).updated(4, 9): _*)
    b.send(0xa5, WRITE_MEMORY, 0, 13, 0)
    b.send(0xa5, WRITE_MEMORY, 1, 4, 0)
    b.settle()
    assert(b.heard.isEmpty)
    b.send(DebugFrame(PING, 0): _*)
    b.settle()
    assert(DebugFrame.read(b.heard.toSeq) == Seq((ACK, Nil)))
  }
}
