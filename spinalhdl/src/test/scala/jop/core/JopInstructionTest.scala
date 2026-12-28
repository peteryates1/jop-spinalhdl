// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
package jop.core

import java.nio.file.{Files, Paths}
import scala.jdk.CollectionConverters._

import org.scalatest.funsuite.AnyFunSuite

/**
 * The instructions JOP has beside Java's own, 0xCB to 0xFF: four places know them, and an
 * instruction nothing emits is not run by any test. `invokesuper` had looked for null in
 * the wrong word since 2009 and was in every bitstream for a day after the linker stopped
 * using it (status items 224 and 225).
 */
class JopInstructionTest extends AnyFunSuite {

  private def src(p: String) = new String(Files.readAllBytes(Paths.get(p)), "ISO-8859-1")
  private def noComments(s: String) = s.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//.*", "")
  private def files(dir: String, ends: String*) = {
    val s = Files.walk(Paths.get(dir))
    try s.iterator.asScala.map(_.toString).filter(f => ends.exists(f.endsWith)).toList finally s.close()
  }

  private val table = "java/tools/src/com/jopdesign/tools/JopInstr.java"
  private val own = 0xCB to 0xFF
  /** Name and implementation of each instruction, by its place in JopInstr's table
    * (`aastore`'s implementation is an expression). */
  private val instrs: Seq[(String, String)] =
    """new JopInstr\("(\w+)",\s*\d+,\s*([^,]+),""".r.findAllMatchIn(noComments(src(table)))
      .map(m => m.group(1) -> m.group(2)).toSeq
  private val inMicrocode: Set[String] = files("asm/src", ".asm", ".inc")
    .flatMap(f => """(?m)^\s*(\w+):""".r.findAllMatchIn(noComments(src(f))).map(_.group(1))).toSet

  test("the table has 256 instructions, and JOP's own are found in it") {
    assert(instrs.size == 256)
    assert(instrs(0xDE)._1 == "jopsys_invoke" && instrs(0xF0)._1 == "sys_int")
  }

  test("each of JOP's own instructions in the microcode is emitted by something") {
    val mapped = """"\w+",\s*"(jopsys_\w+)"""".r.findAllMatchIn(noComments(src(table))).map(_.group(1)).toSet
    val linked = files("java/tools/src/com/jopdesign/build", ".java")
      .flatMap(f => """JopInstr\.get\("(\w+)"\)""".r.findAllMatchIn(noComments(src(f))).map(_.group(1))).toSet
    assert(mapped.size > 15 && linked.size > 5)
    val unused = own.map(instrs(_)._1).filter(n =>
      inMicrocode(n) && !n.startsWith("sys_") && !mapped(n) && !linked(n))
    assert(unused.isEmpty, "in every bitstream, and nothing emits it")
  }

  test("the table says of JOP's own instructions which are there") {
    // One in Java may have microcode, that calls it with an index (putfield_ref).
    val wrong = own.map(instrs(_)).filter { case (n, imp) => !n.startsWith("sys_") && imp != "IMP_JAVA" && (imp == "IMP_ASM") != inMicrocode(n) }
    assert(wrong.isEmpty)
  }

  test("JopSim refuses the reserved instructions, each by its number") {
    val sim = noComments(src("java/tools/src/com/jopdesign/tools/JopSim.java"))
    val reserved = own.filter(instrs(_)._1.startsWith("res"))
    assert(reserved.size > 10)
    val missing = reserved.filterNot(n => s"""case $n\\s*:\\s*noim\\($n\\);""".r.findFirstIn(sim).isDefined)
    assert(missing.isEmpty, "not refused")
  }
}
