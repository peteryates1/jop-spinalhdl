// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw

import scala.io.Source

import org.scalatest.funsuite.AnyFunSuite

/**
 * OUR BOARDS AGAINST LITEX-BOARDS, PIN BY PIN (status item 216; step 2 of the
 * platform plan, docs/architecture/platform-roles-and-generic-layer.md).
 *
 * litex-boards describes almost every board here, written independently of
 * this repository. On 2026-12-22 the board layer was checked against it by
 * hand; this test is that check, run in CI.
 *
 * LITEX'S SIDE is a fixture, `hw/litex-boards-pins.tsv` in the test resources,
 * since CI has no checkout. hardware/scripts/litex_boards_pins.py extracts it
 * from litex-boards' Python, parsed as text, and records the commit. It holds
 * only the facts compared here; the script says what it leaves out and why.
 *
 * WHAT IS COMPARED. Each case pairs a board of ours with LiteX's description of
 * it: our connector pins, device pins and clocks with LiteX's connector pins,
 * IO resources and period constraints. Pairs follow the part, not the label:
 * where the two number things differently (the DB_FPGA's LEDs and digit
 * selects, the Colorlight PHYs) the case says so. A daughterboard's pins are
 * compared as header pins (J3:26), as both sides write them.
 *
 * WHAT IS ASSERTED, per case:
 *   - every pair agrees, unless a known difference claims it;
 *   - every known difference still holds exactly as stated, so one that
 *     goes away -- either side fixed -- fails until its entry is removed;
 *   - every fact of ours is compared, or `notInLitex` says why not, and every
 *     fixture fact is compared.
 * And over all: every board in `object Board` is compared or `noCounterpart`
 * says why not, and every board in the fixture is compared.
 *
 * KNOWN DIFFERENCES (`known`, each with its reason): LiteX's DB_FPGA VGA
 * colour bits are reversed, on the V4 and the V5; LiteX's V5 calls the PHY
 * reset, J3:26, int_n; the A-E115FB's A11 clock is 100 MHz here and 27 MHz
 * in LiteX; the i5's SDRAM data lines are numbered differently; the
 * EP4CGX150's SDRAM clock is E22 here and J23 in LiteX.
 *
 * NEW FACTS ARE A CHOICE. A device added to a compared board fails here until
 * it is paired with LiteX's (rerun the script if it left LiteX's out) or
 * `notInLitex` says why not; a new board, until it has a case or a
 * `noCounterpart` reason.
 *
 * PROVED RED 2026-12-24 on litex-boards a32bc4da. With `known` empty, five
 * cases failed on exactly the differences listed above: qmtech-ep4cgx150 on
 * W9825G6JH6.CLK, qmtech-fpga-db-v4 on 14 VGA colour pins (R2 and B2 sit on
 * the same pin either way), qmtech-fpga-db-v5 on those 14 and its reset
 * (plus "pin eth:0:int_n ... compared with nothing"), colorlight-i5 on 31
 * data lines (DQ30 is D14 either way), a-e115fb on "clock CLK100M Hz =
 * 100000000 here, clock clk27:0 = 27000000". Then, each scratch edit alone
 * and reverted, green between:
 *   - U5 pin 31 AF15 -> AF16 in Board.scala: "U5:31 = AF16 here, connector
 *     J2:31 = AF15 in litex-boards";
 *   - the V4 fixture's eth:0:rx_data[3] J3:38 -> J3:39: "RTL8211EG.RXD3 =
 *     J3:38 here, pin eth:0:rx_data[3] = J3:39 in litex-boards";
 *   - the A-E115FB's CLK100M at 27 MHz: "known difference 'the clock on A11
 *     ...' no longer holds: clock CLK100M Hz = 27000000 here (stated
 *     100000000) ...", and its reason;
 *   - the V5 fixture's int_n renamed rst_n, as if LiteX fixed it: "known
 *     difference 'LiteX's V5 calls the PHY reset int_n' is gone:
 *     RTL8211EG.RESET and pin eth:0:rst_n now agree", and its reason;
 *   - the i5's DQ0 B6 -> B7: "... no longer holds: here only B7, in
 *     litex-boards only B6";
 *   - a V4 BUTTON sw1 -> J3:7 added: "BUTTON.sw1 = J3:7 is compared with
 *     nothing in litex-boards, and notInLitex does not say why";
 *   - "RTL8211EG." added to the Wukong's notInLitex: "notInLitex lists
 *     'RTL8211EG.', which also covers facts that are compared";
 *   - cyc5000 dropped from noCounterpart: "cyc5000 is compared with nothing
 *     in litex-boards, and noCounterpart does not say why".
 * The script stops on a left-out entry that matches nothing ("pin nosuch:0"
 * added, "pin bbio:0" misspelt), and rerun on a32bc4da it writes the fixture
 * byte for byte.
 */
