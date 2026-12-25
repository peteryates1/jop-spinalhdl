// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
package jop.config

import java.nio.file.{Files, Paths}
import org.scalatest.funsuite.AnyFunSuite
import jop.generate.ConstGenerator

/**
 * THE JAVA TOOLS' COPIES OF THE HARDWARE CONFIGURATION (status item 52).
 *
 * Item 51 changed the method cache in one place and found three copies of its
 * geometry in the Java tools that did not move, none checked. Each copy left is
 * either derived from the preset (Const.java, the linker properties) or held
 * here to the value it restates; a copy nothing reads is deleted, so the next
 * person to wire up the WCET tools reads a generated value, not a stale literal.
 *
 * Text checks on the Java sources, as HandleLayoutTest does: the Java tools are
 * not on this project's classpath.
 */
class JavaToolConstantsTest extends AnyFunSuite {
  private def src(p: String): String = new String(Files.readAllBytes(Paths.get(p)), "UTF-8")
  private val tools = "java/tools/src/com/jopdesign"
  /** The source without comments: a comment may name what was removed. */
  private def code(p: String): String =
    src(p).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "")

  /** `static final int NAME = <int>;` in a Java source. */
  private def javaInt(file: String, name: String): Int = {
    val m = ("""(?:static\s+final|final\s+static)\s+int\s+""" + name + """\s*=\s*(\d+)\s*;""").r.findFirstMatchIn(src(file))
    assert(m.isDefined, s"$file declares no `static final int $name = <n>;`")
    m.get.group(1).toInt
  }

  /** A product/quotient of integer literals, e.g. `1024 * 1024 / 4`. */
  private def evalInts(e: String): Int = {
    val toks = """\d+|[*/]""".r.findAllIn(e).toList
    toks.tail.grouped(2).foldLeft(toks.head.toInt) {
      case (acc, List("*", n)) => acc * n.toInt
      case (acc, List("/", n)) => acc / n.toInt
      case (_, t)              => fail(s"cannot evaluate '$e' at $t")
    }
  }

  test("Jopa's widths are the core's: ROM address, instruction, and the scratch area below the stack") {
    val cc = JopCoreConfig()
    val jopa = s"$tools/tools/Jopa.java"
    assert(javaInt(jopa, "ADDRBITS") == cc.pcWidth, "Jopa.ADDRBITS is not JopCoreConfig.pcWidth")
    assert(javaInt(s"$tools/tools/Instruction.java", "INSTLEN") == cc.instrWidth,
      "Instruction.INSTLEN is not JopCoreConfig.instrWidth")
    // The variables and constants live below the Java stack, which starts at
    // STACK_OFF; Jopa refuses a 33rd of either (check-microcode-toolchain.sh).
    val stackOff = """STACK_OFF\s*=\s*(\d+)""".r.findFirstMatchIn(ConstGenerator.generate(Presets("ep4cgx150Serial")))
      .map(_.group(1).toInt)
    assert(stackOff.contains(javaInt(jopa, "SCRATCH_LEN")), s"Jopa.SCRATCH_LEN is not Const.STACK_OFF ($stackOff)")
  }

  test("the Java tools keep no stale copy of the method cache or the method size limit") {
    val cfg = code(s"$tools/common/processormodel/JOPConfig.java")
    val staleCache = cfg.contains("CACHE_BLOCKS") || cfg.contains("CACHE_SIZE_WORDS")
    assert(!staleCache,
      "JOPConfig still declares CACHE_BLOCKS / CACHE_SIZE_WORDS (dead, and right only for the default cache)")
    assert(!"""METHOD_MAX_SIZE\s*=""".r.findFirstIn(code(s"$tools/build/JOPizer.java")).isDefined,
      "JOPizer still declares METHOD_MAX_SIZE (the linker reads LinkerConfig)")
    val model = code(s"$tools/common/processormodel/JOPModel.java")
    val body = """getMaxMethodSize\(\)\s*\{([^}]*)\}""".r.findFirstMatchIn(model).map(_.group(1)).getOrElse("")
    assert(body.contains("LinkerConfig.methodMaxSize()"),
      s"JOPModel.getMaxMethodSize() does not return the linker's generated limit: {$body}")
  }

  test("Const carries the method cache each preset builds, and JopSim defaults to it") {
    for ((name, c) <- Seq("ep4cgx150Serial" -> Presets("ep4cgx150Serial"),
                          "wukongDdr3SmpMshr 8" -> Presets("wukongDdr3SmpMshr", "cores=8"))) {
      val cc = c.resolvedSystems.head.coreConfig
      val k = ConstGenerator.generate(c)
      def const(n: String) = (n + """\s*=\s*(\d+)""").r.findFirstMatchIn(k).map(_.group(1).toInt)
      assert(const("METHOD_CACHE_BYTES").contains(1 << cc.jpcWidth), s"$name: METHOD_CACHE_BYTES is not ${1 << cc.jpcWidth}")
      assert(const("METHOD_CACHE_BLOCKS").contains(1 << cc.blockBits), s"$name: METHOD_CACHE_BLOCKS is not ${1 << cc.blockBits}")
    }
    // The two presets differ (item 53's step-down), or the check proves nothing.
    assert(Presets("wukongDdr3SmpMshr", "cores=8").resolvedSystems.head.coreConfig.jpcWidth !=
           Presets("ep4cgx150Serial").resolvedSystems.head.coreConfig.jpcWidth)
    val cache = code(s"$tools/tools/Cache.java")
    val fromConst = cache.contains("Const.METHOD_CACHE_BYTES") && cache.contains("Const.METHOD_CACHE_BLOCKS")
    val literal = cache.contains("\"8,64\"")
    assert(fromConst,
      "JopSim's method cache does not default to Const's geometry")
    assert(!literal, "JopSim's method cache still defaults to a literal \"8,64\"")
  }

  // JopSim's memory and card budget model the RTL HARNESS the differential runs
  // against (item 189), not a board: deliberately, so the two compare like with
  // like. That pairing was two literals in two languages; this holds it.
  test("JopSim's memory and card budget are the differential harness's") {
    val harness = src("spinalhdl/src/test/scala/jop/system/JopGenGcAppSim.scala")
    val memBytes = """val memSize\s*=\s*([\d\s*/]+)""".r.findFirstMatchIn(harness).map(m => evalInts(m.group(1)))
    val budget = """cardTableBudgetBytes\s*=\s*([\d\s*/]+)""".r.findFirstMatchIn(harness).map(m => evalInts(m.group(1)))
    val simWords = """getInteger\("memwords",\s*([\d\s*/]+)\)""".r.findFirstMatchIn(src(s"$tools/tools/JopSim.java"))
      .map(m => evalInts(m.group(1)))
    val simBudget = """getInteger\("cardbudget",\s*([\d\s*/]+)\)""".r.findFirstMatchIn(src(s"$tools/tools/IOSimMin.java"))
      .map(m => evalInts(m.group(1)))
    assert(memBytes.isDefined && simWords.isDefined, "cannot read the harness's or JopSim's memory size")
    assert(simWords.get * 4 == memBytes.get, s"JopSim's memory ${simWords.get * 4} B is not the harness's ${memBytes.get} B")
    assert(budget.isDefined && simBudget == budget, s"JopSim's card budget $simBudget is not the harness's $budget")
  }
}
