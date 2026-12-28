# Item 232 — ~~After a reset at the wrong moment no interrupt is ever taken again~~ — CLOSED 2026-12-28: the start-up sets the lock count to 0

Its entry in the index is [item 232](../current-status.md#item-232).

> **CLOSED 2026-12-28,** the day it was found.
>
> **Guard:** `TimerIntTest` on the RTL with `AFTER_RESET=1` (`jopsim-differential.sh`), in CI.

---

## What went wrong

A core counts the locks it holds in its on-chip memory, and interrupts are held back until the
count is 0 again. A reset clears registers and no memory, and nothing set the count at the
start. So a board that was reset while a core held a lock, as it does while it prints, began the
next program with a count above 0. The end of a lock then never let interrupts in: no timer, no
real-time threads, in that program and every later one, until the FPGA was loaded again. Each
such reset added to it.

`jop run` and `jop debug` reset the board each time, so this was easy to meet with a program
that uses interrupts. `DoAll` uses none that would show it.

**Found** on the Wukong with [item 229](item-229.md)'s test. The two cores' counts read 5 and 1 at
the start of `main`, and neither took one of 200 interrupts. `ThreadAll`, with threads on one core,
failed 5 times of 5 on that board.

## The change

`Startup.boot` sets it to 0, first thing on every core. It is in the runtime, so **no bitstream
has to be made again;** a program has to be built again. The other variables of the microcode
are set at the start, or written before they are read.

## Checked

| | |
|---|---|
| The RTL, simulated, its variables holding a 3 each | before: no interrupt taken, timer or software; now the same 16 lines as JopSim |
| Wukong, two cores | 200 of 200 on each core in 4 runs of 4; `ThreadAll` 5 of 5 |
