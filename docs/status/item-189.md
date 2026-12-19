# Item 189 — ~~JopSim does not model the board, and three items' measurements were taken on it~~ — CLOSED 2026-12-07: modelled from the RTL and compared with it in CI

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 189](../current-status.md#item-189).


**Found 2026-12-03** by boundary reviews B13, B11 and B15
([item 110](../current-status.md#item-110)). **Run:** DoAll fails under JopSim at its 5th test.

CI's `jopsim-hello` proves only that HelloWorld prints. Nothing compares JopSim
with the RTL (`spinalhdl/src/test` uses `JopSimDefaults`, the Verilator
configuration, not JopSim). Where they differ:

- **Every exception becomes IllegalMonitorStateException.** JopSim enters
  `sys_exc` with `invoke(jjhp+6)` (`JopSim.java:1500-1502`, `case 241`) —
  `JVMHelp.monitorState()`. The microcode moved to `ldi 8` (`except()`) in
  031c1d60 (2026-02-24, `jvm.asm:1384-1388`); JopSim was never updated. DoAll
  prints "Object Static ok" then "ArrayUncaught exception" and exits 0.
  HwExceptionTest T3 passes only because it writes `EXC_MON`.
- **With that fixed (scratch), DoAll fails at test 22, `Except.throw3`**: a
  throw caught one frame down reaches the handler as null. Cause not isolated;
  the hardware passes it.
- **`idiv`/`irem` by zero crash JopSim** with a host `ArithmeticException`
  (`JopSim.java:955, 968`) that its RTS catch does not handle; the hardware
  branches to `f_idiv`/`f_irem` and throws `JVMHelp.ArithExc`.
- **No stack overflow**: a 64K stack with no limit check, so deep recursion
  passes or crashes the host at 64K.
- **Classic GC only**: `IO_CARD_SHIFT` reads 0, so `genActive` is false
  (`GC.java:662`); `IO_ZERO_*`, `IO_GC_HALT`, `IO_ROOT_SEL` writes are ignored
  and `IO_GC_HALTED`, `IO_GC_MUTATOR`, `IO_FPU_CAP`, `IO_SIGNAL`, `IO_LOCK` read
  0. Were `genActive` ever true, `GC.java:2258` would spin forever.
- **Clocks and interrupts**: `IO_US_CNT` is host wall-clock time while
  `IO_CNT` counts simulated cycles; the timer fires on "past" where the RTL
  needs equality ([item 188](../current-status.md#item-188)); priority is reversed (RTL: highest
  index wins, `Sys.scala:183-188`; JopSim: lowest, `IOSimMin.java:236-242`);
  `IO_DEADLINE` stalls JopSim and does nothing on the RTL.
- **Fixed sizes**: `IO_MEM_SIZE` answers 1 MB; the method cache is 4 KB / 16
  blocks (`Cache.java:56`, the hardware default is 8 KB / 64); with
  `-Dcpucnt>1` `monEnter`'s refusal is ignored, so there is no mutual
  exclusion.

**What it corrects in the record.** The bytecode and call counts behind items
[179](../current-status.md#item-179), [54](../current-status.md#item-54) and [55](../current-status.md#item-55) came from JopSim, so they
measure the CLASSIC collector's paths, not the generational one the boards run.
Their application-side counts stand; any GC share in them does not.
*(Re-counted 2026-12-07 under the generational collector, below: there is no
GC share -- the loops never collect -- and every figure stands.)*

**Failing test first:** a CI JopSim run of DoAll that requires its 68 `ok`
lines (red today at test 5); then cases for divide-by-zero caught, and a
`-Dcpucnt=2` lock test. Whether JopSim should model the generational GC, or
the counts should be re-taken on Verilator, is part of this item.

**2026-12-07 — DoAll runs in JopSim, 68/68.** `make -C java jopsim-doall`
(README step 3c, so CI's walk-through runs it) needs DoAll's announced count of
`ok` lines and no "Uncaught exception"; JopSim's exit status is not the
verdict, it exits 0 after an uncaught exception. Red at HEAD: 4 ok of 68. Four
faults, each fixed in turn:

| fault | where | DoAll after |
|---|---|---|
| `sys_exc` invoked `jjhp+6` (`monitorState`), not `jjhp+8` (`except()`) | JopSim | 21 ok, stops at `Except` |
| a throw caught one frame up reached the handler as null | **runtime**, `JVM.f_athrow` | 40 ok, JopSim crashes at `DivZero` |
| `idiv`/`irem` by zero divided on the host | JopSim | 67 ok, `NullPointer` T3 |
| `invokespecial` (private, `<init>`) had no receiver null check | JopSim | **68 ok** |

**The `f_athrow` fault is in the runtime, and only the hardware's register
stack hid it.** On finding a handler it did `Native.setSP(fp+4)` and then
`Native.unlock(0)`. After `setSP` the method's own locals, `t` among them, lie
above SP, and `unlock`'s argument 0 was pushed into exactly `t`'s slot
(traced: `iconst_0` at sp 102 = vp, then `aload_0` read 0). The hardware keeps
the top two stack words in registers A/B, so the 0 never reached stack RAM.
Fixed by unlocking before `setSP`: the same bytecodes, reordered. The interrupt
window is unchanged (after `setSP` only `aload t; areturn` remain, as before;
an interrupt between the unlock and `setSP` lands above this frame).

Hardware-side regressions with the reorder, all in simulation: DoAll 68/68
(`JopJvmTestsBramSim`, 44,477,039 cycles, unchanged), `JopExcIntSim` PASS (item
186: interrupts on after a caught exception), `SpOvAll` 2/2 and `DeepAll` 4/4
on the stack cache (`wukongDdr3` image; cycles unchanged), `JopIhluGcBramSim`
2 cores PASS, `SpOvWrap` PASS. `jopsim-hello` still passes.

**Decided 2026-12-07 by the user: model the generational GC in JopSim** --
it validates the collector, not only counts it -- on the condition (mine)
that the model is written from the RTL and checked against it.

**2026-12-07 — JopSim runs the generational collector, single core, and
prints what the RTL prints.** `IOSimMin` now answers, each from the RTL:

| register / behaviour | from | JopSim |
|---|---|---|
| barrier | `JopCluster` card block | EVERY bus write marks if its word address is in `[lo, hi)` -- `int` stores and the GC's own copies too; scratchpad and I/O do not |
| `IO_CARD_SHIFT`, `IO_CARD_COUNT` | `JopMemoryConfig.cardShift`, `JopCore` | same formula over JopSim's 256K words; COUNT is 32-card WORDS; `-Dcardbudget` (default 16384, 0 = classic) |
| `IO_CARD_DATA`/`IDX`/`CLEAR`/`TENURE_LO`/`HI` | `CardTable` | one table; -1 clears all |
| `IO_ZERO_START`/`END` | `BmbMemoryController` | zeroes at once; marks nothing (the default preset's backend fill bypasses the bus) |
| `IO_GC_HALTED`, `IO_GC_MUTATOR`, `IO_GC_HALT`, `IO_ROOT_SEL` | `Sys` | 1, 0, no-op, no-op -- single-core values |

Without `IO_GC_HALTED` the CLASSIC collector also hung in JopSim, at its first
collection, spinning on a 0 (`MultiArrayGcTest`).

**Tests, red first.** `make -C java jopsim-gc` (README step 3d) requires
"GC: generational" and each app's verdict: `CardMarkTest`, `MultiArrayGcTest`,
and a new `GenBarrierTest`. Red before the model (classic; `CARD FAIL`;
MultiArrayGcTest hung). **With the barrier switched off, `MultiArrayGcTest`
stays GREEN** -- it never stores a young object into a tenured one -- so
`GenBarrierTest` was written to need it: a tenured array is the only path to
young Cells across minor GCs. Barrier off: 1008 of 1024 Cells wrong; on: 0.

**The differential.** `.github/scripts/jopsim-differential.sh Small
GenBarrierTest "GENBARRIER OK"` runs the image in JopSim and in Verilator
(`JopGenGcAppSim`: one core, card table, 1 MB and a 16 KB budget so both have
256K words and 4-word cards) and requires every line to match.
`GenBarrierTest` prints per round the minor-GC count, free memory, nursery and
promoted words, and handles swept, copied and reclaimed -- no times. **All 27
lines identical** (RTL 58.97M cycles). CI runs it in `card-table-tests`.

**2026-12-07 — items 179, 54 and 55 re-counted under the generational
collector: unchanged.** JopSim's per-opcode counts are now printed by
`-Dbcstat=true` (the outlook's section 2 used a scratch copy that printed
them). `LoopKfl`, `LoopUdpIp` and `LoopLift` (`colorlightDbI9PlusSdram`
images) were run to exit under `-Dcardbudget=0` (classic) and the default
(generational). The classic `LoopKfl` run is 12,051,089 bytecodes, the
outlook's own figure, so the old count is reproduced. The generational runs
differ by 230, 450 and 344 bytecodes in 12-23 million, 0.02-0.05 per
iteration, all of it `GC.init` carving the nursery at boot: **the loops never
collect** -- 2-10 `new` and 13-16 `newarray` in a whole run, at startup.
Per iteration, both collectors:

| | Kfl | UdpIp | Lift |
|---|---|---|---|
| bytecodes | 1,205.1 | 2,350.8 | 1,258.3 |
| calls | 22.9 | 38.0 | 12.0 |
| static accesses | 75.3 | 79.1 | 12.1 / 12.0 |
| object field accesses | 0 | 65.0 | 126.0 |
| branches | 203.8 | 212.1 | 149.6 |

The same as the outlook's section 2.1, so the derived figures (simple reads
per iteration, the call share, the statics estimate) stand too. The caveat
"any GC share in them does not" was a possibility, not a finding; there was
none. A workload that allocates in its loop would need GC counted separately.

**2026-12-07 — JopSim's clocks and interrupts are `Sys`'s, and a run that
reads time repeats.** In `IOSimMin`, each from `jop.io.Sys`:

| | was | now (as `Sys`) |
|---|---|---|
| `IO_US_CNT` | host wall clock | simulated cycles through the 8-bit prescaler, `clkFreq/1e6 - 1` reload: ticks every floor(MHz) cycles and wraps above 256 MHz -- item 187 reproduced; `-Dclkfreq`, default 100 MHz (`JopCoreConfig`'s) |
| timer | fired once on "past" | rising edge of `usCnt == timer`, over the microseconds since the last check; a past deadline waits for the wrap (item 188) |
| priority | lowest index | highest index |
| `IO_SWINT` | `1 << val` | `val` cut to `log2Up(NUM_INT)` bits, dropped if `>= NUM_INT` (item 188's aliasing) |
| `IO_INTMASK` | as written | cut to `NUM_INT` bits |
| when taken | every 16th bytecode | every bytecode fetch |
| exception taken | enable untouched | enable cleared (`ackExc`) |
| `IO_DEADLINE` | stalled to the deadline | nothing -- no `Sys` register answers `SYS_BASE + 10` |

**Test, red first.** New `TimerIntTest` prints only what `Sys` DECIDES --
cycles per microsecond over 1000 us, the order of two software interrupts
raised together, where `IO_SWINT` 5 and 3 land, whether a timer 10 us in the
past fires, and that one 300 us ahead fires once and not early -- never a
latency, since JopSim's cycles are an estimate. The RTL (`JopGenGcAppSim`,
2.48M cycles): `rate 100`, `prio 2 1`, `swint5 1`, `swint3 none`, `past 0`,
`future 1 not-early`. JopSim before: `rate 16`/`18` (differing between two
runs), `prio 1 2`, `swint5 none`, `past 1`. `make -C java jopsim-timer`
(README step 3e) runs it twice, requires the runs equal and the RTL's lines;
red on the old JopSim (two runs differ), green now. The differential script
runs it against the RTL in CI too. `jopsim-hello`, `jopsim-doall`,
`jopsim-gc` and `InterruptTest` (`I:TTTTTOK`) still pass.

The differential script also drops blank lines now: the RTL transcript starts
with one, and anchoring on it had matched JopSim's header gap by coincidence.

**2026-12-07 — the stack limit, to the word.** JopSim had a 64K stack and no
limit, so deep recursion ran off the end of its own array. It now raises
EXC_SPOV on the rising edge of the level `sp - 2 >= Const.STACK_LIMIT`, as
`StackStage` and `Sys` do. New `StackLimitTest` climbs to about 40 words below
the limit, then calls `mark()` once per operand of one long expression, each
call a word deeper, printing `Native.getSP()` with inline UART writes -- so the
last line before the report fixes the overflow to a word. Red first: JopSim
crashed (`ArrayIndexOutOfBoundsException: 65536`). **The differential then
found a second fault: every SP JopSim printed was 2 below the RTL's** (`p1a5`..`p1bb`
against `p1a7`..`p1bd`), the overflow at the same point. The microcode boots
with `ldi stack_init; stsp` -- the SP REGISTER is `STACK_OFF` and A and B hold
the top two words, so the Java SP starts at `STACK_OFF + 2`; JopSim started at
`STACK_OFF`, and the RTL compares the register, Java SP - 2, with the limit.
Both fixed: 37 lines identical. On this preset (no stack cache) an overflow is
reported uncaught and ends the program, BY DESIGN (`JVMHelp.except()` drops SP
to `STACK_OFF` for the report), on the board and now in JopSim; `SpOvWrap`
ends the same way in both.

**2026-12-07 — sizes.** The method cache is the hardware default, 8 KB in 64
blocks (was 4 KB / 16), `-Dmcache=<KB>,<blocks>` to override; main memory is
`-Dmemwords` (default 256K words, `JopGenGcAppSim`'s 1 MB, so the differential
compares like with like; the card geometry follows it).

**2026-12-07 — more than one core, as `Ihlu` (the SMP default) and
`JopCluster` have it.** JopSim stepped its cores in cycle lockstep already;
what it lacked:

| | was | now |
|---|---|---|
| locks | one global flag; a refused `monitorenter` was IGNORED | per object, keyed by the reference the microcode hands the lock unit, re-entrant per core; refused: the bytecode retries at the next fetch, the core counts as halted (`lockWait`) |
| GC halt | ignored | a core is halted while waiting for a lock, or while another core's `IO_GC_HALT` is set and it owns no lock (owners drain); halted, it freezes at its next bytecode boundary ("stopped"), clock still running |
| `IO_GC_HALTED` | 1 | every other started core halted AND stopped |
| `IO_GC_MUTATOR` | 0 | cycles with a halt in force and a non-requesting core running (an exempt owner) |
| root port | unanswered | `IO_ROOT_SEL` 22 bits; `IO_ROOT_DATA` answers the target's stack word, its SP register (Java SP - 2), A or B; probe banks (targets 8-15) read 0 |

**Tests, red first.** `SmpGcTest` on 2 cores: before, `STACKROOT ... LOST
(other core's stack is NOT scanned)` -- **yet its summary still said
`SMPGC OK`**, so the check requires both lines, as `JopIhluGcBramSim` does.
New `SmpLockTest`: every core increments one counter `ROUNDS` times inside
`synchronized`, a delay between read and write; exact only under mutual
exclusion. Before: `count 219 want 400`, `SMPLOCK FAIL`. Now `make -C java
jopsim-smp` (README step 3f, ~30 s) passes `SmpGcTest` on 2 and 4 cores (`minors
10 verified 192 errors 0` -- the RTL's 2-core figures) and `SmpLockTest` on 2
and 4. The RTL side is new `JopIhluAppSim` (any app, N cores, IHLU, to its
verdict): `SmpLockTest` `count 400 want 400` on 2 cores, `800` on 4. CI runs it.
JopSim interleaves cores differently from the RTL, so multi-core runs are
compared by verdict, not line for line.

**CLOSED 2026-12-07.** Every gap the item listed is modelled from the RTL or
settled:

| gap (2026-12-03) | now |
|---|---|
| every exception IllegalMonitorStateException; DoAll fails at test 5 | DoAll 68/68 (`jopsim-doall`), four faults fixed, one in the runtime (`f_athrow`) |
| `idiv`/`irem` by zero crash JopSim | to `f_idiv`/`f_irem`, as the microcode |
| no stack overflow | the RTL's limit, to the word, and its boot SP |
| classic GC only | the generational collector, matched to the RTL line for line |
| clocks and interrupts | `Sys`'s, and a run that reads time repeats |
| fixed sizes | the hardware's method cache; memory a parameter |
| `cpucnt>1`: no mutual exclusion | per-object locks, GC halt, root port |
| the counts behind 179, 54, 55 | re-taken under the generational collector: unchanged |

**What JopSim does not model, by decision:**
- **Timing.** Its cycle counts are `bcTiming` estimates; the card-table clear
  and the zero-fill complete at once where the RTL stalls the next access. JopSim
  is checked on what the hardware DECIDES; timing questions go to Verilator.
- **The stack cache.** JopSim models the plain stack RAM; stack-cache presets'
  spill behaviour is the RTL's alone (their `Const.STACK_LIMIT` is still used).
- **CmpSync** (halts every non-owner while any lock is held), Ihlu's table
  capacity and FIFO hand-over order, and the probe banks (read 0).
- **Cores before `IO_SIGNAL`** do not run in JopSim; the RTL's spin in boot code.

**Guard:**
- `make -C java jopsim-doall`, `jopsim-gc`, `jopsim-timer`, `jopsim-smp` (README
  steps 3c-3f, run by CI's walk-through), each proved red on the JopSim before
  its fix.
- `.github/scripts/jopsim-differential.sh` for `GenBarrierTest`, `TimerIntTest`
  and `StackLimitTest` against `JopGenGcAppSim`, and `JopIhluAppSim`
  `SmpLockTest` on 2 and 4 cores -- CI's `card-table-tests` job. The
  differential was proved red with JopSim's barrier switched off.
