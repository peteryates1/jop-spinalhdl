// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spinal.lib.com.eth.PhyRx

import scala.collection.mutable

/**
 * The GMII/MII receive pins, the receive adapter and the MAC (jop.io.Mac, read
 * over its bus as EthDriver reads it). The adapter is DeviceTopWiring's
 * (EthTopWiring.wireDevice, "RX adapter"), copied: every pin into one
 * register, a second stage, and `last` where RX_DV falls. Rgmii100 and
 * Rgmii1000 frame the same way.
 */
class MacRxGlitchHarness(width: Int) extends Component {
  val rxCd = ClockDomain.external("rxCd")
  val txCd = ClockDomain.external("txCd", withReset = false)

  val io = new Bundle {
    val rxdv = in Bool()
    val rxer = in Bool()
    val rxd = in Bits(width bits)

    val addr = in UInt(4 bits)
    val rd = in Bool()
    val wr = in Bool()
    val wrData = in Bits(32 bits)
    val rdData = out Bits(32 bits)
  }

  val mac = Mac(txCd, rxCd, phyTxDataWidth = width, phyRxDataWidth = width)
  mac.bus.addr := io.addr
  mac.bus.rd := io.rd
  mac.bus.wr := io.wr
  mac.bus.wrData := io.wrData
  io.rdData := mac.bus.rdData
  mac.io.phy.tx.ready := True
  mac.io.phy.colision := False
  mac.io.phy.busy := False

  val rxArea = new ClockingArea(rxCd) {
    val unbuffered = Flow(PhyRx(width))
    unbuffered.valid := io.rxdv
    unbuffered.data := io.rxd
    unbuffered.error := io.rxer
    val captured = unbuffered.stage()
    val buffered = captured.stage()
    val rxFlow = Flow(Fragment(PhyRx(width)))
    rxFlow.valid := buffered.valid
    rxFlow.fragment := buffered.payload
    rxFlow.last := !captured.valid && buffered.valid
    mac.io.phy.rx << rxFlow.toStream
  }
}

/**
 * Status item 170: on the XC7A100T at 1 Gb/s one bad frame "blacks out" the
 * receiver -- the frames after it vanish, uncounted, for seconds. Each test
 * sends a good frame, a glitch of one shape, then six good frames a legal gap
 * apart, and requires every good frame to come out of the MAC intact, in
 * order, and nothing else: one glitch may cost only the frames it touches.
 */
class MacRxGlitchTest extends AnyFunSuite {

  lazy val gmii = jop.utils.JopSimDefaults.config.compile(new MacRxGlitchHarness(8))
  lazy val mii = jop.utils.JopSimDefaults.config.compile(new MacRxGlitchHarness(4))

  /** One byte time on the pins: RX_DV, RX_ER, RXD. MII sends it as two
    * nibbles, low first, with the same RX_DV and RX_ER. */
  case class Pin(dv: Boolean, er: Boolean, d: Int)

  val ifg = 12 // inter-frame gap, bytes (IEEE 802.3 4.4.2: 96 bit times)
  val maxFrame = 1522 // DA to FCS, IEEE 802.3 clause 3.2.7 (a VLAN-tagged frame)

  def fcs(frame: Seq[Int]): Seq[Int] = {
    val crc = new java.util.zip.CRC32
    crc.update(frame.map(_.toByte).toArray)
    val v = crc.getValue
    (0 until 4).map(i => ((v >> (8 * i)) & 0xFF).toInt)
  }

  /** A broadcast frame, local experimental EtherType, `len` bytes before the
    * FCS. Its content is random, so it carries 0xD5 bytes, as real data does. */
  def goodFrame(tag: Int, len: Int, rnd: scala.util.Random): Seq[Int] =
    Seq(0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0x02, 0, 0, 0, 0, 1, 0x88, 0xB5, tag) ++
      Seq.fill(len - 15)(rnd.nextInt(256))

