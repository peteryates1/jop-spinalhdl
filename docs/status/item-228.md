# Item 228 — ~~Bursts for the stack cache~~ — CLOSED 2026-12-28: pages move in bursts of 8 words, both ways

Its entry in the index is [item 228](../current-status.md#item-228).

> **CLOSED 2026-12-28.** Every design with a stack cache moves its pages in bursts of 8
> words. How it works and what a page costs is in
> [stack-cache.md](../architecture/stack-cache.md#what-a-page-costs).
>
> **Guard:** `StackPageTransferTest` (cost, and every word of random transfers beside another
> master, on each kind of memory), `BmbCacheBridgeBurstTest`, `StackCacheDmaFormal`; and
> `JopSmpStackCacheSdramSim` in CI, two cores with a collector on the SDRAM controller.

---

## On the boards

`CallDeep` (`java/apps/Small`), cycles for a call and its return, before and after:

| | A-E115FB, DDR2, 75 MHz | | Wukong, SDRAM, 100 MHz | |
|---|---:|---:|---:|---:|
| | before | after | before | after |
| a small method, in the banks | 138 | 138 | 135 | 135 |
| the same, deep | 408 | **206** | 320 | **187** |
| 16 more locals, in the banks | 287 | 287 | 283 | 283 |
| the same, deep | 1,347 | **561** | 1,006 | **490** |

Deep is 5,000 and 2,000 calls on the A-E115FB (`stackcache=131072`), 800 and 250 on the
Wukong (8,192 words). What going beyond the banks adds is down to a quarter.

- **A-E115FB**, `ae115fbDdr2 stackcache=131072`: `DoAll` 75 of 75, `DeepAll` 5 of 5,
  `SpOvAll` 2 of 2, `LongStack` 4 of 4. Slack +0.116 ns, 33,303 LEs (29 %; 32,690 before).
- **Wukong**, `wukongSdram`: `DoAll`, `DeepAll` and `SpOvAll` as well. Slack +0.078 ns, 7,158 LUTs (7,039 before).
- **Two cores on the Wukong's SDRAM** (`wukongSdrSmp cores=2 mhz=75`): `SmpDeepFlush` OK with
  three banks and rotation, 3 of 3, and `SMPGC OK`. That image is from an hour before the last
  simplifications (a subtraction and a condition, neither of which changes what is done).
- **The other designs with a stack cache meet timing:** `wukongDdr3` +0.283 ns (+0.066
  before), `wukongFull` +0.190 (+0.098), `xc7a100tDbSerial` +0.350 (+0.285),
  `colorlightDbI9PlusSdram` +3.686 (+3.588). They were built, not run.

## What was done

- **`StackCacheDma`** sends and takes bursts, reading a few words of the bank ahead.
- **`BmbCacheBridge`** looked up every word of a burst by itself and refused a burst write.
  It answers a read burst from one lookup per line, and collects a write into lines, which
  the L2 takes without reading them first.
- **The SDRAM bridges** take a write burst and answer it once.
- **`stackBurstLen`** is its own setting, 8 as built, since the method cache's `burstLen` is
  chosen by what helps several cores.

## What was found on the way

- **The Wukong's SDRAM design has less slack than before**, +0.078 ns against +0.284. A
  first version put a selector on the write address, which feeds the row comparison that
  decides whether a command is taken (+0.044). Only the low bits are counted now, and pages
  must begin at a burst, which `StackCacheConfig` requires. The worst path has nothing new on
  it: the memory controller's state, through that comparison, back to the state. How much of
  the rest is placement was not separated.
- **The breaks (36, all red in the end)** showed two clears and three conditions that did
  nothing, now gone, and three holes in the tests, now filled: transfers without a pause
  between them, the number of answers on the bus, and contexts and errors through the bridge.
- **GitHub's `readme-walkthrough` was cut off** at 30 minutes on a slow runner with every
  step passed; it has 45 now.

**Not done:** a page that is no longer in the L2 still waits for each line in turn (5.6
cycles a word on DDR2, 10 on DDR3). Asking for the next line early would need an L2 with
more than one miss in flight.

---

## The item as it was opened

**Opened 2026-12-27** (owner), out of [item 227](../current-status.md#item-227): bursts to load and to store
the stack cache's pages. It has three of 192 words each. When a program goes deeper than
those, `StackCacheDma` stores a page and loads another, one word at a time, and waits for
each answer before it asks for the next.

**What it costs,** measured on the A-E115FB (DDR2, 75 MHz), a call and its return:

| | On the chip | Off it, 5,000 or 2,000 calls deep |
|---|---|---|
| a small method, 6 words of stack | 142 cycles | 409 |
| one with 16 more locals, 22 words | 244 | 1,252 |

That is some 23 cycles for a word, each way. At 3 cycles a word the same calls would cost
about 175 and 370. **An ordinary program gains nothing:** Kfl is as fast with the stack
cache as without. It is for deep recursion, such as a regular expression on a long text.

**What there is:**
- `StackCacheDma` can load a page in bursts, with `burstLen` above 0. Only SDRAM
  designs with several cores have that (`builtCoreConfig`), and it is the one setting for
  the method cache too, so it cannot simply be turned on.
- It never stores in bursts: that is one word at a time in every design.
- On DDR2 and DDR3 a burst alone would gain little. `BmbCacheBridge` takes one, and then
  looks up its words in the L2 cache one after the other, waiting for each. It can have
  several single words on their way at once (`outstanding`, 1 by default).
- **A page is a whole number of the L2's lines,** 24 of 8 words on DDR2 and 48 of 4 on
  DDR3, and begins at one. A line that is written whole goes in without being read from
  memory first (`LruCacheCore`), which a single word that misses needs.

**Steps:**
1. A measurement in the RTL, by memory: cycles to store a page and to load one.
2. A setting of its own for the stack cache's transfers.
3. DDR: a line of the L2 at a time, both ways. SDRAM: bursts, both ways.
4. The proofs of `StackCacheDma` (`StackCacheDmaFormal`) are for `burstLen = 0` only: they
   have to cover what is built.

**To take care of:** a page at the end of the region moves only the words inside it; one
word by address goes by the same path, and stays one word; and a halted core's banks have to be in memory
before it says so, since another core's collector reads them there.

**Done when** the table above is measured again on the A-E115FB and an SDRAM board, with
`DeepAll`, `SpOvAll`, `LongStack` and `SmpDeepFlush` passing there, and timing met.
