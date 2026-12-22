// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._
import hw._

class JopConfigTest extends AnyFunSuite {

  test("ep4cgx150Serial preset is valid") {
    val config = JopConfig.ep4cgx150Serial
    assert(config.systems.length == 1)
    assert(config.system.name == "main")
    assert(config.system.memory == "sdr")
    assert(config.system.bootMode == BootMode.Serial)
    assert(config.system.clkFreq == (80 MHz))
    assert(config.system.cpuCnt == 1)
    assert(config.fpgaFamily == FpgaFamily.CycloneIV)
    assert(config.resolveMemory(config.system).isDefined)
    assert(config.resolveMemory(config.system).get.memType == MemoryType.SDRAM_SDR)
  }

  test("ep4cgx150Smp preset is valid") {
    val config = JopConfig.ep4cgx150Smp(4)
    assert(config.system.cpuCnt == 4)
    assert(config.system.name == "smp4")
  }

  test("ep4cgx150HwMath preset has IntegerComputeUnit") {
    val config = JopConfig.ep4cgx150HwMath
    assert(config.system.coreConfig.needsIntegerCompute)
    assert(config.system.coreConfig.needsIntDiv)
    assert(!config.system.coreConfig.needsFloatCompute)
  }

  // The test above passes for ep4cgx150Serial too, which is how this preset
  // came to generate byte-identical Verilog to its base for months while a
  // green test, its name and two doc tables all called it a distinct
  // configuration (status item 75). A preset test has to assert what the
  // preset ADDS, not what it inherits.
  test("ep4cgx150HwMath differs from its base — imul is the whole point") {
    val hwMath = JopConfig.ep4cgx150HwMath.system.coreConfig
    val serial = JopConfig.ep4cgx150Serial.system.coreConfig
    assert(hwMath.needsIntMul, "imul must be Hardware, or this IS ep4cgx150Serial")
    assert(!serial.needsIntMul, "base changed: it now covers imul, so this preset adds nothing")
    assert(hwMath.impl("imul") != serial.impl("imul"))
  }

  test("ep4cgx150HwFloat preset has both compute units") {
    val config = JopConfig.ep4cgx150HwFloat
    assert(config.system.coreConfig.needsIntegerCompute)
    assert(config.system.coreConfig.needsFloatCompute)
  }

  test("cyc5000 preset resolves memory") {
    val config = JopConfig.cyc5000Serial
    val mem = config.resolveMemory(config.system)
    assert(mem.isDefined)
    assert(mem.get.name == "W9864G6JT")
    assert(mem.get.sizeBytes == 8L * 1024 * 1024)
  }

  test("CYC5000 pin mappings match QSF (5CEBA2U15C8)") {
    val config = JopConfig.cyc5000Serial
    assert(config.fpga.name == "5CEBA2U15C8")
    assert(config.fpgaFamily == FpgaFamily.CycloneV)
    val asm = config.assembly
    // Clock (12 MHz on-board oscillator)
    assert(config.inputClock == BoardClock("CLK12M", 12 MHz, "PIN_F14"))
    assert(jop.generate.PinResolver.clockFpgaPin(config) == "PIN_F14")
    // UART (FT2232H on-board USB)
    assert(asm.pinMapping("FT2232H")("TXD") == "PIN_F16")
    assert(asm.pinMapping("FT2232H")("RXD") == "PIN_E18")
    // SDRAM — spot-check key signals
    val sdram = asm.pinMapping("W9864G6JT")
    assert(sdram("CLK") == "PIN_P16")
    assert(sdram("CS_n") == "PIN_L13")
    assert(sdram("A0") == "PIN_R13")
    assert(sdram("DQ0") == "PIN_U4")
    // 8 LEDs
    val leds = asm.allPinMappings("LED")
    assert(leds.size == 8)
    assert(leds("led0") == "PIN_P4")
    assert(leds("led7") == "PIN_K1")
  }

  test("auSerial preset resolves DDR3 memory") {
    val config = JopConfig.auSerial
    val mem = config.resolveMemory(config.system)
    assert(mem.isDefined)
    assert(mem.get.memType == MemoryType.SDRAM_DDR3)
    assert(mem.get.sizeBytes == 256L * 1024 * 1024)
  }

  test("wukongDual has two systems with different memories") {
    val config = JopConfig.wukongDual
    assert(config.systems.length == 2)
    val compute = config.systems.find(_.name == "compute").get
    val io = config.systems.find(_.name == "io").get
    assert(compute.memory == "ddr3")
    assert(io.memory == "sdr")
    assert(compute.cpuCnt == 4)
    assert(io.cpuCnt == 2)
    assert(compute.coreConfig.needsFloatCompute)
    assert(!io.coreConfig.needsFloatCompute)
    assert(config.interconnect.isDefined)
    assert(config.monitors.length == 1)
  }