  /** What RXD carries while RX_DV is high: preamble, SFD, frame, FCS. */
  def wire(frame: Seq[Int]): Seq[Int] = Seq.fill(7)(0x55) ++ Seq(0xD5) ++ frame ++ fcs(frame)

  def burst(bytes: Seq[Int]): Seq[Pin] = bytes.map(Pin(true, false, _))
  def idle(n: Int): Seq[Pin] = Seq.fill(n)(Pin(false, false, 0))

  /** What one run saw, in byte times from the first pin byte: where the
    * glitch began and ended on the pins, and when the reader first saw the
    * MAC's error count move (-1: never). */
  case class Seen(glitchStart: Long, glitchEnd: Long, firstError: Long, errors: Long, drops: Long)

  def run(name: String, seed: Int, width: Int, glitch: (scala.util.Random) => Seq[Pin]): Seen =
    run(name, seed, width, 1400, glitch)

  /** `frameLen`: the good frames' length before the FCS. */
  def run(name: String, seed: Int, width: Int, frameLen: Int,
          glitch: (scala.util.Random) => Seq[Pin]): Seen = {
    val after = 6
    val beats = 8 / width
    var seen: Seen = null
    (if (width == 8) gmii else mii).doSim(name, seed = seed) { dut =>
      val rnd = new scala.util.Random(seed)
      val cd = dut.clockDomain
      cd.forkStimulus(10) // 100 MHz system
      val rxPeriod = if (width == 8) 8 else 40 // 125 MHz GMII, 25 MHz MII
      dut.rxCd.forkStimulus(rxPeriod)
      dut.txCd.forkStimulus(rxPeriod)
      SimTimeout(200L * 1000 * 1000)

      dut.io.rxdv #= false
      dut.io.rxer #= false
      dut.io.rxd #= 0
      dut.io.addr #= 0
      dut.io.rd #= false
      dut.io.wr #= false
      dut.io.wrData #= 0

      def ioRead(addr: Int): Long = {
        dut.io.addr #= addr
        dut.io.rd #= true
        cd.waitSampling()
        val v = dut.io.rdData.toLong
        dut.io.rd #= false
        v
      }
      def ioWrite(addr: Int, v: Long): Unit = {
        dut.io.addr #= addr
        dut.io.wrData #= v
        dut.io.wr #= true
        cd.waitSampling()
        dut.io.wr #= false
      }

      cd.waitSampling(50)
      ioWrite(0, 0) // release both flushes, as EthDriver.init does
      cd.waitSampling(200)

      val before = goodFrame(0, frameLen, rnd)
      val afterFrames = (1 to after).map(t => goodFrame(t, frameLen, rnd))
      val lead = idle(20) ++ burst(wire(before)) ++ idle(ifg)
      val bad = glitch(rnd)
      val pins = lead ++ bad ++ idle(ifg) ++
        afterFrames.flatMap(f => burst(wire(f)) ++ idle(ifg)) ++ idle(200)

      var driving = true
      var byteTime = 0L // the pin byte on the wire now
      fork {
        for (p <- pins) {
          for (n <- 0 until beats) {
            dut.io.rxdv #= p.dv
            dut.io.rxer #= p.er
            dut.io.rxd #= (if (width == 8) p.d else (p.d >> (4 * n)) & 0xF)
            dut.rxCd.waitSampling()
          }
          byteTime += 1
        }
        driving = false
      }

      var errors, drops = 0L
      var firstError = -1L
      def stats(): Unit = {
        val s = ioRead(4)
        if ((s & 0xFF) != 0 && firstError < 0) firstError = byteTime
        errors += s & 0xFF
        drops += (s >> 8) & 0xFF
      }

      // The reader: EthDriver.receive at one I/O read a clock.
      val got = mutable.ArrayBuffer[Seq[Int]]()
      var quiet = 0
      while (driving || quiet < 2000) {
        if ((ioRead(0) & 0x20) != 0) {
          quiet = 0
          val bits = ioRead(3)
          val bytes = ((bits + 7) / 8).toInt
          val words = (bytes + 3) / 4
          val data = (0 until words).flatMap { _ =>
            val w = ioRead(3)
            (0 until 4).map(i => ((w >> (8 * i)) & 0xFF).toInt)
          }
          got += data.take(bytes)
        } else quiet += 1
        if (quiet % 64 == 1) stats()
      }
      stats()

      val expected = (before +: afterFrames).map(f => f ++ fcs(f))
      def tagOf(f: Seq[Int]) = if (f.size > 14) f(14) else -1
      println(s"[$name] sent ${expected.size} good frames (tags 0..$after) around a " +
        s"${bad.size}-byte glitch; MAC delivered ${got.size} " +
        s"(tags ${got.map(tagOf).mkString(",")}), errors=$errors drops=$drops")
      val missing = expected.filterNot(got.contains).map(tagOf)
      val extra = got.filterNot(expected.contains).map(f => s"${f.size} B tag ${tagOf(f)}")
      assert(missing.isEmpty && extra.isEmpty,
        s"[$name] good frames lost after the glitch: tags ${missing.mkString(",")}; " +
          s"delivered but not sent: ${extra.mkString("; ")}")
      assert(got == expected, s"[$name] delivered out of order")
      seen = Seen(lead.size, lead.size + bad.size, firstError, errors, drops)
    }
    seen
  }

