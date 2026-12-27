# Item 227 — ~~A deeper stack~~ — CLOSED 2026-12-27: the size is a setting, on DDR2 too, and 131,072 words work

Moved out of `docs/current-status.md` on 2026-12-27 when it closed ([item 155](../current-status.md#item-155)): its entry in the index is [item 227](../current-status.md#item-227).

> **CLOSED 2026-12-27.** Its "done when" is met: a program goes past word 65,536 of its
> stack on the A-E115FB with the collector running there, and the size is a setting.
>
> **Not done,** because nothing needs it yet: spills in bursts
> ([item 228](../current-status.md#item-228)), a collector that reads a
> deep stack faster, and the 64 unused words of each bank on Cyclone. What each would be
> worth is below.
>
> **Guard:** `StackCacheSizeTest`, and `LongStack` in CI's deep-stack job, on the RTL.

---

## What was asked

**Opened 2026-12-27** (owner), from regular expressions on the stack cache
([item 224](../current-status.md#item-224)). With it a core has 8,192 words of stack, against 512, and that is
a constant in `JopConfig`.
- **Its size as a setting of the preset.** It costs heap, and each `RtThread` keeps room for
  a whole stack.
- **The A-E115FB first,** which has 1 GB. No DDR2 build has a stack cache today
  (`effectiveUseStackCache`), so that comes before.
- **More than 64K words.** The stack pointer's width is a parameter (`virtualSpWidth`) with
  a limit of 16 in a `require`. With 18 bits DeepAll passes in the RTL, 4 of 4, though it
  goes no deeper than 16 bits reach. The collector needs no change: with a stack cache it
  reads another core's stack from memory, not through the port with the 16-bit index.
- **Bigger banks are not the lever.** Measured in the RTL with three banks of 448 words in
  place of 192, and a fast memory behind them: 25 fills in place of 67, and 2 to 4 % fewer
  cycles in what is deep, none in what is not. A deep program moves the same words either
  way.
- **Bursts may be.** A build with one core spills and fills word by word (`burstLen = 0`).
  On the Wukong a further step of a recursion takes about twice as long once it is off the
  chip.
- **Free on Cyclone:** a bank uses 192 of its memory's 256 words.
- **Done when** a program goes deeper than 65,536 words on the A-E115FB, with the collector
  running, and the size is a preset's setting.

## What was done

- **`stackcache=<words>`** after a preset's name, a power of two from 1,024, or
  `useStackCache` and `stackRegionWordsPerCore` in its file. Not more than half of the
  memory, all cores together. A design that can have no stack cache refuses it, and one
  that has one refuses `stack=<words>`, the size of a stack that is all on the chip.
- **The A-E115FB** with one core gets a stack cache if it asks. No preset of its own does.
- **The pointer's width follows** (`StackCacheConfig.pointerWidth`): 16 bits, 17 for 65,536
  words, 18 for 131,072. A stack of 65,536 words ends at word 65,600, which 16 bits do not
  reach, and `StackStage` then found no end to fault at. That is a `require` now.
- **JopSim** has the design's stack, not 65,536 words, and an access past its end by
  address is an overflow as on a board. `StackArFault` had never passed there.
- **`StackArFault`** used word 60,000 as past any stack. It asks the design now.

The RTL of six designs that do not ask (`wukongDdr3`, `wukongSdrSmp cores=2`,
`ep4cgx150Serial`, `ae115fbDdr2`, `xc7a100tDbSerial`, `colorlightDbI9PlusSdram`) is the
same as before, but for the source lines in signals' names.

## Checked

**`LongStack`** climbs to word 66,588 and back; again with a collection at the bottom, when
the one reference to every 16th frame's object is in that frame; again by an exception
caught at the top; and off the end, at word 131,006. Its frames hold 24 locals, all checked.

| | |
|---|---|
| JopSim | `LongStack` 4 of 4; `DoAll`, `DeepAll`, `SpOvAll` at 8,192, 65,536 and 131,072 words, with the inliner and without |
| RTL, block RAM behind it | `LongStack` 4 of 4 (22 million cycles); `SpOvAll` at 1,024, 16,384 and 65,536 words |
| A-E115FB, 131,072 words | `LongStack` 4 of 4, `DoAll` 75 of 75, `DeepAll` 4 of 4, `SpOvAll` 2 of 2, each with the inliner and without; `ThreadAll`, three threads with 512 KB each for a stack |
| Wukong, two cores, SDRAM at 75 MHz, 131,072 words each | `SmpGcTest`; `SmpDeepFlush` with 1,900 frames, 3 of 3: core 1 holds the one reference to an object at word 66,615 while core 0 collects 6 times |

**Red:** 12 breaks of the setting's code, each by itself, fail `StackCacheSizeTest`. A
collector that stops at word 65,535 loses 3 objects in `LongStack`, and core 1's object on
the Wukong. A 16-bit pointer with 131,072 words does not elaborate.

**`SmpDeepFlush` proved nothing until this.** It printed the object's handle before the
collections. That left the number on core 0's own stack, where the collector takes it for
a reference, so the object lived whatever happened to core 1's. With a collector that
stopped at word 600 of 1,174 it still said OK, and with the print moved after the
collections it says "live object lost". `SmpGcTest`'s own check of this has been red
before (item 197).

## What it costs, and what is left to gain

- **On the A-E115FB:** 32,715 logic elements against 29,057, and timing is met at 75 MHz
  with 0.380 ns against 0.337. Kfl is 14,209 against 14,197: an ordinary program neither
  gains nor loses.
- **The Wukong with two cores** meets timing at 75 MHz with 0.686 ns.
- **The collector looks at the whole stack in use every time,** in the small collections
  too: 2.4 ms for every 1,000 words on the A-E115FB, some 177 cycles a word. A collection
  takes 1.7 ms from word 209, 38 ms from 12,809 and 129 ms from 51,209. A word that is off
  the chip is fetched alone, by address; reading the spilled part as memory would be faster.
- **Regular expressions:** `(a|b)*c` takes 1,055 times `ab`, against 64 with 8,192 words, and
  `(\w+,)*\w+` 2,012 items against 121.
- **Bursts** would only help a program that goes up and down by more than the 576 words on
  the chip. The transfer moves one word and waits for its answer. That is
  [item 228](../current-status.md#item-228).
