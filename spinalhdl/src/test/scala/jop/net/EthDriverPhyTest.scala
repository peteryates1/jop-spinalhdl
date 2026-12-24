// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.net

import org.scalatest.funsuite.AnyFunSuite
import scala.collection.mutable.ArrayBuffer

/**
 * EthDriver.init against a PHY behind the MDIO controller, on a simulated
 * microsecond clock (status item 214).
 *
 * Time passes here only when the driver touches I/O: 100 us for a read of
 * IO_US_CNT, 1 us for any other access. A wait made of loop passes therefore
 * takes no time at all, as it would on a fast enough core. That is the fault:
 * on the Wukong, a wait a fifth longer (item 179's general inliner) moved the
 * autonegotiation restart into a window, about 2.5-2.65 s after the PHY
 * reset, that left the link at 100M.
 *
 * The PHY answers MDIO `readyUs` after its reset is released, starts
 * autonegotiating on release, and restarts on BMCR bit 9. `anUs` later the
 * link is up at the best speed both ends offer, or stays down if they share
 * none.
 */
class EthDriverPhyTest extends AnyFunSuite {
  import JavaNetStack._
  import jop.io.MdioRegs

  /** What the far end of the cable offers. */
  case class Partner(fd1000: Boolean, fd100: Boolean)
  val GigabitPartner = Partner(fd1000 = true, fd100 = true)
  val FastPartner = Partner(fd1000 = false, fd100 = true)

  /** Const.ETH_PHY_ADDR in the shim. */
  val PhyAddr = 1

  /** `stuck`: from the autonegotiation restart on, no MDIO transaction ends. */
  class FakePhy(partner: Partner, readyUs: Long, anUs: Long = 1500000, stuck: Boolean = false) {
    var now = 0L
    val log = ArrayBuffer[(Long, String)]()
    private var inReset = false
    private var releasedAt = -1L
    private var anStart = -1L
    private val regs = new Array[Int](32)
    private var addr, wrData, rdData = 0
    private var busyUntil = 0L
    defaults()

    /** An RTL8211-like PHY after reset: autonegotiating, 10/100/1000 offered. */
    private def defaults(): Unit = {
      java.util.Arrays.fill(regs, 0)
      regs(0) = 0x1140; regs(1) = 0x7949; regs(2) = 0x001C; regs(3) = 0xC915
      regs(4) = 0x01E1; regs(9) = 0x0200
    }
    def reg(r: Int): Int = regs(r)
    def at(event: String): Seq[Long] = log.collect { case (t, e) if e == event => t }.toSeq
    private def answers = !inReset && releasedAt >= 0 && now - releasedAt >= readyUs

    /** The speed the link is up at: 0 while autonegotiating or with nothing shared. */
    def speed: Int =
      if (anStart < 0 || now - anStart < anUs) 0
      else if ((regs(9) & 0x0200) != 0 && partner.fd1000) 1000
      else if ((regs(4) & 0x0100) != 0 && partner.fd100) 100
      else 0

    private def phyRead(r: Int): Int = r match {
      case 1 => (regs(1) & ~0x0024) | (if (speed != 0) 0x0024 else 0)          // link, AN complete
      case 5 => if (speed != 0) 0x4001 | (if (partner.fd100) 0x0100 else 0) else 0
      case 10 => if (speed != 0 && partner.fd1000) 0x0800 else 0                // partner 1000BASE-T FD
      case _ => regs(r)
    }
    private def phyWrite(r: Int, v: Int): Unit = {
      log += ((now, f"write $r = $v%#06x"))
      if (r == 0) {
        regs(0) = v & ~0x0200
        if ((v & 0x0200) != 0) { anStart = now; log += ((now, "restart")) }
      } else regs(r) = v
    }

    def rd(a: Int): Int =
      if (a == IoUsCnt) { now += 100; now.toInt }
      else {
        now += 1
        if (a == IoMdio + MdioRegs.COMMAND) { if (now < busyUntil) 1 << MdioRegs.Status.BUSY else 0 }
        else if (a == IoMdio + MdioRegs.DATA) rdData
        else 0 // the MAC: nothing received
      }

    def wr(v: Int, a: Int): Unit = {
      now += 1
      if (a == IoWd) log += ((now, "wd"))
      else if (a == IoMdio + MdioRegs.ADDRESS) addr = v
      else if (a == IoMdio + MdioRegs.DATA) wrData = v & 0xFFFF
      else if (a == IoMdio + MdioRegs.PHY_RESET) {
        val held = (v & (1 << MdioRegs.PhyReset.ASSERT)) != 0
        if (held && !inReset) { inReset = true; log += ((now, "reset")) }
        if (!held && inReset) {
          inReset = false; releasedAt = now; anStart = now; defaults(); log += ((now, "release"))
        }
      } else if (a == IoMdio + MdioRegs.COMMAND && (v & (1 << MdioRegs.Cmd.GO)) != 0) {
        busyUntil = if (stuck && at("restart").nonEmpty) Long.MaxValue else now + 30
        val phy = (addr >>> MdioRegs.ADDR_PHY.lo) & MdioRegs.ADDR_PHY.mask.toInt
        val r = (addr >>> MdioRegs.ADDR_REG.lo) & MdioRegs.ADDR_REG.mask.toInt
        val here = phy == PhyAddr && answers
        if ((v & (1 << MdioRegs.Cmd.WRITE)) != 0) { if (here) phyWrite(r, wrData) }
        else rdData = if (here) phyRead(r) else 0xFFFF
      }
    }
  }