class LitexBoardsTest extends AnyFunSuite {
  import LitexBoardsTest._

  for (c <- cases)
    test(s"${c.board.name} agrees with litex-boards ${c.litex}") {
      val problems = check(c)
      val knowns = known.filter(_.board == c.board.name)
      val claimed = knowns.flatMap(_.natural).toSet
      val (pins, freqs) = c.pairs.partition(!_.litex.startsWith("clock "))
      def count(n: Int, one: String, many: String) = s"$n ${if (n == 1) one else many}"
      info(s"${count(pins.size, "pin", "pins")} and " +
        s"${count(freqs.size, "clock frequency", "clock frequencies")} compared, " +
        s"${count(c.pairs.count(claimed), "fact", "facts")} under " +
        count(knowns.size, "known difference", "known differences"))
      if (problems.nonEmpty)
        fail(s"\n${c.board.name} against litex-boards ${c.litex} (commit ${fixtureCommit.take(8)}):\n" +
          problems.map("  " + _).mkString("\n"))
    }

  test("every board is compared with litex-boards or says why not") {
    val ours = Board.all.map(_.name).sorted
    val compared = cases.flatMap(c => c.board.name +: c.via.map(_._2.name).toSeq).toSet
    val problems =
      ours.filterNot(n => compared(n) || noCounterpart.contains(n))
        .map(n => s"$n is compared with nothing in litex-boards, and noCounterpart does not say why") ++
      noCounterpart.keys.toSeq.sorted.filterNot(ours.contains).map(n => s"noCounterpart lists $n, which is not a board") ++
      noCounterpart.keys.toSeq.sorted.filter(compared).map(n => s"noCounterpart lists $n, which is compared")
    assert(ours.size > 10, s"found only ${ours.size} boards")
    if (problems.nonEmpty) fail(problems.mkString("\n", "\n", ""))
  }

  test("every board in the fixture is compared, and every known difference is on a compared board") {
    val litex = cases.map(_.litex)
    val boards = cases.map(_.board.name)
    val problems =
      fixture.keys.toSeq.sorted.filterNot(litex.contains).map(b => s"the fixture has $b, which no case compares") ++
      litex.filterNot(fixture.contains).map(b => s"a case compares $b, which the fixture does not have") ++
      litex.diff(litex.distinct).map(b => s"two cases compare $b") ++
      known.map(_.board).distinct.filterNot(boards.contains).map(b => s"a known difference names $b, which no case compares")
    if (problems.nonEmpty) fail(problems.mkString("\n", "\n", ""))
  }
}

object LitexBoardsTest {

  // ------------------------------------------------------------ the fixture

  private val resource = "/hw/litex-boards-pins.tsv"

  private lazy val lines: Seq[String] = {
    val in = getClass.getResourceAsStream(resource)
    require(in != null, s"$resource is not on the test classpath")
    val src = Source.fromInputStream(in, "UTF-8")
    try src.getLines().toList finally src.close()
  }

  /** The litex-boards commit the fixture was extracted from. */
  lazy val fixtureCommit: String =
    lines.collectFirst { case l if l.startsWith("# Commit: ") => l.stripPrefix("# Commit: ").trim }
      .getOrElse(throw new IllegalArgumentException(s"$resource names no commit"))

  /** LiteX's facts, board -> "kind key" -> value: "pin eth:0:rx_data[3]" ->
    * "J3:38", "connector J2:7" -> "AF24", "clock clk50:0" -> "50000000". */
  lazy val fixture: Map[String, Map[String, String]] = {
    val rows = lines.filterNot(l => l.startsWith("#") || l.trim.isEmpty)
    require(rows.headOption.contains("board\tkind\tkey\tvalue"), s"$resource: no header row")
    val facts = rows.tail.map { l =>
      l.split("\t", -1) match {
        case Array(b, kind, key, value) if Set("pin", "connector", "clock")(kind) && value.nonEmpty =>
          (b, s"$kind $key", value)
        case _ => throw new IllegalArgumentException(s"$resource: bad row: $l")
      }
    }
    val twice = facts.groupBy(f => (f._1, f._2)).collect { case (k, v) if v.size > 1 => k }
    require(twice.isEmpty, s"$resource gives these twice: ${twice.mkString(", ")}")
    facts.groupBy(_._1).map { case (b, fs) => b -> fs.map(f => f._2 -> f._3).toMap }
  }

