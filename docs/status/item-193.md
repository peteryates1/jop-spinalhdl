# Item 193 — ~~A stack-cache freeze let three registers move under the instruction it held: a halted core took a wild branch, read the wrong local, or would push the wrong constant~~ — CLOSED 2026-12-04: fixed, red then green in simulation, and a Wukong A/B of 0/20 against 20/20

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 193](../current-status.md#item-193).


**Found 2026-12-04** while verifying [item 181](../current-status.md#item-181), as "core 1's locals
come out wrong across a collection, depending only on where the runtime's code
sits". **The locals were never corrupted.** Three registers that an instruction
held by a stack-cache freeze consumes on release kept updating during the
freeze.

**THE MECHANISM.** A stack-cache freeze (`rotBusy`: a rotation, or the GC flush
of item 133) holds the microinstruction in decode and replays it on release.
Everything that instruction reads must therefore hold too. The bytecode fetch
stage holds `jpc`, `jopd` and `jinstr`, and the stack stage holds A, B and vp a
cycle late (`rotBusyDly`), which is right for the previous instruction's
registered effects. But by the time an operand-using instruction is in decode,
`opd`'s low byte has already advanced to the NEXT bytecode, so any register
computed from `opd` that took one more update during the freeze became "operand
high bits ## next opcode":

| register | consumer (held in decode) | what the release did |
|---|---|---|
| `jmp_addr` (BytecodeFetchStage), never gated | `jbr` of goto/if* | branched to jpc_br + (opd ## next opcode) |
| `vpadd` (StackStage), gated a cycle late | `ld`/`st` of iload/istore n | read/wrote local vp + next opcode |
| `opddly` (StackStage), never gated | `ld_opd_*` of bipush/sipush | pushed the next opcode (found by audit; red in a unit test, not seen in a run) |

**Measured** with `JopSmpStackLocalSim` (new: shadows every stack write core 1
makes and checks `s += i; i++` write by write, then traces the pipeline):

- *Item 181's inline-variant image.* Core 1 was halted on goto's `jbr` and the
  flush froze it 2,135 cycles. `jmp_addr` recomputed to 1704 + 0x2d1d = 13253 in
  place of 1704 - 19; core 1 ran a nop sled through the method cache, re-entered
  `main()`, and the restarted pass reported 200,002,276. All four passes before
  the restart were exact.
- *Item 181's image.* Core 1 was halted with `iload 4` in decode. `vpadd` became
  88 + 0x60 (`iadd`) = 184; the replayed `iload` read 0 there in place of
  `i` = 11,656, and `s += i` added nothing: 199,990,000 - 11,656 = 199,978,344.

Whether it happens depends on the halt landing on exactly that cycle, which is
why only code addresses (core 0's timing) moved it, and why HEAD happened to
pass.

**THE FIX.** `jmp_addr` and `opddly` update only when not frozen, and `vpadd`
is gated by `rotBusy` rather than `rotBusyDly`. `vpadd`'s only consumers are
`ld nxt` and `st nxt` straight after `nop opd`, and the one `stvp` in jvm.asm
is nowhere near them, so holding it a cycle earlier changes nothing else.

**Red then green:**

| check | without the fix | with it |
|---|---|---|
| `BytecodeFetchStageTest` "goto taken after a freeze that begins on the branch cycle" | jpc 0x599 | 5 |
| `BytecodeFetchStageFormal` "stall holds the branch target" (BMC 8; vacuous at 4) | fails | proves |
| `StackCacheFlushTest` "...iload n or bipush in decode keeps the operand" (vpadd, then immediate) | 0x60, then 0x60 | 4, 4 |
| `JopSmpStackLoopCacheSim`, item 181's inline-variant image | 1 pass, 1 wrong (restart) | 5 passes, 0 wrong |
| `JopSmpStackLoopCacheSim`, item 181's image | 5 passes, 1 wrong | 5 passes, 0 wrong |

**Regressions** (all three fixes): on the stack-cache SMP build `SmpGcTest` (16
stop-the-worlds, `SMPGC OK`), `SmpDeepFlush` (three banks + rotation) and
`JopSmpStackCacheSdramSim` PASS; on the single-core stack cache
(`JopJvmTestsStackCacheBramSim`, wukongDdr3 images) DeepAll 4 of 4 and DoAll 68
of 68; without a cache `JopSmpStackLoopSim`, `JopSmpMajorStopSim`,
`JopSmpBramSim`, `JopCardMarkSim` PASS and `JopJvmTestsBramSim` 68 of 68. Unit and
formal: the stack-stage, stack-cache and decode-stall suites (99 tests) and the
fetch-stage suites (45 unit, 7 formal) all pass, as does `FormalDepthGuardTest`.

**Rotations reach it too.** A rotation freezes the instruction whose push or
pop needs it, so an `iload n` (n >= 4) or `bipush`/`sipush` pushing across a bank
boundary would have read the wrong local or pushed the wrong constant on any
stack-cache build, single-core included (`jbr` itself moves no SP, so the
branch case needs a GC halt or a debug halt). Not measured on its own.

**Who is exposed.** Builds with a stack cache: every DDR3 single-core build and
SDR on the Wukong and i9+ (`effectiveUseStackCache`). The EP4CGX150 builds have
none, so item 165's and item 181's EP4CGX150 runs could not see it.

**HARDWARE, 2026-12-04 -- the A/B on the Wukong.** `wukongSdrSmp 2 75
baud=1000000` built twice: control at `f78b7361` (WNS +0.096 ns) and the fix at
`1504d2b3` (WNS +0.302 ns), the netlists differing only in the three gates
(and source-line signal names). One `SmpStackLoop` image in both arms (md5
`f32994e5`; the runtime is identical at the two commits), 20 runs each through
`hw_verify`:

| bitstream | runs passing | wrong sums |
|---|---|---|
| control (before the fix) | **0 of 20** | one per run: short by 19,462 (3), 19,436 (11), 12,095 (1), 3,243 (5) |
| fix | **20 of 20** | 0 (every run: 8 minors, 229 passes) |

Fisher exact, **p = 7.3e-12**. Every control shortfall is a single `i` (< 20,000)
-- one `s += i` that added 0, the `vpadd` signature; no run restarted. The board
is near-deterministic here (every run 229 passes), so the control fails almost
every run rather than one run in several as in simulation. Transcripts,
netlists and the image: `build/item193-hw/` (gitignored).

The control was built in a cold clone; a multi-word preset cannot bootstrap
one (`vivado.mk` asks sbt for the build directory at parse time, and sbt needs
`build/microcode`), so the generated microcode was copied in -- `asm/` and
`java/tools` are identical at both commits.

Guard: `BytecodeFetchStageTest`, `BytecodeFetchStageFormal` ("stall holds the
branch target") and `StackCacheFlushTest` ("...keeps the operand"), in CI's
`jop.pipeline.*` and `jop.formal.*` suites. `JopSmpStackLoopCacheSim` is in no CI job; it needs a
`wukongSdrSmpSim 2` image.

2026-12-06: "stall holds the branch target" took 14m01s at BMC 8 on CI's runner
against the 900 s per-property wall, and the next scheduled run timed out at
step 7. It now runs on a 256-byte bytecode RAM (`jpcWidth` 8) in place of
2 KB: 6.5 s locally, and still red in 2 s with the hold removed.
