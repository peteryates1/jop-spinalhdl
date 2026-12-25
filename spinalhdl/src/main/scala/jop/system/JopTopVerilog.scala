// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import spinal.core._
import spinal.lib.io.InOutWrapper
import jop.config._
import hw._
import jop.utils.JopFileLoader

/**
 * Unified Verilog generation entry point.
 *
 * Resolves a preset name to a JopConfig, loads ROM/RAM, and generates Verilog
 * via JopTop. Entity name is automatically set from JopConfig.entityName.
 *
 * Usage:
 *   sbt "runMain jop.system.JopTopVerilog ep4cgx150Serial"
 *   sbt "runMain jop.system.JopTopVerilog ep4cgx150Bram"
 *   sbt "runMain jop.system.JopTopVerilog ep4cgx150BramSerial"
 *   sbt "runMain jop.system.JopTopVerilog cyc5000Serial"
 *   sbt "runMain jop.system.JopTopVerilog auSerial"
 *   sbt "runMain jop.system.JopTopVerilog wukongSdram"
 *   sbt "runMain jop.system.JopTopVerilog wukongDdr3"
 *   sbt "runMain jop.system.JopTopVerilog ep4cgx150Smp cores=8"
 */
object JopTopVerilog {

  /** Resolve a preset name to a JopConfig, INCLUDING any argument overrides.
    *
    * The overrides belong here, not in `main`. XdcGenerator and QsfGenerator
    * call resolvePreset themselves, so an override applied afterwards in main
    * reached the Verilog and nothing else -- the generated design drove one set
    * of pins while the constraints named another. That is exactly how a UART
    * ends up wired to a header nobody connected. */
  def resolvePreset(name: String, args: Array[String] = Array.empty,
                    presets: PresetFiles = PresetFiles.default): JopConfig = {
    // The build's own switches, which the overrides below apply. Until
    // 2026-12-25 presets read positions (args(1) a core count, args(2) a MIG
    // profile), and these had to be stripped first or `wukongDualIndependent
    // perf` died in Integer.parseInt; every argument is a switch now.
    val otherSwitch = (a: String) => PresetSwitches.isBuildSwitch(a) || a.equalsIgnoreCase("buildtree")
    // A preset's own arguments are named switches (status item 220, step
    // 3.2.1): cores=, mhz=, mig=, mshrs=, mem=, cmpsync. Anything else after
    // the preset's name is refused -- the old positional form translated into
    // the switches it became, so a command copied from a record still says
    // what to type. `cmpsync` keeps its old position for the translation.
    val rest = args.filterNot(a => otherSwitch(a) || (PresetSwitches.isSwitch(a) && !a.equalsIgnoreCase("cmpsync")))
    val afterName = if (rest.headOption.contains(name)) rest.drop(1) else rest
    if (afterName.exists(!_.equalsIgnoreCase("cmpsync"))) {
      val was = afterName.mkString(" ")
      throw new IllegalArgumentException(PresetSwitches.positional.get(name).filter(_.size >= afterName.size) match {
        case Some(names) =>
          val now = names.zip(afterName).map { case (n, v) => if (n == "cmpsync") "cmpsync" else s"$n=$v" }
          s"$name $was: a preset's arguments are named switches now -- $name ${now.mkString(" ")} " +
            "(status item 220, step 3.2.1)"
        case None =>
          s"$name: unknown argument${if (afterName.size > 1) "s" else ""} $was (a preset takes named " +
            s"switches: ${PresetSwitches.valued.map(_ + "=").mkString(", ")}, cmpsync, and the build's own)"
      })
    }
    // A preset that is a data file (presets/<name>.toml; status item 220,
    // step 3.2.3) is read as it is written; the rest are still Scala.
    val base = PresetSwitches(presets.read(name).getOrElse(resolveBase(name, presets)), args.toSeq)
    val withPerf = if (args.exists(_.equalsIgnoreCase("perf"))) PerfCountersOverride(base) else base
    val withUart = args.find(_.toLowerCase.startsWith("uart="))
      .map(a => UartPartOverride(withPerf, a.substring(5)))
      .getOrElse(withPerf)
    val withMCache = args.find(_.toLowerCase.startsWith("mcache="))
      .map(a => MCacheOverride(withUart, a.substring(7)))
      .getOrElse(withUart)
    val withL2 = args.find(_.toLowerCase.startsWith("l2sets="))
      .map(a => L2SetsOverride(withMCache, a.substring(7)))
      .getOrElse(withMCache)
    val withBc = args.find(_.toLowerCase.startsWith("bc="))
      .map(a => BytecodesOverride(withL2, a.substring(3)))
      .getOrElse(withL2)
    val withMethodMax = args.find(_.toLowerCase.startsWith("methodmax="))
      .map(a => MethodMaxOverride(withBc, a.substring(10)))
      .getOrElse(withBc)
    val withBaud = args.find(_.toLowerCase.startsWith("baud="))
      .map(a => BaudOverride(withMethodMax, a.substring(5).toInt))
      .getOrElse(withMethodMax)
    args.find(_.toLowerCase.startsWith("stack="))
      .map(a => StackOverride(withBaud, a.substring(6)))
      .getOrElse(withBaud)
  }

