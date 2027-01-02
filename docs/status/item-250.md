# Item 250 — ~~The CYC5000's design misses its timing~~ — CLOSED 2027-01-02: a handle's null check does not wait for a cache

Its entry in the index is [item 250](../current-status.md#item-250).

> **CLOSED 2027-01-02.** `cyc5000Serial`, 80 MHz: setup slack -0.570 -> **+1.177 ns**; `cyc5000Smp`, two cores: **+0.814 ns**
> (+0.404 on 2026-12-10). On the board: DoAll 75 of 75 with one core, three runs, and with two; `SmpGcTest` with two.
>
> **Guard:** `AoutDecodeRegisterTest` (the check waits for no cache's hit) and `BmbMemoryControllerFormal` (it says what
> `addrReg` is, whenever it is asked).

---

## What it was

Found 2026-12-31 ([item 247](../current-status.md#item-247)): the design missed by 0.570 ns by the board's own recipe and by the common one,
where the build of 2026-12-10 had met. Nobody had built it in between.

**No search through the commits was needed.** The total of all negative slack was the worst one's: one register missed, and no other.
`report_timing` named it, and `git log -S` the day it came:

```
-0.570  stackStg|a[0] -> memCtrl|addrRegIsZero     10 levels, 12.56 ns
        A -> the array cache's tags -> its hit -> the state's choice -> addrReg's next value -> is it 0?
```

`addrRegIsZero` is HANDLE_READ's null check, made a register on 2026-12-20 (33007c83, [item 41](item-41.md)) because as a compare in front
of the read it was what `wukongDdr3Smp cores=8` missed by. It was `RegNext(addrReg.getAheadValue() === 0)`: right, and after everything
that decides what `addrReg` gets, the cache's hit among it, since on a hit `addrReg` is left alone.

## What it is

`handleIsNull` tests the handle as it comes off the stack, the top for `getfield` and the next for the others, in IDLE, hit or not; and
in IAST_WAIT for `iastore`. On a hit nobody asks. It is the same bit in the same cycle wherever it is used, so no program runs
differently. It no longer says what `addrReg` is at other times.

**Proved red, 2027-01-02.** The structural test on the old logic: it names both caches' hits. The formal one holds on the old logic and the
new, and fails without the line in IAST_WAIT, and with `getfield`'s handle taken from the other register.

## Learnt

- A design that misses by ONE path is asked which, before its history is searched.
- A register made from another's next value has all of that one's logic in front of it. Made from the sources, it has the compare alone.
- Nobody had built this board for three weeks, and nothing said so. The list of presets with what last ran on each
  ([item 247](../current-status.md#item-247)) has the dates.
