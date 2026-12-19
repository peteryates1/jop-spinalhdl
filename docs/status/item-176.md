# Item 176 — ~~`JopTopBramSim` hangs in `GC.init` under a green CI walk-through, and no `JopConfigBramSim` variant can build~~ — CLOSED 2026-11-05: every BRAM system was built as SDR, and the sims had no verdict to fail

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 176](../current-status.md#item-176).


**Found 2026-11-04**, running the README walk-through in a fresh clone before
pushing [item 173](../current-status.md#item-173)'s last step. Neither part is new: each fails the
same way in a fresh clone of `0c2b284`, `origin/main` before that push.

**A. `JopTopBramSim` never reaches Hello World, and CI cannot see it.** It is
the README's step 4b -- "same output" as step 4, its comment says -- and
`readme-walkthrough` runs it on every push. It loads `Smallest/HelloWorld.jop`
(12,523 words, built for `SimApp.defaultPreset`, `ep4cgx150Serial`) into
`JopTop` on `JopConfig.wukongBram` with 256 KB of BRAM, and in its 2,000,000
cycles prints only

    .Small boot.GC init....

`Startup.boot()` prints `GC init...` and calls `GC.init`; `GC done` never
comes. The image is not the fault on its own: step 5, `JopCoreWithSdramSim`,
loads the same `Smallest/HelloWorld.jop` and runs through `GC done` to
`Hello World!`. What differs is the design -- `JopTop` on `wukongBram` and 256
KB of BRAM, against the SDRAM sim's 8 MB. (Step 4, `JopCoreBramSim`, passes
too, on `Small/HelloWorld.jop`.) Not yet checked: what `IO_MEM_SIZE` reads in
this design. `boot()` takes the heap from it, and falls back to `appEnd +
262144` words when it is not above the image -- four times what the BRAM
holds.

The sim prints `CHECK` and exits 0, and `run-readme-walkthrough.sh` judges a
step by its exit status alone ("a runner, not a check", its header says), so
the job is green. Three of the six README sims -- `JopCoreBramSim`,
`JopTopBramSim` and `JopCoreWithSdramSim` -- contain no exit or assertion at
all, so the job cannot fail on any of them; `JopSmallGcBramSim` and the two SMP
sims can. The JVM-suite jobs are not affected: they scrape the log for a
verdict.

**B. No sim that goes through `JopConfigBramSim.runSim` can build.** All five
HelloWorld variants -- `JopConfigHelloWorldSim`, `JopConfigHwMathHelloWorldSim`,
`JopConfigCacheOnlyHelloWorldSim`, `JopConfigHwFloatHelloWorldSim` and
`JopConfigSyncCacheHelloWorldSim` -- stop in Verilator with `Cannot find file
containing module: 'rom'`, and `'ram'` as well where the stack cache is off;
sbt exits 1. `runSim` takes the preset's RESOLVED core config
(`JopConfig.system` is `resolvedSystems.head`), and `JopConfig.simulation` is an
EP4CGX150 design, so its memory style resolves to `AlteraLpm`
(`MemoryStyle.of`): `AlteraLpmBlackBox`'s `rom` and `ram`, LPM megafunctions
only Quartus supplies. `JopConfigJvmTestsSim` shares `runSim` and was not run.
Nothing runs any of them -- not CI, not the README. Verified at `41cca4a` for
all five, and at `0c2b284` for the sync-cache variant.

**Closed 2026-11-05**, in `7fa9275`, `f68263e`, `b001421` and `49e960f`. Each
guard below was red before the fix went in.

**A was a regression, from `04a32f5` (2026-09-22).** `IO_MEM_SIZE` read
`32'h00002000`: 8192 words, in a design with 65,536. The 12,523-word image is
past that,
so `boot()` took its `appEnd + 262144` fallback, and `GC.init` then lays out
16,383 handles of 8 words -- 131,064 words, from word 12,528 of a 65,536-word
BRAM. `GC done` never came.

The cause was two answers to "is this system BRAM?". `JopTop` calls a system
with no memory device BRAM, and `memory = "bram"` is the only way to have none.
`04a32f5` moved `JopTop`'s override block into `JopConfig.builtCoreConfig` (the
spill-base fix), and the moved code asked whether the resolved device's TYPE
was BRAM. No device's is, so every BRAM system took the SDR branch. It kept the
preset's `mainMemSize` whatever BRAM `JopTop` was given -- `JopTopBramSim`
builds the 64 KB `wukongBram` with 256 KB -- and on the Wukong, whose SDR
builds have a stack cache, it reserved an 8192-word spill region as well. The
commit was checked RTL-identical on `ep4cgx150Bram`, the kind of board where
the two branches agree: no stack cache, and the FPGA flow passes the preset's
own size.

- `JopConfig.builtMemType` is now the one answer (no device means BRAM), and
  `JopTop`, `JopTopVerilog` -- a third copy of the rule -- and
  `builtCoreConfig` all call it.
- `BramBuildTest` finds every preset with a `"bram"` system by reflection and
  holds each to "built with the BRAM it is given, all of it usable". Red on
  all six: four kept their preset's size, and `wukongBram` and
  `wukongBramFull` read 8192 of 65,536 words.
