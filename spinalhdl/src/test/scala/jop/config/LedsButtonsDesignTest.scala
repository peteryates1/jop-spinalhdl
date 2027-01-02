// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2027 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import java.nio.file.{Files, Paths}

import org.scalatest.funsuite.AnyFunSuite

import hw.SystemAssembly
import hw.binding.PinBinding
import jop.generate.{BuildLayout, ConstGenerator, PinResolver, PlatformLibrary}

/**
 * The switches `leds` and `buttons`: the board's lights that the design leaves, and its
 * buttons, as devices. What a board offers is tried on every preset.
 *
 * PROVED RED 2027-01-02, one change for each test: the heartbeat given to the program; a
 * button declared on a light's pin; no look at what has the pin already; the lights' level
 * not turned round; 10 ms of 100 MHz whatever the clock; the type's constants beside those
 * of a Gpio called `leds`; the two shown among the devices as well.
 */
class LedsButtonsDesignTest extends AnyFunSuite {
  private val switches = Seq("leds", "buttons")
  private def tried(name: String, args: String*): Either[String, JopConfig] =
    try Right(Presets(name, args: _*)) catch { case e: IllegalArgumentException => Left(e.getMessage.stripPrefix("requirement failed: ")) }
  private def refused(name: String, args: String*): String = tried(name, args: _*).swap.getOrElse(fail(s"$name ${args.mkString(" ")} was not refused"))
  /** Of the switch's device, not of a Gpio that ep4cgx150TwoGpio calls `leds`. */
  private def count(c: JopConfig, device: String) =
    c.systems.head.devices.get(device).filter(_.deviceType.key == device).map(_.int("count"))

  /** Each board's, as its documents have them: lights that are left, and buttons. Two
    * cores take a light more, so it is the design with one core. */
  private val boards: Map[String, (Int, Int)] = Map(
    "a-e115fb" -> (2, 1), "alchitry-au-v2" -> (6, 0), "colorlight-db-i5" -> (6, 0), "colorlight-db-i9plus" -> (6, 0),
    "colorlight-i5" -> (0, 0), "cyc5000" -> (6, 1), "max1000" -> (6, 1), "qmtech-ep4cgx150-db-v4" -> (5, 6),
    "qmtech-ep4cgx150-db-v5" -> (0, 1), "qmtech-xc7a100t-db-v5" -> (0, 0), "qmtech-xc7k325t" -> (1, 1),
    "wukong-xc7a100t" -> (0, 1), "wukong-xc7a100t-dual" -> (0, 0))

  test("every preset has its board's, or is told why not") {
    val seen = scala.collection.mutable.Set[String]()
    for ((name, plain) <- AllConfigs.presets; board = plain.assembly.name; (lights, buttons) = boards(board)) {
      for ((switch, n) <- Seq("leds" -> lights, "buttons" -> buttons)) tried(name, switch) match {
        case Right(c) =>
          seen += s"$board $switch"
          if (plain.systems.head.cpuCnt == 1 || switch == "buttons") assert(count(c, switch).contains(n), s"$name $switch")
        case Left(why) =>
          assert(why.startsWith(s"$switch: "), s"$name: $why")
          assert(n == 0 || plain.systems.size > 1 || plain.systems.head.cpuCnt > 1 || plain.systems.head.devices.contains(switch), s"$name: $why")
      }
    }
    for ((board, (lights, buttons)) <- boards) {
      assert(seen(s"$board leds") == lights > 0, board)
      assert(seen(s"$board buttons") == buttons > 0, board)
    }
  }

