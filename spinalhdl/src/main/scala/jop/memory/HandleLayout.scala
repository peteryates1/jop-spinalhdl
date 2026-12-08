// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

/**
 * THE OBJECT HANDLE'S LAYOUT -- the one definition (status item 119).
 *
 * Every object and array is reached through an 8-word handle the collector
 * owns. Four sides read its words: the RTL (BmbMemoryController's array bounds
 * check reads the length), the microcode (arraylength, laload/lastore, and every
 * virtual and interface call read word 1), the Java runtime (GC, System,
 * JVMHelp) and JopSim. Until item 119 each restated the layout -- word 1 as a
 * bare `1` in the RTL and five microcode sites, a deliberately DISCONNECTED copy
 * in System.java, OFF_MEM aliasing OFF_GREY -- joined only by comments.
 *
 * Now: the RTL uses this object; ConstGenerator writes it into Const.java as
 * HANDLE_*, which GC.java, System.java, JVMHelp and JopSim use; the microcode
 * includes asm/src/handle.inc, which `HandleLayoutTest` requires to be exactly
 * `asmInclude` below (the microcode is assembled before sbt runs, so it cannot
 * be generated from here at build time -- the test is what keeps the copy).
 *
 * WORD 0 IS NOT MOVABLE. The data pointer is read as `handle` itself -- no
 * addition -- in the RTL and about fourteen microcode reads, so there is no
 * offset to substitute. That is stated here as a requirement rather than
 * pretended to be a parameter.
 */
object HandleLayout {
  /** Data pointer: object fields / array elements start here. */
  val PTR       = 0
  /** Method table pointer for an object, element count for an array. */
  val MTAB_ALEN = 1
  /** The GC space the handle belongs to (OFF_SCOPE_LEVEL aliases it). */
  val SPACE     = 2
  /** Object or array, and the array's element kind. */
  val TYPE      = 3
  /** Next handle in the use, free or young list. */
  val NEXT      = 4
  /** Grey-list link while the collector marks. */
  val GREY      = 5
  /** An array's element class descriptor (item 194); 0 for objects. */
  val ELEM      = 6
  /** The scoped-memory area (Config.USE_SCOPES). It was 5, the grey link's
    * word: Memory.getMemoryArea() read a grey-list successor as a Memory. */
  val MEM       = 7
  /** Words per handle. */
  val SIZE      = 8

  require(PTR == 0,
    "HandleLayout.PTR must be 0: the RTL and the microcode read the data pointer as the handle itself, with no offset")

  private val all = Seq("PTR" -> PTR, "MTAB_ALEN" -> MTAB_ALEN, "SPACE" -> SPACE,
    "TYPE" -> TYPE, "NEXT" -> NEXT, "GREY" -> GREY, "ELEM" -> ELEM, "MEM" -> MEM)
  require(all.map(_._2).distinct.size == all.size, s"two handle fields share a word: $all")
  require(all.forall { case (_, w) => w >= 0 && w < SIZE }, s"a handle field lies outside the $SIZE-word handle: $all")

  /** Name -> word, for generators and tests. */
  def fields: Seq[(String, Int)] = all :+ ("SIZE" -> SIZE)

  /** asm/src/handle.inc, exactly. */
  def asmInclude: String =
    """// SPDX-License-Identifier: GPL-3.0-or-later
      |// Copyright (C) 2026 Peter Yates
      |//
      |// The object handle's layout for the microcode -- a COPY of
      |// jop.memory.HandleLayout, which is the definition (status item 119).
      |// HandleLayoutTest fails if this file differs from HandleLayout.asmInclude.
      |// Word 0, the data pointer, is read as the handle itself and has no name.
      |""".stripMargin +
    fields.filterNot(_._1 == "PTR").map { case (n, w) => s"#define HANDLE_$n $w\n" }.mkString
}