  // ---- The glitch shapes -------------------------------------------------

  def frameWire(rnd: scala.util.Random) = wire(goodFrame(0xEE, 1400, rnd))

  def crc(rnd: scala.util.Random) = {
    val w = frameWire(rnd).toArray
    w(500) ^= 0x10
    burst(w.toSeq)
  }

  /** A frame cut off on its start frame delimiter: RX_DV falls with the SFD. */
  def cutAtSfd(rnd: scala.util.Random) = burst(Seq.fill(7)(0x55) :+ 0xD5)

  /** One RX_DV held high for 20,000 bytes -- past the 16 KB receive buffer. */
  def dvLong(rnd: scala.util.Random) = burst(Seq.fill(7)(0x55) ++ Seq(0xD5) ++ Seq.fill(20000)(rnd.nextInt(256)))

  def fuzz(rnd: scala.util.Random) = (0 until 20000).map(_ =>
    Pin(rnd.nextInt(8) != 0, rnd.nextInt(64) == 0, if (rnd.nextBoolean()) 0xD5 else rnd.nextInt(256)))

  /** The over-long frame must be counted as an error once 1522 bytes are past
    * the SFD, while RX_DV is still high, not when it finally falls -- and as
    * one error, not as a drop from a full buffer. */
  def assertBounded(s: Seen): Unit = {
    val bound = s.glitchStart + 8 + maxFrame + 1 // the byte that makes it too long
    val slack = 200 // the adapter, the MAC, the stats' clock crossing, the reader
    assert(s.firstError >= 0 && s.firstError <= bound + slack,
      s"the over-long frame was first counted at byte ${s.firstError}; RX_DV rose at " +
        s"${s.glitchStart}, passed $maxFrame bytes at $bound and fell at ${s.glitchEnd}")
    assert(s.errors == 1 && s.drops == 0,
      s"one over-long frame must count one error and no drop: errors=${s.errors} drops=${s.drops}")
  }

  test("a frame with a CRC error (one byte changed) costs only itself") {
    run("crc", 1, 8, crc)
  }

  test("a frame with a byte received twice (item 166) costs only itself") {
    run("dup", 2, 8, rnd => {
      val w = frameWire(rnd)
      burst(w.take(600) ++ Seq(w(599)) ++ w.drop(600))
    })
  }

