// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import jop.config._
import hw._

import spinal.core._
import spinal.lib._
import spinal.lib.io.TriState
import spinal.lib.memory.sdram.SdramLayout
import spinal.lib.memory.sdram.sdr._
import hw.memory.SdramDeviceInfo
import jop.ddr3.MigBlackBox
import jop.system.pll.{Pll, PllResult}
import jop.system.memory.MemoryControllerFactory
import jop.io.{DeviceClockDomains, DeviceTypes, TopWiringContext}
import hw.binding.{PortRequest, Request}

/**
 * Unified JOP FPGA Top-Level — replaces all 7 board-specific top files.
 *
 * Composition with config-driven factories:
 *   PLL factory       -> PllResult (board-specific BlackBox)
 *   ResetGenerator    -> mainClockDomain
 *   JopCluster        -> N cores with arbiter + CmpSync
 *   MemCtrlFactory    -> SDR/DDR3 controller
 *   HangDetector      -> diagnostic UART mux (non-BRAM)
 *
 * Supports multi-system configurations (e.g., DDR3 + SDR on Wukong) where
 * each system gets its own PLL, clock domain, cluster, and memory controller.
 *
 * Entity name is set from JopConfig.entityName for backward compatibility
 * with existing Quartus/Vivado projects and Makefiles.
 *
 * @param config    Top-level JOP configuration
 * @param romInit   Microcode ROM initialization data
 * @param ramInit   Stack RAM initialization data
 */