- RTL generated before and after for eight presets -- the five BRAM presets
  the generator takes by name, `ep4cgx150Serial`, `wukongSdram` and
  `wukongDdr3` -- differs in one place: `wukongBram`'s Sys register 14,
  `32'h00002000` -> `32'h00004000`. The raw diff is those two lines. So on a
  board, `wukongBram` and `wukongBramFull` reported 8192 of their 16,384
  words, and a program longer than that would have stopped in `GC.init` as the
  sim did. That is read from the RTL; neither was run on a board.

**The walk-through can fail now.** `JopCoreBramSim`, `JopTopBramSim` and
`JopCoreWithSdramSim` print `PASS: ...`, or `FAIL: ...` and exit 1, as the
other three README sims already did. And `run-readme-walkthrough.sh` fails a
simulation step that exits 0 without a `PASS:` line, so a sim with no verdict
cannot pass either. Proved red by feeding the runner step 4b alone (`README=`
a one-step block) on the unfixed design: with the old sim, `!!! step 4 FAILED,
no PASS line`; with the new one, `FAIL: no 'Hello World' on the UART` and exit
1. With the fix, `GC done`, `Hello World!` and `PASS`. The whole walk-through
then ran green in a fresh clone of `7fa9275`: steps 1-8, six simulations, six
`PASS:` lines.

**B dated from `69b7aa7` (2026-03-11)**, when resolution began giving Altera
presets `AlteraLpm`; `runSim` has taken the resolved config since. It now sets
`memoryStyle = Generic` -- the vendor style is a synthesis choice, and a
simulation infers its memories -- and exits 1 unless a verdict passes: Hello
World for the five variants, all of which PASS, and for `JopConfigJvmTestsSim`
the rule `hw_verify.py` judges DoAll by on a board: as many `ok` lines as
`DoAll: N tests` announces, no `fail`/`failed`/`failure` as a word, no
uncaught exception. (`7fa9275`'s first version was its own, looser rule, and
passed a run ending in `Uncaught exception`; `SimVerdictTest` caught it.)

**`JopConfigJvmTestsSim` had two faults of its own**, found by running it.
Its default preset, the name `simulation`, went to `JopTopVerilog.resolvePreset`,
which has never resolved it: without an argument it died `Unknown preset` from
`db447d8` (2026-03-10) on (`b001421` builds `JopConfig.simulation` directly).
Then it printed `ni 065619  000000  003  253` for 60M cycles -- the
not-implemented handler, reporting a method pointer past the end of memory,
re-entering itself from its own `println`. DoAll is 75,005 words; `runSim`
gave every program 256 KB, 65,536 words; and `JopFileLoader.jopFileToMemoryInit`
kept the first 65,536 and dropped the rest without a word. It refuses now
(`49e960f`): an image longer than its memory stops the load, naming both --
in every sim, and in `JopTopVerilog`'s BRAM init, which goes through the same
call. `ImageFitTest` was red on the truncating loader. Every image the
walk-through builds fits what CI's sims give it: the largest after DoAll is
16,012 words, and CI's three DoAll sims give it 512 KB, as `JopConfigJvmTestsSim`
now does. With it, in the walk-through's clone at `49e960f`: `DoAll: 68 tests`,
`PASS: 68 ok of 68 tests`.

**Left as found:** nothing in CI runs the `JopConfig*` sims.

**Retired the same day, at the user's call.** Three more sims loaded DoAll
into 256 KB -- `JopFloatCuBramSim`, `JopHwMathBramSim` and
`JopMinMaxComparison` -- so they ran it truncated, with no verdict and nothing
running them. They went in `240a950`, after `JopConfigJvmTestsSim` passed DoAll
68 of 68 on `ep4cgx150HwMath` and on `ep4cgx150HwFloat`, the presets that
configure what they did; that also closed [item 62](../current-status.md#item-62). Checking
whether CI covered them instead found [item 177](../current-status.md#item-177).
The five variants built three cores, not five, and the two twins are retired.
`JopConfig.simulation` already has `idiv` and `irem` in hardware, so
`JopConfigHwMathHelloWorldSim` built what `JopConfigHelloWorldSim` does -- the
two printed the same `imul`/`idiv`/`irem` and `needs*Compute` lines, and the
latter's comment said "no compute units" (corrected). And resolution sets
`useSyncRam` on any preset that leaves it unset, as `simulation` does, so
`JopConfigCacheOnlyHelloWorldSim`, "async reads", built what
`JopConfigSyncCacheHelloWorldSim` does.

Guard: `spinalhdl/src/test/scala/jop/config/BramBuildTest.scala` (every BRAM
preset is built as BRAM), `.github/scripts/run-readme-walkthrough.sh` (a
simulation step needs a `PASS:` line),
`spinalhdl/src/test/scala/jop/sim/SimVerdictTest.scala` (`runSim`'s verdicts
fail what `hw_verify.py` fails) and
`spinalhdl/src/test/scala/jop/sim/ImageFitTest.scala` (an image that does not
fit its memory is refused, not truncated).