  // ------------------------------------------------------------ our side

  private def bare(pin: String): String = pin.stripPrefix("PIN_")

  /** A board's facts: "U5:7" -> "AF24" (connector pin), "RTL8211EG.RESET" ->
    * "J3:26" (device pin), "clock CLK50M" -> "B14" and "clock CLK50M Hz" ->
    * "50000000". Altera's PIN_ prefix is dropped, as LiteX writes balls bare. */
  def boardFacts(b: Board): Map[String, String] = {
    val connectors = for ((c, m) <- b.connectors.toSeq; (p, ball) <- m.toSeq) yield s"$c:$p" -> bare(ball)
    val devices = for (d <- b.devices; (s, ref) <- d.mapping.toSeq) yield s"${d.part}.$s" -> bare(ref)
    val clocks = b.clocks.flatMap(c => Seq(
      s"clock ${c.name}" -> bare(c.pin),
      s"clock ${c.name} Hz" -> c.freq.toBigDecimal.toBigIntExact.map(_.toString).getOrElse(c.freq.toBigDecimal.toString)))
    val all = connectors ++ devices ++ clocks
    val twice = all.groupBy(_._1).collect { case (k, v) if v.size > 1 => k }
    require(twice.isEmpty, s"${b.name}: two facts named ${twice.mkString(", ")}")
    all.toMap
  }

  /** A case's facts of ours, with a `via` board's device pins resolved through
    * the assembly, keyed "<board>/<part>.<signal>". */
  def facts(c: Case): Map[String, String] =
    boardFacts(c.board) ++ c.via.toSeq.flatMap { case (asm, b) =>
      for (d <- b.devices; (s, ref) <- d.mapping.toSeq)
        yield s"${b.name}/${d.part}.$s" -> asm.resolvePin(ref).map(bare).getOrElse(s"(unresolved $ref)")
    }

  // ------------------------------------------------------------ the model

  /** A fact of ours and LiteX's for the same thing, compared for equality. */
  final case class Pair(ours: String, litex: String)

  /** A board of ours and LiteX's description of it. `via` is a board plugged
    * into it whose devices LiteX describes as part of it (the i5's ext board),
    * resolved through the assembly. `notInLitex`: prefixes of our facts that
    * LiteX does not describe, each with the reason. */
  final case class Case(board: Board, litex: String, pairs: Seq[Pair],
                        notInLitex: Map[String, String] = Map.empty,
                        via: Option[(SystemAssembly, Board)] = None)

  /** A difference between the two that is known and explained. It takes its
    * `natural` pairs out of the plain comparison and states what holds
    * instead, so a change on either side still fails: the difference going
    * away as much as a new one. */
  sealed trait Known {
    def board: String
    def what: String
    def reason: String
    def natural: Seq[Pair]
  }

  /** LiteX gives these pins to other names: compare `instead`. */
  final case class Renamed(board: String, what: String, reason: String,
                           natural: Seq[Pair], instead: Seq[Pair]) extends Known

  /** Both sides name the same fact and give it differently, as stated. */
  final case class Stated(board: String, what: String, reason: String,
                          pair: Pair, ours: String, litex: String) extends Known {
    require(ours != litex, s"$what: a stated difference must differ")
    def natural: Seq[Pair] = Seq(pair)
  }

  /** The same pins, numbered differently: compared as a set. */
  final case class Reordered(board: String, what: String, reason: String,
                             natural: Seq[Pair]) extends Known

  // ------------------------------------------------------------ the engine

  private def show(v: Option[String]) = v.getOrElse("(none)")

