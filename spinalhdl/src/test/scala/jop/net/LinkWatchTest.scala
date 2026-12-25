// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.net

import org.scalatest.funsuite.AnyFunSuite
import java.lang.reflect.InvocationTargetException

/**
 * The stack watches the link after NetLoop.init (status item 217).
 *
 * EthDriver.init waits 10 s for a link and NetLoop started DHCP only if it
 * found one. On the Wukong, after failed gigabit attempts, the switch port
 * stayed downshifted for a minute or two: init reported no link, and the
 * link that came back later went unused. A cable plugged in after power-on
 * was lost the same way, and one pulled and put back was never noticed.
 *
 * NetLoop.init and NetLoop.poll run here against FakeEthernet: a PHY whose
 * link follows a cable, the MAC, a DHCP server, and a microsecond clock that
 * moves only when the stack touches I/O. FakeEthernet's PHY starts
 * autonegotiating when init restarts it, about 0.22 s after power-on, and
 * links 1.5 s after that or after the cable's return. Its link carries
 * nothing for the first 0.25 s, as the Wukong's did.
 */
class LinkWatchTest extends AnyFunSuite {
  import FakeEthernet._

  val S = 1000000L   // one second, in microseconds

  class Stack(val net: FakeEthernet, useDhcp: Boolean = true) {
    val s = JavaNetStack.load(gigabit = true)
    s.install((net.rd, net.wr))
    s.setStatic("NetConfig", "useDhcp", java.lang.Boolean.valueOf(useDhcp))
    private val pollMethod = s.cls("NetLoop").getMethod("poll")
    private val out = s.cls("com.jopdesign.sys.JVMHelp").getField("out").get(null).asInstanceOf[java.lang.StringBuilder]
    private val ipField = s.cls("NetConfig").getField("ip")
    var polls = 0L
    /** When the stack printed each "Link UP", and when each lease of LeaseIp landed. */
    val linkUpAt = scala.collection.mutable.ArrayBuffer[Long]()
    val leaseAt = scala.collection.mutable.ArrayBuffer[Long]()
    private var seen = 0
    private var lastIp = 0

    private def observe(): Unit = {
      if (out.length != seen) {
        if (out.substring(seen).contains("Link UP")) linkUpAt += net.now
        seen = out.length
      }
      val now = ip
      if (now != lastIp) { lastIp = now; if (now == LeaseIp) leaseAt += net.now }
    }
    def init(): Boolean = {
      val up = s.static("NetLoop", "init").asInstanceOf[java.lang.Boolean].booleanValue
      observe()
      up
    }
    def poll(): Unit =
      try { pollMethod.invoke(null); polls += 1; observe() }
      catch { case e: InvocationTargetException => throw e.getCause }
    def pollUntil(t: Long): Unit = while (net.now < t) poll()
    def ip: Int = ipField.get(null).asInstanceOf[Integer].intValue
    def console: String = out.toString
    /** What the stack said about the link, in order. */
    def linkLines: Seq[String] = console.linesIterator.filter(_.startsWith("Link")).toSeq
    def dhcpAfter(t: Long, msgType: Int): Option[Long] =
      net.dhcpSent.collectFirst { case (at, `msgType`, _) if at >= t => at }
    def transcript: String = s"console:\n$console\nDHCP sent (us, type, link): ${net.dhcpSent.mkString(" ")}"
  }

  def ipString(ip: Int): String = Seq(24, 16, 8, 0).map(sh => (ip >>> sh) & 0xFF).mkString(".")

  /** The cable plugged in after init has given up, at five phases of the
   *  watch's looks: init restarts autonegotiation at 0.22 s, waits 10 s for
   *  a link, and returns at about 12 s without one. Each stack polled for
   *  20 s after the cable, with the time its link came up. */
  def lateLinks(): Seq[(Stack, Long)] = for (k <- 0 until 5) yield {
    val from = 20 * S + k * 100000L
    val st = new Stack(new FakeEthernet(cableFrom = from))
    assert(!st.init(), "init found a link with the cable out")
    st.pollUntil(from + 20 * S)
    (st, st.net.linkUpFrom(from))
  }

  test("a link that comes up after init has given up is used: a lease within 1.5 s of it, at any phase of the watch") {
    for ((st, up) <- lateLinks()) {
      assert(st.leaseAt.nonEmpty, s"no lease after the link came up at ${up / 1000} ms\n" + st.transcript)
      assert(st.leaseAt.head - up <= 1500000L,
        s"the lease came ${(st.leaseAt.head - up) / 1000} ms after the link (up at ${up / 1000} ms)\n" + st.transcript)
      assert(st.linkLines == Seq("Link DOWN", "Link UP 1000M"), st.transcript)
    }
  }

