# Item 165 — ~~a GC halt stops a core only at its next memory access, so a collection can run while another core executes, and without a stack cache corrupt that core's locals~~ — CLOSED 2026-11-12: a halted core stops at its next bytecode boundary and is acknowledged only once stopped; on the board an unfixed control computed wrong sums and the fixed build none

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 165](../current-status.md#item-165).


**CLOSED 2026-11-12: fixed in RTL, and verified on the board against an
unfixed control.** Both parts of the fix named below:

1. **A bounded stop.** `sys_gcstop` (`jvm.asm`) is `wait; wait; nop nxt`,
   appended to the file so that no other microcode address moved: three ROM
   words in each variant, and jump-table entry 0xF2 (`JopInstr`'s reserved
   `resF2`, which Jopa now reports as `sysGcStopAddr`). While `gcFlushReq` is
   high -- another core's GC halt, and this core no lock owner -- the bytecode
   fetch dispatches it in place of the next bytecode, with the jpc increment
   suppressed as for an exception. Priority is exception > GC stop >
   interrupt, and an interrupt is not acknowledged on a dispatch the stop takes,
   so it stays pending. The halt is part of `bsy`, so the second `wait` holds
   the core at that bytecode boundary until the release, and `nxt` then
   dispatches the bytecode that waited. `JopCore` registers the request first,
   keeping the lock manager's cross-core arbitration off the microcode-address
   path; a cycle late costs at most one more bytecode.
2. **An acknowledgement that means stopped.** Each core reports `coreStopped`
   (`JopCore`): held on a `wait` (`FetchStage.atWait`) with no pending store,
   compute-unit operation or stack-cache transfer (`JopPipeline.waitHeld`), no
   stack write still landing (`StackStage.writesQuiet`), its memory controller
   IDLE and no device busy. `CmpSync` and `Ihlu` AND it into `othersHalted`
   beside `halted` and `stackFlushed`. A halted core cannot leave such a wait,
   so once the acknowledgement rises it stays up until the release.

**Three of those terms were found by the probe, not reasoned out first.**

- **The card-table clear's busy** is the collector's own sweep, which the
  cluster drives into every core. Counted in `coreStopped`, it dropped the
  acknowledgement once per collection, during the collector's own card clear.
- **The memory controller's `!busy`** is also true in the cycle a response
  arrives and in the one-cycle exception states, so `coreStopped` uses its
  IDLE state.
- **A stack write still landing.** The last instruction before the wait writes
  its bank a cycle after decode and marks it dirty a cycle after that, so
  "stopped and flushed" read true for one cycle before that write and the flush
  it triggered. The acknowledgement rose and fell after 1 cycle, twice in 8
  collections. It now waits for the second flush: 4,270-4,278 cycles in those
  collections instead of ~2,135.

**Green 2026-11-12,** the three runs that were red:

| run | collections | acknowledgement | core 1 after it: executed / memory transaction | result |
|---|---|---|---|---|
| `JopSmpStackLoopSim`: no stack cache | 8 | 5 cycles after the halt, never withdrawn | 0 / 0 | every pass right |
| `JopSmpStackLoopCacheSim`: stack cache | 8 | after its flush, never withdrawn | 0 / 0 | every pass right |
| the same, running `SmpGcTest.jop` | 16 | after its flush, never withdrawn | 0 / 0 | `SMPGC OK` |

Core 1 now runs 3-4 cycles into each collection, its way to the stop, all of
them before the acknowledgement.

**Regressions, all on the final RTL:**

- **What CI runs.**
  - The README walk-through, steps 1-8, in a cold clone: OK, including JopSim
    (3b) and the two-core GC simulation (8).
  - The four JVM suites, judged by `check-doall-log.sh`: 68/68, 68/68, 68/68,
    and DeepAll 4/4.
  - Formal: 147 passed. CI's simulation tests: 739 passed, 1 ignored. The
    `hardware` project's tests: 12 passed. Verilog generation: OK.
- **What CI does not run.**
  - `JopSmpStackCacheSdramSim`: STACKROOT OK through 6 minor collections, and
    `SMPGC OK`.
  - `SmpDeepFlush` under the probe: OK (three banks and rotation); 6
    collections, the acknowledgement never withdrawn.
  - `JopJvmTestsSmpBramSim`: 68/68 on two cores. `ParkLoopStallReadTest`: pass.
  - `JopGcHaltDeadlockSim`, 4 cores with CmpSync (a diagnosis harness, not
    pass/fail): neither a crash nor a wedge in 75M cycles. It ended
    "inconclusive" in `SmpGcTest`'s phase 2, with 9 minor collections and
    `lost 0`; its own check reads "Stop-the-world HOLDS". A control run on
    the unfixed tree is IDENTICAL at every 2M-cycle checkpoint to the end --
    collections, phase, and each core's live-tick count -- and ends the same
    way, so the CmpSync-contended stretch from 40M with no collection is not
    this fix's.
- **Each new property was proved able to fail, each with its own mechanism
  broken in a copy:**
  - `stopped` dropped from the acknowledgement: both "not stopped" properties
    fail.
  - jpc advanced on a GC-stop dispatch: the bytecode-fetch property fails on its
    jpc assertion.
  - The jump table's GC-stop branch disabled: "GC stop outranks an interrupt"
    fails, but only at BMC depth 4. At the file's depth 2 none of
    `JumpTableFormal`'s four assertions had ever been checked; all four now run
    at depth 4 and hold.

**Guard:**
- **Simulation.** `JopSmpStackLoopSim` and `JopSmpStackLoopCacheSim` (the
  latter also with `SmpGcTest.jop` and `SmpDeepFlush.jop`) fail on any cycle
  core 1 executes, or has a memory transaction in flight, after the
  acknowledgement. Not run by CI.
- **Formal.** `CmpSyncFormal` and `IhluFormal`: "othersHalted is FALSE while a
  halted core has not stopped", with Ihlu's control. `BytecodeFetchStageFormal`:
  "a GC stop dispatches sys_gcstop, leaves jpc on the bytecode, takes no
  interrupt". `JumpTableFormal`: "GC stop outranks an interrupt when no
  exception", at BMC depth 4 ([item 180](../current-status.md#item-180)).

**On the board, 2026-11-12.** EP4CGX150, `ep4cgx150Smp 8 50`, the
arbiter-limited configuration: 8 cores at 50 MHz. Both bitstreams meet timing
(worst setup slack +0.526 ns for the control). The control is the unfixed
commit `3ec4496` with the same app. All runs via `hw_verify.py`, transcripts in
`build/ep4cgx150Smp-8-50/hw_verify.run*.txt`.

| bitstream | `SmpStackLoop`, 7 cores looping, 8 minor collections | `SmpGcTest` |
|---|---|---|
| unfixed control | **FAIL: 51 wrong sums in 1,736 passes, on all 7 cores** (first 176,090,761) | -- |
| fixed | OK, 3 of 3 runs: 1,687 passes, 0 wrong | `SMPGC OK`, 3 of 3: `minors 10 verified 192 errors 0`, `lost 0`, `haltLeak 0`, STACKROOT OK |

The fixed build makes fewer passes in the same collections because its looping
cores now actually stop for each one.

- **No area cost:** the two 8-core builds use 96,425 and 96,436 logic elements.
- **`SmpStackLoop` changed on the way.** It now keeps every result per core.
  Its first 8-core run stalled because all cores shared one `cpuId` static and
  read back each other's ids; each core now reads `IO_CPU_ID` itself.
- **Twelve cores at the default method cache did not fit.** `ep4cgx150Smp 12 36`
  at `13/6` failed after 6 h 59 min: Quartus gave up routing twice on regional
  congestion, and its last attempt ended with routing resources still needed by
  more than one signal, "Can't fit design in device". That is what [item
  1](../current-status.md#item-1) has recorded since 2026-08-23 -- at 12 cores only the `14/5`
  method cache routes -- so it says nothing about this fix. The 12-core `14/5`
  build was not tried. (The commit that closed this item put the failure down to
  the design growing since August, at "~98% of the device"; both were wrong.)

*Below: the investigation, as recorded before the fix.*

**Investigated 2026-11-12: a GC halt stops a core only at its next memory
access, and the acknowledgement does not wait for that.**

- **Why.** The halt reaches a core as `bsy`, and the fetch stage freezes on
  `bsy` only at a microcode `wait` (`pcwait && io.bsy`, `FetchStage`). In
  `jvm.asm` the local loads and stores, `iinc`, arithmetic, `goto` and the `if*`
  branches have no `wait`, so a loop built from them never stops for a
  collection. Without a stack cache the acknowledgement is `halted` alone, one
  cycle after the halt; with one it is `halted && stackFlushed`, which a running
  core keeps undoing.
- **The collector reads the acknowledgement once** (`GC.java`,
  `while (Native.rd(Const.IO_GC_HALTED) == 0) spins++;`). The comment on
  `gcFlushReq` in `Sys.scala` says a re-dirtied bank "degrades to waiting, never
  to a collector running against a live mutator". That holds only until the
  spin exits.
- **The probe.** `SmpStackLoop` (`java/apps/Small`): core 1 sums 0..19,999 in
  locals, pass after pass, and checks each pass against 199,990,000; core 0
  allocates through 8 minor collections. `StackLoopProbe`
  (`JopSmpStackLoopSim.scala`) counts, in the RTL, the cycles core 1 executes
  while marked halted, and after core 0's acknowledgement.

| run | collections | acknowledgement | core 1 executed after it | result |
|---|---|---|---|---|
| `JopSmpStackLoopSim`: 2 cores, BRAM, no stack cache | 8 | 1 cycle after the halt, never withdrawn | 168,051 cycles, ~20,900 per collection; 157 of them while the root port held its read address | **8 of 9 passes wrong** (first 925,480) |
| `JopSmpStackLoopCacheSim`: `wukongSdrSmpSim 2`, SDRAM, stack cache | 8 | rose 190 times, withdrawn 189 times while held, after 2-2,120 cycles | 2,861 cycles | every pass right |
| the same, running `SmpGcTest.jop` | 16 | rose 17 times, withdrawn once, after 3 cycles | 6 cycles, at most 2 per collection | `SMPGC OK`, STACKROOT OK |

- **The wrong sums are another core's collection reaching into this one's
  locals.** Without a stack cache the collector reads core 1's stack words
  through the root port, and while it reads, that port REPLACES the core's own
  stack-RAM read address (`effectiveRdAddr`, `JopCoreConfig.scala`). A halted
  core that is still running reads the words being scanned in place of its
  locals. That is every SMP build without a stack cache -- all of them but the
  SDR builds on the Wukong and the i9+ (`JopConfig.effectiveUseStackCache`),
  so every validated EP4CGX150 and Wukong DDR3 SMP build.
- **With a stack cache nothing takes the read port,** because the collector
  reads the spill region instead. But the acknowledgement still comes and goes
  while core 1 runs, so the collector's one spin can exit with core 1 executing
  and its spill region going stale behind it.
- **Why the hardware results are clean.** `SmpGcTest`'s and `SmpDeepFlush`'s
  mutators touch memory constantly, so they reach a `wait` within a bytecode or
  two -- 6 cycles after the acknowledgement in 16 collections, above. Neither
  holds a core in memory-free code across a collection.
- **Not measured:** the memory operation that brings a core to its `wait` is
  issued, and executes, inside the stop-the-world.

**A fix needs two parts** (both implemented 2026-11-12, above):

1. **The acknowledgement must mean stopped:** halted, frozen on a `wait` (not on
   the stack cache's rotation stall), memory controller idle, and flushed. That
   stays true until the halt is released. On its own it turns the corruption
   into a collector that waits as long as a memory-free loop runs -- for ever
   behind `for (;;) { }`, which is how both probes' core 1 ends.
2. **The stop must be bounded:** at its next bytecode boundary a GC-halted core
   is dispatched to microcode that waits, the way `sys_int` and `sys_exc` are
   (`JumpTable`), with the jpc increment suppressed as it is for an exception.
   Every core then reaches a `wait` within one bytecode.

**Guard, once fixed:** `JopSmpStackLoopSim` and `JopSmpStackLoopCacheSim`, red
today on "core 1 executed N cycles after the collector's acknowledgement", and
`SmpGcTest.jop` under the same probe.

*Below: the record as filed on 2026-10-06.*

**Found 2026-10-06** by `ParkLoopStallReadTest`, [item 161](../current-status.md#item-161)'s vehicle:
the real `JopCore` as core 1 of 2, halted for a GC at 24 phases of its park loop.
MEASURED in simulation:

- the stall it prints is ~770 cycles at 14 of the 24 phases and ~1,465 at the
  other 10 -- at those the flush ran TWICE;
- a temporary probe of `gcFlushDone` (not committed) at those 10 phases: it went
  TRUE when the first flush finished, then FALSE 2-6 cycles later with a bank
  dirty again, and true again after the second flush. At the other 14 it went
  true once and stayed.

**WHY.** A halt reaches the core as `bsy`, which freezes it only at a `wait`
(`pcwait && bsy` in `FetchStage`). A halted core keeps executing until it gets
there, and when the halt lands past the park loop's `wait`s it pushes again
(`ldmrd`, `ldi io_signal`) after the first flush. `StackStage`'s flush trigger
states the opposite: *"Nothing can dirty a bank meanwhile -- the core is
halted."* [Item 133](../current-status.md#item-133)'s defect B found that assumption false for a lock
OWNER, which is not halted at all, and `gcFlushReq := gcHaltActive && halted`
fixed that case. This is the same assumption failing for a core that IS halted.

**WHY IT MIGHT MATTER.** `othersHalted` is every other core's
`halted && stackFlushed`, and the collector's cross-core root scan rests on
exactly that (`GC.scanOtherCoreRoots`): *"This is sound only because a halted
core is also a FLUSHED one ... the collector's spin on IO_GC_HALTED already
waited for every dirty bank to be written out."* If that spin samples the
acknowledgement inside the window, the collector reads core 1's SP and spill
region while core 1 is still executing and before its second flush; a reference
pushed out of A/B in between would be in neither place it looks.

More generally, a HALTED core is not a STOPPED one until it reaches a `wait`. A
mutator in code that touches no memory -- local arithmetic, `aload`/`astore`,
branches -- can keep running, and moving references between its own stack slots,
after the acknowledgement. [Item 157](../current-status.md#item-157)'s `IO_GC_MUTATOR` / `haltLeak`
cannot see this: it counts cycles of `haltViolated`, a core NOT marked halted,
not a marked core that is still executing.

**NOT ESTABLISHED.** Whether the collector's poll loop can sample a 2-6 cycle
window at all; whether any reference can move inside it; how far a real mutator
runs between a halt and its next `wait` (every bytecode that touches the heap
waits); and what `SmpGcTest`'s and `SmpDeepFlush`'s clean hardware results bound.
No failure has been attributed to it.

**FIRST STEPS.** Count, in a two-core simulation, how often `othersHalted` reads
1 and then 0 within one stop-the-world. Then decide what the acknowledgement
should mean -- e.g. acknowledge only a core that is halted AND frozen at its
`wait`, which would also make `stackFlushed` final.

**No guard.** Open.