  def check(c: Case): Seq[String] = {
    val ours = facts(c)
    val lx = fixture.getOrElse(c.litex, Map.empty)
    val knowns = known.filter(_.board == c.board.name)
    val claimed = knowns.flatMap(_.natural).toSet
    def agrees(p: Pair) = ours.get(p.ours).exists(v => lx.get(p.litex).contains(v))
    def differs(p: Pair) = s"${p.ours} = ${show(ours.get(p.ours))} here, " +
      s"${p.litex} = ${show(lx.get(p.litex))} in litex-boards"
    val out = Seq.newBuilder[String]

    val twice = c.pairs.groupBy(identity).collect { case (p, v) if v.size > 1 => p }
    out ++= twice.map(p => s"pair $p listed twice")
    for (k <- knowns; p <- k.natural if !c.pairs.contains(p))
      out += s"known difference '${k.what}' claims $p, which this case does not compare"

    for (p <- c.pairs if !claimed(p) && !agrees(p)) out += differs(p)

    // A known difference that went away may be LiteX fixed or ours broken, so
    // the failure gives the entry's reason rather than say which.
    for (k <- knowns) {
      def gone = Seq(s"is gone: ${k.natural.map(p => s"${p.ours} and ${p.litex}").mkString(", ")} now agree")
      val (status, issues) = k match {
        case r: Renamed =>
          if (r.natural.forall(agrees)) ("", gone)
          else ("no longer holds: ", r.instead.filterNot(agrees).map(differs))
        case s: Stated =>
          val (o, l) = (ours.get(s.pair.ours), lx.get(s.pair.litex))
          if (o.contains(s.ours) && l.contains(s.litex)) ("", Nil)
          else ("no longer holds: ", Seq(s"${s.pair.ours} = ${show(o)} here (stated ${s.ours}), " +
            s"${s.pair.litex} = ${show(l)} in litex-boards (stated ${s.litex})"))
        case r: Reordered =>
          val a = r.natural.map(p => show(ours.get(p.ours))).sorted
          val b = r.natural.map(p => show(lx.get(p.litex))).sorted
          if (r.natural.forall(agrees)) ("", gone)
          else if (a == b) ("", Nil)
          else ("no longer holds: ", Seq(s"here only ${a.diff(b).mkString(" ")}, " +
            s"in litex-boards only ${b.diff(a).mkString(" ")}"))
      }
      if (issues.nonEmpty)
        out += s"known difference '${k.what}' $status${issues.mkString("; ")}. Its reason: ${k.reason}"
    }

    val extra = knowns.collect { case r: Renamed => r.instead }.flatten
    val comparedOurs = (c.pairs ++ extra).map(_.ours).toSet
    val comparedLitex = (c.pairs ++ extra).map(_.litex).toSet
    for ((k, v) <- ours.toSeq.sortBy(_._1) if !comparedOurs(k) && !c.notInLitex.keys.exists(k.startsWith))
      out += s"$k = $v is compared with nothing in litex-boards, and notInLitex does not say why"
    for (prefix <- c.notInLitex.keys.toSeq.sorted) {
      if (!ours.keys.exists(_.startsWith(prefix)))
        out += s"notInLitex lists '$prefix', which matches nothing of ours"
      if (comparedOurs.exists(_.startsWith(prefix)))
        out += s"notInLitex lists '$prefix', which also covers facts that are compared"
    }
    for ((k, v) <- lx.toSeq.sortBy(_._1) if !comparedLitex(k))
      out += s"$k = $v is in the fixture, but compared with nothing"
    out.result()
  }

  // ------------------------------------------------------------ pairs

  private def pin(ours: String, litex: String) = Pair(ours, s"pin $litex")

  /** A QMTECH core's header, pin for pin. LiteX names a core's headers after
    * the daughterboard's (J2, J3), whatever the core calls them. */
  private def header(ours: String, litex: String) =
    (7 to 60).map(n => Pair(s"$ours:$n", s"connector $litex:$n"))

  private def clock(ours: String, litex: String) =
    Seq(Pair(s"clock $ours", s"pin $litex"), Pair(s"clock $ours Hz", s"clock $litex"))

  /** ours0..ours(n-1) and litex[0]..litex[n-1]. */
  private def bus(ours: String, litex: String, n: Int) =
    (0 until n).map(k => pin(s"$ours$k", s"$litex[$k]"))

  private def sdr(part: String, addr: Int, dq: Int, dm: Int, csCke: Boolean): Seq[Pair] =
    Seq(pin(s"$part.CLK", "sdram_clock:0"), pin(s"$part.RAS_n", "sdram:0:ras_n"),
      pin(s"$part.CAS_n", "sdram:0:cas_n"), pin(s"$part.WE_n", "sdram:0:we_n")) ++
      bus(s"$part.BA", "sdram:0:ba", 2) ++ bus(s"$part.A", "sdram:0:a", addr) ++
      bus(s"$part.DQ", "sdram:0:dq", dq) ++ (0 until dm).map(k => pin(s"$part.DQM$k", s"sdram:0:dm[$k]")) ++
      (if (csCke) Seq(pin(s"$part.CS_n", "sdram:0:cs_n"), pin(s"$part.CKE", "sdram:0:cke")) else Nil)

