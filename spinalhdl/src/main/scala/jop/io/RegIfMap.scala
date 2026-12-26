// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import javax.lang.model.SourceVersion
import hw.periph.{RegisterField, RegisterMap => Description}

/**
 * A RegIf device's registers as JOP's software has them (status item 220, step
 * 3.3.3): Const.java's constants, by the names item 211's hand-written maps
 * use, and the Java driver's fields. The description is hw.periph.RegisterMap's.
 */
case class RegIfMap(description: Description) extends RegisterMap {
  def device: String = description.device
  def words: Int = description.words
  def regs: Seq[hw.periph.Register] = description.regs
  def constantName: String = description.constantName
  def prefix: String = constantName + "_"
  def driver: String = s"$device.java"
  /** The same registers under a device's own name: a second GPIO, `leds`, has
    * LEDS_ constants (status item 220, step 3.8). */
  def named(device: String): RegIfMap = {
    require(device.matches("[A-Za-z][A-Za-z0-9_]*"), s"device '$device' gives no Java name")
    RegIfMap(description.copy(device = device.capitalize))
  }
  def registers: Seq[IoReg] = regs.map(r => IoReg(r.word, RegIfMap.javaField(r.name)))
  def regNames: Seq[(String, Int)] = regs.map(r => r.name -> r.word)
  private def named(flag: Boolean): Seq[(String, RegisterField)] =
    for (r <- regs; f <- r.fields if f.flag == flag) yield s"${r.name}_${f.name}" -> f
  def bits: Seq[(String, Int)] = named(flag = true).map { case (n, f) => n -> f.lo }
  def fields: Seq[(String, RegField)] = named(flag = false).map { case (n, f) => n -> RegField(f.lo, f.width) }
}

object RegIfMap {
  /** The map of the component `make` builds (hw.periph.RegisterMap.of). */
  def of(device: String)(make: => spinal.core.Component with RegIfDevice): RegIfMap =
    RegIfMap(Description.of(device)(make))

  /** A register's field in its Java driver: INT_ENABLE is intEnable. */
  def javaField(register: String): String = {
    val parts = register.toLowerCase.split("_").filter(_.nonEmpty)
    val name = parts.head + parts.tail.map(_.capitalize).mkString
    require(!SourceVersion.isKeyword(name), s"register $register would be the Java field '$name', a Java keyword")
    require(SourceVersion.isIdentifier(name), s"register $register gives no Java name: '$name'")
    name
  }
}
