# Item 177 — ~~CI's all-compute-units job stopped at a count of 59 written into it, so DoAll's last nine tests never ran with the compute units on~~ — CLOSED 2026-11-05: the sim runs to DoAll's own count, and CI judges every JVM-suite log by it

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 177](../current-status.md#item-177).


**Found 2026-11-05**, settling [item 176](../current-status.md#item-176)'s leftovers: whether CI's
`JopDcuCacheSim` covers what `JopHwMathBramSim` and `JopFloatCuBramSim`
configured. It stopped as soon as it had counted 59 `ok` lines --
`testCount >= 59`, written in when DoAll ran 59 tests -- and printed PASS.
DoAll runs 68, so tests 60-68 (CachePersistence, StringConcat,
CollectionTest, WrapperTest, IoTest, MathTest, ExtCollMinimal, BigMathTest,
TextFormatTest) never ran with every compute unit on. Measured at `457c426`:
`DoAll: 68 tests`, then `*** All 59 tests passed! ***`, `PASS: All 59 tests
pass through cache path` and exit 0; `CachePersistence` never appears.

CI's `Check DoAll result` step could not see it. It failed on a `failed!` line
or on no results at all, and passed anything else -- and for this job it found
no per-test `ok` line at all: the sim printed each newline as `.`, so its log
read `Basic ok.`, and only its own "All 59 tests passed" summary let it
through. The other two JVM-suite sims have no verdict of their own, so a suite
that stopped part-way would have passed there too.

**The fix**, in `f17512a` and `dbe9a62`:

- `.github/scripts/check-doall-log.sh` is CI's verdict for all three jobs, by
  `hw_verify.py`'s rule in DoAll's own markers: `DoAll: N tests`, N DISTINCT
  `ok` lines (a sim may print the suite twice, live and again at the end), no
  `failed!`, no uncaught exception. Red on the `457c426` `JopDcuCacheSim` log
  (1 of 68), on the baseline's log cut after test 59 (59 of 68), and on it cut
  at test 34 and printed twice (34 of 68 -- a raw count said 68). Green on the
  baseline's and the microcode-fallback sim's whole logs: 68 of 68.
- `JopDcuCacheSim` runs to DoAll's announced count, prints each UART line whole,
  and judges with `SimVerdict.doAll`. Whole took a second try: the first fixed
  run said `PASS: 68 ok of 68 tests` by its own verdict while the CI check
  counted 61 in its log. It printed char by char, and its progress report
  every 500K cycles landed between a test's name and its ` ok` -- DoAll prints
  the name, runs the test, then the result -- splitting seven tests over two
  lines. Pushed as it was, CI would have gone red. At `dbe9a62`: `PASS: 68 ok
  of 68 tests through the cache path` in 6,788,083 cycles, and the CI check on
  the same log 68 of 68 -- tests 60-68 run, and pass, with every compute unit
  on.

**2026-11-06: every DoAll sim.** Nine more ran DoAll on a rule of their own --
seven printed the suite and exited 0, `JopJvmTestsSmpBramSim` passed on any
`ok` with no `failed!`, and `JopGenJvmTestsBramSim` counted ` ok` anywhere --
and all judge by `SimVerdict.doAll` now (`c842bd3`), held there by
`check-doall-verdict.sh` in `make check-build`: a test source that loads DoAll
must call it outside a comment. Red at `f261717` on exactly those nine files,
and on a probe that names the verdict only in a comment. Run on fresh
artifacts, `JopJvmTestsBramSim`, `-LmulSwSim`, `-McFallbackSim`, `-McFcmpSim`,
`-SmpBramSim` (two cores), `JopGenJvmTestsBramSim` (generational GC, to `JVM
exit!`) and `JopTopJvmTestsBramSim` pass 68 of 68.

Two had faults behind the missing verdict, as the `JopConfig*` sims did:

- `JopJvmTestsStackCacheBramSim` runs `jvm.DeepAll`, not DoAll, unless told
  otherwise -- and DeepAll announced no count, so DoAll's verdict would have
  failed it. DeepAll prints `DeepAll: 4 tests` now (`b51fff3`), `SimVerdict`
  reads any `<Name>: N tests` line as `hw_verify.py`'s ANNOUNCE_RE does, and
  the sim judges DoAll and DeepAll runs: DeepAll 4 of 4, and DoAll, over the
  80M cycles its usage line gives it, 68 of 68.
- `JopTopDcuBramSim` printed garbage for 120M cycles -- "`~ff``f~ff" -- and
  failed. Its bit-level UART decoder was fixed at 2 Mbaud, and `wukongBramFull`
  inherits `wukongFull`'s console at 1 Mbaud. The four sims that decode
  `ser_txd` take the bit time from the config now (`5031667`); for the other
  three it is still 50 cycles a bit, and `JopTopBramSim` still passes.
  With it, `JopTopDcuBramSim` passes 68 of 68: DoAll on every compute unit
  through `JopTop`.

**And they stop when DoAll does** (`8f97066`). CI's baseline and
microcode-fallback sims ran all 60M cycles whatever DoAll had done, and were
its two longest jobs -- 17m25s and 17m51s of simulation in run 42209638795,
against 2m20s for `JopDcuCacheSim`, which stops at DoAll's count. Both end on
`JVM exit!` now: the baseline at 37,894,199 cycles and the fallbacks at
20,093,653, each `PASS: 68 ok of 68 tests` and 68 of 68 under CI's log check.

**And DeepAll runs in CI** (`8d40fb8`): a fourth `jvm-suite-sims` entry, the
stack-cache sim on `jvm.DeepAll` -- the deep-stack tests DoAll leaves out,
which hang on a core without a stack cache and had run only by hand. The sim
stops at `JVM exit!` too, and `check-doall-log.sh` reads any suite's
`<Name>: N tests` and counts `ok` as a word, since DeepAll's results end
`+ ok` and `] ok`. Run as the job runs it, in a fresh clone: 4,208,476 cycles,
`PASS: 4 ok of 4 tests`, the CI check 4 of 4, 119 s.

Guard: `.github/scripts/check-doall-log.sh` (a JVM-suite log passes only on
every test DoAll announced),
`spinalhdl/src/test/scala/jop/sim/SimVerdictTest.scala` (the rule the sims
apply to their own output) and `.github/scripts/check-doall-verdict.sh` (every
sim that runs DoAll applies it).
