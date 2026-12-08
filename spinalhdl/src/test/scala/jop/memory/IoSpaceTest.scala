// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

import java.nio.file.{Files, Paths}
import org.scalatest.funsuite.AnyFunSuite
import jop.generate.ConstGenerator
import jop.memory.JopIoSpace.{SysRd, SysWr}

/**
 * EVERY SIDE TAKES THE SYS REGISTER MAP, THE EXCEPTION CODES AND THE CARD
 * REGISTERS FROM ONE DEFINITION -- status item 192.
 *
 * `JopIoSpace.SysRd`/`SysWr`, `ExcCode` and `JopIoSpace.CardReg` are the
 * definitions. Each test holds one consumer to them: the microcode's include,
 * Const.java, Sys's decode, the memory controller, JVMHelp, JopSim and the
 * card-table wiring. Before item 192 each restated them, and agreed only
 * because nobody had changed one.
 */
class IoSpaceTest extends AnyFunSuite {

  private def src(p: String): String = new String(Files.readAllBytes(Paths.get(p)), "UTF-8")

  /** The text of each `<head> { ... }` block in `s`, braces matched. */
  private def blocks(s: String, head: String): Seq[String] = {
    var out = Vector.empty[String]
    var i = s.indexOf(head)
    while (i >= 0) {
      val open = s.indexOf('{', i)
      var depth = 0; var j = open; var done = false
      while (!done) {
        s(j) match { case '{' => depth += 1; case '}' => depth -= 1; case _ => }
        if (depth == 0) done = true else j += 1
      }
      out :+= s.substring(open, j + 1)
      i = s.indexOf(head, j)
    }
    out
  }

  /** Const.java's `int` constants, evaluated (`A`, `A + B`, `A - B`; names refer back). */
  private lazy val const: Map[String, Int] = {
    val k = ConstGenerator.generate(jop.system.JopTopVerilog.resolvePreset("ep4cgx150Serial", Array("ep4cgx150Serial")))
    val decl = """\s*public static final int (\w+)\s*=\s*([^;]+);.*""".r
    k.split("\n").foldLeft(Map.empty[String, Int]) {
      case (m, decl(n, e)) =>
        def term(t: String): Int = t.trim match {
          case h if h.startsWith("0x") => Integer.parseUnsignedInt(h.drop(2), 16)
          case d if d.matches("-?[0-9]+") => d.toInt
          case name => m(name)
        }
        // Anything but a sum of numbers and names (`1 << 12`) is not an
        // address or a code, and is left out.
        scala.util.Try {
          val parts = e.split("(?=[+-] )|(?<=[+-]) ").map(_.trim).filter(_.nonEmpty)
          var v = term(parts.head); var k2 = 1
          while (k2 < parts.length) { val t = term(parts(k2 + 1)); v = if (parts(k2) == "+") v + t else v - t; k2 += 2 }
          v
        }.toOption.fold(m)(v => m + (n -> v))
      case (m, _) => m
    }
  }

  test("asm/src/io.inc is exactly JopIoSpace.asmInclude") {
    val p = Paths.get("asm/src/io.inc")
    assert(Files.exists(p), "asm/src/io.inc is missing")
    assert(src("asm/src/io.inc") == JopIoSpace.asmInclude,
      "asm/src/io.inc differs from JopIoSpace.asmInclude -- rewrite it from JopIoSpace")
  }

  test("the microcode defines no I/O address or exception code of its own") {
    val files = Seq("asm/src/jvm.asm", "asm/src/jvm_call.inc", "asm/src/jvm_long.inc", "asm/src/jvm_double.inc")
    assert(src("asm/src/jvm.asm").contains("#include \"io.inc\""), "jvm.asm does not include io.inc")
    val own = for (f <- files; (l, n) <- src(f).split("\n").zipWithIndex
                   if l.matches("""\s*(io|exc|usb)_\w+\s*=.*""")) yield s"$f:${n + 1}: ${l.trim}"
    assert(own.isEmpty, s"the microcode restates io.inc:\n${own.mkString("\n")}")
    // and every io_/exc_ name it loads is one io.inc defines
    val defined = """(?m)^(\w+) = """.r.findAllMatchIn(JopIoSpace.asmInclude).map(_.group(1)).toSet
    val used = files.flatMap(f => """ldi\s+((?:io|exc|usb)_\w+)""".r.findAllMatchIn(src(f)).map(_.group(1))).toSet
    assert((used -- defined).isEmpty, s"the microcode loads names io.inc lacks: ${(used -- defined).mkString(", ")}")
  }

