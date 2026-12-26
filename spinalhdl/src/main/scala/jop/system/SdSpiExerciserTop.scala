// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import spinal.core._
import hw.binding.Request
import spinal.lib._
import spinal.lib.com.uart._
import jop.io.SdSpi
import jop.system.pll.Pll

/**
 * SD SPI Mode Exerciser FPGA Top
 *
 * Exercises SdSpi with a real SD card in SPI mode on the
 * QMTECH EP4CGX150 + DB_FPGA board. Performs card initialization, writes
 * a data block, reads it back, and reports results via UART at 1 Mbaud.
 *
 * Register access is split across clock cycles to avoid combinational loops:
 * each state accesses exactly one register address unconditionally.
 *
 * Tests (loop continuously):
 *   T1: DETECT — check card presence
 *   INIT    — 80 clocks, CMD0, CMD8, CMD55+ACMD41 loop, set fast clock
 *   T2: WRITE — CMD24, data token, 512 bytes, CRC, check response
 *   T3: READ  — CMD17, wait for data token, 512 bytes, compare
 */
/**
 * @param board   which board's PLL to instantiate. Taken from the Board rather
 *                than hardcoded: `DramPll()` is an Altera altpll blackbox, and
 *                calling it directly nailed this design to one vendor by its
 *                CLOCK -- nothing to do with SD, whose pins already resolve on
 *                the Wukong and the XC7A100T + DB v5.
 * @param clkMhz  the system clock this design is built for. It used to be
 *                hardcoded as FixedFrequency(80 MHz) while the project actually
 *                built against the hand-written 60 MHz dram_pll.vhd -- so the
 *                SD divider and UART baud were computed from a frequency the
 *                hardware did not run at.
 */
