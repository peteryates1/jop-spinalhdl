// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.memory

import spinal.core._
import spinal.lib._
import spinal.lib.bus.bmb._

/**
 * JOP Memory System Configuration
 *
 * Defines the memory layout and BMB parameters for the JOP memory subsystem.
 *
 * @param dataWidth      Data path width (32 bits)
 * @param addressWidth   Word address width incl. 2 type bits; numerically = log2(mainMemSize).
 *                       26=64MB, 28=256MB, 30=1GB. (JopTop derives it as
 *                       log2Up(mainMemSize/4)+2 from the memory device.)
 * @param mainMemSize    Main memory size in bytes
 * @param scratchSize    Scratch pad size in bytes (optional fast local memory)
 */
case class JopMemoryConfig(
  dataWidth: Int = 32,
  addressWidth: Int = 24,
  mainMemSize: BigInt = 8 * 1024 * 1024,  // 8MB default
  scratchSize: BigInt = 4 * 1024,         // 4KB scratch pad
  burstLen: Int = 0,                      // 0=no burst (pipelined single-word), 4=SDR, 8=DDR3
  // Words in a burst of the stack cache's page transfers, both ways (status item
  // 228): its own, since the method cache's `burstLen` is chosen by what helps a
  // fill among several cores. None = what the built design's memory takes
  // (JopConfig.builtCoreConfig), or `burstLen` in a core built by hand. 0 or 1 = a
  // word at a time.
  stackBurstLen: Option[Int] = None,
  useOcache: Boolean = true,              // Enable object cache
  ocacheWayBits: Int = 4,                 // log2(entries) — 4 = 16 entries
  ocacheIndexBits: Int = 4,              // log2(fields per entry) — 4 = 16 fields
  ocacheMaxIndexBits: Int = 8,           // max field index addressable (256)
  useAcache: Boolean = true,              // Enable array cache
  acacheWayBits: Int = 4,                 // log2(entries) — 4 = 16 entries
  acacheFieldBits: Int = 2,              // log2(elements per line) — 2 = 4 elements
  acacheMaxIndexBits: Int = 24,          // max array index width (full address space)
  ocacheInvalOnStidx: Boolean = true,   // Invalidate O$ on stidx (method scope change).
                                         // True = WCET-safe (conservative). False = better hit rate.
  acacheInvalOnStidx: Boolean = true,   // Invalidate A$ on stidx (method scope change).
                                         // True = WCET-safe (conservative). False = better hit rate.
                                         // Array data is heap-allocated; stidx doesn't affect it.
  stackRegionWordsPerCore: Int = 0,     // per-core stack spill region size (0 = legacy)
  hasBackendFill: Boolean = false,      // backend provides a MemFill block-zero mechanism
                                         // (SDR); when false the controller uses its own
                                         // per-word ZERO loop (BRAM, DDR3-for-now)
  hasCardTable: Boolean = false,        // HW card-marking write barrier (generational GC, Stage 1)
  // Memory-stall performance counters at IO_PERFCNT. OFF by default: eleven
  // 32-bit counters are not free on a marginal fit, and two boards close under
  // +0.011 ns. Turn on for measurement builds only. Required for DDR2, which
  // has no simulation model and can be profiled no other way.
  hasPerfCounters: Boolean = false,
  cardTableBudgetBytes: Int = 0,        // BRAM bytes for the card table; card size derived from
                                         // (mainMemSize, this). See docs/gc/stage1-card-table-design.md
  // Sets in the DRAM L2 (LruCacheCore), 4 lines each. None = 32 KB on either
  // memory: 512 sets of DDR3's 16-byte lines, 256 of DDR2's 32-byte ones
  // (MemoryControllerFactory). Lower it on parts that cannot afford the cache:
  // item 50 measured a 32 KB L2 as worth only 3-5 %, so this is a cheap trade
  // where logic is tight.
  l2SetCount: Option[Int] = None,
  /** Broadcast this core's stores on the snoop bus even without an O$ or A$
    * of its own. JopCluster sets it on every core of a cluster in which ANY
    * core caches: a cacheless core that kept quiet would leave the others
    * reading their stale copies of what it wrote (status item 204). */
  broadcastStores: Boolean = false,
  /** A one-entry skid buffer (`s2mPipe`) between each core's BMB command and
    * the cluster's arbiter, so a core's `cmd.ready` is a register (status item
    * 41). Without it the arbiter's round-robin choice -- which depends on every
    * OTHER core's command valid -- reaches each core's controller state the same
    * cycle: core X's valid -> arbiter -> bridge ready -> core Y's state, the
    * second-worst family on the A-E115FB 4-core. The buffer passes a command
    * straight through when it is empty, so the arbiter sees the same commands
    * on the same cycles; only a core's own `fire` can come earlier. Set by
    * `JopConfig.builtCoreConfig` for every multi-core DRAM build. */
  registerCmdReady: Boolean = false,
  l2MshrCount: Int = 1                  // DRAM L2 misses allowed in flight at once. 1 = the old
                                         // behaviour, one miss at a time, which is the ~1.8x
                                         // multicore DRAM scaling ceiling. Raising it also widens
                                         // BmbCacheBridge to the same number of outstanding
                                         // requests. Costs registers per entry (a whole cache line
                                         // of write data each) and adds logic to the cmdFifo path
                                         // that already terminates the 4/8-core critical path, so
                                         // check WNS on the first build.
                                         // See docs/architecture/nonblocking-cache-mshr-plan.md
) {
  /** This core has an O$ or an A$, and so listens on the snoop bus. */
  def hasCaches: Boolean = useAcache || useOcache

  /** The configuration with this core's own caches switched off: what two
    * cores of one cluster must agree on (status item 204). A cluster may mix
    * cores with and without the O$ and A$; everything else in the memory
    * system is shared. */
  def withoutCaches: JopMemoryConfig = copy(useOcache = false, useAcache = false, broadcastStores = false)

  /** This core drives the snoop bus: it has a cache, or it was told to. */
  def hasSnoopOut: Boolean = hasCaches || broadcastStores

  require(dataWidth == 32, "Only 32-bit data width supported")
  require(addressWidth >= 16 && addressWidth <= 32, "Address width must be 16-32 bits (30 = 1GB)")
  require(burstLen == 0 || (burstLen >= 2 && (burstLen & (burstLen - 1)) == 0),
    "burstLen must be 0 (no burst) or a power of 2 >= 2")
  require(stackBurstLen.forall(n => n >= 0 && (n & (n - 1)) == 0 && n <= 64),
    "stackBurstLen must be 0 or a power of two up to 64")
  require(!hasCardTable || cardTableBudgetBytes > 0, "hasCardTable requires cardTableBudgetBytes > 0")
  require(!hasCardTable || cardCount >= 32, "card table too small (need >= 32 cards)")
  require(l2SetCount.forall(n => n >= 2 && (n & (n - 1)) == 0),
    "l2SetCount must be a power of two and at least 2 (1 does not elaborate)")
  require(l2MshrCount >= 1 && (l2MshrCount & (l2MshrCount - 1)) == 0,
    "l2MshrCount must be a power of two (it sizes the request-id space)")

  /** Bytes per word */
  def byteCount: Int = dataWidth / 8

  /** Main memory size in words */
  def mainMemWords: BigInt = mainMemSize / byteCount

  // --- Card table (generational GC remembered set) geometry ---
  // See docs/gc/stage1-card-table-design.md. cardShift = log2(words per card);
  // derived as the smallest shift (>= floor) making the table fit the budget.
  def cardMinShift: Int = 2   // >= 4 words (16 B) — no finer than a cache line
  def cardShift: Int = {
    if (!hasCardTable) 0
    else {
      val words = mainMemWords
      val bits  = BigInt(cardTableBudgetBytes) * 8   // bit-packed cards
      var sh = cardMinShift
      while ((words >> sh) > bits) sh += 1
      sh
    }
  }
  /** Number of card bits (covers all of main memory). */
  def cardCount: Int = if (hasCardTable) (mainMemWords >> cardShift).toInt else 0
  /** Card table storage as 32-bit words. */
  def cardWords32: Int = if (hasCardTable) cardCount / 32 else 0

  /** Scratch pad size in words */
  def scratchWords: BigInt = scratchSize / byteCount

  /** Usable memory end (words) — total minus per-core stack regions. */
  def usableMemWords(cpuCnt: Int): Int = {
    if (stackRegionWordsPerCore > 0)
      (mainMemSize / byteCount).toInt - cpuCnt * stackRegionWordsPerCore
    else
      (mainMemSize / byteCount).toInt
  }

  /** lengthWidth: 2 bits for single-word (length=3), wider for burst.
   *  When A$ is enabled with burst, must also accommodate A$ line fill
   *  (acacheFieldBits elements = fieldCnt * byteCount bytes). */
  private def burstLengthWidth: Int = {
    val longest = burstLen max stackBurstLen.getOrElse(0)
    val bcLen = if (longest <= 1) 2
                else log2Up(longest * byteCount)  // e.g. burstLen=4 → log2Up(16) = 4
    if (burstLen > 0 && useAcache) {
      val acLen = log2Up((1 << acacheFieldBits) * byteCount)
      bcLen.max(acLen)
    } else bcLen
  }

  /**
   * Create BMB parameters for the memory interface
   *
   * Note: BMB uses byte addressing, so addressWidth is for bytes not words.
   */
  def bmbParameter: BmbParameter = BmbParameter(
    access = BmbAccessParameter(
      addressWidth = addressWidth + 2,  // Byte address = word address + 2
      dataWidth = dataWidth
    ).addSources(1, BmbSourceParameter(
      contextWidth = 4,       // Context for tracking pending transactions
      lengthWidth = burstLengthWidth,
      canWrite = true,
      canRead = true,
      alignment = BmbParameter.BurstAlignement.WORD
    )),
    invalidation = BmbInvalidationParameter()  // Use defaults (no invalidation)
  )

  /**
   * Create BMB parameters for memory device (e.g., BmbOnChipRam)
   */
  def bmbDeviceParameter: BmbParameter = bmbParameter
}