  private def resolveBase(name: String, presets: PresetFiles): JopConfig = name match {
    case "wukongAuMatch"       => JopConfig.wukongAuMatch
    case "ep4cgx150Serial"     => JopConfig.ep4cgx150Serial
    case "ep4cgx150Bram"       => JopConfig.ep4cgx150Bram
    case "ep4cgx150BramGc"     => JopConfig.ep4cgx150BramGc
    case "ep4cgx150BramSerial" => JopConfig.ep4cgx150BramSerial
    case "ep4cgx150HwMath"     => JopConfig.ep4cgx150HwMath
    case "ep4cgx150McFallback" => JopConfig.ep4cgx150McFallback
    case "ep4cgx150DbFull"  => JopConfig.ep4cgx150DbFull
    case "ep4cgx150DbV5Eth" => JopConfig.ep4cgx150DbV5Eth
    case "ep4cgx150DbV5Mii" => JopConfig.ep4cgx150DbV5Mii
    case "ep4cgx150DbVgaDma" => JopConfig.ep4cgx150DbVgaDma
    case "ep4cgx150HwFloat"    => JopConfig.ep4cgx150HwFloat
    // A preset's arguments are named switches (status item 220, step 3.2.1;
    // PresetSwitches): each preset here is its one configuration, and
    // `cores=`, `mhz=`, `mig=`, `mshrs=`, `mem=` and `cmpsync` vary it.
    // ep4cgx150Smp: mhz= drives the generated PLL -- see the note on
    // JopConfig.ep4cgx150Smp; 4 cores needs 65, 1-2 run at 80.
    // ep4cgx150BramSmp -- the sim/hardware bridge, see the note on
    // JopConfig.ep4cgx150BramSmp -- at 60 MHz, its base's clock.
    case "ep4cgx150BramSmp" => JopConfig.ep4cgx150BramSmp(4, 60)
    case "ep4cgx150NoCache" => JopConfig.ep4cgx150NoCache
    case "ep4cgx150Smp" => JopConfig.ep4cgx150Smp(2, 80)
    case "cyc5000Serial"    => JopConfig.cyc5000Serial
    case "cyc5000Smp" => JopConfig.cyc5000Smp(2)
    case "auSerial"         => JopConfig.auSerial
    // wukongSdram is a data file, presets/wukongSdram.toml (status item 220,
    // step 3.2.3); JopConfig.wukongSdram stays the base its SMP and SDR
    // variants are built from, and PresetFilesTest holds the two equal.
    case "wukongSdrAllCu"   => JopConfig.wukongSdrAllCu
    case "wukongDdr3"       => JopConfig.wukongDdr3
    case "wukongDdr3AllCu"  => JopConfig.wukongDdr3AllCu
    case "wukongBram"       => JopConfig.wukongBram
    case "wukongFull"       => JopConfig.wukongFull
    case "wukongSdrFull"    => JopConfig.wukongSdrFull
    case "wukongFullSmp"    => JopConfig.wukongFullSmp(2)
    case "wukongSmp"        => JopConfig.wukongSmp(2)
    case "wukongSdrSmp"     => JopConfig.wukongSdrSmp(4, 100)
    // wukongSdrSmpSim -- the SMP + stack-cache simulation vehicle. Not a
    // board target: its only difference is a heap small enough for a minor GC
    // to happen inside a sane cycle cap (mem= sets it). `make -C java
    // JOP_PRESET="wukongSdrSmpSim cores=2"` links the image against its
    // Const.java.
    case "wukongSdrSmpSim"  => JopConfig.wukongSdrSmpSim(2, 256 * 1024)
    // mig= names a MigProfile, not a frequency: the clock is one of a few
    // measured points, and clkFreq is derived from whichever is picked.
    case "wukongDdr3Smp"    => JopConfig.wukongDdr3Smp(4, MigProfile.Ddr3_400)
    // e.g. "wukongDdr3SmpMshr cores=4 mshrs=4"
    case "wukongDdr3SmpMshr" => JopConfig.wukongDdr3SmpMshr(4, 4, MigProfile.Ddr3_400)
    case "wukongSmpMinimal" => JopConfig.wukongSmpMinimal(2)
    case "wukongNoDcu"      => JopConfig.wukongNoDcu
    case "wukongDdr3DspMul" => JopConfig.wukongDdr3DspMul
    case "wukongDdr3Fcu"    => JopConfig.wukongDdr3Fcu
    case "wukongDdr3Lcu"    => JopConfig.wukongDdr3Lcu
    case "ae115fbDdr2" => JopConfig.ae115fbDdr2
    case "ae115fbDdr2Eth" => JopConfig.ae115fbDdr2Eth
    case "ae115fbDdr2Smp"   => JopConfig.ae115fbDdr2Smp(2)
    // e.g. "ae115fbDdr2SmpMshr cores=8 mshrs=4"
    case "ae115fbDdr2SmpMshr" => JopConfig.ae115fbDdr2SmpMshr(2, 4)
    case "xc7a100tDbSerial" => JopConfig.xc7a100tDbSerial
    case "xc7a100tDbFull"   => JopConfig.xc7a100tDbFull
    case "xc7a100tDbEth"    => JopConfig.xc7a100tDbEth
    case "xc7a100tDbMii"    => JopConfig.xc7a100tDbMii
    case "xc7a100tDbSmp"    => JopConfig.xc7a100tDbSmp(2)
    // These defaults must match sdrClkMhz in JopConfig AND CLKOUT1/CLKOUT2 in
    // create_sdram_clk_wiz_1.tcl. Nothing cross-checks the three, and a
    // mismatch is silent: the IP generates one frequency while the design is
    // constrained for another.
    // wukongDualIndependent: mhz= is the SDR half's clock, mig= the DDR3
    // half's profile. The DDR3 half's clock is DERIVED from the profile and
    // must match the installed mig.prj, or elaboration refuses -- this preset
    // was unbuildable against a Ddr3_366 mig.prj until the profile became
    // selectable.
    case "wukongDualIndependent" => JopConfig.wukongDualIndependentSmp(sdrClkMhz = 100, mig = MigProfile.Ddr3_400)
    case "wukongDualSmp"    => JopConfig.wukongDualIndependentSmp(2, sdrClkMhz = 100)
    case "minimum"          => JopConfig.minimum
    case "max1000Sdram"     => JopConfig.max1000Sdram
    case "colorlightI5Bram" => JopConfig.colorlightI5Bram
    case "colorlightI5Sdram" => JopConfig.colorlightI5Sdram
    // colorlightDbI9PlusSdram at 50 MHz, the hardware-verified clock
    case "colorlightDbI9PlusSdram" => JopConfig.colorlightDbI9PlusSdram(50)
    case "colorlightDbI9PlusEth" => JopConfig.colorlightDbI9PlusEth
    case "colorlightDbI9PlusEth1000" => JopConfig.colorlightDbI9PlusEth1000
    case "colorlightDbI5Sdram" => JopConfig.colorlightDbI5Sdram
    case "colorlightDbI5Eth" => JopConfig.colorlightDbI5Eth
    case other =>
      throw new RuntimeException(s"Unknown preset: '$other'. Data files (${presets.dir}): " +
        s"${presets.names.mkString(", ")}. In Scala: " +
        "ep4cgx150Serial, ep4cgx150Bram, ep4cgx150BramGc, ep4cgx150BramSerial, " +
        "ep4cgx150HwMath, ep4cgx150HwFloat, ep4cgx150Smp, ep4cgx150McFallback, " +
        "ep4cgx150DbFull, ep4cgx150DbVgaDma, " +
        "cyc5000Serial, auSerial, wukongDdr3, wukongBram, " +
        "wukongFull, wukongSdrFull, wukongFullSmp, wukongSmp, " +
        "wukongDualIndependent, wukongDualSmp, " +
        "xc7a100tDbSerial, xc7a100tDbFull, xc7a100tDbSmp, ae115fbDdr2, ae115fbDdr2Eth, " +
        "colorlightI5Bram, colorlightI5Sdram, colorlightDbI9PlusSdram, colorlightDbI9PlusEth, " +
        "colorlightDbI9PlusEth1000, " +
        "colorlightDbI5Sdram, colorlightDbI5Eth, " +
        "minimum, max1000Sdram")
  }