  /** EthDriver.init against `phy`; whether it reports a link, and the speed. */
  def bringUp(phy: FakePhy, gigabit: Boolean): (Boolean, Int) = {
    val s = load(gigabit)
    s.install((phy.rd, phy.wr))
    val up = s.static("EthDriver", "init").asInstanceOf[java.lang.Boolean].booleanValue
    (up, s.static("EthDriver", "getLinkSpeed").asInstanceOf[Integer].intValue)
  }

  test("a MAC that runs only at 1000 Mb/s is offered 1000BASE-T and no 10/100") {
    val phy = new FakePhy(GigabitPartner, readyUs = 0)
    bringUp(phy, gigabit = true)
    assert((phy.reg(9) & 0x0300) == 0x0200, f"1000BASE-T control ${phy.reg(9)}%#06x")
    assert((phy.reg(4) & 0x03E0) == 0, f"advertisement ${phy.reg(4)}%#06x offers 10/100 to a gigabit-only MAC")
  }

  test("a MAC that runs only at 10/100 Mb/s is offered 10/100 and no 1000BASE-T") {
    val phy = new FakePhy(GigabitPartner, readyUs = 0)
    bringUp(phy, gigabit = false)
    assert((phy.reg(9) & 0x0300) == 0, f"1000BASE-T control ${phy.reg(9)}%#06x")
    assert((phy.reg(4) & 0x01E0) == 0x01E0, f"advertisement ${phy.reg(4)}%#06x")
  }

  test("a gigabit-only MAC links at 1000 with a gigabit partner, however fast the code runs") {
    val phy = new FakePhy(GigabitPartner, readyUs = 100000)
    assert(bringUp(phy, gigabit = true) == ((true, 1000)), phy.log.mkString("\n"))
  }

  test("a 10/100 MAC links at 100 with a gigabit partner, however fast the code runs") {
    val phy = new FakePhy(GigabitPartner, readyUs = 100000)
    assert(bringUp(phy, gigabit = false) == ((true, 100)), phy.log.mkString("\n"))
  }

  test("a gigabit-only MAC with a 10/100 partner reports no link, after waiting for one in time") {
    val phy = new FakePhy(FastPartner, readyUs = 100000)
    val (up, _) = bringUp(phy, gigabit = true)
    assert(!up, "a 100M link a GMII or RGMII-1000 MAC cannot carry was reported up")
    val restart = phy.at("restart")
    assert(restart.nonEmpty, phy.log.mkString("\n"))
    assert(phy.now - restart.last >= 5000000L,
      s"gave up ${(phy.now - restart.last) / 1000} ms after the restart; the wait is not time")
  }

  test("the watchdog (the heartbeat LED) is toggled at least every 100 ms, the link wait included") {
    val phy = new FakePhy(FastPartner, readyUs = 100000)   // no link: the full wait
    bringUp(phy, gigabit = true)
    val beats = phy.at("reset").head +: phy.at("wd") :+ phy.now
    val gap = beats.zip(beats.tail).map { case (a, b) => b - a }.max
    assert(gap <= 100000L, s"the heartbeat stopped for ${gap / 1000} ms")
  }

  test("a PHY that stops answering is no link: a failed read is -1, every bit set") {
    val phy = new FakePhy(GigabitPartner, readyUs = 0, stuck = true)
    assert(!bringUp(phy, gigabit = true)._1, "a link reported from reads that failed")
    assert(phy.at("restart").nonEmpty, "the PHY was never found, so no read failed:\n" + phy.log.mkString("\n"))
  }

  test("the PHY reset is held and released in time, and autonegotiation restarts within 1 s of release") {
    val phy = new FakePhy(GigabitPartner, readyUs = 100000)
    bringUp(phy, gigabit = true)
    val Seq(reset) = phy.at("reset")
    val Seq(release) = phy.at("release")
    assert(release - reset >= 10000L, s"reset held ${release - reset} us")
    val restart = phy.at("restart")
    assert(restart.size == 1, phy.log.mkString("\n"))
    assert(restart.head - release >= 100000L, s"restarted ${restart.head - release} us after release")
    // On the Wukong a restart 2.6 s after release left the link at 100M in
    // 3 runs of 3; 0.15 to 2.5 s did not. Within 1 s it stays well clear.
    assert(restart.head - release <= 1000000L, s"restarted ${restart.head - release} us after release")
  }
}
