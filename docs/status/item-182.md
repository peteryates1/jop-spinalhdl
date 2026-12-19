# Item 182 — ~~`System.arraycopy` keeps writing to the old copy if a collection moves the array mid-copy~~ — CLOSED 2026-12-05: fixed, red then green in simulation, and an A-E115FB A/B of 0/10 against 10/10

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 182](../current-status.md#item-182).


**Found 2026-12-03** by boundary review B16 ([item 110](../current-status.md#item-110)).
**Inferred from the code; not run.**

`System.java:52-53` reads `srcPtr` and `dstPtr` ONCE — the GC synchronisation
that should surround it is commented out at `:50` with "TODO: synchronized with
GC" — and then loops `Native.wrMem(..., dstPtr+...)` at `:61-68` across many
bytecode boundaries. A core halts for a GC at a bytecode boundary, so another
core's minor GC, or another thread's after preemption on the same core, can
promote `dst` out of the nursery mid-loop. The remaining writes then land in the
dead nursery copy: outside the tenure window, so no card is set, and the
promoted copy never sees the references. Later allocations into that space are
overwritten too.

`multiNew` gets this right — it re-reads the pointer under `GC.mutex`
(`JVMHelp.java:535-537`).

**Who is hit:** any multi-core or multi-threaded application that copies arrays
while collections can run.

**Failing test first:** SMP, core 1 `arraycopy`s a large young `Object[]` into
a tenured `Object[]` while core 0 forces minor GCs; afterwards every
destination element must be the source's. (This is also [item 192](../current-status.md#item-192)'s
missing `arraycopy`-across-a-minor-GC coverage.)

**FIXED 2026-12-05** — red then green in simulation, and on the A-E115FB.

**The test.** `SmpArrayCopy` (`java/apps/Small/src/test/`), run by
`JopSmpArrayCopySim` (2 cores, 64 KB). Core 0 allocates `tenured`, an
`Object[N]`, drives two minor collections so it is promoted, and then allocates
garbage, paced so core 1 still gets the allocation lock, until it has driven
`MINORS` more minors. Core 1 loops:

- it checks that `tenured` still holds last round's `Item`s, by id. That proves
  the young references `arraycopy` stored into tenured memory were carded and
  kept (kind 3);
- it builds a young `Object[N]` of fresh `Item`s and copies it into a young
  destination (kind 1) and into `tenured` (kind 2), checking every element by
  identity;
- it copies a young `int[INTS]` four times into fresh young arrays (kind 4), and
  moves it up by one within itself, a backward overlapping copy (kind 5). INTS
  is at least four of the fix's 64-element chunks, so the sim exercises the
  chunk loop and the backward path, which an N = 32 copy (one chunk) does not.

A copy counts as OVERLAPPED when `GC.gcMinorCount` changed while it ran. The
verdict is INCONCLUSIVE when core 0 drove fewer minors than asked for, or core
1 ran fewer than two rounds. The overlap count is reported but not required.
The fix keeps collections out of each chunk, and in the sim core 1 takes the
mutex back between chunks before core 0's collector gets it, so there no fixed
copy overlaps (0 of 56; core 0 still finished its minors in the same cycles, so
it is not starved). On the board 15 of 861 do. A green run alone therefore
proves nothing; the red run on the old runtime is what shows the test reaches
the hazard. `N`, `MINORS`, `INTS` and the garbage size scale with the nursery:

| | nursery | N | INTS | MINORS |
|---|---|---|---|---|
| sim | ~14 KB of heap | 32 (the floor) | 256 | 24 |
| A-E115FB | 1 M words | 2048 (the cap) | 2048 | 200 |

A first board run at N = 32 overlapped 0 of 5,036 copies: a minor there is
rare against a 32-element copy.

Two test traps, both fixed in the test. The report must not allocate:
`Integer.toString` starts a minor a few frames deeper than the junk loop, and
on the BRAM stack that was a StackOverflowError before any number printed, on
both runtimes. Without pacing, core 0 starved core 1 of the allocation lock
after one round. And core 0 must wait for core 1 to finish its round before it
reports: on the board a round of 2048-element copies outlasted a short wait,
and the report, printed while core 1 still allocated, stopped mid-line for
good (twice, at the same byte).

**Simulation** (`ep4cgx150Serial` image, final test):

| runtime | rounds | copies | overlapped | bad | first | verdict | cycles |
|---|---|---|---|---|---|---|---|
| HEAD (unfixed) | 8 | 56 | 2 | 8 | kind 1, round 0, index 17 | FAIL | 8.32 M |
| fix | 8 | 56 | 0 | 0 | | OK, `PASS:` | 8.55 M |

Earlier versions of the test gave the same split (unfixed bad 2 to 14, fixed
bad 0) on every run.


**The fix** (`System.java`). The bounds check comes first; it reads only the
handle, and handles do not move. The copy then runs in chunks of
`COPY_CHUNK` = 64 elements, each under `synchronized (GC.getMutex())`, and each
chunk re-reads both data pointers. Every collector runs holding that mutex, and
on JOP `synchronized` also keeps interrupts, and so preemption, off on this
core, so the data cannot move during a chunk. A backward (overlapping) move takes
its chunks from the top down. Chunking keeps a long copy from stalling other
cores' allocations, and from holding interrupts off, for its whole length.
Before `GC.init` there is no mutex and nothing runs concurrently, so the copy
goes unlocked.

`multiNew` already did this; `arraycopy` now does the same. CmpSync's global
lock is not reentrant, but an `arraycopy` inside a `synchronized` block nests a
monitor exactly as an allocation there already does, so this adds no new case.

**Regressions, fixed runtime:** `JopJvmTestsBramSim` 68/68, `JopSmpBramSim`,
`JopCardMarkSim`, `JopSmpMajorStopSim`, `JopSmpStackLoopSim`,
`JopSmpArrayCopySim`: all PASS.

**HARDWARE A/B, 2026-12-05.** `ae115fbDdr2Smp 2`, the seed-5 bitstream from
[item 181](../current-status.md#item-181) (+0.410 ns at slow 100 °C), loaded fresh for every run.
Control: HEAD's `System.java` (image md5 `5bf15580`). Fix: this change
(`396f63c9`). Ten interleaved rounds:

| arm | runs | rounds | copies | overlapped | bad | verdict |
|---|---|---|---|---|---|---|
| control | 10 | 136 | 272 | 2 | 2 (first: kind 1, round 71, index 569) | 10/10 FAIL |
| fix | 10 | 134 | 268 | 6 | 0 | 10/10 OK |

Every run printed the same counts: each run starts the same image the same
way, so the interleaving repeats exactly. Fisher exact, 0/10 vs 10/10: p =
1/C(20,10) = 5.4e-6. That A/B ran the test before it gained the `int[]` copies
and the longer wait, and most verdict lines came back cut short. The counts
line was intact in all 20, every fix run's verdict starts `SMPARRAYCOPY O`
(only OK does), and every control run counts `bad 2`, which is never OK.

The final test on the fix: `n 2048 minors 200 rounds 123 copies 861 overlapped
15 phase 6 bad 0 done 1`, then `SMPARR` and `K` with 8 bytes lost between them:
OK is the only verdict ending in K. **The A-E115FB 2-core console loses runs of
bytes** (here 8 in a row; in the A/B, runs mid-line followed by `JVM exit!`).
That is not item 182, and cause is not looked into; until it is, read a run
there by its counts line. Logs: `build/item182-hw/runs/` (gitignored).

**Not covered:** more than 2 cores; a major collection (compaction) during a
copy, which the same lock covers but the test does not aim for; `long[]`/`double[]`,
which `arraycopy` got wrong regardless until [item 194](../current-status.md#item-194) (fixed 2026-12-06).

**Guard:** CI's card-table job runs `JopSmpArrayCopySim` and requires its
`PASS:` line.
