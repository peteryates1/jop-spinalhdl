// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spinal.lib.bus.bmb._
import org.scalatest.funsuite.AnyFunSuite
import jop.TestVectorUtils

/**
 * Test harness that connects BmbMemoryController to BmbOnChipRam
 */
case class BmbMemoryTestHarness(
  config: JopMemoryConfig = JopMemoryConfig(mainMemSize = 4096)  // 4KB for test
) extends Component {

  val io = new Bundle {
    // Memory controller interface
    val memIn     = in(MemCtrlInput())
    val memOut    = out(MemCtrlOutput())
    val aout      = in Bits(32 bits)
    val bout      = in Bits(32 bits)
    val bcopd     = in Bits(16 bits)

    // I/O interface (directly exposed)
    val ioRdData  = in Bits(32 bits)

    // Debug
    val debug = new Bundle {
      val state = out UInt(5 bits)
      val busy  = out Bool()
      // The array-bounds fault, at the instant it is decided. Exposed so a test
      // can tell "no exception" apart from "exception the harness cannot see".
      val abFire = out Bool()
    }
  }

  // Memory controller
  val memCtrl = BmbMemoryController(config)

  // Block RAM with BMB interface
  val ram = BmbOnChipRam(
    p = config.bmbParameter,
    size = config.mainMemSize,
    hexInit = null
  )

  // Connect memory controller to RAM
  ram.io.bus << memCtrl.io.bmb

  // Wire up interfaces
  memCtrl.io.memIn := io.memIn
  io.memOut := memCtrl.io.memOut
  memCtrl.io.aout := io.aout
  memCtrl.io.bout := io.bout
  memCtrl.io.bcopd := io.bcopd
  memCtrl.io.ioRdData := io.ioRdData

  // Snoop input defaults (no cross-core invalidation in single-core tests)
  memCtrl.io.snoopIn.foreach { snoop =>
    snoop.valid := False
    snoop.isArray := False
    snoop.handle := 0
    snoop.index := 0
  }

  io.debug.state := memCtrl.io.debug.state
  io.debug.busy := memCtrl.io.debug.busy
  io.debug.abFire := memCtrl.io.debug.abFire
}

/**
 * BmbMemoryController Tests
 */
class BmbMemoryControllerTest extends AnyFunSuite {

  lazy val compiled = TestVectorUtils.simWave(SimConfig).compile(BmbMemoryTestHarness())

  def defaultMemIn(): Unit = {
    // All signals default to false
  }

