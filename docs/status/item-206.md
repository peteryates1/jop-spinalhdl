# Item 206 — ~~the conservative stack scan promotes dead objects through stale stack words~~ — CLOSED 2026-12-13: measured; it costs nothing worth a remedy

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 206](../current-status.md#item-206).


> **CLOSED 2026-12-13 -- measured, as step 1 below asked.** A local
> instrumentation of `GC.minorGc` (not committed: it adds statics and so moves
> the runtime's layout) marked each minor collection's NON-stack roots first --
> statics, the card-scanned old generation -- and drained them, then added the
> stack roots (this core's stack, RT thread stacks, other cores) and drained
> again, counting in `markYoung` the words of young data first reached in the
> second phase: an UPPER bound on stale-word retention, since a legitimately
> live local counts too. A control proved the counter sees stack-only objects
> (`SrControl`: an `int[64]` held only by a local -- 832 words by 15 minor
> collections, 2,496 by 48).
>
> | workload | where | minor GCs | young survivors reachable only from the stack |
> |---|---|---|---|
> | GcStressTest | JopSim | 832 | **0** (of 26,753 words) |
> | GcStressTest | RTL | 13 | **0** |
> | GenBarrierTest | JopSim / RTL | 32 / 32 | **0** / **0** (of 4,932 words) |
> | LoopKfl, LoopUdpIp, LoopLift, DoApp, DoAll | JopSim, 300 M cycles | **none** -- they never fill the nursery | -- |
>
> So minor collections promote nothing through stale stack words in these
> loops, and the real-application benchmarks do not allocate enough to run a
> minor collection at all. The one retention seen is in FULL collections: 5-6
> dead `int[32]` kept by stale words on the RTL ([item 64](../current-status.md#item-64)'s
> `GcTenureDrift`), small and bounded. The 2026-12-10 sighting (one dead
> `int[16]` promoted in GenBarrierTest at 845394ac) did not reproduce at
> 07456c16 -- stale words depend on layout, which has moved since.
>
> Neither remedy below (zeroing locals at invoke, precise stack maps) is
> justified by this; both cost every call or a large linker change.
>
> **No guard.** It is a measurement; a regression would show as promotion in
> item 64's `GcTenureDrift`, whose CI step allows 1 KB.

**2026-12-12, measured in passing ([item 64](../current-status.md#item-64)):** on the RTL a FULL
collection kept 5-6 dead `int[32]` alive through stale stack words (644-772 B
between consecutive full GCs of `GcTenureDrift`, varying), while the minor
collections there promoted exactly the one live array each -- no extra
promotion through stale words in that loop, on the RTL or the board.

**Filed 2026-12-10** from [item 205](../current-status.md#item-205). Item 205 is about JopSim
disagreeing with the board; this is about what the board itself does.

- **The mechanism.** `getYoungRoots` / `getStackRoots` treat every word from
  `STACK_OFF` to SP that looks like a handle as a root. A frame's locals are
  not initialised at invoke, and dead operand-stack words are not cleared, so
  they hold whatever an earlier call left there -- often a reference to an
  object that is now garbage. A minor GC then keeps that object, copies it into
  tenure, and only a major GC can reclaim it, and only if the stale word has
  been overwritten by then.
- **Seen:** GenBarrierTest on the RTL at 845394ac keeps one dead `int[16]` from
  round 2 (16 words promoted that JopSim did not promote). JopSim shows the
  same effect with different words, because its stale words differ (item 205).
- **Known in principle, never measured.** The GC designs accept conservative
  over-retention (`docs/gc/stage2-generational-design.md`, §6: "Accepted (same
  as stack scanning)"; `docs/gc/incremental-gc-analysis.md` §7.6), but nothing
  records how much it promotes on a real workload, or the mechanism above.
- **Possibly related to [item 64](../current-status.md#item-64)** (GcStressTest's free memory falls
  ~0.40 bytes/round and does not recover at a minor GC) -- unproven; item 64's
  current lead is the metric.

**What to do:**

1. Measure first: count words promoted by objects that are dead at the time
   (e.g. a debug build that, at each minor GC, records which survivors were
   reached ONLY from the stack and are unreachable from statics and tenure),
   on GcStressTest and a long DoApp/Kfl run.
2. Only if it matters, the remedies and their costs:
   - **Zero a frame's locals at invoke** (microcode): removes stale locals,
     not dead operand words; a cycle or so per local on every call, where calls
     are already ~half of Kfl's cycles ([item 179](../current-status.md#item-179)). Changes every
     ROM. Would also make JopSim and the board scan the same locals (item 205).
   - **Clear the dead stack above SP at a GC** does nothing -- the scan stops
     at SP; the stale words are inside live frames.
   - **Precise stack maps** from the linker (JOPizer knows each method's
     reference slots per pc): exact, no call cost, but a large change to
     JOPizer, the image format and both root scans.
