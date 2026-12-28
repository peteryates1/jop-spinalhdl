# Method Cache Review: Implementation vs. Publications

> **History (2026-08).** A review of the method cache, against the papers. How to size it
> now is in the [tuning guide](../architecture/tuning-guide.md).

This document reviews the SpinalHDL method cache (`MethodCache.scala`) against
the design proposals in Martin Schoeberl's publications, particularly the PhD
thesis, the `ca4rts` journal paper, the `jtres_cache` conference paper, the
`cache_dac2007` DAC paper, and the Patmos-era papers (`mcpat`, `mcana`,
`spmvsmc`).

Source material: 200 publications archived in `../jop-publications/` with a
full index in `../jop-publications/INDEX.md`.

## Background: What the Papers Proposed

The method cache is JOP's signature architectural contribution — an instruction
cache that stores **complete methods** and only fills on `invoke` and `return`.
All other instructions are guaranteed hits. This eliminates instruction cache
interference with data access and reduces WCET analysis from per-instruction
cache modeling to call-tree analysis.

### Key Design Principles from Publications

**1. Whole-method loading** (thesis, Section 5.8):

> "A complete method is loaded into the cache on both invocation and return.
> This cache fill strategy lumps all cache misses together and is very simple
> to analyze."

**2. Variable-block organization** (thesis, Section 5.8.3):

> "Several cache blocks, all of the size as the largest method, are a waste of
> cache memory. Using smaller block sizes and allowing a method to span over
> several blocks, the blocks become very similar to cache lines. The main
> difference from a conventional cache is that the blocks for a method are all
> loaded at once and need to be consecutive."

**3. FIFO (next-block) replacement** (thesis, Section 5.8.3; `cache_dac2007`):

> "A next pointer indicates the start block for a new function. After loading
> the new function the pointer is incremented by the number of blocks the new
> loaded functions consumes."

LRU was rejected because: "With varying block numbers per method, an LRU
replacement becomes impractical. When the method found to be LRU is smaller
than the loaded method, this new method invalidates two cached methods."

The stack-oriented alternative was rejected because: "if method b() is the
size of one block, all methods can be held in the cache using the next block
policy, but b() and c() would be still exchanged using the stack policy."

**4. Tag-only lookup with data in JBC RAM** (thesis, handbook):

> "The fully loaded method and relative addressing inside a method also result
> in a simpler cache. Tag memory and address translation are not necessary."

The JBC RAM itself serves as the data storage, with the method cache managing
only tags and block allocation.

**5. Default configuration** (tparch, handbook):

> "JOP contains the proposed method cache. The default configuration is 4 KB,
> divided into 16 blocks of 256 Bytes. The replacement strategy is FIFO."

**6. WCET analysis: the "all-fit" approach** (handbook, `wcetana`, `mcana`):

> "Within a loop it is statically analyzed if all methods invoked and the
> invoking method, which contains the loop, fit together in the method cache.
> If this is the case, all methods miss at most once in the loop."

**7. No interference with data access** (thesis, Section 5.8.5):

> "A method cache, with cache fills only on invoke and return, does not
> interfere with data access to the main memory. Data in the main memory is
> accessed with getfield and putfield, instructions that never overlap with
> invoke and return."

**8. Latency hiding** (thesis, handbook):

> "For short methods, the load time of the method on a cache miss, or part of
> it, is hidden by microcode execution."

For `invokestatic`, up to 37 cycles of cache load can be hidden.

## Implementation Overview

The SpinalHDL method cache consists of:

- `spinalhdl/src/main/scala/jop/memory/MethodCache.scala` (155 lines)
  — tag-only lookup with FIFO replacement
- Integration in `BmbMemoryController.scala` (states `BC_CACHE_CHECK`,
  `BC_FILL_R1`, `BC_FILL_LOOP`, `BC_FILL_CMD`)
