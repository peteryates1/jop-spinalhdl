// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

import scala.jdk.CollectionConverters._

import org.scalatest.funsuite.AnyFunSuite

/**
 * EVERY PRESET IS SELECTED BY A FLOW, OR LISTED AS HAND-DRIVEN -- status item 117.
 *
 * A preset (presets/<assembly>/<name>.toml; until 2026-12-25 a case of
 * JopTopVerilog.resolveBase) that nothing builds is reachable
 * only by typing its name. Seven were found that way in an audit on
 * 2026-08-31 -- after months -- and recorded in `docs/measurement-presets.md`.
 * Recording them did not stop an eighth. This test does: every preset must
 * be either
 *
 *   - REFERENCED BY A FLOW: named in a Makefile or `.mk` include, a CI
 *     workflow, a CI guard script, or a script under `fpga/scripts` or
 *     `tools/` (see `flowFiles`; full-line comments do not count), or
 *   - LISTED in `docs/measurement-presets.md`: a row of one of its tables,
 *     whose first cell is the preset's name in backticks.
 *
 * So adding a preset is a choice made at the time: wire it into a flow, or
 * write down in that page why it is driven by hand and how. The page is read,
 * not a copy of it, so the record and the check cannot drift apart.
 *
 * And the other way: a listed preset must still exist, and must NOT be
 * referenced by a flow -- a row the page keeps after a flow has adopted the
 * preset says something false about it ("no board Makefile builds").
 *
 * PROVED RED 2026-12-09: on ce37f84b, whose page listed only the seven
 * measurement vehicles, it named 23 unlisted presets. Five of them are named
 * only in comments, such as a board Makefile header's "CFG=colorlightDbI5Eth
 * on each of the above". With the page's second table it passed, and then
 * each scratch edit below failed its own test:
 *   - a `case "scratchUnflowed" =>` added to resolveBase: "no flow selects";
 *   - `CFG=ep4cgx150McFallback` replaced in the EP4CGX150 SDRAM Makefile: the
 *     same, for ep4cgx150McFallback;
 *   - `CFG=wukongAuMatch` written there instead: "a flow now selects";
 *   - a row for `noSuchPreset`: "resolveBase does not accept".
 */
class PresetSelectionTest extends AnyFunSuite {

  private val doc = Paths.get("docs/measurement-presets.md")

  private def read(p: Path): String = new String(Files.readAllBytes(p), StandardCharsets.UTF_8)

  /** The presets the page lists: the first cell of every table row, in backticks. */
  private lazy val listed: Seq[String] = {
    require(Files.exists(doc), s"$doc not found (the test expects to run from the repo root)")
    """(?m)^\|\s*`(\w+)`\s*\|""".r.findAllMatchIn(read(doc)).map(_.group(1)).toSeq
  }

  /** Directories never scanned: build output, and hidden trees (`.claude`
    * holds whole worktrees of this repository). `.github` is added back
    * explicitly below. */
  private def skipDir(p: Path): Boolean = {
    val n = p.getFileName.toString
    n.startsWith(".") || n == "build" || n == "target" || n == "fixtures" ||
      n == "output_files" || n == "db" || n == "incremental_db"
  }

  private def walk(root: Path): Seq[Path] =
    if (!Files.isDirectory(root)) Seq.empty
    else {
      val out = Seq.newBuilder[Path]
      def go(d: Path): Unit = {
        val s = Files.list(d)
        try s.iterator.asScala.toSeq.sortBy(_.toString).foreach { p =>
          if (Files.isDirectory(p)) { if (!skipDir(p)) go(p) }
          else if (Files.isRegularFile(p)) out += p
        } finally s.close()
      }
      go(root)
      out.result()
    }

  private def isMakefile(p: Path): Boolean = {
    val n = p.getFileName.toString
    n == "Makefile" || n == "GNUmakefile" || n.endsWith(".mk")
  }