case class SdSpiExerciserTop(
  board: hw.Board = SdSpiExerciserDesign.assembly.fpgaBoard,
  clkMhz: Int = SdSpiExerciserDesign.clkMhz
) extends Component {

  val io = new Bundle {
    // The ports SdSpiExerciserDesign asks of the board, made in this order: the constraints
    // bind the same requests (StandaloneDesign; status item 216, step 3).
    val clk_in     = Request.makeBool(SdSpiExerciserDesign.clockRequest)
    val ser_txd    = Request.make(SdSpiExerciserDesign.deviceRequests("uart"))("TXD")
    val led        = Request.makeBits(SdSpiExerciserDesign.ledRequest)
    private val sd = Request.make(SdSpiExerciserDesign.deviceRequests("sd"))
    val sd_spi_clk  = sd("CLK")
    val sd_spi_mosi = sd("CMD")
    val sd_spi_miso = sd("DAT0")
    val sd_spi_cs   = sd("DAT3")
    val sd_spi_cd   = sd("CD")
  }

  noIoPrefix()

  // PLL by the board's FPGA family, not a hardcoded vendor primitive: a system
  // clock at clkMhz and a locked signal (Pll.forDesign; MemoryType.BRAM is the
  // no-DRAM branch where the board still declares the PLL).
  val pllResult = Pll.forDesign(board, hw.MemoryType.BRAM, io.clk_in, clkMhz)
  val sysClk = pllResult.systemClk.get
  val pllLocked = pllResult.locked

  // Reset generator
  val rawClockDomain = ClockDomain(
    clock = sysClk,
    config = ClockDomainConfig(resetKind = BOOT)
  )
  val resetGen = new ClockingArea(rawClockDomain) {
    val res_cnt = Reg(UInt(3 bits)) init (0)
    when(pllLocked && res_cnt =/= 7) {
      res_cnt := res_cnt + 1
    }
    val int_res = !pllLocked || !res_cnt(0) || !res_cnt(1) || !res_cnt(2)
  }
  val mainClockDomain = ClockDomain(
    clock = sysClk,
    reset = resetGen.int_res,
    frequency = FixedFrequency(clkMhz MHz),
    config = ClockDomainConfig(resetKind = SYNC, resetActiveLevel = HIGH)
  )

  // ========================================================================
  // Main Design
  // ========================================================================

  val mainArea = new ClockingArea(mainClockDomain) {

    // SD SPI controller (clkDiv=199 -> ~200kHz at 80MHz for init)
    val sd = SdSpi(clkDivInit = 199)

    // SPI pin wiring
    io.sd_spi_clk  := sd.io.sclk
    io.sd_spi_mosi := sd.io.mosi
    sd.io.miso     := io.sd_spi_miso
    io.sd_spi_cs   := sd.io.cs
    sd.io.cd       := io.sd_spi_cd

    // Default register interface — each state overrides exactly one access
    sd.bus.addr   := 0
    sd.bus.rd     := False
    sd.bus.wr     := False
    sd.bus.wrData := 0

    // UART TX (1 Mbaud at 80 MHz)
    val uartCtrl = new UartCtrl(UartCtrlGenerics(
      preSamplingSize = 1, samplingSize = 3, postSamplingSize = 1
    ))
    uartCtrl.io.config.setClockDivider(1000000 Hz)
    uartCtrl.io.config.frame.dataLength := 7
    uartCtrl.io.config.frame.parity := UartParityType.NONE
    uartCtrl.io.config.frame.stop := UartStopType.ONE
    uartCtrl.io.writeBreak := False
    uartCtrl.io.uart.rxd := True
    io.ser_txd := uartCtrl.io.uart.txd

    val txFifo = StreamFifo(Bits(8 bits), 256)
    uartCtrl.io.write.valid := txFifo.io.pop.valid
    uartCtrl.io.write.payload := txFifo.io.pop.payload
    txFifo.io.pop.ready := uartCtrl.io.write.ready

    txFifo.io.push.valid := False
    txFifo.io.push.payload := 0

    // ====================================================================
    // Message ROM
    // ====================================================================
    val msgBytes: Seq[Int] = {
      //  0: "SD SPI TEST\r\n"  (13)
      val m0 = "SD SPI TEST\r\n"
      // 13: "T1:DETECT "       (10)
      val m1 = "T1:DETECT "
      // 23: "INIT      "       (10)
      val m2 = "INIT      "
      // 33: "T2:WRITE  "       (10)
      val m3 = "T2:WRITE  "
      // 43: "T3:READ   "       (10)
      val m4 = "T3:READ   "
      // 53: "PASS\r\n"         (6)
      val m5 = "PASS\r\n"
      // 59: "FAIL\r\n"         (6)
      val m6 = "FAIL\r\n"
      // 65: "\r\n"             (2)
      val m7 = "\r\n"
      // 67: "LOOP "            (5)
      val m8 = "LOOP "
      // 72: "FAIL "            (5) - INIT failure, then step/response hex
      val m9 = "FAIL "
      // 77: " "                (1) - separates the INIT response log
      val m10 = " "
      // 78: "PASS "            (5) - T3, then the data-token wait count
      val m11 = "PASS "
      (m0 + m1 + m2 + m3 + m4 + m5 + m6 + m7 + m8 + m9 + m10 + m11).map(_.toInt)
    }
    val msgRom = Mem(Bits(8 bits), initialContent = msgBytes.map(c => B(c & 0xFF, 8 bits)))

    // ====================================================================
    // State Machine
    // ====================================================================
    object S extends SpinalEnum {
      val INIT_WAIT = newElement()
      val PRINT_MSG, PRINT_HEX = newElement()

      // Shared SPI byte sub-routine: send 0xFF, wait busy, read RX
      val SPI_XFER_SEND, SPI_XFER_POLL, SPI_XFER_READRX = newElement()

      // Shared command send sub-routine: send 6 bytes
      val CMD_GAP_SEND, CMD_GAP_POLL, CMD_SEND_BYTE, CMD_SEND_POLL = newElement()

      // T1: Detect
      val T1_LABEL, T1_READ_STATUS, T1_RESULT = newElement()

      // INIT
      val INIT_LABEL = newElement()
      val INIT_DEASSERT_CS, INIT_CLOCKS_SEND, INIT_CLOCKS_POLL = newElement()
      val INIT_ASSERT_CS = newElement()
      // CMD0
      val INIT_CMD0_PREP, INIT_CMD0_CHECK = newElement()
      // CMD8
      val INIT_CMD8_PREP, INIT_CMD8_CHECK = newElement()
      val INIT_CMD8_R7_NEXT, INIT_CMD8_R7_READRX, INIT_CMD8_R7_DONE = newElement()
      // CMD55+ACMD41
      val INIT_CMD55_PREP, INIT_CMD55_GOT = newElement()
      val INIT_ACMD41_PREP, INIT_ACMD41_CHECK = newElement()
      // Fast clock
      val INIT_SETDIV, INIT_RESULT, INIT_FAIL_HEX, INIT_FAIL_CRLF = newElement()
      val INIT_LOG_NEXT, INIT_LOG_HEX = newElement()

      // T2: Write
      val T2_LABEL, T2_CMD24_PREP, T2_CMD24_GOT = newElement()
      val T2_TOKEN_SEND, T2_TOKEN_POLL = newElement()
      val T2_DATA_SEND, T2_DATA_POLL = newElement()
      val T2_CRC1_SEND, T2_CRC1_POLL, T2_CRC2_SEND, T2_CRC2_POLL = newElement()
      val T2_DRESP_XFER, T2_DRESP_CHECK = newElement()
      val T2_BUSY_XFER, T2_BUSY_CHECK = newElement()
      val T2_RESULT = newElement()

      // T3: Read
      val T3_LABEL, T3_CMD17_PREP, T3_CMD17_GOT = newElement()
      val T3_TOKEN_POLL, T3_TOKEN_CHECK = newElement()
      val T3_DATA_XFER, T3_DATA_CHECK = newElement()
      val T3_CRC1_SEND, T3_CRC1_POLL, T3_CRC2_SEND, T3_CRC2_POLL = newElement()
      val T3_RESULT, T3_TOKEN_HEX, T3_CRLF = newElement()

      // Loop
      val LOOP_MSG, LOOP_HEX, LOOP_CRLF = newElement()
    }

    val state = RegInit(S.INIT_WAIT)
    val retState = Reg(S())

    // Init counter
    val initCnt = Reg(UInt(24 bits)) init (0)

    // Print state
    val msgBase = Reg(UInt(7 bits))
    val msgLen = Reg(UInt(7 bits))
    val msgIdx = Reg(UInt(7 bits))

    // Hex print state
    val hexVal = Reg(Bits(32 bits))
    val hexNib = Reg(UInt(4 bits))

    // Test results
    val testPass = Reg(Bool()) init (False)
    val loopCnt = Reg(UInt(16 bits)) init (0)

    // SPI command frame (6 bytes)
    val cmdFrame = Vec(Reg(Bits(8 bits)), 6)
    val cmdByteIdx = Reg(UInt(4 bits)) init (0)
    val cmdRetState = Reg(S()) // where to go after all 6 bytes sent

    // Shared SPI xfer result: the received byte
    val respByte = Reg(Bits(8 bits)) init (0xFF)

    val xferRetState = Reg(S()) // where to go after SPI xfer complete

    // Response/token polling
    val respCnt = Reg(UInt(10 bits)) init (0)

    // ACMD41 retry counter
    val acmd41Cnt = Reg(UInt(16 bits)) init (0)

    // INIT failure report, first failure only: the step (0x00 CMD0 no R1,
    // 0x01 CMD0 R1 not idle, 0x08 CMD8 no R1, 0x18 CMD8 echo wrong, 0x55
    // CMD55 no R1, 0x41 ACMD41 no R1, 0x42 ACMD41 never ready) and the last
    // response byte. Printed as step, response, ACMD41 count (item 65).
    val dbgStep = Reg(Bits(8 bits)) init (0)
    val dbgResp = Reg(Bits(8 bits)) init (0)
    def initFail(step: Int): Unit = {
      when(testPass) { dbgStep := step; dbgResp := respByte }
      testPass := False
    }

    // INIT response log: every byte other than 0xFF the card returns during
    // INIT, tagged with the command it answers ({cmd, byte}), first 16 only.
    // Printed after a failed INIT's step report, 4 hex digits each.
    val curCmd = Reg(Bits(8 bits)) init (0)
    val inInit = Reg(Bool()) init (False)
    val logMem = Vec(Reg(Bits(16 bits)) init (0), 16)
    val logCnt = Reg(UInt(5 bits)) init (0)
    val logIdx = Reg(UInt(5 bits)) init (0)

    // CMD8 R7 extra bytes counter
    val r7ByteIdx = Reg(UInt(3 bits)) init (0)
    val r7Data = Reg(Bits(32 bits)) init (0)

    // Data byte counter (0..511)
    val dataIdx = Reg(UInt(10 bits)) init (0)

    // Token poll counter
    val tokenCnt = Reg(UInt(20 bits)) init (0)

    // LED
    val ledReg = Reg(Bits(2 bits)) init (0)
    io.led := ~ledReg

    // SD block number for tests
    def TEST_BLOCK = U(1000, 32 bits)

    // ====================================================================
    // Helper: prepare 6-byte command frame
    // ====================================================================
    def prepareCmd(idx: Int, arg: Long, crc: Int): Unit = {
      cmdFrame(0) := B(0x40 | idx, 8 bits)
      cmdFrame(1) := B(((arg >> 24) & 0xFF).toInt, 8 bits)
      cmdFrame(2) := B(((arg >> 16) & 0xFF).toInt, 8 bits)
      cmdFrame(3) := B(((arg >> 8) & 0xFF).toInt, 8 bits)
      cmdFrame(4) := B((arg & 0xFF).toInt, 8 bits)
      cmdFrame(5) := B(crc, 8 bits)
    }

    def prepareCmdDyn(idx: Bits, arg: Bits, crc: Bits): Unit = {
      cmdFrame(0) := (B"01" ## idx(5 downto 0))
      cmdFrame(1) := arg(31 downto 24)
      cmdFrame(2) := arg(23 downto 16)
      cmdFrame(3) := arg(15 downto 8)
      cmdFrame(4) := arg(7 downto 0)
      cmdFrame(5) := crc
    }

    // ====================================================================
    // State Machine Body
    // ====================================================================
    switch(state) {

      // ================================================================
      // Init: wait for power-up
      // ================================================================
      is(S.INIT_WAIT) {
        initCnt := initCnt + 1
        when(initCnt.andR) {
          msgBase := 0; msgLen := 13; msgIdx := 0
          retState := S.T1_LABEL; state := S.PRINT_MSG
        }
      }

      // ================================================================
      // Print sub-state: msgRom[msgBase..+msgLen)
      // ================================================================
      is(S.PRINT_MSG) {
        when(txFifo.io.push.ready) {
          txFifo.io.push.valid := True
          txFifo.io.push.payload := msgRom.readAsync((msgBase + msgIdx).resized)
          msgIdx := msgIdx + 1
          when(msgIdx + 1 >= msgLen) {
            state := retState
          }
        }
      }

      // ================================================================
      // Hex print sub-state: 8 hex digits
      // ================================================================
      is(S.PRINT_HEX) {
        when(txFifo.io.push.ready) {
          val nib = hexVal(31 downto 28).asUInt
          val ch = Bits(8 bits)
          when(nib < 10) {
            ch := (nib + 0x30).asBits.resized
          } otherwise {
            ch := (nib + 0x57).asBits.resized
          }
          txFifo.io.push.valid := True
          txFifo.io.push.payload := ch
          hexVal := hexVal |<< 4
          hexNib := hexNib + 1
          when(hexNib === 7) {
            state := retState
          }
        }
      }

      // ================================================================
      // Shared SPI transfer sub-routine:
      //   Send 0xFF, wait for busy to clear, read RX byte into respByte.
      //   Caller sets xferRetState before jumping to SPI_XFER_SEND.
      // ================================================================
      is(S.SPI_XFER_SEND) {
        // Send 0xFF byte
        sd.bus.addr := 1; sd.bus.wr := True; sd.bus.wrData := 0xFF
        state := S.SPI_XFER_POLL
      }
      is(S.SPI_XFER_POLL) {
        // Poll status for busy=0 (addr=0 only)
        sd.bus.addr := 0; sd.bus.rd := True
        when(!sd.bus.rdData(0)) {
          state := S.SPI_XFER_READRX
        }
      }
      is(S.SPI_XFER_READRX) {
        // Read RX byte (addr=1 only)
        sd.bus.addr := 1; sd.bus.rd := True
        val raw = sd.bus.rdData(7 downto 0)
        respByte := raw
        when(inInit && raw =/= 0xFF && logCnt < 16) {
          logMem(logCnt.resized) := curCmd ## sd.bus.rdData(7 downto 0)
          logCnt := logCnt + 1
        }
        state := xferRetState
      }

      // One 0xFF byte (8 clocks) before every command, as working SPI hosts
      // (FatFs, Linux) clock. Without it, on a cold card, CMD0 answered but
      // CMD8 came back 0x05 (illegal), the following responses arrived 2-3
      // bits off the byte boundary, and the card then answered nothing until
      // power-off. With it, every response is byte-aligned (item 65).
      is(S.CMD_GAP_SEND) {
        sd.bus.addr := 1; sd.bus.wr := True; sd.bus.wrData := 0xFF
        state := S.CMD_GAP_POLL
      }
      is(S.CMD_GAP_POLL) {
        sd.bus.addr := 0; sd.bus.rd := True
        when(!sd.bus.rdData(0)) {
          state := S.CMD_SEND_BYTE
        }
      }

      // ================================================================
      // Shared command send sub-routine:
      //   Send 6 bytes from cmdFrame[]. Caller sets cmdByteIdx=0,
      //   cmdRetState, then jumps to CMD_SEND_BYTE.
      // ================================================================
      is(S.CMD_SEND_BYTE) {
        // Send one byte
        sd.bus.addr := 1; sd.bus.wr := True
        sd.bus.wrData := cmdFrame(cmdByteIdx.resized).resized
        state := S.CMD_SEND_POLL
      }
      is(S.CMD_SEND_POLL) {
        // Poll busy
        sd.bus.addr := 0; sd.bus.rd := True
        when(!sd.bus.rdData(0)) {
          cmdByteIdx := cmdByteIdx + 1
          when(cmdByteIdx >= 5) {
            state := cmdRetState
          } otherwise {
            state := S.CMD_SEND_BYTE
          }
        }
      }

      // ================================================================
      // T1: Detect card
      // ================================================================
      is(S.T1_LABEL) {
        msgBase := 13; msgLen := 10; msgIdx := 0
        retState := S.T1_READ_STATUS; state := S.PRINT_MSG
      }
      is(S.T1_READ_STATUS) {
        sd.bus.addr := 0; sd.bus.rd := True
        testPass := sd.bus.rdData(1) // bit 1 = cardPresent
        state := S.T1_RESULT
      }
      is(S.T1_RESULT) {
        when(testPass) {
          msgBase := 53; msgLen := 6; msgIdx := 0
          retState := S.INIT_LABEL; state := S.PRINT_MSG
        } otherwise {
          msgBase := 59; msgLen := 6; msgIdx := 0
          retState := S.INIT_LABEL; state := S.PRINT_MSG
        }
      }

      // ================================================================
      // INIT: Full SD card initialization in SPI mode
      // ================================================================
      is(S.INIT_LABEL) {
        testPass := True
        acmd41Cnt := 0
        inInit := True; logCnt := 0
        msgBase := 23; msgLen := 10; msgIdx := 0
        retState := S.INIT_DEASSERT_CS; state := S.PRINT_MSG
      }

      // --- 80 init clocks: deassert CS, send 10 x 0xFF ---
      is(S.INIT_DEASSERT_CS) {
        sd.bus.addr := 0; sd.bus.wr := True; sd.bus.wrData := 0 // CS high
        cmdByteIdx := 0
        state := S.INIT_CLOCKS_SEND
      }
      is(S.INIT_CLOCKS_SEND) {
        sd.bus.addr := 1; sd.bus.wr := True; sd.bus.wrData := 0xFF
        state := S.INIT_CLOCKS_POLL
      }
      is(S.INIT_CLOCKS_POLL) {
        sd.bus.addr := 0; sd.bus.rd := True
        when(!sd.bus.rdData(0)) {
          cmdByteIdx := cmdByteIdx + 1
          when(cmdByteIdx === 9) {
            state := S.INIT_ASSERT_CS
          } otherwise {
            state := S.INIT_CLOCKS_SEND
          }
        }
      }

      is(S.INIT_ASSERT_CS) {
        sd.bus.addr := 0; sd.bus.wr := True; sd.bus.wrData := 1 // CS low
        state := S.INIT_CMD0_PREP
      }

      // --- CMD0: GO_IDLE_STATE ---
      is(S.INIT_CMD0_PREP) {
        curCmd := 0
        prepareCmd(0, 0x00000000L, 0x95)
        cmdByteIdx := 0
        cmdRetState := S.INIT_CMD0_CHECK
        respCnt := 0
        state := S.CMD_GAP_SEND
      }
      // After CMD0 sent, poll for R1 response
      is(S.INIT_CMD0_CHECK) {
        // Use shared xfer to get next byte
        xferRetState := S.INIT_CMD0_CHECK // re-enter to check
        // But we need to check respByte — after first xfer, it's available
        // On first entry, start an xfer. On re-entry, check respByte.
        // Use respCnt as a "first time" flag: if 0, start xfer
        when(respCnt === 0) {
          respCnt := 1
          xferRetState := S.INIT_CMD0_CHECK
          state := S.SPI_XFER_SEND
        } otherwise {
          when(respByte(7)) {
            // Still 0xFF
            respCnt := respCnt + 1
            when(respCnt >= 100) {
              initFail(0x00); state := S.INIT_RESULT
            } otherwise {
              xferRetState := S.INIT_CMD0_CHECK
              state := S.SPI_XFER_SEND
            }
          } otherwise {
            // Got R1; should be 0x01
            when(respByte =/= 0x01) { initFail(0x01) }
            state := S.INIT_CMD8_PREP
          }
        }
      }

      // --- CMD8: SEND_IF_COND ---
      is(S.INIT_CMD8_PREP) {
        curCmd := 8
        prepareCmd(8, 0x000001AAL, 0x87)
        cmdByteIdx := 0
        cmdRetState := S.INIT_CMD8_CHECK
        respCnt := 0
        state := S.CMD_GAP_SEND
      }
      is(S.INIT_CMD8_CHECK) {
        when(respCnt === 0) {
          respCnt := 1
          xferRetState := S.INIT_CMD8_CHECK
          state := S.SPI_XFER_SEND
        } otherwise {
          when(respByte(7)) {
            respCnt := respCnt + 1
            when(respCnt >= 100) {
              initFail(0x08); state := S.INIT_RESULT
            } otherwise {
              xferRetState := S.INIT_CMD8_CHECK
              state := S.SPI_XFER_SEND
            }
          } otherwise {
            // Got R1, read 4 more R7 bytes
            r7ByteIdx := 0; r7Data := 0
            xferRetState := S.INIT_CMD8_R7_READRX
            state := S.SPI_XFER_SEND
          }
        }
      }
      is(S.INIT_CMD8_R7_READRX) {
        // respByte has the R7 byte
        r7Data := (r7Data |<< 8) | respByte.resized
        r7ByteIdx := r7ByteIdx + 1
        when(r7ByteIdx === 3) {
          state := S.INIT_CMD8_R7_DONE
        } otherwise {
          xferRetState := S.INIT_CMD8_R7_READRX
          state := S.SPI_XFER_SEND
        }
      }
      is(S.INIT_CMD8_R7_DONE) {
        when(r7Data(11 downto 0) =/= B(0x1AA, 12 bits)) {
          initFail(0x18)
        }
        state := S.INIT_CMD55_PREP
      }

      // --- CMD55+ACMD41 loop ---
      is(S.INIT_CMD55_PREP) {
        curCmd := 55
        prepareCmd(55, 0x00000000L, 0x01)
        cmdByteIdx := 0
        cmdRetState := S.INIT_CMD55_GOT
        respCnt := 0
        state := S.CMD_GAP_SEND
      }
      // Poll for CMD55 R1 response
      is(S.INIT_CMD55_GOT) {
        when(respCnt === 0) {
          respCnt := 1
          xferRetState := S.INIT_CMD55_GOT
          state := S.SPI_XFER_SEND
        } otherwise {
          when(respByte(7)) {
            respCnt := respCnt + 1
            when(respCnt >= 100) {
              initFail(0x55); state := S.INIT_RESULT
            } otherwise {
              xferRetState := S.INIT_CMD55_GOT
              state := S.SPI_XFER_SEND
            }
          } otherwise {
            // Got CMD55 R1, now send ACMD41
            state := S.INIT_ACMD41_PREP
          }
        }
      }

      is(S.INIT_ACMD41_PREP) {
        curCmd := 41
        prepareCmd(41, 0x40000000L, 0x01)
        cmdByteIdx := 0
        cmdRetState := S.INIT_ACMD41_CHECK
        respCnt := 0
        state := S.CMD_GAP_SEND
      }
      is(S.INIT_ACMD41_CHECK) {
        when(respCnt === 0) {
          respCnt := 1
          xferRetState := S.INIT_ACMD41_CHECK
          state := S.SPI_XFER_SEND
        } otherwise {
          when(respByte(7)) {
            respCnt := respCnt + 1
            when(respCnt >= 100) {
              initFail(0x41); state := S.INIT_RESULT
            } otherwise {
              xferRetState := S.INIT_ACMD41_CHECK
              state := S.SPI_XFER_SEND
            }
          } otherwise {
            when(respByte === 0x00) {
              // Card ready
              state := S.INIT_SETDIV
            } otherwise {
              // Still idle (0x01), retry
              // The SD spec gives a card up to 1 s to leave idle. One CMD55 +
              // ACMD41 round is about 0.7 ms at 200 kHz, so 2000 rounds is
              // ~1.4 s; 1000 (~0.7 s) cut off this card, which took 118 to over
              // 1000 rounds (item 65).
              acmd41Cnt := acmd41Cnt + 1
              when(acmd41Cnt >= 2000) {
                initFail(0x42); state := S.INIT_RESULT
              } otherwise {
                state := S.INIT_CMD55_PREP
              }
            }
          }
        }
      }

      // Set fast SPI clock
      is(S.INIT_SETDIV) {
        sd.bus.addr := 2; sd.bus.wr := True; sd.bus.wrData := 1
        state := S.INIT_RESULT
      }

      is(S.INIT_RESULT) {
        inInit := False
        when(testPass) {
          msgBase := 53; msgLen := 6; msgIdx := 0
          retState := S.T2_LABEL; state := S.PRINT_MSG
        } otherwise {
          msgBase := 72; msgLen := 5; msgIdx := 0 // "FAIL "
          retState := S.INIT_FAIL_HEX; state := S.PRINT_MSG
        }
      }
      is(S.INIT_FAIL_HEX) {
        hexVal := dbgStep ## dbgResp ## acmd41Cnt.asBits; hexNib := 0
        logIdx := 0
        retState := S.INIT_LOG_NEXT; state := S.PRINT_HEX
      }
      // The response log: " ccrr" per entry
      is(S.INIT_LOG_NEXT) {
        when(logIdx < logCnt) {
          msgBase := 77; msgLen := 1; msgIdx := 0 // " "
          retState := S.INIT_LOG_HEX; state := S.PRINT_MSG
        } otherwise {
          state := S.INIT_FAIL_CRLF
        }
      }
      is(S.INIT_LOG_HEX) {
        hexVal := logMem(logIdx.resized) ## B(0, 16 bits); hexNib := 4 // 4 digits
        logIdx := logIdx + 1
        retState := S.INIT_LOG_NEXT; state := S.PRINT_HEX
      }
      // A failed INIT skips T2/T3: commands to an uninitialised card prove
      // nothing, and may leave it in a state the next INIT cannot clear.
      is(S.INIT_FAIL_CRLF) {
        msgBase := 65; msgLen := 2; msgIdx := 0 // "\r\n"
        retState := S.LOOP_MSG; state := S.PRINT_MSG
      }

      // ================================================================
      // T2: Write block (CMD24)
      // ================================================================
      is(S.T2_LABEL) {
        testPass := True; dataIdx := 0
        msgBase := 33; msgLen := 10; msgIdx := 0
        retState := S.T2_CMD24_PREP; state := S.PRINT_MSG
      }

      is(S.T2_CMD24_PREP) {
        prepareCmdDyn(B(24, 8 bits), TEST_BLOCK.asBits, B(0x01, 8 bits))
        cmdByteIdx := 0
        cmdRetState := S.T2_CMD24_GOT
        respCnt := 0
        state := S.CMD_GAP_SEND
      }
      // Poll for CMD24 R1 response
      is(S.T2_CMD24_GOT) {
        when(respCnt === 0) {
          respCnt := 1
          xferRetState := S.T2_CMD24_GOT
          state := S.SPI_XFER_SEND
        } otherwise {
          when(respByte(7)) {
            respCnt := respCnt + 1
            when(respCnt >= 100) {
              testPass := False; state := S.T2_RESULT
            } otherwise {
              xferRetState := S.T2_CMD24_GOT
              state := S.SPI_XFER_SEND
            }
          } otherwise {
            // Got R1, send data start token 0xFE
            state := S.T2_TOKEN_SEND
          }
        }
      }

      is(S.T2_TOKEN_SEND) {
        sd.bus.addr := 1; sd.bus.wr := True; sd.bus.wrData := 0xFE
        dataIdx := 0
        state := S.T2_TOKEN_POLL
      }
      is(S.T2_TOKEN_POLL) {
        sd.bus.addr := 0; sd.bus.rd := True
        when(!sd.bus.rdData(0)) { state := S.T2_DATA_SEND }
      }

      // Send 512 data bytes
      is(S.T2_DATA_SEND) {
        sd.bus.addr := 1; sd.bus.wr := True
        sd.bus.wrData := ((dataIdx + 0xA5) & 0xFF).asBits.resized
        state := S.T2_DATA_POLL
      }
      is(S.T2_DATA_POLL) {
        sd.bus.addr := 0; sd.bus.rd := True
        when(!sd.bus.rdData(0)) {
          dataIdx := dataIdx + 1
          when(dataIdx >= 511) {
            state := S.T2_CRC1_SEND
          } otherwise {
            state := S.T2_DATA_SEND
          }
        }
      }

      // Send 2 dummy CRC bytes
      is(S.T2_CRC1_SEND) {
        sd.bus.addr := 1; sd.bus.wr := True; sd.bus.wrData := 0xFF
        state := S.T2_CRC1_POLL
      }
      is(S.T2_CRC1_POLL) {
        sd.bus.addr := 0; sd.bus.rd := True
        when(!sd.bus.rdData(0)) { state := S.T2_CRC2_SEND }
      }
      is(S.T2_CRC2_SEND) {
        sd.bus.addr := 1; sd.bus.wr := True; sd.bus.wrData := 0xFF
        state := S.T2_CRC2_POLL
      }
      is(S.T2_CRC2_POLL) {
        sd.bus.addr := 0; sd.bus.rd := True
        when(!sd.bus.rdData(0)) {
          // Read data response token
          xferRetState := S.T2_DRESP_CHECK
          state := S.SPI_XFER_SEND
        }
      }

      is(S.T2_DRESP_CHECK) {
        // Data response: xxx0sss1, sss=010 means accepted
        when((respByte(4 downto 0) & B"11111") =/= B"00101") {
          testPass := False
        }
        // Now poll busy
        xferRetState := S.T2_BUSY_CHECK
        state := S.SPI_XFER_SEND
      }

      is(S.T2_BUSY_CHECK) {
        when(respByte === 0x00) {
          // Still busy, send another 0xFF
          xferRetState := S.T2_BUSY_CHECK
          state := S.SPI_XFER_SEND
        } otherwise {
          state := S.T2_RESULT
        }
      }

      is(S.T2_RESULT) {
        when(testPass) {
          msgBase := 53; msgLen := 6; msgIdx := 0
          retState := S.T3_LABEL; state := S.PRINT_MSG
        } otherwise {
          msgBase := 59; msgLen := 6; msgIdx := 0
          retState := S.T3_LABEL; state := S.PRINT_MSG
        }
      }

      // ================================================================
      // T3: Read block (CMD17)
      // ================================================================
      is(S.T3_LABEL) {
        testPass := True; dataIdx := 0; tokenCnt := 0
        msgBase := 43; msgLen := 10; msgIdx := 0
        retState := S.T3_CMD17_PREP; state := S.PRINT_MSG
      }

      is(S.T3_CMD17_PREP) {
        prepareCmdDyn(B(17, 8 bits), TEST_BLOCK.asBits, B(0x01, 8 bits))
        cmdByteIdx := 0
        cmdRetState := S.T3_CMD17_GOT
        respCnt := 0
        state := S.CMD_GAP_SEND
      }
      // Poll for CMD17 R1 response
      is(S.T3_CMD17_GOT) {
        when(respCnt === 0) {
          respCnt := 1
          xferRetState := S.T3_CMD17_GOT
          state := S.SPI_XFER_SEND
        } otherwise {
          when(respByte(7)) {
            respCnt := respCnt + 1
            when(respCnt >= 100) {
              testPass := False; state := S.T3_RESULT
            } otherwise {
              xferRetState := S.T3_CMD17_GOT
              state := S.SPI_XFER_SEND
            }
          } otherwise {
            // Got R1, poll for data token 0xFE
            tokenCnt := 0
            xferRetState := S.T3_TOKEN_CHECK
            state := S.SPI_XFER_SEND
          }
        }
      }

      is(S.T3_TOKEN_CHECK) {
        when(respByte === 0xFE) {
          // Data start token received
          dataIdx := 0
          xferRetState := S.T3_DATA_CHECK
          state := S.SPI_XFER_SEND
        } otherwise {
          // The SD spec allows an SDHC read up to 100 ms before its data
          // token. One poll is ~0.45 us at the 20 MHz data clock, so 2^19
          // polls is ~240 ms; 10000 (~5 ms) failed this card's first read
          // after power-up (item 65).
          tokenCnt := tokenCnt + 1
          when(tokenCnt >= (1 << 19)) {
            testPass := False; state := S.T3_RESULT
          } otherwise {
            xferRetState := S.T3_TOKEN_CHECK
            state := S.SPI_XFER_SEND
          }
        }
      }

      // Receive and verify 512 data bytes
      is(S.T3_DATA_CHECK) {
        val expected = ((dataIdx + 0xA5) & 0xFF).asBits.resized
        when(respByte =/= expected) {
          testPass := False
        }
        dataIdx := dataIdx + 1
        when(dataIdx >= 511) {
          // Discard 2 CRC bytes
          state := S.T3_CRC1_SEND
        } otherwise {
          xferRetState := S.T3_DATA_CHECK
          state := S.SPI_XFER_SEND
        }
      }

      // Discard 2 CRC bytes
      is(S.T3_CRC1_SEND) {
        sd.bus.addr := 1; sd.bus.wr := True; sd.bus.wrData := 0xFF
        state := S.T3_CRC1_POLL
      }
      is(S.T3_CRC1_POLL) {
        sd.bus.addr := 0; sd.bus.rd := True
        when(!sd.bus.rdData(0)) { state := S.T3_CRC2_SEND }
      }
      is(S.T3_CRC2_SEND) {
        sd.bus.addr := 1; sd.bus.wr := True; sd.bus.wrData := 0xFF
        state := S.T3_CRC2_POLL
      }
      is(S.T3_CRC2_POLL) {
        sd.bus.addr := 0; sd.bus.rd := True
        when(!sd.bus.rdData(0)) { state := S.T3_RESULT }
      }

      // PASS or FAIL, then how many polls the data token took
      is(S.T3_RESULT) {
        when(testPass) {
          msgBase := 78; msgLen := 5; msgIdx := 0 // "PASS "
        } otherwise {
          msgBase := 72; msgLen := 5; msgIdx := 0 // "FAIL "
        }
        retState := S.T3_TOKEN_HEX; state := S.PRINT_MSG
      }
      is(S.T3_TOKEN_HEX) {
        hexVal := tokenCnt.asBits.resized; hexNib := 0
        retState := S.T3_CRLF; state := S.PRINT_HEX
      }
      is(S.T3_CRLF) {
        msgBase := 65; msgLen := 2; msgIdx := 0 // "\r\n"
        retState := S.LOOP_MSG; state := S.PRINT_MSG
      }

      // ================================================================
      // Loop: print count and restart
      // ================================================================
      is(S.LOOP_MSG) {
        loopCnt := loopCnt + 1
        ledReg := loopCnt.asBits.resized
        msgBase := 67; msgLen := 5; msgIdx := 0
        retState := S.LOOP_HEX
        state := S.PRINT_MSG
      }
      is(S.LOOP_HEX) {
        hexVal := loopCnt.asBits.resized; hexNib := 0
        retState := S.LOOP_CRLF
        state := S.PRINT_HEX
      }
      is(S.LOOP_CRLF) {
        msgBase := 65; msgLen := 2; msgIdx := 0
        retState := S.T1_LABEL
        state := S.PRINT_MSG
      }
    }
  }
}

/**
 * Generate Verilog for SdSpiExerciserTop
 */
/**
 * Which board this design is on -- the thing it could not previously say.
 *
 * Its pins existed only inside a hand-written sd_spi_exerciser.qsf, so nothing
 * connected the design to a board, and the constraint generators had no way to
 * serve it even though every pin it needs was already in the board data. See
 * docs/architecture/peripheral-portability-plan.md.
 *
 * NOT YET PORTABLE, and the reason is not the SD card. `SdSpiExerciserTop`
 * instantiates `DramPll()` directly -- an Altera altpll blackbox -- so it is
 * nailed to one vendor by its CLOCK. The SD pins themselves resolve on the
 * Wukong and the XC7A100T + DB v5 today (see BoardDesignTest). Taking the PLL
 * from `Board.pllType` via `Pll.create` made this design cross-family; since
 * status item 173 it defines its own (`plls` below), built by the family.
 */
object SdSpiExerciserDesign extends StandaloneDesign {
  /** The design's top, generated as its build does (StandaloneDesign). */
  def elaborate(targetDirectory: String): SpinalReport[Component] =
    SpinalConfig(
      mode = Verilog,
      targetDirectory = targetDirectory,
      defaultClockDomainFrequency = FixedFrequency(HertzNumber(clkMhz * 1000000L))
    ).generate(SdSpiExerciserTop(assembly.fpgaBoard, clkMhz))

  // Its PLL (status item 173): only a system clock, built by the board's
  // FPGA family. Declared so the generators write and list it.
  override def plls = Seq(jop.system.pll.Pll.systemOnly(inputClock, clkMhz))
  import jop.config._
  import hw._
  val assembly   = SystemAssembly.named("qmtech-ep4cgx150-db-v4")
  val entityName = "SdSpiExerciserTop"
  val designName = "sd-spi-exerciser"
  val devices    = Map(
    // Reports only -- the top has ser_txd and no ser_rxd.
    "uart" -> DeviceInstance(DeviceType.Uart, devicePart = Some("CP2102N"),
                             params = Map("txOnly" -> true)),
    "sd"   -> DeviceInstance(DeviceType.SdSpi, devicePart = Some("SD_CARD")))
  // The exerciser free-runs; it has no reset input and drives no DRAM.
  val resetInput = None
  val usesSdr    = false
  val memType    = None
  val fpga       = assembly.fpga
  val fpgaFamily = assembly.fpgaFamily

  /** System clock this design is built for. Feeds the generated PLL, the
    * SpinalHDL clock domain and the SD divider, so all three agree. */
  val clkMhz = 80
}