/**
 * JOP Address Space Constants
 *
 * Memory map (matching VHDL):
 *   0x00000000 - 0x3FFFFFFF : Main memory (00)
 *   0x40000000 - 0x7FFFFFFF : Reserved    (01)
 *   0x80000000 - 0xBFFFFFFF : Scratch pad (10)
 *   0xC0000000 - 0xFFFFFFFF : I/O space   (11)
 */
object JopAddressSpace {
  /** Top 2 bits for address type */
  def ADDR_TYPE_MAIN    = 0  // 00
  def ADDR_TYPE_RESERVED = 1 // 01
  def ADDR_TYPE_SCRATCH = 2  // 10
  def ADDR_TYPE_IO      = 3  // 11

  /** I/O base address (word address, top 2 bits = 11) */
  def IO_BASE: Long = 0xC0000000L

  /** Check address type from top 2 bits */
  def getAddressType(addr: UInt, width: Int): UInt = {
    addr(width - 1 downto width - 2)
  }

  /** Check if address is I/O space */
  def isIoAddress(addr: UInt, width: Int): Bool = {
    getAddressType(addr, width) === U(ADDR_TYPE_IO, 2 bits)
  }

  /** Check if address is scratch pad */
  def isScratchAddress(addr: UInt, width: Int): Bool = {
    getAddressType(addr, width) === U(ADDR_TYPE_SCRATCH, 2 bits)
  }

