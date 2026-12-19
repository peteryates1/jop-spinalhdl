# Item 161 — ~~a core parked in `cpux_loop` occasionally leaves it early when a GC halt lands~~ — CLOSED 2026-10-07: a read command held through the flush stall, confirmed on hardware

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 161](../current-status.md#item-161).


**2026-10-06 — THE CAUSE: [item 160](../current-status.md#item-160)'s held read command, proved red
then green in simulation.** Until `08b5abb`, DecodeStage HELD each instruction's
registered commands through a stack-cache stall. A held `stmra` keeps `rd` high,
and `BmbMemoryController` acts on `rd` in every cycle it sees it, at the address
in A in THAT cycle -- and from the second cycle `stmra` has popped its address,
so A is the word under it. In the park loop

```
cpux_loop:  ldi io_signal;  stmra;  wait;  wait;  ldmrd;  nop;  bz cpux_loop
```

that word is 0. So a flush stall that starts in the one cycle after `stmra`
re-reads MEMORY WORD 0 -- the image length, never zero on the board -- and `ldmrd`
takes it: the backward `bz` falls through to the second `io_signal` read at 0x17,
which under the old ROM word 0x1d was `bz cpu0_load`, the downloader. It has every
property the measurements below demanded: it needs the FLUSH (the only stall a
parked core gets; a halt alone freezes it only at a `wait`), it is a per-flush
rate (one cycle in each turn of the ten-cycle loop), and nothing is corrupted --
the right read at the wrong address, which none of the five hypotheses was.

The earlier vehicles could not see it: the pipeline bench serves `memRdData` itself
and answers 0 for every read during the flush, and the reverted `JopCore` attempt
never armed.

**The vehicle is `jop.system.ParkLoopStallReadTest`**: the real `JopCore` as core 1
of 2 (serial ROM, `BmbMemoryController`, `Sys`, stack cache + DMA into core 1's
region), memory word 0 non-zero, the halt and GC halt raised together at 24 phases.
It learns the loop's PCs and reads and requires neither set to grow, and it
refuses to pass unarmed: every trial must stall the decode stage, and some trial
must start that stall while `rd` is high. **Red** with only `memRdReg := False`
removed from DecodeStage's stall clear -- phases 2, 12, 22 (one per loop turn):
*"left the park loop for 0x017; read mem byte 0x0, which the loop never reads"*,
A = `0xfffffff7` then `0x0` during the held read. **Green** with it.

**HARDWARE, 2026-10-06 -- a one-line A/B on the board.** The REPRODUCTION recipe
below, built twice from today's RTL: `wukongSdrSmp 2 75 baud=1000000`, ROM word
0x1d reverted to `bz cpu0_load` in BOTH arms so a spurious read shows as the old
hang again, one image (`SmpDeepFlush` DEPTH 30, md5 `d67cd2c5`), arm chosen per
run from `IO_US_CNT`, 40 runs each:

| bitstream | gc-then-release | release-then-gc |
|---|---|---|
| C: today's RTL minus `memRdReg := False` | **5 of 19 hung** (26 %) | 0 of 21 |
| B: today's RTL | **0 of 14** | 0 of 26 |
| B again, 2026-10-07 (rebuilt; netlist identical but for the git-hash header) | **0 of 26** | 0 of 14 |
| **B pooled** | **0 of 40** | 0 of 40 |

The two generated netlists differ by exactly one line
(`mmuControlDecode_memRdReg <= 1'b0;`); both MET (+0.344 / +0.343 ns); ROM word
0x1d verified 0x185 in both cores' init files before the runs. All five hangs
carry this item's signature -- core 1 never reached `main()`, its live pc in
`rdy_poll`, `bmbOut 0`, `exc 0` -- and C's rate matches the pre-fix record
(21-39 %). Fisher one-sided, 0/14 against 5/19: **p = 0.049** -- the per-run coin
flip gave B only 14 gc-first runs. So 40 MORE B runs were made, and that was
decided AFTER seeing that p, which is said here because extending on a borderline
result inflates evidence: **0 of 26** gc-first, p = 0.0095 on their own; pooled
**0 of 40 against 5 of 19, p = 0.0023**. (A first attempt at the extension made
no runs at all: `hw_verify` refused the saved B bitstream copied in beside newer
RTL -- "a chip that does not contain the design" -- so B was rebuilt instead.) Afterwards the ROM and RTL were restored and
the shipping build rebuilt (MET +0.343 ns, word 0x1d = 0x1b0). Bitstreams,
netlists and every transcript: `build/item161-hw/` (gitignored).

**CLOSED 2026-10-07.** The cause is found in simulation (red then green on the one
line) and confirmed on hardware by the same one-line A/B. The fix has been in the
RTL since `08b5abb`. The ROM debounce at 0x1d stays: it is strictly stronger than
the single read it replaced, whatever the read path does.

Guard: `spinalhdl/src/test/scala/jop/system/ParkLoopStallReadTest.scala`

---


**Split out of [item 133](../current-status.md#item-133) on 2026-10-01**, where it had been the
"startup fault". Its SYMPTOM is fixed twice over and measured absent; what remains
is that nobody knows why the core leaves the loop.

**WHAT IT IS.** On the Wukong SMP + stack-cache build, a minor GC taken while core 1
is still parked in the microcode `cpux_loop` sometimes makes it leave the spin while
`io_signal` is still zero. Before mitigation that hijacked it into `cpu0_load`, the
serial downloader, which loops forever — so the core never reached `main()`. Rate
~21 % per gc-then-release run, pooled over the matched arms, and **0 of 103
release-then-gc runs**: it needs a halt to land while the core is parked.

**WHY IT IS LATENT NOW.** Two independent fixes, both hardware-validated:
- the fetch-freeze branch-target defect (`brdly`/`jpdly` held, item 133) — 6 of 7
  failures to 0 of 13 on the image where it dominated
- the microcode latch (`jvm.asm`, ROM word 0x1d: a zero on the second `io_signal`
  read now returns to the spin instead of entering the downloader) — 35 % to
  **0 of 40** gc-first runs, p = 1.5e-3
Plus the mitigation's own escape route measured absent: **0 of 34** early boots. So a
core that mis-reads now takes one extra turn round its wait loop and boots. **There
is no observable effect.**

**FIVE HYPOTHESES ELIMINATED BY MEASUREMENT, not by argument:**

| hypothesis | eliminated by |
|---|---|
| generic read-path corruption | 612 halt events, 0 bad of 186.9M checks, p = 5.6e-58 |
| one-bit address error returning `io_cpu_id` for `io_signal` (adjacent in a 4-bit mux select, and BOTH read 1 on core 1 after release — which is why the first detector was blind) | 180 halt events, 19.6M reads, 0 bad, detector proven armed by clearing `io_signal` first |
| the read value never reaching A, leaving `zf` stale | A = 0 at the `bz` across 24 freeze phases, reference arm armed |
| branch target destroyed (`brdly`) | no effect on the failing image, p = 0.77 |
| timing-marginal | **inconclusive**: matched arms 75 MHz 4/15 vs 70 MHz 2/14, p = 0.36. Separating 27 % from 14 % at 80 % power needs ~150 gc-first runs per arm, about 600 runs and seven hours of board time |

**THE ONLY VEHICLE LEFT is cluster-level simulation** — two cores, a real arbiter,
real memory — because that is the entire difference between the benches that cannot
reproduce it and the hardware that does. Three pipeline-level vehicles failed to
reproduce it, and a `JopCore`-level attempt failed its own teeth check (it could not
see a bug known to live in its DUT, so its 72 clean trials meant nothing).

**REPRODUCTION, if anyone returns to it.** Revert ROM word 0x1d (`jvm.asm:356`,
`bz cpux_loop` back to `bz cpu0_load`), rebuild `wukongSdrSmp 2 75 baud=1000000`,
and run `java/apps/Small` `SmpDeepFlush` at DEPTH 30 — the probe already reports
core 1's live pc, halt count, `bmbOut` and `exc`, so no new instrumentation is
needed. Expect ~35 % of gc-then-release runs to show core 1 in `rdy_poll` before the
release. The pre-fix bitstream and both images are the ones recorded in the item 133
journals.

**WHY IT IS FILED RATHER THAN CHASED.** It has no observable effect, its cost to
resolve is a new multi-core testbench or ~600 board runs, and item 133 turned up two
deterministic defects that are worse and cheaper ([`f_athrow`](../current-status.md#item-133) and
[item 160](../current-status.md#item-160)). Recorded in full so a second sighting is recognised as the
second, not the first — the same reason [item 63](../current-status.md#item-63) is filed.