  test("each is on a pin of its own, which the board has for it") {
    var checked = 0
    for ((name, plain) <- AllConfigs.presets; args = switches.filter(tried(name, _).isRight) if args.nonEmpty) {
      val c = Presets(name, args: _*)
      val a = c.assembly
      val all = PinResolver.bindings(c)
      def of(port: String): Seq[PinBinding] = all.filter(_.port.startsWith(port + "["))
      val balls = all.map(_.ball)
      assert(balls.diff(balls.distinct).isEmpty, s"$name: two ports on ${balls.diff(balls.distinct).mkString(", ")}")
      // What was there stays where it was.
      assert(PinResolver.bindings(plain).toSet.subsetOf(all.toSet), name)
      val lit = a.boards.flatMap(_.devices).filter(_.part == "LED").flatMap(_.mapping.values).flatMap(a.resolvePin(_)).toSet
      val onBus = BoardLights(c).zipWithIndex.collect { case (BoardLights.OfProgram(i), bit) => i -> s"led[$bit]" }
      val mine = onBus.map { case (i, port) => i -> all.find(_.port == port).get.ball } ++
        of("leds").zipWithIndex.map { case (b, i) => onBus.size + i -> b.ball }
      for (n <- count(c, "leds")) {
        assert(mine.map(_._1).sorted == (0 until n), name)
        for ((i, ball) <- mine) assert(lit(ball), s"$name: light $i on $ball")
      }
      val buttons = a.boards.flatMap(_.devices).filter(_.part == "BUTTONS").flatMap(_.mapping.values).flatMap(a.resolvePin(_)).toSet
      assert(of("buttons").map(_.ball).toSet == (if (args.contains("buttons")) buttons else Set.empty), name)
      for (b <- of("buttons")) assert(!PinResolver.resetFpgaPin(a).contains(b.ball), s"$name: ${b.port} is the reset")
      checked += 1
    }
    assert(checked > 40, checked)
  }

  test("the program light and the heartbeat stay as they are") {
    for ((name, plain) <- AllConfigs.presets; c <- tried(name, "leds").toOption) {
      for ((was, is) <- BoardLights(plain).zip(BoardLights(c)))
        assert(was == is || was == BoardLights.Dark && is.isInstanceOf[BoardLights.OfProgram], s"$name: $was, $is")
      assert(!BoardLights(c).contains(BoardLights.Dark), name)
    }
  }

  test("more cores leave fewer lights") {
    assert(count(Presets("cyc5000Smp", "leds"), "leds").contains(6))
    assert(count(Presets("cyc5000Smp", "cores=5", "leds"), "leds").contains(3))
    val m = refused("cyc5000Smp", "cores=8", "leds")
    assert(m.startsWith("leds: ") && m.contains("all"), m)
  }

  test("a device of the preset's on the same pins is not pushed aside") {
    val m = refused("ep4cgx150TwoGpio", "leds")
    assert(m.startsWith("leds: ") && m.contains("already"), m)
    // Under another name it is the pins.
    val c = Presets("ep4cgx150TwoGpio")
    val s = c.systems.head
    val renamed = c.copy(systems = Seq(s.copy(devices = s.devices.map { case ("leds", d) => "lamps" -> d; case o => o })))
    val p = intercept[IllegalArgumentException](LedsOverride(renamed)).getMessage
    assert(p.startsWith("leds: ") && p.contains("lamps_0"), p)
  }

  test("two systems are refused, for nothing says whose they are") {
    for (s <- switches) assert(refused("wukongDualIndependent", s).matches(s"$s: .*2 systems.*"))
  }

  // ---- the hardware ----

  private def verilog(name: String, c: JopConfig): String = {
    val top = TopElaboration.elaborate(name, c, "LedsButtonsDesignTest")
    new String(Files.readAllBytes(Paths.get(BuildLayout.default.standaloneDir(s"LedsButtonsDesignTest-$name"), s"${top.definitionName}.v")))
  }
  private def port(v: String, name: String): Option[(String, Int)] =
    s"""(?m)^\\s*(input|output)\\s+(?:wire|reg)?\\s*(?:\\[(\\d+):0\\])?\\s+$name\\b""".r.findFirstMatchIn(v)
      .map(m => m.group(1) -> (Option(m.group(2)).fold(1)(_.toInt + 1)))

  test("the board's level for a light and a button, and 1 is lit and pressed") {
    // Lights of their own pins, lit by a 0, and buttons that are 0 when pressed.
    val v4 = verilog("v4", Presets("ep4cgx150Serial", "leds", "buttons"))
    assert(port(v4, "leds").contains("output" -> 5) && port(v4, "buttons").contains("input" -> 6))
    assert("""assign leds = \(~ \w*lights\b""".r.findFirstIn(v4).isDefined)
    assert("""pressed = \(~ buttons\)""".r.findFirstIn(v4).isDefined)
    // Lights of the design's `led`: lit by a 0 on the A-E115FB, by a 1 on the base boards;
    // on a Xilinx FPGA they come through a synchroniser.
    // The light at the FPGA's edge, as the program counts them, beginning after the design's own.
    for ((name, bits, by) <- Seq(("ae115fbDdr2", 2 to 3, "[!~] "), ("colorlightDbI5Sdram", 2 to 7, ""), ("colorlightDbI9PlusSdram", 1 to 6, ""))) {
      val v = verilog(name, Presets(name, "leds"))
      assert(port(v, "leds").isEmpty, name)
      for ((bit, i) <- bits.zipWithIndex) {
        val drivers = s"""led\\[$bit\\] = (.*);""".r.findAllMatchIn(v).map(_.group(1)).toSeq
        assert(drivers.size == 1 && drivers.head.matches(s"""\\(?$by\\w+\\[$i\\]\\)?"""), s"$name: light $i is $drivers")
      }
    }
  }