  /** Build a human-readable configuration summary for a resolved JopConfig. */
  /** The boot mode whose microcode `config`'s image carries: every system's,
    * which must agree -- the top hands both clusters of a two-system design
    * one ROM and one RAM image. Read through `config.system` until
    * 2026-11-02, which refuses a two-system design: `make dual-generate`
    * failed from 2026-08-26 until then. */
  def bootModeOf(config: JopConfig): BootMode = config.systems.map(_.bootMode).distinct match {
    case Seq(mode) => mode
    case modes => throw new IllegalArgumentException(
      s"the systems boot from ${modes.mkString(" and ")}, but one microcode image serves them all")
  }

  def configSummary(presetName: String, jopConfig: JopConfig): String = {
    val sb = new StringBuilder
    def line(s: String): Unit = { sb.append(s); sb.append('\n') }
    line("=== JOP Build Configuration ===")
    line(f"  Preset:        $presetName")
    line(f"  Entity:        ${jopConfig.entityName}")
    line(f"  Board:         ${jopConfig.assembly.fpgaBoard.name}")
    line(f"  FPGA:          ${jopConfig.fpga.name}")
    val systems = jopConfig.resolvedSystems
    if (systems.length > 1)
      line(f"  Topology:      ${systems.length} independent systems")
    systems.foreach { sys =>
      val p = if (systems.length > 1) s"  [${sys.name}] " else "  "
      val mhz = (sys.clkFreq.toBigDecimal / 1000000).bigDecimal.stripTrailingZeros.toPlainString
      line(f"${p}Cores:       ${sys.cpuCnt}")
      line(f"${p}Clock:       $mhz MHz")
      line(f"${p}Memory:      ${sys.memory}")
      line(f"${p}Boot mode:   ${sys.bootMode}")
      // WHICH MICROCODE IS BUILT IN (status item 124). On Altera it is the .mif
      // the LPM path names -- AlteraLpm discards the .dat contents -- so that
      // path is recorded here, beside the variant it must name.
      line(f"${p}Microcode:   ${sys.bootMode.dirName} (${MicrocodePaths.dir(sys.bootMode)})")
      sys.coreConfig.resolvedMemoryStyle match {
        case lpm: MemoryStyle.AlteraLpm =>
          line(f"${p}MIF:         ${lpm.mifBasePath}/rom.mif, ram.mif " +
            "(LPM_FILE: the bitstream's microcode; the .dat files are not read)")
        case _ =>
      }
      // What the clock IP must make on its Ethernet output: check_clk_ip.py
      // reads this line and refuses an IP that does not.
      if (sys.ethRgmii1000)
        line(f"${p}Eth clock:   ${jop.io.Rgmii1000.TxClockMhz} MHz")
      else if (sys.ethRgmii)
        line(f"${p}Eth clock:   ${jop.io.Rgmii100.TxClockMhz} MHz")
      val devs = sys.effectiveDevices
      devs.values.find(_.deviceType == DeviceType.Uart).foreach { u =>
        val baud = jop.config.ConsoleRate.of(u)
        line(f"${p}UART baud:   $baud")
        // Which physical connector the console comes out of, DERIVED from the
        // device part and the board's connector map -- not restated. A build
        // whose summary names the wrong wire reads as a dead board, which cost
        // an hour on 2026-08-23.
        u.devicePart.foreach { part =>
          val pins = jopConfig.assembly.pinMapping(part)
          val detail = if (pins.isEmpty) "" else
            pins.toSeq.sortBy(_._1).map { case (sig, pin) => s"$sig=$pin" }.mkString(" ", ", ", "")
          line(f"${p}Console:     $part$detail")
        }
      }
      val bc = sys.coreConfig.bytecodes
      if (bc.nonEmpty)
        line(f"${p}HW bytecodes: ${bc.toSeq.sortBy(_._1).map { case (k, v) => s"$k=$v" }.mkString(", ")}")
      if (sys.coreConfig.useDspMul) line(f"${p}DSP multiply: yes")
      // AS BUILT (item 130): the preset's own flag is false on every board
      // that has one, so this line was missing from all 22 builds that do.
      if (jopConfig.builtCoreConfig(sys, sys.coreConfig).useStackCache) line(f"${p}Stack cache: on")
      val devList = devs.toSeq.sortBy(_._1).map { case (n, d) =>
        n + d.devicePart.map(pt => s" ($pt)").getOrElse("")
      }
      if (devList.nonEmpty) line(f"${p}Devices:     ${devList.mkString(", ")}")
    }
    line(f"  Generated:     ${java.time.LocalDateTime.now().withNano(0)}")
    sb.toString
  }

