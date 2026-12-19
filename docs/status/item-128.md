# ~~Item 128~~ — an array-cache hit skipped the bounds check, so out-of-range READS returned adjacent memory — **FIXED 2026-09-01**

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 128](../current-status.md#item-128).


> **CORRECTED 2026-09-10 (audit of closed items).** *"One assertion is still
> disabled — `nulla.length`"* is no longer true: [item 129](../current-status.md#item-129) re-enabled
> it on 2026-09-04 and `jvm/Array.java` now runs it under `ok &= caught`.
>
> Still true and unguarded: `ep4cgx150DbFull` is the only preset setting
> `burstLen = 4`, so the burst fill path has no coverage.

**Found 2026-08-31** by re-enabling the tests [item 119](../current-status.md#item-119) reported as
disabled. Hardware-confirmed on `wukongFull` (Wukong DDR3):

```
MISS: arraylength-NPE     nulla.length does not throw
MISS: iaload-upper        ia[3] on a 3-element array does not throw
      iastore-lower       throws correctly
      iastore-upper       throws correctly
```

**The bounds check is asymmetric: stores are checked, loads are not.**

**Mechanism, established from the source rather than inferred.**
`BmbMemoryController.scala:682-694` — on an `iaload` that HITS in the array
cache the controller stays in `IDLE`, sets `readArrayCache := True`, and the
output MUX at `:483` returns `arrayCache.io.dout` directly. It never enters
`HANDLE_READ`, so it never reaches `HANDLE_BOUND_READ`, so it never reads
`handle[1]`. `ArrayCache.scala` has no notion of array length at all — its only
mention of "length" is a comment about tag slicing.

`iastore` has no such path: `:761` always sets `handleIsArray` and enters
`IAST_WAIT`, so the check always runs. That is exactly the split observed.

**Consequence.** `int x = ia[n]` with `n` past the end returns whatever is in
the cached line, silently. Reads are less destructive than writes, but this is
the "permissive direction" [item 119](../current-status.md#item-119) predicted: `DoAll` reports
66/66 while every out-of-bounds read is an adjacent-memory access. The array
cache is present on `wukongFull` (470 `arrayCache` references in its RTL) and
is on by default.

**Diagnosis completed 2026-08-31.** A MISS is fine: `:687-694` enters
`HANDLE_READ` and checks. `useAcache = false` is fine: `:696-702` always enters
`HANDLE_READ`. Only the HIT path is defective, and it has a second half.

**The fill reads past the end of the array.** `:1092-1096` computes
`alignedIndex = (handleIndex >> fieldBits) << fieldBits` and fills a whole line
from there, bounded by the LINE, never by the length. For a 3-element array with
a 4-word line, an in-bounds `ia[0]` fills indices 0,1,2 **and 3** — so the fill
itself performs the out-of-bounds read, and caches it. The full sequence:

```
ia[0]  miss -> bound check passes (0 < 3) -> fill reads 0,1,2,3, caching 3
ia[3]  HIT  -> returns the cached word, no check, no exception
```

**Why the cheap fix is not available.** Clamping the fill to the length and
marking the trailing words invalid would fix both halves at source — but
`ArrayCache.scala:16-17` states a **single valid bit per line**, set on the
first `wrIal` and covering the whole line, explicitly unlike `ObjectCache`,
which has per-field valid bits. Partial fills would need per-element validity.

**FIXED 2026-09-01 (`4b25831`).** `ArrayCache` now carries, per line, a count of
how many of its `fieldCnt` elements are inside the array. The controller
computes it in `HANDLE_CALC` from the `handle[1]` read it has just done in
`HANDLE_BOUND_WAIT` — `min(fieldCnt, length - alignedBase)` — and `hit` requires
`idxLower < elems`. An out-of-bounds element reads as a MISS, which routes the
access to `HANDLE_BOUND_READ` and raises `EXC_AB`.

**A COUNT, not the length.** `fieldBits+1` bits per line rather than
`maxIndexBits`, and a 3-bit compare rather than 24 on the *combinational* hit
path — `io.hit` feeds the controller's state decision in the same cycle. A full
line carries `fieldCnt` and behaves exactly as before; only a line straddling
the end of an array is affected. The fill still over-reads adjacent heap; what
changed is that the over-read word can no longer be returned. Clamping the fill
at source still needs per-element valid bits, which this cache deliberately does
not have — that half is unchanged and remains acceptable, because the read is
within the heap and the word is now unreachable.

**Red before green, and shown to be red.** Three pieces, each of which fails
against the unfixed RTL:

| vehicle | before | after |
|---|---|---|
| `ArrayCacheBoundsTest` (new) — controller-level sim | ia[3] returns the planted `0xDEADDEAD`, `abFire` never asserts | `EXC_AB` raised |
| `ArrayCacheFormal` — new 11th property | assertion fails | proved |
| `jvm/Array.java` iaload-upper, live again | `MISS: iaload-upper` | `Array ok`, `DoAll` 67/67 |

Confirmed by reverting **only** the `inBounds` term and re-running: the new
formal property and both new sim assertions fail; the other nine properties and
every control pass. That is the check [item 111](../current-status.md#item-111) says nothing
performs — done by hand here, not by a tool.

**The control case is half the test.** `an out-of-bounds iaload that MISSES
faults` runs the same read on a COLD cache, where the miss path has always been
correct, and must pass both before and after. Without it, "no exception fired"
and "this harness cannot see an exception fire" are the same output, and a
bounds test that cannot observe a bounds fault passes against any RTL
whatsoever. The `abFire` watcher samples at every clock edge for the same
reason: on a cache hit the controller never goes busy, so a busy-gated poll
would inspect nothing.

**One formal property needed its environment extended, not its statement.** The
bounds term adds a third way to miss — the region is cached but the index is
past the end — and left unmodelled the solver satisfies `tag+index uniqueness`'s
protocol FSM by filling a SECOND line for a `(handle, tagIdx)` already present.
The controller cannot do that: a bounds miss implies an out-of-bounds access,
which raises `EXC_AB` and never reaches `AC_FILL_CMD`. Assumed explicitly, with
that reasoning recorded at the assumption. An environment gap reads exactly like
a defect until it is named.

**Verification.** `sbt test` 666/666 across 66 suites; `ArrayCacheFormal` 11/11;
`JopJvmTestsBramSim` 67/67 with `Array ok` and no `MISS: iaload-upper`.

**Hardware-validated on THREE boards, 2026-09-01.** `wukongFull` first, because
it is the board and preset the defect was confirmed on and the only place a fix
for it can be closed; then the EP4CGX150 and the Colorlight i5. Three vendors,
three toolchains (Vivado / Quartus / yosys+nextpnr) and three memory systems, so
these are not the same measurement three times — which is the point, given how
[often a validated record decays](../current-status.md#item-100) when one board stands in for all.

| board | preset | memory | timing (binding report) | DoAll |
|---|---|---|---|---|
| Wukong XC7A100T | `wukongFull` | DDR3, 1 Mbaud | MET, **WNS +0.235 ns** | **67/67**, `Array ok` |
| QMTECH EP4CGX150 | `ep4cgx150Serial` | SDR, 2 Mbaud | MET, setup **+0.738 ns**, hold +0.317 ns (Slow 1200mV 100C) | **67/67**, `Array ok` |
| Colorlight i5 (ECP5) | `colorlightI5Sdram` | SDRAM 8 MB, 1 Mbaud | PASS, **45.77 MHz** at 40 MHz | **67/67**, `Array ok` |

The i5 figure is the **post-route** one. nextpnr prints the post-place estimate
first — `32.28 MHz (FAIL at 40.00 MHz)` — and reading that line instead has
already invented one board failure in this project. 13,562 of 24,288
TRELLIS_COMB (55 %), so the added term did not move the i5 off its
[EBR-bound](../current-status.md#item-21) shape either.

The `MISS: iaload-upper` line is gone on both. `MISS: arraylength-NPE` still
prints on both, which is [item 129](../current-status.md#item-129) and is the point of having split
it — the two symptoms were filed as one item and only one of them moved.

**It costs slack, and the number is worth keeping.** `wukongFull` closed at
**WNS +0.235 ns**, against **+0.349 ns** for the same preset on 2026-08-31.
`io.hit` is combinational and feeds the controller's state decision in the same
cycle, so the added term is on that path; ~0.11 ns is what a 3-bit compare
across 16 lines costs there. This is the argument for the count rather than the
length made concrete — a 24-bit compare in the same place would have cost more,
and `xc7a100tDbSerial` sits at [+0.001 ns](../current-status.md#item-8) where it would have mattered.

**One path is untested on hardware.** `AC_FILL_CMD`/`AC_FILL_WAIT` branch on
`burstLen > 0`, and **`ep4cgx150DbFull` is the only preset that sets it**
(`burstLen = 4`). Every board validated here takes the non-burst branch. The
burst branch is correct by construction — `acFillElems` is a register the CACHE
consumes on each `wrIal`, not something the fill loop reads, and both branches
issue the same `fieldCnt` writes — but that is an argument, not a measurement,
and `ep4cgx150DbFull` is unbuildable anyway ([item 67](../current-status.md#item-67)).

**Test status.** `jvm/Array.java` was disabled twice over — four assertions
commented out INSIDE a class that was itself commented out of `DoAll.java:42`.
The class is back in the suite, and the `iaload-upper` assertion is live again.
One assertion is still disabled — `nulla.length` — and it is a DIFFERENT defect
with a different cause, now [item 129](../current-status.md#item-129) rather than a loose end of
this one. Its reporter had to be given its own `caught = false`: with the
assertion commented out it was reading the *previous* assertion's result, which
passes, and so stayed silent about an open defect. A disabled assertion that
reports nothing is how this pair stayed invisible in the first place.