  private def gmii(part: String, txClk: Boolean, colCrs: Boolean): Seq[Pair] =
    Seq(pin(s"$part.MDC", "eth:0:mdc"), pin(s"$part.MDIO", "eth:0:mdio"), pin(s"$part.RESET", "eth:0:rst_n"),
      pin(s"$part.GTX_CLK", "eth_clocks:0:gtx"), pin(s"$part.RX_CLK", "eth_clocks:0:rx"),
      pin(s"$part.TX_EN", "eth:0:tx_en"), pin(s"$part.TX_ER", "eth:0:tx_er"),
      pin(s"$part.RX_DV", "eth:0:rx_dv"), pin(s"$part.RX_ER", "eth:0:rx_er")) ++
      bus(s"$part.TXD", "eth:0:tx_data", 8) ++ bus(s"$part.RXD", "eth:0:rx_data", 8) ++
      (if (txClk) Seq(pin(s"$part.TX_CLK", "eth_clocks:0:tx")) else Nil) ++
      (if (colCrs) Seq(pin(s"$part.COL", "eth:0:col"), pin(s"$part.CRS", "eth:0:crs")) else Nil)

  private def rgmii(part: String, n: Int): Seq[Pair] =
    Seq(pin(s"$part.TXC", s"eth_clocks:$n:tx"), pin(s"$part.RXC", s"eth_clocks:$n:rx"),
      pin(s"$part.TX_CTL", s"eth:$n:tx_ctl"), pin(s"$part.RX_CTL", s"eth:$n:rx_ctl"),
      pin(s"$part.MDC", s"eth:$n:mdc"), pin(s"$part.MDIO", s"eth:$n:mdio"), pin(s"$part.RESET", s"eth:$n:rst_n")) ++
      bus(s"$part.TXD", s"eth:$n:tx_data", 4) ++ bus(s"$part.RXD", s"eth:$n:rx_data", 4)

  private val vgaColours = Seq("R" -> 5, "G" -> 6, "B" -> 5)

  private def vga: Seq[Pair] =
    Seq(pin("VGA.HS", "vga:0:hsync_n"), pin("VGA.VS", "vga:0:vsync_n")) ++
      vgaColours.flatMap { case (c, w) => bus(s"VGA.$c", s"vga:0:${c.toLowerCase}", w) }

  private def sd(cd: Boolean): Seq[Pair] =
    Seq(pin("SD_CARD.CLK", "sdcard:0:clk"), pin("SD_CARD.CMD", "sdcard:0:cmd")) ++
      bus("SD_CARD.DAT", "sdcard:0:data", 4) ++
      (if (cd) Seq(pin("SD_CARD.CD", "sdcard:0:cd")) else Nil)

  /** A DB_FPGA PMOD: LiteX lists its eight signals, pins 1-4 then 7-10. */
  private def pmod(ours: String, litex: String): Seq[Pair] =
    Seq(1, 2, 3, 4, 7, 8, 9, 10).zipWithIndex.map { case (p, i) => Pair(s"$ours.pin$p", s"connector $litex:$i") }

  // ------------------------------------------------------------ the cases

  /** The i9+ SODIMM pins LiteX leaves out, as we did until 2026-12-30. */
  private lazy val i9plusNotInLitex = Set(43, 45, 47) ++ (159 to 198)