  /** Generate Verilog from a JopConfig */
  def generate(
    jopConfig: JopConfig,
    jopFilePath: Option[String] = None,
    presetName: String = "(custom)",
    /** The invocation's arguments, so generated artefacts land in a directory
      * keyed by the CONFIGURATION rather than by anything that collapses core
      * counts or overrides. See BuildLayout. */
    buildArgs: Seq[String] = Seq.empty
  ): Unit = {
    val sys = jopConfig.resolvedSystems.head
    val isBram = jopConfig.builtMemType(sys) == MemoryType.BRAM
    val bramSize = sys.coreConfig.memConfig.mainMemSize.toInt

    val romData = JopFileLoader.loadMicrocodeRom(sys.romPath)
    val ramData = JopFileLoader.loadStackRam(sys.ramPath)

    // BRAM with pre-initialized memory (not serial boot — serial fills at runtime)
    val embeddedImage =
      if (embedsImage(jopConfig)) Some(jopFilePath.getOrElse(jop.utils.SimApp.jop("Smallest", "HelloWorld")))
      else None
    val mainMemInit = embeddedImage.map { path =>
      val data = JopFileLoader.jopFileToMemoryInit(path, bramSize / 4)
      println(s"  BRAM init: $path (${data.length} words, ${bramSize / 1024}KB)")
      data
    }

    val cfgArgs = buildArgs.filterNot(_.equalsIgnoreCase("buildtree"))

    // One microcode image serves every system (romData/ramData above are the
    // first system's), so their boot modes must agree. main checked this only
    // through the MifPathOverride it used to apply; every caller checks it now.
    bootModeOf(jopConfig)

    // THE LPM MICROCODE PATH RESOLVES FROM THIS CONFIGURATION'S PROJECT.
    // Resolution derived it from the boot mode at the depth every project
    // shares (MicrocodePaths.mifDirFromQuartus); this holds that depth to the
    // real directory, so a layout change that breaks the premise fails here
    // and not as Error (127001) -- or worse, as another checkout's .mif found
    // through a search path (status item 124).
    val prjDir = jop.generate.BuildLayout.default.quartusDir(presetName, cfgArgs)
    for (s <- jopConfig.resolvedSystems; cc <- s.coreConfig +: s.perCoreConfigs.toSeq.flatten)
      cc.resolvedMemoryStyle match {
        case lpm: MemoryStyle.AlteraLpm =>
          val want = jop.generate.BuildLayout.default.relativeTo(prjDir, MicrocodePaths.dir(s.bootMode))
          require(lpm.mifBasePath == want,
            s"[${s.name}] LPM microcode path ${lpm.mifBasePath} does not resolve from $prjDir; want $want")
        case _ =>
      }

    // The summary names the variant and, on Altera, the .mif (configSummary).
    // The .dat paths below are what a Generic memory is initialised from; an
    // LPM one discards them.
    val summary = configSummary(presetName, jopConfig)
    val romRamLines =
      f"  ROM:           ${sys.romPath} (${romData.length} entries)%n" +
      f"  RAM:           ${sys.ramPath} (${ramData.length} entries)%n"

    // THE BAUD, checked rather than assumed: a rate the clock cannot make
    // produces "FPGA not responding (no ready signal)", which reads as a dead
    // build. The PLL is the design's own (designPllLines below).
    val pllLines = if (jopConfig.assembly.fpgaBoard.name == "qmtech-ep4cgx150") {
      val mhz  = (sys.clkFreq.toBigDecimal / 1000000).toInt
      val baud = sys.effectiveDevices.values.find(_.deviceType == DeviceType.Uart)
        .map(jop.config.ConsoleRate.of).getOrElse(jop.config.ConsoleRate.Default)
      // The rate the hardware actually transmits, from the generator the RTL
      // uses (UartBaudTick: fractional, so most rates are exact).
      val eff  = jop.io.UartBaudTick.actualRate(sys.clkFreq, baud, 5)
        .setScale(0, BigDecimal.RoundingMode.HALF_UP).toInt
      val baudLine =
        if (eff == baud) f"  Baud check:  $baud exact at $mhz MHz%n"
        else
          f"  *** BAUD WARNING: $baud is NOT achievable at $mhz MHz -- the board will%n" +
          f"  *** transmit at $eff. The baud generator is FRACTIONAL (UartBaudTick),%n" +
          f"  *** so most rates are reachable from any clock; this one is not.%n" +
          f"  *** Download with: python3 fpga/scripts/download.py -e <app>.jop <tty> $eff%n"
      baudLine
    } else if (jopConfig.assembly.fpgaBoard.name.contains("wukong") && sys.memory == "ddr3") {
      // Emit the MIG inputs for the preset's profile, then verify the chain
      // against the MIG IP the board has. The emit covers "someone forgot which
      // numbers go together"; the check covers "the board's MIG IP was made
      // for another profile, and make ddr3-create-ip has not been re-run".
      val dir = "fpga/qmtech-xc7a100t-wukong"
      val emitted = jopConfig.migProfile
        .map(p => f"  ${jop.generate.MigPrjGenerator.emit(dir, p)}%n").getOrElse("")
      val migIn = sys.plls.flatMap(_.outputs).find(_.role == PllRole.MigSys).map(_.mhz)
      emitted + f"  ${jop.config.MigClockCheck.check(dir, sys.clkFreq.toLong, migIn)}%n"
    } else ""

    // A PLL the DESIGN defines, where its family's builder only writes text
    // (ALTPLL): written into this configuration's ip/ with the Verilog, as
    // DramPllGen's was, so the project that lists it never names a stale one
    // (status item 173).
    val designPllLines = {
      val ipDir = jop.generate.BuildLayout.default.ipDir(presetName,
        buildArgs.filterNot(_.equalsIgnoreCase("buildtree")))
      jop.generate.DesignPlls.withVerilog(jopConfig).zip(jop.generate.DesignPlls.emit(jopConfig, ipDir))
        .map { case ((d, _), path) =>
          f"  PLL:         ${d.module}: " +
            d.spec(jopConfig.assembly).outputs.map(_.describe).mkString(", ") + f" -> $path%n"
        }.mkString
    }

    print(summary)
    print(romRamLines)
    print(pllLines)
    print(designPllLines)

    // WHERE THE VERILOG GOES: always beside the rest of this configuration's
    // artefacts, under build/<config>/rtl.
    //
    // This was opt-in via a `buildtree` argument, defaulting to the source tree
    // at `spinalhdl/generated`, while ten boards were converted one at a time.
    // The conversion finished; the default did not follow, and the justifying
    // comment ("51 Makefiles and TCL scripts across ten boards read the legacy
    // path") outlived the fact -- by the time it was removed, five auxiliary
    // scripts did, and every board's main flow had been converted for weeks.
    // Keeping the legacy branch as the DEFAULT meant anything not explicitly
    // converted silently wrote generated RTL back into the source tree.
    //
    // `buildtree` IS STILL ACCEPTED AND STILL FILTERED. Four board Makefiles
    // pass it, and it must keep being stripped from the configuration name: it
    // says WHERE to write, not WHAT to build, so leaving it in would give the
    // same design two directories depending on how it was invoked. (cfgArgs,
    // above, is buildArgs without it.)
    val rtlDir = jop.generate.BuildLayout.default.rtlDir(presetName, cfgArgs)
    println(s"  RTL output:  $rtlDir")
    val spinalConfig = JopSpinalConfig(jopConfig, rtlDir)

    spinalConfig.generate(InOutWrapper(JopTop(
      config = jopConfig,
      romInit = romData,
      ramInit = ramData,
      mainMemInit = mainMemInit,
      mainMemSize = if (isBram) bramSize else 64 * 1024
    )))

    // The summary follows the Verilog. It is not decoration: the Vivado and
    // Quartus fit reports PREPEND it, so a summary left behind in the legacy
    // directory does not fail anything -- it just silently drops the
    // configuration header off every fit report for a converted board.
    val summaryPath = s"$rtlDir/${jopConfig.entityName}.summary.txt"
    val pw = new java.io.PrintWriter(summaryPath)
    try { pw.print(summary); pw.print(romRamLines); pw.print(pllLines) } finally pw.close()

    // WHICH PROGRAM THE BITSTREAM CONTAINS, for the board flows (fpga/app.mk):
    // the image read above, or none. Make reads this instead of deciding, so
    // a serial-boot design's RTL does not depend on a .jop it never holds and
    // an embedded one depends on the one it does (status item 102).
    val imagePath = s"$rtlDir/embedded-image.mk"
    val iw = new java.io.PrintWriter(imagePath)
    try iw.print(embeddedImageMk(embeddedImage)) finally iw.close()

    println(s"Generated: $rtlDir/${jopConfig.entityName}.v")
    println(s"Summary:   $summaryPath")
    println(s"Image:     ${embeddedImage.getOrElse("none -- downloaded at run time")} ($imagePath)")
  }