  test("wukongDual resolves memories by role") {
    val config = JopConfig.wukongDual
    val compute = config.systems.find(_.name == "compute").get
    val io = config.systems.find(_.name == "io").get
    val ddr3 = config.resolveMemory(compute)
    val sdr = config.resolveMemory(io)
    assert(ddr3.isDefined)
    assert(ddr3.get.memType == MemoryType.SDRAM_DDR3)
    assert(sdr.isDefined)
    assert(sdr.get.memType == MemoryType.SDRAM_SDR)
  }

  test("minimum preset has no compute units") {
    val config = JopConfig.minimum
    // imul: Microcode uses pure-microcode shift-and-add (imul_sw), no IntegerComputeUnit.
    assert(config.system.coreConfig.impl("imul") == Implementation.Microcode)
    assert(config.system.coreConfig.impl("idiv") == Implementation.Java)
    assert(config.system.coreConfig.impl("irem") == Implementation.Java)
    assert(!config.system.coreConfig.needsIntegerCompute)
    assert(!config.system.coreConfig.needsFloatCompute)
    assert(!config.system.coreConfig.needsIntMul)
    assert(!config.system.coreConfig.needsIntDiv)
  }

  test("simulation preset is valid") {
    val config = JopConfig.simulation
    assert(config.system.bootMode == BootMode.Simulation)
    assert(config.system.clkFreq == (100 MHz))
  }

  test("invalid memory reference fails") {
    assertThrows[IllegalArgumentException] {
      JopConfig(
        assembly = SystemAssembly.qmtechWithDb,
        systems = Seq(JopSystem(
          name = "bad",
          memory = "NONEXISTENT_RAM",
          bootMode = BootMode.Serial,
          clkFreq = 100 MHz)))
    }
  }

  test("invalid devicePart fails") {
    assertThrows[IllegalArgumentException] {
      JopConfig(
        assembly = SystemAssembly.cyc5000,   // no CP2102N on CYC5000
        systems = Seq(JopSystem(
          name = "bad",
          memory = "sdr",
          bootMode = BootMode.Serial,
          clkFreq = 100 MHz,
          devices = Map("uart" -> DeviceInstance(DeviceType.Uart, devicePart = Some("CP2102N"))))))
    }
  }

  test("SystemAssembly finds devices across boards") {
    val asm = SystemAssembly.qmtechWithDb
    assert(asm.findDevice("W9825G6JH6").isDefined)   // on FPGA board
    assert(asm.findDevice("CP2102N").isDefined)       // on daughter board
    assert(asm.findDevice("RTL8211EG").isDefined)     // on daughter board
    assert(asm.findDevice("NONEXISTENT").isEmpty)
  }

  test("SystemAssembly finds devices by role") {
    val asm = SystemAssembly.wukong
    assert(asm.findDeviceByRole("ddr3").isDefined)
    assert(asm.findDeviceByRole("sdr").isDefined)
    assert(asm.findDeviceByRole("nonexistent").isEmpty)
  }

  test("Board memory device resolution") {
    val board = Board.QmtechEP4CGX150
    val mems = board.memoryDevices
    assert(mems.length == 1)
    assert(mems.head._2.name == "W9825G6JH6")
    assert(mems.head._2.memType == MemoryType.SDRAM_SDR)
  }

  test("Wukong board has two memory devices") {
    val board = Board.WukongXC7A100T
    val mems = board.memoryDevices
    assert(mems.length == 2)
    val types = mems.map(_._2.memType).toSet
    assert(types.contains(MemoryType.SDRAM_SDR))
    assert(types.contains(MemoryType.SDRAM_DDR3))
  }

  test("perCoreConfigs length mismatch fails") {
    assertThrows[IllegalArgumentException] {
      JopSystem(
        name = "bad",
        memory = "sdr",
        bootMode = BootMode.Serial,
        clkFreq = 100 MHz,
        cpuCnt = 2,
        perCoreConfigs = Some(Seq(JopCoreConfig())))  // length 1 != cpuCnt 2
    }
  }

