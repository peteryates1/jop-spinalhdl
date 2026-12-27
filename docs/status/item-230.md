# Item 230 — ~~An interrupt or exception that meets a freeze is lost~~ — CLOSED 2026-12-27: it is acknowledged only by a fetch that goes ahead

Its entry in the index is [item 230](../current-status.md#item-230).

> **CLOSED 2026-12-27,** the day it was found.
>
> **Guard:** `jvm.DeepInterrupt`, in `DeepAll`, on the RTL in CI's deep-stack job; and the
> property "an exception or interrupt that meets a freeze on a fetch is taken when it ends"
> in `BytecodeFetchStageFormal`.

---

## What went wrong

On a design with the stack cache, timer interrupts could stop for good. On the A-E115FB a
program that set the timer every 50 us and went down its stack got four interrupts, and
then none in two seconds. A real-time program loses its scheduler that way.

**Why.** An interrupt is taken when the next bytecode is fetched. The core tells `Sys` so,
and `Sys` clears the request and turns interrupts off until the handler is done. The
signal for "a bytecode is fetched" stays high while the core is frozen on such a fetch. So
an interrupt that arrived in a freeze was acknowledged in the first frozen cycle, and by the
end of the freeze there was nothing left to take: the ordinary bytecode went ahead, with
interrupts off and no handler to turn them on. An exception was lost the same way.

**When.** The stack cache freezes the core while it moves a bank, 60 to 120 us on the
A-E115FB. It freezes on a fetch if a bank's end is crossed by a bytecode of one cycle
with another one after it: `iload_0` to `iload_3`, `iadd` and their like. Most crossings are
inside a call, which is why `ThreadAll` and the real-time tests never met it.

**The designs:** those with the stack cache, which are the ones on DDR3 with one core, the
i9+'s and the Wukong's on SDRAM, and the A-E115FB's with `stackcache=`. Without it a core is frozen on a fetch only if it is
halted for another core in the one cycle after a `wait`. The same change covers that.

**Found by reading,** while working out how the debugger is to stop a core between two
bytecodes ([item 224](../current-status.md#item-224), step 5.6), which uses the same signals.
The proofs of this stage excluded interrupts from the property about freezes, as something
that rightly changes what is fetched; nothing said what has to become of them.

## The change

`BytecodeFetchStage`: `doAckExc`, `doAckIrq` and `doAckGcStop` need a fetch that goes ahead,
`jfetch && !stall`, in place of `jfetch`. It changes the Verilog of every design.

## Checked

| | |
|---|---|
| The property | fails on the old code, holds now; and fails with either acknowledgement ungated and with either request's latch cleared in a freeze |
| `BytecodeFetchStageFormal` | all ten hold |
| `DeepAll` on the RTL, in simulation | old: `DeepInterrupt failed!` and the other four ok; now 5 of 5 |
| The same without a stack cache, 2,048 words | 5 of 5 |
| `DeepAll` in JopSim | 5 of 5, with the inliner and without |
| XC7A100T, `xc7a100tDbEth` | `DeepAll` 5 of 5, `DoAll` 75 of 75, with the inliner and without; timing met with 0.233 ns, against 0.224 before |
| A-E115FB, `stackcache=131072` | the program above: four interrupts and then none on the old design; 1,397 in every 100 ms to its end on the new. `DeepAll` 5 of 5, `DoAll` 75 of 75, with the inliner and without |

**The A-E115FB's margin is thin with the stack cache:** at 75 MHz the first fit missed by
0.034 ns, on a path from the adder to the memory controller that this does not touch, and
seed 2 met it with 0.109. The design before had 0.380.
