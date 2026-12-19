// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._
import spinal.lib._

/**
 * MDIO Management Controller — IEEE 802.3 clause 22
 *
 * Generates MDIO frames for PHY register access via MDC/MDIO pins.
 * Also provides PHY hardware reset control and interrupt enable registers.
 *
 * Address map (sub-addresses relative to assigned I/O device slot):
 *   0x0 read  — bit 0 = busy
 *   0x0 write — bit 0 = go, bit 1 = write(1)/read(0)
 *   0x1 read  — MDIO read data [15:0]
 *   0x1 write — MDIO write data [15:0]
 *   0x2 write — [4:0] = reg addr, [9:5] = PHY addr
 *   0x3 write — bit 0 = PHY reset (active-low output, active-high register)
 *   0x4 read  — interrupt pending: bit 0=ETH RX, bit 1=ETH TX, bit 2=MDIO done
 *   0x4 write — interrupt enable mask: bit 0=ETH RX, bit 1=ETH TX, bit 2=MDIO done
 *
 * MDIO frame format (clause 22):
 *   Preamble(32x'1') + ST('01') + OP('10'=read/'01'=write) +
 *   PHYAD(5) + REGAD(5) + TA(2) + DATA(16)
 *
 * @param clkDivider MDC clock divider (MDC = sysClk / (2 * clkDivider))
 */
