# Item 64 — ~~`GcStressTest` free memory falls 0.42 bytes per round, on every board~~ — CLOSED 2026-12-12: not a leak -- promotion at each minor GC, all of it reclaimed by a full GC

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 64](../current-status.md#item-64).


> **CLOSED 2026-12-12 -- measured, three ways.** Under the generational
> collector `GC.freeMemory()` is `allocPtr - copyPtr`, the OLD generation's
> gap: nursery allocation does not move it, PROMOTION does, and only a full
> collection gives promoted garbage back. `GcTenureDrift`
> (`java/apps/Small/src/test`) runs GcStressTest's round -- ten `int[32]`, all
> garbage by the next -- between full collections:
>
> | where | rounds | minor GCs | drift | per minor GC | after a full GC |
> |---|---|---|---|---|---|
> | JopSim (ep4cgx150Serial) | 10,000 / 20,000 / 40,000 / 80,000 | 205 / 411 / 823 / 1,646 | 26,368 .. 210,816 B | **128 B** | all recovered |
> | RTL (`JopGenGcAppSim`) | 2,000 | 41 | 5,248 B | **128 B** | recovered |
> | XC7A100T board (262 MB) | 20,000 | 31 | 3,968 B | **128 B** | recovered |
>
> 128 B is one `int[32]`: the array the static `data` holds at the instant of
> each minor collection -- live then, so promoted, dead a round later. The drift
> is linear in minor collections and zero without them; the board's larger
> nursery gives 0.2 B/round here, the order of GcStressTest's 0.40 (whose
> loop may hold a second array live at a collection). The old figure was the
> promotion rate, read through a metric that excludes it from "free" until a
> major GC, which on these heaps comes after ~13 M rounds.
>
> **Two things the measurement showed about full collections**, neither a
> defect:
> - Consecutive full GCs with nothing allocated between them report free
>   memory differing by about the LIVE SET (644 B here; 55,844 B with 56 KB
>   live). That is `chooseEvacDest`'s documented ping-pong: a full GC evacuates
>   to `heapStart` when the live set fits below `tenureBase`, else into the gap
>   above, and in the "above" state the vacated region below `tenureBase` is not
>   counted by `free()` until the next full GC moves everything back down. So
>   `freeMemory()` after a full GC can understate by one live set; compare
>   readings of the same parity.
> - On the RTL a full GC keeps 5-6 dead `int[32]` alive through stale stack
>   words (the conservative scan, [item 206](../current-status.md#item-206)), varying collection to
>   collection; JopSim's stack holds no such words.
>
> Guard: CI step "GC tenure drift is recovered, no leak (JopSim)" runs
> `GcTenureDrift` (20,000 rounds, ~24 s) and requires `TENURE DRIFT
> RECOVERED`: the 4th full GC's free memory within 1 KB of the 2nd's (same
> parity; 1 KB is ~8 arrays of scan noise, while a leak of even 0.05 B/round
> leaves more). Proved red with a planted leak (one array kept every 50
> rounds): `LEAK 111688`.

> **2026-10-12 — a seventh board, the same staircase.** The 1 GB A-E115FB:
> 3.37 M rounds, zero upward steps, **0.4000 B/round**
> ([journal](item-64.md)). A heap four times the others' does not make
> the metric recover.
>
> **2026-09-11 — the metric, not the leak, is the thing to chase first.** A
> six-board sweep re-measured this and redirected the item. On the ONE board
> that visibly collects (Alchitry Au, 58 upward steps in 380,448 samples) the
> post-collection high-water mark is **flat**: it spans 2,696 bytes over 373,406
> rounds, slope **−0.00055 B/round**, and its last values are *higher* than its
> first. A leak cannot look like that.
>
> The other five boards record **zero** upward steps in 1.4 M samples — while
> demonstrably reclaiming memory, since `GcStressTest` puts roughly **500 MB
> through a heap whose reported free space is 5.46 MB**. `GC.freeMemory()` is
> `(allocPtr - copyPtr) * 4` (`GC.java:1650`), the gap in the current semispace,
> which recovers at a flip and not at a minor collection. The instrument is not
> seeing the collections.
>
> **The open question is no longer "where is the leak".** It is why the same
> metric recovers 58 times on a 266 MB board and never once on `wukongFull` /
> `xc7a100tDbSerial` at 262 MB — same source, same collector, same app. Until
> that is answered the 0.42 B/round figure is a property of the instrument as
> much as of the heap, and this item has reasoned from it since 2026-08-25.


**A second cause ELIMINATED 2026-09-03.** [Item 141](../current-status.md#item-141) — the write
barrier scribbling `GREY_END` into the program image — was the strongest
remaining candidate: a real defect, live on every board, losing data in a way a
slow leak would look like. It is not this either. With it fixed, the same three
boards decline at **0.4016 / 0.4218 / 0.4235 bytes per round**, matching the
pre-fix figures to four decimal places.

**One cause ELIMINATED 2026-09-02.** [Item 131](../current-status.md#item-131) — the card-table
clear-all silently dropping every concurrent mark — was a strong candidate: it
is a real defect, it was live on every board here, and it loses references
exactly the way a slow leak would look. It is not this. With the clear made
blocking, three boards still decline at **0.4014 / 0.4220 / 0.4229 bytes per
round** (439k / 360k / 206k rounds), matching the pre-fix 0.42. Ruled out by
measurement, not by argument.
**Found 2026-08-25** by giving `hw_verify.py` a soak check, and it had been
sitting in plain sight in two hardware logs.

`GcStressTest` allocates ten `int[32]` per round, all immediate garbage, and
prints `GC.freeMemory()`. Free memory does not hold level — it declines
MONOTONICALLY, with no recovery in any window:

| board | memory | rounds | free start → end | rate |
|---|---|---:|---|---|
| Colorlight i5 | 8 MB SDR, ECP5 | 345,115 | 5,459,328 → 5,313,644 | **0.422 B/round** |
| EP4CGX150 | SDR, Cyclone IV GX | 479,784 | 5,459,328 → 5,257,068 | **0.421 B/round** |

Two boards, two memory systems, two FPGA families, and the rate agrees to three
significant figures. That is deterministic consumption, not measurement noise.

Windowed, the i5 run shows no sawtooth at all — each tenth has a band of about
14.5 KB and its floor sits below the previous one's:

```
  win 1   rounds      0.. 34510   min 5444204
  win 5   rounds 138044..172554   min 5386092
  win10   rounds 310599..345109   min 5313644
```

**Why it went unnoticed:** it is slow. 470 MB is allocated over 345k rounds and
only 146 KB goes missing, so the collector is plainly working — the heap would
be gone in a few thousand rounds otherwise. At this rate free memory lasts about
12.6 million rounds, well past any soak anyone has run.

**And it was reported as "free flat" three times in this session.** That claim
came from `tail -3` of the log, where consecutive rounds do look identical.
Three lines of a 345,116-line series is not a trend, and a soak whose verdict is
a substring match cannot see the difference — which is the argument for the
checker that found it.

Candidates not yet distinguished: handle-table growth (`GC.MAX_HANDLES`),
fragmentation in the tenured space, or something retaining a few bytes per
collection. **Measure before choosing** — the rate being identical across memory
systems points away from anything memory-controller-specific.

**[Full journal →](item-64.md)** — 49 lines of measurement detail.

**2026-12-10: another candidate, unmeasured -- [item 206](../current-status.md#item-206).** The
conservative stack scan promotes dead young objects through stale stack
words; whether that contributes to the drift here has not been measured.

---

## Journal (split out on 2026-08-31, item 116)

Journal split out of `docs/current-status.md` on 2026-09-11, under the rule
[item 116](../current-status.md#item-116) set and [item 155](../current-status.md#item-155)
found decayed: a section of 100 lines or more moves here.
Summary and current state: [item 64](../current-status.md#item-64).

---

## 2026-10-12 — a seventh board, the 1 GB DDR2 one, says the same

The A-E115FB, back after a month off, row added to the table below: 3.37 M
rounds in 30 minutes, free memory 1,067,400,128 -> 1,066,051,644, **zero upward
steps**, 0.4000 B/round -- the same staircase at the Xilinx boards' rate
(0.4003 / 0.4004), on a heap four times theirs. The largest heap does not make
the metric recover.

The capture was lossy -- the CH340 at 2 Mbaud dropped bytes from about one line
in 200 -- and `hw_verify` first judged the run on 2 % of it (a merged round or
free value became the reference and every later record was dropped). Fixed in
`judge_soak` (lone outliers and impossible values go first; 18ed4fe); the
statistics here are from the whole transcript.

## 2026-09-11 — six boards, and the metric is the thing to chase first

A six-board sweep (every attached board) re-measured this, and the result
**redirects the item**. Statistics re-derived from the raw transcripts, not
remembered — `build/<preset>/hw_verify.run1.txt`:

| preset | samples | steps UP | least-squares | post-GC peak |
|---|---:|---:|---:|---|
| ep4cgx150Serial | 356,142 | **0** | 0.4209 B/rnd | — never recovers |
| cyc5000Serial | 359,976 | **0** | 0.4207 | — |
| colorlightI5Sdram | 204,853 | **0** | 0.4218 | — |
| wukongFull | 435,192 | **0** | 0.4003 | — |
| xc7a100tDbSerial | 429,303 | **0** | 0.4004 | — |
| auSerial (Alchitry) | 380,448 | **58** | 0.3000 | **flat** |
| ae115fbDdr2 (2026-10-12) | 3,360,612 | **0** | 0.4000 | — never recovers |

**On the one board that visibly collects, there is no leak.** The Alchitry's 58
upward steps let the right statistic be computed — the post-collection
high-water mark, i.e. free memory immediately after each recovery. It spans
**2,696 bytes over 373,406 rounds, slope −0.00055 B/round**, and its last values
(266,254,076) are *higher* than its first (266,253,692). A leak cannot look like
that. Its whole-run least-squares slope of 0.30 B/round is an artifact of where
the sawtooth's phase falls at each end; the band itself is stable to ~900 bytes
at both the top and the bottom.

**And the other five cannot be showing what the item assumes.** `GcStressTest`
allocates ten `int[32]` per round, so ~1.5 KB/round: 356k rounds puts roughly
**500 MB through a heap whose reported free space is 5.46 MB**. Memory is
demonstrably being reused about a hundred times over, and `GC.freeMemory()`
records **zero** upward steps in 1.4 M samples across those five boards. The
instrument is not seeing the collections.

`freeMemory()` is `(allocPtr - copyPtr) * 4` (`GC.java:1650`) — the gap in the
current semispace, which recovers only at a flip, not at a minor collection.
That explains a metric that declines while the collector works. What it does
**not** explain is why the same metric recovers 58 times on the Alchitry and
never once on `wukongFull`/`xc7a100tDbSerial`, whose heaps are the same order of
size (262 MB vs 266 MB). Same source, same collector, same app.

**So the first action is no longer "find the leak".** It is: determine what
makes `allocPtr - copyPtr` recover on one 262-MB board and not on another.
Until that is answered, the 0.42 B/round figure is a property of the
instrument as much as of the heap, and this item has been reasoning from it
since 2026-08-25.

**A second correction, to the checker.** `judge_soak`'s docstring describes a
"healthy sawtooth band" and `--max-free-drift` is calibrated against that shape.
Five of six boards have **no sawtooth at all** — a monotone descending staircase
with a band of exactly zero. A tolerance calibrated against a shape the data
does not have is tolerating the thing it was written to detect. The soak lines
still say "sawtooth band 135936" for a series that never once went up.
