// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

import java.nio.file.{Files, Paths}
import org.scalatest.funsuite.AnyFunSuite
import jop.generate.ConstGenerator

/**
 * EVERY SIDE TAKES THE CLASS STRUCTURES FROM ONE DEFINITION -- status item 138.
 *
 * `ClassLayout` is the definition of the image header, the class-struct header
 * and the special-pointer block. Each test holds one consumer to it: the
 * microcode's include, Const.java, JOPizer (the side that LAYS THEM OUT), the
 * runtime and JopSim. They were red before item 138 -- class header word 1 had
 * no name, JOPizer printed the header with literals beside an unrelated
 * CLS_HEAD, and every reader of the special block used a raw slot number.
 */
class ClassLayoutTest extends AnyFunSuite {

  private def src(p: String): String = new String(Files.readAllBytes(Paths.get(p)), "UTF-8")
  private def has(s: String, re: String) = re.r.findFirstIn(s).isDefined

  test("asm/src/class.inc is exactly ClassLayout.asmInclude") {
    assert(Files.exists(Paths.get("asm/src/class.inc")), "asm/src/class.inc is missing")
    assert(src("asm/src/class.inc") == ClassLayout.asmInclude,
      "asm/src/class.inc differs from ClassLayout.asmInclude -- rewrite it from ClassLayout")
  }

  test("the microcode reads the class structures by name") {
    val asm = src("asm/src/jvm.asm")
    val call = src("asm/src/jvm_call.inc")
    assert(asm.contains("#include \"class.inc\""), "jvm.asm does not include class.inc")
    // boot: the image header's special pointer, then jjp and jjhp from the block
    for (n <- Seq("IMAGE_SPECIAL", "SPECIAL_JVM", "SPECIAL_JVM_TO_JVMHELP"))
      assert(has(asm, s"ldi\\s+$n\\b"), s"jvm.asm's boot does not read $n by name")
    // invokesuper: cp -> class struct -> super -> its method table; invokeinterface: mtab -> iftab
    for (n <- Seq("CLASS_PTR_BELOW_CP", "CLASS_SUPER", "CLASS_HEADR", "IFTAB_BELOW_MTAB"))
      assert(has(call, s"ldi\\s+$n\\b"), s"jvm_call.inc does not read $n by name")
    val bare = (asm + "\n" + call).split("\n").filter(l =>
      l.matches("""\s*ldi\s+[0-9]+\s*//.*(class struct|superclass|super. method table|interface table|'special'|jjhp|jjp).*"""))
    assert(bare.isEmpty, s"literal class-structure offsets left in the microcode:\n${bare.mkString("\n")}")
  }

  test("Const.java carries every ClassLayout field, public") {
    val k = ConstGenerator.generate(jop.system.JopTopVerilog.resolvePreset("ep4cgx150Serial", Array("ep4cgx150Serial")))
    for (f <- ClassLayout.fields)
      assert(k.contains(s"public static final int ${f.name} = ${f.value};"),
        s"Const.java has no public ${f.name} = ${f.value}")
  }

  test("JOPizer lays the structures out from Const, and its stale constants are gone") {
    val csc = src("java/tools/src/com/jopdesign/build/ClassStructConstants.java")
    assert(has(csc, """CLS_HEAD\s*=\s*Const\.CLASS_HEADR;"""), "ClassStructConstants.CLS_HEAD is not Const.CLASS_HEADR")
    assert(has(csc, """METH_STR\s*=\s*Const\.METH_STR;"""), "ClassStructConstants.METH_STR is not Const.METH_STR")
    val jz = src("java/tools/src/com/jopdesign/build/JOPizer.java")
    assert(has(jz, """PTRS\s*=\s*Const\.SPECIAL_PTRS;"""), "JOPizer.PTRS is not Const.SPECIAL_PTRS")
    for (dead <- Seq("IMPORTANT_PTRS", "CLINITS_OFFSET", "CLASSINFO_REFARRY", "CLASSINFO_NONREFARRY", "GCINFO_REFARRY", "GCINFO_NONREFARRY"))
      assert(!jz.contains(dead), s"JOPizer still declares the dead constant $dead")
    // the class header is filled by name, so a reorder in ClassLayout reorders what is emitted
    val ci = src("java/tools/src/com/jopdesign/build/JopClassInfo.java")
    for (n <- Seq("CLASS_SIZE", "CLASS_STATICS", "CLASS_GCINFO", "CLASS_SUPER", "CLASS_IFTAB"))
      assert(has(ci, s"putHeader\\([^;]*Const\\.$n\\b"), s"JopClassInfo does not place header word $n by name")
    // string literals are packed handles: the link must check the handle layout it packs
    val si = src("java/tools/src/com/jopdesign/build/StringInfo.java")
    assert(has(si, """Const\.HANDLE_MTAB_ALEN\s*!=\s*1"""), "StringInfo packs string handles without checking HandleLayout")
    val jw = src("java/tools/src/com/jopdesign/build/JopWriter.java")
    for (n <- Seq("SPECIAL_BOOT", "SPECIAL_JVM", "SPECIAL_JVMHELP", "SPECIAL_MAIN", "SPECIAL_STATIC_REFS",
      "SPECIAL_STATIC_REF_CNT", "SPECIAL_CLONEABLE", "SPECIAL_SERIALIZABLE"))
      assert(has(jw, s"putSpecial\\([^;]*Const\\.$n\\b"), s"JopWriter does not place special slot $n by name")
  }

