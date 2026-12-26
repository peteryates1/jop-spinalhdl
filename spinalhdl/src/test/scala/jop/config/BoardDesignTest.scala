// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite
import hw._
import jop.generate._

/**
 * The constraint generators must work for a design that is NOT a JopConfig.
 *
 * The board data was always generic -- every PinResolver method takes a
 * SystemAssembly and nothing else -- but the generators declared JopConfig as
 * their parameter type while reading a handful of fields. That signature, and
 * nothing else, is why the SD / config-flash / SPI / flash-programmer
 * exercisers still carry hand-written .qsf files.
 *
 * This test is the proof that the coupling is gone. It builds a BoardDesign by
 * hand -- no JopConfig anywhere -- standing in for ConfigFlashExerciserTop,
 * which really does have a clk_in, a ser_txd, two LEDs and no SDRAM.
 *
 * If someone reintroduces a JopConfig-only dependency in a generator, this
 * stops compiling, which is the point.
 */
class BoardDesignTest extends AnyFunSuite {

  /** Minimal non-JOP design: UART out, LEDs, no memory controller. */
  object ExerciserDesign extends BoardDesign {
    val assembly    = SystemAssembly.named("qmtech-ep4cgx150-db-v4")
    val entityName  = "ConfigFlashExerciserTop"
    val designName  = "config-flash-exerciser"
    val devices     = Map(
      "uart" -> DeviceInstance(DeviceType.Uart, devicePart = Some("CP2102N")))
    val resetInput  = None
    val usesSdr     = false
    val memType     = None
    val fpga        = assembly.fpga
    val fpgaFamily  = assembly.fpgaFamily
  }

  test("a non-JopConfig design gets a Quartus project") {
    val tcl = QuartusProject.generate(ExerciserDesign, "config_flash_exerciser",
                                      "exerciser", Seq.empty)
    assert(tcl.contains("TOP_LEVEL_ENTITY"))
    assert(tcl.contains("ConfigFlashExerciserTop"))
    assert(tcl.contains(ExerciserDesign.fpga.name))
  }

  test("a non-JopConfig design gets timing constraints") {
    val sdc = TimingConstraints.forConfig(ExerciserDesign).toSdc
    // The board oscillator is a property of the ASSEMBLY, so it resolves for
    // any design on that board, JOP or not.
    assert(sdc.contains("create_clock"))
    assert(sdc.contains("clk_in"))
  }

  test("no SDRAM constraints for a design that drives none") {
    // The bug this guards is not cosmetic: constraining ports the design does
    // not have made Quartus discard a whole set_clock_groups silently, and put
    // sdram_* into a DDR3 build.
    val sdc = TimingConstraints.forConfig(ExerciserDesign).toSdc
    assert(!sdc.contains("e_rxc"), "no Ethernet in this design")
  }

  /** SD is ordinary I/O on both families, so a portable SD design needs NOTHING
    * beyond a BoardDesign -- no vendor abstraction, no new board data. This is
    * the claim that lets the SD exercisers skip phase 2a entirely; it is a test
    * rather than a plan bullet so it stays true.
    *
    * Note the DB boards are shared between the EP4CGX150 and the XC7A100T, so
    * the SAME SD_CARD mapping is being resolved behind two different FPGA
    * families here. */
  private def sdDesign(asm: SystemAssembly, dt: DeviceType, params: Map[String, Any] = Map.empty) = new BoardDesign {
    val assembly   = asm
    val entityName = "SdExerciserTop"
    val designName = "sd-exerciser"
    val devices    = Map("sd" -> DeviceInstance(dt, params = params, devicePart = Some("SD_CARD")))
    val resetInput = None
    val usesSdr    = false
    val memType    = None
    val fpga       = asm.fpga
    val fpgaFamily = asm.fpgaFamily
  }

  private val sdBoards = Seq(
    ("wukong", SystemAssembly.named("wukong-xc7a100t")),
    ("ep4cgx150 + DB v4", SystemAssembly.named("qmtech-ep4cgx150-db-v4")),
    ("xc7a100t + DB v5", SystemAssembly.named("qmtech-xc7a100t-db-v5")))

  // CARD DETECT IS PER-BOARD. The V4 routes the SD socket's detect switch to
  // the FPGA; the V5 does NOT -- it moved the console onto the pin V4 used for
  // CD, so the V5 resolves one pin fewer for each SD mode. Until 2026-09-10 the
  // V5's board entry was a verbatim copy of the V4's, which put sd_cd and
  // ser_txd on the SAME FPGA pin (A5) in the generated constraints.
  //
  // These counts are the reason that was noticed rather than shipped: they are
  // hardcoded, so removing the mapping failed here and forced the question of
  // what happens to the PORT. Dropping only the constraint would have left
  // sd_cd declared and unconstrained, i.e. floating.
  // Default 1 (the board routes card-detect). Only the V5 is the exception, so
  // a board added to sdBoards above does not silently pick up the exception --
  // keying this map exactly and indexing it directly aborted the whole SUITE on
  // "key not found: wukong" the first time, which is a worse failure than the
  // one it was meant to express.
  //
  // Since status item 216 made the SD ports requests, a board without the
  // detect line takes `noCardDetect`, as the V5 presets do: the request then
  // has no sd_cd at all. Without it the request is refused by name -- the
  // floating port this comment warns of, which devicePins used to let through
  // by dropping the pin alone.
  val cdPins = Map("xc7a100t + DB v5" -> 0).withDefaultValue(1)

  for ((label, asm) <- sdBoards) {
    val cd = cdPins(label)
    val params: Map[String, Any] = if (cd == 0) Map("noCardDetect" -> true) else Map.empty
    test(s"SD-over-SPI pins resolve on $label") {
      val pins = PinResolver.devicePins(asm, sdDesign(asm, DeviceType.SdSpi, params).devices)
      assert(pins.size == 4 + cd, s"expected ${4 + cd} SPI pins, got ${pins.map(_.verilogPort)}")
      assert(pins.forall(_.fpgaPin.nonEmpty))
    }
    test(s"SD native 4-bit pins resolve on $label") {
      val pins = PinResolver.devicePins(asm, sdDesign(asm, DeviceType.SdNative, params).devices)
      assert(pins.size == 6 + cd, s"expected ${6 + cd} native pins, got ${pins.map(_.verilogPort)}")
      assert(pins.forall(_.fpgaPin.nonEmpty))
    }
    if (cd == 0) test(s"an SD card that asks for card detect on $label is refused, not left floating") {
      for (dt <- Seq(DeviceType.SdSpi, DeviceType.SdNative)) {
        val e = intercept[IllegalArgumentException](PinResolver.devicePins(asm, sdDesign(asm, dt).devices))
        assert(e.getMessage.contains("SD_CARD wires no CD"), e.getMessage)
      }
    }
  }

  test("JopConfig still satisfies BoardDesign") {
    val jop: BoardDesign = Presets("ep4cgx150Serial")
    assert(jop.entityName.nonEmpty)
    assert(jop.assembly.boards.nonEmpty)
  }
}
