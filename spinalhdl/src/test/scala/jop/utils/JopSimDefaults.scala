// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.utils

import spinal.core.sim._

/**
 * Shared SpinalSim setup for the long-running JOP system simulations.
 *
 * WHY THIS EXISTS. Verilator gives a register with no reset a RANDOM initial
 * value, drawn from the simulation seed. `grep -rE "= *Reg(Next)? *\(" ... |
 * grep -v init(` counts ~405 such registers in this design, so "the seed" is
 * really "the power-up state of 405 flip-flops". An FPGA does not do this --
 * it powers up at zero -- so a seed-dependent failure is usually a simulator
 * artefact rather than a bug in the hardware.
 *
 * This bit CI for a week (item 30). Two runs of commit caa8abbb, with all five
 * input fingerprints byte-identical and the same runner and Verilator build,
 * disagreed purely on seed:
 *
 *   seed  564015666  ->  132 tests ok
 *   seed -748081925  ->  hangs in clazzinit(), zero results
 *
 * The seed was the only variable in the whole pipeline, so it was necessarily
 * the cause. `--x-initial 0` starts every register at zero, matching the FPGA,
 * and removes the entire class.
 *
 * WHY EARLIER SEED REPLAYS "EXONERATED" THE SEED. A seed only names an initial
 * state relative to a fixed netlist AND a fixed Verilator build. CI runs
 * Verilator 5.020 (ubuntu-24.04 apt); a Debian workstation runs 5.032. Feeding
 * CI's failing seed to a local run therefore reproduces nothing, and a local
 * seed sweep that comes back clean proves nothing about CI. Pin the version
 * before trusting a replay -- see the note in .github/workflows/ci.yml.
 *
 * ESCAPE HATCH. `JOP_SIM_XINIT=random` restores Verilator's randomisation, for
 * when you WANT to hunt missing resets. Randomised state that can stop the
 * machine booting is worth fixing on its own merits; zeroing it here is what
 * makes CI a regression detector rather than a random number generator.
 */
object JopSimDefaults {

  /** True unless JOP_SIM_XINIT=random asks for Verilator's randomisation back. */
  def randomiseXState: Boolean =
    sys.env.get("JOP_SIM_XINIT").map(_.trim.toLowerCase).contains("random")

  /**
   * Apply the X-state defence to any config. Used by the system sims below and
   * by `TestVectorUtils.simWave`, which every unit test builds on -- item 29
   * was a unit test failing on seed 360571106 for exactly this reason.
   */
  def xInitial(config: SpinalSimConfig): SpinalSimConfig =
    if (randomiseXState) config else config.addSimulatorFlag("--x-initial 0")

  /** `SimConfig` with the X-state defence applied unless explicitly disabled. */
  def config: SpinalSimConfig = {
    if (randomiseXState)
      println("Sim X-state: RANDOM (JOP_SIM_XINIT=random) — expect seed-dependent failures")
    else
      println("Sim X-state: zeroed (--x-initial 0; set JOP_SIM_XINIT=random to randomise)")
    defaults(SimConfig).workspacePath(workspace)
  }

  /** Everything every sim should get: the X-state defence and the model cache.
    * `TestVectorUtils.simWave`, which the unit tests build on, applies it too. */
  def defaults(config: SpinalSimConfig): SpinalSimConfig = {
    holdTreeLock()
    Seq(workspace, "simWorkspace").foreach(d => dropPrecompiledHeaders(new java.io.File(d)))
    cachedModels(xInitial(config))
  }

  /** Deletes the precompiled headers of the models that are built.
    *
    * Verilator writes two for a model, 72 MB each, for the few files it compiles with
    * them, and leaves them: 98 % of what a model takes. The unit suites build over a
    * hundred, and on 2026-12-28 filled 13 GB of disk and failed (a runner of GitHub's
    * has little more). Each simulation clears up after the ones before it.
    *
    * A model is built if its library is newer than the header. An older library is of a
    * run before, and the header beside it in use. Returns how many went. */
  def dropPrecompiledHeaders(workspace: java.io.File): Int = {
    def in(d: java.io.File) = Option(d.listFiles).toSeq.flatten
    (for {
      model <- in(workspace)
      files = in(new java.io.File(model, "verilator"))
      built = files.filter(_.getName.endsWith(".so")).map(_.lastModified)
      header <- files.filter(_.getName.endsWith(".gch"))
      if built.exists(_ >= header.lastModified) && header.delete()
    } yield header).size
  }