  /** Check if address is main memory */
  def isMainMemAddress(addr: UInt, width: Int): Bool = {
    getAddressType(addr, width) === U(ADDR_TYPE_MAIN, 2 bits)
  }
}

/**
 * I/O Address Space — Fixed Addresses for jvm.asm Decode
 *
 * JOP I/O addresses are negative values pushed by `bipush` (-128 to -1),
 * giving low-byte range 0x80-0xFF (128 addresses).
 *
 * Only Sys and Uart have fixed addresses (referenced by jvm.asm).
 * All other device addresses are assigned dynamically by IoAddressAllocator
 * at generation time and exported via ConstGenerator.
 *
 * Fixed layout:
 *   0xF0-0xFF  Sys   (16 addrs)  — always present, top of space
 *   0xEE-0xEF  Boot  (2 addrs)   — UART or cfgFlash
 *   0xEC-0xED  Zero  (2 addrs)   — zero-fill DMA regs (BmbMemoryController)
 *   0x80-0xEB  Dynamic (108 addrs) — auto-allocated, packing downward from 0xEB
 */
object JopIoSpace {
  // Fixed base addresses (referenced by jvm.asm)
  val SYS_BASE  = 0xF0  // 16 addrs, 4-bit sub-addr
  val UART_BASE = 0xEE  // Boot device: 2 addrs (UART or cfgFlash), 1-bit sub-addr

