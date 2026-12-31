// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite

/** The switches as settings (status item 231): what the table says of a design is what the design is. */
class SwitchSettingsTest extends AnyFunSuite {
  import SwitchSettings._

  private lazy val tables: Seq[(String, Seq[Row])] = PresetFiles.default.names.map(n => n -> SwitchSettings(n, Nil))
  private def row(rows: Seq[Row], key: String) = rows.find(_.setting.key == key).get

  test("every switch is in it") {
    assert(PresetSwitches.order.diff(all.map(_.key)).isEmpty)
    assert(all.map(_.key.takeWhile(_ != ':')).distinct.diff(PresetSwitches.order).isEmpty)
  }

  test("a value that is offered can be had, and is then what the table says, on every preset") {
    for ((name, rows) <- tables; r <- rows; v <- r.choices) {
      val now = r.setting.read(Presets(name, r.setting.switch(v)))
      // One bytecode the design names by itself stays as it is.
      assert(now == v || r.setting.key.startsWith("bc:") && now == "mixed" || r.setting.key == "bc" && now.split(",").contains(v), s"$name ${r.setting.switch(v)}")
    }
  }

  test("the value there is, given by the switch, changes nothing") {
    for ((name, rows) <- tables; r <- rows if r.why.isEmpty && r.now != Off && r.now != "mixed") {
      val c = Presets(name, r.setting.switch(r.now))
      for (x <- rows) assert(x.setting.read(c) == x.now, s"$name ${r.setting.switch(r.now)}: ${x.setting.key}")
    }
  }

  test("what a design cannot have says why, and has nothing to choose") {
    for ((name, rows) <- tables; r <- rows) assert(r.why.isEmpty || r.choices.isEmpty, s"$name ${r.setting.key}")
    val sdr = tables.toMap.apply("ep4cgx150Serial")
    assert(row(sdr, "l2sets").why.contains("has no DRAM L2") && row(sdr, "mig").why.contains("has no MIG"))
    assert(row(sdr, "mhz").why.isEmpty && row(sdr, "xadc").why.nonEmpty && row(sdr, "mem").why.isEmpty)
    assert(row(tables.toMap.apply("ep4cgx150DbFull"), "bc:int").why.contains("change nothing"))
    val ddr3 = tables.toMap.apply("xc7k325tDdr3")
    assert(row(ddr3, "mhz").why.contains("MIG profile") && row(ddr3, "stack").why.contains("behind a stack cache") && row(ddr3, "mem").why.nonEmpty)
    assert(row(ddr3, "debug").choices.contains("PICO_UART0") && !row(ddr3, "debug").choices.contains("PICO_UART1"))
  }

  test("the way back is what the design has without that switch and with the others") {
    val rows = SwitchSettings("wukongSdrSmp", Seq("cores=4", "mhz=70", "bc=float:hw,fmul:java"))
    val plain = SwitchSettings("wukongSdrSmp", Seq("cores=4"))
    for (k <- Seq("mhz", "bc:float", "bc")) assert(row(rows, k).usual == row(plain, k).now && row(rows, k).now != row(rows, k).usual, k)
    assert(row(rows, "bc").now.contains("fmul:java") && row(rows, "cores").now == "4")
  }

  test("settings.tsv has eight fields to a line, whatever a message holds") {
    for ((name, rows) <- tables; l <- tsv(rows).split("\n") if !l.startsWith("#")) assert(l.split("\t", -1).length == 8, s"$name: $l")
  }
}