  /** ONE SIM JVM AT A TIME PER TREE -- the rest wait.
    *
    * Every compile in a JVM writes `<workspace>/tmp/job_<n>`, n counting from 1
    * in EACH JVM, and every model of one toplevel compiles in
    * `<workspace>/<toplevel>`; SpinalSim keeps the names apart only within one
    * JVM. Measured 2026-12-19, two `JopGenGcAppSim` runs started 2 s apart in
    * one tree: the second's `.bin` images replaced the first's before its model
    * read them, and the ExcIntTest run printed StackLimitTest's output, then
    * ran on towards its 100M-cycle limit. No error -- the wrong program.
    *
    * With the model cache the damage could outlive the run: a model hashed from
    * one sim's files but compiled from the other's would be reused by every
    * later run of the first design. So the first `defaults` call in a JVM takes
    * an exclusive lock on `<workspace>/.lock` and holds it until the JVM exits
    * (the OS drops it even on a kill). A second sim in the same tree waits, and
    * says so; separate clones have separate locks and run in parallel as before.
    */
  private var treeLock: java.nio.channels.FileLock = null
  def holdTreeLock(): Unit = synchronized {
    if (treeLock == null) {
      val f = new java.io.File(s"$workspace/.lock")
      f.getParentFile.mkdirs()
      val ch = java.nio.channels.FileChannel.open(f.toPath,
        java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE)
      treeLock = ch.tryLock()
      if (treeLock == null) {
        println(s"Waiting for ${f.getPath}: another sim is running in this tree")
        treeLock = ch.lock()
        println(s"Got ${f.getPath}")
      }
    }
  }

  /** Where compiled Verilator models are kept for reuse, for every sim.
    *
    * WHAT IT CACHES, AND WHAT DECIDES A HIT. SpinalSim already had this on by
    * default, in `<workspace>/.cache`. `VerilatorBackend` hashes (SHA-1) the
    * Verilator version, its flags (`--x-initial 0` included), the toplevel name,
    * the cache path and the CONTENT of every generated file -- the Verilog and
    * the `.bin` memory images it `$readmem`s, so a different app image is a
    * different entry -- and keeps the compiled `.so` under that hash. A hit
    * copies the `.so` back and skips Verilator and the C++ build (4-20 s a
    * model on a CI runner). Any change to the RTL changes the Verilog and
    * therefore the hash: a stale model cannot be picked up. NOT hashed: the C++
    * compiler and `SPINAL_VERILATOR_FLAGS` -- CI keys its copy of the cache on
    * the runner image for the first; nothing here sets the second.
    *
    * WHY ONE PATH. 24 of the unit tests' workspaces default to ./simWorkspace,
    * the rest to `workspace`; with the default each kept its own cache. One
    * named directory is one thing for CI to save and restore between runs.
    *
    * WHY NO REPO HASH. SpinalHDL writes `// Git hash : <HEAD>` into every
    * Verilog header, so ANY commit -- a CI or docs change -- changed every
    * model's hash and nothing survived from one CI run to the next (measured
    * 2026-12-19: an empty commit turned a hit into a 3.4 s recompile of
    * JopCoreTestHarness). The generator line, with SpinalHDL's version, stays.
    * A sim that later replaces the SpinalConfig (`.withConfig(...)`) gets the
    * header back, and with it a per-commit cache -- correct, only slower.
    *
    * CONCURRENCY. SpinalSim locks the cache only within one JVM; `holdTreeLock`
    * keeps a second sim JVM in the same tree out. Separate clones have separate
    * caches.
    */
  // lazy: `workspace` is initialised further down this object.
  lazy val modelCache: String = s"$workspace/.cache"

  /** Least-recently-used entries past this many are deleted. A CI run of the
    * unit tests compiles ~80 distinct models; SpinalSim's default of 100 left
    * little room for a second commit's. A model's `.so` is 0.1-5 MB. */
  val modelCacheEntries: Int = 300

  def cachedModels(config: SpinalSimConfig): SpinalSimConfig =
    config.cachePath(modelCache).maxCacheEntries(modelCacheEntries)
      .withConfig(config._spinalConfig.copy(headerWithRepoHash = false))

  /** Where Verilator workspaces go.
    *
    * `build/simWorkspace`, not the repo root. 19 sims named "simWorkspace"
    * directly, which put gigabytes of generated Verilator output beside the
    * source, outside `build/` and therefore outside `make clean` -- invisible
    * only because .gitignore listed it. Item 60's rule is that everything
    * generated lives under build/; this is the largest thing that did not.
    */
  val workspace: String = "build/simWorkspace"

  /**
   * Seed for `doSim`, overridable so a CI failure can be replayed exactly.
   * Unset means random, i.e. unchanged behaviour.
   *
   *   JOP_SIM_SEED=-748081925 sbt "Test/runMain jop.system.JopJvmTestsBramSim"
   *
   * Note the sign: seeds are signed 32-bit and negative ones occur often. A
   * `[0-9]+` pattern that drops the minus hands you a different seed.
   */
  def seed(): Int = {
    val s = sys.env.get("JOP_SIM_SEED").map(_.trim).filter(_.nonEmpty).map(_.toInt)
      .getOrElse(scala.util.Random.nextInt())
    println(s"Simulation seed: $s  (set JOP_SIM_SEED to replay)")
    s
  }
}
