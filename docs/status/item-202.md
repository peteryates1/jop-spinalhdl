# Item 202 — ~~after an `OutOfMemoryError`, GcObjSizeTest leaves a handle whose data runs past the heap~~ — CLOSED 2026-12-09: allocation decided where the data goes before collecting

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 202](../current-status.md#item-202).


**Filed 2026-12-09** from item 150's work. Seen in JopSim only so far.

- **What happens.** At JopSim's default 1 MB heap, only GcObjSizeTest's
  2-word row fits; the larger sizes throw `OutOfMemoryError`. After that the
  compactor finds a bad handle and the test prints `OBJSIZE FAIL`: `first bad
  handle 78696 size 40 type 10 alen 40 ptr 262142`. That is an `int[40]`
  whose data pointer runs past the end of the 262,144-word heap.
- **Likely place:** the generational collector's allocation path after an
  out-of-memory error (`newArrayGen`, `GC.java` around lines 2540-2723). Not
  traced further.
- **Probably new with the generational collector.** Hardware runs from
  August, before it, reported `OBJSIZE OK` with the 200-word row refused.
- **At 32 MB** (`jopsim-gc`, item 150) the test passes: `OBJSIZE OK 5 rows`.

**What to do:**

- Confirm it on the RTL. A full run is about 330M cycles; a smaller test that
  fills the heap, catches the `OutOfMemoryError` and then collects would be
  quicker, and is the guard.
- Find which allocation leaves the pointer, and fix it.
- Red first: the small test must fail on today's collector.

**Closed 2026-12-09.**

- **The cause.** `GC.allocGen` decided `tenure = size > nursery size` FIRST,
  then collected. A minor GC that cannot promote the whole nursery runs a major
  one, and `carveNursery` on a nearly full heap shrinks the nursery to half of
  what is left. An object that fitted the old nursery but not the new one was
  still put in it: its data ran below `nurseryBase` into tenure, the next minor
  GC found a survivor larger than the nursery and left it unpromoted
  (`gcBadYoungCnt`) to be overwritten, and at a 1 MB heap the collector's own
  statics were overwritten too (`GC.totalMemory()` read 0; JopSim reported
  reads outside memory). The fix decides after every collection; any
  collection leaves the nursery empty, so an object no bigger than it fits.
- **The test.** `test.GcOomTest` (java/apps/Small) fills the heap to
  `OutOfMemoryError` at 2, 10, 40, 100, 200 and 3000 words, checks every array,
  asks the compactor for bad handles and the minor GC for unpromotable
  survivors, then allocates again. Two traps in writing it, both from JOP's
  CONSERVATIVE stack scan: a dead local in `main` holding the list kept the
  whole heap alive, so the fill is its own method and the check cuts every
  link behind it. Verdict `GCOOM OK 6 sizes`.
- **Red, then green, on both models** (1 MB, default geometry):

  | runtime | JopSim | RTL (`JopGenGcAppSim`) |
  |---|---|---|
  | before (9ad2dea7) | uncaught `OutOfMemoryError` in the 40-word case | the same, after 190M cycles |
  | fixed (aa20a993) | `GCOOM OK 6 sizes`, 321M cycles | `GCOOM OK 6 sizes`, 275M cycles; every count identical to JopSim's |

  GcObjSizeTest at 1 MB: `OBJSIZE FAIL` (bad handle, ptr 262142) before,
  `OBJSIZE OK 1 rows` after.
- **Not in per-push CI on the RTL** -- about 50 minutes of Verilator. JopSim
  runs it in `jopsim-gc` (~25 s), and JopSim's collector model is held to the
  RTL by the item 189 differentials.

Guard: `GcOomTest` in `make -C java jopsim-gc` (CI's jopsim-gc step).
