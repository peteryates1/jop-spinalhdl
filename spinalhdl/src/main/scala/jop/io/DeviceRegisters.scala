// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
package jop.io

/**
 * THE REGISTER MAPS OF THE ETHERNET MAC, MDIO, VGA TEXT AND VGA DMA DEVICES --
 * one definition each (status item 211).
 *
 * Each map was written three times: the RTL's decode (`is(3)`, `rdData(5)`),
 * the Java driver's `STATUS_*` masks and field shifts, and the order of the
 * driver's `volatile int` fields -- a HardwareObject's field index IS its
 * register address. Nothing tied them; `VgaText.java` had carried two
 * registers (10, 11) the RTL never had since March 2026. Now the RTL decodes
 * by these names, `ConstGenerator` writes them into Const.java for the drivers,
 * and `DeviceRegisterMapTest` holds each driver's fields to `registers`.
 * A device described with RegIf has its map from there instead (RegIfMap, item
 * 220). The Sys registers are `JopIoSpace.SysRd`/`SysWr` (item 192); SdNative's
 * status bits are checked by `SdNativeTest`.
 */

/** Bits lo .. lo+width-1 of a register. */
case class RegField(lo: Int, width: Int) {
  def hi: Int = lo + width - 1
  /** The field's mask, unshifted. */
  def mask: Long = (1L << width) - 1
}

/** One register: its address and the driver's field for it. */
case class IoReg(addr: Int, javaField: String)

trait RegisterMap {
  /** Const.java names start with this, e.g. "ETH_". */
  def prefix: String
  /** The driver under java/runtime/src/jop/com/jopdesign/hw/, if any. */
  def driver: String
  /** Every register, in address order, contiguous from 0. */
  def registers: Seq[IoReg]
  /** Single-bit flags: name -> bit. Const.java carries the MASK, 1 << bit. */
  def bits: Seq[(String, Int)]
  /** Multi-bit fields: Const.java carries <name>_SHIFT and <name>_MASK. */
  def fields: Seq[(String, RegField)]
  /** Register addresses as Const.java names them: REG_<name> -> address. */
  def regNames: Seq[(String, Int)]
  /** Anything else Const.java carries for this device. */
  def extra: Seq[(String, Int)] = Nil

  /** (name, value) for Const.java. A value fills at most 32 bits, and Const.java
    * writes it as a Java int. */
  def javaConstants: Seq[(String, Long)] =
    regNames.map { case (n, a) => (s"${prefix}REG_$n", a.toLong) } ++
    bits.map { case (n, b) => (prefix + n, 1L << b) } ++
    fields.flatMap { case (n, f) => Seq((s"$prefix${n}_SHIFT", f.lo.toLong), (s"$prefix${n}_MASK", f.mask)) } ++
    extra.map { case (n, v) => (prefix + n, v.toLong) }
}

/** jop.io.Mac -- the Ethernet MAC's I/O registers. */
object MacRegs extends RegisterMap {
  val STATUS = 0      // R status, W control
  val TX_AVAIL = 1    // R free words in the TX buffer
  val TX_DATA = 2     // W push
  val RX_DATA = 3     // R pop (a read pops)
  val RX_STATS = 4    // R errors / drops (a read clears)
  // 5-7 depend on the build: the RX capture (`rxCapture`) or the UDP echo.
  val CAP_CTRL = 5    // R capture status, W arm (bit CAP_MODE = mode)
  val CAP_START = 6   // R first entry, W read pointer
  val CAP_DATA = 7    // R entry at the pointer, which advances
  val ECHO_A = 5      // R packets received, W our MAC [31:0]
  val ECHO_B = 6      // R packets echoed, W our MAC [47:32]
  val ECHO_C = 7      // R drops ## CRC errors, W port, enable

  object Status { val TX_FLUSH = 0; val TX_READY = 1; val RX_FLUSH = 4; val RX_VALID = 5 }
  object Ctrl { val TX_FLUSH = 0; val RX_FLUSH = 4 }
  val STATS_ERRORS = RegField(0, 8)
  val STATS_DROPS = RegField(8, 8)
  /** CAP_CTRL read: the capture's status. */
  object Cap { val DONE = 0; val MODE = 1; val SAW_COMMIT = 2; val SAW_ERROR = 3 }
  /** CAP_CTRL write: arm, in this mode. NOT the read side's bit 1. */
  object CapArm { val MODE = 0 }
  val CAP_LENGTH = RegField(16, 12)
  val ECHO_MAC_HI = RegField(0, 16)
  val ECHO_PORT = RegField(0, 16)
  val ECHO_ENABLE = 16