  test("the runtime reads the class structures by name") {
    val help = src("java/runtime/src/jop/com/jopdesign/sys/JVMHelp.java")
    assert(!has(help, """rdMem\(p\s*\+\s*1\)"""), "JVMHelp reads class header word 1 as p+1")
    assert(!has(help, """rdMem\(cp\s*-\s*1\)"""), "JVMHelp reads the class pointer as cp-1")
    assert(!has(help, """special\s*\+\s*[0-9]"""), "JVMHelp reads a special slot by number")
    assert(!has(help, """rdMem\(1\)"""), "JVMHelp reads the image header's word 1 by number")
    val st = src("java/runtime/src/jop/com/jopdesign/sys/Startup.java")
    assert(!has(st, """rdMem\([01]\)"""), "Startup reads the image header by number")
    assert(!has(st, """val\s*\+\s*[0-9]"""), "Startup reads a special slot by number")
    assert(!has(st, """\)\s*\+\s*8;"""), "Startup finds the clinit table at +8")
    val gc = src("java/runtime/src/jop/com/jopdesign/sys/GC.java")
    assert(!has(gc, """addrStaticRefs\s*\+\s*1"""), "GC reads the static reference count as addrStaticRefs+1")
    assert(!has(gc, """rdMem\(0\)"""), "GC reads the image length as rdMem(0)")
  }

  test("JopSim reads the class structures by name") {
    val sim = src("java/tools/src/com/jopdesign/tools/JopSim.java")
    for (re <- Seq("""readMem\(1,""", """readMem\(ptr\s*\+\s*[0-9]""", """readMem\(cp\s*-\s*1,""",
      """readMem\(vt\s*\+\s*3,""", """sup\s*\+\s*5;""", """readMem\(vt\s*-\s*1,"""))
      assert(!has(sim, re), s"JopSim still reads a class structure by number: /$re/")
  }

  test("RAM_CP and RAM_LOCKCNT are where Jopa puts the microcode's cp and lockcnt") {
    // Jopa gives each `name ?` its address in source order (Jopa.java's memcnt).
    val asm = src("asm/src/jvm.asm")
    // A declaration inside #if/#ifdef could change the count, so record depth.
    var depth = 0
    val decls = asm.split("\n").toSeq.map(_.replaceAll("//.*", "").trim).flatMap { l =>
      if (l.startsWith("#if")) { depth += 1; None }
      else if (l.startsWith("#endif")) { depth -= 1; None }
      else """^(\w+)\s+\?$""".r.findFirstMatchIn(l).map(m => (m.group(1), depth))
    }
    val firstVars = decls.map(_._1)
    val upToCp = decls.take(firstVars.indexOf("lockcnt") + 1)
    assert(upToCp.forall(_._2 == 0), s"a variable at or before lockcnt is declared under a conditional: $upToCp")
    val k = ConstGenerator.generate(jop.system.JopTopVerilog.resolvePreset("ep4cgx150Serial", Array("ep4cgx150Serial")))
    val ramCp = """RAM_CP\s*=\s*(\d+);""".r.findFirstMatchIn(k).map(_.group(1).toInt)
    assert(ramCp.isDefined, "Const.java has no RAM_CP")
    assert(firstVars.indexOf("cp") == ramCp.get,
      s"jvm.asm declares cp as variable ${firstVars.indexOf("cp")} (order: ${firstVars.take(6)}), Const.RAM_CP is ${ramCp.get}")
    // lockcnt too (status item 192): LockTableFull reads it to check that a
    // failed monitorenter leaves the count where it found it.
    val ramLc = """RAM_LOCKCNT\s*=\s*(\d+);""".r.findFirstMatchIn(k).map(_.group(1).toInt)
    assert(ramLc.contains(firstVars.indexOf("lockcnt")),
      s"jvm.asm declares lockcnt as variable ${firstVars.indexOf("lockcnt")}, Const.RAM_LOCKCNT is $ramLc")
  }
}