  test("RX_ER mid-frame costs only that frame") {
    run("rxer", 3, 8, rnd => {
      val p = burst(frameWire(rnd)).toArray
      p(700) = p(700).copy(er = true)
      p.toSeq
    })
  }

  // RX_DV sampled low for a clock: that clock's byte is lost, and `last` falls
  // on the byte before it.
  test("RX_DV dropping for one clock mid-frame costs only that frame") {
    run("dvDrop", 4, 8, rnd => {
      val p = burst(frameWire(rnd))
      p.take(700) ++ idle(1) ++ p.drop(701)
    })
  }

  test("RX_DV dropping for one clock right after the SFD costs only that frame") {
    run("dvDropAfterSfd", 5, 8, rnd => {
      val p = burst(frameWire(rnd))
      p.take(8) ++ idle(1) ++ p.drop(9)
    })
  }

  test("RX_DV flickering through a frame costs only that frame") {
    run("dvFlicker", 6, 8, rnd =>
      burst(frameWire(rnd)).map(p => if (rnd.nextInt(16) == 0) Pin(false, false, 0) else p))
  }

  test("a frame cut off on its SFD costs only itself") {
    run("cutAtSfd", 7, 8, cutAtSfd)
  }

  test("single-clock RX_DV pulses carrying the SFD cost nothing after them") {
    run("sfdPulses", 8, 8, rnd => (0 until 20).flatMap(i => burst(Seq(0xD5)) ++ idle(1 + i % 3)))
  }

  test("RX_DV high through the inter-frame gap merges two frames and costs only them") {
    run("merged", 9, 8, rnd => {
      val a = wire(goodFrame(0xE0, 600, rnd))
      val b = wire(goodFrame(0xE1, 600, rnd))
      burst(a ++ Seq.fill(ifg)(0) ++ b)
    })
  }

  test("RX_DV held high far past the longest legal frame ends that frame at 1522 bytes") {
    assertBounded(run("dvLong", 10, 8, dvLong))
  }

  test("RX_DV held high past the buffer, with good frames inside it, costs only that run") {
    // The PHY's frames still arrive, but RX_DV, mis-sampled, never falls.
    run("dvLongFrames", 11, 8, rnd =>
      burst((0 until 14).flatMap(i => wire(goodFrame(0xD0 + i, 1400, rnd)) ++ Seq.fill(ifg)(0))))
  }

  /** Good frames of exactly 1522 bytes around one of 1523, its FCS good: the
    * bound passes the longest legal frame and stops the first illegal one. */
  def maxLen(name: String, seed: Int, width: Int): Unit = {
    val s = run(name, seed, width, maxFrame - 4, rnd => burst(wire(goodFrame(0xEE, maxFrame - 3, rnd))))
    assert(s.errors == 1 && s.drops == 0,
      s"the 1523-byte frame must count one error: errors=${s.errors} drops=${s.drops}")
  }

  test("a 1522-byte frame passes the bound, a 1523-byte one is an error") {
    maxLen("maxLen", 12, 8)
  }

  test("MII: a 1522-byte frame passes the bound, a 1523-byte one is an error") {
    maxLen("miiMaxLen", 35, 4)
  }

  test("random RX_DV, RX_ER and RXD for 20k clocks cost nothing after them") {
    for (seed <- 20 until 24) run(s"fuzz$seed", seed, 8, fuzz)
  }

  test("MII: a CRC error costs only itself") {
    run("miiCrc", 31, 4, crc)
  }

  test("MII: a frame cut off on its SFD costs only itself") {
    run("miiCutAtSfd", 32, 4, cutAtSfd)
  }

  test("MII: RX_DV held high far past the longest legal frame ends that frame at 1522 bytes") {
    assertBounded(run("miiDvLong", 33, 4, dvLong))
  }

  test("MII: random RX_DV, RX_ER and RXD cost nothing after them") {
    run("miiFuzz", 34, 4, fuzz)
  }
}