  lazy val cases: Seq[Case] = Seq(
    Case(Board.named("qmtech-ep4cgx150"), "qmtech_ep4cgx150",
      // LiteX's J2 is the EP4CGX150's U5, its J3 U4.
      header("U5", "J2") ++ header("U4", "J3") ++ clock("CLK50M", "clk50:0") ++
        Seq(pin("BUTTONS.button0", "key:0"), pin("SWITCH.reset", "key:1"),
          pin("LED.led0", "user_led:0"), pin("LED.led1", "user_led:1"),
          pin("EPCS.NCS", "spiflash:0:cs_n"), pin("EPCS.DCLK", "spiflash:0:clk"),
          pin("EPCS.ASDO", "spiflash:0:mosi"), pin("EPCS.DATA0", "spiflash:0:miso")) ++
        sdr("W9825G6JH6", addr = 13, dq = 16, dm = 2, csCke = true)),

    Case(Board.named("qmtech-xc7a100t"), "qmtech_artix7_fgg676",
      // LiteX's J2 is the XC7A100T's U2, its J3 U4.
      header("U2", "J2") ++ header("U4", "J3") ++ clock("CLK50M", "clk50:0") ++
        Seq(pin("SWITCH.reset", "cpu_reset:0"), pin("LED.led0", "user_led:0"), pin("LED.led1", "user_led:1"))),

    Case(Board.named("qmtech-fpga-db-v4"), "qmtech_daughterboard",
      Seq(pin("CP2102N.TXD", "serial:0:tx"), pin("CP2102N.RXD", "serial:0:rx")) ++
        gmii("RTL8211EG", txClk = true, colCrs = false) ++ vga ++ sd(cd = true) ++
        Seq("A", "B", "C", "D", "E", "F", "G", "DP").zipWithIndex.map { case (s, k) =>
          pin(s"SEVEN_SEG.$s", s"seven_seg:0[$k]") } ++
        // The digit selects. The schematic's DIG_1, 2, 3 are J2_IO33, 27, 35
        // (commit 4d9d5859): LiteX counts from DIG_1, ours from DIG_3.
        Seq(pin("SEVEN_SEG.SEL0", "seven_seg_ctl:2"), pin("SEVEN_SEG.SEL1", "seven_seg_ctl:1"),
          pin("SEVEN_SEG.SEL2", "seven_seg_ctl:0")) ++
        // The same pins as a GPIO's: segments, decimal point, digit selects.
        (0 to 7).map(i => pin(s"SEVEN_SEG_GPIO.IO$i", s"seven_seg:0[$i]")) ++
        (0 to 2).map(i => pin(s"SEVEN_SEG_GPIO.IO${8 + i}", s"seven_seg_ctl:${2 - i}")) ++
        // Ours numbers the LEDs LED2-LED6, as the V4 document does; LiteX from 0.
        (2 to 6).map(n => pin(s"LED.led$n", s"user_led:${n - 2}")) ++
        (0 to 4).map(i => pin(s"LED_GPIO.IO$i", s"user_led:$i")) ++
        pmod("PMOD_J10", "pmoda") ++ pmod("PMOD_J11", "pmodb"),
      notInLitex = Map("BUTTONS." -> "LiteX does not describe the V4's SW1 to SW5; they are the schematic's")),

    Case(Board.named("qmtech-fpga-db-v5"), "qmtech_rp2040_daughterboard",
      // LiteX names the RP2040's GPIOs, ours its two UARTs, both from the
      // FPGA's side: UART0 is GPIO0 (the RP2040's TX, so the FPGA's RXD) and
      // GPIO1, UART1 GPIO4 (the RP2040's TX, the FPGA's RXD1) and GPIO5. UART1
      // had kept the RP2040's directions until 2026-12-24, the V5 TXD1/RXD1
      // swap (DbV5UartNamingTest). LiteX gives no direction, so these pair by
      // GPIO.
      Seq(pin("RP2040.RXD", "rp2040:0:gpio0"), pin("RP2040.TXD", "rp2040:0:gpio1"),
        pin("RP2040.RXD1", "rp2040:0:gpio4"), pin("RP2040.TXD1", "rp2040:0:gpio5")) ++
        gmii("RTL8211EG", txClk = true, colCrs = false) ++ vga ++ sd(cd = false) ++
        pmod("PMOD_J10", "pmoda") ++ pmod("PMOD_J11", "pmodb")),

    Case(Board.named("qmtech-wukong-xc7a100t"), "qmtech_wukong",
      // Ours is LiteX's revision 3.
      clock("CLK50M", "clk50:0") ++ gmii("RTL8211EG", txClk = false, colCrs = true) ++ sd(cd = true) ++
        Seq("CLK_P" -> "clk_p", "CLK_N" -> "clk_n", "D0_P" -> "data0_p", "D0_N" -> "data0_n",
          "D1_P" -> "data1_p", "D1_N" -> "data1_n", "D2_P" -> "data2_p", "D2_N" -> "data2_n",
          "SCL" -> "scl", "SDA" -> "sda", "HPD" -> "hdp", "CEC" -> "cec")
          .map { case (o, l) => pin(s"HDMI.$o", s"hdmi_out:0:$l") } ++
        Seq(pin("CH340N.TXD", "serial:0:tx"), pin("CH340N.RXD", "serial:0:rx"),
          pin("LED.led0", "user_led:0"), pin("LED.led1", "user_led:1"),
          // KEY1 is LiteX's cpu_reset_n; ours resets from KEY0, LiteX's user_btn 0.
          pin("BUTTONS.button0", "cpu_reset_n:0"), pin("SWITCH.reset", "user_btn:0")) ++
        // J11 is a 12-pin PMOD; LiteX lists its eight signals, pins 1-4 first.
        (1 to 4).map(n => Pair(s"J11:$n", s"connector j11:${n - 1}")),
      notInLitex = Map(
        "W9825G6JH6." -> "LiteX does not describe the Wukong's SDR SDRAM",
        "PICO_UART0." -> "the Pico console rig's wiring on J11, whose pins are compared",
        "PICO_UART1." -> "the Pico console rig's wiring on J11, whose pins are compared")),

    Case(Board.named("colorlight-i5"), "colorlight_i5",
      // LiteX numbers the two PHYs the other way round: its eth 1 is U28.
      clock("CLK25M", "clk25:0") ++ Seq(pin("LED.led0", "user_led_n:0")) ++
        rgmii("B50612D_U28", 1) ++ rgmii("B50612D_U29", 0) ++
        sdr("EM638325BK6H", addr = 11, dq = 32, dm = 0, csCke = false) ++
        // The ext board's console, through the i5's SODIMM map.
        Seq(pin("colorlight-i5-i9-ext/DAPLINK.TXD", "serial:0:tx"),
          pin("colorlight-i5-i9-ext/DAPLINK.RXD", "serial:0:rx")),
      notInLitex = Map(
        "SODIMM:" -> ("the module's SODIMM edge: LiteX describes the ext board's PMOD headers " +
          "instead, and nothing relates the two")),
      via = Some(SystemAssembly.named("colorlight-i5") -> Board.named("colorlight-i5-i9-ext"))),

    Case(Board.named("colorlight-i9plus"), "colorlight_i9plus",
      // As on the i5, LiteX's eth 1 is U9, its eth 0 U5.
      clock("CLK25M", "clk25:0") ++ rgmii("B50612D_U9", 1) ++ rgmii("B50612D_U5", 0) ++
        sdr("M12L64322A", addr = 11, dq = 32, dm = 0, csCke = false) ++
        Board.named("colorlight-i9plus").connectors("SODIMM").keys.toSeq.sorted.filterNot(i9plusNotInLitex)
          .map(n => Pair(s"SODIMM:$n", s"connector dimm:$n")),
      notInLitex = i9plusNotInLitex.toSeq.map(n =>
        s"SODIMM:$n" -> "LiteX's dimm connector has 106 pins, up to 156, and not these").toMap),

    Case(Board.named("alchitry-au-v2"), "alchitry_au_v2",
      clock("CLK100M", "clk100:0") ++
        Seq(pin("SWITCH.reset", "cpu_reset_n:0"), pin("FT2232H.TXD", "serial:0:tx"), pin("FT2232H.RXD", "serial:0:rx")) ++
        (0 to 7).map(n => pin(s"LED.led$n", s"user_led:$n")),
      notInLitex = Map(
        "J4:" -> "LiteX describes no connectors on the Au V2",
        "J5:" -> "LiteX describes no connectors on the Au V2")),

    Case(Board.named("max1000"), "trenz_max1000",
      clock("CLK12M", "clk12:0") ++
        Seq(pin("FT2232H.TXD", "serial:0:tx"), pin("FT2232H.RXD", "serial:0:rx")) ++
        (0 to 7).map(n => pin(s"LED.led$n", s"user_led:$n")) ++
        sdr("W9864G6JT", addr = 12, dq = 16, dm = 2, csCke = true),
      notInLitex = Map("BUTTONS." -> "LiteX does not describe USER_BTN; it is the MAX1000 User Guide's")),

    Case(Board.named("a-e115fb"), "sitlinv_a_e115fb",
      clock("CLK25M", "clk25:0") ++ clock("CLK100M", "clk27:0") ++
        Seq(pin("SWITCH.reset", "cpu_reset_n:0")) ++ (0 to 3).map(n => pin(s"LED.led$n", s"user_led_n:$n")),
      notInLitex = Map(
        "CH340." -> "LiteX's serial is a GPIO pair for an adapter, not the on-board CH340",
        "BUTTONS." -> "LiteX does not describe the core board's KEY2",
        "88E1111." -> "LiteX does not describe the bottom board's Ethernet PHY",
        "SD_CARD." -> "LiteX does not describe the bottom board's SD card",
        "SMA." -> "LiteX does not describe the SMA connectors"))
  )