  test("heterogeneous cores") {
    val config = JopConfig(
      assembly = SystemAssembly.qmtechWithDb,
      systems = Seq(JopSystem(
        name = "hetero",
        memory = "sdr",
        bootMode = BootMode.Serial,
        clkFreq = 80 MHz,
        cpuCnt = 2,
        perCoreConfigs = Some(Seq(
          JopCoreConfig(bytecodes = Map("idiv" -> "hw", "irem" -> "hw")),
          JopCoreConfig())),
        devices = Map("uart" -> DeviceInstance(DeviceType.Uart, devicePart = Some("CP2102N"))))))
    assert(config.system.coreConfigs.length == 2)
    assert(config.system.coreConfigs(0).needsIntegerCompute)  // idiv=Hardware
    assert(!config.system.coreConfigs(1).needsIntegerCompute) // all Microcode/Java, no Hardware
    // System-level: needs ICU because core 0 needs it
    assert(config.system.needsIntegerCompute)
  }

  test("memoryTypes returns distinct types") {
    val config = JopConfig.wukongDual
    val types = config.memoryTypes
    assert(types.contains(MemoryType.SDRAM_DDR3))
    assert(types.contains(MemoryType.SDRAM_SDR))
    assert(types.length == 2)
  }

  test("builder pattern with copy") {
    val base = JopConfig.ep4cgx150Serial
    val custom = base.copy(
      systems = Seq(base.system.copy(cpuCnt = 8).atClock(100)))
    assert(custom.system.cpuCnt == 8)
    assert(custom.system.clkFreq == (100 MHz))
    assert(custom.assembly.name == "qmtech-ep4cgx150-db-v4")  // unchanged
    // The PLL moves with the clock: system and SDRAM outputs, phase kept.
    assert(custom.system.plls.head.outputs ==
      Seq(PllOutput(PllRole.System, 100), PllOutput(PllRole.Sdram, 100, phasePs = -3000)))
  }

  test("a system copied to a new clock without its PLL is refused") {
    // It would keep its base's PLL and run at the old clock while the UART
    // divider and the timers assumed the new one -- which reads as a dead board.
    val base = JopConfig.ep4cgx150Serial
    assertThrows[IllegalArgumentException](base.system.copy(clkFreq = 100 MHz))
  }

  // ==========================================================================
  // Connector pin resolution tests
  // ==========================================================================

  test("QMTECH connector pin resolution (EP4CGX150 + DB)") {
    val asm = SystemAssembly.qmtechWithDb
    // CP2102N UART on daughter board, via J3 connector
    val uart = asm.pinMapping("CP2102N")
    // The V4 daughter board puts the CP2102N on J2, not J3 (the V5 board moves
    // the UART to J3:7/8 for the RP2040 — see QmtechFpgaDbV5). Mating for this
    // assembly is J2 -> U5, so J2:15 -> U5:15 -> PIN_AD20.
    assert(uart("TXD") == "PIN_AD20")   // J2:15 → U5:15 → PIN_AD20
    assert(uart("RXD") == "PIN_AE21")   // J2:16 → U5:16 → PIN_AE21
    // Ethernet PHY via J2 connector
    val eth = asm.pinMapping("RTL8211EG")
    assert(eth("MDC") == "PIN_A20")     // J3:16 → U4:16 → PIN_A20
    assert(eth("RX_CLK") == "PIN_B10")  // J3:37 → U4:37 → PIN_B10
  }

  test("QMTECH connector pin resolution (XC7A100T + DB)") {
    val asm = SystemAssembly.xc7a100tWithDb
    val uart = asm.pinMapping("CP2102N")
    // The V4 CP2102N is on J2:15/16, and this assembly mates J2 -> U2, so the
    // pins come from the XC7A100T's U2 connector.
    //
    // This previously asserted C2/B2, which are U2's counterparts on U4 — i.e.
    // it was written as if the UART were on J3. J3 does mate to U4 and U4:15/16
    // really are C2/B2, so the numbers looked plausible and the stale comment
    // agreed with them; only the connector was wrong. Corroborated by
    // QmtechFpgaDbV5's note that the RP2040 sits on J3:7/8 "NOT J2:15/16 like
    // V4's CP2102N".
    assert(uart("TXD") == "F22")   // J2:15 → U2:15 → F22
    assert(uart("RXD") == "G22")   // J2:16 → U2:16 → G22
  }

  test("direct FPGA pin passes through unchanged") {
    val asm = SystemAssembly.qmtechWithDb
    // SDRAM is on the FPGA board with direct pin references
    val sdram = asm.pinMapping("W9825G6JH6")
    assert(sdram("CLK") == "PIN_E22")  // direct, not via connector
    assert(sdram("DQ0") == "PIN_B25")
  }