  /** The files that select presets: what `make`, CI and the board scripts run. */
  private lazy val flowFiles: Seq[Path] = {
    val root = Paths.get(".")
    val topLevel = Files.list(root).iterator.asScala.toSeq.filter(p => Files.isRegularFile(p) && isMakefile(p))
    val makefiles = (walk(Paths.get("fpga")) ++ walk(Paths.get("java"))).filter { p =>
      val n = p.getFileName.toString
      isMakefile(p) || n.endsWith(".sh") || n.endsWith(".tcl")
    }
    val boardScripts = walk(Paths.get("fpga/scripts")) ++ walk(Paths.get("tools"))
    val ci = walk(Paths.get(".github/workflows")).filter(p => p.toString.endsWith(".yml"))
    val guards = walk(Paths.get(".github/scripts"))
    (topLevel ++ makefiles ++ boardScripts ++ ci ++ guards).map(_.normalize).distinct
      .filter(p => sourceFiles.contains(p.toString))
  }

  /** Only SOURCE is a flow: files git tracks, or would (untracked but not
    * ignored, so a new Makefile counts before it is committed). What a build
    * leaves behind is not -- the A-E115FB's generated DDR2 IP scripts say
    * "minimum" in prose, and in any tree that had built that IP the walk read
    * them as selecting the `minimum` preset (status item 117's first run). */
  private lazy val sourceFiles: Set[String] = {
    import scala.sys.process._
    val out = Seq("git", "ls-files", "--cached", "--others", "--exclude-standard").!!
    val files = out.linesIterator.map(l => Paths.get(l).normalize.toString).toSet
    require(files.exists(_.endsWith("ci.yml")), "git ls-files listed no CI workflow -- not run from the repo root?")
    files
  }

  /** Each flow file's text without its full-line comments: a comment naming a
    * preset selects nothing. */
  private lazy val flowText: Seq[(Path, String)] = flowFiles.map { p =>
    p -> read(p).linesIterator.filterNot(_.trim.startsWith("#")).mkString("\n")
  }

  private def referencedBy(name: String): Seq[Path] = {
    val rx = ("""(?<![A-Za-z0-9_])""" + java.util.regex.Pattern.quote(name) + """(?![A-Za-z0-9_])""").r
    flowText.collect { case (p, t) if rx.findFirstIn(t).isDefined => p }
  }

  private lazy val presets: Seq[String] = ConstraintSnapshots.presetNames

  test("the flows and the page are found") {
    assert(flowFiles.exists(_.toString.endsWith("ci.yml")), "no CI workflow found")
    assert(flowFiles.exists(_.toString.endsWith("qmtech-ep4cgx150-sdram/Makefile")), "no board Makefile found")
    assert(flowFiles.exists(_.toString.endsWith("hw_verify.py")), "fpga/scripts not scanned")
    assert(!flowFiles.exists(_.toString.contains("/fixtures/")), "guard fixtures are scanned")
    // The page's first table: the seven measurement vehicles of 2026-08-31.
    assert(listed.contains("wukongDdr3SmpMshr") && listed.contains("wukongDualSmp"),
      s"the page's tables were not read: ${listed.mkString(", ")}")
    // A known reference, so a scan that finds nothing cannot pass.
    assert(referencedBy("ep4cgx150McFallback").nonEmpty, "the scan finds no reference it should")
  }

  test("every preset is selected by a flow or listed as driven by hand") {
    val unselected = presets.filter(n => !listed.contains(n) && referencedBy(n).isEmpty)
    assert(unselected.isEmpty,
      s"${unselected.size} preset(s) that no flow selects and $doc does not " +
        s"list: ${unselected.mkString(", ")}\n" +
        "Either wire each into a flow (a board Makefile target, CI), or add a row to that page " +
        "saying why it is driven by hand and how.")
  }

  test("every listed preset still exists, once") {
    val stale = listed.filterNot(presets.contains)
    assert(stale.isEmpty, s"$doc lists preset(s) that are not presets: ${stale.mkString(", ")}")
    val twice = listed.diff(listed.distinct).distinct
    assert(twice.isEmpty, s"$doc lists preset(s) twice: ${twice.mkString(", ")}")
  }

  test("no listed preset is referenced by a flow") {
    val adopted = for (n <- listed; refs = referencedBy(n) if refs.nonEmpty)
      yield s"$n (in ${refs.mkString(", ")})"
    assert(adopted.isEmpty,
      s"$doc lists preset(s) as driven by hand that a flow now selects -- remove the row(s):\n  " +
        adopted.mkString("\n  "))
  }
}