  /**
   * SYS'S REGISTER MAP -- the definition (status item 192).
   *
   * Each of Sys's 16 sub-addresses has a READ meaning and a WRITE meaning, and
   * the two are usually different registers: sub-address 1 reads the
   * microsecond counter and writes the timer. Sys decodes these names,
   * ConstGenerator writes them into Const.java as `IO_<name>`, and
   * asm/src/io.inc (`asmInclude`) is the microcode's copy as `io_<name>`.
   * IoSpaceTest holds all three to this.
   *
   * Before item 192 the map was restated in each: Sys decoded literals,
   * ConstGenerator wrote `SYS_BASE + n`, jvm.asm wrote negative numbers, and
   * the named addresses here covered half of it with the wrong name on two
   * (SYS_TIMER was sub-address 2, which is IO_SWINT; the timer is 1).
   *
   * A name with the same sub-address in both directions (EXCPT, LOCK,
   * SIGNAL, PERFCNT) is one Const.java constant.
   */
  object SysRd {
    val CNT        = 0   // clock cycle counter
    val US_CNT     = 1   // microsecond counter
    val INTNR      = 2   // number of the interrupt being taken
    val GC_MUTATOR = 3   // cores running mutator code (item 157)
    val EXCPT      = 4   // the exception code Sys holds
    val LOCK       = 5   // bit 0 halted, bit 1 lock-table full (Ihlu)
    val CPU_ID     = 6
    val SIGNAL     = 7   // boot synchronisation
    val GC_HALTED  = 8   // every other core has stopped (item 158)
    val CPUCNT     = 11
    val PERFCNT    = 12  // the selected performance counter
    val ROOT_DATA  = 13  // the root word IO_ROOT_SEL chose
    val MEM_SIZE   = 14  // usable memory end, in words
    val FPU_CAP    = 15  // bit 0: hardware float
    val all: Seq[(String, Int)] = Seq("CNT" -> CNT, "US_CNT" -> US_CNT, "INTNR" -> INTNR,
      "GC_MUTATOR" -> GC_MUTATOR, "EXCPT" -> EXCPT, "LOCK" -> LOCK, "CPU_ID" -> CPU_ID,
      "SIGNAL" -> SIGNAL, "GC_HALTED" -> GC_HALTED, "CPUCNT" -> CPUCNT, "PERFCNT" -> PERFCNT,
      "ROOT_DATA" -> ROOT_DATA, "MEM_SIZE" -> MEM_SIZE, "FPU_CAP" -> FPU_CAP)
  }
  object SysWr {
    val INT_ENA     = 0   // the program's interrupt enable
    val TIMER       = 1   // arm the timer interrupt
    val SWINT       = 2   // raise a software interrupt
    val WD          = 3   // watchdog
    val EXCPT       = 4   // raise an exception with this code
    val LOCK        = 5   // acquire the global lock (or an Ihlu lock)
    val UNLOCK      = 6
    val SIGNAL      = 7
    val INTMASK     = 8
    val INTCLEARALL = 9
    val PERFCNT     = 12  // select a counter, or reset all (negative)
    val GC_HALT     = 13  // stop every other core
    val ROOT_SEL    = 14  // choose a root word for IO_ROOT_DATA
    val INT_HOLD    = 15  // the system's interrupt hold (item 196)
    val all: Seq[(String, Int)] = Seq("INT_ENA" -> INT_ENA, "TIMER" -> TIMER, "SWINT" -> SWINT,
      "WD" -> WD, "EXCPT" -> EXCPT, "LOCK" -> LOCK, "UNLOCK" -> UNLOCK, "SIGNAL" -> SIGNAL,
      "INTMASK" -> INTMASK, "INTCLEARALL" -> INTCLEARALL, "PERFCNT" -> PERFCNT,
      "GC_HALT" -> GC_HALT, "ROOT_SEL" -> ROOT_SEL, "INT_HOLD" -> INT_HOLD)
  }

  /** Every Sys register by its Const.java name (without `IO_`), both directions. */
  def sysRegisters: Seq[(String, Int)] = (SysRd.all ++ SysWr.all).distinct

  for ((dir, regs) <- Seq("read" -> SysRd.all, "write" -> SysWr.all)) {
    require(regs.map(_._2).distinct.size == regs.size, s"two Sys $dir registers share a sub-address: $regs")
    require(regs.forall { case (_, s) => s >= 0 && s < 16 }, s"a Sys $dir register lies outside Sys's 16: $regs")
  }
  require(sysRegisters.map(_._1).distinct.size == sysRegisters.size,
    s"one name has a different sub-address for read and for write: $sysRegisters")