case class JopTop(
  config: JopConfig,
  romInit: Seq[BigInt],
  ramInit: Seq[BigInt],
  mainMemInit: Option[Seq[BigInt]] = None,
  mainMemSize: Int = 64 * 1024,
  simulation: Boolean = false
) extends Component {

  private val isMultiSystem = config.systems.length > 1
  private val board = config.assembly.fpgaBoard
  private val manufacturer = config.fpgaFamily.manufacturer
  // From the assembly, not the FPGA board: on a module + base board the LEDs
  // are the base board's (SystemAssembly.ledBoard).
  private val ledCount = config.assembly.ledCount
  private val activeHigh = config.assembly.ledActiveHigh

  // Single-system fields (null/false when isMultiSystem)
  private val sys: JopSystem = if (!isMultiSystem) config.system else null
  private val memDevice = if (!isMultiSystem) config.resolveMemory(sys) else None
  private val memType = if (!isMultiSystem) config.builtMemType(sys) else null
  private val isSdr = !isMultiSystem && memType == MemoryType.SDRAM_SDR
  private val isDdr3 = !isMultiSystem && memType == MemoryType.SDRAM_DDR3
  private val isDdr2 = !isMultiSystem && memType == MemoryType.SDRAM_DDR2
  private val isBram = !isMultiSystem && memType == MemoryType.BRAM

  /** Runtime reset exists on the SDR/BRAM path and, since 2026-08-18, on DDR3.
    * DDR2 followed on the same day. A multi-system config has `sys == null`
    * and builds its resets per system, so it is still excluded. */
  private val hasRuntimeReset =
    !isMultiSystem && sys != null

  /** SDR/BRAM recycles the whole reset generator; DDR3 resets the core, cache
    * and MIG adapter but deliberately NOT the MIG, so calibration survives. */
  private val hasSimpleRuntimeReset = hasRuntimeReset && !isDdr3 && !isDdr2

  /** Board maps a SWITCH pin named "reset" -- only then does a reset_n port
    * exist. Adding it unconditionally would give every board a new top-level
    * input, and since the .qsf/.lpf files are hand-maintained that means an
    * unassigned pin on each of them.
    *
    * Excludes Xilinx: those tops ALREADY carry a `resetn` port (SpinalHDL's
    * default clock-domain reset), it is what XdcGenerator constrains the button
    * to, and it reaches the core by unlocking the clock wizard. A second port
    * would be a dangling input competing for the same pin. */
  private val resetButton: Option[jop.config.ResetInput] =
    if (manufacturer == Manufacturer.Xilinx) None else config.resetInput
  private val hasResetButton = hasSimpleRuntimeReset && resetButton.isDefined

  // Multi-system: presence of any SDR/DDR3 system (for IO ports)
  private val anySdr = if (isMultiSystem)
    config.systems.exists(s => config.resolveMemory(s).exists(_.memType == MemoryType.SDRAM_SDR))
  else isSdr
  private val anyDdr3 = if (isMultiSystem)
    config.systems.exists(s => config.resolveMemory(s).exists(_.memType == MemoryType.SDRAM_DDR3))
  else isDdr3
  private val anyDdr2 = if (isMultiSystem)
    config.systems.exists(s => config.resolveMemory(s).exists(_.memType == MemoryType.SDRAM_DDR2))
  else isDdr2

  // Backward-compatible entity name
  setDefinitionName(config.entityName)

  // ========================================================================
  // I/O Bundle (conditional ports based on board and memory type)
  // ========================================================================

  /** System `s`'s UART ports (JopPorts.uart). JopTop always receives -- the
    * serial boot and the console read ser_rxd -- so a UART that only
    * transmits is refused, not built without its receive port. */
  private def uartRequests(s: Int): Seq[PortRequest] = {
    val params = config.systems(s).devices.values.find(_.deviceType == DeviceType.Uart)
      .map(_.params).getOrElse(Map.empty[String, Any])
    require(!JopPorts.txOnly(params), s"${config.systems(s).name}: JopTop's UART receives -- the serial " +
      "boot and the console read ser_rxd -- so it cannot be txOnly, which is for the exercisers' tops")
    JopPorts.uart(params, s)
  }

  val io = new Bundle {
    // Clock input (Altera: explicit port; Xilinx: uses default clock domain; Sim: none)
    val clk_in = (!simulation && manufacturer.explicitClockPort) generate
      Request.makeBool(JopPorts.clock(config.inputClock, config.clockPort))

    // UART (primary — system 0): the ports JopPorts.uart asks of the board,
    // made here so the module keeps its port order. The constraints bind the
    // same requests (PinResolver.devicePins; status item 216, step 3).
    private val uart0 = Request.make(uartRequests(0))
    val ser_txd = uart0("TXD")
    val ser_rxd = uart0("RXD")

    // UART (secondary — system 1, multi-system only)
    private val uart1 = isMultiSystem generate Request.make(uartRequests(1))
    val ser_txd_1 = isMultiSystem generate uart1("TXD")
    val ser_rxd_1 = isMultiSystem generate uart1("RXD")

    // The debugger's own line (`debug=<part>`), beside the console's.
    private val debugger = config.debugLine.map { case (_, requests) => Request.make(requests) }
    val dbg_txd = debugger.map(_.apply(config.debugLine.get._2.head.signals.head))
    val dbg_rxd = debugger.map(_.apply(config.debugLine.get._2.last.signals.head))

    /** Active-low reset button. Present only on boards that map a SWITCH
      * "reset" pin -- see hasResetButton. */
    val reset_n = hasResetButton generate Request.make(Seq(JopPorts.reset(resetButton.get)))("reset")

    // LEDs: the `led` bus JopPorts.leds asks of the board's LEDs.
    val led = Request.makeBits(JopPorts.leds(ledCount))

    // SDR SDRAM (conditional): the memory clock, and spinal.lib's
    // SdramInterface named by the requests the constraints bind
    // (JopPorts.sdram; status item 216, step 3).
    val sdram_clk = anySdr generate Request.make(Seq(JopPorts.sdramClock))("CLK")
    val sdram = anySdr generate Request.adopt(master(SdramInterface(sdrLayoutForIo)), JopPorts.sdram(sdrLayoutForIo))

    // DDR3 (conditional — Au V2 has CS pin, Wukong does not)
    val ddr3HasCs = anyDdr3 && board.ddr3HasCs
    // DDR2 SODIMM (A-E115FB). mem_ba is 3 bits at the top level to match the
    // board's pin script even though this IP drives only 2 (2 banks x 2 ranks
    // via mem_cs_n covers 1 GB) — same as the vendor reference design.
    val mem_odt   = anyDdr2 generate (out Bits(2 bits))
    val mem_cs_n  = anyDdr2 generate (out Bits(2 bits))
    val mem_cke   = anyDdr2 generate (out Bits(2 bits))
    val mem_addr  = anyDdr2 generate (out Bits(14 bits))
    val mem_ba    = anyDdr2 generate (out Bits(3 bits))
    val mem_ras_n = anyDdr2 generate (out Bool())
    val mem_cas_n = anyDdr2 generate (out Bool())
    val mem_we_n  = anyDdr2 generate (out Bool())
    val mem_dm    = anyDdr2 generate (out Bits(8 bits))
    val mem_clk   = anyDdr2 generate inout(Analog(Bits(2 bits)))
    val mem_clk_n = anyDdr2 generate inout(Analog(Bits(2 bits)))
    val mem_dq    = anyDdr2 generate inout(Analog(Bits(64 bits)))
    val mem_dqs   = anyDdr2 generate inout(Analog(Bits(8 bits)))

    val ddr3_dq      = anyDdr3 generate inout(Analog(Bits(16 bits)))
    val ddr3_dqs_n   = anyDdr3 generate inout(Analog(Bits(2 bits)))
    val ddr3_dqs_p   = anyDdr3 generate inout(Analog(Bits(2 bits)))
    val ddr3_addr    = anyDdr3 generate (out Bits(14 bits))
    val ddr3_ba      = anyDdr3 generate (out Bits(3 bits))
    val ddr3_ras_n   = anyDdr3 generate (out Bool())
    val ddr3_cas_n   = anyDdr3 generate (out Bool())
    val ddr3_we_n    = anyDdr3 generate (out Bool())
    val ddr3_reset_n = anyDdr3 generate (out Bool())
    val ddr3_ck_p    = anyDdr3 generate (out Bits(1 bits))
    val ddr3_ck_n    = anyDdr3 generate (out Bits(1 bits))
    val ddr3_cke     = anyDdr3 generate (out Bits(1 bits))
    val ddr3_cs_n    = ddr3HasCs generate (out Bits(1 bits))
    val ddr3_dm      = anyDdr3 generate (out Bits(2 bits))
    val ddr3_odt     = anyDdr3 generate (out Bits(1 bits))

    // Per-core UART TX (optional, for SMP debug — single-system only)
    val jp1_txd = (!isMultiSystem && sys != null && sys.hasPerCoreUart) generate (out Bits(sys.cpuCnt bits))
    val jp1_wd  = (!isMultiSystem && sys != null && sys.hasPerCoreUart) generate (out Bits(sys.cpuCnt bits))

  }

  noIoPrefix()

  // Device IO ports: each wired device's requests (DeviceTypes.portRequests), made
  // in request order -- the ports the constraints bind (PinResolver.devicePins;
  // status item 216, step 3). A device type names its wiring and its requests
  // itself (status item 220, step 3.1) -- no JopTop changes, and none to any
  // table in jop.*.
  // By device, each port under its type's name for it: a wiring names the same
  // ports whichever of its type's devices it wires (step 3.8).
  private val devicePorts: Seq[(String, Seq[(String, String, Data)])] = {
    // Iterate all systems' devices for multi-system support
    val allDevices = if (isMultiSystem) {
      config.resolvedSystems.flatMap(_.effectiveDevices)
    } else {
      sys.effectiveDevices.toSeq
    }
    val wired = allDevices.filter(_._2.deviceType.topWiring.exists(_.hasPorts))
    for ((name, ports) <- DeviceTypes.portRequests(wired, config.fpgaFamily.manufacturer)) yield {
      require(ports.nonEmpty, s"$name: a device JopTop wires must request its ports (DeviceType.ports)")
      name -> ports.map(_._1).zip(Request.make(ports.map(_._2)).ordered).map { case (own, (port, signal)) => (own, port, signal) }
    }
  }
  // By the top's names, public for simulation access (e.g. dut.ioPinMap("vga_hs")).
  val ioPinMap: Map[String, Data] = devicePorts.flatMap(_._2).map { case (_, port, signal) => port -> signal }.toMap
  /** Refuses a device's port that came out under another name. SpinalHDL
    * renames a port whose name is taken, by a module's name even, letter case
    * aside, and says nothing; the pin's constraint then names no port, and the
    * tool places the port where it likes (status item 220, step 3.8). */
  private[system] def checkPortNames(): Unit = {
    val made = getOrdredNodeIo.map(_.getName()).toSet
    val lost = ioPinMap.keys.toSeq.sorted.filterNot(made)
    require(lost.isEmpty, s"${config.entityName}: SpinalHDL renamed port ${lost.mkString(", ")}, so its pin would not " +
      s"reach it; it has ${made.toSeq.sorted.filter(m => lost.exists(m.startsWith)).mkString(", ")}")
  }
  private def portsOf(device: String): Map[String, Data] =
    devicePorts.filter(_._1 == device).flatMap(_._2).map { case (own, _, signal) => own -> signal }.toMap

  // ========================================================================
  // SDR SDRAM Layout (needed for io bundle, resolved at class construction)
  // ========================================================================

  /** Find the SDR layout from either single-system or multi-system config */
  private def sdrLayoutForIo: SdramLayout = {
    val sdrDevice = if (isMultiSystem) {
      config.systems
        .flatMap(s => config.resolveMemory(s))
        .find(_.memType == MemoryType.SDRAM_SDR)
        .get
    } else {
      memDevice.get
    }
    SdramDeviceInfo.layoutFor(sdrDevice)
  }

  // ========================================================================
  // Device clock domains (accessible from tests, e.g. VGA sim)
  // Set in single-system path; null for multi-system.
  // ========================================================================

  var deviceClockDomains: DeviceClockDomains = null

  // ========================================================================
  // Single-system path
  // ========================================================================

  if (!isMultiSystem) {

    // ======================================================================
    // 1-6. Clock, PLL, Reset, MIG, Clock Domains (FPGA only — skipped in sim)
    // ======================================================================

    // Forward declarations for FPGA-only values (null in sim)
    var pllResult: PllResult = null
    var systemReset: Bool = null
    var ddr3Mig: MigBlackBox = null
    var ddr2Ctl: jop.ddr2.Ddr2BlackBox = null
    var sensor: Option[hw.periph.XadcReadings] = None

    val effectiveMainCd: ClockDomain = if (simulation) {
      ClockDomain.current
    } else {
      // 1. Board Clock Source
      val boardClk = if (manufacturer.explicitClockPort) io.clk_in else ClockDomain.current.readClockWire

      // 2. PLLs. Those the DESIGN defines are built by its FPGA family (status
      // item 173), merged by role: the system clock's, and the GMII transmit
      // clock's where it cannot share that VCO. A DDR2 design defines no system
      // PLL -- the ALTMEMPHY controller contains its own, takes the 25 MHz board
      // oscillator as its reference, and sources phy_clk for the whole system --
      // but may define its GMII one. Every other design defines its system
      // PLL; no board declares one (status item 173).
      //
      // A DDR3 design holds its PLL in reset while the board's reset is held,
      // as its hand-wired clock wizard did: the lock drops, MIG resets and
      // recalibrates. Nothing else resets its PLL.
      val pllReset = if (isDdr3) Some(!ClockDomain.current.readResetWire) else None
      if (sys.plls.nonEmpty) pllResult = Pll.build(sys.plls, config.fpgaFamily, config.assembly, boardClk, pllReset)
      else if (!isDdr2) throw new IllegalArgumentException(
        s"System '${sys.name}' defines no PLL: every design defines its own (JopSystem.plls), " +
          "and its FPGA family builds it -- no board declares one (status item 173)")

      // 4. Reset Generation + Main Clock Domain
      val systemClk = if (!isDdr3 && !isDdr2) pllResult.systemClk.get else null

      // 4a. Runtime reset sources (SDR/BRAM only for now -- see below).
      //
      // Two of them, deliberately, because they fail in different ways: the
      // UART escape needs the serial link to be alive, and the button needs a
      // human in the room. Either alone leaves a hole.
      //
      // Both live in a BOOT-reset domain on systemClk: they must keep running
      // while the system they reset is held in reset. The UART detector taps
      // the ser_rxd PIN, not the core's UART peripheral, for the same reason --
      // and so it costs no pin at all.
      //
      // This branch is the SDR/BRAM one, which recycles the whole reset
      // generator. DDR3 is handled further down and differently: it resets the
      // core, cache and MIG adapter but NOT the MIG, so calibration survives
      // and a reset costs microseconds instead of seconds. DDR2 is still to do.
      val runtimeResetRequest: Bool =
        if (hasSimpleRuntimeReset) {
          val rawCd = ClockDomain(clock = systemClk,
                                  config = ClockDomainConfig(resetKind = BOOT))
          new ClockingArea(rawCd) {
            val escape = UartResetEscape(sys.coreConfigs.head.uartBaudRate, sys.clkFreq)
            escape.io.rxd := io.ser_rxd

            // Active-low button, asynchronous: two-stage sync then a debounce,
            // because a bouncing contact would otherwise fire a burst of resets
            // and the last bounce could land mid-reset-sequence.
            val buttonRequest = if (hasResetButton) {
              val activeLow = resetButton.forall(_.activeLow)
              val sync = BufferCC(io.reset_n, init = Bool(activeLow))
              val pressed = if (activeLow) !sync else sync
              val debounceCycles = (sys.clkFreq.toBigDecimal / 100).toBigInt // 10 ms
              val cnt = Reg(UInt(log2Up(debounceCycles + 1) bits)) init(0)
              val fired = Reg(Bool()) init(False)
              when(pressed) {
                when(cnt =/= debounceCycles) { cnt := cnt + 1 }
              } otherwise {
                cnt := 0
                fired := False
              }
              // One pulse per press, on reaching the debounce threshold.
              val pulse = pressed && cnt === debounceCycles && !fired
              when(pulse) { fired := True }
              pulse
            } else False

            val request = escape.io.resetRequest || buttonRequest
          }.request
        } else null

      systemReset = if (!isDdr3 && !isDdr2) ResetGenerator(pllResult.locked, systemClk, runtimeResetRequest)
                    else if (isDdr3) !pllResult.locked  // DDR3: reset when PLL not locked
                    else null                            // DDR2: filled in below from the controller

      val mainClockDomain: ClockDomain = if (!isDdr3 && !isDdr2) {
        ClockDomain(
          clock = systemClk,
          reset = systemReset,
          frequency = FixedFrequency(sys.clkFreq),
          config = ClockDomainConfig(resetKind = SYNC, resetActiveLevel = HIGH)
        )
      } else null

      // 5. DDR3 MIG (provides ui_clk for system clock)
      if (isDdr3) {
        val hasCs = board.ddr3HasCs
        // MIG app_addr: as wide as a byte address (256 MB → 28), as it counts 16-bit words and has a rank bit;
        // must match the cache/adapter (createDdr3Path derives the same) and the
        // generated MIG IP.
        val migAddrW = memDevice.map(md => log2Up((md.sizeBytes / 4).toInt) + 2).getOrElse(28)
        ddr3Mig = new MigBlackBox(hasCs, appAddrWidth = migAddrW)
        io.ddr3_dq    <> ddr3Mig.io.ddr3_dq
        io.ddr3_dqs_n <> ddr3Mig.io.ddr3_dqs_n
        io.ddr3_dqs_p <> ddr3Mig.io.ddr3_dqs_p
        io.ddr3_addr    := ddr3Mig.io.ddr3_addr
        io.ddr3_ba      := ddr3Mig.io.ddr3_ba
        io.ddr3_ras_n   := ddr3Mig.io.ddr3_ras_n
        io.ddr3_cas_n   := ddr3Mig.io.ddr3_cas_n
        io.ddr3_we_n    := ddr3Mig.io.ddr3_we_n
        io.ddr3_reset_n := ddr3Mig.io.ddr3_reset_n
        io.ddr3_ck_p    := ddr3Mig.io.ddr3_ck_p
        io.ddr3_ck_n    := ddr3Mig.io.ddr3_ck_n
        io.ddr3_cke     := ddr3Mig.io.ddr3_cke
        if (hasCs) io.ddr3_cs_n := ddr3Mig.io.ddr3_cs_n
        io.ddr3_dm      := ddr3Mig.io.ddr3_dm
        io.ddr3_odt     := ddr3Mig.io.ddr3_odt
        ddr3Mig.io.sys_clk_i := pllResult.migSysClk.get
        ddr3Mig.io.clk_ref_i := pllResult.migRefClk.get
        ddr3Mig.io.sys_rst   := !pllResult.locked
        ddr3Mig.io.app_sr_req  := False
        ddr3Mig.io.app_ref_req := False
        ddr3Mig.io.app_zq_req  := False
        // The chip's one sensor, for the MIG and for an `xadc` device (status item 238).
        sensor = Some(hw.periph.XadcSensor.on(ddr3Mig.io.ui_clk, sys.clkFreq.toLong))
        ddr3Mig.io.device_temp_i := sensor.get.temperature
      }

      // 5b. DDR2 controller (A-E115FB). Like the MIG it must sit outside the
      // main clocking area, but unlike the MIG it also SOURCES the clock that
      // area runs on: phy_clk, 83 MHz for the half-rate variation.
      if (isDdr2) {
        ddr2Ctl = new jop.ddr2.Ddr2BlackBox
        ddr2Ctl.io.pll_ref_clk    := boardClk
        ddr2Ctl.io.global_reset_n := ClockDomain.current.readResetWire
        ddr2Ctl.io.soft_reset_n   := ClockDomain.current.readResetWire

        io.mem_odt   := ddr2Ctl.io.mem_odt
        io.mem_cs_n  := ddr2Ctl.io.mem_cs_n
        io.mem_cke   := ddr2Ctl.io.mem_cke
        io.mem_addr  := ddr2Ctl.io.mem_addr
        io.mem_ba    := B"0" ## ddr2Ctl.io.mem_ba
        io.mem_ras_n := ddr2Ctl.io.mem_ras_n
        io.mem_cas_n := ddr2Ctl.io.mem_cas_n
        io.mem_we_n  := ddr2Ctl.io.mem_we_n
        io.mem_dm    := ddr2Ctl.io.mem_dm
        io.mem_clk   <> ddr2Ctl.io.mem_clk
        io.mem_clk_n <> ddr2Ctl.io.mem_clk_n
        io.mem_dq    <> ddr2Ctl.io.mem_dq
        io.mem_dqs   <> ddr2Ctl.io.mem_dqs

        systemReset = !ddr2Ctl.io.reset_phy_clk_n
      }

      // Hold the system in reset until calibration finishes, not merely until
      // the PHY clock is stable. reset_phy_clk_n deasserts as soon as phy_clk
      // is running, but the memory is unusable until local_init_done — the MIG
      // does not need this because ui_clk_sync_rst already spans calibration.
      // Without it JOP starts executing against uncalibrated DRAM and hangs
      // before it ever reaches the serial boot handshake.
      val ddr2ResetN = if (isDdr2)
        ddr2Ctl.io.reset_phy_clk_n && ddr2Ctl.io.local_init_done else null

      // Runtime reset for DDR2, on the same principle as DDR3 below: the
      // controller's own `global_reset_n` / `soft_reset_n` stay tied to the
      // outer reset, so the ALTMEMPHY keeps its calibration and a reset costs
      // microseconds rather than the seconds a retrain would. What resets is
      // the core, cache and CacheToDdr2Adapter.
      //
      // Safe for the same two reasons, both of which hold here as well:
      // writes cannot be stranded, because ONE `local_ready` covers command and
      // write data and `local_wdata` is sampled on the same cycle as
      // `local_write_req`; and reads in flight are dropped, because the adapter
      // in reset captures nothing and the hold outlasts the controller's read
      // latency.
      //
      // NOTE the polarity: this domain is ASYNC and active LOW, unlike DDR3's
      // SYNC active HIGH, so the hold is inverted and ANDed rather than ORed.
      val ddr2RuntimeReset: Bool = if (isDdr2 && hasRuntimeReset) {
        val rawCd = ClockDomain(clock = ddr2Ctl.io.phy_clk,
                                config = ClockDomainConfig(resetKind = BOOT))
        new ClockingArea(rawCd) {
          val escape = UartResetEscape(sys.coreConfigs.head.uartBaudRate, sys.clkFreq)
          escape.io.rxd := io.ser_rxd
          val hold = ResetGenerator.requestedHold(
            escape.io.resetRequest, ResetGenerator.DramResetCycles)
        }.hold
      } else null

      val ddr2MainCd: ClockDomain = if (isDdr2) {
        ClockDomain(
          clock = ddr2Ctl.io.phy_clk,
          reset = if (ddr2RuntimeReset != null) ddr2ResetN && !ddr2RuntimeReset
                  else ddr2ResetN,
          frequency = FixedFrequency(sys.clkFreq),
          config = ClockDomainConfig(resetKind = ASYNC, resetActiveLevel = LOW)
        )
      } else null

      // Runtime reset for DDR3: CORE-ONLY, and that distinction is the whole
      // point. `sys_rst` stays tied to PLL lock, so the MIG keeps its
      // calibration and a reset costs microseconds rather than the seconds a
      // retrain would. What does reset is everything in this domain -- core,
      // L2 cache and CacheToMigAdapter (createDdr3Path is built inside
      // mainArea, which runs on this clock domain).
      //
      // WHY THAT IS SAFE, given the MIG keeps running underneath:
      //
      //   * Writes cannot be left half-issued. CacheToMigAdapter gates on
      //     `app_rdy && (!headIsWrite || app_wdf_rdy)` and drives app_en,
      //     app_wdf_wren and app_wdf_end in the SAME cycle, so a write command
      //     is never accepted without its data. Reset can therefore never
      //     strand the MIG waiting for a write burst.
      //   * Reads in flight are simply dropped. `app_rd_data_valid` is
      //     unstallable, and while the adapter is in reset its FIFOs stay
      //     empty, so late data is not captured. The hold below is orders of
      //     magnitude longer than any MIG read latency, so by the time the
      //     adapter is released there is nothing outstanding and `owed` is 0.
      //
      // That second point is why the hold is long. Releasing early would let a
      // stale read land in a fresh FIFO, and this path matches responses BY
      // POSITION -- the exact hazard that produced the DDR2 write-ack bug and
      // the AlteraSdramAdapter corruption. Do not shorten it.
      val ddr3RuntimeReset: Bool = if (isDdr3 && hasRuntimeReset) {
        val rawCd = ClockDomain(clock = ddr3Mig.io.ui_clk,
                                config = ClockDomainConfig(resetKind = BOOT))
        new ClockingArea(rawCd) {
          val escape = UartResetEscape(sys.coreConfigs.head.uartBaudRate, sys.clkFreq)
          escape.io.rxd := io.ser_rxd
          val hold = ResetGenerator.requestedHold(
            escape.io.resetRequest, ResetGenerator.DramResetCycles)
        }.hold
      } else null

      // DDR3 UI Clock Domain
      val ddr3MainCd: ClockDomain = if (isDdr3) {
        ClockDomain(
          clock = ddr3Mig.io.ui_clk,
          reset = ddr3Mig.io.ui_clk_sync_rst || ddr3RuntimeReset,
          frequency = FixedFrequency(sys.clkFreq),
          config = ClockDomainConfig(resetKind = SYNC, resetActiveLevel = HIGH)
        )
      } else null

      if (isDdr3) ddr3MainCd else if (isDdr2) ddr2MainCd else mainClockDomain
    }

    // 6. Device Clock Domains (delegated to DeviceTopWiring)
    deviceClockDomains = {
      val ctx = TopWiringContext(config, simulation, systemReset, pllResult, sensor)
      sys.effectiveDevices.toSeq.flatMap { case (name, inst) =>
        inst.deviceType.topWiring.map(_.createClockDomains(ctx, portsOf(name)))
      }.foldLeft(DeviceClockDomains())(_ orElse _)
    }

    // ==================================================================
    // 7. Main Design Area
    // ==================================================================

    val mainArea = new ClockingArea(effectiveMainCd) {

      // Build per-core configs. The overrides themselves live in
      // JopConfig.builtCoreConfig — DDR2/DDR3 take the address width and size
      // from the memory device, so 256 MB (28) and 1 GB (30) both work without
      // per-board constants; SDR and BRAM keep the preset's size. They used to
      // live here, which meant nothing outside elaboration could find out what
      // was built, and ConstGenerator's own answer drifted from this one
      // (item 130, and the spill-base mismatch in StackSpillGeometryTest).
      val coreConfigs = sys.coreConfigs.map(cc =>
        config.builtCoreConfig(sys, cc, bramMemSize = if (isBram) Some(mainMemSize) else None).copy(
          supersetJumpTable = sys.baseJumpTable,
          clkFreq = sys.clkFreq))

      // ==============================================================
      // JOP Cluster
      // ==============================================================

      val cluster = JopCluster(
        cpuCnt = sys.cpuCnt,
        baseConfig = coreConfigs.head,
        romInit = Some(romInit),
        ramInit = Some(ramInit),
        jbcInit = Some(Seq.fill(coreConfigs.head.jbcDepth)(BigInt(0))),
        ethTxCd = deviceClockDomains.ethTxCd,
        ethRxCd = deviceClockDomains.ethRxCd,
        vgaCd = deviceClockDomains.vgaCd,
        perCoreConfigs = Some(coreConfigs)
      )

      // ==============================================================
      // Memory Controller
      // ==============================================================

      if (isSdr) {
        val md = memDevice.get
        val sdrCtrl = MemoryControllerFactory.createSdr(
          bmbParameter = cluster.bmbParameter,
          layout = sdrLayoutForIo,
          timing = SdramDeviceInfo.timingFor(md),
          cas = md.casLatency,
          useAlteraCtrl = manufacturer == Manufacturer.Altera,
          clockFreqHz = sys.clkFreq.toLong
        )
        sdrCtrl.ctrl.bmbPort <> cluster.io.bmb
        io.sdram <> sdrCtrl.ctrl.sdramPort
        // Block-fill: wire the cluster's fill master to the SDR backend, or tie
        // it off when the config has no backend fill.
        cluster.io.fill match {
          case Some(f) => f <> sdrCtrl.ctrl.fillPort
          case None =>
            sdrCtrl.ctrl.fillPort.cmd := False; sdrCtrl.ctrl.fillPort.start := 0
            sdrCtrl.ctrl.fillPort.end := 0; sdrCtrl.ctrl.fillPort.value := 0
        }
      }

      if (isDdr3) {
        val ddr3Path = MemoryControllerFactory.createDdr3Path(
          cluster.bmbParameter, hasFill = cluster.io.fill.isDefined,
          l2SetCount = coreConfigs.head.memConfig.l2SetCount,
          mshrCount = coreConfigs.head.memConfig.l2MshrCount)
        ddr3Path.bmbBridge.io.bmb <> cluster.io.bmb
        // GC block-fill now streams write-through zeros inside the cache.
        cluster.io.fill.foreach { f => f <> ddr3Path.cache.io.fill.get }
        MemoryControllerFactory.wireMig(ddr3Path.adapter, ddr3Mig)
      }

      if (isDdr2) {
        val ddr2Path = MemoryControllerFactory.createDdr2Path(
          cluster.bmbParameter, hasFill = cluster.io.fill.isDefined,
          l2SetCount = coreConfigs.head.memConfig.l2SetCount,
          mshrCount = coreConfigs.head.memConfig.l2MshrCount)
        ddr2Path.bmbBridge.io.bmb <> cluster.io.bmb
        cluster.io.fill.foreach { f => f <> ddr2Path.cache.io.fill.get }
        MemoryControllerFactory.wireDdr2(ddr2Path.adapter, ddr2Ctl)
      }

      if (isBram) {
        val bramCtrl = MemoryControllerFactory.createBram(
          bmbParameter = cluster.bmbParameter,
          memSize = mainMemSize,
          initData = mainMemInit
        )
        bramCtrl.ram.io.bus <> cluster.io.bmb
      }

      // ==============================================================
      // UART
      // ==============================================================

      cluster.devicePinOf[Bool](DeviceType.Uart, "rxd") := io.ser_rxd

      // The debugger's own line. The console's rate, and like the console it is
      // the system's: a reset of JOP resets it.
      for (rxd <- io.dbg_rxd; txd <- io.dbg_txd) {
        val line = jop.io.JopUartCtrl(sys.coreConfigs.head.uartBaudRate, sys.clkFreq)
        val transport = cluster.io.debugTransport.get
        line.io.rxd := rxd
        line.io.writeBreak := False
        line.io.read.ready := True
        transport.rxByte.valid := line.io.read.valid
        transport.rxByte.payload := line.io.read.payload
        line.io.write << transport.txByte
        txd := line.io.txd
      }

      // Per-core UART TX (when enabled)
      if (sys.hasPerCoreUart) {
        for (i <- 0 until sys.cpuCnt) {
          io.jp1_txd(i) := cluster.io.perCoreTxd.get(i)
          io.jp1_wd(i)  := cluster.io.wd(i)(0)
        }
      }

      // ==============================================================
      // Device Wiring (delegated to DeviceTopWiring)
      // ==============================================================

      val wiringCtx = TopWiringContext(config, simulation, systemReset, pllResult, sensor)
      for ((instanceName, inst) <- sys.effectiveDevices) {
        inst.deviceType.topWiring.foreach { wiring =>
          wiring.wireDevice(instanceName, cluster, portsOf(instanceName), deviceClockDomains, wiringCtx)
        }
      }
    }

    // ==================================================================
    // 8. SDR SDRAM Clock Output (FPGA only)
    // ==================================================================

    if (!simulation && isSdr) {
      io.sdram_clk := pllResult.sdramClk.get
    }

    // ==================================================================
    // 9. Board Clock Domain: Heartbeat, Hang Detector, LED, UART TX
    // ==================================================================

    if (simulation) {
      io.ser_txd := mainArea.cluster.devicePinOf[Bool](DeviceType.Uart, "txd")
      io.led := 0
      io.led(0) := mainArea.cluster.io.wd(0)(0)

    } else if (!isDdr3 && manufacturer.explicitClockPort) {
      val boardClkFreqHz = config.inputClock.freq.toLong
      val alteraMainHeartbeat = new ClockingArea(effectiveMainCd) {
        val hb = Reg(Bool()) init(False)
        val cnt = Reg(UInt(26 bits)) init(0)
        val halfPeriod = (sys.clkFreq.toLong / 2 - 1).toInt
        cnt := cnt + 1
        when(cnt === halfPeriod) {
          cnt := 0
          hb := ~hb
        }
      }

      io.ser_txd := mainArea.cluster.devicePinOf[Bool](DeviceType.Uart, "txd")

      if (sys.cpuCnt == 1) {
        if (ledCount > 1) {
          io.led(1) := (if (activeHigh) alteraMainHeartbeat.hb else ~alteraMainHeartbeat.hb)
          io.led(0) := (if (activeHigh) mainArea.cluster.io.wd(0)(0) else ~mainArea.cluster.io.wd(0)(0))
          for (i <- 2 until ledCount) {
            io.led(i) := (if (activeHigh) False else True)
          }
        } else {
          // Single-LED board (Colorlight i5 module: one LED, D2 on U16). The
          // heartbeat takes the pin rather than the watchdog. It is the more
          // informative of the two here because it is driven by the clock tree
          // alone, so a blinking LED proves the bitstream loaded, the PLL
          // locked and reset released — independently of whether the JVM
          // booted. The watchdog only reports that the JVM is running, and the
          // UART already reports that in far more detail.
          io.led(0) := (if (activeHigh) alteraMainHeartbeat.hb else ~alteraMainHeartbeat.hb)
        }
      } else {
        for (i <- 0 until sys.cpuCnt.min(ledCount)) {
          io.led(i) := (if (activeHigh) mainArea.cluster.io.wd(i)(0) else ~mainArea.cluster.io.wd(i)(0))
        }
        for (i <- sys.cpuCnt until ledCount) {
          io.led(i) := (if (activeHigh) False else True)
        }
      }

    } else if (isDdr3 || !manufacturer.explicitClockPort) {
      val boardClkFreqHz = config.inputClock.freq.toLong
      val halfPeriod = (boardClkFreqHz / 2 - 1).toInt
      val hbCounter = Reg(UInt(26 bits)) init(0)
      val heartbeat = Reg(Bool()) init(False)
      hbCounter := hbCounter + 1
      when(hbCounter === halfPeriod) {
        hbCounter := 0
        heartbeat := ~heartbeat
      }

      val wdSync = (0 until sys.cpuCnt).map(i => BufferCC(mainArea.cluster.io.wd(i)(0), init = False))
      val jopTxdSync = BufferCC(mainArea.cluster.devicePinOf[Bool](DeviceType.Uart, "txd"), init = True)

      if (!isBram) {
        val memStateSync = BufferCC(mainArea.cluster.io.debugMemState, init = U(0, 5 bits))
        val memBusySync = BufferCC(mainArea.cluster.io.memBusy(0), init = False)
        val pcSync = BufferCC(mainArea.cluster.io.pc(0), init = U(0, sys.coreConfigs.head.pcWidth bits))
        val jpcSync = BufferCC(mainArea.cluster.io.jpc(0), init = U(0, sys.coreConfigs.head.jpcWidth + 1 bits))

        val hangDet = HangDetector(
          jpcWidth = sys.coreConfigs.head.jpcWidth + 1,   // jpc carries an overflow bit
          boardClkFreqHz = boardClkFreqHz,
          hasCacheState = isDdr3,
          hasAdapterState = isDdr3
        )
        hangDet.io.memBusy := memBusySync
        hangDet.io.memState := memStateSync
        hangDet.io.pc := pcSync
        hangDet.io.jpc := jpcSync
        if (isDdr3) {
          hangDet.io.cacheState := U(0, 3 bits)
          hangDet.io.adapterState := U(0, 3 bits)
        }
        hangDet.io.jopTxd := jopTxdSync

        io.ser_txd := hangDet.io.muxedTxd

        when(!hangDet.io.hangDetected) {
          io.led(ledCount - 1) := (if (activeHigh) heartbeat else ~heartbeat)
          io.led(0) := (if (activeHigh) wdSync(0) else ~wdSync(0))
        } otherwise {
          io.led(ledCount - 1) := heartbeat
          io.led(0) := ~heartbeat
        }
        for (i <- 1 until ledCount - 1) {
          if (i < sys.cpuCnt)
            io.led(i) := (if (activeHigh) wdSync(i) else ~wdSync(i))
          else
            io.led(i) := (if (activeHigh) False else True)
        }
      } else {
        io.ser_txd := jopTxdSync

        io.led(ledCount - 1) := (if (activeHigh) heartbeat else ~heartbeat)
        io.led(0) := (if (activeHigh) wdSync(0) else ~wdSync(0))
        for (i <- 1 until ledCount - 1) {
          io.led(i) := (if (activeHigh) False else True)
        }
      }
    }

  } // end single-system path

  // ========================================================================
  // Multi-system path (e.g., Wukong DDR3 + SDR dual-subsystem)
  // ========================================================================

  if (isMultiSystem) {

    val resolvedSystems = config.resolvedSystems
    require(resolvedSystems.length == 2, s"Multi-system only supports 2 systems (have ${resolvedSystems.length})")

    // Find DDR3 and SDR systems
    val sys0 = resolvedSystems(0)  // Expected: DDR3
    val sys1 = resolvedSystems(1)  // Expected: SDR

    val memDevice0 = config.resolveMemory(sys0).get
    val memDevice1 = config.resolveMemory(sys1).get
    val isDdr3_0 = memDevice0.memType == MemoryType.SDRAM_DDR3
    val isSdr_1 = memDevice1.memType == MemoryType.SDRAM_SDR
    require(isDdr3_0, s"System 0 '${sys0.name}' must be DDR3 (got ${memDevice0.memType})")
    require(isSdr_1, s"System 1 '${sys1.name}' must be SDR (got ${memDevice1.memType})")

    val boardClk = if (manufacturer.explicitClockPort) io.clk_in else ClockDomain.current.readClockWire

    // Helper: build per-core configs for a system. Same derivation as the
    // single-system path above — this used to be a second hand-written copy of
    // the override block AND a second copy of the useStackCache predicate.
    def buildMultiCoreConfigs(s: JopSystem): Seq[JopCoreConfig] =
      s.coreConfigs.map(cc => config.builtCoreConfig(s, cc).copy(
        supersetJumpTable = s.baseJumpTable,
        clkFreq = s.clkFreq))

    // ==================================================================
    // System 0 (DDR3): PLL0 -> MIG -> cd0 -> cluster0
    // ==================================================================

    // Each system's PLL is its own (status item 173): the DDR3 half's makes
    // MIG's clocks and is reset with the board, as in the single-system path.
    val pll0Result = Pll.build(sys0.plls, config.fpgaFamily, config.assembly, boardClk,
      reset = Some(!ClockDomain.current.readResetWire))

    val ddr3Mig = new MigBlackBox(board.ddr3HasCs)
    io.ddr3_dq    <> ddr3Mig.io.ddr3_dq
    io.ddr3_dqs_n <> ddr3Mig.io.ddr3_dqs_n
    io.ddr3_dqs_p <> ddr3Mig.io.ddr3_dqs_p
    io.ddr3_addr    := ddr3Mig.io.ddr3_addr
    io.ddr3_ba      := ddr3Mig.io.ddr3_ba
    io.ddr3_ras_n   := ddr3Mig.io.ddr3_ras_n
    io.ddr3_cas_n   := ddr3Mig.io.ddr3_cas_n
    io.ddr3_we_n    := ddr3Mig.io.ddr3_we_n
    io.ddr3_reset_n := ddr3Mig.io.ddr3_reset_n
    io.ddr3_ck_p    := ddr3Mig.io.ddr3_ck_p
    io.ddr3_ck_n    := ddr3Mig.io.ddr3_ck_n
    io.ddr3_cke     := ddr3Mig.io.ddr3_cke
    if (board.ddr3HasCs) io.ddr3_cs_n := ddr3Mig.io.ddr3_cs_n
    io.ddr3_dm      := ddr3Mig.io.ddr3_dm
    io.ddr3_odt     := ddr3Mig.io.ddr3_odt
    ddr3Mig.io.sys_clk_i := pll0Result.migSysClk.get
    ddr3Mig.io.clk_ref_i := pll0Result.migRefClk.get
    ddr3Mig.io.sys_rst   := !pll0Result.locked
    ddr3Mig.io.app_sr_req  := False
    ddr3Mig.io.app_ref_req := False
    ddr3Mig.io.app_zq_req  := False
    ddr3Mig.io.device_temp_i := hw.periph.XadcSensor.on(ddr3Mig.io.ui_clk, sys0.clkFreq.toLong).temperature

    val cd0 = ClockDomain(
      clock = ddr3Mig.io.ui_clk,
      reset = ddr3Mig.io.ui_clk_sync_rst,
      frequency = FixedFrequency(sys0.clkFreq),
      config = ClockDomainConfig(resetKind = SYNC, resetActiveLevel = HIGH)
    )

    val ddr3Area = new ClockingArea(cd0) {
      val coreConfigs0 = buildMultiCoreConfigs(sys0)

      val cluster = JopCluster(
        cpuCnt = sys0.cpuCnt,
        baseConfig = coreConfigs0.head,
        romInit = Some(romInit),
        ramInit = Some(ramInit),
        jbcInit = Some(Seq.fill(coreConfigs0.head.jbcDepth)(BigInt(0))),
        perCoreConfigs = Some(coreConfigs0)
      )

      // DDR3 memory path
      val ddr3Path = MemoryControllerFactory.createDdr3Path(
        cluster.bmbParameter, hasFill = cluster.io.fill.isDefined,
        mshrCount = coreConfigs0.head.memConfig.l2MshrCount)
      ddr3Path.bmbBridge.io.bmb <> cluster.io.bmb
      // GC block-fill now streams write-through zeros inside the cache.
      cluster.io.fill.foreach { f => f <> ddr3Path.cache.io.fill.get }
      MemoryControllerFactory.wireMig(ddr3Path.adapter, ddr3Mig)

      // DDR3 UART RX: primary (CH340N)
      cluster.devicePinOf[Bool](DeviceType.Uart, "rxd") := io.ser_rxd
    }

    // ==================================================================
    // System 1 (SDR): PLL1 -> reset gen -> cd1 -> cluster1
    // ==================================================================

    val pll1Result = Pll.build(sys1.plls, config.fpgaFamily, config.assembly, boardClk)

    val sdr1SystemClk = pll1Result.systemClk.get
    val sdr1Reset = ResetGenerator(pll1Result.locked, sdr1SystemClk)

    val cd1 = ClockDomain(
      clock = sdr1SystemClk,
      reset = sdr1Reset,
      frequency = FixedFrequency(sys1.clkFreq),
      config = ClockDomainConfig(resetKind = SYNC, resetActiveLevel = HIGH)
    )

    val sdrArea = new ClockingArea(cd1) {
      val coreConfigs1 = buildMultiCoreConfigs(sys1)

      val cluster = JopCluster(
        cpuCnt = sys1.cpuCnt,
        baseConfig = coreConfigs1.head,
        romInit = Some(romInit),
        ramInit = Some(ramInit),
        jbcInit = Some(Seq.fill(coreConfigs1.head.jbcDepth)(BigInt(0))),
        perCoreConfigs = Some(coreConfigs1)
      )

      // SDR SDRAM controller
      val sdrLayout = SdramDeviceInfo.layoutFor(memDevice1)
      val sdrTiming = SdramDeviceInfo.timingFor(memDevice1)
      val sdrCtrl = MemoryControllerFactory.createSdr(
        bmbParameter = cluster.bmbParameter,
        layout = sdrLayout,
        timing = sdrTiming,
        cas = memDevice1.casLatency,
        useAlteraCtrl = manufacturer == Manufacturer.Altera,
        clockFreqHz = sys1.clkFreq.toLong
      )
      sdrCtrl.ctrl.bmbPort <> cluster.io.bmb
      io.sdram <> sdrCtrl.ctrl.sdramPort
      // Block-fill: wire the cluster's fill master to the SDR backend, or tie
      // it off when the config has no backend fill.
      cluster.io.fill match {
        case Some(f) => f <> sdrCtrl.ctrl.fillPort
        case None =>
          sdrCtrl.ctrl.fillPort.cmd := False; sdrCtrl.ctrl.fillPort.start := 0
          sdrCtrl.ctrl.fillPort.end := 0; sdrCtrl.ctrl.fillPort.value := 0
      }

      // SDR UART RX: secondary (J11 header, to the Pico 2 W uart0 bridge)
      cluster.devicePinOf[Bool](DeviceType.Uart, "rxd") := io.ser_rxd_1
    }

    // SDR SDRAM clock output
    io.sdram_clk := pll1Result.sdramClk.get

    // ==================================================================
    // Board Clock Domain: Heartbeat + Dual CDC + Dual HangDetector
    // ==================================================================

    val boardClkFreqHz = config.inputClock.freq.toLong
    val halfPeriod = (boardClkFreqHz / 2 - 1).toInt
    val hbCounter = Reg(UInt(26 bits)) init(0)
    val heartbeat = Reg(Bool()) init(False)
    hbCounter := hbCounter + 1
    when(hbCounter === halfPeriod) {
      hbCounter := 0
      heartbeat := ~heartbeat
    }

    // System 0 (DDR3) CDC + HangDetector
    val wd0Sync = BufferCC(ddr3Area.cluster.io.wd(0)(0), init = False)
    val txd0Sync = BufferCC(ddr3Area.cluster.devicePinOf[Bool](DeviceType.Uart, "txd"), init = True)
    val memState0Sync = BufferCC(ddr3Area.cluster.io.debugMemState, init = U(0, 5 bits))
    val memBusy0Sync = BufferCC(ddr3Area.cluster.io.memBusy(0), init = False)
    val pc0Sync = BufferCC(ddr3Area.cluster.io.pc(0), init = U(0, sys0.coreConfigs.head.pcWidth bits))
    val jpc0Sync = BufferCC(ddr3Area.cluster.io.jpc(0), init = U(0, ddr3Area.coreConfigs0.head.jpcWidth + 1 bits))

    val hangDet0 = HangDetector(
      jpcWidth = ddr3Area.coreConfigs0.head.jpcWidth + 1,   // jpc carries an overflow bit
      boardClkFreqHz = boardClkFreqHz,
      hasCacheState = true,
      hasAdapterState = true
    )
    hangDet0.io.memBusy := memBusy0Sync
    hangDet0.io.memState := memState0Sync
    hangDet0.io.pc := pc0Sync
    hangDet0.io.jpc := jpc0Sync
    hangDet0.io.cacheState := U(0, 3 bits)
    hangDet0.io.adapterState := U(0, 3 bits)
    hangDet0.io.jopTxd := txd0Sync
    io.ser_txd := hangDet0.io.muxedTxd

    // System 1 (SDR) CDC + HangDetector
    val wd1Sync = BufferCC(sdrArea.cluster.io.wd(0)(0), init = False)
    val txd1Sync = BufferCC(sdrArea.cluster.devicePinOf[Bool](DeviceType.Uart, "txd"), init = True)
    val memState1Sync = BufferCC(sdrArea.cluster.io.debugMemState, init = U(0, 5 bits))
    val memBusy1Sync = BufferCC(sdrArea.cluster.io.memBusy(0), init = False)
    val pc1Sync = BufferCC(sdrArea.cluster.io.pc(0), init = U(0, sys1.coreConfigs.head.pcWidth bits))
    val jpc1Sync = BufferCC(sdrArea.cluster.io.jpc(0), init = U(0, sdrArea.coreConfigs1.head.jpcWidth + 1 bits))

    val hangDet1 = HangDetector(
      jpcWidth = sdrArea.coreConfigs1.head.jpcWidth + 1,   // jpc carries an overflow bit
      boardClkFreqHz = boardClkFreqHz,
      hasCacheState = false,
      hasAdapterState = false
    )
    hangDet1.io.memBusy := memBusy1Sync
    hangDet1.io.memState := memState1Sync
    hangDet1.io.pc := pc1Sync
    hangDet1.io.jpc := jpc1Sync
    hangDet1.io.jopTxd := txd1Sync

    io.ser_txd_1 := hangDet1.io.muxedTxd

    // LEDs: LED[0] = DDR3 WD/hang, LED[1] = SDR WD/hang
    when(!hangDet0.io.hangDetected) {
      io.led(0) := (if (activeHigh) wd0Sync else ~wd0Sync)
    } otherwise {
      io.led(0) := ~heartbeat
    }
    when(!hangDet1.io.hangDetected) {
      io.led(ledCount - 1) := (if (activeHigh) wd1Sync else ~wd1Sync)
    } otherwise {
      io.led(ledCount - 1) := ~heartbeat
    }
    for (i <- 1 until ledCount - 1) {
      io.led(i) := (if (activeHigh) False else True)
    }

  } // end multi-system path
}
