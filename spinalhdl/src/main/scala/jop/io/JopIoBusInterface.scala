// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.io

import spinal.core._
import spinal.lib._
import spinal.lib.bus.regif.{BusIf, ClassName, GrpTag, RamInst, RdFifoInst, RegInst, Secure, WrFifoInst}

/**
 * JOP's I/O bus as one device sees it: HasBusIo's signals, as one bundle.
 * `addr` is the word sub-address within the device's own window. A strobe
 * lasts one cycle, and there is no ready: see JopIoBusInterface.
 */
case class JopIoBus(addrBits: Int) extends Bundle with IMasterSlave {
  val addr   = UInt(addrBits bits)
  val rd     = Bool()
  val wr     = Bool()
  val wrData = Bits(32 bits)
  val rdData = Bits(32 bits)

  override def asMaster(): Unit = {
    out(addr, rd, wr, wrData)
    in(rdData)
  }
}

/**
 * SpinalHDL's RegIf on JOP's I/O bus (status item 220, step 3.3): a device's
 * registers written once, as fields, with their access types.
 *
 * RegIf addresses BYTES and JOP's devices words, so word w is RegIf's 4 * w.
 *
 * READ DATA FOLLOWS THE ADDRESS ALONE, as every other JOP device's does: the
 * controller takes it in the cycle of the strobe and never asks again (item
 * 68), and gating it with `rd` would only put the strobe in the data path. The
 * strobe gates the EFFECTS -- a FIFO's pop, a read-clears field.
 *
 * What a bus with no wait state cannot carry is refused at elaboration: a RAM
 * (its data come a cycle late) and a halt.
 */
case class JopIoBusInterface(bus: JopIoBus, regPre: String = "")(implicit moduleName: ClassName) extends BusIf {
  override val busDataWidth: Int = 32
  override val busAddrWidth: Int = bus.addrBits + 2
  override val readSync: Boolean = false
  override val withStrb: Boolean = false
  override val withSecFireWall: Boolean = false
  override def getModuleName: String = moduleName.name

  val askRead: Bool  = True
  val askWrite: Bool = bus.wr
  val doRead: Bool   = bus.rd
  val doWrite: Bool  = bus.wr
  val writeData: Bits = bus.wrData

  // Wires: a register here would answer the cycle after the strobe.
  val reg_rdata: Bits = Bits(32 bits)
  val bus_rdata: Bits = Bits(32 bits)
  // The bus has no error line: RegIf assigns these and nothing reads them.
  val reg_rderr: Bool = Bool().allowPruning()
  lazy val reg_wrerr: Bool = Bool().allowPruning()
  bus.rdData := bus_rdata

  // No byte strobes: JOP writes whole words.
  val wstrb: Bits  = null
  val wmask: Bits  = null
  val wmaskn: Bits = null

  private val byteAddress = bus.addr @@ U(0, 2 bits)
  override def readAddress(): UInt  = byteAddress
  override def writeAddress(): UInt = byteAddress

  private def noWait: Nothing =
    throw new IllegalArgumentException("JOP's I/O bus has no wait state: a device answers in the strobe's cycle")
  override def readHalt(): Unit  = noWait
  override def writeHalt(): Unit = noWait

  // ---- One register per word, inside the device's window ----
  //
  // RegIf records its running pointer rather than the address createReg is
  // given (spinal.lib 1.12.2, `attachAddr(regPtr)`), so its own check misses
  // two registers at one address and refuses some that do not overlap. The
  // claim below is the check, and the pointer is moved to the register's
  // address for RegIf to record the right one.
  private val claimed = scala.collection.mutable.Map[Int, String]()

  private def at[T](name: String, addr: BigInt)(create: => T): T = {
    require(addr >= 0 && addr % 4 == 0, s"$getModuleName: $name is at byte $addr, not on a word")
    val word = (addr / 4).toInt
    val words = 1 << bus.addrBits
    require(word < words, s"$getModuleName: $name is at word $word, outside the device's window of $words words")
    claimed.get(word).foreach(other =>
      throw new IllegalArgumentException(s"$getModuleName: $name and $other are both at word $word"))
    claimed(word) = name
    val pointer = getRegPtr()
    regPtrReAnchorAt(addr)
    val made = create
    regPtrReAnchorAt(pointer)
    made
  }

  override def createReg(name: String, addr: BigInt, doc: String, sec: Secure, grp: GrpTag): RegInst =
    at(name, addr)(super.createReg(name, addr, doc, sec, grp))
  override def createRdFifo(name: String, addr: BigInt, doc: String, sec: Secure, grp: GrpTag): RdFifoInst =
    at(name, addr)(super.createRdFifo(name, addr, doc, sec, grp))
  override def createWrFifo(name: String, addr: BigInt, doc: String, sec: Secure, grp: GrpTag): WrFifoInst =
    at(name, addr)(super.createWrFifo(name, addr, doc, sec, grp))
  override def createRAM(name: String, addr: BigInt, size: BigInt, doc: String, sec: Secure, grp: GrpTag): RamInst =
    throw new IllegalArgumentException(s"$getModuleName: $name is a RAM, whose data come after the read cycle; " +
      "JOP's I/O bus takes them in it")
}