  /** Boards of ours that litex-boards does not describe. */
  val noCounterpart: Map[String, String] = Map(
    "cyc5000" -> "not in litex-boards, which has the CYC1000 (trenz_cyc1000), another board",
    "colorlight-atari800-base-v1.0" -> "the Atari 800 project's own base board",
    "alchitry-io-v2" -> "not in litex-boards",
    "qmtech-xc7k325t" -> ("litex-boards' qmtech_xc7k325t is QMTECH's CORE board, with other LEDs, buttons and " +
      "headers; what the two share, the clock on F22 and the 47 DDR3 pins, agreed on 2026-12-29"),
    "j11-uart-adapter" -> "a rig adapter on the Wukong's J11, not a product")

  // ------------------------------------------------------------ known differences

  /** LiteX's r, g and b run from the most significant bit: its r[0] is R4. */
  private def vgaReversed(board: String) = Renamed(board,
    "LiteX's VGA colour bits are reversed",
    "The DB_FPGA schematic's resistor weights put R4, the 500-ohm resistor, on J3_IO57 " +
      "(checked 2026-12-22, commit 4d9d5859), as ours and QMTECH's reference project " +
      "(fpga/qmtech-ep4cgx150-db.qsf) do. LiteX makes J3:57 r[0], and so on for each colour.",
    natural = vgaColours.flatMap { case (c, w) => bus(s"VGA.$c", s"vga:0:${c.toLowerCase}", w) },
    instead = vgaColours.flatMap { case (c, w) =>
      (0 until w).map(k => pin(s"VGA.$c$k", s"vga:0:${c.toLowerCase}[${w - 1 - k}]")) })

