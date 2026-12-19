# Item 188 — ~~Timer and interrupt edge cases: a past deadline waits 72 minutes, software interrupt numbers alias, spurious interrupt 0, a lost request~~ — CLOSED 2026-12-07

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 188](../current-status.md#item-188).


**Found 2026-12-03** by boundary review B15 ([item 110](../current-status.md#item-110)).
Code verified; the triggers are inferred.

1. **Equality compare.** `timerEqu = usCntReg === timerReg`
   (`Sys.scala:125-127`) fires on equality only, so a deadline written in the
   past fires when the 32-bit µs counter wraps — about 71.6 minutes later.
   `Scheduler.run` guards with `TIM_OFF` (`Scheduler.java:154-158`);
   `RtThreadImpl.startMission` does not: it takes `startTime = now + 10000`
   (`RtThreadImpl.java:365`), busy-waits for every `CMPStart` (`:383-392`), and
   only then writes `IO_TIMER` (`:404`). Core start-up longer than 10 ms leaves
   that core's scheduler dead for 72 minutes. JopSim fires on "past"
   (`IOSimMin.java:230`) and cannot show it.
2. **SWINT aliasing.** The RTL decodes only `log2Up(NUM_INT)` bits
   (`Sys.scala:495`); with three interrupts `wr(4, IO_SWINT)` raises interrupt
   0, the scheduler.
3. **Spurious interrupt 0.** The fetch stage's `intPend` latch outlives the Sys
   flags; `IO_INTCLEARALL` or a mask write while it is set leaves it set, and
   the next enable dispatches `sys_int` with nothing pending: `ack(0)` hits
   nothing, `intNr := 0`, the scheduler runs uninvited
   (`BytecodeFetchStage.scala:406-409`, `Sys.scala:156,203`).
4. **Lost request.** When an ack and a new request for the same source land in
   one cycle, the ack wins (`Sys.scala:167-170`).

3 and 4 are inherited from the VHDL.

**Failing tests first:** write `IO_TIMER = US_CNT - 1` and expect an interrupt
within 1 ms; write 4 to `IO_SWINT` with three sources and expect none; formal
properties in `SysFormal` (it has no timer, priority, ack or mask properties
today) for "no dispatch with nothing pending" and "a request in the ack cycle
is not lost".

**FIXED 2026-12-07.**
1. **Timer** (`Sys`): writing IO_TIMER ARMS a one-shot that fires once the
   counter has reached the deadline (`usCnt - timer >= 0`, signed): a past
   deadline fires at once. A deadline more than 2^31 us ahead counts as passed.
   No more fire at reset or at every wrap.
2. **IO_SWINT** compares the whole number: past the sources, nothing.
3. **Spurious interrupt 0**: `Sys` exports `irqPending` (a source pending now);
   `BytecodeFetchStage` acknowledges only while it holds and drops a latch whose
   request has gone. The pulse/latch interface and its VHDL test vectors stay.
4. **Lost request**: `flag := (flag && !(ack || clearAll)) || req`.

**Tests, red first:** `jop.io.SysInterruptTest` (past deadline, SWINT 3/4/5/7/100,
request in its ack cycle -- red on all three; future deadline fires once, green
before and after); `SysFormal` "a request is never lost" (red, then proven);
`BytecodeFetchStageFormal` "acknowledged only while Sys reports one pending"
(red with the port added and the logic unchanged, then proven). JopSim follows:
`TimerIntTest` now expects `past 1`, `swint5 none`; `jopsim-timer` red on the
old model, green on the new; the differential matches the RTL at 100 MHz and
91,675,834 Hz.

**Regressions:** DoAll in Verilator 44,477,039 cycles (unchanged); JopExcIntSim,
JopInterruptSim, ThreadAll (stack cache) pass; jopsim-* all pass; unit 12 + 771;
formal 152/152.

**Hardware, Wukong `wukongSmp 4`** (timing MET, WNS +0.129 ns): TimerIntTest
prints the RTL's lines (`past 1`, `swint5 none`, `prio 2 1`), SmpGcTest 2/2,
DoAll 3/3.

**Guard:** `SysInterruptTest`; the two formal properties; `jopsim-timer` and the
TimerIntTest differential.