  /** The exception register, which the memory controller writes directly. */
  def SYS_EXC = SYS_BASE + SysWr.EXCPT

  // Boot device named register addresses (UART or cfgFlash at 0xE0-0xE1)
  def UART_STATUS  = UART_BASE + 0  // Status register
  def UART_DATA    = UART_BASE + 1  // Data register

  // Zero-fill DMA registers, owned by BmbMemoryController (not an I/O slave).
  // Reserved just below the boot device so the auto allocator (packs down from
  // 0xED) never assigns them; markRange'd in IoAddressAllocator.
  val ZERO_BASE    = 0xEC  // 2 addrs, 1-bit sub-addr
  def ZERO_START   = ZERO_BASE + 0  // write: start word address (latch)
  def ZERO_END     = ZERO_BASE + 1  // write: end word address (launch, exclusive)

  // THE ABSENT BLOCK (status item 121). Never allocated, so nothing answers
  // it: Const.java gives every device a build lacks this address (IO_ABSENT),
  // and a driver for an absent device reads 0 and writes nowhere -- by
  // construction. It used to be IO_BASE + 0 by luck, the LAST address the
  // downward allocator reaches, so a full I/O space put a real device there.
  // 16 addresses: the largest device's span, so IO_MDIO (IO_ETH + 8) stays in it.
  val ABSENT_BASE = 0x80
  val ABSENT_SIZE = 16

  // Card-table registers (generational GC, Stage 1), decoded in JopCore (I/O
  // slave). 8 addrs, 3-bit sub-addr, 8-aligned so a[7:3] selects the block.
  // Reserved in IoAddressAllocator so the auto allocator skips them.
  val CARD_BASE      = 0xE0  // 8 addrs, 3-bit sub-addr
  /** The card registers' sub-addresses (`cardSel`). JopCore and
    * `CardTable.control` decode these; before item 192 both decoded literals. */
  object CardReg {
    val TENURE_LO = 0  // write: tenure base word address
    val TENURE_HI = 1  // write: tenure top word address (exclusive)
    val IDX       = 2  // write: 32-card word index for the next DATA read
    val DATA      = 3  // read:  32 cards at IDX
    val SHIFT     = 4  // read:  cardShift (log2 words per card)
    val COUNT     = 5  // read:  number of 32-card words in the table
    val CLEAR     = 6  // write: clear word=value (or -1 => clear all)
  }
  def CARD_TENURE_LO = CARD_BASE + CardReg.TENURE_LO
  def CARD_TENURE_HI = CARD_BASE + CardReg.TENURE_HI
  def CARD_IDX       = CARD_BASE + CardReg.IDX
  def CARD_DATA      = CARD_BASE + CardReg.DATA
  def CARD_SHIFT     = CARD_BASE + CardReg.SHIFT
  def CARD_COUNT     = CARD_BASE + CardReg.COUNT
  def CARD_CLEAR     = CARD_BASE + CardReg.CLEAR

  // THE WIDE WINDOW (status item 220, step 3.4). A generic device, one
  // described with RegIf, is at a word address in -32768..-257, which is Java's
  // `sipush` range less the page -256..-1. That page is the core's: its own
  // registers, and the devices it had before. An address here is written as the
  // low bits of the word address: 0x80-0xFF in the core's page, as always, and
  // 0x8000-0xFEFF in the window.
  //
  // A BUILD WITH A WIDE DEVICE DECODES 16 BITS, every other build 8, whose RTL
  // is what it was. The width is the BUILD'S, so every core has it (JopCoreConfig.
  // ioAddrBits): a core decoding 8 bits takes -264 for -8, its own Sys.
  val WIDE_BASE = 0x8000
  val WIDE_TOP  = 0xFEFF
  def isWide(base: Int): Boolean = base >= 0x100

  // Where a wide type a build lacks is (IO_ABSENT_WIDE): the core's page below
  // the addresses it uses, -256..-129. Nothing is ever placed there, and in
  // either width nothing answers it. Its size bounds a wide device's.
  val ABSENT_WIDE_BASE = 0x00
  val ABSENT_WIDE_SIZE = 128

  /** The word address, as Java has it, of an I/O address as written above. */
  def wordAddress(addr: Int): Int = if (isWide(addr)) addr - 0x10000 else addr - 0x100

  /** `m` in the core's page alone. With 8 bits there is no other page. */
  def inCorePage(a: UInt, m: Bool): Bool =
    if (a.getWidth > 8) a(a.high downto 8).andR && m else m

