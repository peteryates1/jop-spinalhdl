// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.net

import scala.collection.mutable
import jop.io.{MacRegs, MdioRegs}

/**
 * The far side of JavaNetStack's Native shim for the whole stack (status item
 * 217): a microsecond clock, the MDIO controller with a PHY, the MAC, and a
 * cable to a gigabit switch port with a DHCP server behind it.
 *
 * Time passes only when the stack touches I/O: `clockReadUs` for a read of
 * IO_US_CNT, 1 us for any other access.
 *
 * The cable is plugged in from `cableFrom` and out during each `cableOut`
 * interval [start, end). The PHY answers MDIO `readyUs` after its reset is
 * released, and starts autonegotiating then and on BMCR bit 9. Its link is up
 * `anUs` after the later of that start and the cable's last return, at the
 * best speed both ends offer (the partner offers 1000BASE-T FD and 100 FD).
 *
 * BMSR's link bit latches low, as IEEE 802.3 22.2.4.2.13 asks and real PHYs
 * do: a read returns 0 if the link was down at any time since the previous
 * read, even if it is up again. So the first read after the link comes up
 * returns 0, and a drop between two reads is seen by the second.
 *
 * The MAC delivers what the server sends `serverUs` later. Frames sent while
 * the link is down are recorded and go nowhere; so does a reply whose link is
 * down when it arrives. So do frames sent in the link's first `deadUs`: on the
 * Wukong (RTL8211EG, 1000M), a DHCP exchange begun 88-162 ms after the PHY's
 * own link bit rose got no answer, and one begun 309-384 ms after it did, with
 * no receive error or drop in the MAC (2026-12-25, eight cycles).
 */
