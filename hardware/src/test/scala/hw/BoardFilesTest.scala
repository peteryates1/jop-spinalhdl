// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw

import java.io.File

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._

/** The board files' reader (status item 220, step 3.7): what a file says is what
  * the design gets, and what it cannot mean is refused, saying where. */
class BoardFilesTest extends AnyFunSuite {
  private val text = """
    fpga = "LFE5U-25F-6BG381C"
    led-active-high = true
    config-voltage = 2.5
    [port-pulls]
    reset_n = "up"
    e_mdio = "keeper"
    [port-io-standards]
    led = "LVCMOS25"
    [parked-pins]
    sdram_CKE = "SODIMM:57"
    [clocks]
    CLK25M = { mhz = 25, pin = "P3" }
    CLK24M576 = { mhz = 24.576, pin = "P4" }
    [connectors.J1]
    3 = "A3"
    12 = "B12"
    [[devices]]
    part = "RAM"
    role = "sdr"
    count = 2
    [devices.pins]
    CLK = "C1"
    DQ = ["D0", "D1", "D2"]
    [[devices]]
    part = "LED"
    """

  test("a file's values are the board's") {
    assert(BoardFiles.parseBoard("b", text) == Board("b",
      fpga = Some(FpgaDevice.LFE5U25F), ledActiveHigh = true, configVoltage = Some(BigDecimal("2.5")),
      portPulls = Map("reset_n" -> PortPull.Up, "e_mdio" -> PortPull.Keeper),
      portIoStandards = Map("led" -> IoStandard.Lvcmos25),
      parkedPins = Map("sdram_CKE" -> "SODIMM:57"),
      clocks = Seq(BoardClock("CLK25M", 25 MHz, "P3"), BoardClock("CLK24M576", 24.576 MHz, "P4")),
      connectors = Map("J1" -> Map(3 -> "A3", 12 -> "B12")),
      devices = Seq(
        BoardDevice("RAM", Some("sdr"), 2, Map("CLK" -> "C1", "DQ0" -> "D0", "DQ1" -> "D1", "DQ2" -> "D2")),
        BoardDevice("LED"))))
  }

  test("what a file leaves out has its class's default") {
    assert(BoardFiles.parseBoard("b", "") == Board("b"))
  }

  test("a small map keeps the file's order, which the constraints' lines follow") {
    for (names <- Seq("d", "a", "c", "b").permutations)
      assert(BoardFiles.parseBoard("b", names.map(n => s"$n = \"up\"").mkString("[port-pulls]\n", "\n", ""))
        .portPulls.keys.toSeq == names)
  }

  /** The refusal for `text` with `from` changed `to`, which must name the file. */
  private def refused(from: String, to: String, says: String*): Unit = {
    assert(text.contains(from), from)
    val e = intercept[IllegalArgumentException](BoardFiles.parseBoard("b", text.replace(from, to)))
    for (s <- "boards/b.toml: " +: says) assert(e.getMessage.contains(s), e.getMessage)
  }

  test("a key nothing reads is refused, at every level") {
    refused("led-active-high", "led-active-hi", "led-active-hi")
    refused("role = \"sdr\"", "rolle = \"sdr\"", "devices[0]", "rolle")
    refused("pin = \"P4\"", "pin = \"P4\", mzh = 1", "clocks.CLK24M576", "mzh")
  }

  test("a value of the wrong kind, or a name that is not one, is refused") {
    refused("led-active-high = true", "led-active-high = \"yes\"", "led-active-high", "true or false")
    refused("LFE5U-25F-6BG381C", "LFE5U-25F-5BG381C", "LFE5U-25F-5BG381C", "LFE5U-25F-6BG381C")
    refused("\"keeper\"", "\"keep\"", "keep", "keeper")
    refused("LVCMOS25", "LVCMOS24", "LVCMOS24", "LVCMOS25")
    refused("mhz = 25,", "mhz = \"25\",", "clocks.CLK25M.mhz", "a number")
    refused("mhz = 25, ", "", "clocks.CLK25M", "mhz must be given")
    refused("12 = \"B12\"", "PIN12 = \"B12\"", "connectors.J1", "PIN12")
    refused("part = \"RAM\"", "", "devices[0]", "part must be given")
    refused("\"D2\"]", "2]", "devices[0].pins.DQ", "a bus of pins")
    refused("CLK = \"C1\"", "DQ1 = \"C1\"", "devices[0].pins", "DQ1 given twice")
    refused("[port-pulls]", "[port-pulls", "line")
  }

  test("an assembly is its boards, by name") {
    val a = BoardFiles.parseAssembly("a", """
      boards = ["base", "core"]
      led-board = "base"
      mating = { J2 = "U5", J3 = "U4" }
      """, n => Board(n, fpga = if (n == "core") Some(FpgaDevice.XC7A50T) else None))
    assert(a.boards.map(_.name) == Seq("base", "core") && a.fpgaBoard.name == "core" && a.ledBoard.contains("base"))
    assert(a.connectorMating.toSeq == Seq("J2" -> "U5", "J3" -> "U4"))
    val e = intercept[IllegalArgumentException](BoardFiles.parseAssembly("a", "boards = [\"colorlight-i6\"]", Board.named))
    for (s <- Seq("boards/assemblies/a.toml", "colorlight-i6", "colorlight-i5")) assert(e.getMessage.contains(s), e.getMessage)
  }

  test("every file is one the build found, and reads") {
    def names(d: File) = d.listFiles.toSeq.map(_.getName).filter(_.endsWith(".toml")).map(_.stripSuffix(".toml")).sorted
    assert(names(new File("boards")) == Board.all.map(_.name).sorted && Board.all.size >= 15)
    assert(names(new File("boards/assemblies")) == SystemAssembly.all.map(_.name).sorted && SystemAssembly.all.size >= 14)
  }

  test("an unknown board or assembly is refused with the known ones") {
    for ((f, known) <- Seq[(String => Any, String)](
           (n => Board.named(n), "colorlight-i9plus"), (n => SystemAssembly.named(n), "colorlight-db-i5"))) {
      val e = intercept[IllegalArgumentException](f("colorlight-i6"))
      assert(e.getMessage.contains("colorlight-i6") && e.getMessage.contains(known), e.getMessage)
    }
  }
}
