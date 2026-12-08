// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

import java.nio.file.{Files, Paths}
import org.scalatest.funsuite.AnyFunSuite
import jop.generate.ConstGenerator

/**
 * EVERY SIDE TAKES THE HANDLE LAYOUT FROM ONE DEFINITION -- status item 119.
 *
 * `HandleLayout` is the definition. Each test below holds one consumer to it:
 * the microcode's include, Const.java, GC.java, System.java, JVMHelp, JopSim
 * and the RTL. They were red before item 119 -- the layout was restated in four
 * languages, System.java kept a disconnected copy on purpose, and OFF_MEM
 * shared a word with OFF_GREY.
 */
class HandleLayoutTest extends AnyFunSuite {

  private def src(p: String): String = new String(Files.readAllBytes(Paths.get(p)), "UTF-8")

  test("asm/src/handle.inc is exactly HandleLayout.asmInclude") {
    val p = Paths.get("asm/src/handle.inc")
    assert(Files.exists(p), "asm/src/handle.inc is missing")
    assert(src("asm/src/handle.inc") == HandleLayout.asmInclude,
      "asm/src/handle.inc differs from HandleLayout.asmInclude -- rewrite it from HandleLayout")
  }

  test("the microcode reads handle word 1 by name, at every site") {
    // arraylength, laload, lastore, invokevirtual, invokeinterface
    val all = Seq("asm/src/jvm.asm", "asm/src/jvm_long.inc", "asm/src/jvm_call.inc").map(src).mkString("\n")
    assert(all.contains("#include \"handle.inc\""), "jvm.asm does not include handle.inc")
    val named = "ldi\\s+HANDLE_MTAB_ALEN".r.findAllIn(all).size
    assert(named == 5, s"$named microcode reads of handle word 1 by name; want 5")
    // and none left as a literal beside a comment naming the handle
    val bare = all.split("\n").filter(l => l.matches("""\s*ldi\s+[0-9]+\s*//.*(handle|array length|method table).*""") &&
      !l.contains("class"))
    assert(bare.isEmpty, s"literal handle offsets left in the microcode:\n${bare.mkString("\n")}")
  }

  test("Const.java carries every handle field") {
    val k = ConstGenerator.generate(jop.system.JopTopVerilog.resolvePreset("ep4cgx150Serial", Array("ep4cgx150Serial")))
    for ((n, w) <- HandleLayout.fields)
      assert(k.contains(s"HANDLE_$n = $w;"), s"Const.java has no HANDLE_$n = $w")
  }

  test("GC.java takes its handle offsets from Const, and OFF_MEM has a word of its own") {
    val gc = src("java/runtime/src/jop/com/jopdesign/sys/GC.java")
    for (n <- Seq("PTR", "MTAB_ALEN", "SPACE", "TYPE", "NEXT", "GREY", "ELEM", "MEM"))
      assert(gc.matches(s"(?s).*OFF_$n\\s*=\\s*Const\\.HANDLE_$n;.*"), s"GC.OFF_$n is not Const.HANDLE_$n")
    assert(gc.matches("(?s).*HANDLE_SIZE\\s*=\\s*Const\\.HANDLE_SIZE;.*"), "GC.HANDLE_SIZE is not Const.HANDLE_SIZE")
  }

  test("System.java keeps no copy of the layout") {
    val sys = src("java/runtime/src/jvm/java/lang/System.java")
    assert(!sys.matches("(?s).*OFF_MTAB_ALEN\\s*=\\s*[0-9].*"), "System.java redeclares OFF_MTAB_ALEN as a number")
  }

  test("JopSim and JVMHelp read handle word 1 by name") {
    val sim = src("java/tools/src/com/jopdesign/tools/JopSim.java")
    assert(!sim.matches("(?s).*readMem\\(ref\\+1,.*"), "JopSim reads handle word 1 as ref+1")
    val help = src("java/runtime/src/jop/com/jopdesign/sys/JVMHelp.java")
    assert(!help.matches("(?s).*rdMem\\(ref\\+1\\).*"), "JVMHelp reads handle word 1 as ref+1")
  }

  test("the RTL's bounds check reads the length word by name") {
    val mc = src("spinalhdl/src/main/scala/jop/memory/BmbMemoryController.scala")
    assert(mc.contains("HandleLayout.MTAB_ALEN"), "BmbMemoryController does not use HandleLayout.MTAB_ALEN")
    assert(!mc.matches("(?s).*addrReg \\+ 1\\) << 2.*"), "BmbMemoryController still reads handle word 1 as addrReg + 1")
  }
}