case class Mdio(clkDivider: Int = 40) extends Component with HasBusIo {
  val bus = new Bundle {
    val addr   = in UInt(4 bits)
    val rd     = in Bool()
    val wr     = in Bool()
    val wrData = in Bits(32 bits)
    val rdData = out Bits(32 bits)

    // Interrupt inputs from Eth (active-high pulses)
    val ethRxInt = in Bool()
    val ethTxInt = in Bool()

    // Combined interrupt output to Sys
    val interrupt = out Bool()
  }

  val io = new Bundle {
    // MDIO pins
    val mdc      = out Bool()
    val mdioOut  = out Bool()
    val mdioOe   = out Bool()
    val mdioIn   = in Bool()

    // PHY reset (directly active-low output)
    val phyReset = out Bool()
  }

  // ========================================================================
  // Registers
  // ========================================================================

  val phyAddr  = Reg(UInt(5 bits)) init(0)
  val regAddr  = Reg(UInt(5 bits)) init(0)
  val wrData   = Reg(Bits(16 bits)) init(0)
  val rdData   = Reg(Bits(16 bits)) init(0)
  val isWrite  = Reg(Bool()) init(False)
  val phyRstReg = Reg(Bool()) init(True)  // Start with PHY in reset

  // Interrupt enable and pending
  val intEnableRx   = Reg(Bool()) init(False)
  val intEnableTx   = Reg(Bool()) init(False)
  val intEnableMdio = Reg(Bool()) init(False)

  // MDIO done interrupt: pulse on falling edge of busy
  val mdioDoneReg   = Reg(Bool()) init(False)

  // PHY reset output (active-low)
  io.phyReset := ~phyRstReg

  // ========================================================================
  // MDC Clock Divider
  // ========================================================================

  val clkCnt = Reg(UInt(log2Up(clkDivider) bits)) init(0)
  val mdcReg = Reg(Bool()) init(False)
  val mdcRise = False  // Pulse on MDC rising edge (work happens here)

  when(clkCnt === (clkDivider - 1)) {
    clkCnt := 0
    mdcReg := ~mdcReg
    mdcRise := ~mdcReg  // Rising edge when transitioning 0->1
  } otherwise {
    clkCnt := clkCnt + 1
  }
  // Pipeline MDC by one extra cycle so registered MDIO outputs have
  // one full system clock (12.5ns at 80MHz) of setup time before MDC rises.
  io.mdc := RegNext(mdcReg) init(False)

  // ========================================================================
  // MDIO State Machine
  // ========================================================================

  object MdioState extends SpinalEnum {
    val IDLE, PREAMBLE, START, OPCODE, PHY_ADDR, REG_ADDR, TURNAROUND, DATA = newElement()
  }

  val state   = Reg(MdioState()) init(MdioState.IDLE)
  val bitCnt  = Reg(UInt(6 bits)) init(0)
  val busy    = state =/= MdioState.IDLE
  val shiftReg = Reg(Bits(16 bits)) init(0)

  // Registered MDIO outputs — updated only on mdcRise, hold value otherwise.
  // This eliminates the off-by-one bug where a combinational hold block
  // would use updated bitCnt/state registers (next bit's values) at the
  // actual MDC rising edge.
  val mdioOutReg = Reg(Bool()) init(True)
  val mdioOeReg  = Reg(Bool()) init(False)
  io.mdioOut := mdioOutReg
  io.mdioOe  := mdioOeReg

  when(mdcRise) {
    switch(state) {
      is(MdioState.IDLE) {
        mdioOutReg := True
        mdioOeReg  := False
      }

      is(MdioState.PREAMBLE) {
        mdioOutReg := True
        mdioOeReg  := True
        bitCnt := bitCnt + 1
        when(bitCnt === 31) {
          state  := MdioState.START
          bitCnt := 0
        }
      }

      is(MdioState.START) {
        mdioOeReg := True
        when(bitCnt === 0) {
          mdioOutReg := False  // ST bit 0 = '0'
        } otherwise {
          mdioOutReg := True   // ST bit 1 = '1'
        }
        bitCnt := bitCnt + 1
        when(bitCnt === 1) {
          state  := MdioState.OPCODE
          bitCnt := 0
        }
      }

      is(MdioState.OPCODE) {
        mdioOeReg := True
        when(bitCnt === 0) {
          // OP[1]: read='1', write='0'
          mdioOutReg := ~isWrite
        } otherwise {
          // OP[0]: read='0', write='1'
          mdioOutReg := isWrite
        }
        bitCnt := bitCnt + 1
        when(bitCnt === 1) {
          state  := MdioState.PHY_ADDR
          bitCnt := 0
        }
      }

      is(MdioState.PHY_ADDR) {
        mdioOeReg  := True
        mdioOutReg := phyAddr(4 - bitCnt.resized)
        bitCnt := bitCnt + 1
        when(bitCnt === 4) {
          state  := MdioState.REG_ADDR
          bitCnt := 0
        }
      }

      is(MdioState.REG_ADDR) {
        mdioOeReg  := True
        mdioOutReg := regAddr(4 - bitCnt.resized)
        bitCnt := bitCnt + 1
        when(bitCnt === 4) {
          state  := MdioState.TURNAROUND
          bitCnt := 0
        }
      }

      is(MdioState.TURNAROUND) {
        when(isWrite) {
          // Write: drive TA = '10'
          mdioOeReg := True
          when(bitCnt === 0) {
            mdioOutReg := True
          } otherwise {
            mdioOutReg := False
          }
        } otherwise {
          // Read: release bus (tristate), PHY drives TA
          mdioOeReg := False
        }
        bitCnt := bitCnt + 1
        when(bitCnt === 1) {
          state  := MdioState.DATA
          bitCnt := 0
          when(isWrite) {
            shiftReg := wrData
          }
        }
      }

      is(MdioState.DATA) {
        when(isWrite) {
          mdioOeReg  := True
          mdioOutReg := shiftReg(15)
          shiftReg   := shiftReg |<< 1
        } otherwise {
          mdioOeReg := False
          shiftReg  := shiftReg(14 downto 0) ## io.mdioIn
        }
        bitCnt := bitCnt + 1
        when(bitCnt === 15) {
          when(!isWrite) {
            rdData := shiftReg(14 downto 0) ## io.mdioIn
          }
          state  := MdioState.IDLE
          bitCnt := 0
          mdioDoneReg := True
        }
      }
    }
  }

  // ========================================================================
  // Interrupt Logic
  // ========================================================================

  // Capture interrupt sources (edge detect on ETH, level on MDIO done)
  val ethRxIntPending = Reg(Bool()) init(False)
  val ethTxIntPending = Reg(Bool()) init(False)
  val mdioIntPending  = Reg(Bool()) init(False)

  // Set on source pulse, clear on interrupt pending register read
  when(bus.ethRxInt) { ethRxIntPending := True }
  when(bus.ethTxInt) { ethTxIntPending := True }
  when(mdioDoneReg) { mdioIntPending := True; mdioDoneReg := False }

  // Each source at its bit in jop.io.MdioRegs.Int (status item 211).
  val intPending = Bits(32 bits)
  intPending := 0
  intPending(MdioRegs.Irq.ETH_RX) := ethRxIntPending
  intPending(MdioRegs.Irq.ETH_TX) := ethTxIntPending
  intPending(MdioRegs.Irq.MDIO)   := mdioIntPending
  val intEnabled = (ethRxIntPending && intEnableRx) ||
                   (ethTxIntPending && intEnableTx) ||
                   (mdioIntPending  && intEnableMdio)

  // Generate single-cycle interrupt pulse on rising edge of intEnabled
  val intEnabledDly = RegNext(intEnabled) init(False)
  bus.interrupt := intEnabled && !intEnabledDly

  // ========================================================================
  // Register Read/Write
  // ========================================================================

  // By name: the map is jop.io.MdioRegs, which Const.java and Mdio.java share
  // (status item 211).
  import MdioRegs._
  bus.rdData := 0
  switch(bus.addr) {
    is(COMMAND) {
      bus.rdData(Status.BUSY) := busy
    }
    is(DATA) {
      bus.rdData(DATA_FIELD.hi downto DATA_FIELD.lo) := rdData
    }
    is(INT) {
      bus.rdData := intPending
      // Clear pending on read
      when(bus.rd) {
        ethRxIntPending := False
        ethTxIntPending := False
        mdioIntPending  := False
      }
    }
  }

  when(bus.wr) {
    switch(bus.addr) {
      is(COMMAND) {
        // Command: go, and write (1) or read (0)
        when(bus.wrData(Cmd.GO) && !busy) {
          isWrite := bus.wrData(Cmd.WRITE)
          state   := MdioState.PREAMBLE
          bitCnt  := 0
        }
      }
      is(DATA) {
        wrData := bus.wrData(DATA_FIELD.hi downto DATA_FIELD.lo)
      }
      is(ADDRESS) {
        regAddr := bus.wrData(ADDR_REG.hi downto ADDR_REG.lo).asUInt
        phyAddr := bus.wrData(ADDR_PHY.hi downto ADDR_PHY.lo).asUInt
      }
      is(PHY_RESET) {
        phyRstReg := bus.wrData(PhyReset.ASSERT)
      }
      is(INT) {
        intEnableRx   := bus.wrData(Irq.ETH_RX)
        intEnableTx   := bus.wrData(Irq.ETH_TX)
        intEnableMdio := bus.wrData(Irq.MDIO)
      }
    }
  }

  // HasBusIo implementation
  override def busAddr: UInt   = bus.addr
  override def busRd: Bool     = bus.rd
  override def busWr: Bool     = bus.wr
  override def busWrData: Bits = bus.wrData
  override def busRdData: Bits = bus.rdData
  override def busInterrupts: Seq[Bool] = Seq(bus.interrupt)
  override def busExternalIo: Option[Bundle] = Some(io)
}
