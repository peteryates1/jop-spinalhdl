// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

package hw.periph

import java.nio.file.Files
import spinal.core._
import spinal.lib.bus.regif.{AccessType, RdFifoInst}

/** One field: bits lo .. lo+width-1. `flag`: described as a Bool, a single bit
  * with a name, not a number one bit wide. */
case class RegisterField(name: String, lo: Int, width: Int, flag: Boolean, access: AccessType,
                         reset: BigInt, doc: String) {
  /** Its mask, unshifted. */
  def mask: BigInt = (BigInt(1) << width) - 1
}

/** One register, at a word of its device's window. `popped`: a read takes an
  * entry from a FIFO. Reserved bits have no field. */
case class Register(name: String, word: Int, doc: String, fields: Seq[RegisterField], popped: Boolean) {
  /** Its value at reset; a register with no state of its own has 0. */
  def reset: BigInt = fields.map(f => f.reset << f.lo).sum
}

/**
 * A device's registers as RegIf describes them, as plain data (status item
 * 220, step 3.3.3). What software sees is written from it -- a C header, an SVD
 * file, JOP's Java driver -- so none of them restates the map the RTL decodes.
 *
 * @param device the device's name; its constants start with it in capitals
 * @param words  the size of its window
 */
case class RegisterMap(device: String, words: Int, regs: Seq[Register]) {
  def constantName: String = device.toUpperCase
}

object RegisterMap {
  /** The map of a peripheral already elaborated, in a system or alone. */
  def read(device: String, made: RegisterDevice): RegisterMap =
    RegisterMap(device, made.registerWords, made.registers.slices.sortBy(_.getAddr()).map { s =>
      val fields = s.getFields().filterNot(_.accType == AccessType.NA).map { f =>
        val flag = f.hardbit.isInstanceOf[Bool]
        RegisterField(f.getName(), f.section.min, f.section.size, flag, f.accType, f.resetValue, f.doc)
      }
      Register(s.getName(), (s.getAddr() / 4).toInt, s.getDoc(), fields, s.isInstanceOf[RdFifoInst])
    })

  /**
   * The map of the component `make` builds. RegIf describes registers only
   * while it elaborates them, so this elaborates that one component, alone,
   * and reads the description off it. It is a second or so the first time and
   * milliseconds after; the Verilog goes to a directory of its own and is
   * deleted.
   */
  def of(device: String)(make: => Component with RegisterDevice): RegisterMap = {
    val dir = Files.createTempDirectory("register-map")
    val quiet = new java.io.ByteArrayOutputStream
    try {
      val made = Console.withOut(quiet)(SpinalConfig(targetDirectory = dir.toString).generateVerilog(make)).toplevel
      read(device, made)
    } finally {
      Option(dir.toFile.listFiles).toSeq.flatten.foreach(_.delete())
      dir.toFile.delete()
    }
  }
}
