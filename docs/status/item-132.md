# ~~Item 132~~ — the card-table read port is stolen by any write, and the invariant that makes that safe is deliberately broken elsewhere — **RTL half FIXED 2026-09-11; the STW half is [item 158](../current-status.md#item-158)**

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 132](../current-status.md#item-132).


**Found 2026-09-01** by boundary review B7. Both halves verified; the exploit
timing is inferred.

`CardTable.scala:88-91`:

```scala
// mValid, not io.markValid: ... the GC readback path is unaffected because the
// collector only reads with every core halted, so no mark can be in flight.
val readAddr = Mux(mValid, wIdx, io.rdIdx)
```

The steal is gated on `mValid` — **not on `inRange`**. Any BMB write anywhere in
memory diverts the read port for that cycle, so the collector's `IO_CARD_DATA`
read returns a different card word than it asked for.

**The stated invariant does not hold.** A core owning a lock is exempt from
`gcHalt`, by design and with a comment saying so:

- `Ihlu.scala:371` — `io.syncOut(i).halted := lockWait || (gcHaltFromOthers && !isLockOwner)`
- `CmpSync.scala:143` — `io.syncOut(i).halted := False  // Owner: exempt from everything (including gcHalt)`

The exemption is correct on its own terms — the owner must finish its critical
section or the cluster deadlocks. But it means a core CAN be issuing writes on
the bus that feeds `markValid` (`JopCluster.scala:620-621`) while the collector
reads the table. `scanCardRange` (`GC.java:1977-1980`) does one write+read pair
per table word — 4096 per minor GC on the EP4CGX150 — so with an exempt core
running, a collision over 4096 reads is near-certain. One collision skips a
whole table word: 32 cards of tenure→nursery references, silently.

Single-core is inferred safe: the collector's own writes assert `mValid` while
the core is still stalled in `WRITE_WAIT`, cycles before it can issue the next
I/O read.

**Same root, second consequence:** an exempt lock owner can also store
tenure→nursery *after* `scanCards` has read that word — a plain
stop-the-world violation independent of the RTL. ~~`GC.java`'s
`mutatorTick`/`haltDeltaMax` instrumentation already watches for it and is the
place to look first.~~ **That was wrong, and finding out why is
[item 157](../current-status.md#item-157): `mutatorTick` is incremented by nothing anywhere in the
tree**, so `haltDeltaMax` is a constant 0 and `SmpGcTest` has printed
`haltLeak 0` every round as an all-clear it cannot have earned.

**Fix shape:** gate the steal on `inRange`, not `mValid` — an out-of-range write
has no RMW to do and needs no read. That removes most collisions for one MUX
term. It does not remove the in-range case, which needs either a second read
port or the STW invariant actually enforced.

---

**2026-09-11 — the out-of-range half is FIXED; the in-range half stays open.**

Guard: `CardTableTest` cases 7 and 7b (`spinalhdl/src/test/scala/jop/memory/CardTableTest.scala`).

`readAddr = Mux(mValid, wIdx, io.rdIdx)` → `Mux(inRange, wIdx, io.rdIdx)`,
one MUX term. PROVED RED against the unfixed RTL:

```
FAIL: out-of-range write stole the readback: asked for word3 (0x10), got 0x20
      — 0x20 is word0, which is where word address 8192 aliases.
```

The test makes the aliasing concrete rather than asserting a bare "wrong
value": with `cardCount = 1024` the index is 10 bits, so word address 8192 —
comfortably past `topWord = 4096` — has `cardIdx` 2048, which resizes to **0**
and reads table word 0. The collector asks for word 3 and is handed word 0.
An out-of-range address does not read garbage; it reads a *plausible* word.

Case 7b is the control: an **in-range** write must still take the read port,
because it has an RMW to perform and the read is its own. It passed before and
after, so case 7 means what it says — had the steal simply been removed, 7b
would have caught it.

**The in-range half, fixed the same day.** Gating on `inRange` left the case
where the write *is* in range: the mark genuinely needs its RMW read, so with
one memory it must win and the collector gets the marked word. That cannot be
arbitrated away — the read is real work — but it does not need the same
**copy**. Two mirrored tables take every write together and hold identical
contents; `memMark` serves the RMW, `memGc` serves the readback, and neither
ever waits.

Case 7b inverted to assert the new invariant and was PROVED RED against the
`inRange` MUX:

```
FAIL: in-range write stole the readback: asked for word3 (0x10), got 0x20
      — 0x20 is word0, the word that write was marking.
```

Case 7c is its control — back-to-back marks into one word must still coalesce,
or "the readback was correct" would just mean the RMW read had been deleted.

Mirroring also **removes the selector from both BRAM address pins**, so the
registered-`inRange` workaround is no longer needed and `inRange` is back to its
original combinational form. It feeds only `s1valid` now.

Measured cost on the 8-core EP4CGX150, exactly as predicted: memory bits
1,201,024 → 1,332,096 (**+131,072 = 16 KB**), M9K 155 → **171 of 720 (24 %)**,
LEs unchanged. Once, not per core — the table is cluster-level. No uninferred-RAM
instance names the card table, so both copies are real BRAM.

Worth recording that the unit test does **not** mandate mirroring: pointing the
second `readSync` at the same `Mem` also passes, because that too is a second
read port rather than a shared one. The test asserts the property — the readback
is never disturbed — and leaves the implementation open. Explicit mirroring was
chosen so the BRAM cost is stated in the source rather than delegated to
whatever the synthesiser decides to duplicate.

**Timing, and the first version of the fix BROKE IT.** Gating the MUX on a
combinationally-computed `inRange` puts two `wordAddrWidth` comparators on
`mAddr → compare → MUX select → BRAM address pin`. Measured on the 8-core
50 MHz EP4CGX150, Slow 1200mV 100C:

| build | slack | Fmax | LEs | verdict |
|---|---:|---:|---:|---|
| baseline (Aug 31, on record) | +0.532 | 51.37 | 94,847 | MET |
| **control — HEAD, same day** | **+0.453** | 51.16 | 96,097 | MET |
| `Mux(inRange, …)` combinational | **−0.042** | 49.90 | 95,716 | **VIOLATED** |
| `inRange` registered from the inputs | +0.391 | 51.00 | 95,907 | MET |
| **mirrored tables (shipped)** | **+0.346** | 50.88 | 95,941 | MET |

**The control build is the whole reason this is knowable.** Against the
11-day-old record alone the change looked like a 0.574 ns regression; a same-day
control shows 0.079 ns of that is unrelated drift (the design gained 869 LEs and
601 registers in 11 days — one MUX term cannot do that) and **0.495 ns is the
change**. Reasoning would have gone the other way: the card table appears in
exactly one of the fix build's worst 200 paths, and the binding path is the
cross-core BMB arbiter round trip in *both* builds, so the cost is placement
pressure rather than the comparators themselves being critical. That makes it
no less real.

The fix is to register the range decision alongside `mValid`/`mAddr` instead of
recomputing it, which makes the MUX select a plain register output — as cheap as
`mValid` was — and recovers 0.433 ns. Cycle alignment is unchanged; the only
difference is that `baseWord`/`topWord` are sampled a cycle earlier, and those
are GC config registers written with every core halted.

**Hardware-validated 2026-09-11**, both fixes: `SmpGcTest` on the 8-core
EP4CGX150, `SMPGC OK`, `lost 0` on every round, timing MET — once for the
`inRange` gate and again for the mirrored tables.

**What remains is not in the card table.** The stop-the-world violation this
item's second consequence describes is [item 158](../current-status.md#item-158): `IO_GC_HALT` is
write-only, nothing reports whether the other cores actually stopped, and a lock
owner is exempt from the halt by design.

Incidentally, every one of those rounds also printed `haltLeak 0` — which is
[item 157](../current-status.md#item-157), and means nothing.
