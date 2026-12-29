# Item 225 — ~~The microcode's `invokesuper` looks for null in the wrong word~~ — CLOSED 2026-12-29: the instruction is gone

Its entry in the index is [item 225](../current-status.md#item-225).

> **CLOSED 2026-12-29.** Opened 2026-12-27 out of [item 224](../current-status.md#item-224),
> step 5.4.
>
> **Guard:** `JopInstructionTest`.

---

## What it was

`invokesuper` kept a copy of the constant pool's address on the stack while it worked out
where the object is, and did not count it. So its null check read the first argument, and
`super.method(0)` threw a `NullPointerException`. Since item 224 the linker makes a direct
call instead, which `InvokeSuper` in DoAll holds it to, and nothing emitted the instruction.

## What went

- 45 words of microcode. In the jump table only 0xEC changed what it means, from this to
  "not implemented"; every other entry is the same code, moved up where it came after.
- Three offsets in `asm/src/class.inc` that only this code read.
- `JopSim.invokesuper()`, and its row in `JopInstr`: 0xEC is reserved. In `JVM.java` the
  method in its place has another name; none was added or moved.

**A program linked before 2026-12-27 that has a super call stops at "not implemented" on a
new bitstream.** Linked again, it runs on old and new ones.

## What the guard found besides

`JopInstructionTest` looks at the instructions JOP has beside Java's own. Each one in the
microcode has to be emitted by the linker, mapped from `Native`, or dispatched by the
hardware. Red on the code as it was, it named `invokesuper` alone. Two more tests in it were
red too, and right:

- JopSim did nothing at 0xCE and 0xCF, once lock and unlock. The hardware stops there with
  "not implemented", and JopSim does now.
- `JopInstr` had `jopsys_cond_move` as not implemented, and the microcode has it. Nothing
  read that.

Proved red in a clone: a handler nothing emits, the table wrong about one, JopSim passing
over 0xCE, and a row lost from the table.

## On the boards

New bitstreams, timing met, DoAll 75 of 75 on each:

| Design | Slack |
|---|---|
| `colorlightDbI5Sdram` | 49.65 MHz at 40 |
| `colorlightDbI9PlusSdram` | +3.137 ns |
| `ep4cgx150Serial` | +0.081 ns |
| `ae115fbDdr2` | +0.123 ns |
| `wukongSdram` | +0.107 ns |
| `wukongDdr3` | +0.281 ns |

**On the A-E115FB one run in four was whole.** The other three ended normally with no test
failed, and lacked characters: 73, 74 and 74 `ok` lines. That is its console and not this
change. `UartStream`, 1.56 MB at full rate, three times on the bitstream of the day before
and three times on this one, in turn, lost or garbled 31, 33 and 39 bytes in a million on
the old and 29, 65 and 31 on the new ([item 210](../current-status.md#item-210)). In five of
the six the first line was hit. `hw_verify` counts the lines, so this costs a run and never
passes one.