  test("BmbMemoryController: simple write and read") {
    compiled.doSim { dut =>
      dut.clockDomain.forkStimulus(10)

      // Initialize inputs
      dut.io.memIn.rd #= false
      dut.io.memIn.rdc #= false
      dut.io.memIn.rdf #= false
      dut.io.memIn.wr #= false
      dut.io.memIn.wrf #= false
      dut.io.memIn.addrWr #= false
      dut.io.memIn.bcRd #= false
      dut.io.memIn.stidx #= false
      dut.io.memIn.iaload #= false
      dut.io.memIn.iastore #= false
      dut.io.memIn.getfield #= false
      dut.io.memIn.putfield #= false
      dut.io.memIn.putref #= false
      dut.io.memIn.getstatic #= false
      dut.io.memIn.putstatic #= false
      dut.io.memIn.copy #= false
      dut.io.memIn.cinval #= false
      dut.io.memIn.bcopd #= 0
      dut.io.aout #= 0
      dut.io.bout #= 0
      dut.io.bcopd #= 0
      dut.io.ioRdData #= 0

      dut.clockDomain.waitSampling(5)

      // Write address 0x10
      println("=== Write address 0x10 ===")
      dut.io.aout #= 0x10
      dut.io.memIn.addrWr #= true
      dut.clockDomain.waitSampling()
      dut.io.memIn.addrWr #= false
      dut.clockDomain.waitSampling()

      // Write value 0xDEADBEEF
      println("=== Write value 0xDEADBEEF ===")
      dut.io.aout #= 0xDEADBEEFL
      dut.io.memIn.wr #= true
      dut.clockDomain.waitSampling()
      println(s"After wr pulse: state=${dut.io.debug.state.toInt}, busy=${dut.io.debug.busy.toBoolean}")
      dut.io.memIn.wr #= false

      // Wait for write to complete - need at least one cycle for state machine
      dut.clockDomain.waitSampling()
      println(s"After 1 cycle: state=${dut.io.debug.state.toInt}, busy=${dut.io.debug.busy.toBoolean}")

      var cycles = 0
      while (dut.io.debug.busy.toBoolean && cycles < 20) {
        dut.clockDomain.waitSampling()
        cycles += 1
        println(s"Waiting: state=${dut.io.debug.state.toInt}, busy=${dut.io.debug.busy.toBoolean}")
      }
      println(s"Write completed in $cycles cycles")

      dut.clockDomain.waitSampling(2)

      // Read back
      println("=== Read address 0x10 ===")
      dut.io.aout #= 0x10
      dut.io.memIn.rd #= true
      dut.clockDomain.waitSampling()
      println(s"After rd pulse: state=${dut.io.debug.state.toInt}, busy=${dut.io.debug.busy.toBoolean}")
      dut.io.memIn.rd #= false

      // Wait for read to complete - need at least one cycle for state machine
      dut.clockDomain.waitSampling()
      println(s"After 1 cycle: state=${dut.io.debug.state.toInt}, busy=${dut.io.debug.busy.toBoolean}")

      cycles = 0
      while (dut.io.debug.busy.toBoolean && cycles < 20) {
        dut.clockDomain.waitSampling()
        cycles += 1
        println(s"Waiting: state=${dut.io.debug.state.toInt}, busy=${dut.io.debug.busy.toBoolean}")
      }
      println(s"Read completed in $cycles cycles")

      dut.clockDomain.waitSampling()

      // Check result
      val readValue = dut.io.memOut.rdData.toLong & 0xFFFFFFFFL
      println(f"Read value: 0x$readValue%08X")
      assert(readValue == 0xDEADBEEFL, f"Expected 0xDEADBEEF, got 0x$readValue%08X")

      println("=== Test PASSED ===")
    }
  }

  test("BmbMemoryController: multiple writes and reads") {
    compiled.doSim { dut =>
      dut.clockDomain.forkStimulus(10)

      // Initialize inputs
      dut.io.memIn.rd #= false
      dut.io.memIn.rdc #= false
      dut.io.memIn.rdf #= false
      dut.io.memIn.wr #= false
      dut.io.memIn.wrf #= false
      dut.io.memIn.addrWr #= false
      dut.io.memIn.bcRd #= false
      dut.io.memIn.stidx #= false
      dut.io.memIn.iaload #= false
      dut.io.memIn.iastore #= false
      dut.io.memIn.getfield #= false
      dut.io.memIn.putfield #= false
      dut.io.memIn.putref #= false
      dut.io.memIn.getstatic #= false
      dut.io.memIn.putstatic #= false
      dut.io.memIn.copy #= false
      dut.io.memIn.cinval #= false
      dut.io.memIn.bcopd #= 0
      dut.io.aout #= 0
      dut.io.bout #= 0
      dut.io.bcopd #= 0
      dut.io.ioRdData #= 0

      dut.clockDomain.waitSampling(5)

      // Write test pattern to addresses 0-3
      val testData = Seq(0x11111111L, 0x22222222L, 0x33333333L, 0x44444444L)

      for ((data, addr) <- testData.zipWithIndex) {
        // Set address
        dut.io.aout #= addr
        dut.io.memIn.addrWr #= true
        dut.clockDomain.waitSampling()
        dut.io.memIn.addrWr #= false
        dut.clockDomain.waitSampling()

        // Write data
        dut.io.aout #= data
        dut.io.memIn.wr #= true
        dut.clockDomain.waitSampling()
        dut.io.memIn.wr #= false

        // Wait for state machine to start
        dut.clockDomain.waitSampling()

        // Wait for completion
        while (dut.io.debug.busy.toBoolean) {
          dut.clockDomain.waitSampling()
        }
        dut.clockDomain.waitSampling()
      }

      println("=== All writes complete ===")

      // Read back and verify
      for ((expected, addr) <- testData.zipWithIndex) {
        // Set address
        dut.io.aout #= addr
        dut.io.memIn.addrWr #= true
        dut.clockDomain.waitSampling()
        dut.io.memIn.addrWr #= false
        dut.clockDomain.waitSampling()

        // Read
        dut.io.memIn.rd #= true
        dut.clockDomain.waitSampling()
        dut.io.memIn.rd #= false

        // Wait for state machine to start
        dut.clockDomain.waitSampling()

        // Wait for completion
        while (dut.io.debug.busy.toBoolean) {
          dut.clockDomain.waitSampling()
        }
        dut.clockDomain.waitSampling()

        val readValue = dut.io.memOut.rdData.toLong & 0xFFFFFFFFL
        println(f"Address $addr: read 0x$readValue%08X, expected 0x$expected%08X")
        assert(readValue == expected, f"Mismatch at address $addr")
      }

      println("=== Test PASSED ===")
    }
  }