  test("Alchitry Au V2 connector pin resolution") {
    val asm = SystemAssembly.alchitryAuV2WithIo
    // Io V2 seven segment via J4 connector
    val seg = asm.pinMapping("SEVEN_SEG_X4")
    assert(seg("A") == "J1")     // J4:9 → J1 (FPGA pin)
    assert(seg("B") == "N6")     // J4:3 → N6
    assert(seg("SEL0") == "P9")  // J4:4 → P9
    // Io V2 button via J4
    val btn = asm.pinMapping("BUTTON")
    assert(btn("btn0") == "J3")  // J4:24 → J3 (FPGA pin)
    // Io V2 DIP switch crossing to J5
    val dip = asm.pinMapping("DIP_SWITCH")
    assert(dip("dip11") == "R13")  // J5:18 → R13
    assert(dip("dip16") == "T10")  // J5:4 → T10
  }

  test("Au V2 LED pin values match XDC") {
    val au = Board.AlchitryAuV2
    val leds = au.findDevice("LED").get.mapping
    assert(leds("led0") == "K13")
    assert(leds("led4") == "M15")  // was wrong (M16), fixed
    assert(leds("led7") == "P14")  // was wrong (N16), fixed
  }

  test("unresolvable connector reference returns None") {
    val asm = SystemAssembly.alchitryAuV2  // standalone, no Io
    assert(asm.resolvePin("J4:3").contains("N6"))   // valid connector pin
    assert(asm.resolvePin("J4:1").isEmpty)           // GND pin, not in map
    assert(asm.resolvePin("J6:1").isEmpty)            // nonexistent connector
  }

  // ==========================================================================
  // PinResolver.devicePins tests
  // ==========================================================================

  test("devicePins resolves UART from devicePart") {
    import jop.generate.PinResolver
    val config = JopConfig.ep4cgx150Serial
    val pins = PinResolver.devicePins(config.assembly, config.system.effectiveDevices)
    val pinMap = pins.map(p => p.verilogPort -> p.fpgaPin).toMap
    assert(pinMap("ser_txd") == "PIN_AD20")
    assert(pinMap("ser_rxd") == "PIN_AE21")
  }

  test("devicePins resolves full Wukong (UART + Eth + SD)") {
    import jop.generate.PinResolver
    val config = JopConfig.wukongFull
    val pins = PinResolver.devicePins(config.assembly, config.system.effectiveDevices)
    val pinMap = pins.map(p => p.verilogPort -> p.fpgaPin).toMap
    // UART on the on-board CH340N, the default for single-system Wukong builds
    // (JopConfig.wukongConsolePart). Briefly A5/A4 on 2026-08-23 while the DDR3
    // presets were pinned to J11 -> Pico uart0; both connectors are physically
    // available and the choice is now a per-setup override (`uart=PICO_UART0`)
    // rather than a property of the memory type. ConstraintDriftTest is what
    // keeps this and wukong_ddr3_base.xdc from disagreeing again.
    assert(pinMap("ser_txd") == "E3")
    assert(pinMap("ser_rxd") == "F3")
    // Ethernet GMII
    assert(pinMap("e_gtxc") == "U1")
    assert(pinMap("e_mdc") == "H2")
    assert(pinMap("e_txd[7]") == "K1")  // GMII 8-bit
    // SD Native
    assert(pinMap("sd_clk") == "L4")
    assert(pinMap("sd_cmd") == "J8")
  }

  test("devicePins resolves all peripherals for wukongFull") {
    import jop.generate.PinResolver
    val config = JopConfig.wukongFull
    val pins = PinResolver.devicePins(config.assembly, config.system.effectiveDevices)
    val pinMap = pins.map(p => p.verilogPort -> p.fpgaPin).toMap
    // UART + Ethernet (GMII) + SD Native all resolved
    assert(pinMap.contains("ser_txd"))
    assert(pinMap.contains("e_gtxc"))
    assert(pinMap.contains("sd_clk"))
    assert(pins.size > 30)  // UART(2) + GMII(~20) + SD(7) = ~29 pins
  }

