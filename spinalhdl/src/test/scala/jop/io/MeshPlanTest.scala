// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import org.scalatest.funsuite.AnyFunSuite

/**
 * The cluster carrier's mesh pin plan, as ONE design for every socket reads it.
 *
 * The designer's table (plan/mesh_pads.csv) lists each socket's 36 mesh pads by
 * port and direction: 24 six-pin groups. They collapse into ten BUNDLES, each
 * with one clock pin and one role per pin in every socket that uses it, so the
 * only thing a socket changes is a bundle's direction -- which the bitstream
 * can set from the socket straps at run time.
 *
 * `expected` is that table, written out by hand from the plan (status item
 * 178): a plan revision that changes it fails here first, before any build.
 */
class MeshPlanTest extends AnyFunSuite {

  lazy val plan = MeshPlan.load()

  // clock pin -> (pins in line order CLK, D0, D1, D2, D3, FR; node -> (port, TX?))
  val expected: Map[Int, (Seq[Int], Map[Int, (Int, Boolean)])] = Map(
    58  -> (Seq(58, 60, 62, 64, 66, 68),       Map(0 -> (2, true), 1 -> (2, true), 2 -> (2, false), 3 -> (2, false))),
    88  -> (Seq(88, 74, 76, 78, 80, 70),       Map(0 -> (2, false), 1 -> (2, false), 2 -> (2, true), 3 -> (2, true))),
    90  -> (Seq(90, 84, 112, 86, 104, 110),    Map(0 -> (1, true), 3 -> (1, true))),
    92  -> (Seq(92, 94, 96, 98, 100, 102),     Map(0 -> (1, false), 3 -> (1, false))),
    91  -> (Seq(91, 93, 95, 97, 99, 101),      Map(1 -> (1, true), 2 -> (1, true))),
    89  -> (Seq(89, 83, 111, 85, 103, 109),    Map(1 -> (1, false), 2 -> (1, false))),
    164 -> (Seq(164, 160, 162, 166, 168, 170), Map(0 -> (3, true), 3 -> (3, false))),
    192 -> (Seq(192, 172, 174, 176, 178, 180), Map(0 -> (3, false), 3 -> (3, true))),
    131 -> (Seq(131, 123, 125, 127, 129, 133), Map(1 -> (3, true), 2 -> (3, false))),
    143 -> (Seq(143, 135, 137, 139, 141, 145), Map(1 -> (3, false), 2 -> (3, true))))

  test("the 24 socket/port/direction groups are ten bundles, with one role per pin") {
    val got = plan.bundles.map { b =>
      b.clk.pin -> (b.lines.map(_.pin), b.uses.map { case (n, u) => n -> (u.port, u.tx) })
    }.toMap
    assert(got == expected)
    assert(plan.bundles.map(_.lines.map(_.role)).distinct == Seq(MeshPlan.roles))
  }

  test("every socket has exactly one TX and one RX bundle on each port") {
    for (n <- 0 to 3; k <- 1 to 3) {
      assert(plan.bundles.count(_.uses.get(n).contains(MeshUse(k, tx = true))) == 1, s"node $n port $k TX")
      assert(plan.bundles.count(_.uses.get(n).contains(MeshUse(k, tx = false))) == 1, s"node $n port $k RX")
    }
  }

  test("every bundle that is ever an RX has its clock on the P side of a clock-capable pair") {
    val rx = plan.bundles.filter(_.canRx)
    assert(rx.size == 8)
    for (b <- rx) assert(b.clk.function.matches("""IO_L\d+P_T\d_[MS]RCC_\d+"""), s"${b.name}: ${b.clk}")
  }

  test("the bundles share no pin, and the carrier's own pins are in none of them") {
    val pins = plan.bundles.flatMap(_.lines.map(_.pin))
    assert(pins.size == 60 && pins.distinct.size == 60)
    for ((name, pin) <- plan.carrierPins) assert(!pins.contains(pin), s"$name on SODIMM $pin")
  }

  // plan/straps.csv is the PCB netlist's strap wiring; the design's strap pins
  // come from it, so this is where a PCB that mis-straps a socket fails.
  test("each socket's straps, as the PCB wires them, read as its node through the FPGA's pull-ups") {
    val straps = MeshPlan.loadStraps()
    for (n <- 0 to 3) {
      def level(signal: String) = {
        val s = straps.filter(s => s.node == n && s.signal == signal)
        assert(s.size == 1, s"U${n + 1} $signal: ${s.size} straps")
        if (s.head.tie == "open") 1 else 0
      }
      assert(level("strap_carrier_n") == 0, s"U${n + 1} does not ground the presence strap")
      assert(2 * level("strap_node[1]") + level("strap_node[0]") == n, s"U${n + 1} reads as another node")
    }
    assert(plan.carrierPins.filter(_._1.startsWith("strap")) ==
      Seq("strap_carrier_n" -> 120, "strap_node[0]" -> 122, "strap_node[1]" -> 124))
  }

  // plan/uart.csv is the PCB netlist's UART wiring: on each socket the RP2350B
  // drives one pin, through its series resistor, and the FPGA the other.
  test("each socket's UART, as the PCB wires it: the FPGA receives on the pin the RP2350B drives") {
    val rows = MeshPlan.readCsv(s"${MeshPlan.dir}/uart.csv")
    assert(rows.size == 8)
    val pins = plan.carrierPins.toMap
    for (r <- rows) {
      val signal = if (r("driver") == "RP2350B") "uart_rx" else "uart_tx"
      assert(pins(signal) == r("pin").toInt, s"${r("socket")} ${r("net")} is driven by the ${r("driver")}")
    }
    assert(plan.carrierPins.filter(_._1.startsWith("uart")) == Seq("uart_tx" -> 198, "uart_rx" -> 197))
  }

  test("a socket whose UART runs the other way is refused: one bitstream serves all four") {
    import java.nio.file.{Files, Paths}
    val tmp = Files.createTempDirectory("MeshPlanTest")
    for (f <- Seq("pads.csv", "mesh_pads.csv", "straps.csv"))
      Files.copy(Paths.get(MeshPlan.dir, f), tmp.resolve(f))
    val swapped = Files.readAllLines(Paths.get(MeshPlan.dir, "uart.csv")).toArray.map {
      case "U1,197,U1_TX,RP2350B" => "U1,197,U1_TX,FPGA"
      case "U1,198,U1_RX,FPGA"    => "U1,198,U1_RX,RP2350B"
      case line                   => line
    }
    Files.write(tmp.resolve("uart.csv"), swapped.mkString("", "\n", "\n").getBytes)
    val e = intercept[IllegalArgumentException](MeshPlan.load(tmp.toString))
    assert(e.getMessage.contains("UART"), e.getMessage)
  }

  test("every mesh net joins a TX line to the same line of its peer's RX bundle, on the same port") {
    val nets = MeshPlan.loadNets()
    assert(nets.size == 72)
    for (net <- nets) {
      val (sb, sRole) = plan.lineAt(net.srcPin)
      val (db, dRole) = plan.lineAt(net.dstPin)
      val su = sb.uses(net.src)
      val du = db.uses(net.dst)
      assert(su.tx && !du.tx, net)
      assert(su.port == du.port && sRole == dRole, net)
      assert((net.src ^ net.dst) == su.port, net)
    }
  }
}