  // A READ WITH A SIDE EFFECT IS ANSWERED ONCE -- status item 68.
  //
  // The UART and Ethernet RX data registers pop their FIFO on the read strobe,
  // and the FIFO's output moves to the next entry the cycle after. The pipeline
  // reads I/O with `stmra; wait; wait; ldmrd`, so `ldmrd` takes rdDataReg a few
  // cycles after the read. The controller used to keep re-latching rdDataReg
  // from the same address, without the strobe, until the next memory operation
  // (`ioRdPending`, added for an I/O FPU that was removed on 2026-03-10), and so
  // handed the CPU the NEXT entry: the Ethernet stack got every frame one word
  // late (item 68), and a UART read with bytes queued behind it got the
  // following byte (JopUartBacklogTest).
  test("BmbMemoryController: an I/O read returns what the device presented in the read cycle") {
    compiled.doSim { dut =>
      dut.clockDomain.forkStimulus(10)

      dut.io.memIn.rd #= false
      dut.io.memIn.rdc #= false
      dut.io.memIn.rdf #= false
      dut.io.memIn.wr #= false
      dut.io.memIn.wrf #= false
      dut.io.memIn.addrWr #= false
      dut.io.memIn.bcRd #= false
      dut.io.memIn.stidx #= false
      dut.io.memIn.iaload #= false
      dut.io.memIn.iastore #= false
      dut.io.memIn.getfield #= false
      dut.io.memIn.putfield #= false
      dut.io.memIn.putref #= false
      dut.io.memIn.getstatic #= false
      dut.io.memIn.putstatic #= false
      dut.io.memIn.copy #= false
      dut.io.memIn.cinval #= false
      dut.io.memIn.bcopd #= 0
      dut.io.aout #= 0
      dut.io.bout #= 0
      dut.io.bcopd #= 0
      dut.io.ioRdData #= 0

      dut.clockDomain.waitSampling(5)

      // stmra: IO_UART (-17), the device presenting the head of its FIFO.
      dut.io.aout #= 0xFFFFFFEFL
      dut.io.ioRdData #= 0x41
      dut.io.memIn.rd #= true
      dut.clockDomain.waitSampling()

      // The read popped the FIFO: from here on the device presents the byte
      // queued behind it. stmra has also popped its address, so A holds
      // whatever was under it.
      dut.io.memIn.rd #= false
      dut.io.aout #= 0
      dut.io.ioRdData #= 0x42

      dut.clockDomain.waitSampling(3)   // wait; wait; ldmrd
      val got = dut.io.memOut.rdData.toLong & 0xFFFFFFFFL
      assert(got == 0x41,
        f"the read returned 0x$got%x: the value the device presented AFTER its read " +
        "cycle (0x42, the next FIFO entry), not the one it answered the read with (0x41)")
    }
  }
}
