# Item 196 — ~~Interrupts disabled by hand come back on at the next caught exception, synchronized block or allocation~~ — CLOSED 2026-12-07: the program's enable and the system's hold, apart

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 196](../current-status.md#item-196).


**Found 2026-12-06** while closing [item 186](../current-status.md#item-186). **Seen in
simulation** (`JopExcIntSim`'s `off` cases, reported, not judged).

A program that turns interrupts off directly (`Native.wr(0, Const.IO_INT_ENA)`)
and does not hold a monitor gets them back on as soon as it catches ANY
exception (hardware or software): `f_athrow`'s `Native.unlock(0)` is the
`monitorexit` microcode, and `monitorexit` writes `IO_INT_ENA = 1` whenever the
lock count returns to 0. The same happens on leaving any `synchronized` block,
and on any allocation (`GC.mutex`) -- which is why `Scheduler.java` warns
"DON'T call a method with synchronized" where it has interrupts off.

Software cannot restore the earlier state: `intEna` cannot be read back (`Sys`
read address 0 is `IO_CNT`), so `monitorexit` can only assume "on".

**Who is hit:** RT and driver code that masks interrupts by hand around a
critical section and calls anything that allocates, synchronizes or throws
inside it.

**What a fix needs** (a design decision): a readable interrupt-enable bit, or
`monitorenter` saving the enable state at lock count 0 and `monitorexit`
restoring it instead of forcing 1. **Failing test first:** `JopExcIntSim`'s
`off` cases, judged: interrupts off by hand, then a caught exception, a
`synchronized` block and an allocation, each followed by a software interrupt
that must NOT be taken.

**Decided 2026-12-07 by the user:** split the program's enable from a system
hold (not a readable enable with save/restore: the exception path clears the
enable before f_athrow's lock could save it, so that needed a latch anyway).

**FIXED 2026-12-07.**
- `Sys`: `intEna` is IO_INT_ENA, the PROGRAM's. Two holds beside it:
  `monHold` (new IO_INT_HOLD, Sys write 15 -- the free write side of
  IO_FPU_CAP) and `excHold` (set when an exception is taken). Interrupts are
  taken when `intEna && !monHold && !excHold`. A taken interrupt still clears
  `intEna` (its handler re-enables as it returns); a taken EXCEPTION now sets
  `excHold` and leaves `intEna` alone. Writing IO_INT_HOLD = 0 releases both,
  unless an exception is taken that very cycle.
- Microcode (`jvm.asm`): monitorenter writes `io_int_hold = 1` where it wrote
  `io_int_ena = 0`; the monitorexit that takes the lock count to 0 writes
  `io_int_hold = 0` where it wrote `io_int_ena = 1`. Same instruction count:
  the jump table does not move. `f_athrow`'s `unlock(0)` therefore releases the
  exception's hold (item 186's path) without touching the program's enable.
- JopSim models the same: `monHold`, `excHold`, the program's `intEna`.

**Tests, red first:** `ExcIntTest`'s `off` cases are now JUDGED and two added
-- interrupts off by hand, then a caught NPE / AIOOBE / DIV0, a `synchronized`
block, an allocation; a software interrupt must stay held, and be delivered
once the program turns interrupts on. Red: all five `int=DELIVERED-WHILE-OFF`
(`JopExcIntSim` FAIL); green after, the item-186 `on` and `mon` cases
unchanged. `SysInterruptTest` "an exception or a monitor HOLDS interrupts; the
program's enable is untouched" (red on the old Sys). JopSim prints the same 23
lines as the RTL (new CI differential).

**Regressions:** DoAll in Verilator 44,477,039 cycles (unchanged);
JopInterruptSim, ThreadAll, SpOvAll (stack cache), JopIhluGcBramSim,
SmpLockTest (2 cores, RTL) pass; jopsim-* pass; unit 12 + 771; formal 152.

**Hardware, Wukong `wukongSmp 4`** (timing MET, WNS +0.018 ns -- this build's
seed-bound range, +0.016 to +0.129 today): ExcIntTest 13/13 ok, `off` cases
held; TimerIntTest; SmpGcTest 2/2; DoAll 3/3.

**Also fixed here:** CI's formal job failed on item 188's push --
`CacheToMigAdapterFormal` "one order entry per issued command" hit its 300 s
SymbiYosys timeout (3:09-3:35 on earlier CI runs; 5:01 there). Item 188's new
fetch-stage property ran at BMC 6 (2:08 locally, the suites run in parallel);
it is a same-cycle implication, so it now runs at 4 (red without the fix in
3.8 s, green in 41 s), and that adapter suite's timeout is 600 s.

**Guard:** `JopExcIntSim` (the judged `off` cases); `SysInterruptTest`; the
ExcIntTest JopSim differential in CI.