  /** An address in the core's page, as an ioAddr of `bits` bits. */
  def corePageAddress(addr: Int, bits: Int): UInt = U(wordAddress(addr) & ((1 << bits) - 1), bits bits)

  // Hardware address-match predicates for fixed devices (operate on the whole ioAddr)
  def isSys(a: UInt): Bool   = inCorePage(a, a(7 downto 4) === (SYS_BASE >> 4))
  def isUart(a: UInt): Bool  = inCorePage(a, a(7 downto 1) === (UART_BASE >> 1))
  def isZero(a: UInt): Bool  = inCorePage(a, a(7 downto 1) === (ZERO_BASE >> 1))
  def isCard(a: UInt): Bool  = inCorePage(a, a(7 downto 3) === (CARD_BASE >> 3))

  // Sub-address extraction for fixed devices
  def sysAddr(a: UInt): UInt  = a(3 downto 0)
  def uartAddr(a: UInt): UInt = a(0 downto 0)
  def zeroSel(a: UInt): UInt  = a(0 downto 0)  // 0 = START, 1 = END
  def cardSel(a: UInt): UInt  = a(2 downto 0)

  /** An I/O address as the microcode loads it: the low byte, sign-extended. */
  def asmAddr(addr: Int): Int = addr - 256

  /** asm/src/io.inc, exactly: every Sys register, the boot device and the
    * exception codes, by the names the microcode uses. */
  def asmInclude: String = {
    val regs = sysRegisters.map { case (n, s) => s"io_${n.toLowerCase}" -> asmAddr(SYS_BASE + s) } ++
      Seq("io_status" -> asmAddr(UART_STATUS), "io_uart" -> asmAddr(UART_DATA),
          // the same boot device, when it is the configuration flash or USB
          "io_cf_status" -> asmAddr(UART_STATUS), "io_cf_data" -> asmAddr(UART_DATA),
          "usb_status" -> asmAddr(UART_STATUS), "usb_data" -> asmAddr(UART_DATA))
    val excs = ExcCode.all.map { case (n, c) => s"exc_${n.toLowerCase}" -> c }
    """// SPDX-License-Identifier: GPL-3.0-or-later
      |// Copyright (C) 2026 Peter Yates
      |//
      |// The I/O addresses and exception codes the microcode uses -- a COPY of
      |// jop.memory.JopIoSpace and jop.memory.ExcCode, which are the definition
      |// (status item 192). IoSpaceTest fails if this file differs from
      |// JopIoSpace.asmInclude. An I/O address is negative: 0xF0 is -16.
      |""".stripMargin +
      (regs ++ excs).map { case (n, v) => s"$n = $v\n" }.mkString
  }
}

/**
 * THE EXCEPTION CODES -- the definition (status item 192).
 *
 * A code written to Sys's EXCPT register raises `sys_exc`, whose handler,
 * JVMHelp.handleException, reads it back and throws the matching
 * preallocated exception. Sys raises SPOV itself; the memory controller
 * writes NP and AB; the microcode writes NP, AB and MON. ConstGenerator writes
 * these into Const.java as `EXC_<name>` and asm/src/io.inc as `exc_<name>`.
 *
 * Item 192 removed two codes nothing produced: ROLLBACK (4), from the RTTM
 * this JOP does not have, and DIVZ (8) -- division by zero is thrown by the
 * Java and microcode handlers directly, never raised through Sys.
 */
object ExcCode {
  val SPOV = 1  // stack overflow (Sys, from the stack stage)
  val NP   = 2  // null pointer
  val AB   = 3  // array bounds
  /** monitorenter's lock request failed: Ihlu's lock table is full. It is
    * thrown as IllegalMonitorStateException. */
  val MON  = 5
  val all: Seq[(String, Int)] = Seq("SPOV" -> SPOV, "NP" -> NP, "AB" -> AB, "MON" -> MON)
  require(all.map(_._2).distinct.size == all.size && all.forall(_._2 > 0),
    s"exception codes must be distinct and non-zero: $all")
}

/**
 * Memory Controller Operation Type
 *
 * Encodes the type of memory operation being requested.
 */
object MemOpType extends SpinalEnum {
  val IDLE, READ, WRITE, GETFIELD, PUTFIELD, IALOAD, IASTORE, BCFILL, GETSTATIC, PUTSTATIC, COPY = newElement()
}
