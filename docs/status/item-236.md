# Item 236 — ~~Every DDR3 board used half its memory~~ — CLOSED 2026-12-29: the MIG counts 16-bit words, and was given bytes

Its entry in the index is [item 236](../current-status.md#item-236).

> **CLOSED 2026-12-29,** the day it was found, while bringing up the Kintex-7 board
> ([item 237](../current-status.md#item-237)).
>
> **Guard:** `CacheToMigAdapterAddressTest` (every line of the memory has its own place in the
> chip), `MigAddress` (what every model of the MIG here reads out of an address), and
> `java/apps/Small/src/test/MemSoak.java` on a board.

---

## What was wrong

`CacheToMigAdapter` put the byte address on `app_addr`, with a comment saying that the MIG
wants bytes. It wants the DDR3 chip's own words, of 16 bits: ten column bits, fourteen of the
row, three of the bank, and above them the rank, which a core with one rank ignores
(`mig_7series_v4_2_ui_cmd.v`). So

- every other line of the chip was never used;
- the top bit of the address was dropped, and **the upper 128 MB were the lower 128 MB again.**

It concerned every DDR3 design: the Wukong's, the XC7A100T's, the Alchitry Au's. DDR2 on the
A-E115FB has an adapter of its own, which does convert.

**What a program saw:** nothing, until its live data passed the middle. Memory is handed out
from the top downwards, the program is at the bottom, and the first array to reach the middle
was written over the program. Garbage collection did not help or harm: what counts is where the
data lies, and only a program with some 128 MB alive gets there.

## Why nothing saw it

- No program here filled the memory. The tests' data is a few megabytes at the top.
- Four simulations model the MIG, and each took a byte address too. A model written from the
  design it checks has the design's mistakes.
- The formal proof of the adapter is about its handshakes and the order of answers. The address
  is not in it.

## How it was found

`MemSoak` was written to see whether the new board's DDR3 works without on-chip termination. It
stopped with an exception whose name was garbage. The same program on the XC7A100T, whose memory
was not in question, stopped at the same place, so it was not the new board. With a mark for
every sixteenth array it stopped after 31 marks, some 496 arrays of 256 KB: at the middle of the
memory.

## Checked

| What | Before | After |
|---|---|---|
| `CacheToMigAdapterAddressTest` | red: "line 0 of the chip is 0x0 and 0x8000000" | green |
| `MemSoak`, XC7A100T | exception | 61,276,160 words (234 MB), three passes, 0 wrong |
| `MemSoak`, XC7K325T | exception | the same, 0 wrong |
| `MemSoak`, Wukong (2026-12-30) | not run | the same, 0 wrong |
| `MemSoak`, A-E115FB (DDR2, an adapter of its own) | not run | 250,019,840 words, 954 MB of its 1 GB, three passes, 0 wrong |

Also after the change: all 37 tests of `jop.ddr3`, `jop.ddr2` and the stack pages with
`CacheToMigAdapterFormal`; the simulations `CacheMigMshrSim`, `StackPageCostSim`,
`JopSmallGcMigSim`, `JopDdr3FillMigSim`, `JopSmpDdr3NCoreHelloWorldSim`,
`JopDdr3SerialBootSim`. `JopSmallGcMigSim`, which CI does not run, had been waiting for the text
of a program that was since renamed; it runs `GcStressTest` now.

**The Alchitry Au** has written and read back its whole memory once, 0 wrong, and not yet three
times: it runs too hot ([item 239](../current-status.md#item-239)). **A bitstream older than this still has the fault.**
