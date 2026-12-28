# Item 233 — ~~A young collection can free what an old object refers to~~ — CLOSED 2026-12-28: the last word of the card table is read

Its entry in the index is [item 233](../current-status.md#item-233).

> **CLOSED 2026-12-28,** the day it was found.
>
> **Guard:** `CardEdgeTest`, in `make -C java jopsim-gc`.

---

## What went wrong

A young collection learns from the card table which old objects refer to young ones. It read the
cards, 32 to a word, up to the last one with an old object in it, and took
`(topCard + 31) >>> 5` for the number of words. If that last card is the first of its word, this
is one short, and the word was not read. A young object that only an object in that card
referred to was freed, and its memory given to something else.

**When:** the last card moves with whatever is alive at a full collection, so it is one heap
in 32, and only for the few objects moved last. It needs the generational collector, which is
every design with a card table, with one core as with several.

**How it showed:** on the Wukong [item 229](item-229.md)'s test stood still, every time, and passed with
any change to it. The debugger's part of the design, asked while it stood, showed main going
round in `sleepMs`, and the times its scheduler goes by overwritten with the test's own data.
Stopped at the collection, the last card was 17,760, which is 555 times 32.

## The change

`GC.scanCardRange` reads up to and with the word `topCard` is in: `(topCard >>> 5) + 1`. A card
past the last was skipped already.

## Checked

`CardEdgeTest` moves the end of the old objects through all 32 places in a word.

| | |
|---|---|
| JopSim, one core | before: an object lost; now none, in all 32 places |
| Wukong | none, 2 runs of 2; `SmpMission` 5 of 5, 0 of 5 before |