- JBC RAM as data storage (word write port driven by the memory controller)
- Formal verification in `spinalhdl/src/test/scala/jop/formal/MethodCacheFormal.scala`
- Configuration in `JopCoreConfig.scala` (`jpcWidth=13`, `blockBits=6` since 2026-08-20; was 11/4)

### Hardware Structure

- **64 blocks** (`blockBits=6`), variable-block organization
- **8 KB total** (`jpcWidth=13`, 2^13 = 8192 bytes)
- **32 words per block** (128 bytes)
- **18-bit tags** per block, plus a valid bit per block
- **FIFO replacement** via `nxt` pointer
- **Pre-computed clear mask** for efficient block eviction

### State Machine

- **IDLE**: Ready for lookup
- **S1**: Parallel tag check — hit returns to IDLE (2-cycle path), miss goes to S2
- **S2**: Evict displaced blocks, write new tag, advance `nxt` — returns to IDLE (3-cycle path)

After S1/S2, the memory controller checks `inCache`:
- **Hit**: `BC_CACHE_CHECK` → IDLE (method already in JBC RAM)
- **Miss**: `BC_CACHE_CHECK` → `BC_FILL_R1` → `BC_FILL_LOOP` (fill method from main memory)

## Mapping: Paper Proposals → Implementation

| Paper Proposal | Implementation | Assessment |
|---|---|---|
| Variable-block organization (N blocks, consecutive) | 64 blocks, methods span 1+ blocks, consecutive allocation | Exact match |
| FIFO (next-block) replacement | `nxt` pointer, advances by `nrOfBlks + 1` on miss | Exact match |
| Tag-only lookup, JBC RAM is data | `MethodCache` manages tags only, JBC write driven by memory controller | Exact match |
| Default 4 KB / 16 blocks | Default `jpcWidth=13` (8 KB) / 64 blocks | Larger than the paper's default since 2026-08-20; it was 2 KB / 16 blocks, and that cost 35 % of Kfl — see note below |
| Whole method load on invoke/return | `bcRd` triggers lookup + fill; pipeline issues `bcRd` on invoke/return | Correct |
| No data access interference | Method fill uses BMB bus only during BC_FILL states, no overlap with getfield/putfield | Correct |
| Latency hidden by microcode | Fill runs concurrently with pipeline (pipeline stalls only if JBC RAM not yet ready) | Correct |
| Modulo-wrapping cache address | `blockBits`-width unsigned arithmetic wraps naturally | Correct |
| Pre-computed clear mask | `clrVal` register updated every cycle, used in S2 for one-cycle eviction | Correct |

### Note on Cache Size — MEASURED 2026-08-20, and the old note was wrong

This section used to read: *"The papers describe a default of 4 KB / 16 blocks.
The SpinalHDL default is `jpcWidth=11` (2 KB) / 16 blocks... The `jtres_cache`
paper shows that even 1 KB / 8 blocks outperforms fixed-block caches at 2-4 KB,
so 2 KB / 16 blocks is a reasonable embedded configuration."*

**It is not reasonable — it cost 35 % of Kfl's throughput.** The default is now
`jpcWidth=13` / `blockBits=6` (8 KB, 64 blocks), measured on four boards:

| board | Kfl | UdpIp |
|---|---|---|
| CYC5000 SDR | +41.5 % | +32.7 % |
| A-E115FB DDR2, Wukong SDR + DDR3 | +35 % | +27.7 % |
| Colorlight i5 SDR | +26.9 % | +21.0 % |

Two errors in the old reasoning, both instructive:

1. **It compared the wrong quantity.** The `jtres_cache` result is that a
   VARIABLE-block cache beats a FIXED-block cache of the same size. That says
   nothing about whether 2 KB is enough — it is a comparison between
   organisations, not a floor on capacity.
2. **It noticed the discrepancy and explained it away.** The note itself
   observed the default was HALF the paper's, then reasoned rather than
   measured. The sweep (`MethodCacheSweepSim`) took about an hour and settled
   it; the reasoning had stood for years.

