# ~~Item 158~~ — "stop the world" is a request with no acknowledgement, and the lock-owner exemption guarantees it is sometimes not honoured — **FIXED 2026-09-14**

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 158](../current-status.md#item-158).


**Split out of [item 132](../current-status.md#item-132) on 2026-09-11**, which calls this
consequence *"a plain stop-the-world violation independent of the RTL"*. Item
132's card-table half is fixed; this is the half that is not about the card
table at all.

**`IO_GC_HALT` is write-only, and the collector never learns whether anyone
stopped.** `Sys.scala:420` sets `gcHaltReg` from the write; `GC.java:2183`
asserts it and proceeds to mark, move and rewrite handles in the next
statement. Nothing aggregates the other cores' `halted` outputs into anything
software can read — `Sys.scala:363` exposes only *this* core's bit, via
`IO_LOCK`. There is no primitive with which the collector could wait.

**And a lock owner is exempt from the halt, deliberately.**

- `Ihlu.scala:371` — `halted := lockWait || (gcHaltFromOthers && !isLockOwner)`
- `CmpSync.scala:143` — `halted := False  // Owner: exempt from everything (including gcHalt)`

The exemption is right on its own terms: the owner must finish its critical
section or the cluster deadlocks. Together the two facts mean the collector can
be compacting the heap while another core runs.

**Why this outranks the card-table half it came from.** A missed card loses a
tenure→nursery reference. This loses anything: `GC.java:195-200` says it
outright — *"the collector moved objects and rewrote handles underneath a
running core, which explains a lost reference and a wild-pointer crash equally
well."* A dirty-card re-scan cannot repair a mutator that read a handle
mid-move, so the fix has to be a halt that actually halts.

**Shape of the fix — two parts, and the second is the one to be careful with.**

1. **An all-halted status bit.** `AND` of the other cores' `halted` into a
   readable register, with `GC.java` spinning on it after asserting
   `IO_GC_HALT` and before touching the heap. Small, and it is the primitive
   that is simply missing today.

2. **A grant rule, or the spin never terminates.** While `gcHalt` is asserted,
   do not grant a lock to a core that currently owns **nothing**. Waiters are
   already `halted` (`lockWait`), existing owners drain and then stop, so the
   halted set becomes monotone.

   The `owns nothing` qualifier is load-bearing. Block *all* grants and a
   nested `synchronized` inside a critical section needs a grant that never
   comes: the owner blocks forever and the collector spins forever. This is
   also the mechanism whose non-reentrancy
   ([the global lock is not reentrant](../current-status.md#item-1), CmpSync) broke the SMP GC for
   days and did so as corruption rather than as a hang, so it deserves a sim
   that reproduces a nested acquire during a halt before anything is built.

**RED PROOF ON HARDWARE, 2026-09-14: `haltLeak 5213`.**

[Item 157](../current-status.md#item-157) made `haltDeltaMax` a real measurement, and the vehicle
this item needed is now in `SmpGcTest`: each publisher holds a per-object IHLU
lock across a stretch of work that allocates nothing, while core 0 churns
towards a minor GC. On the 8-core EP4CGX150 that reports **5,213 cycles** —
about 104 µs at 50 MHz — of a mutator running inside a window the collector
believed had stopped the world. Before the vehicle the same build reported 0.

Two details make the vehicle work, and both are the reason the plain test
cannot:

- **A per-object lock, not the allocator's.** `monitorenter` writes the object
  reference to `IO_LOCK` (`jvm.asm:2039`), so these are IHLU locks held
  independently of the allocator's `mutex`. `minorGc` is reached only from
  `allocGen`, i.e. **with `mutex` held by the collector**, so an allocating core
  would block on it.
- **Nothing inside the critical section allocates.** A core waiting for a lock
  is `lockWait`, which halts it — and a halted core hides the case completely.

**And the run still passes**: `SMPGC OK`, `lost 0` on every round. The hole is
real and now measured, but this workload does not lose a reference through it.
That is worth stating precisely, because "the test passes" has been the reason
to leave this alone, and it is not evidence that the halt is honoured.

---

**FIXED 2026-09-14. `haltLeak 5213 → 0`, with the vehicle still in place.**

Guard: `IhluGcGrantTest` (6 cases) + `CmpSyncFormal` (2 properties).

| | before | after |
|---|---:|---:|
| `haltLeak` (cycles a mutator ran inside the halt) | **5213** | **0** |
| `haltWait` (iterations the collector waited) | — | **274** |

**The pair is the result, not the zero.** `haltWait 274` says the collector
genuinely blocked while an exempt owner drained. Had it read 0 the halt would
have been trivially satisfied and `haltLeak 0` would mean nothing — the same
vacuous-zero shape [item 157](../current-status.md#item-157) existed to eliminate.

**1. The acknowledgement.** `othersHalted` — AND of the other cores' `halted`,
computed in `CmpSync`/`Ihlu`, exposed as bit 0 of `IO_GC_HALTED` (the free READ
direction of `IO_INTMASK`, the trick `IO_ROOT_DATA` uses on `IO_GC_HALT`).
`GC.minorGc` now spins on it after asserting `IO_GC_HALT` and before touching
the heap. Deliberately unbounded: a bounded wait that gave up and proceeded
would restore the old behaviour silently, on the rare path, which is the worst
of both.

**2. The grant rule.** While any core asserts `gcHalt`, `Ihlu` services a
request only if it is an unlock, or comes from a core that already owns
something, or comes from the halt requester. A core owning nothing keeps
`hasPending` high, which is `lockWait`, which **halts it** — so refusing to
admit does not leave it spinning inside the stop-the-world, it parks it, which
is what the halt wanted. The request is serviced when the halt lifts.

**"Already owns something" is load-bearing, and dropping it deadlocks the
machine.** A nested `synchronized` needs a *new* slot; refuse that and the owner
never reaches its monitorexit, never leaves the exempt set, and the collector —
now waiting — waits forever. `IhluGcGrantTest` asserts both directions, because
the rule fails in two ways that look nothing alike from outside: granting too
much is silent corruption, granting too little is a cluster-wide hang.

The sim was PROVED RED on the two rule cases with all four controls passing:

```
FAIL: core 3 owned NOTHING and was granted a new lock during a gcHalt;
      it is now exempt from the halt it walked into.
FAIL: core 3's blocked request must leave it HALTED (hasPending -> lockWait)
```

**Timing**: +0.397 ns on the 8-core EP4CGX150, MET — better than the +0.167 the
item 157 counter left, and comfortably inside the fitter noise band this build
has shown all session (+0.35 … +0.45 across five same-tree builds).

**What this does NOT claim.** `lost 0` was already true before the fix: this
workload never lost a reference through the hole. The fix closes a
demonstrated-open window, and the evidence for it is `haltLeak` and `haltWait`,
not a failure that stopped happening. Make `mutatorTick` real first, or this lands unfalsifiable.

**No guard.** The durable form is item 157's counter being real and asserted
non-zero by a test that provokes the violation on purpose.