  def prefix = "ETH_"
  def driver = "EthMac.java"
  def registers = Seq(IoReg(STATUS, "statusControl"), IoReg(TX_AVAIL, "txAvailability"),
    IoReg(TX_DATA, "txData"), IoReg(RX_DATA, "rxData"), IoReg(RX_STATS, "rxStats"))
  def regNames = Seq("STATUS" -> STATUS, "TX_AVAIL" -> TX_AVAIL, "TX_DATA" -> TX_DATA,
    "RX_DATA" -> RX_DATA, "RX_STATS" -> RX_STATS, "CAP_CTRL" -> CAP_CTRL,
    "CAP_START" -> CAP_START, "CAP_DATA" -> CAP_DATA,
    // the UDP echo's, by direction: written, then read
    "ECHO_MAC_LO" -> ECHO_A, "ECHO_MAC_HI" -> ECHO_B, "ECHO_PORT" -> ECHO_C,
    "ECHO_RECEIVED" -> ECHO_A, "ECHO_ECHOED" -> ECHO_B, "ECHO_LOST" -> ECHO_C)
  def bits = Seq("STATUS_TX_FLUSH" -> Status.TX_FLUSH, "STATUS_TX_READY" -> Status.TX_READY,
    "STATUS_RX_FLUSH" -> Status.RX_FLUSH, "STATUS_RX_VALID" -> Status.RX_VALID,
    "CTRL_TX_FLUSH" -> Ctrl.TX_FLUSH, "CTRL_RX_FLUSH" -> Ctrl.RX_FLUSH,
    "CAP_DONE" -> Cap.DONE, "CAP_MODE" -> Cap.MODE,
    "CAP_SAW_COMMIT" -> Cap.SAW_COMMIT, "CAP_SAW_ERROR" -> Cap.SAW_ERROR,
    "CAP_ARM_MODE" -> CapArm.MODE, "ECHO_ENABLE" -> ECHO_ENABLE)
  def fields = Seq("STATS_ERRORS" -> STATS_ERRORS, "STATS_DROPS" -> STATS_DROPS,
    "CAP_LENGTH" -> CAP_LENGTH, "ECHO_MAC_HI" -> ECHO_MAC_HI, "ECHO_PORT" -> ECHO_PORT)
}

/** jop.io.Mdio -- the PHY management port and the Ethernet interrupt control. */
object MdioRegs extends RegisterMap {
  val COMMAND = 0     // R status, W command
  val DATA = 1        // R read data, W write data
  val ADDRESS = 2     // W PHY and register address
  val PHY_RESET = 3   // W the PHY reset (active-high here, active-low pin)
  val INT = 4         // R pending (a read clears), W enable

  object Status { val BUSY = 0 }
  object Cmd { val GO = 0; val WRITE = 1 }
  object PhyReset { val ASSERT = 0 }
  object Irq { val ETH_RX = 0; val ETH_TX = 1; val MDIO = 2 }
  val DATA_FIELD = RegField(0, 16)
  val ADDR_REG = RegField(0, 5)
  val ADDR_PHY = RegField(5, 5)

  def prefix = "MDIO_"
  def driver = "Mdio.java"
  def registers = Seq(IoReg(COMMAND, "command"), IoReg(DATA, "data"), IoReg(ADDRESS, "address"),
    IoReg(PHY_RESET, "phyReset"), IoReg(INT, "intControl"))
  def regNames = Seq("COMMAND" -> COMMAND, "DATA" -> DATA, "ADDRESS" -> ADDRESS,
    "PHY_RESET" -> PHY_RESET, "INT" -> INT)
  def bits = Seq("STATUS_BUSY" -> Status.BUSY, "CMD_GO" -> Cmd.GO, "CMD_WRITE" -> Cmd.WRITE,
    "PHY_RESET_ASSERT" -> PhyReset.ASSERT,
    "INT_ETH_RX" -> Irq.ETH_RX, "INT_ETH_TX" -> Irq.ETH_TX, "INT_MDIO" -> Irq.MDIO)
  def fields = Seq("DATA" -> DATA_FIELD, "ADDR_REG" -> ADDR_REG, "ADDR_PHY" -> ADDR_PHY)
}

/** jop.io.VgaText -- the 80x30 text display. */
object VgaTextRegs extends RegisterMap {
  val STATUS = 0        // R status, W control
  val CURSOR = 1        // R/W cursor position
  val CHAR_ATTR = 2     // W character + attribute at the cursor, which advances
  val DEFAULT_ATTR = 3  // R/W the attribute a clear fills with
  val PALETTE = 4       // W one palette entry
  val COLUMNS = 5       // R
  val ROWS = 6          // R
  val DIRECT = 7        // W character + attribute at a position
  val CLEAR = 8         // W clear the screen
  val SCROLL = 9        // W scroll up one row

  object Status { val ENABLED = 0; val VBLANK = 1; val BUSY = 2 }
  object Ctrl { val ENABLE = 0 }
  val CURSOR_COL = RegField(0, 7)
  val CURSOR_ROW = RegField(8, 5)
  val CHAR = RegField(0, 8)
  val ATTR = RegField(8, 8)
  val DEFAULT_ATTR_FIELD = RegField(0, 8)
  val PALETTE_RGB = RegField(0, 16)
  val PALETTE_INDEX = RegField(16, 4)
  val DIRECT_COL = RegField(16, 7)
  val DIRECT_ROW = RegField(24, 5)
  /** An attribute byte: foreground colour (a palette index) low, background high. */
  val ATTR_FG = RegField(0, 4)
  val ATTR_BG = RegField(4, 4)