  /** Whether the bitstream CONTAINS the program: main memory is BRAM preloaded
    * at elaboration. A serial-boot design fills it at run time instead.
    *
    * The boot mode decides, not BRAM: ep4cgx150Bram preloads and
    * ep4cgx150BramSerial downloads, and ep4cgx150BramGc preloads because it
    * inherits ep4cgx150Bram's boot mode. The RTL (`generate`) and the record
    * the board flows read (`embeddedImageMk`) both ask this, so they cannot
    * disagree (status item 102). */
  def embedsImage(jopConfig: JopConfig): Boolean = {
    val sys = jopConfig.resolvedSystems.head
    jopConfig.builtMemType(sys) == MemoryType.BRAM && sys.bootMode != BootMode.Serial
  }

  /** The program image a preset embeds, from the repository root: in the
    * configuration's own Java tree, where `make -C java all BUILDTREE=1` puts
    * it and console.mk downloads from. `java all` builds every app below in
    * one pass. */
  def appImage(preset: String, cfgArgs: Seq[String]): String = {
    val appRel = preset match {
      case "ep4cgx150BramGc" => "apps/Small/HelloWorld.jop"
      case _                 => "apps/Smallest/HelloWorld.jop"
    }
    s"${jop.generate.BuildLayout.default.javaDir(preset, cfgArgs)}/$appRel"
  }