  lazy val known: Seq[Known] = Seq(
    vgaReversed("qmtech-fpga-db-v4"),
    vgaReversed("qmtech-fpga-db-v5"),
    Renamed("qmtech-fpga-db-v5",
      "LiteX's V5 calls the PHY reset int_n",
      "J3_IO26 is PHYRSTB, the RTL8211EG's reset, not INTB (checked 2026-12-22); LiteX's V4 " +
        "description has it as rst_n. Its V5 description calls the same pin int_n and leaves " +
        "rst_n out as hardwired.",
      natural = Seq(pin("RTL8211EG.RESET", "eth:0:rst_n")),
      instead = Seq(pin("RTL8211EG.RESET", "eth:0:int_n"))),
    Stated("a-e115fb",
      "the clock on A11: 100 MHz here, 27 MHz in LiteX",
      "A board version. LiteX gives 27 MHz, as the vendor's schematic and 2018 documents do; " +
        "the vendor's 2019 documents say 100 MHz, still calling the board V2. Ours is printed " +
        "CLK100M_PIN_A11, and A11 measures 99,998,604 Hz.",
      pair = Pair("clock CLK100M Hz", "clock clk27:0"), ours = "100000000", litex = "27000000"),
    Reordered("colorlight-i5",
      "the i5's SDRAM data lines are numbered differently",
      "The same 32 balls in another order. The chip's DQM pins are tied low, so no byte lane " +
        "is ever masked, and data written through any order of the lines reads back through " +
        "it unchanged; ours ran on the i5 (docs/boards/colorlight-i5-bringup.md). The " +
        "2026-12-22 check counted them as agreeing positions.",
      natural = bus("EM638325BK6H.DQ", "sdram:0:dq", 32)),
    Stated("qmtech-ep4cgx150",
      "the SDRAM clock: E22 here, J23 in LiteX",
      "Found by this test on 2026-12-24; the 2026-12-22 check compared only the cores' " +
        "headers. QMTECH's core-board reference (fpga/qmtech-ep4cgx150-core.qsf) drives the " +
        "clock from E22 and names J23 sdram_clk_sample, commented out, and the SDRAM has run " +
        "with the clock on E22 since 2026-02. Not checked against the schematic.",
      pair = pin("W9825G6JH6.CLK", "sdram_clock:0"), ours = "E22", litex = "J23"))
}
