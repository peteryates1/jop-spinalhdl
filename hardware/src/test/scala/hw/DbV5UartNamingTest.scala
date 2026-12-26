// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package hw

import org.scalatest.funsuite.AnyFunSuite

/**
 * The DB_FPGA V5's RP2040 UARTs are named from the FPGA's side, both of them
 * (status item 216, step 2: the board data right before it moves).
 *
 * `TXD` is the FPGA's transmit, so it must land on the pin the RP2040
 * RECEIVES on, and `RXD` on the pin it transmits on. UART0 was named from the
 * RP2040's side once, and the generated XDC crossed the console: silence at
 * every baud (see the comment on `boards/qmtech-fpga-db-v5.toml`). UART1 kept the
 * RP2040's directions until 2026-12-24. No preset uses it, so nothing
 * generated changes; a design that used it would have been deaf and mute.
 *
 * The RP2040's own pins, from docs/boards/qmtech-db-fpga-v5.md (its GPIO
 * table) and the board comment: GPIO0 TX on J3:7, GPIO1 RX on J3:8 (UART0,
 * verified by hardware loopback); GPIO4 TX on J2:42, GPIO5 RX on J2:41 (UART1,
 * from the doc; not run).
 */
class DbV5UartNamingTest extends AnyFunSuite {

  /** UART -> (the RP2040's TX pin, its RX pin). */
  private val rp2040 = Seq(
    ("UART0", "TXD", "RXD", "J3:7", "J3:8"),
    ("UART1", "TXD1", "RXD1", "J2:42", "J2:41"))

  private lazy val mapping: Map[String, String] =
    Board.named("qmtech-fpga-db-v5").devices.find(_.part == "RP2040")
      .getOrElse(fail("the DB_FPGA V5 declares no RP2040")).mapping

  for ((uart, txd, rxd, picoTx, picoRx) <- rp2040) {
    test(s"$uart: $txd (the FPGA's transmit) lands where the RP2040 receives, $rxd where it transmits") {
      assert(mapping.get(txd).contains(picoRx),
        s"$txd is on ${mapping.get(txd)}: the FPGA would transmit into the RP2040's own TX pin ($picoTx), " +
          s"not its RX ($picoRx)")
      assert(mapping.get(rxd).contains(picoTx),
        s"$rxd is on ${mapping.get(rxd)}: the FPGA would listen to the RP2040's RX pin ($picoRx), " +
          s"not its TX ($picoTx)")
    }
  }
}