  // THE MAC'S RECEIVE BUFFER (2026-11-10). At 2 KB, one full-size frame, the
  // second of two frames that arrived back to back was dropped: they come
  // 12 us apart at 1000 Mb/s and 123 us at 100, and the CPU takes
  // milliseconds to read one out. A host's TCP sends segments in pairs, and
  // a lost one came back only after a retransmit timeout of 200 ms or more.
  // With 16 KB the i9+'s gigabit preset went from 20.8 to 63 kB/s of TCP
  // echo with no retransmits; the EP4CGX150's NetTest at 100 Mb/s had
  // counted the drops too (Dr=7, item 166).
  test("every preset with Ethernet buffers 16 KB of received frames") {
    // Found as BramBuildTest finds them: there is no registry.
    val eth = for {
      m <- JopConfig.getClass.getMethods.toSeq
      if m.getParameterCount == 0 && m.getReturnType == classOf[JopConfig]
      sys <- m.invoke(JopConfig).asInstanceOf[JopConfig].systems
      dev <- sys.effectiveDevices.values if dev.deviceType == DeviceType.Ethernet
    } yield m.getName -> DeviceType.Ethernet.rxBufferBytes(dev.params)
    for (p <- Seq("wukongFull", "wukongSdrFull", "ae115fbDdr2Eth", "ep4cgx150DbFull",
        "xc7a100tDbMii", "colorlightDbI5Eth", "colorlightDbI9PlusEth"))
      assert(eth.exists(_._1 == p), s"$p is not among the Ethernet presets found: ${eth.map(_._1)}")
    val small = eth.filter(_._2 < 16 * 1024)
    assert(small.isEmpty, s"less than 16 KB: ${small.mkString(", ")}")
  }

  // 1 Gb/s IS KNOWN BAD ON BOTH QMTECH CORE MODULES (status items 166, 170).
  // On the EP4CGX150 its RX clock picks up an extra edge when six or more RXD
  // lines rise together; on the XC7A100T + DB_FPGA V5 the PHY drops its link
  // whenever many RXD lines switch at once. Both run Ethernet as MII at
  // 100 Mb/s by the owner's decision; only the named presets keep GMII, to
  // reproduce each fault. A new GMII preset on either module is refused here.
  test("Ethernet on the QMTECH core modules is MII, except the named 1 Gb/s reproducers") {
    val reproducers = Set("ep4cgx150DbV5Eth", "xc7a100tDbEth")
    val modules = Set(Board.QmtechEP4CGX150.name, Board.QmtechXC7A100T.name)
    val onModules = for {
      m <- JopConfig.getClass.getMethods.toSeq
      if m.getParameterCount == 0 && m.getReturnType == classOf[JopConfig]
      cfg = m.invoke(JopConfig).asInstanceOf[JopConfig]
      if modules(cfg.assembly.fpgaBoard.name)
      sys <- cfg.systems
      dev <- sys.effectiveDevices.values if dev.deviceType == DeviceType.Ethernet
    } yield m.getName -> (dev.params.getOrElse("gmii", false) == true)
    assert(onModules.map(_._1).toSet.intersect(reproducers) == reproducers,
      s"the reproducers were not found among: ${onModules.map(_._1)}")
    assert(onModules.exists(p => !p._2), "no MII preset found on the modules -- the check would be vacuous")
    val gmii = onModules.collect { case (n, true) if !reproducers(n) => n }
    assert(gmii.isEmpty, s"GMII on a QMTECH core module (1 Gb/s is known bad there, items 166/170): ${gmii.mkString(", ")}")
  }

  // A PRESET MAY ASK FOR THE STACK CACHE on an SDR board whose default is off
  // (status item 67), and gets the spill region with it -- the region follows
  // the decision, not the board, or a cache would spill into a region nobody
  // reserved. No shipped EP4CGX150 preset asks: on `ep4cgx150DbFull` the cache
  // ran DoAll, DeepAll and the TCP/IP stack on the board, but cost 3.3 k LE and
  // the 80 MHz margin (2 of 5 fitter seeds failed setup), so it stays off.
  test("an SDR preset that asks for the stack cache gets it and its spill region; the EP4CGX150 presets do not ask") {
    def built(c: JopConfig) = c.builtCoreConfig(c.system, c.system.coreConfig)
    val base = JopConfig.ep4cgx150DbFull
    val s = base.system
    val asked = base.copy(systems = Seq(s.copy(coreConfig = s.coreConfig.copy(useStackCache = true,
      memConfig = s.coreConfig.memConfig.copy(stackRegionWordsPerCore = 8192)))))
    val a = built(asked)
    assert(a.useStackCache, "an SDR preset that asks for the stack cache builds none")
    assert(a.memConfig.stackRegionWordsPerCore > 0, "an SDR preset's stack cache has no spill region")
    for ((name, c) <- Seq("ep4cgx150DbFull" -> JopConfig.ep4cgx150DbFull,
                          "ep4cgx150Serial" -> JopConfig.ep4cgx150Serial,
                          "ep4cgx150Smp 4" -> JopConfig.ep4cgx150Smp(4))) {
      val b = built(c)
      assert(!b.useStackCache, s"$name builds a stack cache (item 67: it costs this board its 80 MHz margin)")
      assert(b.memConfig.stackRegionWordsPerCore == 0, s"$name reserves a spill region")
    }
  }
}