  /** rtl/embedded-image.mk: one make assignment naming the image this design's
    * bitstream contains, or nothing. Deterministic -- no date -- so the guard's
    * fixtures can be held to it byte for byte (EmbeddedImageTest). */
  def embeddedImageMk(image: Option[String]): String =
    "# SPDX-License-Identifier: GPL-3.0-or-later\n" +
    "# Written by jop.system.JopTopVerilog beside the RTL, and read by fpga/app.mk:\n" +
    "# the program image this design's bitstream CONTAINS, from the repository\n" +
    "# root. Empty: it contains none -- its program is downloaded at run time -- so\n" +
    "# no .jop is an input of its RTL (status item 102).\n" +
    s"JOP_EMBEDDED_IMAGE :=${image.fold("")(" " + _)}\n"

  def main(args: Array[String]): Unit = {
    val preset = args.headOption.getOrElse(
      sys.error(
        "no preset given. Pass the preset name as the first argument.\n" +
        "There is deliberately no default: this main writes the RTL AND the build\n" +
        "summary, and a default silently produces a complete, correct-looking\n" +
        "ep4cgx150Serial build for whatever was actually asked for."))
    // `perf` anywhere in the arguments turns on the IO_PERFCNT memory-stall
    // counters. A measurement build, not a production one -- see
    // PerfCountersOverride for why it is a switch and not four preset variants.
    val config = resolvePreset(preset, args)
    if (args.exists(_.equalsIgnoreCase("perf")))
      println("  PERF COUNTERS: enabled (IO_PERFCNT) — measurement build")
    args.find(_.toLowerCase.startsWith("uart="))
      .foreach(a => println(s"  UART part: ${a.substring(5)}"))
    // THE EMBEDDED PROGRAM, resolved from the CONFIG's java tree rather than
    // from the source tree. A BRAM design that does not serial-boot has its
    // .jop baked into the bitstream, and this path used to be the legacy
    // in-tree `java/apps/...` -- the last build product still read out of the
    // source tree. Nothing in any board flow produced it, so `ep4cgx150Bram`
    // and `wukongBram` could not be built from a clean clone at all; they only
    // worked because someone had once run `make -C java all` without
    // BUILDTREE. Found 2026-08-29 by cold-cloning.
    //
    // Under `buildtree` this now reads build/<config>/java/apps/..., which is
    // where `make -C java all BUILDTREE=1` puts it and where console.mk
    // already looks for the download image. The legacy path is kept for a
    // legacy invocation so the unconverted flows are unaffected. Which app,
    // and where: appImage.
    // THE MICROCODE VARIANT is not chosen here. This applied a
    // MifPathOverride for the boot mode -- the fix for `ep4cgx150BramGc`, which
    // boots from preloaded BRAM and was handed the SERIAL microcode, so it sat
    // in the download handshake emitting its sync byte forever ("180 bytes of
    // garbage"). It was the only caller of `generate` that did; the sweeps
    // built the class default. Resolution now derives the path from the boot
    // mode for every caller (MemoryStyle.of, status item 124).
    val bArgs    = args.toSeq.drop(1)
    // THE EMBEDDED IMAGE COMES FROM THE BUILD TREE, ALWAYS.
    //
    // This kept an `else Some(s"java/$appRel")` arm -- the source path, which
    // nothing produces since item 60. A BRAM preset generated without the
    // `buildtree` argument therefore baked in whatever stale .jop happened to
    // be lying in the source tree, or failed on a clean clone. It is the same
    // legacy branch removed everywhere else, and it survived the sweep because
    // the path is INTERPOLATED: check-no-intree-jop-path.sh matches whole
    // quoted literals like "java/apps/X/Y.jop" and cannot see s"java/$appRel" (now in appImage).
    // The guard now also rejects a string STARTING java/apps, interpolated or
    // not.
    val jopFile = Some(appImage(preset, bArgs.filterNot(_.equalsIgnoreCase("buildtree"))))
    generate(config, jopFilePath = jopFile, presetName = preset, buildArgs = bArgs)
  }
}