  test("DHCP waits a look after the link comes up: nothing is sent into its first 0.4 s, which the Wukong's switch port dropped") {
    val first = lateLinks().map { case (st, up) => st.dhcpAfter(up, Discover).map(_ - up).getOrElse(Long.MaxValue) }
    assert(!first.contains(Long.MaxValue), s"no DISCOVER after the link came up, in ${first.count(_ == Long.MaxValue)} of five phases")
    assert(first.min >= 400000L, s"the first DISCOVER after the link came up, for five phases: ${first.map(_ / 1000)} ms")
  }

  test("a link that comes up is seen within half a second: while it is down, BMSR is read past its latched-low bit") {
    // The first read after the link comes up returns 0 (latched since it was
    // down). Read once per look, the link is seen a look later: 0.5-1 s.
    val seen = lateLinks().map { case (st, up) => st.linkUpAt.find(_ >= up).map(_ - up).getOrElse(Long.MaxValue) }
    assert(seen.max <= 520000L, s"Link UP printed after the link came up, for five phases: ${seen.map(_ / 1000)} ms")
  }

  test("with DHCP and no link at init there is no address: the static default does not stand in for a lease") {
    val st = new Stack(new FakeEthernet(cableFrom = 20 * S))
    assert(!st.init(), "init found a link with the cable out")
    assert(st.ip == 0, s"the address is ${ipString(st.ip)} with no lease")
  }

  test("a link that drops and returns: DHCP starts again when it is back, and the lease is given up while it is down") {
    val st = new Stack(new FakeEthernet(cableOut = Seq((30 * S, 35 * S))))
    assert(st.init(), st.transcript)
    st.pollUntil(25 * S)
    assert(st.ip == LeaseIp, "no lease at first\n" + st.transcript)
    st.pollUntil(33 * S)
    val ipWhileDown = st.ip
    st.pollUntil(50 * S)
    val back = st.net.linkUpFrom(35 * S)
    val lease = st.leaseAt.find(_ >= back)
    assert(lease.nonEmpty && lease.get - back <= 1500000L,
      s"no lease within 1.5 s of the link's return at ${back / 1000} ms\n" + st.transcript)
    assert(st.ip == LeaseIp, s"address ${ipString(st.ip)} after the link came back\n" + st.transcript)
    assert(st.linkLines == Seq("Link UP 1000M", "Link DOWN", "Link UP 1000M"), st.transcript)
    assert(ipWhileDown == 0, s"the cable had been out for 3 s and the address was still ${ipString(ipWhileDown)}")
  }

  test("DHCP stops while the link is down: nothing is sent into it") {
    // The server is silent, so DHCP is still discovering -- resending every
    // 4 s -- when the cable goes out at 10 s, for 20 s.
    val net = new FakeEthernet(cableOut = Seq((10 * S, 30 * S)))
    net.server.answering = false
    val st = new Stack(net)
    assert(st.init(), st.transcript)
    st.pollUntil(40 * S)
    assert(net.dhcpSent.exists(_._1 < 10 * S), "DHCP never started\n" + st.transcript)
    val intoDeadLink = net.dhcpSent.filter { case (at, _, _) => at > 10 * S + S / 2 && at < 30 * S }
    assert(intoDeadLink.isEmpty, s"DHCP sent ${intoDeadLink.size} messages while the link was down\n" + st.transcript)
    val back = net.linkUpFrom(30 * S)
    assert(st.dhcpAfter(back, Discover).exists(_ - back <= 1500000L),
      s"no DISCOVER within 1.5 s of the link's return at ${back / 1000} ms\n" + st.transcript)
  }

  test("a drop the stack did not see -- the application was busy elsewhere -- is noticed: the PHY's link bit latches low") {
    // The cable is out from 30 to 31 s (the link from 30 to 32.5 s) while
    // nothing calls poll, from 25 to 40 s. At 40 s the link is up, and only
    // BMSR's latched-low link bit says that it went down. A watch that reads
    // the register twice whenever it looks sees an unbroken link.
    val st = new Stack(new FakeEthernet(cableOut = Seq((30 * S, 31 * S))))
    assert(st.init(), st.transcript)
    st.pollUntil(25 * S)
    assert(st.ip == LeaseIp, "no lease at first\n" + st.transcript)
    st.net.now = 40 * S
    st.pollUntil(45 * S)
    assert(st.linkLines == Seq("Link UP 1000M", "Link DOWN", "Link UP 1000M"), st.transcript)
    assert(st.dhcpAfter(40 * S, Discover).exists(_ - 40 * S <= 2 * S),
      "no new DISCOVER after the drop\n" + st.transcript)
    assert(st.ip == LeaseIp, s"address ${ipString(st.ip)} after the drop\n" + st.transcript)
  }

