// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import java.nio.file.Files
import javax.lang.model.SourceVersion
import spinal.core._
import spinal.lib.bus.regif.{AccessType, RdFifoInst}

/** One field: bits lo .. lo+width-1. `flag`: described as a Bool, a single bit
  * with a name, not a number one bit wide. */
case class RegIfField(name: String, lo: Int, width: Int, flag: Boolean, access: AccessType,
                      reset: BigInt, doc: String)

/** One register, at a word of its device's window. `popped`: a read takes an
  * entry from a FIFO. Reserved bits have no field. */
case class RegIfRegister(name: String, word: Int, doc: String, fields: Seq[RegIfField], popped: Boolean) {
  /** Its value at reset; a register with no state of its own has 0. */
  def reset: BigInt = fields.map(f => f.reset << f.lo).sum
}

/**
 * A device's registers as RegIf describes them, as plain data (status item
 * 220, step 3.3.3). The Java driver (jop.generate.JavaDriver), Const.java's
 * constants and the SVD are written from it, so none of them restates the map
 * the RTL decodes. It is a RegisterMap, as the hand-written ones are (item 211).
 *
 * @param device the device's class name, which its driver takes; its constants
 *               start with it in capitals
 * @param words  the size of its window
 */
case class RegIfMap(device: String, words: Int, regs: Seq[RegIfRegister]) extends RegisterMap {
  def constantName: String = device.toUpperCase
  def prefix: String = constantName + "_"
  def driver: String = s"$device.java"
  def registers: Seq[IoReg] = regs.map(r => IoReg(r.word, RegIfMap.javaField(r.name)))
  def regNames: Seq[(String, Int)] = regs.map(r => r.name -> r.word)
  private def named(flag: Boolean) = for (r <- regs; f <- r.fields if f.flag == flag) yield s"${r.name}_${f.name}" -> f
  def bits: Seq[(String, Int)] = named(flag = true).map { case (n, f) => n -> f.lo }
  def fields: Seq[(String, RegField)] = named(flag = false).map { case (n, f) => n -> RegField(f.lo, f.width) }
}

object RegIfMap {
  /** A register's field in its Java driver: INT_ENABLE is intEnable. */
  def javaField(register: String): String = {
    val parts = register.toLowerCase.split("_").filter(_.nonEmpty)
    val name = parts.head + parts.tail.map(_.capitalize).mkString
    require(!SourceVersion.isKeyword(name), s"register $register would be the Java field '$name', a Java keyword")
    require(SourceVersion.isIdentifier(name), s"register $register gives no Java name: '$name'")
    name
  }

  /**
   * The map of the component `make` builds. RegIf describes registers only
   * while it elaborates them, so this elaborates that one component, alone,
   * and reads the description off it. It is a second or so the first time and
   * milliseconds after; the Verilog goes to a directory of its own and is
   * deleted.
   */
  def of(device: String)(make: => Component with RegIfDevice): RegIfMap = {
    val dir = Files.createTempDirectory("regif-map")
    val quiet = new java.io.ByteArrayOutputStream
    try {
      val made = Console.withOut(quiet)(SpinalConfig(targetDirectory = dir.toString).generateVerilog(make)).toplevel
      val bus = made.registers
      RegIfMap(device, 1 << bus.bus.addrBits, bus.slices.sortBy(_.getAddr()).map { s =>
        val fields = s.getFields().filterNot(_.accType == AccessType.NA).map { f =>
          val flag = f.hardbit.isInstanceOf[Bool]
          RegIfField(f.getName(), f.section.min, f.section.size, flag, f.accType, f.resetValue, f.doc)
        }
        RegIfRegister(s.getName(), (s.getAddr() / 4).toInt, s.getDoc(), fields, s.isInstanceOf[RdFifoInst])
      })
    } finally {
      Option(dir.toFile.listFiles).toSeq.flatten.foreach(_.delete())
      dir.toFile.delete()
    }
  }
}
