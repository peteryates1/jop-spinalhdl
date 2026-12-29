// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package jop.ddr3

/**
 * What the MIG reads out of `app_addr`, for every model of it here.
 *
 * From the generated core itself (`mig_7series_v4_2_ui_cmd.v`, for
 * MEM_ADDR_ORDER = BANK_ROW_COLUMN) and each board's `mig.prj`: ten column
 * bits, fourteen row bits, three bank bits. A COLUMN IS ONE 16-BIT WORD, not a
 * byte. The bit above them is the rank, and a core of one rank ignores it.
 *
 * Until 2026-12-29 four models each took a byte address, as the adapter did, so
 * none could see that half the memory was never reached (status item 236).
 */
object MigAddress {
  val ColumnBits = 10
  val RowBits = 14
  val BankBits = 3
  val DqBytes = 2
  /** Beats of one burst, and so the columns of one 128-bit line. */
  val Burst = 8
  /** What the chip holds. */
  val bytes: BigInt = (BigInt(1) << (ColumnBits + RowBits + BankBits)) * DqBytes

  /** The 128-bit line that `appAddr` reaches, counted from the chip's first. */
  def line(appAddr: BigInt): BigInt = {
    require(appAddr % Burst == 0, s"a burst from the middle of a line: app_addr 0x${appAddr.toString(16)}")
    (appAddr & ((BigInt(1) << (ColumnBits + RowBits + BankBits)) - 1)) / Burst
  }
}