  test("the watch costs poll a clock read: the PHY is read at least every second and at most every 250 ms") {
    val st = new Stack(new FakeEthernet())
    assert(st.init(), st.transcript)
    st.pollUntil(10 * S)
    val polls0 = st.polls
    st.pollUntil(30 * S)
    val window = st.net.mdioAt.filter(t => t >= 10 * S && t < 30 * S)
    assert(st.polls - polls0 > 20000, s"only ${st.polls - polls0} polls in 20 s")
    assert(window.size <= 80, s"${window.size} MDIO transactions in 20 s of a steady link")
    assert(st.net.bmsrReadAt.count(t => t >= 10 * S && t < 30 * S) >= 20,
      s"the link status was read ${st.net.bmsrReadAt.count(t => t >= 10 * S && t < 30 * S)} times in 20 s")
  }

  test("a PHY that stops answering MDIO is no link: a read of 0xFFFF, the line pulled high, is not a BMSR") {
    val net = new FakeEthernet()
    net.phyGoneFrom = 20 * S
    val st = new Stack(net)
    assert(st.init(), st.transcript)
    st.pollUntil(25 * S)
    assert(st.linkLines == Seq("Link UP 1000M", "Link DOWN"), st.transcript)
    assert(st.ip == 0, s"address ${ipString(st.ip)} with no PHY")
  }

  test("with a static address, link changes are reported and the address is left alone: no DHCP") {
    val st = new Stack(new FakeEthernet(cableOut = Seq((20 * S, 25 * S))), useDhcp = false)
    val static = st.ip
    assert(st.init(), st.transcript)
    st.pollUntil(35 * S)
    assert(st.ip == static, s"the static address became ${ipString(st.ip)}")
    assert(st.net.dhcpSent.isEmpty, st.transcript)
    assert(st.linkLines == Seq("Link UP 1000M", "Link DOWN", "Link UP 1000M"), st.transcript)
  }

  // ---- NetTest, the board test, on the same fake ----

  /** Ends a run of an application's main(). */
  class StopRun(why: String) extends RuntimeException(why)

  /**
   * NetTest's main() against net, until its console satisfies `done`, the
   * clock passes `limit`, or it has stopped -- touching only the watchdog,
   * 200 times in a row. Returns the console.
   */
  def runNetTest(net: FakeEthernet, limit: Long, done: String => Boolean = _ => false): String = {
    val s = JavaNetStack.load(gigabit = true, apps = Seq(JavaNetStack.appSource("Small", "test/NetTest.java")))
    s.install((net.rd, net.wr))
    val out = s.cls("com.jopdesign.sys.JVMHelp").getField("out").get(null).asInstanceOf[java.lang.StringBuilder]
    var wdInARow = 0
    var seen = 0
    net.onAccess = { a =>
      if (a == JavaNetStack.IoWd) {
        wdInARow += 1
        if (wdInARow > 200) throw new StopRun("stopped")
        if (out.length != seen) { seen = out.length; if (done(out.toString)) throw new StopRun("done") }
      } else wdInARow = 0
      if (net.now > limit) throw new StopRun("time")
    }
    try s.static("test.NetTest", "main", Array[String]())
    catch { case _: StopRun => }
    out.toString
  }

  test("NetTest waits for a link that comes up after init, says so, and gets its address") {
    val net = new FakeEthernet(cableFrom = 20 * S)
    val out = runNetTest(net, 60 * S, _.contains("Ready"))
    assert(out.contains("Link DOWN\nWaiting for the link\n"), out)
    assert(out.linesIterator.exists(_.startsWith("IP=192.168.0.77")), out)
    assert(out.contains("Ready"), out)
  }

  test("NetTest with a link at init gets its address as before") {
    val out = runNetTest(new FakeEthernet(), 30 * S, _.contains("Ready"))
    assert(out.linesIterator.exists(_.startsWith("IP=192.168.0.77")), out)
    assert(out.contains("Ready"), out)
  }

  test("NetTest reports the new address after the link drops and returns") {
    val net = new FakeEthernet(cableOut = Seq((20 * S, 25 * S)))
    val out = runNetTest(net, 40 * S)
    assert(out.linesIterator.count(_.startsWith("IP=192.168.0.77")) == 2, out)
  }
}