  /** The reset palette: CGA's 16 colours in RGB565, by the name Java uses. */
  val DefaultPalette: Seq[(String, Int)] = Seq(
    "BLACK" -> 0x0000, "BLUE" -> 0x0015, "GREEN" -> 0x0540, "CYAN" -> 0x0555,
    "RED" -> 0xA800, "MAGENTA" -> 0xA815, "BROWN" -> 0xAAA0, "LIGHT_GRAY" -> 0xAD55,
    "DARK_GRAY" -> 0x52AA, "LIGHT_BLUE" -> 0x52BF, "LIGHT_GREEN" -> 0x57EA,
    "LIGHT_CYAN" -> 0x57FF, "LIGHT_RED" -> 0xFAAA, "LIGHT_MAGENTA" -> 0xFABF,
    "YELLOW" -> 0xFFEA, "WHITE" -> 0xFFFF)

  def prefix = "VGA_"
  def driver = "VgaText.java"
  def registers = Seq(IoReg(STATUS, "statusControl"), IoReg(CURSOR, "cursorPos"),
    IoReg(CHAR_ATTR, "charAttr"), IoReg(DEFAULT_ATTR, "defaultAttr"), IoReg(PALETTE, "paletteWrite"),
    IoReg(COLUMNS, "columns"), IoReg(ROWS, "rows"), IoReg(DIRECT, "directWrite"),
    IoReg(CLEAR, "clearScreen"), IoReg(SCROLL, "scrollUp"))
  def regNames = Seq("STATUS" -> STATUS, "CURSOR" -> CURSOR, "CHAR_ATTR" -> CHAR_ATTR,
    "DEFAULT_ATTR" -> DEFAULT_ATTR, "PALETTE" -> PALETTE, "COLUMNS" -> COLUMNS, "ROWS" -> ROWS,
    "DIRECT" -> DIRECT, "CLEAR" -> CLEAR, "SCROLL" -> SCROLL)
  def bits = Seq("STATUS_ENABLED" -> Status.ENABLED, "STATUS_VBLANK" -> Status.VBLANK,
    "STATUS_BUSY" -> Status.BUSY, "CTRL_ENABLE" -> Ctrl.ENABLE)
  def fields = Seq("CURSOR_COL" -> CURSOR_COL, "CURSOR_ROW" -> CURSOR_ROW, "CHAR" -> CHAR,
    "ATTR" -> ATTR, "DEFAULT_ATTR" -> DEFAULT_ATTR_FIELD, "PALETTE_RGB" -> PALETTE_RGB,
    "PALETTE_INDEX" -> PALETTE_INDEX, "DIRECT_COL" -> DIRECT_COL, "DIRECT_ROW" -> DIRECT_ROW,
    "ATTR_FG" -> ATTR_FG, "ATTR_BG" -> ATTR_BG)
  override def extra = DefaultPalette.map(_._1).zipWithIndex.map { case (n, i) => s"COLOR_$n" -> i }
}

/** jop.io.VgaBmbDma -- the framebuffer display. */
object VgaDmaRegs extends RegisterMap {
  val STATUS = 0   // R status, W control
  val BASE = 1     // R/W framebuffer base address
  val SIZE = 2     // R/W framebuffer size in bytes

  object Status { val ENABLED = 0; val VSYNC_PENDING = 1; val UNDERRUN = 2 }
  object Ctrl { val ENABLE = 0; val CLEAR_VSYNC = 1 }

  def prefix = "VGA_DMA_"
  def driver = "VgaDma.java"
  def registers = Seq(IoReg(STATUS, "statusControl"), IoReg(BASE, "baseAddr"), IoReg(SIZE, "fbSize"))
  def regNames = Seq("STATUS" -> STATUS, "BASE" -> BASE, "SIZE" -> SIZE)
  def bits = Seq("STATUS_ENABLED" -> Status.ENABLED, "STATUS_VSYNC_PENDING" -> Status.VSYNC_PENDING,
    "STATUS_UNDERRUN" -> Status.UNDERRUN, "CTRL_ENABLE" -> Ctrl.ENABLE,
    "CTRL_CLEAR_VSYNC" -> Ctrl.CLEAR_VSYNC)
  def fields = Nil
}

/** jop.io.Eth -- one I/O window for the MAC and the MDIO block. */
object EthRegs {
  /** The address bit that selects MDIO (1) over the MAC (0). */
  val MDIO_SELECT = 3
  /** MDIO's offset from the Ethernet base: Const.IO_MDIO = IO_ETH + this. */
  def MDIO_OFFSET: Int = 1 << MDIO_SELECT
}

object DeviceRegisters {
  val all: Seq[RegisterMap] = Seq(MacRegs, MdioRegs, VgaTextRegs, VgaDmaRegs)
}