class FakeEthernet(cableFrom: Long = 0L, cableOut: Seq[(Long, Long)] = Nil,
                   anUs: Long = 1500000L, readyUs: Long = 100000L,
                   clockReadUs: Long = 50L, serverUs: Long = 1000L, deadUs: Long = 250000L) {
  import JavaNetStack._
  import FakeEthernet._

  var now = 0L
  /** Called with the address of every I/O access; throw from it to end a run
   *  (a test of an application's main()). */
  var onAccess: Int => Unit = _ => ()

  // ---- the PHY (Const.ETH_PHY_ADDR is 1 in the shim) ----

  val PhyAddr = 1
  private var inReset = false
  private var releasedAt = -1L
  private var anStart = -1L
  private val regs = new Array[Int](32)
  private var lastBmsrRead = -1L
  /** When each MDIO transaction started, and of those, each read of BMSR. */
  val mdioAt = mutable.ArrayBuffer[Long]()
  val bmsrReadAt = mutable.ArrayBuffer[Long]()
  defaults()

  /** An RTL8211-like PHY after reset: 10/100/1000 offered. */
  private def defaults(): Unit = {
    java.util.Arrays.fill(regs, 0)
    regs(0) = 0x1140; regs(1) = 0x7949; regs(2) = 0x001C; regs(3) = 0xC915
    regs(4) = 0x01E1; regs(9) = 0x0200
  }
  /** From this time the PHY answers no MDIO transaction: every read is 0xFFFF. */
  var phyGoneFrom = Long.MaxValue
  private def answers = !inReset && releasedAt >= 0 && now - releasedAt >= readyUs && now < phyGoneFrom

  def cableAt(t: Long): Boolean = t >= cableFrom && !cableOut.exists { case (s, e) => t >= s && t < e }
  /** When the cable last came back, at or before t. */
  private def cableSince(t: Long): Long = (cableFrom +: cableOut.collect { case (_, e) if e <= t => e }).max
  private def speedOffered: Int =
    if ((regs(9) & 0x0200) != 0) 1000 else if ((regs(4) & 0x0100) != 0) 100 else 0

  /** The link as it is at t: what the PHY knows, not what BMSR says. */
  def linkAt(t: Long): Boolean =
    anStart >= 0 && !inReset && cableAt(t) && speedOffered != 0 && t - math.max(anStart, cableSince(t)) >= anUs

  /** The link at t carries frames: up, and for `deadUs` already. */
  def carriesAt(t: Long): Boolean = linkAt(t) && t - math.max(anStart, cableSince(t)) >= anUs + deadUs

  /** When the link next comes up at or after t, with nothing written to the PHY meanwhile. */
  def linkUpFrom(t: Long): Long = {
    val starts = Seq(t, anStart + anUs, cableFrom + anUs) ++ cableOut.map(_._2 + anUs)
    starts.filter(_ >= t).sorted.find(linkAt).getOrElse(Long.MaxValue)
  }

  /** Was the link down at any time in (a, b]? */
  private def linkDownIn(a: Long, b: Long): Boolean =
    !linkAt(b) || anStart > a || a < math.max(anStart, cableFrom) + anUs ||
      cableOut.exists { case (s, e) => s <= b && e + anUs > a }

  private def phyRead(r: Int): Int = r match {
    case 1 =>
      bmsrReadAt += now
      val up = linkAt(now) && !linkDownIn(lastBmsrRead, now)
      lastBmsrRead = now
      (regs(1) & ~0x0024) | (if (up) 0x0024 else 0)                         // link (latched low), AN complete
    case 5 => if (linkAt(now)) 0x41E1 else 0                                 // the partner: 10/100 all modes
    case 10 => if (linkAt(now)) 0x0800 else 0                                // the partner: 1000BASE-T FD
    case _ => regs(r)
  }
  private def phyWrite(r: Int, v: Int): Unit =
    if (r == 0) {
      regs(0) = v & ~0x0200
      if ((v & 0x0200) != 0) anStart = now
    } else regs(r) = v

  private var addr, wrData, rdData = 0
  private var busyUntil = 0L

  private def mdioWr(v: Int, a: Int): Unit =
    if (a == IoMdio + MdioRegs.ADDRESS) addr = v
    else if (a == IoMdio + MdioRegs.DATA) wrData = v & 0xFFFF
    else if (a == IoMdio + MdioRegs.PHY_RESET) {
      val held = (v & (1 << MdioRegs.PhyReset.ASSERT)) != 0
      if (held && !inReset) inReset = true
      if (!held && inReset) { inReset = false; releasedAt = now; anStart = now; defaults() }
    } else if (a == IoMdio + MdioRegs.COMMAND && (v & (1 << MdioRegs.Cmd.GO)) != 0) {
      mdioAt += now
      busyUntil = now + 30
      val phy = (addr >>> MdioRegs.ADDR_PHY.lo) & MdioRegs.ADDR_PHY.mask.toInt
      val r = (addr >>> MdioRegs.ADDR_REG.lo) & MdioRegs.ADDR_REG.mask.toInt
      val here = phy == PhyAddr && answers
      if ((v & (1 << MdioRegs.Cmd.WRITE)) != 0) { if (here) phyWrite(r, wrData) }
      else rdData = if (here) phyRead(r) else 0xFFFF
    }

  // ---- the MAC ----

  /** A frame the stack sent, when, and whether the link was up to carry it. */
  case class Sent(at: Long, frame: Array[Byte], linkUp: Boolean)
  val sent = mutable.ArrayBuffer[Sent]()
  private val rx = mutable.Queue[(Long, Array[Byte])]()
  private var rxFrame: Array[Byte] = null
  private var rxWord = 0
  private var txBits = -1
  private val txWords = mutable.ArrayBuffer[Int]()

  /** Drop what arrived while the link was down; true if a frame is ready. */
  private def rxReady: Boolean = {
    while (rx.nonEmpty && rx.head._1 <= now && !linkAt(rx.head._1)) rx.dequeue()
    rxFrame != null || (rx.nonEmpty && rx.head._1 <= now)
  }

  private def macRd(a: Int): Int =
    if (a == IoEth + MacRegs.STATUS)
      (1 << MacRegs.Status.TX_READY) | (if (rxReady) 1 << MacRegs.Status.RX_VALID else 0)
    else if (a == IoEth + MacRegs.RX_DATA) {
      if (rxFrame == null) {
        if (!rxReady) 0
        else { rxFrame = rx.dequeue()._2; rxWord = 0; rxFrame.length * 8 }
      } else {
        val w = (0 until 4).map { i =>
          val k = rxWord * 4 + i
          (if (k < rxFrame.length) rxFrame(k) & 0xFF else 0) << (8 * i)
        }.sum
        rxWord += 1
        if (rxWord * 4 >= rxFrame.length) rxFrame = null
        w
      }
    } else 0

  private def macWr(v: Int, a: Int): Unit =
    if (a == IoEth + MacRegs.STATUS) {
      if ((v & (1 << MacRegs.Ctrl.RX_FLUSH)) != 0) { rx.clear(); rxFrame = null }
    } else if (a == IoEth + MacRegs.TX_DATA) {
      if (txBits < 0) { txBits = v; txWords.clear() }
      else {
        txWords += v
        val bytes = txBits / 8
        if (txWords.size == (bytes + 3) / 4) {
          val f = Array.tabulate(bytes)(i => (txWords(i / 4) >>> (8 * (i % 4))).toByte)
          txBits = -1
          sent += Sent(now, f, linkAt(now))
          if (carriesAt(now)) server.handle(f).foreach(r => rx.enqueue((now + serverUs, r)))
        }
      }
    }

  // ---- the DHCP server behind the switch ----

  val server = new DhcpServer

  /** The DHCP messages the stack sent: when, of what type, and whether the link carried it. */
  def dhcpSent: Seq[(Long, Int, Boolean)] =
    sent.toSeq.flatMap(s => dhcpType(s.frame).map(t => (s.at, t, s.linkUp)))

  // ---- Native.rd/wr ----

  def rd(a: Int): Int = {
    onAccess(a)
    if (a == IoUsCnt) { now += clockReadUs; now.toInt }
    else {
      now += 1
      if (a == IoMdio + MdioRegs.COMMAND) { if (now < busyUntil) 1 << MdioRegs.Status.BUSY else 0 }
      else if (a == IoMdio + MdioRegs.DATA) rdData
      else macRd(a)
    }
  }

  def wr(v: Int, a: Int): Unit = {
    onAccess(a)
    now += 1
    if (a >= IoMdio && a < IoMdio + 8) mdioWr(v, a) else macWr(v, a)
  }
}