The dominant term is **fragmentation, not capacity**: only a method's FIRST
block carries a tag, so block COUNT caps how many methods are resident. On
UdpIp, doubling the SIZE at constant block count changed nothing (23.2 % ->
23.1 % miss) while doubling the COUNT at constant size removed 99.5 % of the
fill traffic. `jpcWidth` and `blockBits` are both configurable, and
`mcache=<jpcWidth>/<blockBits>` on `JopTopVerilog` sets them per build.

## What the Implementation Does Well

### 1. Valid Bit Bug Fix

The original VHDL used `tag=0` as an "invalid" marker. This causes false hits
when a method happens to reside at address 0, because evicted blocks (whose
tags are zeroed) would match. The SpinalHDL version adds a separate `tagValid`
bit per block (`MethodCache.scala:64-66`), correctly distinguishing invalid
blocks from methods at address 0.

### 2. Pre-Computed Clear Mask

The VHDL computes the clear mask in a separate clocked process each cycle. The
SpinalHDL version matches this with `clrVal` (`MethodCache.scala:89-93`),
ensuring that when S2 fires, the blocks to evict are already identified with
no combinational delay. The wrapping arithmetic `U(j) - nxt` handles the
modulo ring-buffer correctly.

### 3. Clean Separation of Tag Logic and Data Fill

The `MethodCache` component handles only tag lookup and replacement. The
memory controller handles the actual data transfer (BMB reads → JBC writes).
This matches the papers' design where the tag logic is much simpler than a
conventional cache because there's no address translation.

### 4. Burst Mode Support

The memory controller supports both pipelined single-word reads (`burstLen=0`)
and burst reads (`burstLen=4,8`). The papers noted that the method cache is
well-suited to burst memories because whole methods are loaded at once:

> "This is a result of the complete method transfers when a miss occurs and is
> clearly an advantage for main memory systems with high latency." (jtres_cache)

The burst path issues one burst per batch of `burstLen` words, processing
streaming responses until `rsp.last`, then issuing another burst if more words
remain.

### 5. Pipelined Fill (Non-Burst Path)

In `BC_FILL_LOOP`, the controller attempts to issue the next BMB read command
in the same cycle as processing the previous response (`BmbMemoryController.scala:863-871`). This overlaps read latency with JBC write, minimizing fill
duration.

### 6. Formal Verification

Four BMC properties verified with Z3:

1. `rdy` is true iff state is IDLE
2. Valid state transitions only (IDLE→S1→IDLE or IDLE→S1→S2→IDLE)
3. `find` triggers IDLE→S1 transition
4. `inCache` is stable when not in S1 state

## Potential Issues

### 1. find Not Gated by Method Cache Readiness

`BmbMemoryController.scala:609` issues `mcacheFind := True` when `bcRd` fires
in IDLE, then transitions to `BC_CACHE_CHECK`. The `BC_CACHE_CHECK` state
waits for `methodCache.io.rdy` before reading the result. This is correct.

However, `find` is wired directly as a combinational signal
(`MethodCache.scala:115`), and the method cache transitions to S1 on the same
clock edge. If `bcRd` could somehow fire when the method cache is not in IDLE
(e.g., a second `bcRd` while BC_CACHE_CHECK is waiting), the `find` pulse
would be ignored since the method cache is not in IDLE. The memory controller's
state machine prevents this because `bcRd` is only processed in the IDLE state,
so this is safe — but it relies on the controller never issuing `find` outside
IDLE.

### 2. ~~Last-Match-Wins Tag Check~~ — VERIFIED

