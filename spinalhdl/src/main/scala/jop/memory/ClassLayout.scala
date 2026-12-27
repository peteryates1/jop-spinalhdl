// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

/**
 * THE LINKED IMAGE'S CLASS STRUCTURES -- the one definition (status item 138).
 *
 * JOPizer lays out three structures in the .jop image that the microcode, the
 * Java runtime and JopSim then read by offset:
 *
 *  - the IMAGE HEADER, the first two words: the image's length and the address
 *    of the special-pointer block;
 *  - the SPECIAL-POINTER BLOCK: the boot, JVM, JVMHelp and main method
 *    structs, the static reference fields, and the Cloneable/Serializable class
 *    info; the <clinit> table follows it;
 *  - each CLASS STRUCT: a header of CLASS_HEADR words, then the method table
 *    (METH_STR words per method). A handle's word 1 points at the method table,
 *    so the header is read at negative offsets from it; a constant pool's word
 *    -1 points at its class struct.
 *
 * Until item 138 these were restated in four languages -- header word 1 had no
 * name at all (`rdMem(p+1)`), JOPizer printed the header with five literal
 * printlns beside an unrelated CLS_HEAD, and the special block's ORDER was a
 * raw index in every reader. Now ConstGenerator writes this into Const.java,
 * which the runtime, JopSim and JOPizer use; the microcode includes
 * asm/src/class.inc, which `ClassLayoutTest` requires to be exactly
 * `asmInclude`. The RTL knows nothing of these structures.
 *
 * Some positions are requirements, not parameters, because something reads
 * them with no offset: `IMAGE_LEN` is 0 (the loader takes the first word it
 * receives as the length) and `SPECIAL_BOOT` is 0 (the microcode's invoke_main
 * is handed the block's address itself). The class header and the special
 * block must each be contiguous -- JOPizer emits every word.
 */
object ClassLayout {
  /** (name, value, what it is) */
  case class Field(name: String, value: Int, doc: String)

  // ---- the image header ---------------------------------------------------
  val IMAGE_LEN     = 0
  val IMAGE_SPECIAL = 1

  // ---- a class struct's header, from the class struct's address ----------
  val CLASS_SIZE    = 0
  val CLASS_STATICS = 1
  val CLASS_GCINFO  = 2
  val CLASS_SUPER   = 3
  val CLASS_IFTAB   = 4
  /** Header words: the method table starts CLASS_HEADR words after the class struct. */
  val CLASS_HEADR   = 5

  /** The class's java.lang.Class object, where it has one, from the class struct: a handle
    * as a string constant has it, four words, then the object's four fields (status item
    * 224). BEFORE the struct, so that the header, whose size the microcode knows, stays
    * as every bitstream has it. */
  val CLASS_OBJECT  = -8
  /** The address of the class's name, which is the second of those fields: the length,
    * then two characters to a word. JVMHelp reads it there, to name an exception that
    * nothing caught without making an object. */
  val CLASS_TEXT    = -3

  /** Words per method-table entry (the linker pre-scales indices by it). */
  val METH_STR      = 2
  /** A constant pool's word at this offset points to its class struct. */
  val CP_CLASS      = -1

  // ---- the special-pointer block ------------------------------------------
  val SPECIAL_BOOT           = 0
  val SPECIAL_JVM            = 1
  val SPECIAL_JVMHELP        = 2
  val SPECIAL_MAIN           = 3
  val SPECIAL_STATIC_REFS    = 4
  val SPECIAL_STATIC_REF_CNT = 5
  val SPECIAL_CLONEABLE      = 6
  val SPECIAL_SERIALIZABLE   = 7
  /** Words in the block; the <clinit> table starts here. */
  val SPECIAL_PTRS           = 8

  // ---- derived: offsets from a method table pointer ------------------------
  val MTAB2CLINFO  = -CLASS_HEADR
  val MTAB2GC_INFO = CLASS_GCINFO - CLASS_HEADR
  val MTAB2IFTAB   = CLASS_IFTAB - CLASS_HEADR

  private val header = Seq("CLASS_SIZE" -> CLASS_SIZE, "CLASS_STATICS" -> CLASS_STATICS,
    "CLASS_GCINFO" -> CLASS_GCINFO, "CLASS_SUPER" -> CLASS_SUPER, "CLASS_IFTAB" -> CLASS_IFTAB)
  private val special = Seq("SPECIAL_BOOT" -> SPECIAL_BOOT, "SPECIAL_JVM" -> SPECIAL_JVM,
    "SPECIAL_JVMHELP" -> SPECIAL_JVMHELP, "SPECIAL_MAIN" -> SPECIAL_MAIN,
    "SPECIAL_STATIC_REFS" -> SPECIAL_STATIC_REFS, "SPECIAL_STATIC_REF_CNT" -> SPECIAL_STATIC_REF_CNT,
    "SPECIAL_CLONEABLE" -> SPECIAL_CLONEABLE, "SPECIAL_SERIALIZABLE" -> SPECIAL_SERIALIZABLE)

