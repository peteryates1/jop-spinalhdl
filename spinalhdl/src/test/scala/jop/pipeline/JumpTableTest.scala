// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.pipeline

import org.scalatest.funsuite.AnyFunSuite
import spinal.core.sim._
import jop.JumpTableData
import jop.TestVectorUtils

class JumpTableTest extends AnyFunSuite {

  lazy val compiled = TestVectorUtils.simWave(SimConfig).compile(JumpTable())

  test("JumpTable: known bytecode mappings") {
    compiled.doSim { dut =>

      dut.io.intPend #= false
      dut.io.excPend #= false

      // Test known bytecodes match generated JumpTableData
      val testBytecodes = Seq(
        0x00,  // nop
        0x01,  // aconst_null
        0x02,  // iconst_m1
        0x03,  // iconst_0
        0x60,  // iadd
        0x64,  // isub
        0x68,  // imul
        0xA7   // goto
      )

      testBytecodes.foreach { bytecode =>
        val expectedAddr = JumpTableData.entries(bytecode).toInt
        dut.io.bytecode #= bytecode
        sleep(1)
        val actualAddr = dut.io.jpaddr.toInt
        assert(
          actualAddr == expectedAddr,
          f"Bytecode 0x$bytecode%02x: expected 0x$expectedAddr%03x, got 0x$actualAddr%03x"
        )
      }
    }
  }

  test("JumpTable: all 256 entries present") {
    compiled.doSim { dut =>

      dut.io.intPend #= false
      dut.io.excPend #= false

      // Verify all 256 bytecodes produce valid addresses
      for (bytecode <- 0 until 256) {
        dut.io.bytecode #= bytecode
        sleep(1)

        val actualAddr = dut.io.jpaddr.toInt
        val expectedAddr = JumpTableData.entries(bytecode).toInt

        assert(
          actualAddr == expectedAddr,
          f"Bytecode 0x$bytecode%02x: expected 0x$expectedAddr%03x, got 0x$actualAddr%03x"
        )
      }
    }
  }

  test("JumpTable: unmapped bytecodes route to sys_noim") {
    compiled.doSim { dut =>

      dut.io.intPend #= false
      dut.io.excPend #= false

      // Test some known unmapped bytecodes
      val unmappedBytecodes = Seq(
        0x0C,  // fconst_1 (floating point constant, not implemented)
        0x0D,  // fconst_2 (floating point constant, not implemented)
        0x53   // aastore (array store, not implemented)
      )

      val sysNoimAddr = JumpTableData.sysNoimAddr

      unmappedBytecodes.foreach { bytecode =>
        dut.io.bytecode #= bytecode
        sleep(1)
        val actualAddr = dut.io.jpaddr.toInt
        assert(
          actualAddr == sysNoimAddr,
          f"Unmapped bytecode 0x$bytecode%02x should route to sys_noim (0x$sysNoimAddr%03x), got 0x$actualAddr%03x"
        )
      }
    }
  }

  test("JumpTable: special addresses match JumpTableData") {
    // Verify special addresses are correct
    assert(JumpTable.SpecialAddr.SYS_NOIM == 0x0B1, "sys_noim address")
    assert(JumpTable.SpecialAddr.SYS_INT == 0x09F, "sys_int address")
    assert(JumpTable.SpecialAddr.SYS_EXC == 0x0A7, "sys_exc address")
  }

  test("JumpTable: getAddress helper function") {
    // Test the helper function matches generated JumpTableData
    assert(JumpTable.getAddress(0x00) == JumpTableData.entries(0x00).toInt, "nop address")
    assert(JumpTable.getAddress(0x60) == JumpTableData.entries(0x60).toInt, "iadd address")
    assert(JumpTable.getAddress(0xA7) == JumpTableData.entries(0xA7).toInt, "goto address")
  }
}