  test("a button is looked at once in 10 ms of the core's clock") {
    // 60 MHz, not a clock any default would be.
    val v = verilog("clock", Presets("ep4cgx150Serial", "mhz=60", "buttons"))
    assert(s"20'h${599999.toHexString}".r.findFirstIn(v).isDefined)
  }

  // ---- the Java ----

  private def constants(c: JopConfig): Map[String, String] =
    """(?m)^\tpublic static final \w+ (\w+) = ([^;]+);""".r.findAllMatchIn(ConstGenerator.generate(c)).map(m => m.group(1) -> m.group(2)).toMap

  test("the drivers are there with their devices, and the constants in every build but one") {
    val c = Presets("ep4cgx150Serial", "leds", "buttons")
    val k = constants(c)
    assert(k("HAS_LEDS") == "true" && k("LEDS_ON_LIGHTS_MASK") == "31" && k("INT_LEDS") == "-1")
    assert(k("HAS_BUTTONS") == "true" && k("BUTTONS_PRESSED_BUTTONS_MASK") == "63" && k("INT_BUTTONS").toInt > 0)
    def absent(c: JopConfig) = PlatformLibrary.absent(c).map(_._1).filter(_.matches(".*\\.(Leds|Buttons)"))
    assert(absent(c).isEmpty)
    val plain = Presets("ep4cgx150Serial")
    assert(constants(plain)("HAS_LEDS") == "false" && absent(plain).size == 2)
    // The one where a Gpio is called leds: the name is that one's.
    val two = Presets("ep4cgx150TwoGpio")
    assert(constants(two)("LEDS_OUT_PINS_MASK") == "31" && !ConstGenerator.drivers(two).exists(_.map.device == "Leds"))
    assert(absent(two) == Seq("com.jopdesign.hw.Buttons"))
  }

  // ---- the settings ----

  test("jop settings has a line for each, and says why not") {
    def row(name: String, key: String, args: String*) = SwitchSettings(name, args).find(_.setting.key == key).get
    for (s <- switches) {
      val off = row("ep4cgx150Serial", s)
      assert(off.now == SwitchSettings.Off && off.choices == Seq(SwitchSettings.On) && off.why.isEmpty, s)
      val on = row("ep4cgx150Serial", s, switches: _*)
      assert(on.now == SwitchSettings.On && on.usual == SwitchSettings.Off, s)
    }
    assert(row("wukongDdr3", "leds").why.contains("com.jopdesign.hw.Led"))
    assert(row("xc7a100tDbSerial", "buttons").why.contains("no button"))
    // Not a second time among the devices, where the Gpio on those lights still is.
    val both = SwitchSettings("ep4cgx150Serial", switches)
    assert(!both.exists(_.setting.key == "with:buttons"))
    val gpio = both.find(_.setting.key == "with:leds").get
    assert(gpio.now == SwitchSettings.Off && gpio.choices.isEmpty && gpio.why.contains("already"), gpio)
  }

  /** From what came with each: the schematic of the Au (its LEDs go to ground), the guides of the other two. */
  test("the lights of the Au V2, the MAX1000 and the CYC5000 are lit by a 1") {
    for (a <- Seq("alchitry-au-v2", "max1000", "cyc5000")) assert(SystemAssembly.named(a).ledActiveHigh, a)
  }

  test("a board's buttons are declared from 0 on, and none of them is the reset") {
    for (a <- SystemAssembly.all) {
      assert(a.buttons.distinct == a.buttons && a.buttons.forall(a.resolvePin(_).isDefined), a.name)
      assert(!a.buttons.flatMap(a.resolvePin(_)).exists(PinResolver.resetFpgaPin(a).contains), a.name)
    }
  }
}