  test("Sys decodes its sub-addresses by name, in both directions") {
    val sys = src("spinalhdl/src/main/scala/jop/io/Sys.scala")
    val decodes = blocks(sys, "switch(io.addr)")
    assert(decodes.size == 2, s"expected Sys's read and write decodes, found ${decodes.size}")
    val literal = decodes.flatMap("""is\(\s*[0-9][^)]*\)""".r.findAllIn(_))
    assert(literal.isEmpty, s"Sys decodes a literal sub-address: ${literal.mkString(", ")}")
    assert(decodes(0).contains("SysRd.") && decodes(1).contains("SysWr."),
      "Sys's read decode should name SysRd and its write decode SysWr")
  }

  test("Const.java's Sys addresses are JopIoSpace's, and no other name is in Sys's range") {
    for ((n, s) <- JopIoSpace.sysRegisters) {
      val want = JopIoSpace.SYS_BASE + s - 256
      assert(const.get(s"IO_$n").contains(want), s"Const.IO_$n is ${const.get(s"IO_$n")}, Sys's map says $want")
    }
    // An IO_ name at a Sys address that the map does not name has no register
    // behind it (IO_DEADLINE was one), unless it is an alias of a mapped name
    // at the same address in the same direction -- which Const states itself.
    val mapped = JopIoSpace.sysRegisters.map("IO_" + _._1).toSet
    val aliases = Set("IO_INT_ENA" -> "IO_CNT", "IO_TIMER" -> "IO_US_CNT", "IO_INTNR" -> "IO_SWINT",
                      "IO_CPU_ID" -> "IO_UNLOCK", "IO_SYS_DEVICE" -> "IO_CNT")
    val stray = const.filter { case (n, v) =>
      n.startsWith("IO_") && v >= -16 && v <= -1 && !mapped.contains(n) && !aliases.exists(_._1 == n) }
    assert(stray.isEmpty, s"Const.java names Sys addresses no register answers: $stray")
    for ((a, b) <- aliases) assert(const(a) == const(b), s"$a is not $b")
  }

  test("Const.java's exception codes are ExcCode's, and only those") {
    val excs = const.filter(_._1.startsWith("EXC_"))
    assert(excs == ExcCode.all.map { case (n, c) => s"EXC_$n" -> c }.toMap,
      s"Const.java's EXC_ constants $excs differ from ExcCode ${ExcCode.all}")
  }

  test("the memory controller and Sys raise exceptions by name") {
    val mc = src("spinalhdl/src/main/scala/jop/memory/BmbMemoryController.scala")
    val lit = """ioWrData := B\(\s*[0-9]""".r.findAllIn(mc).toSeq
    assert(lit.isEmpty, s"BmbMemoryController writes a literal exception code (${lit.size} sites)")
    assert(mc.contains("ExcCode.NP") && mc.contains("ExcCode.AB"))
    val sys = src("spinalhdl/src/main/scala/jop/io/Sys.scala")
    assert(!sys.matches("""(?s).*excTypeReg := B\(\s*[0-9].*"""), "Sys raises a literal exception code")
    assert(sys.contains("ExcCode.SPOV"))
  }

  test("JVMHelp handles every exception code and reports one it does not know") {
    val help = src("java/runtime/src/jop/com/jopdesign/sys/JVMHelp.java")
    val body = blocks(help, "static void handleException()").head
    for ((n, _) <- ExcCode.all) assert(body.contains(s"Const.EXC_$n"), s"handleException does not handle EXC_$n")
    // An unknown code used to fall into a silent `for (;;);`.
    assert(body.contains("unknown exception code"), "handleException parks on an unknown code without a word")
  }

  test("JopSim dispatches sys_int and sys_exc by their bytecode names") {
    val sim = src("java/tools/src/com/jopdesign/tools/JopSim.java")
    assert(!sim.matches("""(?s).*SYS_(INT|EXC)\s*=\s*0x.*"""), "JopSim numbers sys_int/sys_exc itself")
  }

  test("the card registers are decoded by name, and the control logic exists once") {
    val core = src("spinalhdl/src/main/scala/jop/system/JopCore.scala")
    val sel = blocks(core, "switch(csel)")
    assert(sel.nonEmpty && sel.forall(b => !b.matches("""(?s).*is\(\s*[0-9].*""")),
      "JopCore decodes a literal card sub-address")
    for (f <- Seq("spinalhdl/src/main/scala/jop/system/JopCluster.scala",
                  "spinalhdl/src/test/scala/jop/system/CardTableTestWiring.scala")) {
      val s = src(f)
      assert(!s.contains("switch(wrSel)") && !s.contains("U(6, 3 bits)"), s"$f decodes the card registers itself")
      assert(s.contains("CardTable.control("), s"$f does not use CardTable.control")
    }
  }
}
