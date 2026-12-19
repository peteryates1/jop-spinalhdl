# Item 204 — ~~`cyc5000Smp` does not fit at 2 cores~~ — CLOSED 2026-12-10: a big/little pair fits at 81 %, and a core without caches now keeps the other core's caches coherent

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 204](../current-status.md#item-204).


**Filed 2026-12-09** from item 73's hardware check on the CYC5000.

- **What happens.** `make -C fpga/cyc5000-sdram smp` (CORES=2, the Makefile's
  default) fails in the fitter on the 5CEBA2U15C8: `Fitter requires 1206 LABs
  ... the device contains only 943`, 11,605 ALMs of 9,430 (123 %), at
  ce37f84b. With item 73's command register: 1,175 LABs -- still out.
- **Single-core `cyc5000Serial` uses 3,952 ALMs (42 %)** and passed DoAll
  68/68 on the board the same day, so two cores plus the SMP fabric (arbiter,
  lock unit, card table, per-core method caches) roughly triple it.
- **It probably fitted once.** The user recalls a dual core on this board, and
  the SMP flow existed by February (`JopSmpCyc5000Top`, generated with
  `cyc5000Smp 2`); no fit result was recorded, and no CI or cold-check flow
  builds it, so the growth of the base core went unnoticed -- the method cache
  default became 8 KB / 64 blocks (850-869 LUTs per core, item 53), plus the
  compute units and the stack cache since. The same blind spot as
  [item 84](../current-status.md#item-84) (MAX1000) and [item 117](../current-status.md#item-117).

**What to do:**

- **Cut the cores back for this device.** The user's suggestion: a
  **big/little dual core** -- core 0 the full configuration, core 1 a lean one
  (small method cache, compute units off, microcode/Java fallbacks), since in
  SMP only one core needs to be fast for most apps. Check what the cluster
  assumes is uniform (`JopCluster` builds N identical cores; the GC's stop
  handshake and lock unit do not care about a core's compute units, but the
  method cache geometry and Const.java's per-build constants might).
- Simpler alternative: one lean configuration for both cores on this preset.
- Then fit it, run DoAll and SmpGcTest on the board (it is attached), and add
  the 2-core build to `cold-check` so the next growth is caught at build time.

**Closed 2026-12-10.**

- **Where the area went** (the failed fit's per-entity report, ALMs): per
  core, the O$ 920, the A$ 904, the method cache 874, the memory controller's
  own logic 763 and the compute units only 368; IHLU, the per-object lock
  unit, 1,113 for the cluster. Switching the compute units off, as the item
  first suggested, could not have closed a 1,900-ALM gap.
- **The preset** (`JopConfig.cyc5000Smp`): core 0 is cyc5000Serial's core
  unchanged; cores 1+ leave out the O$ and A$ (`memConfig.withoutCaches`);
  the cluster uses CmpSync, the global lock, instead of IHLU. The method
  cache geometry stays shared -- `JopCluster` requires it, and
  `Const.METHOD_MAX_SIZE` is one number for the image.
- **The coherence defect this exposed.** A core's snoop output existed only
  if the core had a cache, so a cacheless core's `putfield`/`iastore` never
  reached the other cores' caches. `SmpCacheTest` tested only core 0 writing
  and core 1 reading; its new T4 is the reverse (core 0 caches an object's
  fields and an array line, core 1 overwrites both, core 0 re-reads without a
  method call, since `stidx` would invalidate). RED with core 1 cacheless and
  silent: `T4: reverse fields STALE array STALE`. Fix: `JopCluster` sets
  `memConfig.broadcastStores` on every cacheless core of a cluster in which
  any core caches; the snoop port and its handle register follow
  `hasSnoopOut`. Uniform clusters elaborate as before (the flag is false
  whenever every core caches, or none does). GREEN both ways, uniform and
  `little`, ~20 s each; both run in CI's card-table-tests job.
- **Result**, `make -C fpga/cyc5000-sdram smp` (CORES=2): **7,620 / 9,430
  ALMs (81 %)**, down from 11,322 needed; core 1 4,576 -> 2,282, the lock unit
  1,113 -> 8. Timing MET at every corner, worst setup +0.404 ns (slow
  85 C), worst slack anywhere +0.117 ns. On the board through `hw_verify`:
  **DoAll 68/68, timing=MET**; **SmpGcTest: `SMPGC OK`**, `STACKROOT ... OK
  (other core's stack IS scanned)`, 9 rounds, `lost 0`, `haltLeak 0`.
- **`make smp` did not work from a fresh clone either.** Every multi-word
  CFG (`"cyc5000Smp 2"`, `"ep4cgx150Smp 4"`, the Wukong's `SDRAM_CFG`) asked
  sbt for its build directory while make PARSED, before the microcode tables
  existed, with sbt's output sent to /dev/null: "BuildLayoutMain produced no
  directory". The new cold-check flow failed on exactly that at its first
  run. `fpga/scripts/build_layout_dir` now makes the tables first when they
  are missing and reads the answer from `BuildLayoutMain --out`, as
  `java/config.mk` already did; quartus.mk, vivado.mk and the Wukong
  Makefile use it.
- **What cold-check does and does not hold.** The `cyc5000-sdram-smp` flow
  stops at Quartus, not its fitter, so it holds the SMP flow's wiring, not
  the fit. Growth past the device is still caught only by a real fit -- the
  blind spot items 84 and 117 share.

Guard: `JopSmpCacheStressSim little` (CI, card-table-tests: T4 must read
`fields ok array ok`), and cold-check's `cyc5000-sdram-smp` flow.
