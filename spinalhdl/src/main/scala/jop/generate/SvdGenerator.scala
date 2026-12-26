// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.generate

import spinal.lib.bus.regif.AccessType

import jop.io.{RegIfField, RegIfMap, RegIfRegister}

/**
 * RegIf devices as a CMSIS-SVD file (status item 220, step 3.3.3): the register
 * description debuggers, register viewers and header generators read.
 *
 * SVD counts addresses in `addressUnitBits`. JOP's I/O bus addresses words, so
 * a JOP build's file says 32 and a register's offset is its word. The same
 * device on a byte-addressed bus is written with 8.
 */
object SvdGenerator {
  /** A device at `base`, in the file's address units. */
  case class Peripheral(map: RegIfMap, base: BigInt, interrupt: Option[Int])

  /** What a write and a read do, in SVD's terms. No `write`: it stores the
    * value. No `read`: it changes nothing. */
  case class Semantics(access: String, write: Option[String] = None, read: Option[String] = None)

  def semantics(a: AccessType): Semantics = {
    import AccessType._
    def rw(write: String = null, read: String = null) = Semantics("read-write", Option(write), Option(read))
    a match {
      case RO | ROV            => Semantics("read-only")
      case RC                  => Semantics("read-only", read = Some("clear"))
      case RS                  => Semantics("read-only", read = Some("set"))
      case RW | HSRW | RWHS    => rw()
      case WRC                 => rw(read = "clear")
      case WRS                 => rw(read = "set")
      case WC                  => rw("clear")
      case WS                  => rw("set")
      case WSRC                => rw("set", "clear")
      case WCRS                => rw("clear", "set")
      case W1C | W1CHS         => rw("oneToClear")
      case W1S | W1SHS         => rw("oneToSet")
      case W1T                 => rw("oneToToggle")
      case W0C                 => rw("zeroToClear")
      case W0S                 => rw("zeroToSet")
      case W0T                 => rw("zeroToToggle")
      case W1SRC               => rw("oneToSet", "clear")
      case W1CRS               => rw("oneToClear", "set")
      case W0SRC               => rw("zeroToSet", "clear")
      case W0CRS               => rw("zeroToClear", "set")
      case WO                  => Semantics("write-only")
      case WOC                 => Semantics("write-only", Some("clear"))
      case WOS                 => Semantics("write-only", Some("set"))
      case W1                  => Semantics("read-writeOnce")
      case WO1                 => Semantics("writeOnce")
      // A pulse: the written value is not what a read gives.
      case W1P | W1I | W0P     => rw("modify")
      case NA | CSTM(_)        => throw new IllegalArgumentException(s"SVD has no way to state the access type $a")
    }
  }

  private def hex(v: BigInt): String = "0x" + v.toString(16).toUpperCase
  private def escape(s: String): String =
    s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

  private class Writer {
    private val sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
    private var depth = 0
    private def line(s: String): Unit = sb.append("  " * depth).append(s).append('\n')
    def element(name: String, text: String): Unit = line(s"<$name>${escape(text)}</$name>")
    def group(name: String, attributes: String = "")(body: => Unit): Unit = {
      line(s"<$name$attributes>"); depth += 1; body; depth -= 1; line(s"</$name>")
    }
    def result: String = sb.toString
  }

  /** The elements of each group are in the order CMSIS-SVD.xsd requires. */
  def generate(device: String, description: String, peripherals: Seq[Peripheral], addressUnitBits: Int): String = {
    require(addressUnitBits == 8 || addressUnitBits == 32, s"a register is a word: no address unit of $addressUnitBits bits")
    require(peripherals.nonEmpty, "an SVD file has at least one peripheral")
    val unitsPerWord = 32 / addressUnitBits
    val w = new Writer
    def field(r: RegIfRegister, f: RegIfField): Unit = w.group("field") {
      val s = semantics(f.access)
      w.element("name", f.name)
      if (f.doc.nonEmpty) w.element("description", f.doc)
      w.element("bitOffset", f.lo.toString)
      w.element("bitWidth", f.width.toString)
      w.element("access", s.access)
      s.write.foreach(w.element("modifiedWriteValues", _))
      s.read.orElse(if (r.popped) Some("modify") else None).foreach(w.element("readAction", _))
    }
    def register(r: RegIfRegister): Unit = w.group("register") {
      w.element("name", r.name)
      if (r.doc.nonEmpty) w.element("description", r.doc)
      w.element("addressOffset", hex(BigInt(r.word) * unitsPerWord))
      w.element("resetValue", hex(r.reset))
      if (r.fields.nonEmpty) w.group("fields")(r.fields.foreach(field(r, _)))
    }
    def peripheral(p: Peripheral): Unit = w.group("peripheral") {
      w.element("name", p.map.constantName)
      w.element("description", s"${p.map.device}, described with RegIf")
      w.element("baseAddress", hex(p.base))
      w.group("addressBlock") {
        w.element("offset", hex(0))
        w.element("size", hex(BigInt(p.map.words) * unitsPerWord))
        w.element("usage", "registers")
      }
      p.interrupt.foreach { n =>
        w.group("interrupt") {
          w.element("name", p.map.constantName)
          w.element("value", n.toString)
        }
      }
      w.group("registers")(p.map.regs.foreach(register))
    }
    w.group("device", " schemaVersion=\"1.3\" xmlns:xs=\"http://www.w3.org/2001/XMLSchema-instance\"" +
      " xs:noNamespaceSchemaLocation=\"CMSIS-SVD.xsd\"") {
      w.element("name", device)
      w.element("version", "1.0")
      w.element("description", description)
      w.element("addressUnitBits", addressUnitBits.toString)
      w.element("width", "32")
      w.element("size", "32")
      w.element("resetMask", "0xFFFFFFFF")
      w.group("peripherals")(peripherals.foreach(peripheral))
    }
    w.result
  }
}