  require(header.map(_._2).sorted == (0 until CLASS_HEADR),
    s"the class header fields must be exactly words 0..${CLASS_HEADR - 1}, each once: $header")
  require(special.map(_._2).sorted == (0 until SPECIAL_PTRS),
    s"the special-pointer slots must be exactly 0..${SPECIAL_PTRS - 1}, each once: $special")
  require(SPECIAL_BOOT == 0,
    "ClassLayout.SPECIAL_BOOT must be 0: the microcode's invoke_main is handed the block's address itself")
  require(IMAGE_LEN == 0,
    "ClassLayout.IMAGE_LEN must be 0: the loader microcode takes the first word it receives as the length")
  require(Seq(IMAGE_LEN, IMAGE_SPECIAL).sorted == Seq(0, 1),
    s"the image header is words 0 and 1: IMAGE_LEN $IMAGE_LEN, IMAGE_SPECIAL $IMAGE_SPECIAL")

  /** Everything Const.java carries, in order. */
  def fields: Seq[Field] = Seq(
    Field("IMAGE_LEN", IMAGE_LEN, "Image header: the image's length in words (where the heap starts)"),
    Field("IMAGE_SPECIAL", IMAGE_SPECIAL, "Image header: address of the special-pointer block"),
    Field("CLASS_SIZE", CLASS_SIZE, "Class struct: instance size in words"),
    Field("CLASS_STATICS", CLASS_STATICS, "Class struct: pointer to the static primitive fields"),
    Field("CLASS_GCINFO", CLASS_GCINFO, "Class struct: instance GC info (reference-field bitmap)"),
    Field("CLASS_SUPER", CLASS_SUPER, "Class struct: super class struct (negative interface ID for an interface)"),
    Field("CLASS_IFTAB", CLASS_IFTAB, "Class struct: interface table pointer"),
    Field("CLASS_HEADR", CLASS_HEADR, "Class header words: method table = class struct + CLASS_HEADR"),
    Field("CLASS_OBJECT", CLASS_OBJECT, "The class's java.lang.Class object, if it has one, relative to the class struct"),
    Field("CLASS_TEXT", CLASS_TEXT, "Address of the class's name, in that object, relative to the class struct"),
    Field("METH_STR", METH_STR, "Words per method-table entry"),
    Field("CP_CLASS", CP_CLASS, "Constant pool word pointing to its class struct, relative to the pool"),
    Field("MTAB2CLINFO", MTAB2CLINFO, "Class struct relative to the method table"),
    Field("MTAB2GC_INFO", MTAB2GC_INFO, "Instance GC info relative to the method table"),
    Field("MTAB2IFTAB", MTAB2IFTAB, "Interface table pointer relative to the method table"),
    Field("SPECIAL_BOOT", SPECIAL_BOOT, "Special block: boot method struct"),
    Field("SPECIAL_JVM", SPECIAL_JVM, "Special block: first non-Object method struct of JVM (jjp)"),
    Field("SPECIAL_JVMHELP", SPECIAL_JVMHELP, "Special block: first non-Object method struct of JVMHelp (jjhp)"),
    Field("SPECIAL_MAIN", SPECIAL_MAIN, "Special block: main method struct"),
    Field("SPECIAL_STATIC_REFS", SPECIAL_STATIC_REFS, "Special block: address of the static reference fields"),
    Field("SPECIAL_STATIC_REF_CNT", SPECIAL_STATIC_REF_CNT, "Special block: number of static reference fields"),
    Field("SPECIAL_CLONEABLE", SPECIAL_CLONEABLE, "Special block: java.lang.Cloneable class info (0 if absent)"),
    Field("SPECIAL_SERIALIZABLE", SPECIAL_SERIALIZABLE, "Special block: java.io.Serializable class info (0 if absent)"),
    Field("SPECIAL_PTRS", SPECIAL_PTRS, "Special block words; the <clinit> table starts here"))

  /**
   * asm/src/class.inc, exactly. The microcode subtracts where Java adds a
   * negative offset, and walks jjp -> jjhp by a step, so it gets those
   * distances as positive names (each derived here, never restated).
   */
  def asmInclude: String =
    """// SPDX-License-Identifier: GPL-3.0-or-later
      |// Copyright (C) 2026 Peter Yates
      |//
      |// The linked image's class structures for the microcode -- a COPY of
      |// jop.memory.ClassLayout, which is the definition (status item 138).
      |// ClassLayoutTest fails if this file differs from ClassLayout.asmInclude.
      |""".stripMargin +
    Seq(
      "IMAGE_SPECIAL" -> IMAGE_SPECIAL,
      "CLASS_SUPER" -> CLASS_SUPER,
      "CLASS_HEADR" -> CLASS_HEADR,
      "CLASS_PTR_BELOW_CP" -> -CP_CLASS,
      "IFTAB_BELOW_MTAB" -> -MTAB2IFTAB,
      "SPECIAL_JVM" -> SPECIAL_JVM,
      "SPECIAL_JVM_TO_JVMHELP" -> (SPECIAL_JVMHELP - SPECIAL_JVM)
    ).map { case (n, w) => s"#define $n $w\n" }.mkString
}
