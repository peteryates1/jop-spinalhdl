// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw

/**
 * A single-ended I/O standard, as a board wires a bank to it.
 *
 * The FACT is the standard and its voltage; each toolchain spells it its own
 * way, and the spelling belongs to the generator that writes it (status item
 * 104). Until 2026-12-08 a board stated the spelling: `Board.ioStandard` was
 * Vivado's "LVCMOS33", `portIoStandards` Quartus's "2.5 V", and the Quartus
 * project wrote "3.3-V LVCMOS" device-wide whatever the board said -- so the
 * board's default reached only the LPF, and a per-port standard only the QSF.
 */
sealed abstract class IoStandard(
  /** Quartus's IO_STANDARD / STRATIX_DEVICE_IO_STANDARD value. */
  val quartusName: String,
  /** Vivado's IOSTANDARD. */
  val vivadoName: String,
  /** nextpnr's LPF IO_TYPE. */
  val lpfName: String) {

  /** This standard as `m`'s toolchain names it; refused where that toolchain
    * has none (TMDS_33 is Vivado's only). */
  def nameFor(m: Manufacturer): String = {
    val n = m match {
      case Manufacturer.Altera  => quartusName
      case Manufacturer.Xilinx  => vivadoName
      case Manufacturer.Lattice => lpfName
    }
    require(n.nonEmpty, s"$this has no $m name")
    n
  }
}

object IoStandard {
  case object Lvcmos33 extends IoStandard("3.3-V LVCMOS", "LVCMOS33", "LVCMOS33")
  case object Lvcmos25 extends IoStandard("2.5 V", "LVCMOS25", "LVCMOS25")
  case object Lvcmos18 extends IoStandard("1.8 V", "LVCMOS18", "LVCMOS18")
  /** TMDS_33: HDMI/DVI's differential pairs on a 3.3 V Xilinx bank, each of
    * the pair's pins constrained alike. Vivado's only: Quartus and nextpnr
    * have no such standard, and their renderers refuse it (status item 216,
    * step 5: the Atari 800's HDMI). */
  case object Tmds33 extends IoStandard("", "TMDS_33", "")
}
