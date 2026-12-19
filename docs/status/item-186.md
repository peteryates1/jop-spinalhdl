# Item 186 — ~~A caught hardware exception leaves interrupts disabled~~ — CLOSED 2026-12-06: not a defect — the throw itself re-enables them (`f_athrow`'s global lock); shown in simulation, the dependency now guarded by `JopExcIntSim`

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 186](../current-status.md#item-186).


**Found 2026-12-03** by boundary review B11 ([item 110](../current-status.md#item-110)).
**Verified by reading.**

`Sys.scala:214-215` clears `intEna` when the exception is acknowledged — which
protects `handleException()`'s second `IO_EXCPT` read. But
`JVMHelp.except()` and `handleException()` (`JVMHelp.java:109-193`) never write
`IO_INT_ENA` back; `interrupt()` does (`:83`). So a caught null pointer or
array-bounds exception leaves interrupts OFF for the rest of the program, while
a divide by zero — thrown in software, `JVM.java:251` — leaves them on. The same
`try/catch` changes whether the scheduler ever runs again depending on which
fault it caught. JopSim does not model `intEna` here, so it cannot show it.

**Failing test first:** enable interrupts, catch a NullPointerException, then
require a timer interrupt to arrive (RTL simulation; RT/threaded apps are who
this hits).

**CLOSED 2026-12-06 — the reading was half right.** The hardware does clear
`intEna` on a hardware exception and nothing in `JVMHelp` writes it back. But
every throw, hardware-raised or not, then runs `athrow`, which is
`JVM.f_athrow()` (`IMP_JAVA`), and `f_athrow` brackets its unwind with
`Native.lock(0)` / `Native.unlock(0)`. Those ARE the `monitorenter` /
`monitorexit` microcode (`JopInstr`), and `monitorexit` writes
`IO_INT_ENA = 1` when `lockcnt` returns to 0 (`jvm.asm`, `monitorexit`). So by
the time the `catch` runs, interrupts are on again — unless the exception was
raised inside a monitor, where they stay off until the enclosing
`monitorexit`, exactly as they would without the exception. The record missed
the unlock; nothing was fixed, because nothing is broken.

**The test.** `java/apps/Small/src/test/ExcIntTest.java`, run by
`JopExcIntSim` (`JopCoreLargeBramHarness`, ep4cgx150Serial image). It raises
a hardware NPE (`getfield` on null), a hardware bounds exception (`iaload`) and
a software divide by zero, catches each, then raises a software interrupt
(`IO_SWINT`) and requires the handler within a bounded spin; the same inside a
`synchronized` block, where the interrupt must be held inside and delivered on
leaving; and two catches back to back. Nothing allocates after setup, because
allocation's `GC.mutex` monitorexit would re-enable interrupts on its own.

| run | NPE / AIOOBE | DIV0 | in a monitor | verdict |
|---|---|---|---|---|
| unchanged code | delivered | delivered | held, then delivered | PASS (3.51M cycles) |
| `f_athrow` without its `lock(0)`/`unlock(0)` (experiment) | **LOST** | delivered | held, then delivered | FAIL |
| `f_athrow` writing `IO_INT_ENA = 0` after the unlock (red-proof) | **LOST** | **LOST** | held, then delivered | FAIL |

The second row is item 186's prediction exactly — the hardware half is real,
and only `f_athrow`'s lock hides it. That coupling is accidental (the lock is
there for SMP, not for interrupts), so it is now written at the lock in
`JVM.java` and held by the sim.

**Changed:** no runtime code, microcode or RTL. A comment at `f_athrow`'s
`Native.lock(0)`; the app; the sim; CI's `card-table-tests` job (it already
builds `java/apps/Small` images) builds `ExcIntTest` and runs `JopExcIntSim`,
judged on its `PASS:` line. No regression sims: nothing that executes changed.

**Not covered — reported, not judged.** With interrupts turned off BY HAND
(`Native.wr(0, IO_INT_ENA)`, no monitor) a caught exception of any kind turns
them ON: `off NPE/AIOOBE/DIV0 ... int=delivered INFO` in the log. That is not
specific to exceptions — any `synchronized` block or allocation in such a
region does the same (`Scheduler.java`'s "DON'T call a method with
synchronized") — and software cannot restore the earlier state anyway: `intEna`
is write-only (`Sys` read address 0 is `IO_CNT`). Making hand-disabled regions
nest with monitors would need a readable enable or a saved state in
`monitorenter`; a design change, not this item. Also not covered: the timer
interrupt (the software interrupt shares the same `intEna` gate), SMP, and
an exception raised inside an interrupt handler (`interrupt()` re-enables on
return anyway).

**Guard:** `JopExcIntSim` in CI's `card-table-tests` job — red if a change to
`f_athrow` (or to `monitorexit`) stops re-enabling interrupts after a caught
exception.
