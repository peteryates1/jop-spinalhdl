// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
package jop.io

import java.nio.file.{Files, Path, Paths}
import scala.jdk.CollectionConverters._
import org.scalatest.funsuite.AnyFunSuite
import jop.config.JopConfig
import jop.generate.ConstGenerator

/**
 * The Ethernet MAC, MDIO, VGA text and VGA DMA register maps have ONE
 * definition, jop.io.DeviceRegisters (status item 211). The RTL decodes by its
 * names, Const.java carries them, and each Java driver's registers -- its
 * `volatile int` fields, whose order IS the address map -- are held to it.
 * Text checks on the sources, as HandleLayoutTest does.
 */
class DeviceRegisterMapTest extends AnyFunSuite {
  private def src(p: String): String = new String(Files.readAllBytes(Paths.get(p)), "UTF-8")
  /** Without comments: a comment may quote a bit number. */
  private def code(s: String): String = s.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "")
  private val hw = "java/runtime/src/jop/com/jopdesign/hw/"

  test("each map's registers are contiguous from address 0") {
    for (m <- DeviceRegisters.all)
      assert(m.registers.map(_.addr) == m.registers.indices, s"${m.prefix}: ${m.registers}")
  }

  test("Const.java carries every device register map") {
    val k = ConstGenerator.generate(JopConfig.ep4cgx150DbFull)
    val missing = for (m <- DeviceRegisters.all; (n, v) <- m.javaConstants
                       if !k.contains(s"public static final int $n = $v;")) yield s"$n = $v"
    assert(missing.isEmpty, s"Const.java lacks: ${missing.mkString(", ")}")
  }

  test("each driver's registers are the map's, in address order") {
    for (m <- DeviceRegisters.all) {
      val fields = """public\s+volatile\s+int\s+(\w+)\s*;""".r.findAllMatchIn(code(src(hw + m.driver))).map(_.group(1)).toList
      assert(fields == m.registers.map(_.javaField),
        s"${m.driver}'s registers $fields are not the RTL's ${m.registers.map(_.javaField)}")
    }
  }

  test("the drivers take every register bit and field from Const") {
    for (m <- DeviceRegisters.all) {
      // EthMac.le() packs frame BYTES into a data word: the data format, not a register field.
      val body = code(src(hw + m.driver)).replaceAll("(?s)public static int le\\(.*?\\n\\t\\}", "")
      val bitByHand = """static\s+final\s+int\s+\w+\s*=\s*(\d|1\s*<<)""".r.findAllIn(body).toList
      val literalOp = """(<<|>>>|>>|&|\|)\s*\(?\s*(0x[0-9A-Fa-f]+|[1-9]\d*)\b""".r.findAllIn(body).toList
      val regs = m.registers.map(_.javaField).mkString("|")
      val literalWrite = s"""\\b($regs)\\s*=\\s*(0x[0-9A-Fa-f]+|[1-9]\\d*)\\s*;""".r.findAllIn(body).toList
      assert(bitByHand.isEmpty && literalOp.isEmpty && literalWrite.isEmpty,
        s"${m.driver} restates the map: ${(bitByHand ++ literalOp ++ literalWrite).mkString("; ")}")
    }
  }

  test("no Java source addresses these devices' registers by number") {
    val files = Files.walk(Paths.get("java")).iterator().asScala
      .filter(p => p.toString.endsWith(".java") && !p.toString.contains("/build/")).toList
    val bad = for {
      p <- files
      c = code(src(p.toString))
      hit <- ("""IO_(ETH|MDIO|VGA|VGA_DMA)\s*\+\s*\d""".r.findAllIn(c) ++
              """Native\.rd\(Const\.IO_(ETH|MDIO|VGA|VGA_DMA)[^)]*\)\s*\)?\s*&\s*(0x|\d)""".r.findAllIn(c))
    } yield s"$p: $hit"
    assert(bad.isEmpty, s"register offsets or bits by number:\n${bad.mkString("\n")}")
  }

  // HardwareObject.make builds each driver's handle -- two words, the device
  // address and the method table -- at HardwareObject's own static fields +
  // 2*idx (JVMHelp.makeHWObject). It declared NO static fields, so the
  // handles went into the next class's statics, and every driver used index 0
  // but SysDevice: they shared one handle. It held only because those words
  // were dead constants; item 212 removed them and the handles overwrote live
  // statics (IOFactory.single), a ClassCastException at boot.
  test("each hardware object has its own handle slot in HardwareObject") {
    val ho = code(src(hw + "HardwareObject.java"))
    val slots = """private\s+static\s+int\s+([\w\s,]+);""".r.findAllMatchIn(ho)
      .flatMap(_.group(1).split(",").map(_.trim)).toList
    val handles = """static\s+final\s+int\s+HANDLES\s*=\s*(\d+)""".r.findFirstMatchIn(ho).map(_.group(1).toInt)
    assert(handles.isDefined, "HardwareObject declares no HANDLES count")
    assert(slots.size == 2 * handles.get, s"HardwareObject has ${slots.size} static int slots for ${handles.get} handles")
    val idx = """static\s+final\s+int\s+(H_\w+)\s*=\s*(\d+)""".r.findAllMatchIn(ho).map(m => m.group(1) -> m.group(2).toInt).toList
    assert(idx.map(_._2).distinct.size == idx.size, s"two drivers share a handle index: $idx")
    assert(idx.forall(_._2 < handles.get), s"a handle index is past HANDLES: $idx")
    val drivers = Files.list(Paths.get(hw)).iterator().asScala.map(_.toString).filter(_.endsWith(".java")).toList
    val calls = for (d <- drivers; m <- """make\(new \w+\(\),[^;]*,\s*([^)]+)\)""".r.findAllMatchIn(code(src(d))))
      yield (Paths.get(d).getFileName.toString, m.group(1).trim)
    assert(calls.nonEmpty, "no HardwareObject.make calls found")
    val byNumber = calls.filterNot { case (_, a) => idx.exists(i => a == i._1 || a == "HardwareObject." + i._1) }
    assert(byNumber.isEmpty, s"drivers that pass make() an index that is not a HardwareObject H_ name: $byNumber")
    val used = calls.map(_._2.stripPrefix("HardwareObject."))
    assert(used.distinct.size == used.size, s"two drivers take the same handle: $calls")
  }

  test("the RTL decodes each map by name") {
    val rtl = Seq("Mac.scala", "Mdio.scala", "VgaText.scala", "VgaBmbDma.scala")
      .map(f => f -> code(src(s"spinalhdl/src/main/scala/jop/io/$f")))
    for ((f, c) <- rtl) {
      // every `switch(bus.addr) { ... }` block, by brace matching
      val blocks = "switch\\(bus\\.addr\\)".r.findAllMatchIn(c).map { m =>
        var i = c.indexOf('{', m.end); val start = i; var depth = 0
        do { if (c(i) == '{') depth += 1 else if (c(i) == '}') depth -= 1; i += 1 } while (depth > 0)
        c.substring(start, i)
      }.toList
      assert(blocks.nonEmpty, s"$f has no switch(bus.addr)")
      val literal = blocks.flatMap(b => """is\(\d+\)|(rdData|wrData)\(\d""".r.findAllIn(b))
      assert(literal.isEmpty, s"$f decodes by number: ${literal.mkString(", ")}")
    }
  }
}