`MethodCache.scala:128-134` — The parallel tag check uses a `for` loop where
later matches override earlier ones ("last match wins"). If the same method tag
appears in multiple blocks (which shouldn't happen with correct FIFO behavior),
the highest-numbered matching block would be selected. With FIFO replacement,
duplicate tags should be impossible because the old entry is cleared before the
new one is written.

**Status: VERIFIED** (commit 6a53232). Formal property "tag uniqueness: at most
one valid block per tag value" added to `MethodCacheFormal.scala` and passes
with BMC depth 10. The `assumeControllerContract` helper constrains inputs per
the memory controller contract (find only in IDLE, bcAddr/bcLen stable during
S1/S2).

### 3. ~~nrOfBlks Computed from Live Input~~ — DOCUMENTED

`MethodCache.scala:80` computes `nrOfBlks` directly from `io.bcLen`, which
changes freely while the method cache is in S1 or S2. The value is used in
S2 for both the clear mask (`clrVal`, updated every cycle) and the FIFO
pointer advance (`nxt := nxt + nrOfBlks + 1`).

The `clrVal` register is updated every cycle from the current `nrOfBlks`, so
if `io.bcLen` changes between S1 and S2, `clrVal` in S2 reflects the new
value, not the value at the time of `find`. Similarly, the FIFO advance in S2
uses the current `nrOfBlks`.

**Status: BY DESIGN** (commit 6a53232). The memory controller holds `bcFillLen`
and `bcFillAddr` steady in registers (`BmbMemoryController.scala:192`), so
`io.bcLen` and `io.bcAddr` don't change during the lookup. This is documented
as an explicit contract in `MethodCache.scala`:

```
// Contract: the memory controller must hold bcLen and bcAddr steady from the
// find pulse through S2 completion. BmbMemoryController satisfies this via
// its bcFillLen/bcFillAddr registers which are captured before find fires.
```

Adding redundant registers to the method cache would waste 20 FFs without
functional benefit, since the controller already guarantees input stability.
Formal verification (`assumeControllerContract`) explicitly assumes this
contract and all 9 properties pass.

### 4. ~~Default 2 KB May Be Tight for Complex Applications~~ — CONFIRMED AND FIXED

The papers evaluated benchmarks where 4 KB / 16 blocks was the default, and
noted:

> "For most benchmarks a method cache size in the range between 4 and 16 KB"
> shows good hit rates. (mcpat)

The `spmvsmc` paper showed that WCET analysis pessimism grows when methods
don't all fit:

> "SPM WCET analysis has no pessimism at all. But the M$ WCET analysis may
> involve pessimism for any program that is larger than the local memory size."

With the old 2 KB and 16 blocks of 128 bytes each, methods larger than 128
bytes spanned multiple blocks, consuming the 16-entry namespace quickly. The
threshold for the all-fit analysis became tighter. At 8 KB / 64 blocks the
block size is unchanged at 128 bytes — the namespace is what grew.

**This was right, and calling it "a configuration choice rather than a bug"
was the mistake.** The mechanism named here — "consuming the 16-entry namespace
quickly" — is exactly what the 2026-08-20 sweep measured: at 2 KB, Kfl missed
34.8 % of method lookups and UdpIp 23.2 %, and fixing the geometry was worth
+35 % and +27.7 % on hardware.

The lesson is about disposition, not analysis. The analysis in this section was
correct and specific; it was filed as a note for "users targeting platforms with
more BRAM" rather than measured. Nothing about it needed hardware to check —
`MethodCacheSweepSim` counts misses in simulation and took an hour to write.

Fixed: the default is now 8 KB / 64 blocks. Timing was never the obstacle
(A-E115FB slack is identical at 16, 32, 64 AND 128 blocks, because the DDR2 PHY
owns the critical path), and the cost is 9-31 % of block RAM.

### 5. ~~Formal Verification Gaps~~ — ADDRESSED

**Status: FIXED** (commit 6a53232). 5 new formal properties added to
`MethodCacheFormal.scala` (4 → 9 total), all passing:

- **Tag uniqueness** (BMC depth 10): At most one valid block per tag value
- **FIFO pointer advance** (BMC depth 6): `nxt` advances by `nrOfBlks + 1` in
  S2, stable outside S2
- **Tag write after miss** (BMC depth 6): After S2, `tag(nxt_old)` is valid
  with the correct address
- **Hit after miss** (BMC depth 8): If tag still present, subsequent find
  produces `inCache=True`
- **Clear mask correctness** (BMC depth 6): S2 invalidates exactly the
  displaced blocks, nxt block gets new tag

Uses `smallCache()` helper (4 blocks, `jpcWidth=11`, `blockBits=2`,
`tagWidth=8`) for Z3 tractability, and `assumeControllerContract()` to
constrain inputs per the memory controller's documented contract.

### 6. No Invalidation Support

The method cache has no `inval` input, unlike the array cache and object
cache. The papers don't discuss method cache invalidation since Java bytecode
is immutable — methods don't change at runtime. This is correct for standard
Java execution.

However, if the system needs to support dynamic class loading or method
replacement (e.g., for debugging or hot-patching), there's no way to flush
the method cache short of resetting the processor. This is unlikely to be a
practical concern for the target embedded real-time domain.

## Comparison with Patmos Method Cache (mcpat)

The `mcpat` paper describes a more advanced method cache for the Patmos
processor with features not present in the JOP version:

| Feature | Patmos (mcpat) | JOP (SpinalHDL) |
|---|---|---|
| Variable-size (no block granularity) | Supported | No — uses fixed blocks |
| Compiler function splitting | Yes — splits large functions | Not applicable (Java methods) |
| Dual-issue support (even/odd banks) | Yes | No — single-issue |
| LRU for fixed-block variant | Discussed | Not implemented (FIFO only) |
| Hardware cost (16 entries, 4 KB) | ~1370 LCs (fixed-block) | ~150 LEs (tag registers only) |

The JOP method cache is intentionally simpler because JOP is a stack machine
executing Java bytecode, where methods are typically small (the thesis reports
average method sizes of 50-100 bytes for embedded applications). The Patmos
method cache targets C code with potentially larger functions and dual-issue
pipelines.

## Alignment with WCET Analysis Framework

The implementation supports the "all-fit" analysis from the publications:

1. **FIFO replacement** enables persistence analysis — if all methods in a
   scope fit in N blocks, each is loaded at most once
2. **Deterministic miss timing** — miss cost depends only on method length
   and memory latency, both statically known
3. **No pipeline interaction** — the cache fill is a bus-level operation,
   not entangled with pipeline state
4. **64 blocks** provides the capacity for the all-fit analysis in typical
   embedded Java programs. At the former 16 it did not: Kfl missed 34.8 % of
   method lookups and UdpIp 23.2 %, so neither program's working set was
   anywhere near conflict-free

The `mcana` scope-based analysis directly applies to this implementation:

> "For all variations of the method cache, a memory block is conflict-free if
> the number of distinct code blocks is less than or equal to the associativity
> of the cache and the total size of all the distinct accessed code blocks is
> less than or equal to the size of the method cache."

## Summary

The SpinalHDL method cache is a faithful implementation of the papers' design,
with a meaningful bug fix (valid bit per block) and clean engineering (separate
tag/data paths, burst support, pipelined fill). The architecture exactly
matches the published variable-block FIFO method cache.

Remaining concerns:

1. ~~**nrOfBlks from live input**~~ — **BY DESIGN**: documented contract with
   memory controller, formally verified with `assumeControllerContract`
2. ~~**Last-match-wins tag check**~~ — **VERIFIED**: tag uniqueness formally
   proven (BMC depth 10)
3. ~~**Formal verification gaps**~~ — **FIXED**: 5 new formal properties (9
   total) covering tag uniqueness, FIFO advance, tag write, hit-after-miss,
   clear mask correctness
4. **2 KB default** — half the paper's 4 KB default, which may limit all-fit
   analysis scope for larger applications (configuration choice, not a bug)
