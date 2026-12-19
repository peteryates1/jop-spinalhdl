// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.net

import org.scalatest.funsuite.AnyFunSuite
import scala.collection.mutable.ArrayBuffer

/**
 * EthDriver's side of the MAC's register contract (jop.io.Mac), on the host
 * (JavaNetStack): what it writes where.
 */
class EthDriverTest extends AnyFunSuite {
  import JavaNetStack._

  test("udpEcho writes the board's MAC, then the port with the enable bit, where the MAC takes them") {
    // jop.io.Mac with udpEcho: 5 = MAC bytes 2..5, 6 = bytes 0..1 in 15:0,
    // 7 = the port in 15:0 and enable in bit 16 -- UdpEchoTest drives the
    // hardware with the same writes.
    val s = load()
    val writes = ArrayBuffer[(Int, Int)]()
    s.install((_ => 0, (v, a) => writes += ((a, v))))
    s.static("EthDriver", "udpEcho", Int.box(7007))
    import jop.io.MacRegs._
    assert(writes.toSeq == Seq((IoEth + ECHO_A, MacLo), (IoEth + ECHO_B, MacHi),
      (IoEth + ECHO_C, (1 << ECHO_ENABLE) | (7007 << ECHO_PORT.lo))),
      writes.map { case (a, v) => f"$a%#x <- $v%#x" })
  }

  test("the echo's counts are read from registers 5, 6 and 7") {
    val s = load()
    s.install((a => a * 3, (_, _) => ()))
    assert(s.static("EthDriver", "udpEchoReceived") == Int.box((IoEth + jop.io.MacRegs.ECHO_A) * 3))
    assert(s.static("EthDriver", "udpEchoSent") == Int.box((IoEth + jop.io.MacRegs.ECHO_B) * 3))
    assert(s.static("EthDriver", "udpEchoLost") == Int.box((IoEth + jop.io.MacRegs.ECHO_C) * 3))
  }
}