object FakeEthernet {
  val ServerIp = 0xC0A80001   // 192.168.0.1: server, router and DNS
  val LeaseIp = 0xC0A8004D    // 192.168.0.77
  val ServerMac = Array(0x02, 0x00, 0x00, 0x00, 0x00, 0x01).map(_.toByte)

  val Discover = 1; val Offer = 2; val Request = 3; val Ack = 5

  def u16(a: Array[Byte], o: Int): Int = ((a(o) & 0xFF) << 8) | (a(o + 1) & 0xFF)
  def u32(a: Array[Byte], o: Int): Int = (u16(a, o) << 16) | u16(a, o + 2)
  private def be16(a: Array[Byte], o: Int, v: Int): Unit = { a(o) = (v >> 8).toByte; a(o + 1) = v.toByte }
  private def be32(a: Array[Byte], o: Int, v: Int): Unit = { be16(a, o, v >>> 16); be16(a, o + 2, v) }

  /** The UDP payload's offset if f is an IPv4 UDP datagram to `port`. */
  private def udpPayload(f: Array[Byte], port: Int): Option[Int] =
    if (f.length < 42 || u16(f, 12) != 0x0800 || f(23) != 17) None
    else {
      val udp = 14 + (f(14) & 0x0F) * 4
      if (f.length < udp + 8 || u16(f, udp + 2) != port) None else Some(udp + 8)
    }

  /** Option 53 of a BOOTP message at b in f; 0 if absent. */
  private def messageType(f: Array[Byte], b: Int): Int = {
    if (f.length < b + 240 || u32(f, b + 236) != 0x63825363) return 0
    var o = b + 240
    while (o + 1 < f.length && (f(o) & 0xFF) != 255) {
      val code = f(o) & 0xFF
      if (code == 0) o += 1
      else {
        if (code == 53 && o + 2 < f.length) return f(o + 2) & 0xFF
        o += 2 + (f(o + 1) & 0xFF)
      }
    }
    0
  }

  /** The DHCP message type of a request the stack sent (to port 67). */
  def dhcpType(f: Array[Byte]): Option[Int] =
    udpPayload(f, 67).filter(b => f(b) == 1).map(b => messageType(f, b)).filter(_ != 0)

  /** Answers DISCOVER with an OFFER and REQUEST with an ACK, broadcast, of LeaseIp for an hour. */
  class DhcpServer {
    var answering = true
    def handle(f: Array[Byte]): Option[Array[Byte]] =
      if (!answering) None
      else udpPayload(f, 67).filter(b => f(b) == 1).flatMap { b =>
        val reply = messageType(f, b) match { case Discover => Offer; case Request => Ack; case _ => 0 }
        if (reply == 0) None else Some(frame(reply, u32(f, b + 4), f.slice(b + 28, b + 34)))
      }

    private def frame(msgType: Int, xid: Int, chaddr: Array[Byte]): Array[Byte] = {
      val opts = Seq(53, 1, msgType) ++ Seq(54, 4) ++ ip(ServerIp) ++ Seq(51, 4) ++ ip(3600) ++
        Seq(1, 4) ++ ip(0xFFFFFF00) ++ Seq(3, 4) ++ ip(ServerIp) ++ Seq(6, 4) ++ ip(ServerIp) :+ 255
      val bootp = 240 + opts.size
      val f = new Array[Byte](14 + 20 + 8 + bootp)
      for (i <- 0 until 6) f(i) = 0xFF.toByte
      System.arraycopy(ServerMac, 0, f, 6, 6)
      be16(f, 12, 0x0800)
      f(14) = 0x45; be16(f, 16, 20 + 8 + bootp); f(22) = 64; f(23) = 17
      be32(f, 26, ServerIp); be32(f, 30, 0xFFFFFFFF)
      be16(f, 24, checksum(f, 14, 20))
      be16(f, 34, 67); be16(f, 36, 68); be16(f, 38, 8 + bootp)   // UDP checksum 0: none
      val b = 42
      f(b) = 2; f(b + 1) = 1; f(b + 2) = 6
      be32(f, b + 4, xid); be16(f, b + 10, 0x8000)
      be32(f, b + 16, LeaseIp); be32(f, b + 20, ServerIp)
      System.arraycopy(chaddr, 0, f, b + 28, 6)
      be32(f, b + 236, 0x63825363)
      for ((v, i) <- opts.zipWithIndex) f(b + 240 + i) = v.toByte
      f
    }
    private def ip(v: Int) = Seq(v >>> 24, v >>> 16, v >>> 8, v).map(_ & 0xFF)
    private def checksum(a: Array[Byte], o: Int, n: Int): Int = {
      var s = 0L
      for (i <- 0 until n by 2) s += u16(a, o + i)
      while ((s >>> 16) != 0) s = (s & 0xFFFF) + (s >>> 16)
      (~s & 0xFFFF).toInt
    }
  }
}
