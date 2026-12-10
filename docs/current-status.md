# Where we are

> ## How to read this file
>
> | you want | go to |
> |---|---|
> | **what to work on next** | [§1 Outstanding now](#1-outstanding-now--in-priority-order) — highest first |
> | **whether item N is open** | [§2 All items](#2-all-items--summary) — the scannable index |
> | **why item N is the way it is** | [§3 Item detail](#3-item-detail-and-journals) — summary and gotchas per item |
> | **the full investigation** | `docs/status/item-N.md` — linked from each item that has one |
> | **where NOT to spend effort** | [item 50](#item-50) and [`architecture/tuning-guide.md`](architecture/tuning-guide.md) — the measured negative results |
>
> **Item numbers are stable IDs**, not reading order, and they are referenced
> from other documents and from commit messages. `#item-N` anchors resolve for
> all of them.
>
> **The longest journals live in `docs/status/`** since 2026-08-31 (item 116).
> This file was 9,671 lines and the review auditing it had to be told not to
> open it whole. The summary, the verdict and the gotchas stay here; the
> narrative of how it was found moved out. Nothing was deleted — the split was
> verified byte-identical.
>
> `make check-build` asserts every item is anchored, no anchor is defined twice,
> every `#item-N` link in the repo resolves, no CLOSED item sits in the priority
> list, every journal is present and linked, and §2 lists every item exactly
> once with its Open list equal to §1 (since 2026-10-13).


## 1. Outstanding now — in priority order

One line each, highest first. **This section is the ground truth for what is
open** — an outstanding item from any other document belongs here too, not only
there. Reasoning and journals are in [section 3](#3-item-detail-and-journals);
closed items stay in [section 2](#2-all-items--summary).

The order is a proposal, not a decree. It puts work that CORRECTS OR PROTECTS
THE RECORD first — a wrong answer about the product costs one bug, but a wrong
answer about the evidence costs confidence in every result built on it — then
correctness defects, then capability gaps, then performance. A broken capability
nothing depends on ranks below a measurement that could mislead someone.

1. **[#178](#item-178)** — The JOP cluster carrier (four i9+ on one board, linked by a mesh) is not made yet: one bitstream serves all four sockets, taking its straps and its UART pins from the PCB's tables, and builds clean in Vivado; the PCB netlist matches pin plan v2, and in the layout each link's lines match in length to 1.1 mm. XDC fixes go back to its designer, and bank VCCO, the speed grade, the ETH1 LED pins, the Ethernet pairs' impedance and what the modules' flash holds stay open. Ranked here because the plan has to settle before the board is made
2. **[#82](#item-82)** — Flash boot has been unbuildable since 2026-03-13; a hardware-verified capability deleted as collateral
3. **[#84](#item-84)** — No MAX1000 configuration fits the 10M08 — single-core overflows it by a third
4. **[#168](#item-168)** — `xc7a100tDbEth` MISSES timing at HEAD: −0.313 ns on its own make flow, which already runs the closure directives (2026-12-10). 13 placer runs over three DB_FPGA presets spread −0.442..+0.207 ns, on [item 163](#item-163)'s stack-cache cone into the microcode ROM address; no directive or pblock fixes it
5. **[#208](#item-208)** — `xc7a100tDbFull` does not place: its GMII RX clock is on a non-clock-capable pin and the preset lacks `rxClkNotClockCapable` (the waiver `xc7a100tDbEth` has)
6. **[#170](#item-170)** — The XC7A100T on the DB_FPGA V5 loses received frames at 1 Gb/s whenever the data toggles -- 28 of 400 random frames, 0 of 400 alternating -- and each loss blacks the receiver out for seconds; TCP fails there. MII at 100 Mb/s (`xc7a100tDbMii`) passes every check, DoAll 68/68. Open: bounding a frame in the MAC so one glitch costs one frame, and a changed TCP echo at 1 Gb/s that passed the stack's checksum
7. **[#179](#item-179)** — A method call and its return cost ~130 cycles — about half of Kfl's cycles, a third of UdpIp's, over a quarter of Lift's — and `idle/direct` is mostly their memory reads. The largest performance lever, and it keeps predictability: on-chip method tables, a hardware call sequencer, inlining at link time ([analysis](analysis/performance-outlook.md))
8. **[#54](#item-54)** — Statics are Kfl's largest stall category (41 %) and no cache touches them. Counted 2026-11-11: the whole region is 1.6-2.3 KB in every image, so one block RAM holds it, worth about 16 % of Kfl's cycles; the SMP design is what is left
9. **[#55](#item-55)** — The core stalls on writes whose result it never uses — about 3.5-5 % of cycles, not the `idle/direct` share first blamed on it, which is reads ([179](#item-179)). Needs read-after-write forwarding and an SMP story
10. **[#64](#item-64)** — `GcStressTest`'s free memory falls **~0.40 bytes/round** on all seven boards measured and never recovers at a minor collection. Since 2026-09-11 the lead is the METRIC, not a leak: `GC.freeMemory()` measures the current semispace gap, which only a flip restores, and the one board that visibly collects shows a flat high-water mark. Two leak candidates are already ruled out: [item 131](#item-131)'s dropped card marks and [item 141](#item-141)'s stray barrier writes
11. **[#206](#item-206)** — On the board, the conservative stack scan keeps dead young objects alive through STALE stack words (uninitialised locals, dead operand slots) and promotes them into tenure, where only a major GC frees them. Seen in GenBarrierTest (one extra `int[16]`); the cost on a real workload is unmeasured -- measure before choosing a remedy
12. **[#167](#item-167)** — REGRESSION: the A-E115FB's minor-GC copy phase is **13.5 % slower** than in August (12.825 ms against 11.300; worst pause 14.96 ms, still inside the 20 ms target). Cause not isolated: settle it with a control build at the August commit, not by reasoning
13. **[#4](#item-4)** — Copy phase — 79-82% of the minor pause and the dominant remaining term
14. **[#39](#item-39)** — The L2 hit path is serial — 3 cycles per hit, 58-61 % of the DRAM access interval. **[50](#item-50) raises the priority of this**: bytecode fill is a sequential burst and improved only 3 % with a 32 KB L2 in front of DDR3, which is what a 3-cycle hit would predict
15. **[#44](#item-44)** — The compute floor C is per-configuration; re-measure it before trusting any per-operation cost
16. **[#32](#item-32)** — UART corruption on seed 871203250 — no longer reachable, pin removed; cause never found
17. **[#5](#item-5)** — The BMB arbiter sets the clock ceiling — FREQUENCY, not core count
18. **[#31](#item-31)** — The BMB arbiter caps TIMING CLOSURE on both FPGA families (not throughput — see 2026-08-18 note)
19. **[#41](#item-41)** — No 8-core DRAM build closes timing, MSHRs or not, and on DDR2 the 4-core misses too: -3.231 / -5.189 ns at 4 / 8 cores, about 2 ns worse than in August
20. **[#67](#item-67)** — `ep4cgx150DbFull` has `useStackCache` off. Its gate, item 14, closed 2026-10-13 — the stack cache is hardware-validated ([item 133](#item-133)) — so turning it on is now a measurement to make
21. **[#3](#item-3)** — Sixteen presets still run classic GC. Safe but slow
22. **[#53](#item-53)** — 4-core Wukong takes `15/6` + `double:java` (64 blocks, DoAll 66/66, 68.5 % LUT). **The preset still does not build at defaults** — threshold needs the 8/12-core data
23. **[#52](#item-52)** — The Java tools hold hand-copied duplicates of the hardware config. Generate them from the preset instead
24. **[#17](#item-17)** — `needs*Compute` predicates understate compute-unit reachability
25. **[#18](#item-18)** — Software/microcode fallback coverage is uneven — 18 of 32 configurables
26. **[#19](#item-19)** — Write the missing `_sw` microcode handlers
27. **[#20](#item-20)** — Decide whether the double group gets microcode at all
28. **[#27](#item-27)** — The `aastore` type check's cost was never measured
29. **[#7](#item-7)** — Root-scan floor: 2.2 / 4.7 / 8.5 ms across SDR / DDR3 / DDR2
30. **[#8](#item-8)** — XC7A100T timing margin is +0.001 ns — one bad run in seven
31. **[#40](#item-40)** — A leaner MSHR entry — each holds a full cache line of write data a read miss never uses
32. **[#42](#item-42)** — Secondary-hit merging is not implemented — a request to a line being filled replays
33. **[#21](#item-21)** — Colorlight i5 is EBR-bound in BRAM-only builds, not logic-bound
34. **[#11](#item-11)** — Application benchmark exists (`java/apps/JbeBench`) — remaining questions it should answer
35. **[#56](#item-56)** — WBNI: derive the hardware config from the application. **JOPizer static profile DONE**; the remaining bulk is a measurement FRAMEWORK (preferably Java) across the hardware set
36. **[#205](#item-205)** — JopSim's stack is bytecode-level: the stale words a conservative stack scan reads (uninitialised locals, dead operand slots, timer values) differ from the board's stack RAM at every minor GC (13-22 slots in GenBarrierTest), so the two keep different dead objects. The GC differential now masks the retention-dependent fields; matching them needs a microcode-accurate stack
37. **[#63](#item-63)** — One unexplained Wukong SDR startup crash in six runs; not reproduced, cause unknown
38. **[#155](#item-155)** — `current-status.md` is past **11,000 lines** (2026-10-13), from the 4,828 item 116 left, and many sections exceed the 100-line split threshold in-file. The consistency guards hold; nothing guards SIZE
39. **[#163](#item-163)** — OPTIONAL: restructure the stack cache's same-cycle rotation decisions (victim selection, the SP-mux decision, the spill-region check) so every cached build gets real timing margin instead of ~0.1 ns. Three steps that only pay together; measured, not done

## 2. All items — summary


Scannable index; the numbered sections below carry the reasoning. Each entry
says what is **verified** versus **asserted**, because several things in this
project have looked fine while being wrong.

**Item numbers are stable IDs, not reading order**, and they are written as
`- **N.**` bullets rather than a Markdown ordered list **on purpose**. An
ordered list renumbers from its first marker when rendered, so a source that
read `12. 13. 14. 15. 16. 23.` displayed as `12..17` — item 23 was invisible and
there were two 17s on the page, one of them fictional. Every `item N` reference
in these docs was wrong for anyone reading rendered Markdown. Keep the bullet
form.

IDs are assigned on creation and then grouped by topic, so the page runs 1-16,
24, 25, ... 23, 26, 27, ... 17-22 ... 21. They are referenced from `bugs-and-issues.md`,
the GC design notes and a good many commit messages, so renumbering would
silently invalidate all of that. Use this to find one:

| # | section | # | section | # | section |
|---|---|---|---|---|---|
| 1-3, 34 | Blocking / correctness | 11 | The measurement gap | 21 | Boards |
| 4-7, 24, 25, 37-40, 42, 50, 51, 53-55 | Performance | 12-16, 23, 26, 27, 52, 56, 57 | Smaller | 17-20, 22, 28 | Compute units |
| 8-10, 31, 32, 33, 35, 58 | Hardware / infrastructure | 29, 30, 36 | Smaller (CI flakiness) | | |

**Closed 2026-08-15/16**, the SMP push: **1** (generational GC on SMP — root
cause was `AlteraSdramAdapter`, not the collector), **2** (`JopIhluGcBramSim`
could not fail), **34** (its SDRAM row), **35** (`AlteraSdramAdapter` had no
simulation coverage), **36** (formal-property CI timeout). Still open and
sharpened by that work: **5**/**31** (the arbiter now sets the CLOCK at each core
count rather than capping the count), **3** (presets lacking `hasCardTable`),
**11** (no application benchmark — still gates the arbiter decision).

### Open

Exactly the items in [§1](#1-outstanding-now--in-priority-order), sorted by ID.

- **[3](#item-3)** — Sixteen presets still run classic GC. Safe but slow
- **[4](#item-4)** — Copy phase — 79-82% of the minor pause and the dominant remaining term
- **[5](#item-5)** — The BMB arbiter sets the clock ceiling — FREQUENCY, not core count
- **[7](#item-7)** — Root-scan floor: 2.2 / 4.7 / 8.5 ms across SDR / DDR3 / DDR2
- **[8](#item-8)** — XC7A100T timing margin is +0.001 ns — one bad run in seven
- **[11](#item-11)** — Application benchmark exists (`java/apps/JbeBench`) — remaining questions it should answer
- **[17](#item-17)** — `needs*Compute` predicates understate compute-unit reachability
- **[18](#item-18)** — Software/microcode fallback coverage is uneven — 18 of 32 configurables
- **[19](#item-19)** — Write the missing `_sw` microcode handlers
- **[20](#item-20)** — Decide whether the double group gets microcode at all
- **[21](#item-21)** — Colorlight i5 is EBR-bound in BRAM-only builds, not logic-bound
- **[27](#item-27)** — The `aastore` type check's cost was never measured
- **[31](#item-31)** — The BMB arbiter caps TIMING CLOSURE on both FPGA families (not throughput — see 2026-08-18 note)
- **[32](#item-32)** — UART corruption on seed 871203250 — no longer reachable at HEAD, CI pin REMOVED; cause never found
- **[39](#item-39)** — The L2 hit path is serial — 3 cycles per hit, 58-61 % of the DRAM access interval
- **[40](#item-40)** — A leaner MSHR entry — each holds a full cache line of write data a read miss never uses
- **[41](#item-41)** — No 8-core DRAM build closes timing, MSHRs or not; on DDR2 the 4-core misses too (2026-10-12)
- **[42](#item-42)** — Secondary-hit merging is not implemented — a request to a line being filled replays
- **[44](#item-44)** — The compute floor C is per-configuration; single-core latency decompositions need C re-measured
- **[52](#item-52)** — The Java tools duplicate the hardware config by hand — three stale copies found while documenting item 51
- **[53](#item-53)** — The 8 KB method cache default broke 4-core Wukong SMP fit — resolved to `15/6` + `double:java` (hardware-validated); the preset itself is still unfixed
- **[54](#item-54)** — Statics are Kfl's largest stall category (41 %) and no cache touches them
- **[55](#item-55)** — The core stalls on writes whose result it never uses — about 3.5-5 % of cycles, not the `idle/direct` share first blamed on it
- **[56](#item-56)** — WBNI: derive the hardware config from the application. JOPizer static profile done; the measurement framework is the bulk
- **[63](#item-63)** — One Wukong SDR startup crash in six runs, not reproduced — recorded so a second sighting is not treated as the first
- **[64](#item-64)** — `GcStressTest`'s free memory declines ~0.40 B/round on all seven boards measured; since 2026-09-11 the suspect is the metric, not a leak
- **[67](#item-67)** — `ep4cgx150DbFull` runs with `useStackCache = false`; the original had it true. Item 14 has closed, so turning it on is now a measurement to make
- **[82](#item-82)** — **Flash boot has been unbuildable on BOTH boards since 2026-03-13** — a working, hardware-verified capability removed as collateral by a refactor (OPEN)
- **[84](#item-84)** — No MAX1000 configuration is known to fit — a 1- or 2-core 10M08 setup is wanted (OPEN)
- **[155](#item-155)** — Item 116's split decayed — past 11,000 lines by 2026-10-13 — and nothing guards section size
- **[163](#item-163)** — OPTIONAL: restructure the stack cache's same-cycle rotation decisions for timing margin
- **[167](#item-167)** — REGRESSION: the A-E115FB's minor-GC copy phase is 13.5 % slower than in August
- **[168](#item-168)** — `xc7a100tDbEth` misses timing on a core path (−0.313 ns at HEAD, with the closure directives); the fix is item 163's
- **[170](#item-170)** — the XC7A100T on the DB_FPGA V5 loses received frames at 1 Gb/s when the data toggles, and each loss blacks the receiver out
- **[178](#item-178)** — The JOP cluster carrier's mesh builds clean as one bitstream for all four sockets, and its PCB netlist matches the plan; questions stay open before it is made
- **[179](#item-179)** — A method call and its return cost ~130 cycles, about half of Kfl's; `idle/direct` is mostly their memory reads
- **[205](#item-205)** — JopSim's stack is bytecode-level; the stale words a conservative scan reads differ from the board's at every collection
- **[206](#item-206)** — the board's conservative stack scan promotes dead young objects through stale stack words; cost unmeasured
- **[208](#item-208)** — `xc7a100tDbFull` does not place: GMII RX clock on a non-clock-capable pin, no waiver

### Closed

Marked closed in the heading or here, sorted by ID.

- ~~**[1](#item-1)**~~ — Generational GC is unsound on SMP — RESOLVED (2026-08-15
- ~~**[2](#item-2)**~~ — `JopIhluGcBramSim` cannot fail — CLOSED 2026-08-16
- ~~**[6](#item-6)**~~ — Major GC constant unexplained — LARGELY FIXED 2026-08-06, 2.6-3.2x
- ~~**[9](#item-9)**~~ — Pico USB-Blaster needs a level shifter (74LVC8T245 or 2x 74LVC2T45)
- ~~**[10](#item-10)**~~ — pico-usb-blaster protocol bug — low-level shift works, Quartus handshake does not
- ~~**[14](#item-14)**~~ — Stack cache SDRAM integration — **CLOSED 2026-10-13**, done as [item 133](#item-133): per-core regions, bounded, flushed on halt; `DoAll`, `DeepAll` and `ThreadAll` on the Wukong's DDR3 and SDR
- ~~**[15](#item-15)**~~ — `GcPauseTest` on the Wukong boards — never run — DONE
- ~~**[16](#item-16)**~~ — Colorlight i5 SDRAM ("stage 2" of that board's bring-up — unrelated to
- ~~**[22](#item-22)**~~ — Five `_sw` handlers exist but do not work — RESOLVED. It was two
- ~~**[23](#item-23)**~~ — `f_multianewarray` handles exactly 2 dimensions — FIXED
- ~~**[24](#item-24)**~~ — The evacuation trade is untested at larger object sizes
- ~~**[25](#item-25)**~~ — Two loose ends from the GC work — DONE 2026-08-06
- ~~**[26](#item-26)**~~ — Reference arrays carry no element class — FIXED
- ~~**[28](#item-28)**~~ — `DoAll` dies at `CollectionTest` on the Wukong — FIXED
- ~~**[29](#item-29)**~~ — ~~`BytecodeFetchStage: JumpTable integration` is flaky in CI~~ — **FIXED** (X-state)
- ~~**[30](#item-30)**~~ — ~~`JopJvmTestsBramSim` — the CI baseline job — intermittently dies~~ — **FIXED** (X-state)
- ~~**[33](#item-33)**~~ — `AlteraLpm.createRam` discarded the debug stack-RAM address
- ~~**[34](#item-34)**~~ — 4-CORE STATUS after the fetch-stall fixes — the SDRAM row is
- ~~**[35](#item-35)**~~ — `AlteraSdramAdapter` has NO simulation coverage — DONE
- ~~**[36](#item-36)**~~ — The `stall freezes jpc, jinstr and the dispatch address` formal
- ~~**[37](#item-37)**~~ — The method cache dominates real memory traffic — CLOSED 2026-11-11: since [51](#item-51)'s 8 KB default, bytecode fill is 3-6 % of stall, re-measured at HEAD
- ~~**[38](#item-38)**~~ — ANSWERED: stall share is 34-55 % — Measure DoApp's memory-stall fraction — decides between items 37, 39 and 5/31. Where that 34-55 % GOES was then measured on hardware in [50](#item-50)
- ~~**[43](#item-43)**~~ — Colorlight i5 SDRAM "regression" — FALSE ALARM, my own documented trap
- ~~**[46](#item-46)**~~ — ~~`formal-verification` fails intermittently~~ — **ALREADY FIXED** 2026-08-15 (`6bce639b`, formal timeout 300→900 s)
- ~~**[47](#item-47)**~~ — ~~A push cancelled the nightly scheduled CI run~~ — **FIXED** (concurrency group)
- ~~**[48](#item-48)**~~ — ~~No runtime reset: the FPGA had to be reprogrammed before every download~~ — **DONE** (UART escape + button)
- ~~**[49](#item-49)**~~ — ~~The UART divided the clock by an integer, so the baud was only right on lucky clocks~~ — **FIXED** (`UartBaudTick`)
- ~~**[50](#item-50)**~~ — Memory-stall profile on real memory, on hardware — DONE. Four boards, plus the dual-system run: the L2 as built is worth 3-5 %
- ~~**[51](#item-51)**~~ — Method cache — **CLOSED 2026-08-23. DEFAULT 8 KB/64 blocks, +35 % Kfl / +27.7 % UdpIp on four boards** (DDR2, SDR, DDR3; Quartus/Vivado/nextpnr). Fragmentation, not capacity. Both design options it left open were measured away; the remainder became [54](#item-54) and [55](#item-55)
- ~~**[57](#item-57)**~~ — The XDC/QSF generators exist and nothing uses them — DONE 2026-08-31; every board reads generated constraints, and the tracked files are now ConstraintDriftTest's oracles
- ~~**[58](#item-58)**~~ — `source` inside an XDC was silently ignored by Vivado — **CLOSED 2026-10-12**: the GMII constraints are generated and the shared files deleted
- **[12](#item-12)** — ~~`LongComputeUnitConfig` has no enable flag for its base 64-bit ALU~~ — CLOSED 2026-12-09: `withAdd` (ladd/lsub/lneg) and `withLcmp` (lcmp), set from `needsLongAdd`/`needsLongCmp`; the LCMP compare is no longer built where lcmp is microcode (63 of 74 configs). Gating the adder found item 17's cause: `lneg_sw` falls into `ladd_hw`'s `sthw CU_LADD`, so the adder stays on every preset. Guard: `LongAluFlagTest`, `MicrocodeCuReachabilityTest`
- **[13](#item-13)** — ~~`java/apps/Small` `make clean` deletes `HelloWorld.jop`~~ — CLOSED 2026-12-09: each Small app builds in `work/$(APP_NAME)`; `clean` removes only that, its `.jop` and JOPizer's side files, and `clean-all` (used by `java/Makefile clean`) removes the directory. Guard: `.github/scripts/check-app-clean.sh` (`make check-build`)
- **[45](#item-45)** — ~~ONE unidentified register is read before it is written; the other ~401 look benign~~ — CLOSED 2026-12-08: no register, and Verilator does not discard Mem init. `BytecodeFetchStageTest` never drove `gcStop` (added by item 165; with X-state randomised it started high on about half the seeds and dispatched `sys_gcstop`), and its JBC write port took a random write at time zero (SpinalSim's `--x-initial-edge` clocks the undriven port once before the test sets any input). The test now drives every input it finds in `io` and loads the RAM it reads through the write port; no RTL change. Guard: `BytecodeFetchStageTest` "JumpTable integration from any power-up state (item 45)"
- **[59](#item-59)** — ~~the Colorlight i5 SDRAM build does not meet timing~~ — WITHDRAWN, it passes. I read the wrong line
- ~~**[60](#item-60)**~~ — Everything generated belongs under `build/<config>/` — DONE 2026-09-04: boards finished 2026-08-31, but the legacy path stayed the DEFAULT in both trees for four more days; both branches now deleted and guarded
- ~~**[61](#item-61)**~~ — FIXED 2026-08-24 — no app in `apps/Small` built from clean; the runtime is now bulk-compiled and the app named
- **[62](#item-62)** — ~~`JopFloatCuBramSim` reads a microcode variant that does not exist, so it has never run~~ — CLOSED 2026-11-05: retired; the float CU runs DoAll on the standard microcode, `JopConfigJvmTestsSim ep4cgx150HwFloat` 68/68
- ~~**[66](#item-66)**~~ — The EP4CGX150's Ethernet/VGA/SD was lost in migration `8641942` — **preset written back 2026-08-25, pin-identical to the historical project, 15,270 LE, all clocks MET.** Found a dead `"eth"` vs `"ethernet"` predicate that had silently dropped every `set_clock_groups`
- **[65](#item-65)** — ~~Both SD exercisers fail on hardware~~ — CLOSED 2026-11-01: SdNative wrote inside NWR, SdSpi moved MOSI with SCLK, the SPI exerciser sent no idle byte before a command and gave up early; both pass on a cold card
- **[68](#item-68)** — ~~EP4CGX150 Ethernet: link comes up at 1 Gbps but NO packets move~~ — **FIXED** 2026-10-12: two causes. `BmbMemoryController` re-latched every I/O read after its strobe, so the MAC's pop-on-read RX register reached the CPU one word late (every board; Wukong A/B). And on the EP4CGX150 the generated SDC named `e_rxc` in a clock group but never created it: the receive domain went untimed and its placement failed hold by -1.763 ns. ping, UDP, TCP, DHCP and DNS on both GMII boards
- ~~**[69](#item-69)**~~ — `DoAll` died at `FloatTest` on `wukongFull`. NOT because `"*" -> "hw"` forced hardware for `frem` (it could not — `frem` was absent from the registry): the wildcard drove `SUPPORT_FLOAT` false, which dropped the SoftFloat library `frem` runs in. FIXED 2026-08-31
- **[70](#item-70)** — ~~UART baud is stated in THREE places that disagree — preset override, a 2 Mbaud default, and 12 Makefile constants~~ — CLOSED 2026-12-08: every flow reads the rate from its build's summary (`fpga/scripts/summary_baud`, items 125/126); `colorlight-i5`, the last board with its own `BAUD := 1000000` and download target, now takes download/monitor/reset from `console.mk`. Guard: `check-console-baud.sh` (no board keeps its own console; the exception list is empty)
- **[71](#item-71)** — All three EP4CGX150 **BRAM** presets missed timing at 80 MHz; the BRAM read-data path will not close there — FIXED by reclocking, `hw_verify` now refuses violated bitstreams
- **[72](#item-72)** — `JopTopVerilog` gave every FPGA build the SERIAL microcode regardless of the config's boot mode — FIXED
- ~~**[74](#item-74)**~~ — item 69's scope was too narrow: `"float" -> "hw"` hits the `frem` trap too, not just `"*" -> "hw"` — and `frem` is absent from the bytecode table
- ~~**[80](#item-80)**~~ — `PerfCounterVerifySim` fails on an unassigned ICU register — pre-existing, confirmed by bisect
- **[73](#item-73)** — ~~`ep4cgx150DbVgaDma` misses by −1.011 ns on SDRAM command-FIFO arbitration between the core and the VGA DMA~~ — CLOSED 2026-12-09: `BmbSdramCtrl32` registers its BMB command on every Altera SDR build; VgaDma meets on 5 of 5 seeds (+0.170..+0.545 ns, against −0.950..+0.035), `ep4cgx150Serial` no worse; one cycle per transaction (Kfl −3.1 %). CYC5000 DoAll 68/68 on the board with it. Guard: `SdramCommandRegisterTest`
- **[75](#item-75)** — ~~`ep4cgx150HwMath` generates byte-identical RTL to `ep4cgx150Serial` — a preset that expresses nothing, with a test that passes trivially~~ — CLOSED 2026-12-08: fixed 2026-08-26 (619b844d) and never closed: the preset takes the whole integer group in hardware (`int -> hw`, so `imul` too) and its Verilog differs from Serial's by the multiplier; `JopConfigTest` asserts what it ADDS. Guard: `JopConfigTest` "ep4cgx150HwMath differs from its base"
- **[94](#item-94)** — Nothing generates into the source tree any more (CLOSED)
- ~~**[95](#item-95)**~~ — The README advertises 13 simulation commands; CI watched a different set, and the gap is where four broken sims were hiding — **CLOSED: CI executes the README itself**
- ~~**[96](#item-96)**~~ — `JopCoreWithSdramSim` stalls — WITHDRAWN 2026-08-30, never a bug: the cycle budget was 19x short, and the three-PC steady state was a slow boot seen through a narrow window
- ~~**[97](#item-97)**~~ — `JopSmpBramSim` runs 100 M cycles, both cores boot, then fails its own `GC test start` check
- ~~**[98](#item-98)**~~ — `JopInterruptSim` fires 2 of 5 interrupts — deterministic, reproduced twice
- ~~**[99](#item-99)**~~ — `JopDebugProtocolSim` NPEs during **elaboration** — `JopCluster.gcRootRamAddr()` is null
- ~~**[100](#item-100)**~~ — The EP4CGX150's intermittent level-shifted Pico cable — **CLOSED 2026-10-15**: a Pico cable on the pico-usb-debug-jtag carrier reads 30/30 single-try and configures 10/10; the old cable-or-plug confound died with that Pico
- **[101](#item-101)** — ~~every hardware record before 2026-08-26 was taken when the declared clock could differ from the silicon~~ — LARGELY RESOLVED 2026-08-31
- **[102](#item-102)** — ~~the bitstream depends on a `.jop` it does not contain~~ — CLOSED 2026-12-08: the generator records the image it embeds (`rtl/embedded-image.mk`, from one `embedsImage` predicate that also gates the BRAM preload); `fpga/app.mk` builds the .jop before the RTL for every preset but makes it an input only when recorded, through a copy keyed on content because `java all` relinks every app on every call. Before, EVERY build of every preset regenerated and refitted, and ep4cgx150BramGc's stamp named the wrong app. Guard: `check-bitstream-prereqs.sh` (in `make check-build`), `EmbeddedImageTest`
- **[103](#item-103)** — ~~the A-E115FB's JTAG bank is not 3.3 V~~ — CORRECTED 2026-10-13: VTREF is 3.3 V, the JTAG pins run at 2.5 V, and a bare Pico is fine either way
- ~~**[108](#item-108)**~~ — README's 16-core claim rested on figures README itself withdrew — **CLOSED 2026-10-13**: the README and the board doc state the validated 12 and that 16 does not fit
- **[104](#item-104)** — ~~the generators restate board facts as literals~~ — CLOSED 2026-12-08: the board clock's port is `BoardDesign.clockPort` (from `Manufacturer.explicitClockPort`) and its constraint `TimingConstraints.boardClock`, which the XDC now writes; I/O standards are `hw.IoStandard` on the board, resolved per port by one lookup (`PinResolver.ioStandard`) for QSF, XDC and LPF, and Quartus's device-wide standard is the FPGA board's; the PLL clocks were already the design's PLL's (item 173). Generated constraints and RTL byte-identical for 27 presets. Guard: `ConstraintFactsTest`
- **[105](#item-105)** — ~~assembly navigation assumes the first board is the FPGA~~ — CLOSED 2026-12-08: the `boards.head` reads had gone with a87ea06e (2026-10-10), untested; `uart=` now requires the part's TXD/RXD to resolve through the assembly, takes `<system>:<part>`, and refuses two systems on the same balls (`wukongDualIndependent uart=J11_UART` put both on A5/A4). Guards: `AssemblyOrderTest`, `UartPartOverrideTest`
- **[106](#item-106)** — ~~the device map is keyed by raw strings in three places~~ — CLOSED 2026-12-08: every lookup goes by TYPE — `DeviceTypes.nameOf`, `devicePinOf`/`hasDeviceOf` on JopCore and JopCluster, `uartOnly` and `replaceDevice` in JopConfig; there were 23 sites, not 3, and the UART pin wiring in JopCore, JopCoreWithSdram, JopCluster and JopTop was among them (a UART named otherwise left its RX pin undriven). Guard: `DeviceNameTest`
- **[107](#item-107)** — ~~`alchitry-au`'s bitstream has no prerequisite on its project~~ — CLOSED 2026-12-08: `bitstream: project`, `project: $(GEN_STAMP) $(MIG_XCI)`, and the MIG is a file target; alchitry-au-ddr3-test had the same shape and the A-E115FB's .sof did not depend on its DDR2 .qip, both fixed; cyc5000-sdram and max1000 were not racy. Guard: `check-bitstream-prereqs.sh`, part 2 (every board's `all`)
- **[109](#item-109)** — ~~`wukongFull` has never been rebuilt since the frem fix~~ — CLOSED 2026-08-31, DoAll 66/66
- **[110](#item-110)** — ~~three corpora have never been reviewed~~ — CLOSED 2026-12-03: reviewed by boundary in sixteen rounds; the last seven (B10-B16) filed items 181-192, and B12 found no live defect
- ~~**[111](#item-111)**~~ — checks that cannot fail, and checks that never ran — **CLOSED 2026-09-04**
- **[112](#item-112)** — ~~`ConstraintDriftTest` covers 2 presets of 46 — the strongest check in the tree, at 4 % coverage~~ — CLOSED 2026-12-08: 54 of 57 presets are diffed (pins, I/O standards, clocks) against tracked files, board references and restored hand-written projects, with board-name mappings a test holds to their oracles; all 55 presets that generate constraints are snapshotted. Guard: `ConstraintDriftTest`, `ConstraintSnapshotTest` (`jop.config`)
- **[113](#item-113)** — ~~`cold-check` covers 3 boards of 12, and the primary board is not one of them~~ — CLOSED 2026-12-09: 12 flows (EP4CGX150, Wukong DDR3 and SDR, A-E115FB DDR2, i5, i9+, CYC5000, MAX1000, Au, three exercisers), each cold-built on one of 3 clones up to stubbed vendor tools that check every file the real tool would read; its first run found the Wukong SDRAM exerciser could not build cold. Guard: `make cold-check` (`.github/scripts/cold-check.sh`)
- **[114](#item-114)** — ~~hardware evidence is discarded after every run~~ — WITHDRAWN 2026-08-31, it never was
- **[115](#item-115)** — ~~every simulation reports `Elaboration failed (2 errors)` and then succeeds; pre-existing, deterministic, unexplained~~ — CLOSED 2026-12-09: SpinalHDL's first pass refused registers nothing assigns in that configuration (`IntegerComputeUnit.resultReg` without hardware multiply or divide; LruCacheCore's four registers without fill), which the traced restart only warns about; tagged `allowUnsetRegToAvoidLatch`. ep4cgx150Serial Verilog byte-identical; DoAll 68/68 at 44,477,651 cycles with no banner; `JopSmpDdr3Sim`, which did not elaborate at all, fixed. Guard: `FirstPassElaborationTest` (`jop.sim`)
- **[116](#item-116)** — ~~`current-status.md` is 491 KB and cannot be read~~ — DONE 2026-08-31
- ~~**[118](#item-118)**~~ — a CANCELLED nightly is silent; a failed one is not — **CLOSED 2026-09-04**
- **[117](#item-117)** — ~~nothing prevents a preset that no flow selects~~ — CLOSED 2026-12-09: every name `resolveBase` accepts must be named by a flow or listed in `docs/measurement-presets.md`; the audit found 23 unlisted, not 7, now a "Presets driven by hand" table. Guard: `PresetSelectionTest`
- **[119](#item-119)** — ~~the object handle layout has no single definition and no coverage~~ — CLOSED 2026-12-08: `jop.memory.HandleLayout` is the one definition; the RTL uses it, `ConstGenerator` writes it into Const.java as `HANDLE_*` (GC, System, JVMHelp and JopSim read those), the microcode includes `asm/src/handle.inc`, which `HandleLayoutTest` holds to it; System.java's disconnected copy is gone and `OFF_MEM` has word 7 instead of sharing the grey link's; word 0 is a `require`, not a parameter. HandleLayoutTest 7/7 red then green; microcode and Verilog identical, DoAll 68/68 at the same cycle count
- **[120](#item-120)** — ~~`Const.java`'s dependencies omit every file that decides an I/O address~~ — FIXED 2026-08-31
- **[121](#item-121)** — ~~absent devices collapse to one address, and the HAS_* flags guarding them are never read~~ — CLOSED 2026-12-08: an absent device is at `IO_ABSENT` (0x80-0x8F), a block the allocator never hands out, where it shared 0x80 with whatever a full I/O space put there; Const.java finds each device by TYPE, not name (a VGA DMA named "vga" had no address); per-type `HAS_*` flags gate every driver (`getInstance()` null, `EthDriver.init()` false); JopSim's dead `IO_STATUS2`/`IO_UART2`/`IO_USB` aliases gone. Guard: `IoAllocationTest`
- **[122](#item-122)** — ~~`JopCore` and `ConstGenerator` run the I/O allocator over different device sets~~ — CLOSED 2026-12-08: one allocation per build (`JopConfig.ioAddressMap`), handed to every core as `JopCoreConfig.ioBases` and written into Const.java; the order is size then name, not hash order; a two-system build with different devices was placing them differently. Only `xc7a100tDbFull` moves (SD Native and VGA text swap 0xB0/0xC0). Guard: `IoAllocationTest`
- **[123](#item-123)** — ~~the `frem` hole is wider than `frem`~~ — FIXED 2026-08-31; `l2f` and `f2l` registered
- ~~**[127](#item-127)**~~ — the boundary review — **COMPLETE 2026-09-02: nine boundaries, nine with findings**
- ~~**[128](#item-128)**~~ — an array-cache hit skipped the bounds check, so out-of-range READS returned adjacent memory — **FIXED 2026-09-01**
- ~~**[129](#item-129)**~~ — `arraylength` had no null check — FIXED 2026-09-05, one condition in `BmbMemoryController`; DoAll 68/68 on all three boards, costs ~5.6 MHz on the i5 (still PASS at 40)
- **[124](#item-124)** — ~~on Altera the microcode comes from the `.mif`, and one call site decides which variant~~ — CLOSED 2026-12-08: settled by quartus_map 25.1 — Quartus resolves an `LPM_FILE` literal against the project and each SEARCH_PATH directory as a relative path, never by basename, so a wrong literal never became the serial `.mif`, but the repo-root SEARCH_PATH made a nested checkout load its parent's `.mif` with exit 0; the path is now the boot mode's for every LPM core and every `generate` caller (no default, `MifPathOverride` gone), checked against the real project directory and printed in the summary; generated projects carry no SEARCH_PATH; board-flow Verilog byte-identical. Guard: `MicrocodeVariantTest`
- **[125](#item-125)** — ~~`run_bench` hardcodes the baud per board and can address the wrong board~~ — CLOSED 2026-12-08: `run_bench` takes a preset; the unit, bitstream, probe and console come from the build (`HwVerifyDescriptorMain`, as `hw_verify`), the rate from its summary through `summary_baud` (as `console.mk`), the port from `usb_serial_map --by-id`; no port path, VID:PID or rate of its own; `--dry-run`, `--system`; `hw_verify`'s descriptor keeps per-system keys. Guard: `check-run-bench.sh` (13 checks, in `make check-build`)
- **[126](#item-126)** — ~~the baud derivation is never exercised by its own guard~~ — CLOSED 2026-12-08: one reader, `fpga/scripts/summary_baud` (`console.mk` and `run_bench`), takes the first word after the label, selects `[SYSTEM]` instead of the first system, and refuses a non-number; `download.py`/`monitor.py` have no default rate or port. Guards: `ConsoleBaudDerivationTest` (every preset's real summary through make's BAUD = the config's rate, per system) and `check-console-baud.sh` (every board's flow against real generated summaries)
- **[130](#item-130)** — ~~`JopTop` silently overrides four `memConfig` fields the preset declares~~ — CLOSED 2026-12-03: the overrides live in `JopConfig.builtCoreConfig`, which the RTL, `ConstGenerator` and the harnesses all read; `ep4cgx150DbFull` no longer declares the burst length and spill region it was never built with (RTL identical); the build summary reports the stack cache as built, on the 22 builds it omitted; `PresetIsBuiltTest` guards both
- ~~**[131](#item-131)**~~ — the card-table clear-all dropped every concurrent mark — **FIXED and hardware-validated 2026-09-02**
- ~~**[132](#item-132)**~~ — the card-table read port is stolen by any write, and the invariant that makes that safe is deliberately broken elsewhere — **RTL half FIXED 2026-09-11; the STW half is [item 158](#item-158)**
- **[133](#item-133)** — ~~stack cache: stack walkers served from the spill region~~ — CLOSED 2026-10-02, every arm hardware-validated
- ~~**[136](#item-136)**~~ — a String LITERAL had no valid `OFF_TYPE`, so `instanceof String`, `(String)` and `String[]` stores all failed — **FIXED 2026-09-03**
- ~~**[137](#item-137)**~~ — the `<clinit>` interpreter — FIXED 2026-09-04 (`a6d428b`), scaffolding removed 2026-09-05: 107 dead lines and 7,784 bytes out of every image
- **[138](#item-138)** — ~~the class-struct layout is restated in four languages and one field has no name at all~~ — CLOSED 2026-12-08: `jop.memory.ClassLayout` is the one definition of the image header, the class header and the special-pointer block; `ConstGenerator` writes it into Const.java (header word 1 is `CLASS_STATICS`), the runtime and JopSim read the names, JOPizer fills the class header and the special block by name and its six dead constants are gone, the microcode includes `asm/src/class.inc`; `RAM_CP` is checked against `jvm.asm`'s declaration order. ClassLayoutTest 7/7; microcode identical, DoAll 68/68. Found on the way: JOPizer packs string literals as handles, a copy of the handle layout item 119 missed, now checked at link time
- ~~**[139](#item-139)**~~ — `JopCoreWithCacheTestHarness` built no card table, so `JopCardMarkSim` could not elaborate — **FIXED 2026-10-13**: one shared helper wires it in both harnesses, `CARD OK`, and CI runs it
- ~~**[140](#item-140)**~~ — `make -C java/apps/<X>` did not rebuild JOPizer, so a LINKER change silently did not take effect — **FIXED 2026-09-04**
- ~~**[141](#item-141)**~~ — the GC write barrier pushed references BELOW `mem_start` onto the grey list — **FIXED 2026-09-03**
- ~~**[144](#item-144)**~~ — The Java tools were config-dependent because javac inlines `Const` — DONE 2026-09-05: JOPizer reads its four values at runtime and is now built once into `build/java/tools`; JopSim stays per-config on purpose
- **[142](#item-142)** — ~~the linked image's `<clinit>` ORDER is decided by hash iteration order~~ — CLOSED 2026-12-09: `OldClinitOrder.findOrder()` takes the ready class whose name sorts first (dependencies first, then by name), so the table depends only on the classes and their dependencies; a superclass `<clinit>` is now a dependency of its subclass (JLS 12.4.2); `-Djop.clinit.tiebreak=reverse` gives the opposite tie-break to probe the analysis. Every image's table reordered and no dependency set changed; DoAll 68/68 in JopSim under both tie-breaks and on the RTL at an unchanged 44,477,651 cycles. Guard: `.github/scripts/check-clinit-order.sh` (CI, baseline DoAll entry)
- **[143](#item-143)** — ~~`setsid` + process-group kill leaks the serial-holding child, which later looks like dead hardware~~ — CLOSED 2026-12-09: the leak needs job control (setsid forks, `$!` exits, `kill -TERM -$!` gets ESRCH); `fpga/scripts/run_session.py` runs a console command in its own session and stops all of it, and `hw_verify` uses it. Guard: `check-console-session.sh`
- **[146](#item-146)** — ~~64 simulations built a Verilator model without the X-state defence, and one of them flaked CI~~ — **FIXED**
- **[147](#item-147)** — ~~The nightly GC sim ends when the heap exhausts, so making the program SMALLER made it slower until it blew CI's 90-minute wall~~ — **FIXED**
- **[148](#item-148)** — ~~The A-E115FB's Pico blaster failed and the board is powered off, so DDR2 has no hardware coverage~~ — **BACK** 2026-10-12 on the Terasic: DoAll 68/68 and Ethernet at 1 Gb/s.
- **[149](#item-149)** — ~~Nine Vivado targets read TRACKED constraints, including the DB V5 flagship; item 57 claimed the opposite~~ — CLOSED 2026-12-09: every JOP Vivado flow reads only its generated XDC (Wukong DDR3/SMP/SDR/SDR-SMP, i9+, Alchitry Au), with timing identical or better in 8 before/after builds; the 11 tracked reads left are declared per board:target (9 by design, 2 gap: `wukong_dual.xdc`, and the Au flash flow blocked by item 82). Guard: `check-generated-deps.sh` (constraint section)
- **[150](#item-150)** — ~~Four test apps and `JopIhluGcBramSim` are executed by nothing, and items 2, 23, 24 and 26 cite them as evidence~~ — CLOSED 2026-12-09: `JopIhluGcBramSim` already ran in CI (item 197); `ArrayCastTest` runs as a JopSim/RTL differential in CI wanting `ARRAYCAST OK 36 checks`; `MultiDimTest` and `GcObjSizeTest` run in JopSim through `jopsim-gc` (README step 3d) wanting `MULTIDIM OK 10 checks` and `OBJSIZE OK 5 rows` (32 MB), too long for the RTL in CI; each verdict carries its count. Guard: CI "JopSim against the RTL (array casts)", `make -C java jopsim-gc`
- **[151](#item-151)** — ~~`XdcGenerator` produces WRONG constraints for the DB V5: console TX/RX crossed and `resetn` missing~~ — **FIXED**
- **[153](#item-153)** — ~~The Alchitry Au V2's tracked XDC contains no `create_clock`, so its top-level `clk` may be entirely unconstrained~~ — CLOSED 2026-12-09: auSerial's flow reads the generated XDC; `no_clock` 197 → 0 and unconstrained endpoints 491 → 0. The board still misses timing inside the core (−0.145 ns, −0.258 at HEAD), filed as item 203. Guard: `check-generated-deps.sh`, `BoardClockDomainTest`
- **[154](#item-154)** — ~~JopSim cannot run any image~~ — CLOSED 2026-11-11: it answers `IO_MEM_SIZE` and counts microseconds from its own start, and CI runs HelloWorld in it (`make -C java jopsim-hello`, README step 3b)
- **[156](#item-156)** — ~~two attached boards could not be programmed, and nothing noticed~~ — FIXED 2026-09-11
- **[157](#item-157)** — ~~The stop-the-world leak detector is never incremented~~ — FIXED 2026-09-14: `IO_GC_MUTATOR` counts it in hardware
- **[158](#item-158)** — ~~Stop-the-world has no acknowledgement~~ — FIXED 2026-09-14: `IO_GC_HALTED` + a grant rule; haltLeak 5213 → 0
- **[159](#item-159)** — ~~No asynchronous clock groups in the generated SDR XDC; a 2:1 clock ratio was hiding it~~ — CLOSED 2026-12-09: `XdcGenerator` declares the board clock's domain asynchronous for every Xilinx design (one group, naming only `sys_clk`); the hand-written `wukong_sdr_cdc.xdc`/`sdr_cdc.xdc` are deleted; DB V5's 31 `clk_pll_i → sys_clk` crossings are no longer timed as synchronous. Guard: `BoardClockDomainTest`
- **[160](#item-160)** — ~~RT threads could not be constructed, and the scheduler had never run~~ — CLOSED 2026-10-02, ThreadAll 3/3 on hardware
- **[161](#item-161)** — ~~a core parked in `cpux_loop` occasionally leaves it early when a GC halt lands~~ — CLOSED 2026-10-07: a read command held through the flush stall, confirmed on hardware
- **[162](#item-162)** — ~~the stack cache's spill-region detection is the Wukong DDR3's critical path~~ — CLOSED 2026-10-03, the Wukong SDR closes timing at 100 MHz
- **[164](#item-164)** — ~~the single-core Wukong SDR does not run at 80 MHz, although every timing constraint is met~~ — CLOSED 2026-10-10: the clock IP gave the SDRAM a different frequency from the logic
- **[165](#item-165)** — ~~a GC halt stops a core only at its next memory access, so a collection can run while another core executes, and without a stack cache corrupt that core's locals~~ — CLOSED 2026-11-12: a halted core stops at its next bytecode boundary (`sys_gcstop`) and is acknowledged only once stopped; on the EP4CGX150 at 8 cores the unfixed control computed 51 wrong sums, the fixed build none in 3 runs, and `SmpGcTest` passed 3 of 3
- **[166](#item-166)** — ~~EP4CGX150 Ethernet at 1 Gb/s loses frames~~ -- **WORKED AROUND** 2026-10-12: extra RX_CLK edges when six or more RXD lines rise together (a hardware limit; no PLL can take the pin), so both EP4CGX150 presets run MII at 100 Mb/s, verified clean on the DB_FPGA V4 and V5
- **[169](#item-169)** — ~~stray bytes in the serial-boot handshake shift the microcode stack, and the checksum leak then overwrites the constant table~~ — CLOSED 2026-10-28: the loader's stack is balanced, test-first (`SerialBootStackTest`); the i5 boots cleanly through 10 and 20 stray bytes
- **[171](#item-171)** — ~~NetTest's TCP echo never serves again after a connection that does not close cleanly~~ — CLOSED 2026-10-31: every pool slot serves a client, aborted connections are released, silent ones dropped after 30 s; `net_echo_check.py`
- **[172](#item-172)** — ~~Parts.scala named every Artix-7 at speed grade -1, and three Vivado boards build -2~~ — CLOSED 2026-10-28: a part lists its grades with the slowest as default, each board sets its own; `FpgaPartTest`
- **[173](#item-173)** — ~~generic JOP, hardware support and one lab's setup are not separated~~ — CLOSED 2026-11-03: the setup is `setup/`, the hardware layer `hardware/` -- an sbt project that does not depend on JOP, so the compiler holds the direction -- and JOP `spinalhdl/`; `check-setup-layer.sh`, `check-generated-deps.sh`
- **[174](#item-174)** — ~~every JOP image has the same MAC and IP, so two boards cannot share the LAN~~ — CLOSED 2026-10-31: board instances give each unit on the LAN its own MAC and hostname, and NetTest takes a DHCP lease; `InstanceTest`
- **[175](#item-175)** — ~~the i5's Fmax moved with unrelated logic: yosys gives ABC9 no block-RAM clock-to-out~~ — CLOSED 2026-11-02: both i5 board flows read a DP16KD model with one; `colorlightDbI5Sdram` 41.61 -> 48.98 MHz; `check-ecp5-bram-timing.sh`
- **[176](#item-176)** — ~~`JopTopBramSim` hangs in `GC.init` under a green CI walk-through, and no `JopConfigBramSim` variant can build~~ — CLOSED 2026-11-05: `builtCoreConfig` built every BRAM system as SDR, so the Wukong BRAM read 8192 of its words; one `builtMemType` answers now, the README sims and their runner need a `PASS:` line, and `runSim` infers its memories; and the image loader refuses a program its memory cannot hold, where it truncated DoAll in silence; `BramBuildTest`, `run-readme-walkthrough.sh`, `SimVerdictTest`, `ImageFitTest`
- **[177](#item-177)** — ~~CI's all-compute-units job stopped at a count of 59 written into it, so DoAll's last nine tests never ran with the compute units on~~ — CLOSED 2026-11-05: the sim runs to DoAll's own count, and CI judges every JVM-suite log by it; every DoAll sim judges by its own count (`check-doall-verdict.sh`); `check-doall-log.sh`, `SimVerdictTest`, `check-doall-verdict.sh`
- **[180](#item-180)** — ~~fifteen formal properties check nothing: below BMC depth 4 an assertion under `pastValidAfterReset()` is never reached~~ — CLOSED 2026-12-03: all fifteen run at depth 4; each was proved red by breaking the feature it guards (12 RTL mutations for the last eleven); `ShiftFormal` "full shift by 31" was itself wrong and is fixed; `FormalDepthGuardTest` fails any BMC depth below 4
- **[181](#item-181)** — ~~major, classic and incremental GC never wait for the halt acknowledgement~~ — CLOSED 2026-12-05: every collector halts through `GC.haltWorld()`; A-E115FB DDR2 2-core A/B 0/10 control vs 11/11 fix (p = 2.8e-6)
- **[182](#item-182)** — ~~`System.arraycopy` keeps writing to the old copy if a collection moves the array mid-copy~~ — CLOSED 2026-12-05: the copy runs in 64-element chunks under `GC.mutex`, re-reading the data pointers per chunk; `JopSmpArrayCopySim` red then green; A-E115FB DDR2 2-core A/B 0/10 control vs 10/10 fix (p = 5.4e-6)
- **[183](#item-183)** — ~~software `idiv`/`irem` and `lrem` give wrong answers at `MIN_VALUE` with a large divisor~~ — CLOSED 2026-12-06: the remainder is compared unsigned; DoAll's `IntArithmetic`/`LongArithmetic` gained MIN_VALUE cases and `remTest`s, red 66/68 then green 68/68 on Java, microcode and hardware divide
- **[184](#item-184)** — ~~hardware float/double: `f2i` wrong from 2^24 to 2^31; mixed-sign add/subtract rounds 1 ulp high~~ — CLOSED 2026-12-06: `f2i` shifts left for exponents 24-30; a mixed-sign add/sub takes the floor (A - B - sticky); random JVM differentials in `FloatComputeUnitTest`/`DoubleComputeUnitTest` red then green, DoAll's `FloatTest`/`DoubleArith` too; Wukong `wukongSdrAllCu` DoAll 3/3 68/68
- **[185](#item-185)** — ~~stack overflow is raised once per run, and the stack cache's spill-region fault is lost with it~~ — CLOSED 2026-12-06: `spOvReg` is a level; a stack-cache core keeps 128 words of headroom and recovers on top of the overflowed stack (`except()` no longer moves SP onto main's frames, which made every overflow uncaught); without a stack cache an overflow is reported uncaught and ends the program, by design; `SpOvAll` red then green, in CI; the spill-region fault's recovery split out as 195
- **[186](#item-186)** — ~~a caught hardware exception leaves interrupts disabled~~ — CLOSED 2026-12-06: not a defect: the hardware does clear `intEna`, but the throw's `f_athrow` takes and releases the global lock, and that `monitorexit` re-enables interrupts; `JopExcIntSim` shows it (green unchanged; red with the lock removed, NPE/bounds lose the interrupt and divide-by-zero does not) and guards it in CI. Hand-disabled regions are still re-enabled by a catch, as by any monitor
- **[189](#item-189)** — ~~JopSim does not model the board, and three items' measurements were taken on it~~ — CLOSED 2026-12-07: JopSim runs DoAll 68/68, the generational collector, the board's clocks, interrupts and stack limit, and 2-4 cores with locks, GC halt and root port, each modelled from the RTL; CI compares it with the RTL line for line (3 apps) or by verdict (SMP); the counts behind items 179, 54 and 55 re-taken, unchanged
- **[187](#item-187)** — ~~the microsecond counter is wrong at a clock that is not a whole number of MHz~~ — CLOSED 2026-12-07: a rational accumulator (add 1e6, modulo the clock rate, gcd-reduced) replaces the floor(MHz) divider -- exact at any whole-Hz clock, no 256 MHz limit, and the same tick on the same cycle at whole MHz (DoAll's cycle count unchanged); JopSim follows, and CI compares the two at 91,675,834 Hz
- **[188](#item-188)** — ~~timer and interrupt edge cases: a past deadline waits 72 minutes, SWINT aliasing, spurious interrupt 0, a lost request~~ — CLOSED 2026-12-07: armed one-shot timer due on reaching or passing; IO_SWINT compares the whole number; the fetch stage takes an interrupt only while Sys reports one pending (irqPending); a request wins over its own ack or clear-all; Wukong 4-core TimerIntTest/SmpGcTest/DoAll pass
- **[190](#item-190)** — ~~the hardware float/double units flush subnormals to zero; Java requires gradual underflow~~ — CLOSED 2026-12-06: gradual underflow in both units; a signed shift count that made large cancellations wrong ((1 + 2^-23) - 1 was 512.0) fixed with it; software `fcmp` returns -1/0/1; subnormal differentials and DoAll red then green; Wukong `wukongSdrAllCu` DoAll 3/3 68/68, +279 / +858 LUTs
- **[191](#item-191)** — ~~the microcode toolchain fails silently~~ — CLOSED 2026-12-08: Jopa refuses an unknown word, an operand where none is taken or none where one is, two instructions on a line, a second handler for one bytecode and a missing special handler, and writes nothing unless the whole source assembles; its instruction table checks itself on every run; `asm/Makefile` uses `-nostdinc` instead of cutting 35 lines; the disassembler and the decode stage agree with Jopa (the stale `sthw` at 0x040 is gone); the jump table refuses all four special addresses at 0 and every preset resolves against the serial and flash tables. Guards: `check-microcode-toolchain.sh` (15 checks, in CI's microcode job) and `MicrocodeToolchainTest`; microcode byte-identical
- **[192](#item-192)** — ~~facts restated across languages with nothing tying the copies, and the coverage the round found missing~~ — CLOSED 2026-12-08: Sys's register map, the exception codes, the card registers and the `sthw` operations each have one definition (`JopIoSpace.SysRd`/`SysWr`/`CardReg`, `ExcCode`, `CuOp`) that Sys, ConstGenerator, the microcode (generated `io.inc`, `cu.inc`), the compute units and the card wiring take; the missing coverage is written, and it found IHLU never reporting a full lock table, `f_athrow` unable to throw for one, a failed `monitorenter` keeping its count, and the halt counter blind to a halted core still running. Guards: `IoSpaceTest`, `ComputeUnitOpTest`, 11 formal properties, `LockTableFull` in CI
- **[193](#item-193)** — ~~a stack-cache freeze let the branch target, the local address and the immediate move under the held instruction~~ — CLOSED 2026-12-04: fixed in `1504d2b3`; Wukong SDR 2-core A/B 0/20 control vs 20/20 fix (p = 7.3e-12)
- **[194](#item-194)** — ~~`System.arraycopy` treats a `long[]`/`double[]` element as one word~~ — CLOSED 2026-12-06: offsets, length and chunks now count words for types 7 and 11 when both handles say so; `SystemCopy` (in DoAll) red on all eight long/double cases, then green; `JopJvmTestsBramSim` 68/68
- **[195](#item-195)** — ~~a stack access past the spill region raises spOv, then the program hangs instead of throwing~~ — CLOSED 2026-12-07: the exception was taken one bytecode LATE (`ldmi nxt`/`stmi nxt` dispatched the next bytecode before the fault reached bcfetch), so a `try` ending at the access missed it and the unwind resumed in a wrong frame; the write's fault was a further cycle late. Fixed: the write faults from decode like the read (unit test red 3 vs 2, then green), and `jopsys_rdint`/`wrint` put 3 instructions before `nxt` (1 and 2 measured insufficient). `StackArFault` in SpOvAll red then green; DoAll +0.005 % cycles
- **[196](#item-196)** — ~~interrupts disabled by hand come back on at the next caught exception, synchronized exit or allocation~~ — CLOSED 2026-12-07: Sys keeps the program's enable (IO_INT_ENA) apart from a system HOLD (IO_INT_HOLD, set by monitorenter and by an exception, released by the monitorexit to lock count 0); ExcIntTest's off cases judged, red then green; Wukong 4-core ExcIntTest 13/13
- **[197](#item-197)** — ~~without a stack cache, one large frame near the limit wraps SP into the microcode scratch: no StackOverflowError, a hang~~ — CLOSED 2026-12-06: the stack RAM is 512 words by default with a 64-word overflow margin (384 usable, was 176); `stack=<words>` sets another size; the cross-core GC root index widened to 16 bits (an 8-bit one lost core 1's deep roots: SmpGcTest STACKROOT LOST, red then green); `SpOvWrap` red then green; A-E115FB, Wukong 4-core and Colorlight i5 on hardware at 512 (DoAll 3/3 each, SmpGcTest 2/2 on the SMP boards); `stack=256` keeps the original 16-word margin and its hole
- **[198](#item-198)** — ~~without the stack cache a StackOverflowError cannot be caught~~ — CLOSED 2026-12-08: the 512-word stack keeps a 96-word margin, which holds the 47-word handler after the largest invoke, so except() no longer drops SP and the error is caught; the frame walks stop at the recorded boot frame (the STACK_OFF+5 bound was 2 words low); an uncaught report runs from the bottom of the stack; SpOvTwice red then green
- **[199](#item-199)** — ~~the project stated no licence ("TBD") and carried vendor files~~ — CLOSED 2026-12-07: GPL-3.0-or-later as JOP is, CERN-OHL-S-2.0 for the carrier plan; 749 source files given SPDX headers; Intel's SDRAM controller, the A-E115FB DDR2 variation and a QMTECH-derived jig removed (fetched, generated from our parameters, or retired); `check-licence-headers.sh` in `make check-build`
- **[200](#item-200)** — ~~the A-E115FB 2-core misses timing on the default seed, on core 1's address into the L2 command FIFO; the passing seed moves with every edit~~ — CLOSED 2026-12-09: the L2 cache registers each request before its command FIFO (`CacheConfig.registerRequest`, default on); seeds 1-5 all meet (+0.815/+0.149/+0.309/+0.323/+0.332 ns, against -0.159/-0.046/-0.291/+0.158/-0.611 without), DoAll 68/68 and SMPGC OK on the board at the default seed; one cycle per L2 request (+3.0 % on DoAll through a zero-latency cache, the worst case). Guard: `CacheRequestRegisterTest`
- **[201](#item-201)** — ~~a board's `make all` regenerates and refits every time, and an edit to the microcode is not rebuilt by `make build`~~ — CLOSED 2026-12-08: asm's variants are real targets that reassemble only when a source changes and replace an output only when its content changes; `all` assembles each variant once; the board flows' microcode tables depend on asm/src and Jopa's sources, and `microcode` goes through them. Microcode byte-identical. Guard: `check-microcode-incremental.sh` (CI's microcode job)
- **[202](#item-202)** — ~~after an `OutOfMemoryError`, a handle's data runs past the heap (GcObjSizeTest, JopSim at 1 MB)~~ — CLOSED 2026-12-09: `allocGen` chose nursery or tenure BEFORE its collections, and a major GC on a nearly full heap shrinks the nursery; the object went into a nursery smaller than itself. Red then green in JopSim and on the RTL (GcOomTest, identical counts). Guard: `GcOomTest` in `make -C java jopsim-gc`
- **[203](#item-203)** — ~~the Alchitry Au misses timing inside the core on default directives~~ — CLOSED 2026-12-09: the Au's project flow never read the closure directives; it now runs `CLOSURE_DIRECTIVES` (one set in `fpga/vivado.mk`, shared with the Wukong and the i9+), and all six closure runs met (+0.047..+0.261 ns) where defaults met or missed by luck (+0.091 / −0.212). No RTL change; not run on the board. Guard: `check-vivado-directives.sh`
- **[204](#item-204)** — ~~`cyc5000Smp` no longer fits at 2 cores~~ — CLOSED 2026-12-10: big/little -- core 1 without the O$ and A$, the global lock (CmpSync) for IHLU -- fits at 7,620 ALMs (81 %), timing MET (+0.404 ns setup); DoAll 68/68 and SmpGcTest (SMPGC OK, STACKROOT OK) on the board. A cacheless core now broadcasts its stores (it did not: core 0 read stale fields and arrays). `make smp` also failed on a fresh clone (fixed). Guard: `JopSmpCacheStressSim little` in CI; cold-check flow `cyc5000-sdram-smp`
- **[207](#item-207)** — ~~CI ran no test in `jop.net` or `jop.setup`, and `jop.net`'s three suites had not compiled since 2026-12-08~~ — CLOSED 2026-12-10: the stub `Const` lacked `HAS_ETHERNET` (16 failures nothing ran); both packages are in the unit job's filter now (31 tests). Guard: `check-test-packages.sh` (check-build) fails on a test package no CI `testOnly` filter runs

### Records

Un-struck sections that §1 does not list: records of completed work. Three
open findings sat here unranked until 2026-10-13; [102](#item-102) and
[138](#item-138) were put in §1 then; 138 is closed now and [139](#item-139) is fixed.

- **[76](#item-76)** — the 4-core BRAM SMP stall no longer reproduces, and timing was tested as the cause and REFUTED
- **[77](#item-77)** — the EP4CGX150 SDRAM Makefile is converted: 701 → 195 lines, and ~150 of those lines were flows DEAD since March
- **[78](#item-78)** — the A-E115FB DDR2 project is generated now, and building it found four separate defects
- **[78b](#item-78b)** — a vendor DRAM PHY owns its own clock constraints
- **[79](#item-79)** — the A-E115FB Makefiles: one converted, one retired
- **[81](#item-81)** — Build port, phase 0 — the ten superseded project files deleted, and three leftovers from my own conversions
- **[83](#item-83)** — Build port, phase 1 — the board-by-board flow audit, and a live wrong-board programming hazard on the DB_FPGA V5
- **[85](#item-85)** — Build port, phase 2 — the SDRAM exerciser folded onto the shared flow, and the baud it never reported
- **[86](#item-86)** — Build port, phase 3a — three shared Vivado scripts, proven equivalent by control build; and the DB_FPGA DDR3 build has quietly got 43 % smaller
- **[87](#item-87)** — Build port, phase 3b — `vivado.mk` finally has a user, and it found a live baud bug and a latent one
- **[88](#item-88)** — CI "formal verification failure" was a yosys cache that hits and rebuilds anyway — not the push, not the proofs
- **[89](#item-89)** — Build port — the DB_FPGA V5 was the last board generating in-tree; now on `vivado.mk` and the build tree
- **[90](#item-90)** — Build port — the Alchitry Au converted; and a cosmetic-warning "fix" that unconstrained the UART
- **[91](#item-91)** — Two Altera boards, two cables, and a check that finally has a reason
- **[92](#item-92)** — The tree did not build from a clean clone, and the working tree hid it
- **[93](#item-93)** — Every converted board, cold — and six layers of hidden dependency
- **[134](#item-134)** — the array-cache line fill is 0.0 % of Kfl's stall, and the benchmark that would show otherwise was never reached
- **[135](#item-135)** — the shell's `grep` is a ugrep wrapper that SILENTLY returns nothing for a common invocation

## 3. Item detail and journals

Stable IDs, grouped as they were created. Every entry that had a journal
keeps it verbatim.

<a id="item-1"></a>

### Item 1 — ~~Generational GC is unsound on SMP — RESOLVED (2026-08-15~~

~~**Generational GC is unsound on SMP**~~ — **RESOLVED (2026-08-15,
`ef36d99`); the core-count guard is GONE as of 2026-08-16.** The long-standing
>2-core failure was **not a GC bug and not a card-table bug**. It was two
response-path defects in `AlteraSdramAdapter` that corrupted reads to zero
(Avalon `readdatavalid` is a pulse and was dropped whenever the consumer
stalled; locally-generated write responses, which hardcode `data := 0`, could
overtake outstanding reads, which the consumer matches BY ORDER). It surfaced
as an array-bounds exception on a valid index, which killed a publisher
thread and wedged the cluster. Full narrative and every retraction along the
way in the item-1 section below, entries (b1)-(b10).

**[Full journal →](status/item-1.md)** — 1837 lines of investigation detail.

<a id="item-2"></a>

### Item 2 — ~~`JopIhluGcBramSim` cannot fail — CLOSED 2026-08-16~~

> **CORRECTED 2026-09-10 (audit of closed items).** This item says generational
> is active at 2 cores *"now that the guard is `<= 12`"*. **There is no such
> guard.** `GC.java:638` is `genActive = USE_GENERATIONAL && cardShift0 != 0` —
> no `cpuCnt` term at all, because [item 1](#item-1) removed it entirely the
> same week. The conclusion is *more* true than stated; the mechanism cited is
> gone. Residue: `GC.java:596` still computes an unused `cpuCnt0`.
>
> **Runs in CI since 2026-12-05** (`1896cd2b`, item 197): the
> `jvm-suite-sims` DeepAll entry greps `PASS: 2 cores`, which the sim prints
> only when `verified != 0` and the STACKROOT probe is OK (recorded by
> [item 150](#item-150)).

~~**`JopIhluGcBramSim` cannot fail**~~ — **CLOSED 2026-08-16.** It loaded
`java/apps/Small/HelloWorld.jop`, a single-core app, so core 1 parked in the
boot-wait loop and IHLU was never exercised — verified at the time by running
to 49M cycles with core 1 never moving.

It now loads `SmpGcTest.jop`, the multi-core allocating workload item 1
needed, and has three ways to fail rather than none:

- the payload not reaching `SmpGcTest done`;
- `SMPGC FAIL`, i.e. cross-core references lost;
- **`verified == 0`** — the specific anti-vacuous guard. `verified N` counts
 holders core 0 checked *after another core stored into them*, so a non-zero
 N is proof the second core executed. This is the check the old payload
 could never have satisfied.

**Result:** `PASS: 2 cores, verified=192, 10 minor GCs — IHLU and shared card
table exercised`, 20.2M cycles. Both cores run, `SMPGC OK`, minors 10 /
verified 192 / errors 0. Generational is active at 2 cores now that the guard
is `<= 12`, so this exercises the shared card table as well as IHLU — the
entry's original "INCONCLUSIVE while the SMP guard is on" caveat no longer
applies.

**Demonstrated failing, not assumed.** Pointed back at `HelloWorld.jop` with a
short cycle cap it exits non-zero with `FAIL: SmpGcTest did not run to
completion`. A test that has never failed has not been shown to be able to —
the same discipline item 35 sets, and it is worth the two minutes.

Also fixed while here: the verdict used `findFirstMatchIn` for the minor-GC
count and so picked up `STACKROOT minors 6`, a mid-run probe, reporting 6
where the run's own summary says 10. A verdict that under-reports what it
exercised is a small lie in the one place that has to be trustworthy.

<a id="item-34"></a>

### Item 34 — ~~4-CORE STATUS after the fetch-stall fixes — the SDRAM row is~~

~~**4-CORE STATUS after the fetch-stall fixes**~~ — **the SDRAM row is
SOLVED (2026-08-16); one BRAM-sim row remains open.** Kept because the table
below is the clean statement of which combinations were tried, and because
two of its entries were retracted in ways worth not repeating.

**The `SmpGcTest / Ihlu / SDRAM hardware / STALL` row was the
`AlteraSdramAdapter` bug** (`ef36d99`) -- Avalon read data dropped when the
consumer stalled, and write responses overtaking outstanding reads and
answering them with 0. Nothing to do with Ihlu, the lock, or 4 cores as such;
the core count only decided how often `rsp.ready` dropped. Full account in
item 1. Generational SMP now runs at up to 12 cores.

**[Full journal →](status/item-34.md)** — 385 lines of investigation detail.

<a id="item-33"></a>

### Item 33 — ~~`AlteraLpm.createRam` discarded the debug stack-RAM address~~

~~**`AlteraLpm.createRam` discarded the debug stack-RAM address**~~ —
**FIXED `8ef6aa9`, HARDWARE-VERIFIED 2026-08-12.** The debug read port returned
the wrong word on every Altera build, which is why the cross-core root scan
read `cands 0`. The fix steals the RAM's read port when a debug read is in
flight, so the risk was breaking NORMAL stack reads — and **no simulation
covers this**: every sim uses `MemoryStyle.Generic`.
EP4CGX150 single-core, fresh build, timing met (+2.445 ns setup, TNS 0.000):
**DoAll 66/66, `JVM exit!`**, checksum 0x88e4f517. That also puts `89da8fb`
(the `sys_exc` fix) on silicon for the first time — DoAll fires real hardware
exceptions (`Except`, `HwExceptionTest`, `NullPointer`, `DivZero`,
`AthrowTest`) and all pass.
**STILL NOT COVERED: debug READS themselves.** A plain boot never drives
`debugRamAddr`, so this is "no regression from the fix", not "debug reads
work". Closing that needs the DebugController or a 2-core build, where
`scanOtherCoreRoots` exercises the port via `rootRead`.
Two procedure notes, both of which cost attempts here:
~~**download at 1.5 Mbaud, not 2**~~ — **NO LONGER NEEDED (2026-08-15).** That
was the preset/PLL mismatch: `ep4cgx150Serial` declared 80 MHz while the
shared `dram_pll.vhd` was hardwired to 60, so the console ran at 2e6 x 60/80.
The PLL is now generated from the preset, an `ep4cgx150Serial` build really
does run at 80 MHz, and 2 Mbaud is correct. Still true: **reprogram
immediately before each download** — the ready handshake is consumed once and the board
then waits for data, so a download run standalone times out on `0xAA`.
When probing the port by hand, listen for **>500 ms**: that is the ready-byte
period, and a shorter window reads zero bytes and looks like a dead board.

<a id="item-35"></a>

### Item 35 — ~~`AlteraSdramAdapter` has NO simulation coverage — DONE~~

~~**`AlteraSdramAdapter` has NO simulation coverage**~~ — **DONE
2026-08-15**, `spinalhdl/src/test/scala/jop/memory/AlteraSdramAdapterTest.scala`
+ `src/test/resources/altera_sdram_tri_controller_stub.v`. Picked up by the
existing `simulation-tests` CI job, which already runs `jop.memory.*`.

The blocker was that `altera_sdram_tri_controller` is a BlackBox with no
Verilog body, so Verilator cannot build any design containing it. Solved with
a behavioural Avalon stub attached via `addRTLPath` **in test scope only** —
the production adapter is untouched. The stub models the Avalon contract, not
SDRAM: `readdatavalid` as a one-cycle pulse with no back-pressure,
`waitrequest` stalling commands unpredictably, in-order variable read
latency. It drives `avs_readdata` to X between pulses on purpose, so a
consumer that samples a cycle late fails loudly instead of reading a stale
value that happens to be right.

Four tests, and the three that matter were **confirmed to fail against the
pre-`ef36d99` adapter** before being kept:

| test | on the broken adapter |
|---|---|
| read data survives a stalling consumer | `WRONG READ DATA ctx=0 @0x0: expected 0xa5a5, got 0xa5f1` |
| a write response never answers a read | `MISPAIRED: expected ctx=2 (read), got ctx=3` (the write) |
| a read returns the last value written | `MISPAIRED: expected ctx=15, got ctx=16` |
| back-to-back, never-stalling (control) | **passes** — kept deliberately |

The control passing on the broken adapter is the point: it is the shape the
adapter was developed against, and it is why this went unnoticed.

**Two things worth carrying to the next test of this kind.** First, bug 1
presents as wrong DATA with a correct response COUNT and correct context
order — the old adapter popped its context FIFO on `rsp.ready` while taking
data from a pulse already gone, so contexts marched in order while data slid.
Any check built on counting responses, or on outstanding-transaction
arithmetic, sails straight past it; only content-and-pairing catches it.

Second, the first version of this file **passed against the broken adapter**,
because the producer loop ended with `if (failure.isDefined) return` — a
non-local return that left the method before `failure.foreach(fail)`, so a
detected fault was swallowed. It looked like four healthy green tests. That is
exactly the failure mode this item was written to prevent, and it was caught
only by running against the old file first. **Do that step; it is not
ceremony.**

<a id="item-32"></a>

### Item 32 — UART data corruption on seed 871203250 — no longer reachable; CI pin REMOVED

**RESCOPED 2026-08-18 — the CI seed pin is removed, but this is not "fixed".**
The failure no longer reproduces at HEAD, and nobody knows why.

| run | seed | X-state | ok | corrupt |
|---|---|---|---|---|
| D | **871203250** (the documented bad seed) | **random** | 132 | 0 |
| E | **871203250** | zeroed | 132 | 0 |
| F | 284409762 (CI's old pin) | zeroed | 132 | 0 |
| G | −1337 | zeroed | 132 | 0 |
| H | 20260818 | zeroed | 132 | 0 |

Run **D** is the one that matters: the documented bad seed, with randomisation
still on, now passes. So the pin was guarding against something that no longer
happens, and `--x-initial 0` makes the seed irrelevant to these sims anyway —
there is no other source of run-to-run variation in them, so pinning one seed
is now meaningless. Pin removed; `matrix.seed` still works if a future seed
misbehaves.

**Do not read this as a fix.** The corruption was real when measured (`ok=0
corrupt=61`, confirmed pre-existing by an A/B at `f65b05b`). What changed
since is the netlist — the MSHR work moved a lot of the memory path — and a
seed names an initial state only relative to a fixed netlist, so 871203250
simply does not select the same state any more. The item stays open as
**observed once, not currently reachable**, which is weaker than understood.

The claim below that this is "not X-state" is **unsupported**: its reasoning
("it reproduces from the seed alone") is the same backwards inference
corrected in items 29 and 30, and the A/B that would have settled it is
inconclusive because the control (run D) failed to reproduce the bug.

**Original analysis, retained:**

**UART data corruption on seed 871203250 — CI seed now PINNED around it.**
`JopJvmTestsMcFallbackSim` fails with every UART character corrupted, bits 1
and 3 cleared: `"ArrayTest2 ok"` prints as `"Adteaequpep ea"` and `"failed!"`
as `"daaded!"` (`o`->`e`, `k`->`a` diff 0x0A; `f`->`d` 0x02; `i`->`a`,
`l`->`d` 0x08). The suite reaches `JVM exit!` but every result line is
mangled, so the CI check reports "no results found" rather than a test
failure. A DATA-path fault, not control flow.
**Verified pre-existing, not caused by the `sys_exc` fix**: an A/B on the same
seed gives `ok=0 corrupt=61` both at HEAD and with `BytecodeFetchStage.scala`
+ `asm/src/jvm.asm` reverted to `f65b05b`. Random seeds pass 132 ok either
way; CI simply drew this seed for the first time on `3f173e4`.
**Not X-state** — it reproduces from the seed alone, so `--x-initial 0` would
mask a real bug rather than stabilise a flaky test. Do not add it here.
CI pins `JOP_SIM_SEED=284409762` for this job only (`.github/workflows/ci.yml`,
`matrix.seed`), which keeps the job honest about REGRESSIONS while this is
open. **The pin is not a fix and must come out once this is understood.**
Reproduce:
`JOP_SIM_SEED=871203250 sbt "Test/runMain jop.system.JopJvmTestsMcFallbackSim"`
Only seen in the microcode-fallback config so far; the baseline and
all-compute-unit jobs passed on the same commit.

<a id="item-3"></a>

### Item 3 — Sixteen presets still run classic GC. Safe but slow

**Sixteen presets still run classic GC.** Safe but slow. The cause is a
missing `hasCardTable` in each preset, NOT the old SMP guard -- that is gone
(item 1), so `GC.init` now selects generational on any preset that has a card
table, at any core count. `hasCardTable` is one line each and the boot line
confirms it took effect.
~~The Wukong presets are elaboration-verified only~~ — **confirmed on
hardware 2026-08-07**: a Wukong was attached for the first time and
`wukongFull` boots `GC: generational, 512-word cards`. The sixteen other
presets remain unverified.

### Performance

<a id="item-4"></a>

### Item 4 — Copy phase — 79-82% of the minor pause and the dominant remaining term

**Copy phase — 79-82% of the minor pause** and the dominant remaining term.
Latency-bound, not clock-bound: 132 cycles/handle at 75 MHz against 162 at
100 MHz. The handle table is 2 MB against a 32 KB cache and a handle is
exactly one 256-bit line, so ~6400 compulsory misses to find ~66 survivors.
Plan in [gc/copy-phase-redesign.md](gc/copy-phase-redesign.md). The 5-8x
estimate is **asserted from transaction counts, not measured**.

<a id="item-167"></a>

### Item 167 — REGRESSION: the A-E115FB's minor-GC copy phase is 13.5 % slower than in August

**Found 2026-10-12**, re-measuring `GcPauseTest` on the A-E115FB at HEAD after
the board's month off (the figures are under [item 141](#item-141)'s pause
table): worst pause **14.963 ms** against August's 14.143, the copy phase
**12.825 ms** against 11.300 (+13.5 %), the sweep 2003 ns/handle against 1766.
The other phases got faster: card scan 1.293 ms from 1.931, stack and statics
0.339 from 0.647. The pause repeats to 0.2 % over 63 collections, so the rise
is real, and the total is still inside the 20 ms target.

**Not isolated.** One candidate is the August `LruCacheCore` restructure for
MSHRs, measured ~6.5 % slower single-core at one MSHR, which is this board's
default. Settle it with a control build at the August commit on the same
board, not by reasoning; re-measuring a DDR3 board against its own August
figure would show whether the change follows the L2.

<a id="item-5"></a>

### Item 5 — The BMB arbiter sets the clock ceiling — FREQUENCY, not core count

**The BMB arbiter sets the clock ceiling at every core count** (headline
corrected 2026-08-16 -- it read "caps SMP at 2 cores @ 100 MHz", which is no
longer true: 12 cores run on the EP4CGX150 and 8 on Wukong DDR3, each at its
own clock). What the arbiter costs is FREQUENCY, not core count: 60 MHz at 4,
50 at 8, 36 at 12 on the EP4CGX150; 100 MHz at 4 and 91.68 at 6-8 on Wukong.
The measurements below stand and the path is unchanged. Path is
`coreX zeroCur -> arbiter -> coreY memCtrl state machine`, widening with core
count. Measured on EP4CGX150: 1 core 7,870 LE (~107 MHz), 2 cores 19,439 LE
(+0.270 ns at 100 MHz), 4 cores 38,372 LE (**65.3 MHz**). Area allows ~12
cores at 73% with full caches; BRAM never binds (~52% at 16). Pipelining the
arbiter costs a cycle on every memory access — see item 11 before committing.

**2026-08-18.** Still true, and still about FREQUENCY. Worth separating from the
throughput question now that the latter has been measured: the MSHR work found
the DRAM *throughput* ceiling was `LruCacheCore`'s serial miss FSM, not the
arbiter, and removing it took eight-core DDR2 from 1.81x to 4.28x and DDR3 from
1.75x to 4.38x with the arbiter untouched. So this item is a clock-closure
problem, and pipelining the arbiter buys Fmax at the cost of one cycle on every
memory access — which item 38 should price before anyone commits.


<a id="item-6"></a>

### Item 6 — ~~Major GC constant unexplained — LARGELY FIXED 2026-08-06, 2.6-3.2x~~

~~**Major GC constant unexplained**~~ — **LARGELY FIXED 2026-08-06, 2.6-3.2x.**
At 36k live objects, from three changes: an `imul` in `push()` (bug 29),
hoisting `push()`'s loop-invariant statics, and replacing sliding compaction
with **evacuation**, which removes the O(n log n) address sort entirely.

| board | before | after |
|---|---:|---:|
| EP4CGX150 SDR 100 MHz | 2214.9 ms | **859.1 ms** |
| CYC5000 SDR 80 MHz | — | **846.4 ms** |
| XC7A100T DDR3 100 MHz | 2214.9 ms | **689.8 ms** * |

\* the only figure still measured with `GC_SORT_TRACE`/`GC_MARK_TRACE` on,
so it is ~6 ms pessimistic; not re-run since item 25 turned them off.
The CYC5000 beating the EP4CGX150 on a slower clock is the latency-bound
behaviour showing through. `GcPauseTest`'s explicit `GC.gc()` went
161 -> 12.4 ms. Minor GC unchanged (1344 / 1315 ns/handle).
Detail: [gc/major-gc-evacuation.md](gc/major-gc-evacuation.md).

**Mark is now ~64% of what remains.** The one lever left is inlining `push`
into `mark`'s two loops to save its ~142-cycle call — worth ~102 ms of a
542 ms mark, against duplicating GC logic in the most safety-critical loop
in the collector. Not obviously worth it.

<a id="item-24"></a>

### Item 24 — ~~The evacuation trade is untested at larger object sizes~~

~~**The evacuation trade is untested at larger object sizes**~~ —
**MEASURED 2026-08-06, and the obvious fix was wrong.** `GcObjSizeTest`
holds handles fixed at 12024 and varies payload size: mark stays flat at
99.4 ms and copy is linear in live words at **0.673 µs/word**, so the
predicted ~38-word crossover measured at ~43 (XC7A100T) / ~40 (EP4CGX150) —
the one prediction all day that held.

**The size threshold that followed from it made every large-object row
325 ms worse and was reverted.** Sliding copies exactly as much as
evacuating under churn (1624.4 ms vs 1624.1 at 200 words), so it is strictly
worse by the whole sort. The crossover only exists in the *steady state*,
where a stable live set leaves objects already in position
(`GcMajorPauseTest`: slide copy 10 ms vs evacuation's 86). Deciding needs to
know how far objects are from their slide destination, which is not
derivable from live size and handle count. Left always-evacuate, both
regimes recorded in `chooseEvacDest`'s contract.

**So evacuation is not a strict improvement**: much better under churn,
worse for large objects in the steady state. An application benchmark
(item 11) is what would say which regime real code sits in.

**Validated on a third memory system (CYC5000, Cyclone V SDR, 80 MHz,
2026-08-07)**, which is the one board whose *clock* differs and whose 8 MB
heap forces the sort-and-slide fallback deliberately rather than by
accident. Major pause **846.4 ms** at 36k live (against 859.1 on the
100 MHz EP4CGX150 — slower clock, faster collection, consistent with the
pause being latency-bound). `GcObjSizeTest`: evacuation at 2/10/40 words,
**fallback engaging at 100 words** (`sort_ms` 299.4), and the 200-word case
cleanly refused as too large for the heap. `corrupt 0`, `OBJSIZE OK`.
`GcPauseTest`: minor worst **9.292 ms**, sweep 1315 ns/handle, MAJOR OK,
retained 64/64, born-bad 0.

Note `GcObjSizeTest`'s `passes` column reads 0 regardless now — it is under
`GC_SORT_TRACE`, which item 25 switched off. Read `sort_ms` to tell which
strategy ran.

**Since 2026-12-09 ([item 150](#item-150)):** the timings above are hardware measurements from 2026-08-06/07 and are not re-executed. CI runs `GcObjSizeTest`'s integrity check in JopSim at 32 MB and needs `OBJSIZE OK 5 rows`; its millisecond columns there are JopSim's model, not a board's. At JopSim's 1 MB the out-of-memory rows leave a bad handle (`OBJSIZE FAIL`), not yet seen on the RTL: [item 202](#item-202).

<a id="item-25"></a>

### Item 25 — ~~Two loose ends from the GC work — DONE 2026-08-06~~

~~**Two loose ends from the GC work**~~ — **DONE 2026-08-06.**
`GC_SORT_TRACE` and `GC_MARK_TRACE` now default `false`; having them on cost
6.4 ms of the 865.6 ms pause, which matches the estimate made when they were
added. `prepareCompact` is now documented as **deliberately frozen** rather
than merely untouched — it is the last caller of `sortListByAddress`, still
slides to `heapStart`, and was not converted because the incremental
collector is unexercised (item 2) and evacuation needs its destination
reserved before the walk starts, which does not obviously survive being cut
into `COMPACT_STEP` pieces. Its comment warns that the pause figures in
`major-gc-evacuation.md` do not apply to that path.

<a id="item-7"></a>

### Item 7 — Root-scan floor: 2.2 / 4.7 / 8.5 ms across SDR / DDR3 / DDR2

**Root-scan floor: 2.2 / 4.7 / 8.5 ms** across SDR / DDR3 / DDR2. Tracks
memory latency, not clock (the SDR and DDR3 boards are both 100 MHz yet
differ 2.1x), so it will grow again on slower memory.

### Hardware / infrastructure

<a id="item-8"></a>

### Item 8 — XC7A100T timing margin is +0.001 ns — one bad run in seven

**XC7A100T timing margin is +0.001 ns**, with one bad run in seven during
regression testing. A regression platform with no margin manufactures false
failures. Re-implement for margin.

**2026-12-10: see [item 168](#item-168)'s note of this date.** The same core
cone ([item 163](#item-163)'s family A) sets every DB_FPGA preset's margin;
with the closure directives already in the flow, 13 placer runs over three
presets spread −0.442..+0.207 ns, and `xc7a100tDbSerial`'s own make flow
meets by +0.071. The margin is not a flow setting to re-implement for; it is
item 163's restructuring.

<a id="item-9"></a>

### Item 9 — ~~Pico USB-Blaster needs a level shifter~~ — BUILT, then REGRESSED

> **Status 2026-08-31.** The level shifter exists and worked: the
> `pico-usb-debug-jtag` carrier (SN74LVC1T45 per signal, referenced to the
> target's VTREF on header pin 4) configured a 4.93 MB `jop_sdram.sof` on the
> EP4CGX150 in 43 s on 2026-08-29, and the board then ran HelloWorld.
>
> **It regressed the next day** — 1 detection in 10, `found 0xFFFFFFFF` (a
> floating TDO), programming failing after 410 s. VTREF measures 2.53 V, so the
> shifter has its reference.
>
> **This item is closed** — the shifter was the ask, and it exists and is
> proven. The cable's dependability is a separate problem and is
> [item 100](#item-100), which carries the evidence.

**Pico USB-Blaster needs a level shifter** — 74LVC8T245 (or 2x 74LVC2T45)
with `VCCB` from JTAG header pin 4. No firmware change can fix it: the clone
drives a fixed 3.3 V into a 2.5 V bank and reads 2.5 V against an RP2040
V_IH of ~2.15 V. Unblocks having both Altera boards connected at once. The
pull-up fix and `jtag_pintest.c` are **uncommitted** in `~/workspaces/pico-usb-blaster`.

<a id="item-10"></a>

### Item 10 — ~~pico-usb-blaster protocol bug — Quartus handshake does not work~~ — FIXED

> **Closed 2026-08-31.** It does work: `598c1a0` records a full
> `jop_sdram.sof` configuring the EP4CGX150 in 43 s through this cable, with
> Quartus reporting "Configuration succeeded". The remaining problem is
> reliability, not protocol — see [item 100](#item-100).

**pico-usb-blaster protocol bug** — low-level shift works (IDCODE reads
correctly), so the fault is in byte-shift-mode or response framing. Lower
priority now the level shifter is understood as the real blocker.

<a id="item-31"></a>

### Item 31 — The BMB arbiter caps TIMING CLOSURE on both FPGA families (not throughput — see 2026-08-18 note)

**The BMB arbiter caps TIMING CLOSURE on both FPGA families (not throughput — see 2026-08-18 note).**
Measured 2026-08-09 while validating item 1, and worth stating plainly
because it is easy to blame whatever feature was added last:

| build | cores | result |
|---|---|---|
| EP4CGX150 @80 MHz | 2 | MET +0.133 ns |
| EP4CGX150 @80 MHz | 4 | **VIOLATED -2.399 ns** |
| EP4CGX150 @65 MHz | 4 | VIOLATED -0.070 ns |
| EP4CGX150 @60 MHz | 4 | MET +0.302 ns |
| Wukong `wukongSmpMinimal` @100 MHz | 4 | MET +0.192 ns |
| Wukong `wukongSmpMinimal` @100 MHz | 8 | **VIOLATED -0.227 ns** |
| Wukong `wukongDdr3Smp` @100 MHz | 4 | MET +0.081 ns, 55.4 % LUT |
| Wukong `wukongDdr3Smp` @100 MHz | 6 | VIOLATED -0.156 ns, 69.6 % LUT |
| Wukong `wukongDdr3Smp` @100 MHz | 8 | VIOLATED -0.805 ns, 86.9 % LUT |
| Wukong `wukongDdr3Smp` @91.68 MHz | 6 | **MET +0.018 ns**, 68.4 % LUT — validated |
| Wukong `wukongSdrSmp` @100 MHz | 2 | **VIOLATED -2.327 ns** (default flow) |
| Wukong `wukongSdrSmp` @100 MHz | 2 | VIOLATED -1.451 ns (closure directives) |
| Wukong `wukongSdrSmp` @75 MHz | 2 | **MET +0.315 ns**, 23.7 % LUT |

**SDR SMP joins the pattern, 2026-09-23, and at only TWO cores.** The worst
path is the combinational ready chain
`stackStg -> memCtrl -> bmbArbiter -> sdramCtrl -> memCtrl FSM enable`, 20
logic levels, 67 % routing — it leaves the core, crosses the arbiter AND the
SDRAM controller, and comes back to gate the core's own state machine.
TNS -224.5 ns over **292 failing endpoints**, so it is the ceiling and not a
stray path. Fit is irrelevant here (23.7 % LUT): this is frequency, exactly as
the 2026-08-18 note says.

Two cores rather than four because SMP SDR switches the memory controller to
`burstLen = 4` (`JopConfig.builtCoreConfig`: `cpuCnt > 1 && isSdr`), a deeper
design than the single-core SDR the "SDR builds have margin" assumption in
`fpga/qmtech-xc7a100t-wukong/Makefile` was measured on. That flow now uses the
closure directives like every other JOP build on the board; they bought
0.876 ns, which was not enough on its own.

**[Full journal →](status/item-31.md)** — 121 lines of investigation detail.

<a id="item-159"></a>

### Item 159 — ~~The generated SDR XDC declares no asynchronous clock groups~~ — CLOSED 2026-12-09: generated for every Xilinx design, from the board clock alone

**Found 2026-09-23 while lowering the Wukong SMP SDR clock to close timing
([item 31](#item-31)), and it is a measurement-integrity defect rather than a
functional one.**

The design runs on the MMCM's system output; the board's 50 MHz input
(`sys_clk`) drives only the reset generator and the hang detector. The debug
signals the hang detector watches — `pc`, `jpc`, `memBusy`, `uart_txd`,
`debugMemState` — cross between those domains through SpinalHDL `BufferCC`
instances, which is the correct structure for an unrelated clock. Nothing ever
declared the domains asynchronous: `XdcGenerator` emits no `set_clock_groups`
and no `set_false_path` at all, while the hand-written `wukong_ddr3.xdc` carries
three.

**Why it never showed.** At 100 MHz the MMCM output is exactly 2x the 50 MHz
input, so the two clocks are phase-related and every crossing has a clean
capture relationship. Ask for 80 and the MMCM delivers 79.927, which is
mutually unrelated to 50 — Vivado then aligns the worst-case edges over the
common period and demands

```
Requirement: 0.091 ns   (fetch/romAddrReg_reg -> io_pc_0_buffercc)
```

which nothing can meet at any frequency. WNS went from -1.451 ns at 100 MHz to
-3.303 ns at 80: a SLOWER clock with WORSE slack, which is impossible on one
path and was the clue that it was a different path in a different clock group.
Split by group, the design path had MET at +0.027 ns and the violation was
entirely this crossing.

**This is [item 153](#item-153) one board over**: a timing result that looks
fine because of an accident of the clock setup rather than because the design
was constrained. It also means the 100 MHz SDR timing numbers were never
*wrong*, but they were never *evidence* about these crossings either.

**FIXED for the SMP flow only**, by
`fpga/qmtech-xc7a100t-wukong/vivado/constraints/wukong_sdr_cdc.xdc`, which the
`jop-sdram-smp-bitstream` target now reads alongside the generated XDC. With it
the 75 MHz build reports `sys_clk` +15.367 ns and `clk_100_sdr_clk` +0.315 ns.

**STILL OPEN, and this is the item:**

- The single-core SDR flows (`jop-sdram-build`, the SDRAM exerciser) do not
  read that file. They are safe only while they stay at exactly 2x the input
  clock, and nothing enforces or records that dependency.
  **`jop-sdram-build` READS IT since 2026-10-03** ([item 162](#item-162)): its
  first 80 MHz build hit exactly this, WNS -3.616 ns on these crossings. The
  SDRAM exerciser still does not, at an exact 2x.
- The constraint is hand-written per board rather than generated. Every other
  Vivado board has the same crossing shape and the same silence in
  `XdcGenerator`. Whether the DB V5 and the Alchitry are exposed is UNCHECKED.
- Declaring the groups asynchronous MASKS any future crossing added WITHOUT a
  synchroniser. That is the cost of the fix, and the reason it was scoped to
  one flow rather than written into the generator — but the scoping is a
  holding position, not an answer.

**Do not read the fix as closing the class.** Closing every instance is not
closing the class; only a guard closes a class. Nothing yet checks that a
board's XDC declares its asynchronous domains, which is the shape a real fix
would take.

**Closed 2026-12-09.**

- **The line:** `set_clock_groups -asynchronous -group [get_clocks sys_clk]`,
  written after `create_clock`, with the clock name from
  `TimingConstraints.boardClock`. A lone group is asynchronous to every other
  clock, so the line names no PLL or MIG clock that could fail to exist.
- **Verified:**
  - Wukong SDR at 100 and 75 MHz, and the i9+: identical to the hand-written
    groups;
  - DB V5, previously unchecked: the `clk_pll_i → sys_clk` inter-clock row (31
    endpoints) is gone;
  - MIG-internal crossings are still timed.
- **What could the group hide?** An unsynchronised crossing into the board
  domain. SpinalHDL refuses one at elaboration, and `BoardClockDomainTest`
  keeps that check active. A hand-added `crossClockDomain` tag would bypass
  it; today only the Ethernet domains use that tag.
- **Snapshots:** 28 Xilinx presets' snapshots changed, each by this one line.

Guard: `BoardClockDomainTest` (`jop.config`).

- Red on 86463914: 28 presets lacked the group.
- Its crossing test is red when the unsynchronised path is hand-tagged
  `crossClockDomain`.


<a id="item-11"></a>

### Item 11 — Application benchmark exists (`java/apps/JbeBench`) — remaining questions it should answer

**Application benchmark exists (`java/apps/JbeBench`) — remaining questions it should answer
one of the five decisions is settled, four remain.**

JavaBenchEmbedded ported from the original JOP tree — Kfl, UdpIp, Lift, via
`jbe.DoApp`. Baseline, EP4CGX150 single core @80 MHz: Kfl 7742, UdpIp 3524,
Lift 12681 iterations/s.

**SETTLED — the caches earn their area.** `ep4cgx150NoCache` A/B, single
variable:

| | with caches | no caches | gain |
|---|---|---|---|
| Kfl | 7742 | 7386 | +4.8 % |
| UdpIp | 3524 | 2761 | +27.6 % |
| Lift | 12681 | 6400 | **+98.1 %** |
| area | 8,784 LE | 6,386 LE | caches cost **2,398 LE**, +37.6 % |

+37.6 % area for +98 % / +28 % is a trade nothing else in the core
approaches. Kfl at +4.8 % is the marginal case.

**A METHOD NOTE THAT COST A WRONG PREDICTION.** Clock-scaling (running the
same build at 36 vs 80 MHz) shows whether a workload is memory-bound *in its
current configuration*, NOT whether it is memory-intensive. Lift scaled
almost linearly with clock and I read that as compute-bound — then it nearly
halved without caches, because its working set FITS the caches and so it
rarely reaches SDRAM. Only an A/B against the feature itself separates the
two. Full account in the JbeBench README.

**Still open, and what each now needs:**
- item 5/31, arbiter latency vs core count — needs slice B, a parallel
  throughput harness. Note the finding above reframes it: Kfl and UdpIp do
  ~25 % more work per MHz at 36 MHz than 80, so a pipelined arbiter costing
  a cycle per access is a worse deal for memory-bound work than a
  clock-focused reading suggests.
- item 4, whether the copy redesign helps real workloads — JbeBench can
  answer it now; needs an allocation-profile report alongside throughput.
- item 20, whether the double bytecodes deserve microcode — needs the
  `DoMicro`/`DoKernel` drivers, which already compile and just need a second
  `.jop` with a different main class.
- item 24, churn vs steady-state regime — needs the same allocation profile
  as item 4.

*Original entry:* **There is no application benchmark, and four decisions rest on it:**
whether a cycle of arbiter latency is worth 4+ cores (item 5); whether the
caches (2,213 LE/core, 33% of a core) earn their area; whether the copy
redesign helps real workloads (item 4); and whether the double bytecodes are
used enough to deserve microcode at all (item 20); and — added 2026-08-07 —
whether real workloads sit in the churn or steady-state regime, which is
what decides evacuate-versus-slide (item 24). Currently all five are
reasoned rather than measured. Probably the highest-leverage thing to build next —
and items 1 and 2 need a multi-core allocating application anyway, so the
first slice of this is already on the critical path (see *Coupling*).

### Smaller

<a id="item-36"></a>

### Item 36 — ~~The `stall freezes jpc, jinstr and the dispatch address` formal~~

~~**The `stall freezes jpc, jinstr and the dispatch address` formal
property timed out in CI**~~ — **FIXED 2026-08-15**, timeout 300 -> 900 s.
Not a regression and not a counterexample: SymbiYosys was killed at the wall
having reached BMC step 5, reported as `*** FAILED *** (5 minutes, 2
seconds)` + `java.lang.Exception: SymbiYosys failure`. The property takes
**2m47s locally** and CI's runner is roughly twice as slow, so it failed or
passed according to how busy the runner was — including on commits touching
no RTL at all (`fb3e8b6` is Java and docs only, and failed; `0da41f1` has
the same RTL and passed). Worth recognising the signature: a formal
"failure" with no counterexample and a duration equal to the timeout is a
timeout.

Tried and rejected: pinning `jbcWrAddr`/`jbcWrData`, which under
`assume(!jbcWrEn)` cannot affect anything and so looked like 19 free bits
per step the BMC need not carry. It made the property **slower**, 2m47s ->
3m42s — extra assumes change the solver's search and here for the worse.
The note is left in the source so it is not re-attempted.

This property is worth its runtime: it is the one that pins the freeze
invariant behind the three cascading fetch bugs, and no whole-system sim
catches that class.

<a id="item-29"></a>

### Item 29 — ~~`BytecodeFetchStage: JumpTable integration` is flaky in CI — FIXED~~

**FIXED 2026-08-18 — Verilator X-state. Same root cause as items 30 and 32.**
The analysis below was correct in every particular and stopped one step short:
"randomised post-reset state" *is* the answer, and the fix is to stop
randomising. `TestVectorUtils.simWave` now applies `--x-initial 0`, so every
unit test built on it starts from zero, as an FPGA does.

Closed A/B on the original failing seed, local Verilator 5.032:

| X-state | seed 360571106 | result |
|---|---|---|
| randomised (old behaviour) | 360571106 | **FAILS** — `1868 did not equal 550`, byte-identical to CI |
| zeroed, `--x-initial 0` (new default) | 360571106 | **PASSES** |

The seed is now **pinned in the test as a regression guard**, not removed: it
is a known-adversarial seed, so if anyone drops the flag this test is the
alarm. Check the guard still bites with
`JOP_SIM_XINIT=random sbt 'testOnly jop.pipeline.BytecodeFetchStageTest -- -z "JumpTable integration"'`.

The register that actually powers up dirty is still worth an `init()` — see
the note under item 30 on why zeroing is a floor, not a ceiling.

**Original analysis, retained:**

**`BytecodeFetchStage: JumpTable integration` is flaky in CI
failure is seed-dependent.** It broke the 2026-08-08 push and a rerun of the
*same commit* passed, so it is not a regression. Reproduce on demand:

```scala
// BytecodeFetchStageTest.scala:161
bcfSimConfig.compile(createDut(jbcData)).doSim(seed = 360571106) { dut =>
```

gives the CI failure exactly — `1868 did not equal 550, NOP should map to
0x226, got 0x74C`. `0x74C` is `entries[0xEC]`, and `0xEC` is an *undefined*
bytecode (the highest address in the table, the not-implemented handler), so
the DUT sampled an undefined bytecode rather than byte 0/1/2 of the test ROM
— randomised post-reset state, not a mis-timed read. Adding a settle cycle
does **not** fix it (tried; identical failure), so the cause is upstream in
what the JBC RAM or `jpc` hold after reset.

Ruled out, each of which looks plausible until checked: stale generated
artifacts (`asm/generated/` is gitignored and CI rebuilds it, but
regenerating locally with CI's exact `make && make serial && make
flash-altera` gives **byte-identical** output); parallel test collisions
(`build.sbt` sets `Test / parallelExecution := false`).

<a id="item-30"></a>

### Item 30 — ~~`JopJvmTestsBramSim` — the CI baseline job — intermittently dies — FIXED~~

**FIXED 2026-08-18 — Verilator X-state, the same cause as items 29 and 32.**

**The proof is an A/B that needed no new instrumentation** — the fingerprints
added on 2026-08-09 for exactly this purpose. Commit `caa8abbb` ran twice:

| run | seed | outcome |
|---|---|---|
| [31915456539](https://github.com/peteryates1/jop-spinalhdl/actions/runs/31915456539) | **−748081925** | hangs, **0** results |
| [31925196175](https://github.com/peteryates1/jop-spinalhdl/actions/runs/31925196175) | **564015666** | **132 ok**, 0 failed |

**[Full journal →](status/item-30.md)** — 190 lines of investigation detail.

<a id="item-45"></a>

### Item 45 — ~~ONE unidentified register is read before it is written; the other ~401 look benign~~ — CLOSED 2026-12-08: no register; two inputs the testbench never drove

**RESCOPED 2026-08-19 after the sweep. The "~405 registers" framing is not what
the evidence supports, and two of my own diagnoses of it were wrong.**

Across five seeds x 471 tests with X-state randomised, the register class
produced **zero** failures. The one reproducible symptom is
`BytecodeFetchStage: JumpTable integration` reading `entries[0xEC]` — an
undefined bytecode — instead of NOP's `entries[0x00]`.

**[Full journal →](status/item-45.md)** — 146 lines of investigation detail.

**Closed 2026-12-08.** The one offender of the X-state sweep was the test,
not the design.

- **`io.gcStop` was never driven.** Item 165 added it after
  `BytecodeFetchStageTest`'s fourteen hand-written input lists. With X-state
  randomised it started high on about half the seeds, and every dispatch went
  to `sys_gcstop` (0x758).
- **On item 29's seed 360571106 the JBC write port was undriven too.**
  SpinalSim passes `--x-initial-edge`, so Verilator's first evaluation clocked
  the RAM with wrEn=1, wrAddr=0, wrData=0xe03e8376 before the test set any
  input. With `--no-x-initial-edge`, word 0 keeps its init value 0x00a76000.
  So Verilator does not discard `Mem` init; the 2026-08-19 diagnosis misread
  that write.
- **Not a hardware defect, and no RTL changed.** In `JopCore` both inputs come
  from registers that reset to false, an FPGA gives no clock edge at
  configuration, and the method cache fills the RAM before any bytecode in it
  runs.
- **The fix is in the testbench:**
  - `driveInputDefaults` drives every input the test finds in `io`, so an
    input added later cannot be missed. It replaces the fourteen lists.
  - `loadJbc` writes the RAM image the test reads through the write port
    while reset is held.
- **Regression:** the whole file passes under `JOP_SIM_XINIT=random` (43/43,
  three runs; 38/42 before). DoAll 68/68 at 44,477,651 cycles, unchanged.

Guard: `BytecodeFetchStageTest` "JumpTable integration from any power-up
state (item 45)" (`jop.pipeline`).

- It compiles the design with X-state randomised and runs the scenario from 16
  fixed power-up states: 360571106 and 1-15.
- Red 9/16 on the old testbench, and 1/16 with only `gcStop` fixed.
- Green 16/16, and 301/301 over seeds 1-300.

**[Full journal →](status/item-45.md)**


<a id="item-47"></a>

### Item 47 — ~~A push cancelled the nightly scheduled CI run — FIXED~~

**FIXED 2026-08-18.** `concurrency.group` was
`${{ github.workflow }}-${{ github.ref }}`. On `refs/heads/main` a push and the
nightly `schedule` share that group, and `cancel-in-progress: true` then lets a
push **kill an in-progress scheduled run** — which is what happened to
[32096717541](https://github.com/peteryates1/jop-spinalhdl/actions/runs/32096717541)
at 03:47 on 2026-08-18 (1 of 13 scheduled runs in the sample).

That is the expensive one to lose: several jobs are schedule-only precisely
because they are 60M-cycle Verilator runs too slow for every push, so a
cancelled nightly is a silent hole in exactly the coverage the comment above
`jvm-suite-sims` exists to protect. It reports as `cancelled`, not `failure`,
so nothing draws attention to it.

Adding `-${{ github.event_name }}` to the group separates them. Pushes still
cancel each other, which was the original intent.

<a id="item-49"></a>

### Item 49 — ~~The UART divided the clock by an integer, so the baud was only right on lucky clocks — FIXED~~

**FIXED 2026-08-18.** `UartCtrl.setClockDivider` computes
`round(clkFreq / baud / samplesPerBit) - 1` and ticks on an integer count, so
the achievable rate is `clkFreq / (N x 5)` and nothing else. On this project's
clocks that is exact by luck, not design:

| board | clk | want | N | integer divider gives | error |
|---|---|---|---|---|---|
| EP4CGX150 SDR | 80.000 MHz | 2 M | 8 | 2,000,000 | exact |
| XC7A100T DB V5 | 100.000 MHz | 2 M | 10 | 2,000,000 | exact |
| Colorlight i5 | 40.000 MHz | 1 M | 8 | 1,000,000 | exact |
| A-E115FB DDR2 | 75.000 MHz | 1 M | 15 | 1,000,000 | exact |
| **A-E115FB @ 2 M** | 75.000 MHz | 2 M | 7 | 2,142,857 | **+7.14 %** |
| **Wukong Ddr3_366** | 91.676 MHz | 2 M | 9 | 2,037,244 | **+1.86 %** |

The two inexact rows are exactly the two documented gotchas: the A-E115FB's
"baud must divide 75 MHz / 5 exactly, 2 M does NOT", and the Wukong's
`DDR3_UART_BAUD = 2037000`. No integer can fix either -- 2 Mbaud from
91.676 MHz needs 45.838 clocks per bit.

**`jop.io.UartBaudTick`** replaces the divider with a phase accumulator (an
NCO): add `round(2^24 x baud x samplesPerBit / clkFreq)` each clock, tick on
the carry. `JopUartCtrl` wraps the stock `UartCtrlTx`/`UartCtrlRx` with it, and
both `jop.io.Uart` and `UartResetEscape` use it -- from one place, so the reset
escape can never decode at a different rate from the UART the host is tuned to.
Cost is an adder and 24 flip-flops.

Measured in simulation, in clock cycles so the testbench clock cannot flatter
it: Wukong **45.8379 cycles/bit against an ideal 45.8380 (-0.0002 %)** where
the divider was +1.86 %; A-E115FB at 2 M **37.5002 vs 37.5000 (+0.0006 %)**
where the divider was +7.14 %; EP4CGX150 unchanged at exactly 40.0000.

**Hardware.** EP4CGX150 download OK with an unchanged checksum and **8/8**
reset-and-redownload; Wukong downloads at a plain **2000000** instead of
2037000, **6/6** reset-and-redownload, `CARD OK`. Quartus +0.756 ns, Vivado
MET at WNS +0.109 ns.

**PROVEN ON HARDWARE 2026-08-18, both directions.** The A-E115FB now runs at
**2 Mbaud** — download OK, 6/6 then 4/4 reset-and-redownload, Quartus +0.762 ns,
download time roughly halved. The phase increment is `0x222222`, exactly
`round(2^24 x 2M x 5 / 75 MHz)`.

And the counterfactual was measured rather than argued. A CONTROL bitstream was
built with the preset at **2,142,857** — the rate the old integer divider
produced — leaving everything else identical:

| host rate | result against the control board |
|---|---|
| 2,000,000 | download fails, "no ready signal" |
| 2,142,857 (nominal) | garbage `\xda\xd2\xca` |
| 2.1 M / 2.2 M / 2.4 M / 1 M | garbage |

The board was demonstrably alive throughout, transmitting on the ~0.5 s ready
cadence. **No rate the CH340 can produce decodes it.** So 2 Mbaud really was
unreachable here before the fractional generator.

**The reason is stronger than this document used to claim.** The old note said
"+7.14 %, far outside UART tolerance", which is true but incomplete: even
*asking* the host for 2,142,857 does not help, because the CH340's divisors are
quantised and it cannot generate that rate either. There was no host rate that
matched. Tolerance is the second reason, not the first.

**A measurement trap worth keeping.** The first attempt at this control was
invalid and looked like a refutation: reading the 2 Mbaud board at a *requested*
2,142,857 returned 27/27 clean lines, which appears to disprove the intolerance
claim. It does not — the CH340 silently ignored the request and stayed at
2,000,000, so a perfectly matched link was being measured. Worse, opening it at
that rate wedged the bridge and produced a spurious 0/6 on the following reset
loop, which reprogramming cleared. Put the awkward rate on the FPGA side, where
the fractional generator makes it exact, and keep the host on a standard rate it
can actually synthesise.

**Do not oversell this.** On the Wukong it is TIDINESS, not a repair: 1.86 % is
inside 8N1 tolerance, both 2000000 and 2037000 decode cleanly against the new
bitstream, and the old pairing worked. What it buys there is a round number and
one less per-board constant. The functional win is the A-E115FB, where +7.14 %
is outside tolerance and 2 Mbaud was simply unavailable -- and that board is
**not attached, so that row is simulation only**. Its preset still asks for
1 Mbaud; raising it to 2 M would halve download time and should be tried when
the board is next connected.

Bitstreams built before 2026-08-18 still need 2037000 on the Wukong;
`run_bench`, the Makefile and the board doc all say so.

<a id="item-48"></a>

### Item 48 — ~~No runtime reset: the FPGA had to be reprogrammed before every download — DONE~~

**DONE 2026-08-18, hardware-verified on the EP4CGX150.** Programmed once, then
`HelloWorld -> reset -> CardMarkTest (CARD OK) -> HelloWorld`, with JTAG
untouched after the initial configuration.

**What the problem actually was.** Not the missing resets (item 45) -- the
missing reset SOURCE. `ResetGenerator`'s `res_cnt` is `resetKind = BOOT`, so it
initialises when the FPGA is CONFIGURED and never again, and `pll.io.areset` is
tied `False`. Reprogramming was not a habit, it was the only reset in the
design. The Xilinx boards were the accident: they already carry a `resetn` port
into the clock wizard, which is why only Altera and Lattice felt the pain.

**[Full journal →](status/item-48.md)** — 141 lines of investigation detail.

<a id="item-46"></a>

### Item 46 — ~~`formal-verification` fails intermittently — ALREADY FIXED (2026-08-15)~~

**Filed and closed the same day, 2026-08-18 — the fix predates the
investigation.** Recorded because the failure pattern is still visible in the
CI history and will otherwise be re-discovered.

`formal-verification` was the only failing job in **5** of the 20 CI failures
in the 200 runs to 2026-08-18 (31883019262, 31877585619, 31695840571,
31691895916, 31530822513), signature:

```
##   0:02:51  Checking assertions in step 5..
- formal_stall freezes jpc, jinstr and the dispatch address *** FAILED *** (5 minutes, 2 seconds)
  java.lang.Exception: SymbiYosys failure
```

No counterexample and no trace: the run died, the proof did not fail. It was
the SymbiYosys wall clock, then **300 s**. `6bce639b` (2026-08-15 12:54)
raised it to **900 s** with the reasoning written into
`BytecodeFetchStageFormal.scala` — *"a formal timeout should mean 'this
property has become intractable', not 'the runner was busy'."*

**The last formal-only failure was 2026-08-15 11:49, 65 minutes BEFORE that
commit, and there has been none since.** Confirmed independently here: the
property passes locally in **2 min 58 s** against a 900 s budget, and CI's
runner is roughly half the speed — so the headroom is real.

Lesson worth keeping: a `*** FAILED ***` whose only detail is a duration and a
backend exception is a resource limit, not a disproof. Check the configured
budget against the elapsed time **before** filing it as a bug — this item was
opened on the guess "timeout", corrected to "cause unknown" for lack of
evidence, and then closed on finding the budget in the source. Only the last
step involved reading the code.

<a id="item-12"></a>

### Item 12 — ~~`LongComputeUnitConfig` has no enable flag for its base 64-bit ALU~~ — CLOSED 2026-12-09: flags for the adder and the compare; the microcode's reach is now tested

**`LongComputeUnitConfig` has no enable flag** for its base 64-bit ALU
(`ladd/lsub/lneg/lcmp`), unlike `FloatComputeUnitConfig.withAdd`. Worked
around at the `ComputeUnitTop` level (conditional instantiation), but the
config asymmetry remains and would bite anyone relying on the `with*` flags
alone.

**Closed 2026-12-09** (agent, then merged).

- `LongComputeUnitConfig` gains `withAdd` (ladd/lsub/lneg) and `withLcmp`
  (lcmp), both default true. `JopPipeline` sets them from the new
  `JopCoreConfig.needsLongAdd` / `needsLongCmp`, as it sets the FCU's
  `withAdd`.
- **Gating the adder on "ladd/lsub/lneg in hardware" broke the JVM suite**:
  JopJvmTestsBramSim and JopJvmTestsMcFallbackSim fell to 58/68, failing
  exactly [item 17](#item-17)'s ten tests. The cause: `lneg_sw` in
  `asm/src/jvm_long.inc` ends "fall through to ladd_sw", but what follows is
  `ladd:`/`ladd_hw:`, which issues `sthw CU_LADD`. So a microcode `lneg` -- the
  default everywhere -- runs on the long unit's adder. `needsLongAdd` therefore
  also counts `lneg = mc`, which keeps the adder on every preset as before;
  only the compare follows its bytecode. Both sims 68/68 after.
- **Not byte-identical defaults, deliberately.** All 74 core configs have
  identical jump tables and untouched microcode. The 11 with lcmp in hardware
  generate identical Verilog (normalised); the other 63 differ only in
  LongComputeUnit, where the LCMP state and its 64-bit signed compare -- which
  no microcode reaches -- are gone.
- **Left for item 17:** make `lneg_sw` reach `ladd_sw` (or sit next to it), then
  let `needsLongAdd` go back to hardware-only, recovering the ~400 LE adder per
  core on microcode-long presets. It changes every ROM.
- **Proved red** on ce37f84b (the default pipeline built LCMP for a microcode
  lcmp; an lneg-only pipeline built the compare) and on the intermediate
  1d7187b5 (`lneg` → CU_LADD named on every microcode-lneg preset).

- **On the board:** CYC5000 (`cyc5000Serial`, lcmp in microcode, so the LCMP
  state is gone) DoAll 68/68, timing MET, at fde3424c.

Guard: `spinalhdl/src/test/scala/jop/core/LongAluFlagTest.scala` and
`spinalhdl/src/test/scala/jop/config/MicrocodeCuReachabilityTest.scala` -- the
latter walks the microcode from every `_sw` handler (fall-through, branches and
their delay slots, up to `nxt`) and fails on any compute-unit operation the
configuration does not build.


<a id="item-13"></a>

### Item 13 — ~~`java/apps/Small` `make clean` deletes `HelloWorld.jop`~~ — CLOSED 2026-12-09: clean removes only APP_NAME's products

**`java/apps/Small` `make clean` deletes `HelloWorld.jop`** — `JOP_OUT`
derives from `APP_NAME`, which defaults to HelloWorld. Cost a sim failure
and nearly a wrong SMP result. Build HelloWorld last, or `rm -rf build`.

**Closed 2026-12-09.**

- **It was every image, not just HelloWorld's.** All Small apps compiled
  into one shared classes/pp tree, in the directory that holds the images,
  and `clean` was `rm -rf $(BUILD_DIR)`. Cleaning any app deleted every app's
  `.jop`.
- **Each app now builds in `BUILD_DIR/work/$(APP_NAME)`.** Image paths are
  unchanged.
- **`clean` removes only that app's files:** its work directory, its `.jop`,
  and the `.txt`, `.link.txt` and `.stats.txt` JOPizer writes beside it.
- **`clean-all` removes everything,** and `java/Makefile`'s `clean` uses it.
- **Plain `make clean` still cleans HelloWorld,** because that is what plain
  `make` builds.
- **Left open:** `java/apps/JvmTests` and `JbeBench` have the same
  shared-directory `clean`.

Guard: `.github/scripts/check-app-clean.sh`, in `make check-build`. It runs
the real Makefile against a scratch build tree with two apps planted. It
requires that cleaning one leaves the other, and that `clean-all` empties the
directory. Proved red on HEAD: either `clean` deleted all 12 planted files,
and there was no `clean-all`.


<a id="item-14"></a>

### Item 14 — ~~Stack cache SDRAM integration — 3-bank rotation verified in BRAM, needs per-core regions~~ — CLOSED 2026-10-13: done, as item 133

> **CLOSED 2026-10-13, by the docs review that found this line stale.** The
> work it asked for landed under [item 133](#item-133): per-core spill regions
> (`spillBaseAddr`, `stackRegionWordsPerCore`), the region bounded and its
> overflow wired to `EXC_SPOV` (2026-09-15), the cache flushed on a GC halt so
> SMP and deep stacks coexist (2026-09-16), and hardware passes on external
> memory: `DoAll` 68/68, `DeepAll` and `ThreadAll` on the Wukong's DDR3
> (2026-10-02) and SDR (2026-10-03, [item 162](#item-162)). Nothing open
> remains under this number. Turning it on for `ep4cgx150DbFull` is
> [item 67](#item-67), and timing margin is [item 163](#item-163).

**Stack cache SDRAM integration** — pre-existing; 3-bank rotation verified
in BRAM simulation, needs per-core stack regions on SDRAM.

<a id="item-15"></a>

### Item 15 — ~~`GcPauseTest` on the Wukong boards — never run — DONE~~

~~**`GcPauseTest` on the Wukong boards** — never run~~ — **DONE
2026-08-07.** Wukong XC7A100T + DDR3, `wukongFull` at 100 MHz: minor pause
**worst 11.840 ms / mean 11.813** over 63 collections, sweep 1624
ns/handle, copy **87%** of the pause (the other boards are 79-82%), major
`MAJOR OK` with retained 64/64 and `corrupt 0`, free 262 MB.
`GcMajorPauseTest` at 36k live: **681.2 ms**, the best of the four boards
measured — sort never runs. (The CYC5000 was measured too — see item 24.)
The A-E115FB DDR2, 2026-10-12: **779.0 ms** at 36k live (mark 447.1, compact
330.3), linear from 223.2 ms at 6k, corrupt 0.

<a id="item-16"></a>

### Item 16 — ~~Colorlight i5 SDRAM ("stage 2" of that board's bring-up — unrelated to~~

~~**Colorlight i5 SDRAM ("stage 2" of that board's bring-up — unrelated to
the GC stages elsewhere in this document)**~~ — **DONE** (`a7fdf93`). 8 MB working on
hardware, DoAll 66/66 at 1 Mbaud. `BmbSdramCtrlWide` added for the 32-bit
part; `MemoryControllerFactory.createSdr` selects on `layout.dataWidth`.
Remaining i5 work is ordinary: raise the clock above 40 MHz, and try SMP now
that block RAM is only 21% used. See `docs/boards/colorlight-i5-bringup.md`.

<a id="item-23"></a>

### Item 23 — ~~`f_multianewarray` handles exactly 2 dimensions — FIXED~~

~~**`f_multianewarray` handles exactly 2 dimensions**~~ — **FIXED
2026-08-06.** It was hardcoded to `dim == 2` and printed "dimensions not
supported" for anything else, so `new int[a][b][c]` was an unimplemented
trap. `JVMHelp.multiNew` now builds any nest up to `MAX_ARRAY_DIM = 8` by
recursing one level at a time. The spec allows 255, but a runaway nest would
overflow the stack part-way through allocating and leave a half-built
structure, which is worse than a clean refusal.

The part that mattered was never the loop, it was the **GC metadata**: only
the innermost level carries the element type and every level above it is a
reference array. Getting that wrong at two levels was `78cc968` — inner
arrays typed `IS_OBJ`, collector unable to size them or scan their elements,
premature collection with no visible fault. `MultiDimTest` checks 3-D and
4-D primitive, 3-D reference and the degenerate zero-length shapes **after**
30k rounds of churn and two full mark-compacts, because DoAll's `MultiArray`
passed throughout that defect and reading values back proves nothing.
10/10 on EP4CGX150 and XC7A100T, `MultiArrayGcTest` OK, DoAll 66/66.

What it did **not** close is the missing element class — now **item 26**,
so it is not buried inside a finished item.

**Executed in CI since 2026-12-09 ([item 150](#item-150)):** `make -C java jopsim-gc` (README step 3d) runs `MultiDimTest` in JopSim and needs `MULTIDIM OK 10 checks`. The 10/10 hardware results above are records from 2026-08-06, not re-executed.

<a id="item-26"></a>

### Item 26 — ~~Reference arrays carry no element class — FIXED~~

~~**Reference arrays carry no element class**~~ — **FIXED
2026-08-07.** Arrays now carry a descriptor `(dim << 24) | elem` in handle
word **`GC.OFF_ELEM = 6`**, and JOPizer emits the same encoding for array
constant-pool entries. `elem` is a primitive code 4..11 or the element
class's struct address (always >= 16, so they never collide). This is the
information HotSpot keeps in an `ObjArrayKlass` — `_element_klass` plus
`_dimension` — so `checkcast`/`instanceof` are now the ordinary check:
equal dimensions, then an element subtype walk, with covariance falling out.

**Costs no memory.** `HANDLE_SIZE` is 8 and only 0-5 were used, so word 6
was already allocated. `OFF_TYPE` stays a small code, so the GC's tracing
paths are untouched — that was the constraint that mattered.

`anewarray` turned out to already *receive* the component type and discard
it (`// ignore cons ... should be different for the GC!!!`). Because a plain
class address has a zero dim field, `desc = cons + (1 << 24)` promotes
either a class or an existing descriptor by exactly one dimension, which
makes `new Foo[n]` and `new int[n][]` the same line of code.

Now exact, all previously wrong: `(Derived[]) x` where x is `Base[]`
**rejected** (was accepted), `(Base[]) derivedArray` accepted (covariance),
`int[][]` distinguished from `int[]` in both directions. `ArrayCastTest`
23/23 on **EP4CGX150, XC7A100T and Colorlight i5**; `MultiDimTest` 10/10 on
all three; DoAll 66/66, `MultiArrayGcTest` OK, `GcStressTest` 240k+ rounds
clean.

**The three follow-ups are done too (2026-08-07).**
- `f_aastore` now performs the covariant store check and throws
  `ArrayStoreException` (a class JOP's JDK subset did not have — likely part
  of why this was never implemented). The common case is inlined: a 1-D
  reference array whose element class is exactly the value's class, three
  reads and no call, because a helper call is ~142 cycles on a hot path.
- `(Cloneable) arr` and `(Serializable) arr` now succeed. Arrays have no
  interface table, so JOPizer emits the two class-info addresses into the
  special-pointer block and `JVMHelp.init` reads them — the equivalent of
  HotSpot's `ArrayKlass` declaring those interfaces.
- The **WCET bound is unchanged at `@WCA loop <= 5`**, and the earlier
  concern was wrong: the array path and the object path in `f_checkcast`
  are mutually exclusive, so it is still one walk. The new element walk in
  `classAssignable` is annotated accordingly.

`ArrayCastTest` is now **36 checks**, passing on EP4CGX150, XC7A100T and
Colorlight i5. DoAll 66/66, `MultiDimTest` OK, `GcStressTest` 240k+ clean.

**Pinned since 2026-12-09 ([item 150](#item-150)):** the verdict line carries the count, and CI's ArrayCastTest differential needs `ARRAYCAST OK 36 checks` from the RTL, with every line equal to JopSim's.

<a id="item-27"></a>

### Item 27 — The `aastore` type check's cost was never measured

**The `aastore` type check's cost was never measured.** Item 26 added
a covariant store check to `f_aastore`, which every reference-array store
goes through. The common case is inlined — three reads and no call, chosen
because a helper call is ~142 cycles — but "chosen because" is reasoning,
not measurement, and this document's record on that is four wrong out of
five. Nothing in the suite times array stores, so the check could be costing
a few percent or a third and nobody would know. Needs a store-heavy
microbenchmark, or the item 11 application benchmark, before the design is
called settled.

<a id="item-28"></a>

### Item 28 — ~~`DoAll` dies at `CollectionTest` on the Wukong — FIXED~~

~~**`DoAll` dies at `CollectionTest` on the Wukong**~~ — **FIXED
2026-08-08. Three real hardware defects, `wukongFull` now DoAll 66/66** with
every compute unit in hardware (was 59/66 with a crash).

| # | defect | symptom |
|---|---|---|
| 1 | **FCU compare**: a lone zero operand fell through to the exponent compare | `0.75f <= 0` TRUE |
| 2 | **DCU compare**: identical defect in the sibling unit | same, for double |
| 3 | **DCU divider**: dropped its last quotient bit | `Math.sqrt(9.0)` = 3.345 |

**[Full journal →](status/item-28.md)** — 207 lines of investigation detail.

<a id="item-17"></a>

### Item 17 — `needs*Compute` predicates understate compute-unit reachability

**`needs*Compute` predicates understate compute-unit reachability.**
`621aac7` used them to skip instantiating unused CUs and regressed the JVM
suite 66/66 -> 56/66; reverted in `eda6de7`. The area win is real (~474 LE
per core, ~5,700 across 12 cores) and worth recovering, but needs a
predicate that asks *"can any dispatch path reach this unit"* rather than
*"is any bytecode set to Hardware"*. Two known ways the current ones
understate it:
- `needs*Compute` is `isHw(...)`, i.e. `impl == Hardware` only. A bytecode
  set to `Microcode` that reaches a CU is invisible. The `lmul` require at
  `JopCoreConfig.scala:353` documents exactly that (`lmul_sw` drives the ICU
  via `sthw`), so the predicates were known incomplete *before* `621aac7`
  relied on them.
- ~~`JumpTable.useAlt` fails open~~ — **fixed** (`useAlt` now throws). It had
  kept the `_hw` (CU) handler when a bytecode was set to `Microcode` with no
  `_sw` alternate. `BytecodeConfig.validate` was supposed to catch that via
  the `NoMicrocode` constraint, but only 12 of the 19 bytecodes lacking a
  `_sw` were marked — `idiv`, `irem`, `fneg`, `i2f`, `f2i`, `fcmpl` and
  `fcmpg` were `JavaOk`, so `mc` passed validation and then silently
  dispatched to a compute unit. (`fneg` turned out to be the opposite case:
  pure microcode already, with no `_hw` variant at all. It needed the
  missing `fneg_sw` label, not a restriction — now fixed, so 18 remain.) Both layers are now correct and
  `JumpTableResolutionTest` pins them against each other.

**The exact dispatch path is still unexplained** — on paper the default
config reaches no CU at all, so removing them should be free. Reproduce with
`JopJvmTestsBramSim` (default config, no board involved); it fails in ~15 min.
Do not re-land the optimisation without that sim passing 66/66.

**2026-12-09, from [item 12](#item-12): the dispatch path is found.** `lneg_sw`
(`asm/src/jvm_long.inc`) ends "fall through to ladd_sw", but what follows is
`ladd:`/`ladd_hw:`, which issues `sthw CU_LADD` -- so a microcode `lneg`, the
default everywhere, runs on the long unit's adder. Gating the adder on "ladd/
lsub/lneg in hardware" failed exactly this item's ten JVM tests (58/68).
`needsLongAdd` now counts `lneg = mc`, and `MicrocodeCuReachabilityTest` walks
every `_sw` handler and fails on any compute-unit operation the build lacks.
Left here: make `lneg_sw` reach `ladd_sw`, then return `needsLongAdd` to
hardware-only (~400 LE per core on microcode-long presets; changes every ROM).

<a id="item-18"></a>

### Item 18 — Software/microcode fallback coverage is uneven — 18 of 32 configurables

**Software/microcode fallback coverage is uneven** — 18 of 32 configurable
bytecodes have no `_sw` microcode handler, so their only non-hardware path
is the Java trap. Per-operation cycle costs already exist in
`docs/architecture/compute-unit-design.md` (ICU/FCU/LCU/DCU tables); what
follows is the coverage summary.

| group | has `_sw` | no `_sw` (Java trap only) |
|---|---|---|
| int | imul | idiv, irem |
| long | ladd, lsub, lmul, lneg, lshl, lshr, lushr, lcmp | — |
| float | fneg, fcmpl, fcmpg | fadd, fsub, fmul, fdiv, i2f, f2i |
| double | — | all 12 (dadd, dsub, dmul, ddiv, i2d, d2i, l2d, d2l, f2d, d2f, dcmpl, dcmpg) |

All 20 without one default to `Java`, which the jump table turns into
`invokestatic`, and all 20 are now marked `NoMicrocode` so asking for `mc`
is rejected rather than silently dispatched to a compute unit (item 17).

**The silent-misconfiguration part of this is closed**: `useAlt` throws, the
constraint table matches the ROM, and the four bogus float alternates are
gone. What remains is purely how much microcode to write — items 19 and 20.

**Long is fully covered, float has three of nine, double none.**

<a id="item-19"></a>

### Item 19 — Write the missing `_sw` microcode handlers

**Write the missing `_sw` microcode handlers.** Goal: a microcode fallback
for *all or most* configurable bytecodes, so that any board can trade area
for cycles without dropping to the Java trap.

**Coverage vehicle: `ep4cgx150McFallback`** — selects 11 of the 12 `_sw`
handlers and is the regression build for this item.

Eleven, not twelve, because **`imul_sw` and `lmul_sw` are mutually
exclusive** and no single build can run both. `imul_sw` is a self-contained
shift-add loop that touches no compute unit, and it is selected by
`imul = mc`. `lmul_sw` computes its partial products on the ICU's
`imul`/`imul_wide`, and that multiplier is only built when `imul = hw`
(`IntegerComputeUnitConfig.withMul` is `needsIntMul`). So `imul = mc` gives
`imul_sw` but breaks `lmul_sw`, and `imul = hw` fixes `lmul_sw` but stops
selecting `imul_sw`. This preset takes `imul = hw` and covers `lmul_sw`.
`imul_sw` is covered instead by every default-config sim, since `imul`
defaults to `Microcode` — so the *set* of tests covers all 12 even though no
single one does. It paid for itself on its
first run by surfacing the `lmul` configuration defect (item 22). Run it with
`make -C fpga/qmtech-ep4cgx150-sdram full-mc-fallback`, or in simulation via
`JopJvmTestsMcFallbackSim` (nightly in CI). **New handlers must be added to
it**, or they get no coverage at all: JOP's defaults select very few `_sw`
handlers, which is how `lmul` went years without anything executing it.
Six of the eight gaps outside the double group are small; the double group
is item 20.

Per-operation cycle costs for the alternatives are already tabulated in
`docs/architecture/compute-unit-design.md`.

~~`fneg`~~ — **done**, and it cost nothing: its default handler was already
pure microcode (`ldi 0x80000000; xor`), it simply lacked the `fneg_sw` label
that `useAlt` looks for. Two labels on one address, ROM byte-identical.

~~tier 1 (`fcmpl`, `fcmpg`)~~ — **done**. `fcmpl_sw`/`fcmpg_sw`, 97 ROM
words for the pair, sharing one body that differs only in the NaN result.
**No new `ldi` constants**: the serial pool is the binding one at 30 of 32
and `ldi` is a hard 5-bit field, while the ROM had ~2000 words free, so
0x7FFFFFFF and 0x7F800000 are derived from constants already present
(`-1 >>> 1`, `(255 << 24) >>> 1`) rather than added. Verified against IEEE
semantics over 1152 cases (NaN, ±0, ±Inf, denormals, non-canonical NaN
payloads), by `JopJvmTestsMcFcmpSim` (DoAll 66/66 in simulation with both set
to `mc`), and **on hardware** — `colorlightI5Sdram` now selects them, so the
i5 runs DoAll 66/66 with the microcode actually executing. That preset
change is the point: a build left on the default Java path never executes
these handlers, so "DoAll passed on hardware" would otherwise have said
nothing about them.

The i5 is a natural home for that because it has no FCU, so its alternative
was the ~600-cycle SoftFloat32 trap against ~30 cycles of microcode. It is
**not** the only one: `ep4cgx150McFallback` selects the same handlers plus
every other working `_sw`, and passes DoAll 66/66 on EP4CGX150 hardware
(worst-case setup slack +0.970 ns). Two boards, so unplugging either does
not lose the coverage.

| tier | bytecodes | effort | why |
|---|---|---|---|
| 2 | `i2f`, `f2i` | moderate | normalise/denormalise: count leading zeros, shift, assemble exponent |
| 3 | `idiv`, `irem` | moderate | restoring division loop. Lowest value of the three: the ICU already does it in ~36 cycles and the Java trap in ~1300, so this only pays for a board that wants neither |

Each one is done when: the `_sw` handler exists in `asm/src/jvm.asm`, its
`BytecodeEntry` constraint moves `NoMicrocode` -> `JavaOk`, the coverage
expectation in `JumpTableResolutionTest` is updated (it is deliberately
pinned so this cannot pass unnoticed), and DoAll passes 66/66 with that
bytecode set to `mc` — not merely with the default config, which would not
execute the new handler at all.

20a. **`lmul` in microcode on a board with no multiplier — a gap, but not
worth closing.** Raised because `imul = mc, lmul = mc` is rejected, which
looks like a hole in "a microcode fallback for all or most bytecodes".

It is a gap in the *matrix*, not in *capability*. The zero-multiplier
configuration is the **default** — `imul` defaults to `Microcode` (a
self-contained shift-add loop needing no CU) and `lmul` to `Java` — and it
passes DoAll 66/66 in `JopJvmTestsBramSim`. So a board with no ICU
multiplier already has a working `lmul`.

Closing the gap means a CU-free `lmul_sw` built from three shift-add
products. `imul_sw` alone is ~775 cycles for one 32x32, so three partial
products is **~2300+ cycles against the Java trap's ~1200** — the microcode
version would be roughly twice as slow as what it replaced. That inverts the
usual argument for microcode fallbacks, which exists because the Java trap is
normally 20-100x worse.

Caveat on the comparison: the ~1200 figure is from
`compute-unit-design.md` and Java `f_lmul` computes its partial products with
the `imul` *bytecode*, so its real cost tracks whatever `imul` is set to. It
has not been measured with `imul = mc`. The direction is clear enough to not
act on, but the number is not load-bearing — measure before revisiting.

<a id="item-20"></a>

### Item 20 — Decide whether the double group gets microcode at all

**Decide whether the double group gets microcode at all** — measure before
committing. All 12 (`dadd`, `dsub`, `dmul`, `ddiv`, `i2d`, `d2i`, `l2d`,
`d2l`, `f2d`, `d2f`, `dcmpl`, `dcmpg`) currently reach only SoftFloat64 at
~3000-5000 cycles, against ~14 cycles on the DCU. Microcode would land
somewhere between, but it is a large piece of work for a group most JOP
applications use rarely.

**ROM budget is not the constraint for items 19 or 20's smaller tiers.**
The ROM is 4096 words (`pcWidth = 12`) and the largest variant, serial,
uses 2055 — so ~2040 words are free, and `pcWidth` can go to 16 if it ever
is the constraint. For scale: all 13 existing `_sw` handlers together are
176 words, the largest being `lsub_sw` at 38. Tier 1-3 would add perhaps
150-250. A full software double group is the only thing on this list large
enough to make ROM size worth checking again — the DCU's 12 dispatch stubs
are 90 words, but real SoftFloat64-equivalent microcode is a different
order.

Unlike item 19 this is a genuine question, not a task: the honest answer may
be that double stays Java-trap-or-DCU. Worth deferring until there is an
application benchmark (item 11) that shows whether double is on any hot
path. `dcmpl`/`dcmpg` are the exception — they are as cheap as their float
counterparts in tier 1 and could be done with them.

<a id="item-22"></a>

### Item 22 — ~~Five `_sw` handlers exist but do not work — RESOLVED. It was two~~

~~**Five `_sw` handlers exist but do not work**~~ — **RESOLVED**. It was two
different faults, and only one was in microcode.

**`lmul_sw` was never broken.** It needs the ICU's *multiplier*, and
`IntegerComputeUnitConfig.withMul` is `needsIntMul`, i.e. `imul == Hardware`
specifically. The `require` guarding it checked `needsIntegerCompute`
(`isHw("imul","idiv","irem")`), which `idiv = hw` satisfies on its own — so
`idiv = hw, imul = mc, lmul = mc` passed validation and then built an ICU
with **no multiplier at all**. `sthw 3` had nothing to dispatch to and lmul
returned garbage: 6 DoAll failures, the float and double ones because
SoftFloat32/64 call lmul for mantissa multiplication.

With `imul = hw` the same handler passes DoAll 66/66. The `require` now
checks `needsIntMul` and says why `idiv/irem = hw` is not sufficient.

Worth recording how this looked from outside: a handler that had never been
executed, documented as broken, produced exactly the failure signature of a
broken handler — and was fine. The evidence that it was "broken" and the
evidence that it was "fixed" were both inference rather than measurement.

**`fadd_sw`/`fsub_sw`/`fmul_sw`/`fdiv_sw` were genuinely dead** — I/O
handlers for the BmbFpu peripheral, writing to 0xF0-0xF3 which stopped
decoding when that peripheral was removed. Deleted, along with their
`fpu_*` address constants. Those four bytecodes are now `NoMicrocode`, which
is true rather than merely enforced.

Net: `altEntries` goes 16 -> 12, and all 12 are real. "Has an alternate" and
"has a *working* alternate" mean the same thing again, so
`JumpTableResolutionTest`'s `noSw == noMc` invariant is now sufficient as
well as necessary.

### Boards

<a id="item-21"></a>

### Item 21 — Colorlight i5 is EBR-bound in BRAM-only builds, not logic-bound

**Colorlight i5 is EBR-bound in BRAM-only builds, not logic-bound** — with
64 KB of on-chip main memory it sat at 71% block RAM against 30% of LUTs.
Moving main memory to SDRAM inverts that to **21% block RAM / 42% LUTs**, so
SMP and extra compute units are now worth trying; they were not possible
while a single core consumed 71% of the EBR, which is why the board went to
SDRAM before anything else. It is also the only board on the open-source
toolchain, so it is the natural place to notice yosys/nextpnr-specific
breakage before it reaches the vendor flows.

### Coupling — read before sequencing any of this

**Items 1, 2 and 11 share one missing artefact: a multi-core application that
allocates.** They look independent and are not.

- Item 1 (shared card table) is ~1-2 days, and the *test* is the bulk of it. The
bug is "a young object reachable only from a tenured object written by another
core is collected while live". Demonstrating that needs two cores allocating
and storing cross-generation references — i.e. exactly such an application.
- Item 2 is vacuous today *because* no such application exists:
`JopIhluGcBramSim` falls back to a single-core app, so core 1 never boots.
- Item 11 needs the same thing as its first slice, before it grows into a
benchmark that can answer the arbiter and cache questions.

So build the application once and it serves all three: it makes item 2's test
meaningful, gives item 1 something that can fail before the RTL changes, and is
the beginning of item 11. Doing them in the other order means writing a
throwaway harness twice.

**Third coupling**: item 20 (does double deserve microcode?) is not answerable
without item 11 either. It is a cost/benefit question about a group of bytecodes
whose usage frequency nobody here has measured, and writing ~12 handlers to find
out is the expensive way round. Item 19's three tiers are *not* coupled to it —
they are small enough to be worth doing on their own merits.

**Second coupling, weaker**: items 4 and 6 may be the same defect. The copy
phase's problem is placement — the handle table is far larger than the cache and
a handle is exactly one cache line. `compactAndSweep` walks `useList` the same
way, so the unexplained major-GC constant may have the same cause. Check that
before treating them as separate projects.

---

**Confirmed with a number, 2026-08-18.** The SDRAM stage uses **12/56 DP16KD
(21 %)**; the BRAM stage, for only **64 KB** of main memory, uses **40/56
(71 %)** with 16 blocks free. So the BRAM stage cannot be grown enough to hold
an application benchmark — `JbeBench.jop` alone is 64 KB of code before any
heap — which is why the i5 has to run its benchmarks over SDRAM.

<a id="item-37"></a>

### Item 37 — ~~The method cache dominates real memory traffic — 62 % of DoApp's BMB transactions~~ — CLOSED 2026-11-11: since item 51's 8 KB default, bytecode fill is 3-6 % of stall

**CLOSED 2026-11-11: the method cache stopped dominating when
[item 51](#item-51) made 8 KB/64 blocks the default (2026-08-20), and a
re-measurement at HEAD finds it still doesn't.** `DoAppPerf` on the Wukong's
dual build (`wukongDualIndependent`, de2dfe4), both halves at once:

| bytecode fill | Kfl | UdpIp | Lift |
|---|---|---|---|
| share of stall, SDR 100 MHz | 5.0 % | 3.0 % | 2.7 % |
| share of stall, DDR3 100 MHz | 5.6 % | 3.6 % | 3.0 % |
| share of all cycles, SDR / DDR3 | 1.5 / 1.6 % | 1.1 / 1.2 % | 0.9 / 0.9 % |
| cycles per iteration, both memories | 92 | 157 | 48 |

- **Before:** with the 2 KB cache, bytecode fill was 47-63 % of Kfl's and UdpIp's
  stall on three boards ([item 50](#item-50)).
- **Unchanged since August.** The fills cost the same cycles per iteration as on
  2026-08-20 to within 0.1 %, and so do Kfl and Lift in total, on both memories.
  UdpIp is 1.2 % slower on SDR (indirection +14 %, `idle/direct` −6 %) and 0.3 %
  slower on DDR3. Not investigated. One difference: the image is 63 KB against
  August's 65 KB, so code and data sit at different addresses.
- **Where stall goes now:**
  - `idle/direct`, 30-41 % of stall, which is mostly the calls' reads
    ([item 179](#item-179));
  - statics, 40-42 % of Kfl's ([item 54](#item-54));
  - handle and array indirection, 57-61 % of Lift's.

Captures: `docs/measurements/perfcnt/2026-11-11-wukong-{sdr,ddr3}-recheck.txt`.
Timing on that build fails by 0.364 ns on the SDR controller's `sdram_DQ` output
enables, the same 16 endpoints as the August builds; every core path meets.

**No guard.** This is a measurement, and the check is to re-run `DoAppPerf` on a
board.

**The method cache dominates real memory traffic.** `DoAppAcacheSweepSim`
attributes every BMB transaction to the memory-controller state that issued
it, over Kfl + UdpIp + Lift: **bytecode fill 62.3 %**, direct access 18.5 %,
statics 15.0 %, and ALL array traffic 4.2 %. If real-application memory cost
is worth attacking, it is here.

**MEASURED IN TIME 2026-08-19 (`DoAppMemTimeSim`), and the headline above is
wrong in two ways.** `memBusy` is what stalls the pipeline, so counting the
cycles it is high and attributing each to `debugMemState` converts transactions
into time. Every state is named, so nothing is unattributed.

**First correction: the 62 % was Kfl alone, not "Kfl + UdpIp + Lift".**
`DoAppAcacheSweepSim` samples a 12 M-cycle window at the default 100 MHz, and
DoApp calibrates each benchmark to one simulated second — so the window never
reaches UdpIp or Lift. Dropping the declared clock to 5 MHz shrinks the
calibration 20x and fits all three.

**Second correction: the mix is completely different per benchmark.**

| stall share | Kfl | UdpIp | Lift |
|---|---|---|---|
| **bytecode fill** | **65.9 %** | 45.1 % | **14.6 %** |
| handle deref + element + bounds | 8.6 % | 35.9 % | **78.1 %** |
| statics | 25.5 % | 13.5 % | 7.2 % |
| idle/direct | **0 %** | **0 %** | **0 %** |
| stalled cycles | 13.1 % | 11.2 % | 8.1 % |

Weighted over all three, bytecode fill is **47.7 %** of stall cycles, handle and
array indirection **33.0 %**, statics **17.7 %**.

**So the method cache is the right target for Kfl, half the story for UdpIp,
and the wrong target for Lift**, where handle dereference and array element
access dominate at 78 %. Optimising it would have looked like a 62 % win and
delivered nothing on a third of the suite.

**Three things worth keeping:**

1. *Direct access is free.* 18-38 % of transactions issue from `IDLE`, and
  `READ_WAIT`/`WRITE_WAIT` are explicitly not-busy states (matching VHDL
  rd1/wr1) — the core does not wait. **Zero** stall cycles on every benchmark.
  Strike it from the attack surface.
2. *Lift's few bytecode fills are enormous:* 2,595 transactions for 151,485
  stall cycles, **58.4 cycles each**, against 1.40 for Kfl. Rare misses on large
  methods, not a steady stream. A bigger cache and a faster fill are different
  fixes; Lift needs the former, Kfl the latter.
3. *Statics cost exactly 2 cycles every time* on all three — one in
  `GS_READ`/`PS_WRITE`, one in `LAST`. A predictable, uniform 17.7 % that no
  cache currently touches.

**MEASURED ON SDR 2026-08-19 (`DoAppMemTimeSdrSim`), and the BRAM caveat was
justified — one conclusion above does NOT survive.** Same instrumentation
(`MemProfile`), real W9825G6JH6 timings at a real 80 MHz, Kfl:

| Kfl | BRAM | **SDR 80 MHz** |
|---|---|---|
| stalled cycles | 13.1 % | **53.9 %** |
| bytecode fill | 65.9 % | 58.7 % |
| **idle/direct** | **0 %** | **18.4 %** |
| statics | 25.5 % | 17.7 % |
| handle + element + bounds | 8.6 % | 5.2 % |
| cyc/txn (bytecode fill) | 1.40 | 8.68 |

**The harness is validated:** 53.9 % independently reproduces item 38's 53.8 %
for Kfl, measured a completely different way (BRAM-vs-SDR throughput ratio
there, cycle attribution here).

**"Direct access is free" was a BRAM artefact.** It costs 0 % of stall on BRAM
because `READ_WAIT`/`WRITE_WAIT` complete next cycle, and 18.4 % on SDR where a
read is ~8.5 cycles. Striking it from the attack surface, as recorded above,
would have been wrong on every real board.

The clock cannot be scaled down for an SDR run the way it can for BRAM:
`clockFreqHz` feeds both the controller's ns-to-cycle conversion and DoApp's
one-second calibration, so lowering it makes memory artificially cheap. Kfl
alone therefore takes 272 M cycles; UdpIp and Lift need either a much longer
run or the hardware counters (item 50), which is the better route now they
exist.

<a id="item-50"></a>

### Item 50 — ~~Memory-stall profile measured on real memory, on hardware — DONE~~

**DONE 2026-08-19.** The BRAM profile in item 37 was never going to transfer,
and it did not. Measured with the `IO_PERFCNT` counters on three boards
covering two memory technologies, two FPGA vendors and three toolchains, plus
an SDR simulation as a cross-check.

| board | bench | stall % | bytecode fill | idle/direct | statics | indirection |
|---|---|---|---|---|---|---|
| A-E115FB **DDR2** 75 MHz | Kfl | 52.2 % | **62.8 %** | 15.6 % | 16.6 % | 5.1 % |
| | UdpIp | 51.9 % | 53.0 % | 19.0 % | 7.8 % | 17.1 % |
| | Lift | 30.0 % | 3.1 % | 29.5 % | 6.8 % | **60.7 %** |
| CYC5000 SDR 80 MHz | Kfl | 61.4 % | 56.8 % | 20.9 % | 18.1 % | 4.4 % |
| | UdpIp | 60.8 % | 46.6 % | 25.2 % | 9.4 % | 15.6 % |
| | Lift | 38.9 % | 2.2 % | 42.1 % | 8.0 % | 48.0 % |
| Colorlight i5 SDR 40 MHz | Kfl | 46.4 % | 61.5 % | 16.1 % | 17.1 % | 5.5 % |
| | UdpIp | 46.0 % | 50.3 % | 19.8 % | 8.6 % | 18.2 % |
| | Lift | 26.0 % | 4.0 % | 29.7 % | 7.6 % | 59.2 % |

**[Full journal →](status/item-50.md)** — 391 lines of investigation detail.

<a id="item-51"></a>

### Item 51 — ~~The method cache is capped at 2 KB~~ — FIXED. Default is now 8 KB/64 blocks: **+35 % Kfl, +27.7 % UdpIp**, validated on FOUR BOARDS

**Why this matters.** Item 50 measured where stall time goes on real memory:
bytecode fill is **62.8 % of Kfl's stall and 52.9 % of UdpIp's**, and stall is
~52 % of all cycles. So the method cache owns roughly **a third of every cycle
Kfl executes** (0.522 x 0.628 = 32.8 %; UdpIp 27.5 %; Lift 0.9 %). It is the
largest single line item in the whole profile, and item 50 also showed that a
32 KB L2 in front of DRAM takes only 3 % off it — the fix has to be in the
method cache itself, not behind it.

**[Full journal →](status/item-51.md)** — 398 lines of investigation detail.

<a id="item-38"></a>

### Item 38 — ~~Measure DoApp's memory-stall fraction~~ — **ANSWERED 2026-08-18: 34-55 %**

`DoAppBramSim` runs the same binary against BRAM and compares per MHz with the
EP4CGX150 SDR hardware figures:

| benchmark | BRAM /MHz | SDR @80 /MHz | **stall share** |
|---|---|---|---|
| Kfl | 209.6 | 96.8 | **53.8 %** |
| UdpIp | 97.4 | 44.0 | **54.8 %** |
| Lift | 240.2 | 158.6 | **34.0 %** |

**Real applications lose a third to a half of their throughput to memory
latency.** So memory-system work IS worth doing on real code — which was the
open question — and this is the ceiling on all of it: roughly **2x on Kfl and
UdpIp, 1.5x on Lift**, if memory latency were eliminated entirely.

Internally consistent with what was already known: Lift has the LOWEST stall
share, matching the cache A/B where Lift gained most from the object/array
caches (its working set fits them), while Kfl and UdpIp stay partly
memory-bound even with caches and showed the per-MHz gain at 36 MHz.

**Method note worth reusing.** DoApp calibrates each benchmark to one *simulated*
second, which at a declared 100 MHz is 100 M cycles apiece — the first attempt
ran out at 400 M cycles without finishing Kfl. The harness now takes a declared
`clkMhz`, and lowering it to 5 shrinks the calibration target proportionally
**with no effect on the per-MHz result**: reported rate is `N x clkFreq /
cycles`, so `rate / (clkFreq/1e6)` is `N x 1e6 / cycles` — iterations per
million cycles, with `clkFreq` cancelled.

**Caveats.** BRAM is not zero-latency (single-cycle accept, next-cycle
response), so the true stall share is slightly higher. The figures are for the
EP4CGX150 SDR path; a DRAM board with an L2 will differ.

<a id="item-39"></a>

### Item 39 — The L2 hit path is serial — 3 cycles per hit, 58-61 % of the DRAM access interval

**`LruCacheCore` serves every request through one FSM, hit or miss.**
`IDLE -> TAG_COMPARE -> CHECK_HIT` is 3 cycles for a read hit, 4 with
`WRITE_HIT`. On `jbe.Scale` that floor is 28 cycles/access with no misses at
all, against 48.7 measured on DDR3 and 46.5 on DDR2 — **58 % and 61 % of the
whole interval is the cache servicing hits one at a time.**

The MSHR work made MISSES concurrent; hits were left strictly serial. Worth
at most 48.7 -> 28 on that benchmark, and gated by item 38 for real code.

<a id="item-40"></a>

### Item 40 — A leaner MSHR entry — each holds a full cache line of write data a read miss never uses

**Each MSHR entry stores a whole cache line of write data** (128 bits
on DDR3, 256 on DDR2) even though a read miss needs none of it and only a
partial write miss does. That is what makes **8 MSHRs unroutable at 8 cores**
on the XC7A100T (94 % LUT at synthesis, congestion level 5, 27,257 node
overlaps).

Since 4 MSHRs is already an under-provision for 8 cores — each core holds one
outstanding BMB transaction — the measured 4.38x is a FLOOR for the approach,
not its best. Storing write data only for write entries, or merging into the
line at allocation, is the obvious fix.

<a id="item-41"></a>

### Item 41 — Neither 8-core DRAM build closes timing, MSHRs or not

**8-core builds do not close timing on either DRAM board**, and did not
before the MSHR work either: DDR2 -3.056 ns (was -3.059), DDR3 -0.501 ns
blocking and -0.465 ns with MSHRs. `jbe.Scale`'s `CHECK` is bit-identical
across every build, which is what makes measuring on them defensible — but
they are **measurement vehicles, not shippable bitstreams**.

The DDR2 case cannot be fixed by lowering the clock: `mem_if_clk_mhz` 150.0
at half rate floors the system clock at 62.5 MHz against the ~61 MHz needed.
The shared root cause is the `BmbMemoryController -> cmdFifo` path — item 5.

**2026-10-12, the A-E115FB back: both DDR2 builds are WORSE than August's, and
`SmpGcTest` passes on both anyway.**

| build | logic | WNS, Slow 100C (August) |
|---|---|---|
| `ae115fbDdr2SmpMshr 4 4` | 73,335 LE (64 %) | **-3.231 ns** (-1.524) |
| `ae115fbDdr2SmpMshr 8 4` | does not fit: 7,259 LABs of 7,155 ([item 53](#item-53)) | -- |
| `ae115fbDdr2SmpMshr 8 4 mcache=12/5` | 104,687 LE (91 %) | **-5.189 ns** (-3.056) |

The worst paths are the item-5 family, about 2 ns deeper: a core's `StackStage`
A register through the memory controller and arbiter into `LruCacheCore`'s
`cmdFifo` and `CardTable.mAddr` (four cores) or `BmbCacheBridge.burstAddr`
(eight). Not isolated; the logic grew ~3,000 LE at four cores since August.

`SmpGcTest` at room temperature: **`SMPGC OK`** at 4 and at 8 cores, eight
rounds each, `lost 0`, `haltLeak 0`, and the other cores' stacks scanned -- the
first multi-core GC run on DDR2. On violating bitstreams, so measurements, not
verifications; the 8-core one with the 4 KB method cache August had.

<a id="item-42"></a>

### Item 42 — Secondary-hit merging is not implemented — a request to a line being filled replays

**Secondary hits replay rather than attach.** A request to a line
already being filled is bounced back through `IDLE` instead of joining the
MSHR that is already fetching it. Deliberate: the one-in-flight-miss-per-set
rule makes merging an optimisation rather than a correctness requirement, and
leaving it out kept the first implementation tractable. Pure throughput, no
correctness impact.

<a id="item-43"></a>

### Item 43 — ~~Colorlight i5 SDRAM stage is silent~~ — FALSE ALARM, retracted same day

**Retracted 2026-08-18, hours after being raised.** The i5 SDRAM stage is fine.
It builds (49.65 MHz PASS at 40), programs, boots, and runs both benchmarks:

| | |
|---|---|
| `jbe.DoApp` | Kfl **5580**, UdpIp **2547**, Lift **7713** 1/s at 40 MHz |
| `jbe.Scale` | **287 kacc/s** single core, `CHECK 1645838336` — the same value every other board produces |

**How the false alarm happened, because it is worth not repeating.** The test
sequence was: program, run a download, download fails, then listen raw at a
sweep of bauds — silence at every one. But **the failed download had already
consumed the ready handshake**, which is precisely the trap documented the same
morning in `fpga/scripts/run_bench` and the Wukong board notes: *a previous
download attempt makes a live board look completely silent.* Reprogramming and
listening immediately gives a clean `0xAA` stream.

The download failure underneath it was mundane and also mine: `download.py`
output is block-buffered when piped, so `timeout` killed it and discarded the
buffer, producing no diagnostics at all. `fpga/scripts/run_bench` now runs it
with `python3 -u`.

**Two lessons, both already written down and both ignored in the moment:**

- **Order matters when diagnosing a silent board.** Reprogram immediately before
  listening, or the handshake state confounds the measurement. Writing the trap
  into a script does not help if the debugging is done by hand around it.
- **Silence versus garbage is a real discriminator** — and it only means what it
  is supposed to mean if the board has not been disturbed first.


<a id="item-44"></a>

### Item 44 — The compute floor C is per-configuration, so single-core latency decompositions are unsafe

**Found 2026-08-18** by trying to falsify the transaction-cost model on the
Colorlight i5 — the only board with a **32-bit SDRAM** (`BmbSdramCtrlWide`, one
op per BMB beat against the 16-bit boards' two), and therefore the only
available discriminator.

The test: subtract the compute floor C from measured cycles/access, divide by
transactions and ops-per-beat, and check the implied **ns per SDRAM operation**
is roughly a device property. It is not.

| board | SDRAM | MHz | kacc/s | cyc/acc | implied ns/SDRAM op |
|---|---|---|---|---|---|
| Colorlight i5 | 32-bit, 1 op/beat | 40 | 287 | 139.4 | **135.0** |
| Wukong SDR | 16-bit, 2 ops/beat | 100 | 621 | 161.0 | **38.9** |
| EP4CGX150 SDR | 16-bit, 2 ops/beat | 36 | 188 | 191.5 | **154.6** |

**The two boards that share a memory width AND a controller disagree by 4x**, so
the premise collapses before the i5 is considered — the test cannot
discriminate. What it does establish is that **C = 90.3 cycles/access is not
portable.** C was measured on one core configuration (the default BRAM harness);
`ep4cgx150Serial` and the Wukong SDR preset have different bytecode maps and
compute units. Subtracting the wrong C throws the entire remainder off.

**Consequence: do not derive per-operation costs from a single C.** Any
decomposition of the form `(cycles/access − C) / transactions` needs C measured
for *that* configuration. `JbeScaleBramSim` already does it; it just has to be
run per core config instead of once.

**What this does NOT invalidate:** the eight-core aggregate figure in
[the MSHR plan](architecture/nonblocking-cache-mshr-plan.md) —
`36.2 cyc/access / 9.09 txns / 2 halves = 1.99 cyc per 16-bit op` — uses no C at
all. It is a service RATE, not a latency decomposition, and stands.

**The i5 is healthy and is now a genuine third data point**: different fabric
(ECP5), different toolchain (yosys/nextpnr/ecppack), different memory width. Per
MHz on `jbe.DoApp` it beats every other board measured — figures in
[`../java/apps/JbeBench/README.md`](../java/apps/JbeBench/README.md), not
repeated here.

Two effects are confounded and separating them is the open work: a lower clock
makes fixed-ns memory latency cost fewer cycles (already documented for 36 vs
80 MHz on one board), and the 1:1 SDRAM halves operations per beat. The i5 at
40 MHz beats the EP4CGX150 at 36 MHz by 14-18 %, which is the right order for
the ops-per-beat effect but is not proof of it.


<a id="item-52"></a>

### Item 52 — The Java tools duplicate the hardware config by hand, and the copies are silently stale

**How this surfaced.** Item 51 changed one number in one place —
`JopCoreConfig.jpcWidth` 11 -> 13, `blockBits` 4 -> 6. Documenting that change
turned up **three** hand-maintained copies of the same geometry in the Java
tree, none of which moved with it, and none of which anything checks:

| copy | file | held | should be |
|---|---|---|---|
| `CACHE_BLOCKS` | `JOPConfig.java` | 16 | 64 |
| `CACHE_SIZE_WORDS` | `JOPConfig.java` | 1024 | 2048 |
| `getMaxMethodSize()` | `JOPModel.java` | `return 512;` | unclear — see below |

The first two are corrected as of 2026-08-20. **That is a patch, not a fix**,
and the next configuration change will break them again.

**Why it is worth an item rather than a shrug.** `CACHE_SIZE_WORDS` was
*already* wrong before item 51 — it declared 1024 against a hardware 512. That
error had been in the tree for years and was harmless by luck: it overstated the
cache, but in the direction that made WCET analysis pessimistic. After item 51
the same stale 1024 understates a 2048-word cache, and a WCET bound computed
from it would be **unsound** rather than merely loose. The value did not change;
the direction of its wrongness did, because the hardware moved past it. A
duplicated constant is not a small problem in a WCET tool — being conservative
by accident is not the same as being conservative.

Nothing in the current build flow reads any of them, which is the only reason
this has been survivable: `CACHE_BLOCKS` and `CACHE_SIZE_WORDS` are registered
in `jopOptions[]` but the `JOPConfig` constructor never reads them into a field
and there is no getter, and `getMaxMethodSize()` has no caller anywhere in
`java/tools`. They are dead today and wrong today. The failure mode is someone
wiring up the WCET analyser later and inheriting the drift without ever seeing
it happen.

**`getMaxMethodSize()` is left alone deliberately.** It carries its own
`// TODO get this from cache config` and its unit is ambiguous: JOP returns
512, which matched the *old* cache capacity in WORDS, while `JVMModel` and
`JamuthModel` both return 65535, which is the classfile limit in BYTES. One of
those readings is wrong and the code does not say which. Guessing a new number
for a WCET input is worse than leaving a stale one next to a TODO, so it stays
until someone establishes the unit.

**Note the constraint inverted.** Method size used to be bound by the cache
(`min(1024, 512) = 512` words); it is now bound by `METHOD_SIZE_BITS`
(`min(1024, 2048) = 1024`). Any code or analysis carrying "the cache is the
limit" is now wrong — see
[architecture/constant-dependencies.md](architecture/constant-dependencies.md)
section 3.

#### What to build instead

Two configs, not one hand-edited set:

1. **A generated config per preset.** `JopCoreConfig` is already the single
   source of truth in the SpinalHDL tree; emit the Java-side constants from it
   at generation time, the way `DramPllGen` now emits the PLL rather than
   having it hand-edited in `dram_pll.vhd` (see the EP4CGX150 PLL trap in
   section 8 — same species of bug, already solved once here).
2. **A checked-in default** for tools run without a preset, so `java/tools`
   still builds and runs standalone.

[architecture/configuration-driven-plan.md](architecture/configuration-driven-plan.md)
section 3c already proposes exactly this (`JopSimConfig.java` generated from
`JopCoreConfig`, then `JopSim.java` and `JOPConfig.java` importing from it).
That plan predates item 51 and was never executed; item 51 is the evidence for
why it should be. The plan's own example values were themselves stale (`// 16`,
`// 512`) and were corrected on 2026-08-20 — a plan to stop hand-maintaining
constants, whose constants had to be hand-maintained.

**Minimum acceptable outcome** if the full generator is too much: a build-time
cross-check that fails loudly when the Java copies and `JopCoreConfig` disagree.
The drift is only dangerous because it is silent. `constant-dependencies.md`
lists several other pairs with "NO LINK" against them (`METHOD_SIZE_BITS` vs
`MAX_BC`, `pcWidth` vs `Jopa.ADDRBITS`, `ramWidth` vs `Jopa.RAM_LEN`), so a
general checker would pay for itself well beyond the method cache.


<a id="item-53"></a>

### Item 53 — REGRESSION: the 8 KB method cache default broke 4-core Wukong SMP fit

**Found 2026-08-22 while measuring the L2 under SMP, not by anyone building
SMP** — which is the point. Memory records 4/6/8-core Wukong DDR3 SMP validated
on **2026-08-16**. The 8 KB/64-block method cache became the default on
**2026-08-20** (item 51). Nothing rebuilt an SMP bitstream in between, so the
regression sat undetected for two days.

**[Full journal →](status/item-53.md)** — 147 lines of investigation detail.

**The A-E115FB's 8-core DDR2 stopped fitting too** (2026-10-12):
`ae115fbDdr2SmpMshr 8 4` needs 7,259 LABs and the EP4CE115 has 7,155 (99 % of
LEs); August's 8-core, with the 4 KB cache, used 93 %. `mcache=12/5` fits it at
91 % ([item 41](#item-41)).


<a id="item-54"></a>

### Item 54 — Statics are Kfl's largest stall category (41 %) and no cache touches them

**Promoted out of [item 51](#item-51) on 2026-08-23**, which fixed the category
that used to dominate. This is what the profile looks like underneath it.

On the A-E115FB with the 4 KB/32-block cache, Kfl's stall decomposes to
**statics 41.2 %** (692 cycles per iteration), `idle/direct` 38.8 % (652,
[item 55](#item-55)), indirection 213, bytecode fill 123. Those absolute figures
are the load-bearing ones: item 51 showed every category except bytecode fill was
unchanged **to the cycle** across the geometry change, so the shares moved only
because the total shrank.

**Statics are a uniform 7-18 % of stall on every board and every workload**
measured in item 50 — before the method cache fix, when they were third-order.
They are now first.

**Why they are addressable.** The static region is small and its size is known at
link time, so it can live in on-chip RAM instead of going to DRAM. Nothing caches
it today: the object cache keys on handle+offset and the array cache on array
elements, and a `getstatic`/`putstatic` is neither.

**What is not yet established** — and should be, before any RTL:

- **How big the region actually is** across the benchmark set and DoAll. It is
  asserted to be small; it has not been counted.
- **Whether the cost is latency or bandwidth.** 692 cycles/iteration is a
  category total, not a per-access cost, and the access count was never
  extracted. A handful of very hot statics behaves differently from a large
  working set, and only the first is fixed by a small BRAM.
- **The SMP story.** A per-core static RAM is wrong — statics are shared mutable
  state and JOP's memory model expects them coherent. A shared arbitrated port is
  another consumer on the arbiter, which items [5](#item-5) and [31](#item-31)
  already identify as the clock ceiling. This may make the multicore case a
  different design from the single-core one.

**Suggested first step, no RTL:** count static accesses and distinct static
addresses per benchmark, from a simulation trace. That distinguishes the three
cases above and is the same discipline that made item 51 tractable — the sweep
before the design.

**Counted 2026-11-11** ([performance outlook](analysis/performance-outlook.md),
section 2.4). Two of the three questions are answered, and the third stands.

- **Size: small.** Each image's link map gives the whole static region. It is
  1.6-2.3 KB everywhere checked: DoAll 2.3 KB, DeepAll 1.6, NetTest 2.0,
  SmpGcTest 1.7, and the JbeBench loops 1.7-2.3. One RAMB36 holds any of them,
  with no tags.
- **Cost: latency.** From JopSim, run over 10,000 iterations of each benchmark
  loop:
  - Kfl makes 75.3 static accesses per iteration, UdpIp 79.1 and Lift 12.1.
  - They touch only 85, 61 and 43 distinct statics. 90 % of the accesses go to
    27, 15 and 4 of them.
  - 11-22 % of the accesses are writes.
  - Against the 2026-08-20 Wukong SDR capture, each access stalls 10-12 cycles.
    A `getstatic` is five microinstructions plus that stall, and JOPizer
    already puts the address in the operand.
  - An on-chip RAM at about two cycles an access would save about 16 % of Kfl's
    cycles, 8 % of UdpIp's and 3 % of Lift's (estimated).
- **SMP: unchanged.** The shared-state argument above still decides the design.
  A single shared RAM with fixed time-slot arbitration would keep it
  predictable.

Since this count, statics are the second performance lever, not the first:
calls, [item 179](#item-179), cost about three times as much on Kfl.

<a id="item-55"></a>

### Item 55 — The core stalls on writes whose result it never uses — about 3.5-5 % of cycles, not the `idle/direct` share first blamed on it

**Corrected 2026-11-11: `idle/direct` is reads, not these writes.** The mechanism
below is real, but the share it was given was not its own.

- **What the counter counts.** `catOf` in `Sys.scala` puts the memory
  controller's states 0-2 in the `idle/direct` category: `IDLE`, which is never
  busy, `READ_WAIT` and `WRITE_WAIT`. Those are the microcode's simple reads and
  writes (`stmra`, `stmrac`, `stmraf`, `stmwd`).
- **Where these writes wait instead.** `putfield` and `iastore` wait in
  `HANDLE_DATA_WAIT`, which is counted as `element`. `putstatic` waits in
  `LAST`, which is counted as `statics`. Their waits were never in
  `idle/direct`.
- **What `idle/direct` is.** The microcode issues a fixed number of simple reads
  per bytecode: three for `invokestatic`, one for each return, and so on.
  Counting them in JopSim and dividing `idle/direct` by them gives the same cost
  on all three benchmarks: 8.1, 8.6 and 8.5 cycles per read for Kfl, UdpIp and
  Lift. Of those reads, 98 %, 69 % and 78 % are a call's. The rest are mostly
  `ldc` on UdpIp and `arraylength` on Lift. See [item 179](#item-179).
- **What these writes are worth.** Kfl makes 22.9 writes per iteration, UdpIp
  56.0 and Lift 34.0, each stalling 8-10 cycles. That is 3.5 %, 4.0 % and
  5.0 % of the cycles, and it is the ceiling for a write buffer.

Section 2.3 of the
[performance outlook](analysis/performance-outlook.md) has the tables. The text
below is as written on 2026-08-23. Read its 39 % as `idle/direct`'s share, not
these writes'.

**Promoted out of [item 51](#item-51) on 2026-08-23.** Kfl's second-largest
category after statics: `idle/direct` is **38.8 %** of stall, 652 cycles per
iteration on the A-E115FB, and 16-42 % of stall across the boards in item 50.

**The mechanism is known and is a genuine defect of the memory path, not a
tuning parameter.** `WRITE_WAIT` in `BmbMemoryController` is *busy until
`rsp.valid`* — the core blocks until the write is acknowledged. But
`putfield`, `iastore` and `putstatic` are **unconditionally write-through**
(`BmbMemoryController:1101-1104` issues the BMB write regardless of tag hit;
the "only on tag hit" condition gates the cache UPDATE, not the write). So the
core waits for a result it does not consume.

**What a fix needs, and why it is not a small change:**

- **Read-after-write forwarding.** Once writes are posted, a subsequent read of
  the same address must see the buffered value rather than stale memory. This is
  the part that makes it a correctness change rather than a latency change.
- **An SMP coherence story.** Posted writes are visible to the issuing core
  before other cores, which is exactly the class of bug that cost days in the
  global-lock work ([the lock is not reentrant](#item-1) presented as corruption,
  not deadlock). `CmpSync`, the card-marking barrier and the GC's cross-core root
  scan all assume writes have landed.
- **A bound for WCET.** A write buffer that can be full turns a fixed stall into
  a variable one; the analysis needs a depth and a drain rate.

**Not yet established:** how much of the 39 % is actually the write wait. The
`idle/direct` counter aggregates write stalls with other direct-path idle
cycles, and nothing has separated them. **Do that first** — it sets the ceiling
on the whole exercise, and item 51's history is that the category names in this
profile do not always mean what they sound like.

*(Settled 2026-11-11, at the top of this item: almost none of it is.)*

<a id="item-179"></a>

### Item 179 — A method call and its return cost ~130 cycles, about half of Kfl's; `idle/direct` is mostly their memory reads

**Raised 2026-11-11**, from the cycle accounting in the
[performance outlook](analysis/performance-outlook.md), section 2. This is the
largest performance lever found so far, and it can be fixed without giving up
predictability.

**What a call costs (from the microcode, `asm/src/jvm_call.inc`).**

- `invokestatic` runs about 73 microinstructions (`invokestatic`,
  `invoke_main`, `invoke`, `invoke_vpsave`). `return` runs about 21.
- Between them they make four simple memory reads and two method-cache lookups.
  The reads are the constant-pool entry, two words of the method structure, and
  on return the caller's structure.
- At the ~8 stall cycles a read measured below, that is about 130 cycles.
  NetBench measured 129 for an empty static call on the i9+ (2026-11-10).
- Other invokes cost more: `invokevirtual` and `invokespecial` make four reads,
  `invokesuper` five and `invokeinterface` six.

**How much it costs (JopSim counts, 10,000 iterations of each loop).**

| Per iteration | Calls | Cycles in calls (estimated) | Measured cycles |
|---|---|---|---|
| Kfl | 22.9 | ~2,980 (~49 %) | 6,128 |
| UdpIp | 38.0 | ~4,940 (~35 %) | 14,296 |
| Lift | 12.0 | ~1,560 (~28 %) | 5,545 |

Measured cycles are from the Wukong SDR at 100 MHz, the 2026-08-20 perf-counter
capture. For Kfl, the same per-operation accounting sums to within 1 % of the
measured total: statics 18 %, branches 13 %, stack-only bytecodes 11 %.

**`idle/direct` is the calls' reads.** Every simple read lands in `READ_WAIT`,
which the counter files under `idle/direct`. Dividing the category by the reads
the microcode issues gives the same cost on all three workloads:

| Per iteration | Simple reads | Share from calls | `idle/direct` cycles | Cycles per read |
|---|---|---|---|---|
| Kfl | 93.2 | 98 % | 758 | 8.1 |
| UdpIp | 240.1 | 69 % | 2,060 | 8.6 |
| Lift | 68.1 | 78 % | 578 | 8.5 |

This corrects [item 55](#item-55), which took the category for write waits.

**What would fix it, keeping predictability.**

- **Method structures and the constant pool in on-chip memory.** They are
  read-only and fixed at link time, so they are as analysable as the method
  cache. This removes the four reads, which are all of `idle/direct` that calls
  account for, and speeds `ldc` too.
- **A hardware call/return sequencer.** The microcode saves and restores sp, pc,
  vp, cp and mp one register per microinstruction; hardware can do it in
  parallel.
- **Inlining small static, private and final methods in JOPizer.** The Kfl
  image's median method is 9 bytes of bytecode, so the call costs more than the
  callee. The method cache's block count has to absorb the larger code.

If a call and return came down from ~130 cycles to ~30, Kfl would run about
1.6x faster, UdpIp 1.36x and Lift 1.28x (estimated).

**Not yet established.**

- A cycle-accurate measurement of one call and return at 100 MHz. The ~130 rests
  on the i9+'s 129 at 50 MHz and on the read cost above.
- How the cost splits among the remedies.

Measure both in simulation before choosing a remedy.

<a id="item-180"></a>

### Item 180 — ~~fifteen formal properties check nothing: below BMC depth 4 an assertion under `pastValidAfterReset()` is never reached~~ — CLOSED 2026-12-03: all run at depth 4, each proved red, one was wrong, and a guard holds the class

**Found 2026-11-12** while proving a new jump-table property could fail ([item
165](#item-165)): with the jump table's GC-stop branch disabled, it still passed.

**Calibrated in this flow** (SpinalHDL 1.12.2, SymbiYosys, Z3), against the
jump table:

| assertion | depth 2 | depth 3 | depth 4 |
|---|---|---|---|
| `assert(False)` under `pastValidAfterReset()` | passes | passes | **fails** |
| the GC-stop property, branch disabled | -- | passes | **fails** |

An unguarded `assert(False)` passes at depth 2 as well.

**Fifteen tests assert only under that guard, at depth 3 or less,** so they have
never checked anything -- found by scanning each `test(` block for `withBMC(d)`,
d <= 3, together with the guard:

- **`JumpTableFormal`, all four.** FIXED with item 165: at depth 4 all four hold
  on the RTL, and the GC-stop one fails with its branch disabled.
- **`ShiftFormal`, all four** (USHR, SHL, SHR, full shift by 31), at depth 2.
- **`StackStageFormal`, six:** the zero, negative and equal flags, and SP
  decrement, increment and hold, at depth 3.
- **`Crc8MaximFormal`, "clear resets CRC to zero",** at depth 3.

The formal job's pass count (147 on 2026-11-12) has included them all along.

**Next:** raise each to depth 4 or more, prove each red with its feature broken,
and guard the class -- no formal test may assert under `pastValidAfterReset()`
below depth 4. A property that has never been checked may be false the first
time it is, so expect to debug some of them, not only change a number.

**Closed 2026-12-03.**

- **Re-calibrated against `Crc8Maxim`,** a real DUT through `FormalDut`. A
  guarded `assert(False)` holds at depths 2 and 3 and fails at 4, and so do
  `when(past(x))` and `when(past(x, 2))` under the guard: `past` needs no
  extra step. (A first scratch harness, a bare component with its own
  register, failed in Yosys prep -- "$check cell ... TRG_WIDTH > 1 is not
  support by async2sync" -- for every case in milliseconds, which a
  `shouldFail` wrapper would have read as calibration.)
- **The remaining eleven run at depth 4** (`ShiftFormal` from 2,
  `StackStageFormal` and `Crc8MaximFormal` from 3).
- **One was wrong.** Checked for the first time, `ShiftFormal` "full shift by
  31" failed: for SHR of `0x80000000` the RTL gives `0xFFFFFFFF`, which is
  right, and the property expected `0x1`. It computed
  `(din.asSInt >> 31).asUInt`, and in SpinalHDL an `SInt` shifted by a constant
  `Int` NARROWS to one bit, which `asUInt` then zero-extends. The expectation
  is now spelled out (all ones when bit 31 is set, else zero). The shifter
  itself was never wrong: the general SHR property, which shifts by a `UInt`
  and keeps the width, held.
- **Each proved red, in a scratch copy, one break at a time.** Every break
  turned exactly the property it guards red:

  | break | red |
  |---|---|
  | Shift: SHR fills zeros, not the sign | SHR, full shift by 31 |
  | Shift: SHL counts `off`, not `~off` | SHL, full shift by 31 |
  | Shift: USHR fills ones | USHR, full shift by 31 |
  | StackStage: `zf` compares with 1 | zero flag |
  | StackStage: `nf` reads bit 30 | negative flag |
  | StackStage: `eq` inverted | equal flag |
  | StackStage: `selSmux` 01 selects `sp` | SP decrement |
  | StackStage: `selSmux` 10 selects `sp` | SP increment |
  | StackStage: `selSmux` 00 selects `spp` | SP hold |
  | Crc8: clear loads 1 | clear |
  | Crc8: always enabled | stable when not enabled |
  | Crc8: the update keeps the old CRC | non-zero byte gives non-zero CRC |

  The jump table's four were proved with item 165.
- **Guard: `FormalDepthGuardTest`** (in `jop.formal`, so the formal job runs
  it; it reads the sources and needs no solver). It fails on any `withBMC`
  below 4 or not a literal. Red on the tree before the change, listing exactly
  the eleven; green after.
- **The formal suite:** 149 of 149, 25 suites (147 before, plus the guard's
  two).

<a id="item-56"></a>

### Item 56 — WBNI: derive the hardware configuration from the application, instead of picking a preset

**Raised 2026-08-23.** Build the core for the program it will run: analyse the
Java application, work out what it actually needs, emit a `JopConfig`, then
build the FPGA. Light on doubles, leave the DCU out. The flow would be

```
develop on host JDK/sim -> analyser -> .jop + JopConfig for this target
                        -> FPGA build -> remote debug if needed
```

**[Full journal →](status/item-56.md)** — 106 lines of investigation detail.


<a id="item-57"></a>

### Item 57 — ~~The XDC/QSF generators exist and NOTHING USES THEM~~ — DONE

> **CORRECTED 2026-09-10 (audit of closed items). The headline claim was false
> when it was written.** This item said *"every board build now reads generated
> constraints"* and *"the tracked `.xdc`/`.qsf` files that remain are no longer
> INPUTS"*.
>
> **As of 2026-08-31**, nine Vivado targets passed **tracked** `.xdc` on the
> command line, including the flagship DB V5 DDR3 build — and `git log -L` dates
> two of those lines to 2026-08-26, five days *before* this item closed.
>
> **As of 2026-09-10** the DB V5 flagship, the Wukong SMP DDR3 path and
> `wukong_jop_bram` are converted and the rest are declared: **9 by design,
> 6 gap**. The live number is whatever `make check-build` prints — this
> paragraph is dated because the previous version of it said "nine … including
> the flagship DB V5 build" in the present tense and was false within a day of
> being written. A count in prose is a snapshot; the guard is the fact.
>
> **Why nothing caught it:** `check-generated-deps.sh` enumerates boards by
> `include ../quartus.mk`, reaching **7 of 12**. Every flow that would have
> contradicted the claim sat outside the guard's own board list. *A guard that
> enumerates its own subjects decides what it is allowed to find.*
>
> **The claim is now CHECKABLE, which is the actual fix.** Every tracked
> constraint a build reads must be declared in `check-generated-deps.sh`, in one
> of two categories, and an undeclared one fails the build:
>
> | | count | meaning |
> |---|---|---|
> | **by design** | 9 | nothing in a `JopConfig` knows these facts — PHY clock and false paths, `set_clock_groups` on an IP-created clock, SPI flash properties, stand-alone bring-up exercisers |
> | **gap** | 6 | should be generated; each names what blocks it |
>
> Separating those two is the point. Item 57 could claim "every board build"
> only because hand-written-on-purpose and not-yet-generated were never
> distinguished — and **this guard repeated the mistake one level down**: it
> matched `$(CONSTRAINTS)/` and `$(XDC)/` but not `$(SHARED_XDC)/`, so the three
> references to the deliberately hand-written set in `fpga/constraints/` were
> excluded *by a regex rather than by a decision*. They are declared now, which
> is why the total went 13 → 15 while the work shrank.
>
> Converted and hardware-proven 2026-09-10: the DB V5 flagship (`DoAll` 3/3),
> the Wukong SMP DDR3 path, and `wukong_jop_bram` (generated == tracked,
> diff=0). The six remaining gaps are [item 149](#item-149).
>
> Guard: `.github/scripts/check-generated-deps.sh` — an undeclared tracked
> constraint fails, and so does a declaration nothing reads any more. Both
> proved red 2026-09-10.
>
> **This item stays DONE, and the DONE is honest for its TITLE:** the generators
> existed and nothing used them; things use them now. What was false is the
> closing summary below, which generalised from "the flows I converted" to
> "every board build". Corrected in place rather than left for the next reader
> to trip over.

> **Closed 2026-08-31.** ~~Every board build now reads generated constraints.~~
> **FALSE — see the correction above.** What was true on that date: the Wukong
> and i5 Makefiles invoke `XdcGeneratorMain` / `LpfGeneratorMain`, the EP4CGX150
> takes a generated `pins.tcl`, and `quartus.mk` generates the `.sdc` and the
> project Tcl. ~~the Wukong's SMP SDR flow — the last one reading a tracked
> file~~ — it was not the last: nine Vivado targets still read tracked `.xdc`,
> two of them since 2026-08-26.
>
> ~~The tracked `.xdc`/`.qsf` files that remain are no longer INPUTS.~~ **Also
> false.** Some are oracles — `ConstraintDriftTest` checks the generators
> against them, and deleting those as "unused" would remove the only thing that
> would notice the generator drifting. Others are still INPUTS, named on
> `JOP_XDC=` command lines. Both kinds live in the same directory, which is
> exactly why the distinction was easy to lose.
>
> And some are correctly hand-maintained and always will be: PHY timing
> (`create_clock e_rxc`), clock-group exclusions on IP-created clocks, SPI flash
> configuration, and the stand-alone bring-up exercisers. Nothing in a
> `JopConfig` knows those exist.

**[Full journal →](status/item-57.md)** — 124 lines of investigation detail.


<a id="item-58"></a>

### Item 58 — ~~`source` inside an XDC is silently ignored by Vivado — four shared constraint files have never been applied~~ — CLOSED 2026-10-12

> **CLOSED 2026-10-12 — the Ethernet half went with `f7e435f`.** `XdcGenerator`
> emits the GMII constraints for every GMII design (`e_rxc` created, the clock
> wizard's 125 MHz output grouped, RX captured in IOB flops), the Wukong reads
> the generated block, and `rtl8211eg_gmii.{xdc,sdc,qsf}` are deleted. No
> tracked `.xdc` or `.sdc` contains a `source` line any more. Guard:
> `spinalhdl/src/test/scala/jop/config/GeneratedConstraintsTest.scala` pins the
> generated GMII constraints; nothing scans tracked constraint files for a
> `source` line.

> **Partially closed 2026-08-31.** The SDR SDRAM IOB packing named below is now
> applied: the Wukong's SMP SDR flow was reading a tracked `wukong_jop_sdram.xdc`
> that lacked `set_property IOB TRUE` on `sdram_DQ`/`sdram_DQM`, while the
> generated file carries both. Pointing that flow at the generated constraints
> applied them for the first time. The Ethernet GMII half of this item is
> untouched.

**[Full journal →](status/item-58.md)** — 122 lines of investigation detail.


<a id="item-59"></a>

### Item 59 — ~~the Colorlight i5 SDRAM build does not meet timing~~ — WITHDRAWN, it passes. I read the wrong line

**Raised and withdrawn 2026-08-24. There is no failure and no regression.** The
i5 meets its 40 MHz target and always did:

| i5 build | LUT4s | DP16KD | Fmax (final) |
|---|---|---|---|
| `89da8fb^`, 08-12 code | 9,364 (38 %) | 12 | **47.45 MHz PASS** |
| BRAM stage, 08-18 | 8,847 (36 %) | 40 | **48.62 MHz PASS** |
| current default, 08-24 | 13,318 (54 %) | 15 | **49.40 MHz PASS** |

**The error.** A nextpnr log contains TWO "Max frequency" lines per clock: an
estimate after PLACEMENT, and the real figure after ROUTING. In this design they
differ by 17 MHz --

```
line 195:  32.56 MHz (FAIL at 40.00 MHz)   <- post-placement estimate
line 488:  49.40 MHz (PASS at 40.00 MHz)   <- final, post-routing
```

-- and I grepped the first match every time. The Makefile already does it
correctly, `grep -E "Max frequency" ... | tail -1`, which is where the reporting
convention was available to be read.

**What survives, and is worth keeping.** The method cache default DID cost this
board area: 9,364 -> 13,318 LUT4s and 12 -> 15 DP16KD, the latter being exactly
2 KB -> 8 KB of JBC RAM (1 -> 4 blocks). But it cost NO timing -- 47.45 ->
49.40 MHz, slightly faster. So the i5 absorbed the change that broke the 4-core
Wukong and the 12-core EP4CGX150, which fits: it is a single-core build at 54 %
LUT, not a multi-core build at 90 %+.

**And the critical-path reading stands**: the post-placement path does start at
`jbcRamWord`, the JBC RAM output mux. That is a real property of the design on
this part, and the reason `jpcWidth` rather than `blockBits` would be the knob
if this board ever did need one.

**The lesson is not about the i5.** Three claims were built on one mis-read
line, each of which sounded plausible and reinforced the last: a board failing
timing, a regression to bisect, and recorded passes contradicted by the logs.
The prior reporting was right the whole time; the check that broke the chain was
being asked "are we sure we are correct and prior reporting is wrong?" -- at
which point the surviving PASS lines were sitting in the same files I had
already grepped.


<a id="item-60"></a>

### Item 60 — ~~Everything generated should live under `build/<config>/`~~ — DONE

> **Closed 2026-08-31.** `fpga/` went from 1,775 MB to 7 MB; no board directory
> is a build directory any more, and `4471933` records the last of it. See also
> [item 94](#item-94), which states the same completion and disagreed with this
> heading for six days.

> **Reopened and finished 2026-09-04 — and WHY it read as done when it was
> not.** Every board flow had been converted, so every *build* landed in the
> right place. What survived was the DEFAULT: `BUILDTREE ?= 0` in `java/`, and
> `spinalhdl/generated` unless a caller passed `buildtree`. The correct layout
> needed a flag and the legacy layout was what you got by not asking, so
> anything not explicitly converted — a bare `make -C java`, 63 sims, five
> auxiliary scripts, 22 standalone generators — silently kept writing into the
> source tree. Both branches are now deleted; there is one layout, and
> `check-no-legacy-rtl-path.sh` / `check-no-intree-jop-path.sh` fail the build
> if either comes back.
>
> **A conversion is not finished while the old path is still the default.**
> Counting converted boards measured the wrong thing: the boards were all
> converted on 2026-08-31 and the source tree was still collecting build
> products four days later. What made it invisible was `.gitignore` — lifting
> the rules exposed a `Const.java` holding another configuration's constants,
> 28 stale `.jop` images and 83 JOPizer sidecars, none of them seen in months.
> An ignore rule on a path nothing should write is not tidiness; it is how a
> stale artefact survives.
>
> The justifying comment had also gone stale: it claimed 51 Makefiles and TCL
> scripts across ten boards read the legacy path, and by removal the real count
> was five auxiliary scripts. Same failure as the EP4CGX150 PLL comment — a
> reason to keep something outliving the thing that made it true.

**Raised 2026-08-23, in progress.** The goal the user set: *nothing generated or
built ends up anywhere other than under that build directory*, one directory per
build CONFIGURATION (preset plus arguments — not `entityName`, which collapses
core counts and overrides together). The layout itself is data
(`jop.generate.BuildLayout`), so it can be changed later without another sweep.

**[Full journal →](status/item-60.md)** — 241 lines of investigation detail.


<a id="item-61"></a>


<a id="item-144"></a>

### Item 144 — ~~The Java tools are per-configuration only because javac inlines constants~~ — DONE

> **CORRECTED 2026-09-10 (audit of closed items).** The item is sound — the built
> `jopizer.jar` contains no `Const.class` (`unzip -l` confirms) — but a **guard
> now argues the opposite**: `check-no-intree-jop-path.sh` still explains itself
> with *"jopizer.jar embeds Const.class … so it is a PER-CONFIGURATION
> artefact"*, which this item made false. The guard's assertion still works;
> only its stated reason misleads. Corrected 2026-09-10.

> **Closed 2026-09-04.** JOPizer is now ONE artefact that is told which machine
> it is linking for. It lives in `build/java/tools/jopizer.jar` and contains no
> `Const.class`.

**What it was.** `JopMethodInfo` read `Const.METHOD_MAX_SIZE`, derived from the
preset's method cache. `Const`'s fields are `static final int`, so javac
**inlines** them: the limit was baked into the class file, jopizer.jar became a
per-configuration artefact, and in one shared location it went stale in a way
make could not see — the current config's `Const.java` is older than the jar the
previous config left behind, so a preset switch rebuilt nothing. Reproduced:
build A ran 2 compile steps, building B ran **0**, and B linked with A's
constants.

**The whole dependence was four values** — `METHOD_MAX_SIZE`,
`METHOD_MAX_LOCALS`, `METHOD_MAX_ARGS` (JopMethodInfo) and `MEM_TM_MAGIC`
(ReplaceAtomicAnnotation). `ConstGenerator` now emits them as data beside
`Const.java` (`jop-linker.properties`), and `com.jopdesign.build.LinkerConfig`
reads them at runtime from `-Djop.linker.config=<file>`, which every app
Makefile passes. **No defaults**: linking with another machine's limits yields
an image whose methods cannot be invoked, discovered on hardware rather than at
link time.

Verified: every app image is byte-identical to the compiled-in version
(`DoAll.jop` 2,954,863 bytes), and `jopizer.jar` carries no `Const.class`.

**A second defect found while testing this, and fixed.** JOPizer ended with
`catch(Exception e) { e.printStackTrace(); }` — every link error was printed and
then swallowed, so it **exited 0 and left a zero-byte `.jop`**. The build
reported success. It now removes the partial file and exits 1: leaving it means
the next make finds a `.jop` newer than its prerequisites and skips the
rebuild, so one failed link silently poisons every build after it. Found only
because the "missing config must fail loudly" test asserted on the exit status
as well as the message.

**JopSim stays per-configuration, deliberately.** Its 38 `Const` references are
the I/O map — `IOSimMin` models the addresses the hardware decodes. That is not
a tool setting the simulator should be handed; it is the machine being
simulated. It also produces no artefact anything else consumes, so a stale one
misleads a person reading its output rather than corrupting a build. It keeps
`build/<config>/java/tools`.


<a id="item-142"></a>

### Item 142 — ~~the linked image's `<clinit>` ORDER is decided by hash iteration order~~ — CLOSED 2026-12-09: a name-ordered dependency sort, superclass first

**Raised 2026-09-04.** `OldClinitOrder.findOrder()` is a topological sort over
`clinit`, a Map keyed by `OldClassInfo`:

```java
Set cliSet = clinit.keySet();     // iteration order is not defined
```

Classes with no remaining dependencies are appended **in map iteration order**,
so every tie is broken by hashing rather than by anything meaningful. The result
is a valid topological order — one of many — and which one you get depends on
the JVM's iteration order for that map.

**How it surfaced.** Moving `jopizer.jar` out of `java/tools/dist` and giving
each jar its own classes directory (commit `d31ee3b`) changed what is on the
tool classpath. That alone permuted the `<clinit>` list and changed **every**
`.jop` image by 559 bytes — same (address, class) pairs, different order,
identical file size. A pure build-layout change altered the linked program.

**Why that is only half safe.** Any topological order satisfies the
dependencies the analyser FOUND. If a `<clinit>` depends on another class in a
way the analysis misses, the old order was correct by luck and the new one may
not be. Nothing checks the analysis for completeness, and the failure mode is a
board that does not boot — after the image has been signed off.

**Measured, not assumed:** the order is deterministic for identical inputs (two
clones at different paths produced byte-identical images), so this is not
run-to-run flakiness. It is *input*-sensitive in a way nobody would predict.

**Validated after the change:** DoAll 68/68 on EP4CGX150, Wukong and
Colorlight i5 with the reordered image, so the current order is good on all
three. That is evidence, not a guarantee — the next classpath change reshuffles
it again.

**Fix direction.** Make the tie-break explicit and stable — sort by class name
before appending, or use a `LinkedHashMap`/`TreeMap` keyed on the name — so the
image stops depending on hashing. That makes images reproducible across tool
layouts, and it makes any future change in behaviour a real change rather than a
reshuffle. Separately, the dependency analysis deserves a check: if the order is
arbitrary among valid orders, the build should be able to say so.

**Closed 2026-12-09.**

- **Why the order moved.** The map was keyed by `OldClassInfo`, which hashes
  by identity, so ties were broken by JVM identity hashes. Even the same jar
  invoked two ways gave different tables. Under `-XX:hashCode=2` and `=3`,
  DoAll's image differed from the default link by 22 lines, all in the
  `<clinit>` table; nothing else in the image depends on hashing.
- **The order now.** `findOrder()` repeatedly takes the ready class whose
  name sorts first. A cycle error names its classes.
- **The analysis gained what it missed.** A superclass with a `<clinit>` is
  now a dependency of its subclass (JLS 12.4.2).
- **A probe for missing dependencies.** `-Djop.clinit.tiebreak=reverse`
  takes the name that sorts last, so an app linked both ways shows whether
  its order is only accidentally right. DoAll passes 68/68 in JopSim both
  ways.
- **Every app's table reordered:** the runtime's `com.jopdesign.*` first,
  then `java.*`, then the app's own. Sixteen apps were compared with HEAD's
  linker, and none changed its dependency set.
- **RTL:** `JopJvmTestsBramSim` gives 68/68 at 44,477,651 cycles, unchanged.
  The image differs only in the 20 table lines.
- **Left open:** dependencies through inherited static methods, and through
  virtual or interface dispatch, are still not analysed. The reverse probe
  is how to find them.

Guard: `.github/scripts/check-clinit-order.sh`, run in CI on the baseline
DoAll entry. It requires:

- byte-identical DoAll images under three hash modes;
- a different image with the reverse tie-break;
- seven dependencies from DoAll's sources first in both images;
- a superclass fixture (`fixtures/clinit-order`) first in both.

Proved red on HEAD, and by two scratch edits: the superclass dependency
removed, and the analysis emptied.


<a id="item-143"></a>

### Item 143 — ~~`setsid` + process-group kill leaks the child holding the serial port~~ — CLOSED 2026-12-09: a session runner that stops the whole session

**Raised 2026-09-04.** Board tests run the downloader as

```
setsid make download ... &        # then: kill -TERM -$!
```

`setsid` puts the child in its OWN session and process group, so `kill -$!`
signals the group the *make* is in, not the group `download.py` ended up in.
The python survives.

**What that costs.** Three `download.py` processes were found still running
**7h54m** after their board test finished, each holding a serial port open. The
next download on the Wukong failed with

```
serial.serialutil.SerialException: device reports readiness to read but
returned no data (device disconnected or multiple access on port?)
```

which reads exactly like a dead board or the stalled CH340 of item 108 — the
same symptom, an entirely different cause. Nothing in the flow notices, because
the leaked process is not a child of anything the shell still knows about.

**How to kill it properly:** match the actual process, not the group —

```
p=$(ps -eo pid,args | awk '/[d]ownload\.py/ {print $1}'); [ -n "$p" ] && kill -9 $p
```

The bracket in `[d]ownload` keeps the `awk` from matching itself, which is the
same self-match trap as `pgrep -f`.

**Worth doing:** the board Makefiles' `download` target could take a timeout, or
the console flow could refuse to start when the port is already held and say by
what. A leaked holder that presents as broken hardware is expensive to diagnose
twice.

**Closed 2026-12-09** (agent, then merged).

- **Why it leaked, and why it sometimes did not.** No script contains
  `setsid`; the line was typed by hand. Under job control (`set -m`) `$!`
  leads its own process group, so setsid(1) forks, the parent exits at once,
  and `kill -TERM -$!` fails with ESRCH while the downloader runs on. Without
  job control the same line works -- which is why it looked fine.
- **The fix.** `fpga/scripts/run_session.py` starts a command with
  `start_new_session=True` -- its PID is its session and group -- and stops
  every process in that session (TERM, then KILL): `for N -- cmd` (bounded
  foreground), `start --pidfile F -- cmd` and `stop --pidfile F`.
  `hw_verify.run_app` uses it (`subprocess.run`'s timeout killed only its
  direct child) and refuses a run that leaves processes behind. `console.mk`
  documents it.
- **Proved red** with a dummy downloader that holds a file and starts a
  helper, through a real `make`: the item's line under `set -m` leaves it
  running (the control); on HEAD there was no tool; a scratch `stop` that
  signalled only the PID left the helper alive; the old `run_app` let the
  helper outlive the run; a hand-written `setsid make download &` in
  `console.mk` was caught.
- **Not done:** the item's other idea, `download.py` naming a port's holder --
  it already opens with `exclusive=True`.

- **On the board:** `hw_verify` ran the CYC5000's DoAll through the new runner
  at fde3424c -- 68/68, timing MET, nothing left holding the port.

Guard: `.github/scripts/check-console-session.sh` (in `make check-build`) and
`test_a_timed_out_download_leaves_nothing_running` in
`fpga/scripts/test_hw_verify.py`.


<a id="item-146"></a>

### Item 146 — ~~64 simulations built a Verilator model without the X-state defence~~ — FIXED

**Verilator randomises every unreset register from the simulation seed** — about
405 of them in this design. An FPGA powers up at zero, so a seed-dependent
failure is a simulator artefact, not a hardware bug. `--x-initial 0` removes the
class, and `jop.utils.JopSimDefaults` is where that flag lives.

This was already the SINGLE root cause of three CI flakes — items
[29](#item-29), [30](#item-30) and [32](#item-32). Each was closed by routing
**one** sim through the defence. **The class was never closed**: 64 sims still
built their own config from a bare `SimConfig` and took the randomisation.

**It bit again.** The scheduled run of `44fd48e` (2026-09-07 08:21) failed
`readme-walkthrough` step 7:

```
Per-core WD toggles: C0=0 C1=0
FAIL: Did not see 'NCoreHelloWorld' from core 0
```

Neither core toggled its watchdog, so nothing ran at all. The same job passed on
the next push. `JopSmpNCoreHelloWorldSim` is defined in `JopSmpBramSim.scala`,
which used a bare `SimConfig` at three sites.

**Fixed** by routing all 64 through `JopSimDefaults.config`, and by a guard —
`.github/scripts/check-sim-xstate.sh`, in `make check-build` — that fails if any
file which calls `.compile`/`.doSim` reaches `SimConfig` without going through
`JopSimDefaults` or `TestVectorUtils.simWave`.

**Why a structural guard rather than a seed replay.** A seed names an initial
state only relative to a fixed netlist *and* a fixed Verilator build; CI runs
5.020 and a Debian workstation runs 5.032, so CI's seed reproduces nothing
locally and a clean local sweep proves nothing about CI. Catching a
probabilistic failure is not a test. The guard is deterministic, runs in a
second, and cannot pass for the wrong reason. That reasoning is recorded in the
guard itself, because it is exactly the argument that lost twice before.

**Evidence.** Guard red on the unfixed tree naming 64 files; green after.
`Test/compile` recompiled exactly those 64. `JopSmpNCoreHelloWorldSim` then ran
with `Sim X-state: zeroed` and reported `Per-core WD toggles: C0=1 C1=1` /
`PASS: All 2 cores running` — the same counters that read `C0=0 C1=0` in the
failure.

**Gotcha — the escape hatch still matters.** `JOP_SIM_XINIT=random` restores
randomisation. Zeroing hides genuinely missing resets, which are worth fixing on
their own merits; the point is that CI should be a regression detector, not a
random number generator.


<a id="item-147"></a>

### Item 147 — ~~A cleanup made a test slower until it blew CI's wall~~ — FIXED

`JopSmpBramSim` ends at the **first observed GC**, which arrives when the heap
first exhausts. Its runtime is therefore the time spent **filling** memory, not
the time spent testing — and filling takes longer when the program is smaller.

Item 137 removed ~190 lines of dead interpreter scaffolding from `Startup`. That
left **+644 words** of free heap (34748 → 35392), pushing the GC **28 rounds**
further out — about 6% more cycles. The nightly job had been using **81 of its
90 minutes**, so 6% was enough, and `readme-walkthrough-long` was cancelled
three nights running. **A cleanup was punished with a red build.**

**The amplifier.** Free heap is `memSize - image`, a difference of two similar
quantities, so it magnifies any change in image size. Halving the heap does not
halve free memory — measured, it cut it 6.1x:

| heap | free at R0 | rounds to GC | cycles | wall |
|---|---|---|---|---|
| 128 KB | 35392 | 464 | 58.0M | 48m 23s |
| 64 KB | 5776 | 16 | 2.7M | 46s |

**The assertion is identical in both** — `1 GC cycles observed` with 2 cores.
The 464 rounds are the countdown to the assertion, not the assertion. What they
do buy is soak: sustained two-core allocation.

**Fixed** by making the choice explicit rather than inherited:

- default heap **64 KB** — same assertion, 56x less wall clock, deterministic
- `JOP_SMP_GC_HEAP=131072` — the deliberate soak, still available
- a **cycle budget** (10M default) replacing the flat 100M ceiling
- the CI job's wall cut 90 → 30 minutes

**Gotcha — two failures used to read the same.** Running out of cycles while
free memory is still *falling* means the test never reached its assertion; the
collector is not implicated. It now says so, naming the trend and the levers:

```
FAIL: no GC within the 1000000-cycle budget -- free was still FALLING
(5776 -> 4496 over 5 rounds). The heap is 64KB; this test ends when the heap
first exhausts, so a SMALLER program takes LONGER to get here.
```

Before this, that same condition reached CI as `The operation was canceled` and
took a log diff against the last good run to identify.

**Evidence.** Red: budget below the GC point fails with the message above.
Green: default 64 KB passes in 46 s, 2.69M of 10M cycles. Soak: 128 KB via the
env var reproduces the old 464-round run.


<a id="item-148"></a>

### Item 148 — ~~The DDR2 board is off, and its blaster is what failed~~ — BACK 2026-10-12 on the Terasic blaster

> **BACK 2026-10-12.** The Terasic blaster moved from the EP4CGX150 (which has
> no cable now) to the A-E115FB, and `ae115fbDdr2Eth` passes **DoAll 68/68**:
> DDR2 has hardware coverage again, on a bitstream built at HEAD after a month
> of changes, including the I/O-read re-latch removal (item 68). The same
> build brought up the bottom board's Ethernet at 1 Gb/s
> (`docs/peripherals/networking.md`). Its console CH340 is "USB2.0-Serial" as
> before. The Pico `e6616408` is still dead, so [item 100](#item-100)'s
> experiment stays blocked.

The level-shifted Pico blaster `e6616408` stopped working, and the **A-E115FB
EP4CE115 + 1 GB DDR2 was powered off** as a result (user, 2026-09-07). This is a
decision, not an open fault on the board.

**What it costs: DDR2 has no hardware coverage.** The A-E115FB is the only DDR2
board. Anything touching `CacheToDdr2Adapter`, `ae115fbDdr2` or the DDR2 path is
**simulation-only** until it returns. That is not a theoretical gap —
`CacheToDdr2Adapter` has already produced **two** defects that only hardware or
an ordering-faithful model catches: it never responded to writes at all (the
first dirty eviction deadlocked `LruCacheCore`), and later it acked writes at
**accept** time, which corrupts silently once misses overlap. `CacheToDdr2AdapterSim`
missed the first because it drives the adapter alone; a uniform-latency backend
model cannot find the second by construction.

Report hardware results accordingly: **"3/3 primary boards pass" covers SDR,
32-bit SDRAM and DDR3, not DDR2.**

**It also blocks [item 100](#item-100).** That item's remaining question is a
confound — the 2026-08-31 swap changed the cable *and* re-seated both plugs, and
the resolution was to put the Pico back on the EP4CGX150 and see whether 3/10
returned. That experiment needs a working Pico blaster. It cannot be run.

**Gotcha — the failure looks exactly like a fault worth chasing.** Cable
enumerates, `--assert-device` reports "no device in 10 attempts, TDO came back
empty", `--health` shows the port re-enumerating, and the CH340 console opens
cleanly and returns nothing. Every one of those also describes a real dead
cable, so the diagnosis runs to completion before arriving at a state that was
already known and intended. `jtag_probe_map`'s registry entry now says so at the
point of use.

**Open.** Closing it needs either a working blaster on that board (a replacement
Pico, or the Terasic moved back, which then costs the EP4CGX150 its cable) or a
second DDR2 target.


<a id="item-149"></a>

### Item 149 — ~~Nine Vivado targets read tracked constraints~~ — CLOSED 2026-12-09: every JOP Vivado flow reads its generated XDC; the rest are declared per target

[Item 57](#item-57) closed 2026-08-31 claiming *"every board build now reads
generated constraints"* and that the tracked files *"are no longer INPUTS"*.
Both are false, and were false when written — `git log -L` dates two of the
offending lines to 2026-08-26.

Still passing tracked `.xdc` on the command line:

| flow | file |
|---|---|
| DB V5 `ddr3-build` (the +0.117 ns flagship) | `xc7a100t_dbv5_base.xdc` |
| Wukong `create-project` / `ddr3-smp-bitstream` / dual / sdram | 4 tracked `.xdc` |
| Alchitry Au (both flows) | `alchitry_au_v2.xdc`, `flash.xdc` |

Note the split *inside* the Wukong: the non-SMP DDR3 path uses the **generated**
`wukong_ddr3_base.xdc`, the SMP path the **tracked** one. Two layouts for one
board is what makes a regression silent — [item 60](#item-60)'s lesson.

**Why nothing caught it.** `check-generated-deps.sh` enumerates boards by
`include ../quartus.mk`, reaching **7 of 12**. Every flow that would have
contradicted item 57 sat outside the guard's own board list. *A guard that
enumerates its own subjects decides what it is allowed to find.*

**Declared 2026-10-10: `colorlight-db-i9plus`** (Vivado, not `quartus.mk`).
It caught that board on its first push: the guard did its job. Its PIN
constraints are GENERATED (`XdcGeneratorMain`, written to an absolute path in
the build tree). The one tracked file is `constraints/sdr_cdc.xdc`, the
`set_clock_groups` exclusion naming the clk_wiz's clocks -- the "clock-group
exclusions referencing IP clocks" kind in the table below, which is **hand**
by design, the same file the Wukong SDR flows read.

**Declared 2026-10-27: `colorlight-db-i5`** (nextpnr, not `quartus.mk`). The
guard caught it before its first push. Like `colorlight-i5` it reads no tracked
constraint file at all: its LPF is GENERATED (`LpfGeneratorMain`, written into
the build tree), and since the same day the generator places its Ethernet pins
and applies `Board.portPulls`, which it did not before.

**Done so far:** the guard now prints the gap and **fails if an undeclared board
appears**, so it cannot grow silently — `constraint check reaches 7 of 12
boards; 5 declared outside it, 15 tracked-constraint reference(s)`.

**Progress 2026-09-10.** The conversion is **not** uniformly possible, and
attempting it found a defect.

**Not everything should be generated.** Classifying all 15 tracked files by what
they constrain:

| kind | files | verdict |
|---|---|---|
| config-derived base (16 lines: clock, reset, UART, LEDs) | `wukong_ddr3_base`, `xc7a100t_dbv5_base`, `wukong_jop_bram` | generatable |
| PHY timing | `rtl8211eg_gmii` (`create_clock e_rxc`, false paths) | ~~**hand** — not derivable from a `JopConfig`~~ **generated since 2026-10-12** (`f7e435f`, from the Ethernet device's parameters); the files are deleted |
| clock-group exclusions referencing IP clocks | `wukong_ddr3` (74 lines, `set_clock_groups` on `e_rxc`) | **hand** — depends on a clock the GMII file creates |
| SPI flash configuration | `flash`, `flash_minimal` | **hand** |
| stand-alone bring-up exercisers | `uart_echo`, `uart_loopback`, `uart_txgen` | **hand** — not JOP builds at all |

**Done:** `ddr3-smp-bitstream` now reads the **generated** base file. It had been
reading the tracked one while `ddr3-build`, two targets above it, read the
generated file *of the same name* — one board, one filename, two sources.
Generated and tracked are identical for `wukongSmp 4` (16 constraint lines
each), so this is a change of source, not of content, and
`ConstraintDriftTest` now asserts it stays that way.

**Done, and HARDWARE-PROVEN 2026-09-10:** the DB V5 `ddr3-build` reads the
generated file. Converting it first required fixing [item 151](#item-151) — the
generator crossed the console TX/RX and omitted the reset pin — which the
conversion is what exposed. `DoAll` **3/3 at 2 Mbaud**, timing MET, WNS
+0.417 ns.

**EP4CGX150 regression: `DoAll` 68/68, timing MET.** Its constraints changed by
**zero lines** — the renumber is output-neutral — so this checks that shifting
216 connector keys and 155 device references did not disturb the Quartus/QSF
path. Both boards the change can reach are now green; the Wukong is standalone
and shares none of it.

> **Gotcha — the first hardware run FAILED, and it was a flake.** Run 1 gave
> `ok=0 crash=71` with `GC: generational, -word cards`; a control build from the
> previous commit then passed, which reads exactly like "the change broke it".
> It had not: the generated and tracked XDC are byte-identical in **content and
> order**, and the RTL is byte-identical between the two commits — same ports,
> zero diff lines. No design difference can produce opposite results, so the
> variable was elsewhere. Re-running the same bitstream gave 3/3.
>
> Two lessons. **One hardware run on this board is not evidence** — it failed
> once in four with provably identical inputs. And the equivalence check that
> mattered had been run through `sort`, which would have hidden an ordering
> difference; XDC order is load-bearing here (the Makefile's own GMII note says
> so). The unsorted diff is the one that holds.

**Open — six, each with a named blocker** (declared in
`check-generated-deps.sh`, so the list cannot rot):

| file | blocker |
|---|---|
| `wukong_dual.xdc` | `XdcGeneratorMain` calls `JopConfig.system`, which *requires* a single-system config (`JopConfig.scala:352`). A dual-cluster preset needs the generator to iterate `.systems` and merge. Generator feature; no hardware risk to develop |
| `alchitry_au_v2.xdc` ×2 | the tracked file has **no `create_clock` at all**, while the generated one adds one on the top-level `clk`. Converting may expose a pre-existing timing hole — [item 153](#item-153) |

**Three closed 2026-09-10, and two of them were not conversions at all:**

- `wukong_peripherals.xdc` ×2 — **deleted, not converted.** It constrains `e_*`
  and `sd_*`, and neither `wukongSdram` nor `wukongSdrSmp` declares an eth or
  sdNative device: the generated RTL has **zero** of those 18 ports, so Vivado
  matched none of them and warned for each. Every port those designs do carry is
  generated already.
- `wukong_sdram.xdc` — **reclassified as by-design.** It belongs to
  `SdramExerciserWukongTop`, a stand-alone bring-up exerciser, not a JOP build.
  It was called a gap because it had been diffed against the `wukongSdram` JOP
  preset — a different design entirely, which is why 9 pins looked "missing"
  (a `j10_led` debug bank and a `clk_in` port no `JopTop` has).
- `wukong_jop_bram.xdc` — converted cleanly, generated == tracked, diff=0.

The count went **6 → 3** and only one of those three was a conversion. Two were
a misclassification and a dead reference, which is what happens when a gap list
is assembled by pattern rather than by reading each case.

**Not open, and never will be:** the nine by-design files. PHY timing,
clock-group exclusions on IP-created clocks, SPI flash configuration and the
stand-alone bring-up exercisers are hand-written because no `JopConfig` knows
those facts. Counting them as debt is what made the gap look unbounded.

**2026-11-06: one more, on purpose.** `fpga/cluster-carrier-mesh` reads the
JOP cluster carrier's pin plan exactly as its designer delivered it,
`carrier_U1`-`U4.xdc`, because before the carrier is made that plan is what
is under test ([item 178](#item-178)). They are declared as gap until the
carrier is a `hw.Board` that can generate them. Its own `mesh_prbs.xdc` is
declared by design.

**2026-11-08: converted, both.** The carrier flow now builds one bitstream for
all four sockets and generates its XDC with the RTL from `mesh_pads.csv`. No
build reads `carrier_U1`-`U4.xdc` (kept in the plan, as delivered) or
`mesh_prbs.xdc` (deleted), and their five declarations are gone.

**Closed 2026-12-09.**

- **Converted:**
  - the Wukong's `ddr3-build` and `ddr3-smp-bitstream` dropped
    `wukong_ddr3.xdc`. Its clock groups are now generated (item 159 adds
    `sys_clk`'s), and its pins already were;
  - `jop-sdram-build` and `jop-sdram-smp-bitstream` dropped
    `wukong_sdr_cdc.xdc`, and the i9+ dropped `sdr_cdc.xdc`. Both files are
    deleted;
  - the Alchitry Au takes `XdcGenerator`'s file (item 153).
- **Vivado before and after (HEAD 86463914):**
  - wukongDdr3, wukongFull, wukongSmp 4, wukongSdram, wukongSdrSmp 2 75 and
    the i9+ give identical WNS/WHS and utilisation;
  - the Wukong DDR3 builds' critical warnings drop from 58 to 2;
  - DB V5: +0.147 to +0.146 ns;
  - Au: see item 153.
- **The remaining tracked reads are declared per `board:target`:**
  - the exercisers and the flash programmer, by design;
  - `wukong_dual.xdc`, a gap: the generator renders one system;
  - `project-flash`, a gap: blocked by item 82.
- **`wukong_ddr3.xdc` and `alchitry_au_v2.xdc` stay** as
  `ConstraintDriftTest` oracles. Their headers now say no JOP build reads
  them.
- **Why the old guard missed these.** It matched `$(XDC)/`-style text by file
  name, so it missed the `$(CURDIR)/` reads. The new one expands every recipe
  token through `make -p`.

Guard: `.github/scripts/check-generated-deps.sh` (constraint section).

- Red on 86463914 with six undeclared reads: Au `project`, i9+ `build`, and
  the Wukong's `ddr3-build`, `ddr3-smp-bitstream`, `jop-sdram-build` and
  `jop-sdram-smp-bitstream`.
- Also red on a stale declaration, an unexpandable token and a cross-board
  read.


<a id="item-150"></a>

### Item 150 — ~~Four test apps and `JopIhluGcBramSim` are executed by nothing~~ — CLOSED 2026-12-09: each runs somewhere CI runs, and each verdict carries its count

`MultiDimTest`, `ArrayCastTest`, `MultiArrayGcTest` and `GcObjSizeTest` live in
`java/apps/Small/src/test/` and are named by **no** Makefile, workflow or sim —
verified 0 hits across `.github/`, `Makefile`, `java/Makefile`, `fpga/` and
`spinalhdl/src`. `JopIhluGcBramSim` is the same: `command grep -rn "IhluGc"`
over the build and CI trees returns nothing.

Four closed items rest on them:

| item | rests on |
|---|---|
| [2](#item-2) | `JopIhluGcBramSim` — its `verified == 0` anti-vacuity check |
| [23](#item-23) | `MultiDimTest` — 3-D/4-D/ref/zero-length after 30k rounds |
| [24](#item-24) | `GcObjSizeTest` |
| [26](#item-26) | `ArrayCastTest` — "now **36 checks**" |

`DoAll` does not substitute: item 23 says so explicitly — *"DoAll's
`MultiArray` passed throughout that defect."*

**The specific decay path.** `ArrayCastTest` prints `fails 0 / ARRAYCAST OK` and
**no count**, so deleting a check leaves it green and silently falsifies item
26's "36 checks". That is exactly the vacuity [item 2](#item-2) fixed in a
different sim by asserting `verified != 0`, and exactly what
[item 111](#item-111) is about.

**Open.** Either run them (a CI entry, or fold their assertions into `DoAll`) or
say in each item that its evidence is not executed. The cheap first step is a
count assertion in each app, so a silently shrinking test cannot pass.

**Closed 2026-12-09.** Each subject now runs where CI runs, and each verdict
carries its count, so a test that loses a case cannot print it.

- **`JopIhluGcBramSim` was already in CI**, since 1896cd2b (item 197), in the
  `jvm-suite-sims` DeepAll entry. That step greps `PASS: 2 cores`, a line the
  sim prints only with `verified != 0`.
- **`ArrayCastTest` counts its checks.** CI's card-table job runs it on both
  JopSim and the RTL and needs `ARRAYCAST OK 36 checks` from the RTL, with all
  46 lines equal (1.9M cycles).
- **`MultiDimTest` and `GcObjSizeTest` are too long for the RTL in CI:**
  MultiDimTest is 10 checks in about 71M cycles, GcObjSizeTest 5 rows at
  32 MB in 213M bytecodes. They run in JopSim through `jopsim-gc`, README step
  3d, whose entries now take `app:VERDICT[:memwords[:budget]]`.
- **`MultiArrayGcTest` was already in `jopsim-gc`.**
- **Items 2, 23, 24 and 26** now say where their evidence runs, and which
  numbers are hardware records rather than re-executed.
- **Found on the way:** at JopSim's 1 MB, GcObjSizeTest's out-of-memory rows
  leave a handle pointing past the heap. Filed as [item 202](#item-202).

Guard: CI step "JopSim against the RTL (array casts)" (`ARRAYCAST OK 36
checks`) and `make -C java jopsim-gc` (`MULTIDIM OK 10 checks`, `OBJSIZE OK 5
rows`).

- Red before the change: neither count was printed.
- Red with one check deleted: `ARRAYCAST OK 35 checks` and `MULTIDIM OK 9
  checks` each failed their step.


<a id="item-151"></a>

### Item 151 — ~~`XdcGenerator` is wrong for the DB V5: TX/RX crossed, reset missing~~ — FIXED, hardware-proven 2026-09-10

Found 2026-09-10 while attempting [item 149](#item-149). Generating constraints
for `xc7a100tDbSerial` and diffing against the tracked, **hardware-proven**
`xc7a100t_dbv5_base.xdc` (the +0.117 ns flagship, DoAll 66/66):

```
generated:  ser_rxd -> A5    ser_txd -> B5    (no resetn at all)
tracked:    ser_txd -> A5    ser_rxd -> B5    resetn -> P4
```

The tracked file states the wiring and why:

```
# RP2040 GPIO0 (TX) -> J3 pin 7 -> FPGA B5 (FPGA rxd)
# RP2040 GPIO1 (RX) <- J3 pin 8 <- FPGA A5 (FPGA txd)
```

**Crossing TX and RX gives silence at every baud**, which is indistinguishable
from a design that never boots — the exact failure the Wukong's own constraint
file carries a warning about. Had the conversion gone ahead, the flagship board
would have come back dead and the constraints would have been the last place
anyone looked.

`resetn` is a separate omission: the generator **does** emit it for the Wukong,
so the capability exists; the DB V5 board model does not declare the core
board's SW2 reset.

**Root cause NOT resolved, deliberately.** `Board.scala:978` maps this UART as
`"TXD" -> "J3:5", "RXD" -> "J3:6"`, while the tracked XDC says J3 pins **7 and
8**. Both resolve to `{A5, B5}`, oppositely assigned. Two sources disagree about
which connector pins carry the console, and this needs the DB_FPGA V5 schematic,
not inference — changing pin assignments on a guess is how a board is bricked.

Note the convention is already documented elsewhere and was already got wrong
once: `Board.scala:1126` records *"TXD/RXD were SWAPPED here before"* for the
MAX1000's FT2232H, establishing that `"TXD"` in a board mapping means the
**FPGA's** `ser_txd`. This is the same defect on a different board.

**FIXED and HARDWARE-PROVEN 2026-09-10.** Both causes were in `Board.scala`,
each against a convention documented in that same file: the RP2040 UART was
named from the BRIDGE's side (`"TXD"` means the FPGA's `ser_txd` — the rule
recorded at the MAX1000's FT2232H, *"TXD/RXD were SWAPPED here before"*), and
the reset key was `"sw2"` where `PinResolver` looks for `"reset"`.

`DoAll` 3/3 on the DB V5 at 2 Mbaud with the generated constraints, timing MET.

Guard: `spinalhdl/src/test/scala/jop/config/ConstraintDriftTest.scala` and
`ConnectorResolutionTest.scala`. The drift test did its job — it fired
*"a known gap is GONE — ser_txd, ser_rxd, resetn"* the moment the fix landed,
forcing the conversion to be reconsidered rather than forgotten. The resolution
test asserts the RESOLVED FPGA pins, so it survives any future renumbering; it
is red-proved on a crossed console, on a half-migration, and on two ports
sharing a pin.


<a id="item-153"></a>

### Item 153 — ~~the Alchitry Au's tracked XDC has no create_clock~~ — CLOSED 2026-12-09: the JOP flow takes the generated XDC, which clocks clk

Found 2026-09-10 while closing [item 149](#item-149)'s gaps.
`fpga/alchitry-au/vivado/constraints/alchitry_au_v2.xdc` — the only XDC that
board's build reads — contains **zero** `create_clock` statements.

The clk_wiz IP does `create_clock -period 10.000 [get_ports clk_in]`, but
`clk_in` is the **IP's own boundary port**, not the design's. The top-level RTL
port is `clk`. If nothing else constrains it, the Alchitry's 100 MHz input is
unconstrained and **any timing number reported for that board is meaningless** —
paths from it would simply not be analysed.

`XdcGenerator` emits the missing constraint
(`create_clock -period 10.000 -name sys_clk [get_ports {clk}]`) plus `CFGBVS`,
`CONFIG_VOLTAGE` and `BITSTREAM.GENERAL.COMPRESS`, which the tracked file also
lacks. So converting that board (item 149) and fixing this are the same job —
and converting it may *surface* a timing failure that was always there rather
than cause one.

**CONFIRMED 2026-09-11** from the board's own build report, not from reading
constraints. Vivado's methodology checks on the Alchitry build say:

```
1. checking no_clock (197)
   There are 197 register/latch pins with no clock driven by root clock pin: clk
4. checking unconstrained_internal_endpoints (491)
```

So 197 register pins are driven by an unclocked root and 491 endpoints are
unconstrained. The build still reports `MET, WNS +0.358 ns` — that number covers
only the subset of paths Vivado could analyse, which is exactly the failure mode
this item predicted: **a green timing result from a design most of which was
never timed.**

Worth noting how it survived: the Alchitry had no `probeAlias`, so `hw_verify`
refused the board and nobody ever programmed it ([item 156](#item-156)). An
unconstrained clock on a board nothing runs produces no symptom at all.

Incidental, already proven: the tracked file's four `usb_rx`/`usb_tx` lines are
dead — the RTL has zero such ports, and they sit on the same pins as
`ser_rxd`/`ser_txd`.

**No guard.** Nothing asserts that every top-level clock port carries a
`create_clock`; that check would be worth having across all boards, and would be
the durable form of this item.

**Closed 2026-12-09.**

- **Vivado before and after (project flow):**
  - `no_clock` 197 → 0;
  - `unconstrained_internal_endpoints` 491 → 0;
  - `sys_clk` is now timed: 314 endpoints, +5.335 ns.
- **The tracked file stays** as the drift oracle, and for
  `FlashProgrammerDdr3Top`, which is still unclocked and declared by design.
- **Finding:** the build misses setup inside the core, both before (−0.258
  ns, in the stack stage) and after (−0.145 ns, fetch `ir` → `romAddr`). Only
  `clk_pll_i` is involved, on the default-directive flow. Item 153's
  2026-09-11 "MET +0.358" no longer holds. Filed as [item 203](#item-203).

Guard: `check-generated-deps.sh` and `BoardClockDomainTest`. Both were red on
86463914.

- `check-generated-deps.sh` fails if `alchitry-au:project` reads the tracked
  file.
- `BoardClockDomainTest` requires every Xilinx preset's XDC to create its
  board clock, auSerial's on `clk`.


<a id="item-154"></a>

### Item 154 — ~~JopSim cannot run any image: it answers 0 for `IO_MEM_SIZE`, and the runtime's fallback heap overruns its 1 MB — item 137 was closed over this blocker~~ — CLOSED 2026-11-11: two faults in `IOSimMin` fixed, and CI runs JopSim

**CLOSED 2026-11-11. Two faults, both in `IOSimMin`, and CI now runs JopSim.**

- **`IO_MEM_SIZE` is answered** with `MAX_MEM`, the end of JopSim's memory in
  words, as `Sys` register 14 answers it on a board. `Startup` sizes the heap
  to it and never takes the `appEnd + 262144` fallback, so `MAX_MEM` stays at
  1 MB.
- **The microsecond counter counts from the simulation's start**, as `Sys`
  counts from reset. It was `((int) System.currentTimeMillis()) * 1000`, the
  wall clock cut to 32 bits, which is negative for 36 minutes in every 72.
  HelloWorld starts with `n = 0` and prints when `n <= c`, so for those 36
  minutes it printed nothing, and JopSim ran on and exited 0. Writing the guard
  found it: with the first fix alone, the run reached `M0` and printed nothing,
  the counter reading −1,064,622,024.
- **Proved red twice on the guard below.** At HEAD it failed with
  `writeMem: wrong address: 274667`, JopSim exiting 1. With only the
  `IO_MEM_SIZE` fix, JopSim ran out its 3M bytecodes and exited 0 with no line
  printed. With both fixes it passes, and the first `Hello World!` comes about
  540,000 bytecodes in. That pass came while the old counter still read
  negative, so the counter fix made it, not the clock wrapping round.
- **Stock JopSim now reproduces the performance counts.** `LoopKfl` on the i9+
  SDRAM image runs to `JVM exit!` in 12,051,089 instructions, the count the
  8 MB scratch copy gave for items [179](#item-179), [54](#item-54) and
  [55](#item-55). Small's HelloWorld boots and prints too.

**Guard:** `make -C java jopsim-hello` (`java/Makefile`) runs Smallest's
HelloWorld for 3M bytecodes and needs its `Hello World!` line; an exit status
alone never passes it. README step 3b runs it on every push through
`.github/scripts/run-readme-walkthrough.sh`, which now needs a `PASS:` line from
it, as it does from the HDL simulations. Proved with a masked exit status
(`|| true` on a starved budget): the runner failed it with that change and
passed it without.

*The rest of this item is the record as it stood while open.*

**Reproduced 2026-11-11, and it is every image, not two targets.**
`make -C java sim-smallest` at HEAD stops at the collector's first allocation:

    writeMem: wrong address: 274667

The same recipes, run on the i9+ SDRAM preset's images, stop at 274665
(Smallest) and 274775 (Small). Each is the last word of a heap that reaches
262,144 words past the image's end.

- **Why.**
  - `IOSimMin.read` has no case for `IO_MEM_SIZE` (`IO_BASE + 126`, address −2).
    It prints `Default read -2` and returns 0.
  - `Startup.java:92-96` then falls back to `appEnd + 262144`. That fallback was
    `appEnd + 16384` until ffa1982 (2026-03-01) raised it to 1 MB for the
    network stack.
  - JopSim's whole memory is 1 MB (`MAX_MEM`, unchanged since 9e10839), so every
    image since then asks for more than JopSim has.
- **What it cost.** The bytecode counts behind items [179](#item-179),
  [54](#item-54) and [55](#item-55) came from a scratch copy of JopSim with
  `MAX_MEM` raised to 8 MB ([performance outlook](analysis/performance-outlook.md),
  "Reproducing the numbers"). The tree cannot reproduce them as it stands.
  Ranked above those items for that reason: re-counting after any change to the
  call path needs JopSim.
- **The fix, tried in a scratch copy.**
  - Answer `IO_MEM_SIZE` in `IOSimMin` with JopSim's memory end. That is what
    the hardware does: `Sys.scala` register 14 returns the usable memory end in
    words.
  - The runtime then sizes its heap to the simulator, as it does to a board, and
    `MAX_MEM` can stay at 1 MB.
  - With that one `case`, both HelloWorlds boot and print, and `LoopKfl` runs to
    `JVM exit!` with the same 12,051,089 instructions as the 8 MB copy.
- **Guard to write.** Nothing runs JopSim: `java/Makefile` notes that no CI job
  runs either target. A JopSim run of `Smallest` that expects `Hello World!`
  would be red today.

[Item 137](#item-137) lists, in its own text, *"**Also blocking:**
`make -C java sim-smallest` and `sim-small` cannot run at all"* — and both cited
lines are unchanged:

```
java/tools/src/com/jopdesign/tools/JopSim.java:65   static final int MAX_MEM = 1024*1024/4;
java/runtime/src/jop/com/jopdesign/sys/Startup.java:95   mem_size = appEnd + 262144;
```

The 2026-09-04 fix addressed the `<clinit>` interpreter only, and the DONE
heading then covered a blocker nobody closed. Found by the 2026-09-10 audit,
which corrected the record — and then **left the work untracked until
2026-09-11**, which is the same defect one level up.

**No guard when filed.** The honest first step was to run
`make -C java sim-smallest` and see what it did then, rather than trusting
either the item or this one. *(Done 2026-11-11; the reproduction is above.)*

<a id="item-155"></a>

### Item 155 — the status file grew back, and nothing guards size

> **2026-10-13: 11,267 lines, and 16 sections over the 100-line threshold** —
> item 133 alone is 2,242 lines in-file, item 141 724. Measured after the docs
> review that rebuilt §2 to index every item (11,132 lines before it).

[Item 116](#item-116) split `current-status.md` from 9,671 lines to 4,828 and
established the rule that sections ≥100 lines move to `docs/status/item-N.md`.
It is **7,475 lines** now, and seven sections break the rule in-file:

| item | lines |
|---|---|
| 141 | **717** |
| 131 | 240 |
| 136 | 234 |
| 128 | 162 |
| 111 | 122 |
| 149 | 108 |
| 129 | 108 |

Item 141 alone is larger than any of the 18 journals that were split out.

**Why it decayed:** `check-status-index.sh` asserts anchors, links, the priority
list and journal presence — every *consistency* property — and nothing about
size. The rule lived only in the item that created it.

**Guard to write:** no `### Item N` section may exceed the threshold without a
`docs/status/item-N.md` link. That is mechanical and would have prevented all
seven. Note this session added to the file repeatedly while the rule was
already broken.


<a id="item-156"></a>

### Item 156 — ~~two attached boards could not be programmed, and nothing noticed~~ — FIXED 2026-09-11

Guard: `.github/scripts/check-probe-selection.sh`

**Found 2026-09-11** while running DoAll and the GC soak on every attached
board. Two of the six could not be programmed at all, for two different reasons
with one shape: **Board.scala's probe and tool fields are fallbacks, and a
fallback that is wrong for a given board cannot announce itself.**

| board | declaration | what happened |
|---|---|---|
| Alchitry Au V2 | `consoleAlias` but **no** `probeAlias` | `hw_verify` refused it: *"board 'alchitry-au-v2' has no PROBE_ALIAS in its config"* |
| CYC5000 | neither `loaderCable` nor `loaderBoard` | `HwVerifyDescriptor` fell back to `PROGRAM_TOOL=quartus`; Quartus never enumerates its Arrow blaster |

**The Alchitry is the more expensive of the two.** It was the ONE attached board
that could not be hardware-verified, so nothing ever ran it — which is precisely
why [item 153](#item-153)'s 197 unclocked register pins survived undetected. A
board that is never tested generates no evidence that anything is wrong with it.

**The CYC5000's failure read as dead hardware.** `openFPGALoader -b cyc5000`
returned *"Read ID failed"* and *"SPI flash write failed"*. It was in fact
programming the **Alchitry**: both probes are FTDI parts on vid:pid `0403:6010`,
so a bare `-b` takes whichever enumerated first. `--detect` settled it —
*"idcode 0x362d093 manufacturer xilinx family artix a7 35t"* — a Xilinx part
answering for a Cyclone V. Two more defects sat behind that one:

- `hw_verify.program()` selected the probe by `--busdev-num` only in the
  `LOADER_CABLE` branch, on the reasoning that *"two dirtyJtag probes are
  attached"*. Two **FTDI** probes are attached too. Selection now happens in
  both branches.
- `find_bitstream` ignored which tool would read the file. openFPGALoader
  refuses a `.sof` (*"please use rbf or svf file"*), and the resulting
  *"Failed to claim FPGA device: Error: wrong file"* reads like a probe problem
  and is a file-format one. It now prefers `.rbf` for openFPGALoader, which also
  stops the "more than one bitstream" guard firing on a directory that
  legitimately holds both.

**Why a guard and not four fixes.** `fpga/scripts/jtag_probe_map` already
records what is physically attached and what *kind* of probe each board has.
Nothing joined that to Board.scala, so a board could name a probe the registry
has never heard of, or sit on a tool that cannot drive its probe kind, and the
first symptom would arrive as a hardware fault months later. The guard asserts
the join: every board with a `consoleAlias` has a `probeAlias`; every
`probeAlias` resolves in the registry; and the kind the registry records matches
the tool `HwVerifyDescriptor` will compute (`usb-blaster` → Quartus, because the
openFPGALoader busdev patch covers dirtyJtag only; everything else →
openFPGALoader, because Quartus cannot see it).

Proved red against `Board.scala` at 39611af — it named both defects — and
against a typo'd alias and a no-parse tripwire. Running that red proof is what
found the guard's *own* bug: tab-separated records plus `read` (tab is IFS
whitespace, so a run of them collapses) slid the Alchitry's empty `probeAlias`
field left, and the guard reported the right board for the wrong reason. A green
run would never have shown it.

**All six attached boards now pass**, DoAll 68/68 and the GC soak, timing MET:
EP4CGX150, XC7A100T + DB V5, Wukong, Colorlight i5, CYC5000, Alchitry Au. The
A-E115FB stays out — its Pico blaster died and the board is powered off.


<a id="item-157"></a>

### ~~Item 157~~ — the stop-the-world leak detector is incremented by nothing, and every SMP GC round prints its zero as evidence — **FIXED 2026-09-14, in hardware**

**Found 2026-09-11** while acting on [item 132](#item-132), which names this
instrumentation as *"the place to look first"* for the second consequence it
describes. There is nothing there to look at.

`GC.java` reads the counter at both ends of the halt window:

```java
Native.wr(1, Const.IO_GC_HALT);
int mtAtHalt = mutatorTick;           // 2185 -- snapshot INSIDE the halt window
...
int mtDelta = mutatorTick - mtAtHalt; // 2237 -- "Did anything run while the
if (mtDelta > haltDeltaMax)           //         world was supposed to be stopped?"
    haltDeltaMax = mtDelta;
```

**`mutatorTick` is assigned by nothing, anywhere in the tree.** Those three
lines — the declaration, and the two reads above — are its only occurrences in
`java/`. `mtDelta` is therefore always 0, `haltDeltaMax` is always 0, and the
field's own comment, *"Largest mutator advance seen across a stop-the-world.
Must stay 0"*, is satisfied by construction rather than by observation.

**And the zero is published as a result.** `SmpGcTest.java:650` prints it every
round:

```java
JVMHelp.wr(" haltLeak "); wrInt(GC.haltDeltaMax);
```

So every SMP GC soak this project has run — including the core-count validation
runs at 1/4/8/12 on the EP4CGX150 and 4/6/8 on Wukong DDR3 — has emitted
`haltLeak 0` on every line. That reads as "no mutator advanced during
stop-the-world", and it is a statement the code cannot make.

This is [item 111](#item-111)'s class exactly — a check that cannot fail — with
the aggravating detail that this one is *printed*, so it does not merely fail
silently, it actively reassures. It is also why item 132's second consequence
has never been looked at: the instrument for it appeared to be reporting clean.

**CORRECTION — it was left inert DELIBERATELY, and this item first said
otherwise.** [Item 1's journal](status/item-1.md) records the decision and the
reason:

> Every attempt to instrument core 1's hot loop made the failure arrive
> *sooner* — adding a `GC.mutatorTick` bump to the publisher took it from
> "fails in round 1" to "dies before round 0 finishes". […] The runtime-side
> half is committed and inert […] Nothing bumps `mutatorTick` by default, so it
> costs one static read per minor GC and shifts nothing. Wire it up from a
> mutator only if hardware measurement becomes worthwhile again.

So the software counter was tried, measurably perturbed the thing it was
measuring, and was parked on purpose. That is a sound call, and this item was
wrong to imply an oversight. **What was actually wrong is narrower and still
real: `SmpGcTest` prints the resulting constant every round as `haltLeak`.** An
inert field is a parked tool; an inert field published each round as a number is
an all-clear nobody earned.

Item 1 also names the right answer, which is the one taken here — *"measure the
halt in SIMULATION, not on hardware […] the check is simply: while any core
asserts `gcHaltReg`, does another core's `pc` advance?"* Doing it in **hardware**
is the same measurement with the same zero perturbation, and it works on the
boards as well as in a sim.

---

**FIXED 2026-09-14.** `mutatorTick` is deleted. `haltDeltaMax` now comes from
`IO_GC_MUTATOR`, a hardware counter of cycles on which a gcHalt was in force and
some core was neither the requester nor halted.

Guard: `CmpSyncFormal` (2 properties) + `SysFormal` (3 properties).

The chain is proven in three places, because the failure being fixed is
precisely a value nothing could move:

| what | where | red-proved by |
|---|---|---|
| the signal asserts in the scenario that matters | `CmpSyncFormal` | tying `haltViolated` to `False` — the property failed, its control passed |
| the counter counts, and only then | `SysFormal` ×2 | disabling the counter enable — "advances" failed, "does not advance" passed |
| the count is readable on `IO_GC_MUTATOR` | `SysFormal` | — (asserts the read mux, independent of counting) |

`CmpSync`/`Ihlu` compute the condition, since they already derive every core's
`halted`; `Sys` counts it and exposes it on the free READ direction of `IO_WD`,
the same trick `IO_ROOT_DATA` uses on `IO_GC_HALT`. Free-running and saturating,
read as a difference either side of the halt window — the same shape the dead
field had, so the collector's two read sites did not move, only what they read.

**Timing: the signal had to be registered.** Combinationally it fans out from
`nextState` through every core's `halted`, OR-reduces, and lands on `cpuCnt`
counter enables — a cluster-wide path that cost the 8-core EP4CGX150 its
timing. Measured, Slow 1200mV 100C:

| | slack | verdict |
|---|---:|---|
| before this item (mirrored card table) | +0.346 | MET |
| `haltViolated` combinational | **−0.790** | **VIOLATED** |
| `haltViolated` registered | **+0.167** | MET |

A cycle of latency is free here: the value is read as a difference across a
window thousands of cycles long, so a uniform shift is invisible and only the
first and last cycle of a window can differ, by one. The formal property was
tightened to assert on the *past* condition — written on the present one it
passes anyway, because LOCKED persists and the register catches up inside the
BMC depth, which is passing for the wrong reason.

Margin is thinner than before (+0.167 vs +0.346). If it needs recovering, the
obvious lever is one counter in `JopCluster` broadcast to every `Sys` instead of
`cpuCnt` separate 32-bit adders counting the same global signal.

**ON HARDWARE IT STILL READS ZERO — and that is now a measurement.** 8-core
EP4CGX150, `SmpGcTest`: `SMPGC OK`, `haltLeak 0` on every round. The difference
from before is that 0 is now capable of being something else.

It is also the expected answer for *this* workload, which is worth stating so
the zero is not read as a proof of the STW invariant. `SmpGcTest` contains no
`synchronized` of its own; the only lock in play is the allocator's global
`mutex`, and `minorGc` is reached only from `allocGen` — **with that mutex
held, by the collector**. So every other core is either blocked on it
(`lockWait` → halted) or owns nothing (→ halted), and there is no exempt owner
to run. Provoking a non-zero needs a core holding a *different* lock across a
GC, which is exactly the test vehicle [item 158](#item-158) needs anyway.


<a id="item-158"></a>

### ~~Item 158~~ — "stop the world" is a request with no acknowledgement, and the lock-owner exemption guarantees it is sometimes not honoured — **FIXED 2026-09-14**

**Split out of [item 132](#item-132) on 2026-09-11**, which calls this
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
   ([the global lock is not reentrant](#item-1), CmpSync) broke the SMP GC for
   days and did so as corruption rather than as a hang, so it deserves a sim
   that reproduces a nested acquire during a halt before anything is built.

**RED PROOF ON HARDWARE, 2026-09-14: `haltLeak 5213`.**

[Item 157](#item-157) made `haltDeltaMax` a real measurement, and the vehicle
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
vacuous-zero shape [item 157](#item-157) existed to eliminate.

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

### Item 61 — ~~`make -C java all` fails at HEAD~~ — FIXED 2026-08-24. It was worse: NO app in `apps/Small` could be built

**Found 2026-08-24** while establishing a baseline for the build-tree move, and
**confirmed pre-existing** by stashing that work and reproducing it at HEAD.

```
com.jopdesign.common.misc.ClassInfoNotFoundException:
  Class 'java.lang.Throwable' could not be loaded: Couldn't find: java/lang/Throwable.class
    at com.jopdesign.build.PreLinker.main(PreLinker.java:53)
```

`apps/Small` is the ONE app that compiles with `-sourcepath` from a single entry
point:

```make
$(TARGET_JAVAC) -sourcepath $(SRCPATH) -d $(CLASSES_DIR) $(APP_SRC)/$(APP_PKG)/$(APP_NAME).java
```

The other seven `find` every source and compile the lot. With `-sourcepath`,
javac emits only what is reachable from the entry point, so classes the JVM
needs but the application never names — `java.lang.Throwable` among them — are
never written, and PreLinker cannot resolve them.

It builds when `build/classes` already holds the output of some earlier, wider
compile, which is why this survived: the failure only shows from clean. Note
`make -C java all` builds `Smallest`, `Small` and `InterruptTest`, so the
aggregate target fails even though six of the eight apps are fine.

**FIXED (`4e1c669`), and the first attempt was wrong.** Using the `find` form
like the other seven fails here with 89 errors: this directory holds apps with
different dependencies — `NetTest` and `HttpServer` need
`EXTRA_SRC=../../net/src` — so compiling all of `src/test` needs every optional
source root supplied. The fix bulk-compiles the runtime and *names* the app,
letting `-sourcepath` pull in what it uses.

Regenerated images are ~1.8 KB larger than the stale ones, the runtime now being
fully compiled rather than reachability-pruned. `JopCoreBramSim` runs the
rebuilt `Small/HelloWorld.jop` to completion and prints `Hello World!`.

**The scope was wider than first filed**: not just `HelloWorld` but every app in
the directory — `GcStressTest`, `CardMarkTest`, `NCoreHelloWorld`,
`MultiArrayGcTest`, `ZeroBench` and the rest. Their `.jop` files on disk were
artifacts of an older working state that no longer regenerated, so any test
using one was running an image that could not be reproduced from source.

<a id="item-62"></a>

### Item 62 — ~~`JopFloatCuBramSim` reads a microcode variant that has never existed~~ — CLOSED 2026-11-05: the sim is retired; the float CU runs on the standard microcode

**Raised 2026-08-24** while moving the microcode tree. The simulation loads:

```scala
val romFilePath = s"${MicrocodePaths.root}/floatcu/mem_rom.dat"
```

`asm/Makefile` builds `simulation`, `serial` and `flash`. There is no `floatcu`
target and there is no evidence there ever was, so this simulation has never
run.

It was left pointing at the variant it asks for rather than quietly repointed at
the simulation ROM, which would make it run against microcode nobody has checked
it against — a passing test proving nothing. Same family as the `lmul_sw`
fallback that went years unexecuted: an implementation no preset selects gets no
coverage, and a simulation no variant supplies gets none either.

Decide whether the float CU wants its own microcode variant or whether the
simulation should use the standard one, then either add the target or repoint
it.

**Closed 2026-11-05 by retirement** ([item 176](#item-176)). The float CU
wants no microcode variant of its own: CI's `JopDcuCacheSim` has always run
every compute unit on the standard simulation microcode, and
`JopConfigJvmTestsSim ep4cgx150HwFloat` -- the float CU's own preset -- passes
DoAll on it, 68 of 68. So `JopFloatCuBramSim` went (`240a950`), with the two
other sims that loaded DoAll into 256 KB.


<a id="item-63"></a>

### Item 63 — One unexplained Wukong SDR startup crash in six runs

**Observed 2026-08-24**, first hardware run of the rebuilt `wukongSdram`
bitstream. `DoAll` never reached its first test:

```
GC: generational, #"-word cards
Uncaught exception: Uncaught exception: Uncaught exception: ...
```

The `#"` where a digit belongs, and a later `Uncaught pxcetion`, are character
corruption on the CH340N — the crash loop floods it faster than it keeps up.
That is a CONSEQUENCE, not the cause: `HelloWorld` on the same bitstream at the
same 2 Mbaud printed a clean banner immediately afterwards.

**Not reproduced.** Five subsequent runs of the identical bitstream, each with a
fresh reprogram, gave 66/66.

**Why this is filed rather than dismissed.** It was one run away from being
reported as "this session's build-tree work broke the Wukong", which would have
been wrong. What refuted it:

- the **Aug 23 bitstream**, built before any of this session's work, passes
  66/66 with today's image — so the image and the shared chain are sound
- the same NEW bitstream then passed five times
- the generated XDC is byte-identical to the pre-session one, and the Verilog
  differs only in its git-hash comment

So there is no regression to bisect, and equally no explanation. Recorded so a
second sighting is recognised as the second, not the first. Note the design
meets timing comfortably (WNS +0.414 ns), which argues against a marginal path.


<a id="item-64"></a>

### Item 64 — `GcStressTest` free memory falls 0.42 bytes per round, on every board

> **2026-10-12 — a seventh board, the same staircase.** The 1 GB A-E115FB:
> 3.37 M rounds, zero upward steps, **0.4000 B/round**
> ([journal](status/item-64.md)). A heap four times the others' does not make
> the metric recover.
>
> **2026-09-11 — the metric, not the leak, is the thing to chase first.** A
> six-board sweep re-measured this and redirected the item. On the ONE board
> that visibly collects (Alchitry Au, 58 upward steps in 380,448 samples) the
> post-collection high-water mark is **flat**: it spans 2,696 bytes over 373,406
> rounds, slope **−0.00055 B/round**, and its last values are *higher* than its
> first. A leak cannot look like that.
>
> The other five boards record **zero** upward steps in 1.4 M samples — while
> demonstrably reclaiming memory, since `GcStressTest` puts roughly **500 MB
> through a heap whose reported free space is 5.46 MB**. `GC.freeMemory()` is
> `(allocPtr - copyPtr) * 4` (`GC.java:1650`), the gap in the current semispace,
> which recovers at a flip and not at a minor collection. The instrument is not
> seeing the collections.
>
> **The open question is no longer "where is the leak".** It is why the same
> metric recovers 58 times on a 266 MB board and never once on `wukongFull` /
> `xc7a100tDbSerial` at 262 MB — same source, same collector, same app. Until
> that is answered the 0.42 B/round figure is a property of the instrument as
> much as of the heap, and this item has reasoned from it since 2026-08-25.


**A second cause ELIMINATED 2026-09-03.** [Item 141](#item-141) — the write
barrier scribbling `GREY_END` into the program image — was the strongest
remaining candidate: a real defect, live on every board, losing data in a way a
slow leak would look like. It is not this either. With it fixed, the same three
boards decline at **0.4016 / 0.4218 / 0.4235 bytes per round**, matching the
pre-fix figures to four decimal places.

**One cause ELIMINATED 2026-09-02.** [Item 131](#item-131) — the card-table
clear-all silently dropping every concurrent mark — was a strong candidate: it
is a real defect, it was live on every board here, and it loses references
exactly the way a slow leak would look. It is not this. With the clear made
blocking, three boards still decline at **0.4014 / 0.4220 / 0.4229 bytes per
round** (439k / 360k / 206k rounds), matching the pre-fix 0.42. Ruled out by
measurement, not by argument.
**Found 2026-08-25** by giving `hw_verify.py` a soak check, and it had been
sitting in plain sight in two hardware logs.

`GcStressTest` allocates ten `int[32]` per round, all immediate garbage, and
prints `GC.freeMemory()`. Free memory does not hold level — it declines
MONOTONICALLY, with no recovery in any window:

| board | memory | rounds | free start → end | rate |
|---|---|---:|---|---|
| Colorlight i5 | 8 MB SDR, ECP5 | 345,115 | 5,459,328 → 5,313,644 | **0.422 B/round** |
| EP4CGX150 | SDR, Cyclone IV GX | 479,784 | 5,459,328 → 5,257,068 | **0.421 B/round** |

Two boards, two memory systems, two FPGA families, and the rate agrees to three
significant figures. That is deterministic consumption, not measurement noise.

Windowed, the i5 run shows no sawtooth at all — each tenth has a band of about
14.5 KB and its floor sits below the previous one's:

```
  win 1   rounds      0.. 34510   min 5444204
  win 5   rounds 138044..172554   min 5386092
  win10   rounds 310599..345109   min 5313644
```

**Why it went unnoticed:** it is slow. 470 MB is allocated over 345k rounds and
only 146 KB goes missing, so the collector is plainly working — the heap would
be gone in a few thousand rounds otherwise. At this rate free memory lasts about
12.6 million rounds, well past any soak anyone has run.

**And it was reported as "free flat" three times in this session.** That claim
came from `tail -3` of the log, where consecutive rounds do look identical.
Three lines of a 345,116-line series is not a trend, and a soak whose verdict is
a substring match cannot see the difference — which is the argument for the
checker that found it.

Candidates not yet distinguished: handle-table growth (`GC.MAX_HANDLES`),
fragmentation in the tenured space, or something retaining a few bytes per
collection. **Measure before choosing** — the rate being identical across memory
systems points away from anything memory-controller-specific.

**[Full journal →](status/item-64.md)** — 49 lines of measurement detail.

**2026-12-10: another candidate, unmeasured -- [item 206](#item-206).** The
conservative stack scan promotes dead young objects through stale stack
words; whether that contributes to the drift here has not been measured.

<a id="item-65"></a>

### Item 65 — ~~Both SD exercisers fail on hardware, and it is not the conversion~~ — CLOSED 2026-11-01: both pass on a cold card; five defects, two in the controllers, three in the exercisers

**Found 2026-08-25**, first hardware run of the converted SD exercisers on the
EP4CGX150 + DB v4 with a card in the slot.

| | T1:DETECT | INIT | T2:WRITE | T3:READ |
|---|---|---|---|---|
| SD native (4-bit) | PASS | **FAIL** `0x41` | PASS | PASS |
| SD over SPI | PASS | **FAIL** | FAIL | FAIL |

`dbgStep 0x41` is **ACMD41 timeout — no response**, after 0xac8 (2760) retries.
`docs/peripherals/db-fpga-sd-card.md` records all four passing, so this is a
change from a state that once worked.

**It is NOT the build-tree conversion.** The only functional difference that
conversion introduced was the clock: the hand-written project built against the
60 MHz `dram_pll.vhd` while the top declared 80 MHz, and the converted flow
generates a PLL that matches its declared 80. Rebuilt at **60 MHz** — the
historical frequency — and the failure is IDENTICAL, same code and same retry
counts (0x588 then 0xac8). Pins were already proven identical to the
hand-written `.qsf`, and the SDRAM exerciser on the same board, same generated
PLL and same generated project passes all three of its tests.

**The odd part, and where to start.** Native reports INIT failed yet WRITE and
READ then pass — so the card is demonstrably working. Either the ACMD41 check is
reporting a false failure (the same shape as bug 27, where T2:WRITE reported
FAIL on a write that had succeeded), or INIT recovers through a later path and
the verdict is stale. The SPI exerciser failing everything after DETECT is a
different symptom and may not share a cause.

**Confound worth eliminating first**: an SD card latches SPI mode until it is
power-cycled, and the SPI exerciser was run before the native one. The native
result was reproduced on a second run, so it is not order-dependent within
native, but neither exerciser has been run from a cold card.

Not chased further here -- this session's task was the build port, and the
conversion is cleared.

**Closed 2026-11-01** on the EP4CGX150 + DB V4, every run from a power-cycled
card (an SD card left in SPI mode stays there until power-off, which is what
the August "confound" was).

*Native.* On a cold card the native exerciser passed INIT and failed WRITE and
READ on every loop -- the inverse of August. August's INIT FAIL was the card
still in SPI mode from the SPI run; its WRITE/READ PASSes were false: T2
checked only the data CRC flag, and T3 compared the FIFO memory, which T2 had
just filled with the expected pattern and a read that receives nothing leaves
alone. The real defect was **SdNative's write start bit inside NWR**: driven one
SD clock after the CMD24 response, where the spec asks for two. The Java
driver never hit it (software is slow); the exerciser always did. Fixed in
`SEND_START`; the exerciser now fails on timeouts and short reads and prints
the status. 3122 loops, all PASS.

*SPI.* CMD0 got no answer at all. Two defects in turn: **SdSpi moved MOSI on
the edge that raised SCLK** (zero hold time at the card; `SdSpiTest` was
written around it), and **the exerciser sent each command straight after the
last response byte** -- on a cold card CMD8 came back 0x05 (illegal), later
responses arrived 2-3 bits off the byte boundary, and the card answered nothing
more until power-off. One idle 0xFF byte before every command fixes both the
alignment and the wedge. Then two waits shorter than the spec: ACMD41 (1000
rounds, ~0.7 s; this card took up to >1000) and the read token (~5 ms; SDHC
allows 100 ms). 3028 loops, all PASS. The first-read-after-power-up case is
not re-run under the new token limit.

*Found on the way.* The Java `SdNative` driver read card presence from bit 8
(the RTL's fifoEmpty) -- fixed and held to the RTL by a test. And the
`ep4cgx150DbFull` rebuild missed timing by 0.259 ns on the VGA reset
synchronizer's input: the .sdc grouped the VGA pixel clock (PLL c3) with the
80 MHz system clock. c3 now has its own asynchronous group; the rebuild met
timing (+0.109 ns) and HttpServer still mounts the card's FAT32 and serves it
(the exercisers' block-1000 writes left the filesystem intact).

Guard: `spinalhdl/src/test/scala/jop/io/SdNativeTest.scala`
(`SdNative_write_waits_nwr`, `SdNative_java_status_bits_match_rtl`),
`spinalhdl/src/test/scala/jop/io/SdSpiTest.scala`
(`SdSpi_mosi_holds_across_sclk_rise`),
`spinalhdl/src/test/scala/jop/config/GeneratedConstraintsTest.scala` (VGA
pixel clock asynchronous); the exercisers' protocol fixes have no simulation
-- they are checked on hardware only.


<a id="item-66"></a>

### Item 66 — the EP4CGX150's Ethernet/VGA/SD was lost in a migration, not removed

**Found 2026-08-25** while deciding whether to convert the flow.

`jop_dbfpga.qsf` assigns **95 pins**, including Ethernet (`e_mdc`, `e_mdio`,
`e_rxd`, `e_txd`, `e_gtxc`, …), VGA (`vga_r/g/b`, `vga_hs`, `vga_vs`) and SD
(`sd_clk`, `sd_cmd`, `sd_dat_*`, `sd_cd`).

**[Full journal →](status/item-66.md)** — 116 lines of investigation detail.


<a id="item-67"></a>

### Item 67 — `ep4cgx150DbFull` has `useStackCache` off; the original had it on

> **2026-10-13 — the gate is gone.** Item 14 closed: the stack cache is
> hardware-validated on external memory ([item 133](#item-133)). Turning it on
> here is now a choice to measure, not a dependency to wait for.

**Raised 2026-08-25** when the DB_FPGA preset was written back (item 66).

`JopDbFpgaTopVerilog`, the configuration that ran the working TCP/IP stack, set
`useStackCache = true`. The restored preset sets it **false**, matching
`ep4cgx150Serial`.

That was deliberate: stack-cache SDRAM integration is still open -- it is
verified in BRAM but needs per-core stack regions -- so turning it on at the
same time as restoring the peripherals would have made the first build back
differ from the known-good configuration in TWO places rather than one. If the
restored build misbehaves, the cause should not have two candidates.

Revisit once the stack cache lands, or sooner if a measurement wants it: the
original chose it for a reason that is not recorded, and the Ethernet driver
moving whole frames is the obvious guess.


<a id="item-68"></a>

### Item 68 — ~~Ethernet links at 1 Gbps but no packets move~~ — FIXED 2026-10-12: two causes, and the EP4CGX150 had both

> **1. The I/O read re-latch (every board).** `BmbMemoryController` re-latched
> every I/O read from the same address, without the read strobe, until the next
> memory operation (`ioRdPending`, added on 2026-03-01 at 21:04 for an I/O FPU
> that was removed on 2026-03-10 -- seven hours AFTER the networking commits that
> verified ping/UDP/TCP/DHCP on this board). The MAC's RX data register pops its
> FIFO on the strobe, so `ldmrd` got the NEXT word: the length read returned the
> first data word, every frame reached the stack one word late and was dropped,
> and the clear-on-read stats always read zero -- the `Rx=0 Er=0 Dr=0` below. The
> re-latch is gone; an I/O read is answered once, in its read cycle.
>
> - **Wukong `wukongFull`** (RTL8211EG, GMII at 1000M: this item's PHY and
>   interface), same day, same tree, only the re-latch differing. With it:
>   `Link UP 1000M`, the board's gratuitous ARPs on the wire, 0/50 ping, no UDP
>   or TCP -- this item's symptom. Without it: ping 50/50, UDP and TCP echo
>   identical (10 KB and 50 KB), DHCP BOUND, DNS, DoAll 68/68.
> - **Colorlight i9+** (RGMII at 100M), where it was found on 2026-10-11 with
>   `EthRxDiag`: ping/UDP/TCP/DHCP/DNS and DoAll 68/68 on the fixed controller.
> - **The UART RX data register has the same shape.** A burst read back with
>   consecutive `Native.rd(IO_UART)` came back one byte late with the last byte
>   twice, 6 of 6 bursts, on the i9+ and the Wukong with the re-latch; 6 of 6
>   intact without it on all three boards (`UartBacklog`).
> - **Tests**: `BmbMemoryControllerTest` ("an I/O read returns what the device
>   presented in the read cycle") and `JopUartBacklogTest` (real pipeline,
>   microcode and Uart) failed before the fix and pass after.
> - The one reader that could have relied on the re-latch, IHLU's lock status in
>   `monitorenter`, was measured in a 2-core sim: the read lands 9 cycles after
>   the lock write, once IHLU has answered (74 of 74 read 0 in their own read
>   cycle).
>
> **2. The EP4CGX150's receive clock was never timed.** With the re-latch gone
> the EP4CGX150 still showed this item's symptom -- `Link UP 1000M`, its
> gratuitous ARPs on the wire, 0/50 ping -- and `EthRxDiag` showed why: frames
> arrived with their words out of order and wrong top bytes, behind a CRC check
> that passed. The generated SDC (19dcd51, 2026-08-24) put `e_rxc` in
> `set_clock_groups` and never created it, so Quartus dropped the group
> (`Warning (332174): ... e_rxc could not be matched with a clock`) and left the
> 125 MHz receive domain untimed: "Unconstrained Clocks: 1", which `hw_verify`
> does not read. The fitter routed `e_rxc` locally, 2.85 ns of skew over its
> 136 registers, and fixed no hold in it. Re-timed at 8 ns without a refit,
> that placement fails hold by **-1.763 ns** (slow 100 C; -0.923 ns fast
> -40 C), register to register inside the MAC. The hand-written `jop_sdram.sdc`
> had sourced `rtl8211eg_gmii.sdc`, which creates the clock -- this exact bug
> was found and fixed once before, ddbf310 (2026-02-25) -- and the generated
> project also dropped `rtl8211eg_gmii.qsf`'s FAST_INPUT_REGISTER on the
> receive inputs (9dfd889, 2026-08-26).
>
> Fixed in the generators: `TimingConstraints` creates `e_rxc` at 8 ns for every
> Ethernet design, and `QsfGenerator.ethRxCapture` puts the GMII receive capture
> flops in the I/O element. `GeneratedConstraintsTest` failed before and passes
> after: every clock a generated `.sdc` groups must be created or derived,
> `e_rxc` at 8 ns, and the ten FAST_INPUT_REGISTER assignments (it had never
> covered an Ethernet preset).
>
> | EP4CGX150, same day, Wukong and i9+ parked | ping 64 B | TCP 50 KB | CRC errors, 98 B / 1442 B frames |
> |---|---|---|---|
> | re-latch removed only | 0/50 | nothing back | every frame scrambled |
> | + `e_rxc` created | 47/50 | 44,976 B back | 4.6 % / 6.0 % |
> | + I/O-element capture | 48/50 | identical | 3.2 % / 2.8 %; re-run 3.1 % / 5.8 % |
> | + one register per pin (final) | 48/50 | identical | 3.8 % / 7.8 % |
>
> Error rates: `EthRxDiag` flooded with 2,000 98-byte and 500 1442-byte frames.
> Final bitstream: setup +0.306 ns, hold +0.088 ns, `e_rxc` met at every corner,
> no unconstrained clocks; ping, UDP and TCP echo (10 KB and 50 KB identical),
> DHCP BOUND, DNS, the lease answers 10/10. Its one violation is the recovery
> path into a reset synchroniser in `dramPll` c3 (-0.276 ns), the same structure
> as before this work. The Wukong's rebuild with the same receive adapter: ping
> 50/50, UDP and TCP identical, DHCP, DNS, `Er=0 Dr=0`.
>
> The last row is RTL hygiene, not a fix: the GMII adapter computed `last` from
> the raw RX_DV pin, so the pin fanned out through the fabric to the preamble
> detector, the CRC checker and the buffer's cleanup. Every receive pin now
> feeds one register (`GmiiRxCaptureTest`). It removed a real hazard -- re-timed
> at zero input delay, RX_DV's loads spanned -0.91 to +0.90 ns of hold slack --
> but did not change the loss.
>
> **What is left is not this item:** 3-5 % of frames still fail CRC on this
> board, March's own figure was "~2.5 %" (ffa1982), and the Wukong, same PHY and
> MAC, loses none. [Item 166](#item-166).

**Found 2026-08-25**, first hardware run of the restored `ep4cgx150DbFull`
(item 66) on the EP4CGX150 + DB_FPGA V4, cable in, switch connected.

| test | result |
|---|---|
| `NetTest` | `Link UP 1000M`, `UDP:7`, `TCP:7`, `GARP`, `Ready`, then `Rx=0 Er=0 Dr=0` indefinitely |
| `DhcpTest` | `Link UP 1000M`, `DHCP: start` → `DHCP: timeout, restart`, repeating |

**The DHCP timeout is a real failure: there IS a DHCP server on that switch.**
So the board sends DISCOVER and either the frames never reach the wire, or the
offer comes back and the receive path drops it.

What is established:

- **PHY and MDIO work.** Auto-negotiation reaching 1000M is a conversation with
  the RTL8211EG over the management interface, so that path is sound.
- **The MAC sees nothing at all.** `Rx=0` with `Er=0 Dr=0` — not corrupt
  frames, not dropped frames. Nothing.
- **The stack drives TX.** GARP on startup, DISCOVER on a retry loop.

What is NOT established: whether frames leave the PHY. Nothing on this host can
see that segment — it is a NAT'd VM on 192.168.122.0/24 that routes 192.168.0.x
via the gateway.

**The board cannot ping out**, so that diagnostic is unavailable as things
stand: `ICMP.java` has no `sendEchoRequest`. `TYPE_ECHO_REQUEST` appears only as
a constant and in the receive path, and `pingSentCount` counts REPLIES — which
is also why `NetTest`'s `Tx=0` says nothing about the GARP.

**Where to start.** The counters distinguish the halves cheaply: a host on
192.168.0.x pinging the board tests RX and the reply path in one step, and a
capture on that segment shows immediately whether DISCOVER is on the wire. Note
this configuration is not otherwise identical to the one that worked in March —
`useStackCache` is off (item 67) and the design has grown since — but neither of
those would plausibly silence the MAC.


<a id="item-166"></a>

### Item 166 — ~~EP4CGX150 Ethernet at 1 Gb/s loses received frames~~ — WORKED AROUND 2026-10-12: the module's RX clock picks up extra edges, so both EP4CGX150 presets run MII at 100 Mb/s

> **CAUSE FOUND 2026-10-12, a hardware limit.** At 1 Gb/s the EP4CGX150 core
> module's RX_CLK gets an extra edge whenever six or more RXD lines rise
> together, and that byte arrives twice. Nothing in the FPGA design can remove
> it: the pin cannot feed a PLL, and moving the sampling point does not help.
> **Way round, verified on hardware:** Ethernet at 100 Mb/s, MII: no errors on
> any content pattern, and NetTest, DHCP and DNS are clean -- `ep4cgx150DbV5Mii`
> on the DB_FPGA V5, then `ep4cgx150DbFull`, the V4 preset, which moved to MII
> the same day ([below](#item-166-v4)). `ep4cgx150DbV5Eth` keeps GMII to
> reproduce the fault.

**Found 2026-10-12**, closing [item 68](#item-68): with every fix in,
`ep4cgx150DbFull` lost 3-5 % of received frames to CRC errors (2.5 % when GMII
receive first worked here, ffa1982, March), while the Wukong's `wukongFull` --
the same RTL8211EG, MAC and receive adapter -- lost none.

**It follows the core module, not the DB board.** The EP4CGX150 and the XC7A100T
swapped onto the other's DB_FPGA, same RJ45 cable and switch port, ping flood
counted below the stack by `EthRxDiag`:

| Module + board | 98 B frames | 1442 B frames |
|----------------|-------------|---------------|
| EP4CGX150 + DB V4 | 3-5 % | 6 % |
| EP4CGX150 + DB V5 | 7.9 % | 8.4 % |
| XC7A100T + DB V5 | 1 lost in 2,162 frames overall | |

(The XC7A100T build missed timing on its TX clock crossing, which a
receive-only flood does not use; the generator now groups that clock, and
`xc7a100tDbEth` is down to -0.058 ns on a core fetch path.)

**It depends on content, not length.** 400 raw frames of each payload from the
host (`EthRxDiag`, EP4CGX150 + V5):

| Payload | Failed CRC |
|---------|------------|
| the router's DHCP offer (also with a counter changing its FCS) | 99-100 % |
| constant 0x00 or 0xFF | 8-13 % |
| one data line toggling, or one held high | 5-8 % |
| constant 0x55 | 4-5 % |
| random | 2-3 % |
| 0x00/0xFF or 0x55/0xAA alternating (all 8 lines toggle each byte) | frames VANISH: 1-5 of 400 counted at all |

The offer is byte-identical every time (the JOP client's transaction ID is
fixed), so on the V5 DHCP never bound; on the V4 it took seven tries.

**The RX capture shows the mechanism.** `rxCapture` (jop.io.Mac, a logic
analyser on the receive stream as it enters the MAC; `MacRxCaptureTest`,
`EthCapDiag`) recorded the failing frames clock by clock:

- **Duplicated bytes, every time after rising lines.** All 19 duplicated bytes
  followed a transition where 6-8 RXD lines rose and none fell (`00->ff`,
  `01->ff`, `04->ff`, `00->7f`); falling transitions never duplicated a byte.
  The offer's IP broadcast address arrived as five 0xFF bytes, an alternating
  0x00/0xFF frame with about 160 extra bytes. One capture had RX_DV fall with no
  `last` flag, which a clean two-register pipeline cannot do: flip-flops
  disagreed about a clock edge, and that is how whole frames vanish.
- **Marginal sampling on two lines.** 15 of 21 bit flips were RXD[1] or RXD[2]
  keeping their old value while changing.

**Why this module.** RX_CLK (J3:37) lands on ball B10, an ordinary I/O
(DIFFIO_T31p). Its differential partner A10 carries RXD3, and every neighbouring
ball is an RXD line. The DB_FPGA drives RXD0-7 with no series resistors (only
RXCLK has one, 20 ohms, R83). QMTECH publish no Ethernet example for this
module; their GMII example is for the EP4CE15, which also clocks RX from an
ordinary pin (M22), so the pin type alone is not the difference -- the module's
routing is.

**What cannot fix it, measured:**

- **Timing.** Met at every corner, `e_rxc` hold +0.193 ns. The ten capture
  registers sample within 0.13 ns of each other.
- **The sampling point.** Capturing on `e_rxc`'s falling edge lost as many
  frames: an extra clock edge is not a sampling-phase problem.
- **A PLL to clean the clock.** Quartus refuses one fed from B10: error 176554
  directly or through a clock-control block, and 15065 through logic -- "must be
  driven by a non-inverted input pin or another PLL, optionally through a Clock
  Control block". A Cyclone IV PLL takes only a dedicated clock pin.
- Not the wire (PHY receive error counters stay 0), not RX_DV's fan-out, not
  the drain (`dr=0`).

**MII at 100 Mb/s** (`ep4cgx150DbV5Mii`, EP4CGX150 + DB V5, link UP 100M): at most
four data lines switch, against the six that trigger the extra edge.

| Test | Result |
|------|--------|
| 400 frames each: offer, offer with counter, 00/ff, 55/aa, 0x00, 0xFF, one line, random | 0 errors, every frame received |
| ping flood, 2,004 x 98 B + 500 x 1442 B | 0 CRC errors |
| NetTest | 50/50 + 5/5 pings, UDP 22/1400 B and TCP 10/50 KB identical, `Er=0` |
| DhcpTest | BOUND on the first offer, DNS resolved, the lease answers 10/10 |

`Dr=7` in NetTest is the receive buffer overflowing during TCP bursts, recovered
by retransmission. (It held one frame; since 2026-11-10 it holds 16 KB on every
board and TCP drops nothing: [receive buffer](peripherals/networking.md#receive-buffer).)
The build needed two generator fixes, both test-first in
`GeneratedConstraintsTest`. The SDC now creates the PHY's TX clock `e_txc` and
names the Ethernet PLL only in a GMII design. An MII design also no longer
declares GMII's `e_gtxc`: the fitter had put it on J3:31, the PHY's COL pin.

**Weakened 2026-10-28 by [item 170](#item-170):** "it follows the core module,
not the DB board" rested on ping floods, under which the XC7A100T on the V5
loses 1 frame in 2,162. With toggling payloads it fails on the V5 too -- 28 of
400 random frames counted, 0 of 400 alternating -- while the Wukong passes
every pattern. The module is not the only factor.

<a id="item-166-v4"></a>

**The V4 preset moved to MII** (`ep4cgx150DbFull`, 2026-10-12), measured on the
module's own board before and after, same cable and switch port. The 1 Gb/s
build was the item-68 bitstream, whose RTL differs from the commit before the
move only in port order and generated names. At 1 Gb/s the V4 shows the same
content dependence as the V5 with a different mix: the offer fails less often,
and random payloads mostly vanish instead of failing CRC.

| 400 raw frames each | GMII 1 Gb/s: counted, failed CRC | MII 100 Mb/s |
|---------|-------------------|---------------|
| the router's DHCP offer | 400, 68.5 % | 400, 0 |
| the offer with a counter | 400, 71.5 % | 400, 0 |
| 0x00/0xFF alternating | 1 | 400, 0 |
| 0x55/0xAA alternating | 1 | 400, 0 |
| constant 0x00 | 336, 3.6 % | 400, 0 |
| constant 0xFF | 400, 5.7 % | 400, 0 |
| one data line toggling | 400, 3.0 % | 400, 0 |
| one data line high | 400, 2.5 % | 400, 0 |
| random | 35, then 23 on a repeat | 400, 0 |

Not the switch: between and after the random bursts the 1 Gb/s board went on
receiving other payloads, and at 100 Mb/s the same port delivered all 400
random frames.

| Test, link 100M | Result |
|------|--------|
| ping flood, 2,003 x 98 B + 524 x 1442 B | 0 CRC errors (1 Gb/s: 3.75 % and 4.96 %) |
| NetTest | 50/50 + 5/5 pings, UDP 22/1400 B and TCP 10/50 KB identical, `Er=0` |
| DhcpTest | BOUND on the first offer, DNS resolved, the lease answers 10/10 |
| DoAll | 68/68 (`hw_verify`) |

Timing: setup and hold met at every corner, both PHY clocks included; the one
miss is recovery, -0.243 ns at Slow 100C, on the reset synchroniser into the
VGA domain (`ResetGenerator` to `BufferCC asyncAssertSyncDeassert`), the same
path family as the V5 MII build's -0.670 ns. No pin was placed by the fitter.

**For future boards:** 22-33 ohm series resistors on RXD0-7 (and RX_DV, RX_ER)
at the PHY; RX_CLK on a clock-capable pin; ground pins between RX_CLK and the
RXD lines on the connector.

**A counterpoint, 2026-10-12: an ordinary RX_CLK pin is not enough by itself.**
The A-E115FB also clocks GMII receive from a pin no PLL can take (P5, error
176554), and at 1 Gb/s it received every frame of the same payloads clean -- 400
of each of nine, then 4,000 each of random, the offer and 0x00/0xFF, no errors,
none lost (`ae115fbDdr2Eth`). One known difference: every signal on its core
board's connectors passes a 22 ohm series pack.


<a id="item-168"></a>

### Item 168 — `xc7a100tDbEth` misses timing by 0.058 ns, on a core path

**Found 2026-10-12** building [item 166](#item-166)'s module-swap presets
(`f7e435f`). The XC7A100T + DB_FPGA V5 with GMII Ethernet reaches WNS
**-0.058 ns** at 100 MHz once the clock wizard's Ethernet output is grouped,
and the failing path is in the core, not the MAC: fetch `ir_reg` ->
`romAddrReg`, 13 logic levels. Before the group it missed by 2.591 ns, on
crossings that were never synchronous. `hw_verify` refuses a violated
bitstream, so any hardware run of this preset is a measurement, not a
verification.

The same shape as [item 73](#item-73) (`ep4cgx150DbVgaDma`, -1.011 ns): a
preset adds a peripheral, and the core's own path loses its margin.

**Measured 2026-10-27, on this violating build** (so a measurement, not a
verification): DoAll 68/68 twice (`hw_verify --allow-violated`), and
EthRxDiag shows the Ethernet clean both ways at 1000M -- 19 frames received
byte-exact with no errors, its broadcasts on the LAN. NetTest crashes at start
here, but that is [item 169](#item-169), not this miss: the same crash happens
on a timing-clean ECP5 build, and it comes from the serial-boot handshake, not
the bitstream.

**Rebuilt 2026-10-28 with item 169's fix: timing MET, WNS +0.007 ns**, 0 failing
endpoints, on the same path (fetch `ir_reg[9]` -> `romAddrReg`, 78 % routing)
with the same directives. So the 10-12 miss was placement noise around zero,
and the margin is still nil: the next rebuild can miss again. On this build
`hw_verify` ran without `--allow-violated`: **DoAll 68/68, timing=MET** -- the
preset's first verified result. Its Ethernet is NOT clean, though: see
[item 170](#item-170). The "clean both ways at 1000M" above came from 19
frames of zeros and pings, a test that cannot show item 170's failure.

**2026-12-10 (agent, items 8/168): the closure directives were ALREADY in this
flow, and the make flow now misses.** `ddr3-build` passed all six directives
inline with `CLOSURE_DIRECTIVES`' values, so every margin above was measured
WITH them; it now passes `$(CLOSURE_DIRECTIVES)` and
`check-vivado-directives.sh` holds it (7 closure flows; red with the
directives removed or one changed). 19 runs at ae69cec4, final routed reports,
all `clk_pll_i`, hold met everywhere:

| preset | make (ExtraTimingOpt) | Explore | ExtraNetDelay_high | ExtraPostPlacementOpt | AltSpreadLogic_high |
|---|---|---|---|---|---|
| xc7a100tDbSerial | +0.071 | **−0.442** | +0.029 | +0.040 | +0.207 |
| xc7a100tDbEth | **−0.313** | **−0.144** | +0.008 | +0.073 | **−0.251** |
| xc7a100tDbMii | +0.001 | +0.109 | — | +0.013 | 0.000 |

(Placer variants from the same `post_synth.dcp`.) No directive wins on every
preset. A pblock on core 0's pipeline (Eth: −0.013 / +0.096 / −0.010) only
moves the worst path to the second cone. The worst path is [item
163](#item-163)'s family A: `ir_reg` -> `selRda` -> `rdaddr`/`sp` -> bank
compare (two CARRY4) -> `rotBusy` -> freeze enable (fanout 201) ->
`romAddrReg_reg_rep_*` (the microcode ROM BRAM), 11-14 levels, 76-80 %
routing; the stack-cache RAMs in BRAM column X0, the ROM in X1. The second
cone is family B (victim choice / bank state, 5-6 CARRY4). Options, none
taken: (1) item 163 -- compute the rotation/region check a cycle earlier, the
only one covering both cones; (2) freeze the ROM by its port ENABLE rather
than the address mux (~3 LUT levels off family A, but B then sets WNS: about
+0.1-0.3 ns net, and it changes every board's Generic ROM path); (3) pblock
and (4) directive shopping, measured above, are not fixes.

<a id="item-169"></a>

### Item 169 — ~~Stray bytes in the serial-boot handshake shift the microcode stack, and the checksum send-back then overwrites the constant table~~ — CLOSED 2026-10-28: the loader's stack is balanced; the i5 boots cleanly through 10 and 20 stray bytes

**Found 2026-10-27**, checking every stack board's Ethernet: NetTest on
`xc7a100tDbEth` and on `colorlightDbI5Eth` printed `GC: generational, ` and
then the card size with bits missing, then `Uncaught exception:` without end.
Each computed character came out ANDed with a constant -- `04 00 00` for `512`
(mask 0xc4), `21 20` for `32` (mask 0x61) -- while the literal strings around it
printed correctly.

**The first diagnosis was wrong, and was pushed; kept here so it can be read
against the right one.** It said two never-executed bytes of the image decide
it: the XC7A100T's NetTest differs from the Wukong's working one only in
`NUM_INTERRUPTS` (`iconst_4` against `iconst_5` in `JVMHelp.init`), and crossed
images and bitstreams seemed to show that only that pairing failed. Every arm
was ONE run. The same "failing" i5 image then booted cleanly twice with nothing
sent to the board first. What varied was the serial line, not the image.

**The mechanism** (`asm/src/jvm.asm`; `bz`/`bnz` pop their operand -- the
download loop's `dup` before `bnz` depends on it):
- **The ready handshake loses a word per byte received.** `rdy_got_byte`
  pops the deadline, XORs the byte with 0x55, and `bz rdy_done` pops the
  result; then BOTH exits pop again (`rdy_done: pop`, and `pop` before
  `jmp rdy_send` on a non-ACK byte), from an empty stack. Each stray byte
  before the host's 0x55, and the 0x55 itself, drops SP one word below
  `stack_init` (64).
- **The checksum send-back leaks three words.** Bytes 3, 2 and 1 each compute
  `(b >> n) & 255` before the TX-ready loop and again after it; the first copy
  is never popped. Byte 0 does not, which marks the others as leftovers.
- **The ACK wait pops one word too many** (`pop` after `bnz ser_retry`, and in
  `ser_retry`).

With enough stray bytes, the three leaked checksum bytes land on the stack
RAM's constant table (RAM[32..59] in the serial build). With ten, the top byte
lands on RAM[56] -- `ldi 65535`, i2c's mask -- and every computed char is ANDed
with it: 0xc4 is the top byte of the XC7A100T image's checksum `0xc40b142d`,
0x61 of the i5 image's `0x614857ae`. The neighbouring constants go with it and
the program dies.

**Reproduced on demand on the i5** (`colorlightDbI5Eth`, the same NetTest
image every time; N non-ACK bytes sent one per 0xAA, then a normal download):

| stray bytes | result |
|---|---|
| 0, 4, 6 | clean boot, `main()` runs |
| 8, 9 | banner correct, then the exception loop |
| 10 | the original failure exactly: `GC: generational, ! -word cards` |
| 11, 12 | banner garbled differently, exception loop |

Every serial-boot board is exposed: the microcode is shared. The stray bytes in
the two original runs came from the line; both boards' console and JTAG share
one dirtyJtag Pico, but the source was not pinned down -- and once the
microcode is balanced it should not matter.

**Fixed 2026-10-28, test first.** `SerialBootStackTest` (`jop.pipeline`, so
CI's simulation-tests job runs it) boots the real SERIAL microcode in the BRAM
harness through the protocol `download.py` speaks, with stray bytes injected
one after each 0xAA as above. It requires SP never to drop below `stack_init`
from the first 0xAA to `cpux_boot`, and to be exactly `stack_init` there. It
names no ROM addresses: the labels come from `rom.mif`'s listing and
`stack_init` from the preprocessed source. Red on the old microcode, and to the
word what the mechanism predicts, `stack_init + 1 - N` at `cpux_boot`:

| case | lowest SP | SP at `cpux_boot` |
|---|---|---|
| clean download | 63 | 65 |
| 10 stray bytes | 53 | 55 |
| 2 stray, NACK, retry with 3 stray | 59 | 61 |

So even a CLEAN serial boot started Java's stack one word up, at 65, on every
serial-boot board -- harmless, but not the 64 every BRAM sim boots with -- and
each NACKed retry moved it again. The fix removes the four extra pops and the
three leaked checksum copies (19 ROM words); the test is green and CI's
simulation-test filter passes 597/597 locally. The simulation and flash
microcode are unchanged (identical preprocessed code) and the stack RAM image
is byte-identical, so no Java image needs rebuilding.

On the i5, `colorlightDbI5Eth` rebuilt with it (post-route 50.72 MHz against
40, every clock PASS), the same NetTest image (checksum `0x614857ae`):
- 10 stray bytes, the original failure: `GC: generational, 32-word cards`, and
  NetTest runs;
- 20 stray bytes: boots, and passes the ping, UDP and TCP checks of the
  network table in `docs/peripherals/networking.md` (ping 20/20 and 5/5, UDP
  22/1400 B and TCP 10/50 KB identical), with 192.168.0.123 confirmed silent
  while the i5 sat in its handshake, so no other board answered for it;
- no stray bytes: DoAll 68/68 through `hw_verify.py`.

Guard: `spinalhdl/src/test/scala/jop/pipeline/SerialBootStackTest.scala`, in
CI's simulation-tests (`jop.pipeline.*`); red on the old loader as tabled above.

**Bitstreams built before this still carry the old loader**, on every
serial-boot board, until they are rebuilt. Where the original runs' stray bytes
came from is still not pinned down; the loader no longer cares.

<a id="item-170"></a>

### Item 170 — The XC7A100T on the DB_FPGA V5 loses received frames at 1 Gb/s when the data toggles, and each loss blacks the receiver out

**Found 2026-10-28**, rerunning NetTest on `xc7a100tDbEth` once item 169 was
fixed. The board boots and answers ping and UDP, but TCP echo of random data
stops partway -- 41,904 of 51,200 bytes back, the prefix correct -- and the MAC
counts receive errors (`Er=3`). The Wukong passed the same `net_check` at
1 Gb/s on 2026-10-27, TCP 50 KB in 1.7 s.

**Below the stack** (`EthRxDiag` counting what the MAC accepts; 400 UDP
broadcasts of each payload from the host at 200 frames/s, payloads of
1400-1406 bytes; the host and switch are common to all three columns):

| payload | XC7A100T + V5, 10-28 build | same, 10-12 build | Wukong, `wukongFull` |
|---|---|---|---|
| constant 0x00, 0xFF, 0x55 | 400, 400, 400 | 400, 400, 402 | all 400 |
| alternating 0x00/0xFF | **0** (1 CRC error) | **0** (1) | 401 |
| alternating 0x55/0xAA | **0** (1) | **1** (0) | 400 |
| random | **28** (1) | **14** (1) | 400 |
| incrementing | 346 (0) | 400 (0) | 405 |

Frames counted; CRC errors in brackets; no drops in any run. The Wukong's
extras are other broadcasts on the LAN landing in a window.

**One bad frame blacks the receiver out.** A fresh boot sending random data
FIRST counted 32 of 200 random frames, then 0 of 200 incrementing -- a payload
that had passed 346 of 400 in the run above -- and 1 of 200 alternating. One
CRC error per window, and the frames after it vanish uncounted, for the rest of
the window. TCP shows the same: about 30 random segments get through, the
board's last echo leaves 2.8 s in, and the host's next segment is sent nine
times over 72 s (exponential backoff) before one is acknowledged, 17 s later.
The board never retransmits because nothing of its own is unacknowledged; it
simply hears nothing. This is item 166's signature -- frames that vanish,
RX_DV falling with no `last` -- on the other module.

**What it corrects.** Item 168's "clean both ways at 1000M" came from 19 frames
of zeros and pings; item 166's "it follows the core module, not the DB board"
from ping floods. Neither payload toggles enough to show this, and pings pass
here too (20/20 and 5/5).

**Candidates, not separated:**
- RX_CLK reaches this module on L5, which is not clock-capable: the generator
  sets `CLOCK_DEDICATED_ROUTE FALSE` (general routing) and false-paths the RX
  inputs, so the capture is never timed. The Wukong's RX_CLK is on P4, which
  is clock-capable, and has a dedicated route.
- The DB_FPGA drives RXD0-7 with no series resistors (item 166).

The capture phase does not look like the main lever. Two builds placed apart
differ only on the incrementing payload; the toggling ones fail on both. Item
166 found that sampling on the other clock edge lost as many frames.

**MII at 100 Mb/s works here (2026-10-28, `xc7a100tDbMii`).** It was
test-first: GeneratedConstraintsTest's new MII case failed until XdcGenerator
learnt MII, which it never had. An MII design on a Xilinx board got neither
PHY clock. Both clocks reach ordinary balls on this core board: RX_CLK is L5
and TX_CLK is D1 (`IO_L23N_T3_35`), neither clock-capable by Vivado's pin
data. Each is created at 8 ns and allowed a general route. Timing met,
+0.013 ns (-0.278 after placement, recovered in routing), with both PHY clocks
timed: `e_rxc` +1.061 ns, `e_txc` +1.493 ns.
- EthRxDiag, the table above at 100 Mb/s: every payload received (400 or more
  counted; the rest are other broadcasts), 0 CRC errors, 0 drops.
- NetTest: ping 20/20 and 5/5; UDP 22/1400 B and TCP 10/50 KB identical (50 KB
  in 6.8 s); `Er=0`. `Dr=6-9` is the receive buffer overflowing in TCP bursts,
  recovered by retransmission, as on the EP4CGX150.
- DoAll 68/68 through `hw_verify`, timing MET.

**A test trap, and what it changes above.** Every JOP image transmits from
02:00:00:00:00:01: NetTest's periodic gratuitous ARP, EthRxDiag's keepalive.
So a second JOP board on the LAN pulls that MAC to its own switch port, and
unicast frames for the board under test go there instead. The first MII
NetTest run, with EthRxDiag still running on the Wukong from the control,
received almost nothing (`Er=0 Dr=0`). Broadcasts reach every port, so the
EthRxDiag tables are unaffected, but the 1 Gb/s NetTest runs above were taken
before this was checked. Rerun with no frame from that MAC for 12 s before
boot, 1 Gb/s still fails, differently: ping, UDP and TCP 10 KB pass, and the
50 KB echo came back CHANGED -- 48,716 of 51,200 bytes, not a prefix of what
was sent, `Er=1`. The stack verifies TCP checksums on receive (`TCP.java:130`),
so how changed data reached the echo is not known. The earlier pre-check --
ping .123 while the board sits in its handshake -- cannot catch any of this:
with a cached ARP entry those pings go unicast to whichever port last carried
the MAC.

**Next:**
1. Bound a frame in the MAC's receive path, by a maximum length or by RX_DV
   falling, so that one glitch costs one frame rather than seconds of traffic.
   That helps every board.
2. The changed 50 KB echo at 1 Gb/s: a frame that passed both the CRC and the
   TCP checksum, or the stack's own retransmission. Unexplained.

The 1 Gb/s cause on the V5 is still unseparated; with MII working there it
matters only if 1 Gb/s on this board does.

The probe for this is scratchpad tooling, not in the tree: `rx_patterns.py`
(the sender and S-line attribution) driving `EthRxDiag`.

<a id="item-171"></a>

### Item 171 — ~~NetTest's TCP echo never serves again after a connection that does not close cleanly~~ — CLOSED 2026-10-31: every pool slot serves a client, aborted connections are released, and silent ones are dropped after 30 s

**Found 2026-10-28** on the XC7A100T ([item 170](#item-170)). After one stalled
50 KB transfer, every later TCP check on that boot failed: the next
connection's 10 KB came back as 0 bytes, and the one after was refused.

**Why** (`java/apps/Small/src/test/NetTest.java:137-178`). The echo keeps ONE
client slot, `tcpClient`. It is cleared only when the connection reaches
CLOSE_WAIT with everything echoed, or reaches CLOSED. A connection the peer
abandons mid-transfer is never cleared. A new listener is opened when a client
is taken, so the next connection completes its handshake but is never promoted
to the slot, and nobody reads it (0 bytes back). Once that listener is used up
there is no listener at all, so the third connection is refused.

**Why it matters.** One lost frame on any board turns every later TCP check of
that boot into a failure, which misreports the network: item 170's link fault
looked like a TCP fault until the board was rebooted between checks. Fix:
abort and free a client that makes no progress for some seconds, or let a new
connection displace a dead one. The JOP TCP stack itself is not implicated by
this capture. It could not receive.

**Fixed 2026-10-31, test first on `jop-xc7a100t-1` (`xc7a100tDbMii`).** Two
more causes turned up beside the one above. A connection the stack aborts (an
RST, or retransmits exhausted) goes CLOSED but stays allocated until the
application calls `close()` on it, and NetTest dropped its reference without
that call, so every RST leaked one of the pool's four slots. And a client that
sends nothing, with nothing unacknowledged, is never timed out by the stack.

`fpga/scripts/net_echo_check.py <host>` checks each case and ends every check
with a fresh 10 KB echo. Red on the old NetTest: `idle` (a second client next
to a silent one) got 0 bytes back, and `reset` was refused on the 4th
connection, for good. NetTest v4 serves a client in every pool slot, closes
the connections the stack aborted, and aborts a client silent for 30 s
(`TCP_IDLE_MS`). Green: `echo`, `reset` (5 and 20 RSTs), `idle`, and `dead`
(all 4 slots held by silent clients, echo again after 40 s). `dead` is red on
a control build with the timeout disabled, so the timeout is what frees them.

**DhcpTest and `java.net`, 2026-10-31.** DhcpTest had NetTest's old echo
loop, and was red the same way (`idle` 0 bytes, `reset` refused at the 4th
connection). Its echo is now written on `ServerSocket`/`Socket` -- their only
hardware user -- with the same three fixes, and passes all five checks.
`ServerSocket.accept()` gave up on its port for good when a re-listen found
the pool full, and leaked a listener aborted mid-handshake; it now releases
that listener and retries the listen on every call. `dead` is red on a control
build with the old `accept()`, so that retry is what keeps the port served.
`Socket` gained `isPeerClosed()`, `idleTime()` and `abort()`, and its doc says
to `close()` a socket even after `isClosed()`. The aborted-listener path is not
exercised: a host cannot send an RST mid-handshake without raw sockets.

**HttpServer, 2026-10-31**, on `jop-ep4cgx150-1` (`ep4cgx150DbFull`, rebuilt:
its bitstream predated item 169). It serves one client at a time and dropped an
aborted connection without `close()`. Red on the old server: `http-reset` was
refused at the 5th connection and for good after it, and `http-idle` (a GET
behind a silent client) timed out, the server refusing every connection after
it. It now closes aborted connections, drops a client silent for 30 s, and
replaces a listener aborted mid-handshake; and it takes a DHCP lease like
NetTest, with no static fallback. Green: `http`, `http-reset` (20 RSTs),
`http-idle`, all by name (`jop-ep4cgx150-1.lan`).

Guard: `fpga/scripts/net_echo_check.py` (hardware, not CI).

<a id="item-172"></a>

### Item 172 — ~~Parts.scala named every Artix-7 at speed grade -1, and three of the four Vivado boards build -2~~ — CLOSED 2026-10-28: a part lists its grades and defaults to the slowest; each board sets its own

**Found 2026-10-28** with item 168's rebuild. The build summary said
`FPGA: XC7A100T-1FGG676C` while Vivado built and timed for `xc7a100tfgg676-2`.
Parts.scala held one fixed ordering code per device, so the single XC7A100T,
-1, served both the Wukong and the QMTECH core board, whose board docs say -2.
Each Vivado flow carried its own `PART` constant, and three of the four
boards disagreed with their Board: the Wukong, the QMTECH XC7A100T core and
the Alchitry Au V2. All three flows build -2. Only the i9+ matched (-1). A
timing pass at -2 says nothing about a -1 chip.

**The fix.** `FpgaDevice` is now a die, a package, the
grades the vendor sells it in, and one grade. The grade defaults to the
slowest commercial one: -1 on Artix-7, -6 on ECP5, 8 on the Cyclones. Timing
closed there holds on every faster grade of the die. `name` (the ordering
code, Quartus's DEVICE) and `vivadoPart` are derived from those fields. A Board
sets its chip's grade with `withGrade`, and a grade the die is not sold in
fails at elaboration. The boards:
- the Wukong and the QMTECH XC7A100T core: -2, from their board docs;
- the Alchitry Au V2: -2, from its flows and the two docs with build results.
  It has no board doc, and the chip marking is unread;
- the i9+: keeps -1, since its grade is unknown under the heat sinks.

Every Altera and Lattice name is byte-identical to before. The EP4CGX150 and
EP4CE115 boards get I7 by override.

**Not done: a single source for the part.** The Vivado Makefiles keep their
`PART` constants. The bring-up designs need a part where no build summary
exists: the UART echo, loopback and TX generator, the DDR3 and SDRAM
exercisers, the flash programmer, and the i9+'s clock IP. The guard holds
every constant to its board instead.

Guard: `spinalhdl/src/test/scala/jop/config/FpgaPartTest.scala` -- every
fpga/*/Makefile that sets PART is mapped to its board and must match it, every
board's ordering code exactly, the slowest default and the refused grade. Red
before the fix on the four mismatched flows.

<a id="item-173"></a>

### Item 173 — ~~Generic JOP, hardware support and one lab's setup are not separated~~ — CLOSED 2026-11-03: the setup is `setup/`, and the hardware an sbt project of its own that does not depend on JOP

**Raised 2026-10-28** by the user, planning per-board MAC addresses for more
i9+ modules on Atari-800-derived base boards. Three layers:

- **Generic**: basic JOP for every board and environment -- the core,
  microcode, runtime, net stack, tools, generators and flows.
- **Hardware support**: boards, modules and parts that anyone with the same
  hardware can use -- `Parts.scala`, board designs, assemblies, presets, the
  per-board Makefiles and board docs.
- **A setup**: one lab's physical units -- which module sits on which base
  board, what is fitted and working on each, its probe and console serials,
  its network identity, and the host's toolchain locations.

**Where setup facts sit today** (2026-10-28):
- `Board.scala`: 25 probe, console and loader-cable fields on board DESIGNS.
  A second physical copy of a PCB therefore becomes a copied board
  (`ColorlightAtari800BaseV1Unit2`) and a copied assembly.
- `fpga/scripts/jtag_probe_map` (18 entries) and `usb_serial_map` (14): this
  lab's serial numbers inside generic tools.
- Flow defaults: host paths under `/opt` -- JDK 8 and 17, Quartus 18.1 and
  25.1, Vivado 2025.2.
- `NetConfig`: one MAC and one IP for every board ([item 174](#item-174)).

**Meanwhile:** no new setup facts go into the generic or hardware layers.
Board instances (item 174) are the first piece of the setup layer, and start
outside `Board.scala`.

**Agreed order (2026-10-28):** untangle inside this repo first -- the three
layers as packages or sbt subprojects, with a guard that dependencies point
only downward. Separate repos may follow: the user wants the layers usable
on their own, so that JOP is easier to get running on new hardware (getting
the original JOP running took years). If so, the setup layer would move first,
to its own private repo, since this repo is public. A generic/hardware split
would come only when they stop changing together.

**Board designs cleaned 2026-10-31:** every unit's probe, console and loader
moved off `Board.scala` into `jop.setup.Instances`, and `Board` lost the four
fields. Eight units: `jop-i9plus-1`, `jop-i5-1`, `jop-ep4cgx150-1`,
`jop-xc7a100t-1`, `jop-wukong-1` and `jop-ae115fb-1` are on the LAN, with
MACs `02:4a:4f:50:00:01`..`06` and their names as hostnames; `jop-au-1` and
`jop-cyc5000-1` have no network connection, so no MAC. A unit has one MAC
per Ethernet port in use and its image carries port 0's: the Colorlight
modules have a second PHY that JOP may drive later (user). Colorlight's i5/i9 ext board is NOT a unit: no module is fitted
(the only i5 is jop-i5-1's, and that base board may take a second i9+), so
the `colorlightI5*` presets reach nothing until one is. A unit
may be built as several assemblies -- the EP4CGX150 with either daughter
board, the Wukong with or without its J11 adapter. Test first: `InstanceTest`
holds every preset's descriptor (probe, console, loader, tool) to what it said
before the move, green on both sides, and failed first on `Board` still
declaring the fields, on unit-less Ethernet presets, and on a unit spanning
two assemblies. `check-probe-selection.sh` now reads only the instances and
fails if `Board.scala` declares a unit fact again (proved red four ways).
`UnitAccess` and `NetIdentity` moved to `config/UnitFacts.scala`, which
`Const.java` now depends on (red first in `check-generated-deps.sh`; Board.scala,
their old home, never was a prerequisite). Found on the way: the descriptor
cannot describe a two-system preset (`wukongDualIndependent`, `wukongDualSmp`
die on `CORES=`), so hw_verify has never run them. Only the MAX1000 and the
generic EP4CE6 have no unit; neither has Ethernet.

**Form decided 2026-11-01 (user): TOML files in `setup/`** at the
repository root (`JOP_SETUP` names another directory), read only through
`fpga/scripts/jop_setup.py`: Python imports it, bash and Make run it. Chosen
over a Scala package because Make, bash, Python and Scala all need these
facts, a lookup must not start sbt, and the directory can move to a private
repository as it is.

**Step 1 done 2026-11-01: probes and consoles.** `setup/probes.toml` (11
probes, with the expected IDCODEs folded in) and `setup/consoles.toml` (14
consoles) replace the heredoc tables in `jtag_probe_map` and `usb_serial_map`,
and take the lab history out of their comments. The reader refuses what bash
would misread without a sound: a `|` inside a field, an unknown key (a
misspelt `idcode` would drop a board's chain check), an unknown probe kind,
and an IDCODE that is not eight hex digits. `test_jop_setup.py` (16 tests) was
written first and red against a reader that only joined fields. Every
registry answer that does not touch a chain -- `--boards`, both listings,
`--serial`/`--cable`/`--busdev` for 12 aliases, `--tty`/`--by-id` for 15 --
was identical before and after; only the usage text changed. `--assert-device`
read the EP4CGX150 (Quartus) and the XC7A100T (openFPGALoader) through the new
table. Guard: `check-setup-layer.sh` fails on any setup serial outside
`setup/` and the records. It was red first on the two tools and on two board
Makefiles (a hardcoded by-id fallback in `colorlight-i5`, a serial in a
`cyc5000-sdram` comment). `check-probe-selection.sh` now reads the registry
through the setup; re-proved red two ways.

**Step 2 done 2026-11-01: the units.** The eight units are
`setup/units.toml`; `jop.setup.Instances` keeps only the lookups, over what
`UnitsFile` reads (tomlj 1.1.1, the one new dependency). Assemblies are named
by `SystemAssembly.name`, found by reflection (`SystemAssembly.all`) so that a
new design cannot be left out. Both readers refuse an unknown key (a misspelt
`loader-cable` would make a unit a quartus unit, the CYC5000 class), a wrong
type and a MAC two units share. Scala also refuses an assembly or part the
designs lack, and Python a probe or console the registries lack.
`UnitsFileTest` (12 tests) was written first: red because it did not compile,
then red on tomlj's `containsStrings`, which TOML 1.0 deprecates. Its last
test holds Scala's reading of the lab's units to `jop_setup.py table units`.
`InstanceTest` held every preset's descriptor, MAC and hostname unchanged
(43/43 with the Colorlight suites). `java/Makefile` makes `Const.java` depend
on `units.toml`: red first in `check-generated-deps.sh`.
`check-setup-layer.sh` now also fails on a unit DEFINED outside `setup/` -- its
name as a whole string literal outside the tests, or one of its MACs. It was
red first on the eight names in `Instances.scala`, and on a MAC pasted into a
Makefile. `check-probe-selection.sh` reads the units through `jop_setup.py`;
re-proved red three ways. Found on the way: the i5 Ethernet bring-up frame
(`make_frame.py`, 2026-10-26) sent from `...:00:05`, picked before units had
MACs and since issued to `jop-wukong-1`. Its MAC is now an argument, taken
from `jop-i5-1` (...02), and the sim's frame check reads `frame.hex` instead
of hardcoding the bytes; its 18 checks pass, and the frame check fails
against the old frame.

**Step 3 done 2026-11-01: the flows.** No board Makefile says how its board
is reached. `fpga/unit.mk` (included by `quartus.mk`, `vivado.mk` and
`console.mk`) asks the descriptor -- hw_verify's own selection -- for the unit
the preset in `CFG` is built for, or the one `INSTANCE=` names. The answer is
cached per config in `build/<config>/unit.desc` and remade when `units.toml`
or the config sources change: one sbt start, then a sed. The user chose this
over Makefiles declaring their assemblies for a sbt-free lookup. An
exerciser's descriptor comes from its design object (`GEN_MAIN=...Build` ->
`...Design`). `make unit-info` shows the answer. Thirteen board Makefiles lost
`BOARD_ALIAS`/`CONSOLE_ALIAS`. Five files that handed the registry tools a
literal alias now take it from the unit, or as an argument. One was
`alchitry-au-ddr3-test`, which also fell back to a hardcoded by-id path.

A unit may route consoles by UART part (`consoles` in `units.toml`, the
user's choice). The Wukong's CH340N is its default; its Pico 2 W's CDCs carry
PICO_UART0/J11_UART and PICO_UART1. The descriptor picks per system, and no
longer dies on a two-system preset: `SYSTEMS=` and `CONSOLE_ALIAS_<system>`.
The Wukong's dual targets take `SYSTEM=ddr3`/`sdr` instead of naming the
CDCs. Red first, against the old descriptor: `wukongDdr3 uart=PICO_UART0` got
the CH340's alias, and `wukongDualIndependent` died in `.system`.

Every board directory resolves the probe and console it did before, for its
default `CFG` and the alternates tried (DbV5Eth, DbFull, xc7a100tDbMii, the
Colorlight Eth presets). Three differences, all intended:
- `max1000` now has none. It has no unit; before, it named a `max1000` probe
  alias that does not exist.
- The Colorlight ext board has none, since no module is fitted.
- `wukongDualIndependent` without `SYSTEM` gets its first system's Pico CDC,
  not the CH340, which carries nothing in a dual build.

On hardware, through the new flow and without rebuilding (`make -o`): the
EP4CGX150 (Quartus; `assert-device` read 028040DD through the unit's probe)
and the XC7A100T (Vivado, dirtyJtag busdev 1:5) each programmed and printed
`Hello World!` through the unit's console. The Wukong's dual halves resolved
to the Pico's if03 (ddr3) and if01 (sdr).

`check-setup-layer.sh` now also fails on a board Makefile that sets the
aliases, or on a literal alias handed to a registry tool. It was red first on
13 Makefiles, the Wukong's `CONSOLE_DUAL_*` pair, `console.mk`'s INSTANCE
override and six literal aliases. A `SERIAL_PORT` given on the command line
skips the unit lookup, so `check-console-baud.sh` starts no sbt. `make
check-build` with no cached descriptors takes 11 s.

**Step 4 done 2026-11-01: the host's tools.** `setup/host.toml` maps each
tool and version to its directory: Quartus 25.1 and 18.1, Questa 25.1,
Vivado 2025.2, JDK 8 and 17. The flows name the version they need --
`QUARTUS_VERSION ?= 25.1` in `quartus.mk`, `18.1` for the A-E115FB,
`VIVADO_VERSION ?= 2025.2` -- and `host.mk` (repository root) supplies the
directory. It reads a cache in `build/setup/`, remade when `host.toml`
changes, and defines `$(call host_tool,<tool>,<version>,<VARIABLE>)` as each
variable's default. An environment or command-line setting still wins; CI
sets `TARGET_JDK_HOME` that way. Scripts ask `jop_setup.py host <tool>
<version>`. With neither a setting nor an entry, the first use stops make with
`this host has no quartus 25.1: add it to .../host.toml ..., or set
QUARTUS_DIR`; `TARGET_JAVAC` became deferred, so `make clean` does not need a
JDK.

26 lines in 23 files lost their `/opt` paths: 9 Java Makefiles, the Quartus
and Vivado fragments and boards, both verification flows, `hw_verify`,
`jtag_probe_map`, `run_bench`, two `util_sweep.sh` and `run_vivado.sh`.
`test_jop_setup.py` (35 tests) gained 7 host tests, written first. Verified:
- `make check-build` passes. Its first run also caught `MAKEFILE_LIST` now
  ending in the cache, which pointed `quartus.mk`'s later includes into
  `build/setup/`.
- A full Java build compiled with the host's javac 8. `Const.java` was
  regenerated (units.toml had changed) with the same MAC and hostname.
- `assert-device` scanned with 18.1's `quartus_pgm`.
- The EP4CGX150 programmed through 25.1's and printed `Hello World!`.
- `make -n` names the host's Vivado.

`check-setup-layer.sh` now also fails on a `host.toml` directory anywhere
outside `setup/` (red first on all 26 lines). It also fails on `jop.setup`
read outside an entry point: red with `jop.setup.Instances.all` planted in
`object Board`.

**The hardware layer, agreed 2026-11-02 (user).** Boards and modules must be
usable by any SpinalHDL project, not only by JOP. That splits the "hardware
support" layer above in two:
- **Hardware**: FPGA devices, other parts, boards, composite boards and the
  board docs. It depends only on SpinalHDL.
- **JOP's support for that hardware**: the presets, the clocks JOP asks for,
  `DeviceInstance` (JOP's I/O devices), the `fpga/` Makefiles, and the JOP
  settings still on `Board` (`useStackCache`, `entityTag`/`entitySuffix`). It
  depends on the hardware layer and on generic JOP.

The model (user):
- A **Board depends on its FPGA**, never the reverse. The types already point
  that way: `Board.fpga` is an `FpgaDevice`, and `Parts.scala` knows no board.
- An **FPGA module is a Board** with an FPGA and other components on it; it
  needs no type of its own.
- **Boards contain boards.** A board's design declares the connector; a
  composite board says which board sits in which connector, and composites
  nest. `SystemAssembly` (a list of boards and a connector-mating map) is the
  flat form, and is where [item 105](#item-105)'s `boards.head` lives.
- **Clocks.** A board offers its clocks: every oscillator, with its frequency
  and the pin it reaches. Some boards have several. A design's PLL definition
  picks one as its reference and states the outputs it wants. Each FPGA
  family supplies the mechanism that builds that PLL, reused by every design.
  Families may share one: altpll serves Cyclone IV GX, Cyclone IV E and
  MAX 10.

Today: every board declares exactly one `CLOCK_*` device, and
`Board.clockFreq` takes the first, defaulting to 50 MHz when there is none.
The PLL hangs off the board: `pllType` names one of 8 `PllType`s, and
`hasEthPll` adds a second PLL (`EthPll`, `pll_125.v`) on two boards. The
family mechanism exists for one family: `PllVendor.generate(spec)`,
implemented only for ECP5 (`LatticeEcpPll`, through ecppll), builds the i5's
PLL from a `PllSpec`. But that spec sits on the board's `PllType`, with its
input a literal 25 and its outputs JOP's. The EP4CGX150's PLL comes from a
separate generator (`DramPllGen`) that hardcodes the board's 50 MHz; the
others wrap IP made outside the generators. These PLLs are the only code in
`Board.scala` that depends on JOP: the blackbox imports, and the i5's
Ethernet frequency read from `jop.io.Rgmii100`.

**Found 2026-11-02: the A-E115FB declares `CLOCK_50MHz` on AB11, which is a
25 MHz clock.** Its board doc lists CLK25M on AB11 and CLK100M on A11, and
both PLLs fed from AB11 -- the DDR2 PHY's and `pll_125.v` -- are built for a
40000 ps input. It is latent: on this board the DDR2 PHY's own SDC times
`clk_in` (the timing report shows 40 ns), and `TimingConstraints` leaves that
clock to the PHY. The wrong number does set SpinalHDL's default clock-domain
frequency (`JopSpinalConfig`); whether anything in that build reads it is not
checked. A PLL builder fed from the board's clocks would build from it. The
board doc also calls the DDR2 reference a 27 MHz oscillator, which the IP
contradicts. The EP4CGX150's and the CYC5000's hand-made PLLs match the
clocks their boards declare. Fixed in step 5, without changing a bitstream.

**Order agreed 2026-11-02 (user):** first, each board declares all its
clocks by name, with a test holding every hand-made PLL's input to the clock
declared on its pin; then the PLL definitions move into the designs, one FPGA
family at a time, ECP5 first since its builder exists.

**Step 5 done 2026-11-02: a board offers its clocks, a design picks one.**
`Board.clocks` declares every clock a board has, each a `BoardClock` with a
name, frequency and pin. The ten `CLOCK_<n>MHz` devices became declared
clocks, named as the board doc names them (the A-E115FB's CLK25M and CLK100M)
or `CLK<MHz>M`. A design takes one in: `BoardDesign.inputClock` is the clock
the design names (`clockName`) or the assembly's only one, and is refused on
an assembly with several when the design names none. It replaces
`Board.clockFreq`, which took a board's first clock or 50 MHz, and the old
`PinResolver.clockFpgaPin`, which took the first clock of ANY board in the
assembly while the frequency came from the FPGA board's -- two lookups that
agreed only because no other board declared a clock. The generators,
`JopSpinalConfig` and `JopTop` read the design's input clock.

`BoardClockTest` (12 tests) was written first. It maps every file that states
a PLL's input -- altpll files, the DDR2 MegaWizard variation, the clk_wiz
scripts, the i9+ Makefile's `-in_freq` -- to the board clock that feeds it,
and was red on exactly the A-E115FB's two. It refuses a PLL input anywhere in
the tree that no row covers (proved red by dropping the i9+ row). It pins two
files no row can check. The MAX1000's `max1000_pll.v` is a fit-check stub
that passes its 12 MHz input straight through, while `max1000Sdram` assumes
80 MHz: an image built today would run its UART and timers 6.7x slow. And
`fpga/ip/ep4ce6_pll.vhd`, which `PllType.AlteraEp4ce6` names, has never been
committed, so the generic EP4CE6 cannot be built. Neither board is a unit
here; the Altera PLL builder is what fixes both. The A-E115FB declares
CLK25M and CLK100M; its presets and the DDR2 exerciser name CLK25M, and the
exerciser's `clkMhz` now comes from that clock instead of a literal 25.

Nothing built changes. The generated constraints of all 45 presets and the 7
exerciser designs are identical before and after. The one difference was in
an XDC the comparison made the Xilinx generator write for the A-E115FB
designs (sys_clk 20 -> 40 ns) -- no flow writes one, since the A-E115FB is a
Quartus board -- and the generators now refuse another vendor's part
(GeneratedConstraintsTest, red first on exactly that XDC). That refusal also
caught `ConnectorResolutionTest` reading the Altera preset `ep4cgx150DbFull`'s
pins through the XDC generator; it reads the Quartus assignments now.
The Verilog of `ep4cgx150Serial`, `wukongDdr3`, `colorlightI5Sdram`,
`ae115fbDdr2` and `ae115fbDdr2Eth` is byte-identical, so the wrong 50 MHz
never reached a bitstream. The A-E115FB board doc's "27 MHz DDR2 reference",
written before bring-up, now says what the IP says.

**Step 6 done 2026-11-02: the first family, ECP5 -- a design defines its
PLL, the family builds it.** A `PllDefinition` -- the board clock it takes,
by name, what it must produce, and the names of its IP module and netlist
instance -- belongs to a design's system (`JopSystem.pll`). `FpgaFamily.pll`
supplies the builder: `PllVendor` GENERATES the IP with the vendor's tool and
INSTANTIATES it. It moved from `jop.generate` to beside the families, since
nothing in it is JOP's, and gained `instantiate`; ECP5's `LatticeEcpPll` is
the first. The i5's PLL left its board (`PllType.LatticeEcp5I5`, the `I5Pll`
blackbox): the four i5 presets share `JopConfig.colorlightI5Pll` -- CLK25M
in; 40 MHz system, 40 MHz SDRAM at 315 deg, 50 MHz RGMII TX -- and
`Board.scala` no longer reads JOP's RGMII code. A system built for another
frequency than its PLL's system output is refused (a detuned UART reads as a
dead board), and so is a PLL on another clock than the design takes in: one
clock input today. `PllGenMain` generates from the design's definition and
refuses a `--module` the design does not instantiate. The exercisers define
their PLL from their `clkMhz` where the family has a builder
(`Pll.forDesign`): on the i5 the SD exerciser builds its own one-output
`pll_sys_40mhz` instead of borrowing JOP's three-output one.

`PllDefinitionTest` (6 tests) was written first and did not compile against
the old code: no `JopSystem.pll`, no family builder, no `PllDefinition`.
`PllVendorTest` now elaborates the builder's instance and holds its ports to
the module ecppll writes. The generated `pll_jop_i5.v` is byte-identical. The
four i5 presets' Verilog is identical except SpinalHDL's names that embed
`JopTop.scala` line numbers (`when_JopTop_l296` -> `l300`; four lines were
added there). The SD exerciser's netlists on the EP4CGX150 and the Wukong are
byte-identical.

Built through the board's own flow (`make -C fpga/colorlight-db-i5`, whose
`PllGenMain` call now reads the design's definition): post-route 41.61 MHz,
PASS at 40. A control routed from the Verilog captured BEFORE the change, with
the same tools, LPF and seed, gives exactly 41.61 MHz too, so the step moved
nothing. On `jop-i5-1` it programmed through the unit's probe (`assert-device`
read 41111043) and ran HelloWorld: download checksum OK at 1 Mbaud, 284 lines
in 25 s; the board is parked in its handshake.

**The 9 MHz below `colorlightDbI5Eth` (50.72 MHz on 2026-10-28) is not a
regression, settled 2026-11-02.** A control build at that day's commit
(107305c) routes this preset at exactly 41.61 MHz, and its Verilog is today's
once line-number names are normalised; the 10-28 Ethernet netlist and today's
route identically, seed for seed. Over seeds 1-8 Ethernet gives 48.30-53.15 MHz
and this preset 41.61-46.89 (seed 1 is its worst), so about 6.6 MHz is the
netlist and the rest the seed. The netlist part is synthesis. The fetch stages'
RTL is identical in both, but yosys maps the bytecode RAM -> microcode ROM
address cone (the critical path) in 13 LUT levels here and 10 there. yosys
0.52's ECP5 `DP16KD` model carries no timing, so ABC9 takes the RAM's outputs
as arriving with the clock (nextpnr: 5.8 ns later) and lets its area recovery
deepen that cone up to the slowest path it does see: here memory controller ->
UART RX FIFO pop (14 levels, 6591 ps), with Ethernet a shallower one (5800 ps).
Giving `DP16KD` a clock-to-out confirms it (a `cells_sim.v` copy with
`(posedge CLKx => (DOxN : DIxN)) = <ps>` arcs, read before `synth_ecp5 -run
coarse:`): 46.68-49.52 MHz at 5300 ps, the physical value (ABC then deepens
the flop paths instead), and 48.98-54.02 MHz at 2500 ps, scaled to ABC's wire
model, for 136 more LUTs. Both i5 flows do this since [item 175](#item-175),
which put this preset at 48.98 MHz. It may also be why item 129's comparator
in the memory controller's IDLE chain cost the i5 7 MHz on a path through
the fetch stage (unverified).

**Step 7, Altera's ALTPLL (2026-11-02).** 7a: Cyclone IV GX, Cyclone IV E
and MAX 10 build the PLLs their designs define (`AlteraAltpll`, d2b1538). The
builder writes a module instantiating `altpll` with each output's reduced
ratio and phase and the input period, and Quartus picks the counters when it
compiles. Everything else is the parameter set of the hand-written
`pll_125.v`: a one-output 125 MHz spec reproduces every parameter of both
copies. An output may state its phase as a delay (`phasePs`); the
EP4CGX150's -3000 ps is one. ecppll refuses a delay rather than round it.
7b: the MAX1000 and the generic EP4CE6 define their PLLs, 80 MHz and the
SDRAM's copy at -3000 ps. The Verilog generator writes them beside the RTL
(`DesignPlls`), the projects read them, and the SDC names their outputs by
role through the builder. The MAX1000's pass-through stub and
`SmallFpgaPll.scala` are gone. The EP4CE6 is a Cyclone IV E part now; it was
filed under Cyclone IV GX, so its project named a family the device is not
in. Every other Altera preset's project and SDC is byte-identical. Quartus
implements both PLLs, x20/3 from 12 MHz and x8/5 from 50, with the SDRAM
output at -3125 ps, the nearest step to -3000 (warning 15559 says so). Then
both fits stop on logic: the MAX1000 at 8,970 combinational nodes against
8,064 ([item 84](#item-84)), the EP4CE6 at 7,138 against 6,272. Neither board
is a unit here, so a fit is all either can be held to.

7c: the EP4CGX150's designs define their PLL (`JopConfig.ep4cgx150Pll`): the
system clock, on SDR the SDRAM's copy at -3000 ps, and 25 MHz where a VGA
device needs it. Those are the outputs `DramPllGen`'s template gave every
design, less the ones a design does not use (its 50 MHz c0, and c3 without
VGA). A preset derived at another clock takes its PLL along
(`JopSystem.atClock`); copying `clkFreq` alone is refused. The six exercisers
on the board declare theirs: the SD, UART and flash ones a system-only
`pll_sys_80mhz` (`Pll.systemOnly`, which `Pll.forDesign` builds too), the
SDRAM exerciser the presets' shape at 100 MHz. `DramPllGen`, its template,
`DramPll` and `PllType.AlteraDramPll` are gone, and with them the SDC's fixed
c1/c2/c3 numbering: outputs are named by role through the builder. Dumped
before and after, the 19 Altera presets' projects and SDCs differ only by the
PLL file, the renamed outputs (same roles in the same groups) and a comment.
Quartus builds `ep4cgx150DbFull` with the identical PLL -- VCO 400 MHz, M 8,
N 1, the same counters, the system clock compensated, the SDRAM output at
-3125 ps -- and every timing slack equals the previous day's build to the
picosecond (+0.720 ns system setup at 100 C, +29.991 VGA). `ep4cgx150Smp 4 60`
takes x6/5, its SDRAM output at -2917 ps (the nearest step to -3000 at that
VCO), and meets timing (+0.775 ns). On `jop-ep4cgx150-1`, `ep4cgx150DbFull`
passes DoAll 68/68; the board is parked in its handshake.

7d: a GMII design defines its 125 MHz transmit-clock PLL
(`JopConfig.gmii125Pll`), a second PLL beside its system one: 125 MHz cannot
share an 80 MHz VCO from 50 (that needs 2000 MHz; Cyclone IV stops at 1300).
A system's PLLs are `JopSystem.plls`. A role comes from one output across
them, and `Pll.build` merges them by role. `ep4cgx150DbV5Eth` defines both;
`ae115fbDdr2Eth` only the 125 MHz one, since its DDR2 PHY makes the system
clock; MII designs none. `EthPll`, `Board.hasEthPll`, `Board.ethIpFiles` and
both boards' `pll_125.v` are gone, and the builder is held to the hand-written
files' recorded parameter set. Dumped before and after, every SDC is
byte-identical (the clock is still `ethPll|...clk[0]`). The GMII projects read
the generated file, and the three MII projects stop listing a `pll_125.v`
they never instantiated. Quartus implements both PLLs as before (x5/1 from
25 MHz, x5/2 from 50, 0 ps) and both builds meet timing (worst +0.132 and
+0.086 ns). `ep4cgx150DbV5Eth`'s slacks equal a control build at the previous
commit exactly; its +0.224 ns system setup, down from +0.736 on 2026-10-12,
predates this step. On `jop-ae115fb-1`: DoAll 68/68; NetTest linked at
1000M, took a DHCP lease, answered ping 10/10 and UDP and TCP echo, and passed
`net_echo_check.py`'s three checks. The board is parked in its handshake.

**Step 8a, Xilinx's clk_wiz (2026-11-02): the builder.** Artix-7 builds the
PLLs its designs define (`XilinxClkWiz`); no design uses it yet. `generate`
writes the IP's definition, a Tcl file that creates the clk_wiz, for the
Vivado flow to source in the build that uses it. Its configuration is the
hand-written scripts' (held by `XilinxClkWizTest`), with outputs named by role
(`clk_sys`, `clk_sdram`, `clk_eth`, `clk_mig_sys`, `clk_mig_ref`) and one reset
convention (`reset`, active high). The definition reads back the MMCM Vivado
chose and refuses any output further from its request than the design allows:
an output is exact unless it states a tolerance (`PllOutput.tolerancePpm`), and
its frequency may be fractional, for MIG's 97.787 MHz. Run through Vivado
2025.2, the item-164 split (80 MHz from 25 beside 125) is refused at 79.927 MHz,
912 ppm off. Every validated shape gets the hand-made IPs' MMCM settings: M 20
for SDR and DDR3 at 100 MHz, M 16 and -85.5 deg at 80, M 40 for the i9+ at 50.
One generated IP synthesised in a non-project session (`synth_ip`). The
Ddr3_366 MIG clocks cannot be exact from 50 MHz (97.826 and 200.893 MHz), so
those designs will state tolerances. A PLL builder may take a reset now; ECP5
and ALTPLL refuse one rather than drop it. Next (8b): the Wukong's designs
define their PLLs, the flows source the definitions (`JOP_PLL_TCL`), and the
create-ip scripts, per-frequency IP roots and `check_clk_ip.py` go.

**Step 8b (2026-11-02): the Wukong's and the i9+'s designs define their
PLLs, and clk_wiz builds them in the build that uses them.** Every preset on
the two boards defines its PLL: `JopConfig.xilinxSdrPll` (the system clock,
the SDRAM's copy 3.0 ns early, and the Ethernet clock where a design has one:
GMII's 125 MHz, RGMII's 50), `JopConfig.migPll` (MIG's input at what the
preset's MigProfile demands, the 200 MHz reference, GMII's 125 MHz), or the
BRAM design's system clock. No design keeps an output it does not use: the
hand-made SDR IP carried an unused 125 MHz output into every SDR design,
which caused item 164's split at 80 MHz and needed `-eth_mhz` to avoid. A
derived preset that drops Ethernet drops its output; one at another clock
moves its PLL (`atClock`). Each half of the dual defines its own, under names
unique across systems; `wukongDual`'s 50 MHz SDR half ran on the shared
100 MHz IP until now. The SDRAM exerciser defines its own. A preset whose PLL
feeds MIG another input than its profile demands is refused; `MigClockCheck`
read that from the clk_wiz script, and still checks the board's MIG IP. A
DDR3 design's PLL is reset from the board's reset, as its hand-wired wizard
was; nothing else resets one.

The flows: generating a design writes its clk_wiz definition into
`build/<config>/ip/`, and both Vivado build scripts create, generate and
synthesise it in the run (`JOP_PLL_TCL`); `DesignPlls` removes a definition
an earlier generation left. Gone: the Wukong's three clk_wiz scripts, `make
create-ip`, `sdram-create-ip` (and `-smp`, `-mhz`), `dual-create-ip`, the
per-frequency IP directories, the i9+'s `create-ip`, `check_clk_ip.py` and its
test, the MIG clock fragment (`ddr3_clocks.tcl`) with its guard,
`PllType.XilinxWukong` and `XilinxColorlightI9Plus`, and their blackboxes.
Vivado names a derived clock `<port>_<module>`, so the hand-written CDC
constraints now name `clk_sys_sdr_clk`, `clk_sdram_sdr_clk` and `clk_eth_*`,
and the generated XDC names the GMII clock from the design's PLL. These
resolve only once the IP's netlist is linked, as the old names did: Vivado
defers them at synthesis, where the IP is a black box. `XilinxDesignPllTest`
was written first and red on all 11 of its tests; a twelfth, for the dual, was
red on its own. Dumped before and after, the 22 Xilinx presets' XDCs are
identical except the two GMII clock-group lines.

Built with Vivado 2025.2, each definition reported every output exact, with
the hand-made IPs' MMCM settings (M 20 at 100 MHz, M 40 for the i9+ at 50):
- `wukongSdram`: WNS +0.027 ns, WHS +0.072 (2026-10-03: +0.026, +0.059).
- `wukongFull`: +0.022 (10-12: +0.049), its GMII clock `clk_eth_ddr3_clk`.
- `colorlightDbI9PlusSdram` +3.588 (10-10: +2.896); `colorlightDbI9PlusEth`
  +0.370 (10-11: +0.597).
- `wukongDdr3` misses by 0.024 ns (TNS -0.084) on the fetch stage's
  `ir_reg` -> `romAddrReg` in ui_clk. A control build at the previous commit,
  with the hand-made IP, gives the identical numbers, and the two netlists
  differ only in the PLL instance: the miss predates this step (10-02 was
  +0.006 on older RTL). Not run on hardware.
- `wukongDualIndependent`: every clock group meets; only the 5 ns
  `set_max_delay` placement guidance on the SDRAM outputs fails, -0.364 ns,
  as the design doc records it (-0.378). Its generation had failed since
  2026-08-26 (`JopTopVerilog` read `config.system`, which refuses two
  systems); fixed, test first (`bootModeOf`).

On hardware: `jop-i9plus-1` passes DoAll 68/68 (`colorlightDbI9PlusSdram`),
and `colorlightDbI9PlusEth`'s NetTest linked at 100M, took a DHCP lease,
answered ping 10/10 and UDP echo 10/10, and passed `net_echo_check.py`'s three
checks. `jop-wukong-1` passes DoAll 68/68 on `wukongSdram` and on `wukongFull`,
whose NetTest linked at 1000M with the same results; both halves of the dual
download and run HelloWorld. Both boards are parked in their handshakes.

**Step 8c (2026-11-02): the XC7A100T's and the Au's designs define their
PLLs -- every Artix-7 design does now.** The XC7A100T + DB_FPGA V5 presets
and the Au's take `JopConfig.migPll` from their board clocks (CLK50M,
CLK100M); `xc7a100tDbMii` drops the Ethernet output (MII's clocks come from
the PHY), and `xc7a100tDbFull` adds VGA's 25 MHz pixel clock -- which the
hand-made wizard never had, so that preset had never elaborated; it does now.
The Au's DDR3 exerciser defines its own, reset from the board as before. The
two boards' flows source the definitions (`JOP_PLL_TCL`); the Au's run in
project mode, through `vivado_create_project.tcl`. Gone:
`create_ddr3_clk_wiz.tcl` (XC7A100T), `create_clk_wiz.tcl` (Au), their
create-ip steps, `PllType.XilinxDdr3ClkWiz` and `jop.ddr3.ClkWizBlackBox`; no
Artix-7 board declares a PLL. The generated XDC now refuses a GMII design
whose PLLs make no Ethernet clock, where it fell back to a pattern that could
match nothing. The Au DDR3 test's `ips` target looked for the IP under
`../alchitry-au/vivado/ip/`, where nothing has written it since August, so it
regenerated both every time; it checks `build/ip/alchitry-au` now.

`XilinxDesignPllTest` grew to cover the four boards first and was red on 7
tests; its flow check found a build it did not know, the Au's flash
programmer, which runs on the board's 100 MHz clock with no PLL. Dumped
before and after, the 22 Xilinx presets' XDCs differ only in two GMII
clock-group lines (`xc7a100tDbEth`, `xc7a100tDbFull`).

Built with Vivado 2025.2, each definition reported both MIG clocks exact:
- `xc7a100tDbSerial`: WNS +0.002 ns, WHS +0.026; DoAll 68/68 on
  `jop-xc7a100t-1`, which is parked in its handshake.
- `Ddr3ExerciserTop` (Au, project mode): +0.793, WHS +0.067.
- `auSerial` (project mode): misses by 0.344 ns (TNS -4.807) on the fetch
  stage's `ir_reg` -> `romAddrReg`, the path `wukongDdr3` misses by 24 ps.
  A control build at the previous commit, with the Au's hand-made
  `clk_wiz_0`, misses too (-0.329, TNS -3.755) at 12,938 LUTs (62 %): the
  Au's DDR3 preset stopped meeting 100 MHz with the design's growth since its
  last met build (9,211 LUTs on 2026-08-22, WNS +0.477), not with this step.
  On 2026-11-03, with the Au attached (`jop-au-1`), `Ddr3ExerciserTop`
  rebuilt at step 9's commit (the same WNS and WHS, both MIG clocks exact)
  ran 142,820 loops of its three DDR3 tests in 90 s, every one PASS (the
  host dropped some 200 loops' worth of its 1 Mbaud console; nothing that
  arrived was a FAIL). `auSerial` cannot count as a hardware pass until it
  meets timing; the Au is parked on it, in its handshake.

**Step 9 (2026-11-02): Cyclone V, and no board declares a PLL.** The
CYC5000's hand-written `cyc5000_pll.vhd` called itself an altera_pll and was an
`altpll` instance, which Quartus implements on Cyclone V's fractional PLL in
integer mode: so Cyclone V takes the ALTPLL builder too, which names output n
`generic_pll<n+1>~PLL_OUTPUT_COUNTER|divclk` there instead of `pll1|clk[n]`.
The CYC5000's designs define their PLL (`JopConfig.cyc5000Pll`: 80 MHz from
CLK12M and the SDRAM's copy at -2500 ps, this board's validated lead), and the
builder reproduces every parameter of the hand-written file except its areset
(tied off, as everywhere) and `valid_lock_multiplier` (altpll's default, 1).
That was the last `PllType`: `PllType`, `PllIpFile`, `Board.pllType`,
`Pll.create`, `Cyc5000Pll` and the file are gone, `Board.scala` imports
nothing of JOP, and a design that defines no PLL is refused at elaboration
(only a DDR2 design, which runs on its PHY's clock, defines none). Tests first:
7 red, among them a recorded copy of the file's parameters and the Quartus
clock names. Dumped before and after, the 19 Altera presets' projects and SDCs
differ in one line, the CYC5000's PLL file. Quartus 25.1 builds the identical
PLL -- integer mode, VCO 1200.0048 MHz, M 200, N 2, C 15, both outputs
80.00032 MHz, the SDRAM's at 288 deg (-2.5 ns) -- under the predicted names,
and meets timing: Fmax 87.55 MHz, setup +0.956 ns, hold +0.289 at the slow
corner (2026-09-14: 85.42, +0.792, +0.377), hold +0.079 at the fast one. The
Fitter's PLL report matches 2026-09-14's line for line but for the instance
names. Rebuilt at this commit on 2026-11-03, with the same results,
`jop-cyc5000-1` passed DoAll 68/68 and the GC soak (599,123 rounds in 300 s,
the free-memory floor steady after the same 114,688-byte drop as on
2026-09-14), and is parked in its handshake.

**Step 10 (2026-11-03): the hardware layer is an sbt project of its own.**
`hardware/` (package `hw`) holds the FPGA devices and families, the boards
and their assemblies, and each family's PLL builder -- `Parts.scala`,
`Board.scala`, `ColorlightSodimm.scala`, `PllSpec.scala`, `PllVendor.scala`
and `MigProfile.scala`, moved from `jop.config` -- and depends on SpinalHDL
alone. The root project depends on it (`build.sbt`), so a hardware source
that names a JOP type does not compile: the compiler holds the direction.
Red first: compiled on their own, the six files failed on one JOP type,
`MemoryStyle`, six times, all of it `FpgaFamily.memoryStyle`. Three JOP
choices moved off the hardware, with the same answers: how JOP builds its
memories on a family (`MemoryStyle.of`: LPM on Altera, Generic elsewhere);
what JOP names its top entity on a board and whether an SDR build gets the
stack cache (`JopBoardSettings`, keyed by board name, for the seven boards
that set `Board.entityTag`, `entitySuffix` or `useStackCache`); and where the
MIG configuration is written (`jop.generate.MigPrjGenerator`, which was
`MigProfile.emit` and writes into the flows' `build/ip/`). The compiler could
not see the last two, since a string or a flag names no JOP type. As agreed
with the user, `BoardDesign` and the constraint generators stay on JOP's
side: `BoardDesign` names JOP's `DeviceInstance`, so they move only with a
device type that is not JOP's. `AlteraAltpllTest` moved with the layer
(12 tests; CI runs `hardware/testOnly hw.*` before the unit suites, under the
same no-tests-ran check); the other PLL and clock tests take their specs from
JOP's presets and stay.

**Found on the way, and guarded first:** every flow found the Scala sources it
regenerates from by searching `spinalhdl/src/main/scala` -- four copies of
one `find` in `quartus.mk`, `vivado.mk` and the two ECP5 boards, and the unit
descriptor's own in `unit.mk`. After the move a changed pin, clock or PLL
builder would have rebuilt nothing, and the build would have succeeded on
the previous run's RTL and constraints. `check-generated-deps.sh`'s new
section 3 holds every rule that elaborates from Scala to every main source of
every sbt project in the tree (the unit descriptor to the hardware layer's).
It was red on 27 rules in 15 boards with the files moved and the flows
unchanged, then green once `fpga/scala.mk` (one search over each top-level
`*/src/main/scala`) replaced the four copies and `unit.mk` took the hardware
layer in. Four more proofs are in its header; one of them found the check
passing a board whose Makefile stops on an error, because make prints what it
read before stopping, so the check now also fails a board that make cannot read.

**Nothing built changes.** Dumped before and after for all 45 presets and 8
designs: entity names, stack-cache decisions and spill regions, resolved and
MIF-overridden memory styles, and the generated QSF, XDC, LPF, SDC, Quartus
project and PLL files are identical, except that each generated PLL file's
header names its generator `hw.AlteraAltpll` or `hw.XilinxClkWiz`. The RTL of
12 presets is identical too. They cover every family and memory type, every
board with a JOP setting, and a two-system build. The only differences are the
build summaries' timestamps and the signal names SpinalHDL takes from source
line numbers (`when_JopTop_l632` is now `l633`, for one added import line).
CI's unit-test command as the workflow now runs it passes: the hardware
project's 12 tests, then 688 in the root project (1 ignored). So do
`jop.setup.*`, `jop.generate.*` and `make check-build`.

**Closed 2026-11-03.** The three layers are separate inside this
repository. The setup is `setup/`, read only through `jop_setup.py` and
tomlj. The hardware is `hardware/`, which compiles without JOP. JOP and its
support for that hardware are `spinalhdl/`. Not done, on purpose:
- Generic JOP and its support for the hardware still share one sbt project.
- `BoardDesign` and the constraint generators wait for a device type that is
  not JOP's.
- The A-E115FB's board entry names its vendor IP and pin file by paths under
  `fpga/`. That is data, which a separate repository would have to carry with
  the board.
- The lab-specific tests (`InstanceTest`'s descriptor table) stay in
  `spinalhdl/src/test`. They would move with the setup if it gets a
  repository of its own.

Guard: `.github/scripts/check-setup-layer.sh` (setup facts stay in
`setup/`), `.github/scripts/check-generated-deps.sh` section 3 (the flows
rebuild from both projects), and the compiler: `hardware/` has no dependency
on JOP.

<a id="item-174"></a>

### Item 174 — ~~Every JOP image has the same MAC and IP, so two boards cannot share the LAN~~ — CLOSED 2026-10-31: each unit on the LAN has its own MAC and hostname, and NetTest takes a DHCP lease

**Found 2026-10-28** ([item 170](#item-170)'s test trap). `NetConfig` gives
every image MAC 02:00:00:00:00:01 and IP 192.168.0.123. A second live JOP
board pulls that MAC to its own switch port, and unicast traffic for the
board under test goes there: an MII NetTest run received almost nothing while
EthRxDiag ran on the Wukong. More i9+ modules on Atari-800-derived base boards
are planned, all on the LAN at once.

**Plan:** board instances, `docs/architecture/board-instances.md`. Each
physical unit gets an entry in the setup layer ([item 173](#item-173)) with
its own MAC (`02:4A:4F:50:00:nn`, assigned explicitly, so it works whatever
the FPGA), its hostname, its fitted parts, and its probe and console serials.
IP comes from DHCP; whether the router's DNS resolves the names is to be
measured. The DHCP client needs the hostname option (12), a transaction ID
seeded from the MAC, and a check of the reply's hardware address: today every
board starts from the same ID, `0x4A4F5001`, and matches replies on it alone.

**Step 1 done 2026-10-28:** the instance registry, `jop.setup.Instances`, with
`jop-i9plus-1` and `jop-i5-1`; `ColorlightAtari800BaseV1Unit2` is gone, and both
units are instances of one base board design. `InstanceTest` failed first on
the shared design still naming a unit's probe. `check-probe-selection.sh`
reads the instances, proved red three ways. The i5 unit passed DoAll through
`hw_verify`, which now finds its probe and console via the instance.

**Step 2 done 2026-10-28:** each instance's image carries its own MAC and
hostname. `Const.java` gets `ETH_MAC_HI`/`ETH_MAC_LO`/`ETH_HOSTNAME` from the
instance; `NetConfig` defaults from them; `java/Makefile` regenerates
`Const.java` when `jop/setup/` changes, and `check-generated-deps.sh` asserts
it (red first). On the i5 unit NetTest prints `MAC=02:4A:4F:50:00:02`, every
frame it sent came from that MAC, and every network check passed. Boards no
instance covers still share 02:00:00:00:00:01.

**Step 3 done 2026-10-28:** the DHCP client sends the instance name (option
12), seeds its transaction ID from a hash of the MAC, and checks the reply's
hardware address. Checked on the wire, red first: both units booted DhcpTest
at once and got their own leases (`jop-i9plus-1` .238, `jop-i5-1` .239). The router
names each lease, but only in reverse: forward lookups of local names go
unanswered, and its DHCP hands out the ISP's DNS. Name -> address is therefore
open. The cheapest route measured: this host already multicasts LLMNR queries
for bare names, and a small responder in the net stack would answer them.

**Step 4 done 2026-10-31:** the tools work by instance name. `--instance`
on hw_verify and the descriptor and constant mains, `JOP_INSTANCE=` for a
Java tree of the unit's own (`build/<config>/java/<name>/`, the bitstream
still per preset), and `make download INSTANCE=`. Test first in Scala and
through `make -p`; `jop-i5-1` and `jop-i9plus-1` passed DoAll 68/68 by name.

**Every unit has its own MAC, 2026-10-31** ([item 173](#item-173)): the
EP4CGX150, XC7A100T, Wukong and A-E115FB are instances too, so every board on
the LAN has a MAC and hostname of its own (checked on the wire for
jop-xc7a100t-1); boards off the LAN or with no unit keep 02:00:00:00:00:01.

**NetTest on DHCP, 2026-10-31 -- item closed.** NetTest v3 takes a lease,
sending its unit's name; with no lease in 30 s it prints `DHCP: no lease` and
stops (no static fallback, by the user's call). Red first on hardware: the v2
image on `jop-xc7a100t-1` never printed `DHCP: BOUND`. v3 bound 192.168.0.229
(gw .1, DNS .2); Pi-hole resolved `jop-xc7a100t-1.lan` to it, and ping, UDP echo and TCP echo all answered by
name. The no-lease path has not run on hardware (it needs a LAN without
DHCP). HttpServer moved to DHCP too, under item 171.

Guard: `spinalhdl/src/test/scala/jop/config/InstanceTest.scala` (each unit's
MAC and hostname in its image, every Ethernet preset on a unit with a MAC),
`check-generated-deps.sh` (Const.java follows the instances) and
`check-probe-selection.sh` (unit facts only in instances). **No guard** for
NetTest's DHCP path itself: it has no simulation, so it is checked on hardware.

**Renamed 2026-10-31:** the i9+ unit is `jop-i9plus-1` (it is an i9+, not an i9); the measurements above were taken under its old name, `jop-i9-1`.

**Names resolve, 2026-10-29:** the user moved DHCP and DNS to Pi-hole on the Pi
4 (192.168.0.2), with the router's DHCP off. Pi-hole resolves `jop-i9plus-1` ->
.227 and `jop-i5-1` -> .228. On a simultaneous boot it offered both units the
same address; the second REQUEST got a NAK, and that client restarted with a
new transaction ID and bound .228 -- the race step 3's fixes are for.

<a id="item-175"></a>

### Item 175 — ~~The i5's Fmax moved with unrelated logic: yosys gives ABC9 no block-RAM clock-to-out~~ — CLOSED 2026-11-02: both i5 board flows read a DP16KD model that has one

**Found 2026-11-02**, settling the 9 MHz in [item 173](#item-173)'s step 6
(the investigation is there). `colorlightDbI5Sdram` routed at 41.61 MHz and
`colorlightDbI5Eth` at 50.72, with byte-identical fetch RTL. yosys 0.52's ECP5
`DP16KD` is a blackbox with no timing, so ABC9 takes the RAM's outputs as
arriving with the clock; nextpnr has them 5.8 ns after it. ABC9 maps for
delay, then recovers area on every path up to one global ceiling, the slowest
path it can see. So the RAM-fed fetch path -- bytecode RAM -> jump table ->
microcode ROM address, JOP's critical path on the i5 -- was deepened to match
whatever flop-to-flop logic happened to be slowest: 13 LUT levels without
Ethernet, 10 with.

**The fix.** `fpga/ecp5_dp16kd.v` is yosys's own `DP16KD` declaration plus one
clock-to-out arc on each of its 36 data outputs. `fpga/ecp5.mk`'s
`ecp5_synth` runs `synth_ecp5`'s `begin` step, which reads the stock library;
replaces `DP16KD` with the model; then runs the rest of `synth_ecp5`
unchanged. Both i5 flows synthesise through it, and their netlists depend on
the model, so a new value re-synthesises. On the way, the ext-board flow
stopped piping yosys and nextpnr into `tee`. Its exit status had hidden both
failures: a failed place and route went on to `ecppack`, which packs
whatever placement is on disk -- seen while building this, and caught only
because no `.config` existed yet. The two bring-up designs keep stock yosys:
their READMEs record timing measured with it.

**The value, 2500 ps,** is the RAM's lateness in ABC9's units, not
nextpnr's. A flop's clock-to-out is 0.5 ns in nextpnr and 0 in yosys's model,
so the RAM is 5.3 ns behind a flop: about four routed LUT levels, and ABC9
prices a level at 0.5-0.7 ns (LUT delay plus `-W 300`). The physical 5300 ps
over-weights the RAM, so ABC9 deepens the flop paths instead (46.68-49.52 MHz
on `colorlightDbI5Sdram`). Post-route system clock over nextpnr seeds 1-8
(min-max, mean; LUTs at seed 1):

| preset | stock | 2000 ps | **2500 ps** | 3000 ps |
|---|---|---|---|---|
| `colorlightDbI5Sdram` | 41.61-46.89, 44.19; 12,886 | 49.36-55.56, 52.71; 13,673 | **48.98-54.02, 51.93; 13,022** | 50.85-54.79, 52.98; 12,507 |
| `colorlightDbI5Eth` | 48.30-53.15, 50.81; 14,320 | 49.30-54.38, 52.24; 14,192 | **50.70-53.87, 52.09; 14,139** | 49.62-57.84, 53.28; 13,981 |
| `colorlightI5Sdram` | 48.11-55.06, 51.44; 13,171 | 50.22-56.22, 52.95; 13,622 | **50.61-56.42, 52.52; 12,915** | 49.09-52.82, 51.24; 12,624 |
| `colorlightI5Bram` | 44.05-49.32, 45.93; 12,638 | 45.72-48.96, 47.34; 12,580 | **46.94-50.46, 47.99; 12,225** | 43.35-48.52, 46.61; 12,147 |

Only 2500 ps raised every preset's mean and its worst seed. 3000 ps drops
`colorlightI5Bram`'s worst seed below stock and `colorlightI5Sdram`'s mean;
2000 ps costs up to 787 LUTs. The three means differ by less than the seed
spread (about ±2 MHz over eight seeds), so the derived value stands, not the
best-looking one. In `colorlightDbI5Sdram` the fetch cone goes from 13 LUT
levels to 8. The presets stay at 40 MHz; what changed is the margin, 1.61 ->
8.98 MHz at seed 1 on `colorlightDbI5Sdram`.

**Verified.** Each flow's netlist is the one measured, cell for cell, and its
seed-1 figure matches the table: `colorlightDbI5Sdram` 48.98 MHz (was 41.61),
`colorlightDbI5Eth` 53.12 (was 50.72), `colorlightI5Sdram` 53.83 and
`colorlightI5Bram` 47.34. On `jop-i5-1`, the only i5 (the ext board is
empty), through `hw_verify.py` with timing MET: DoAll 68/68 on both
base-board presets. NetTest on `colorlightDbI5Eth` took a DHCP lease
(192.168.0.227, MAC 02:4A:4F:50:00:02) and answered ping 10/10 and UDP and
TCP echo by name, and `net_echo_check.py`'s echo, reset and idle checks all
passed. The board is parked in its handshake. Building the ext-board flow
also found its bare `make` building nothing (it ran `unit-info`, item 173's
step 3): fixed in d4128f1, guarded by `check-board-default-goal.sh`.

Guard: `.github/scripts/check-ecp5-bram-timing.sh`. It enumerates every
Makefile under `fpga/` that calls `nextpnr-ecp5`. Each must synthesise through
`$(call ecp5_synth)`, with the model as a prerequisite of its netlist in
`make -p`, or be a declared bring-up design. The model must keep one arc per
data output at a single value, and no flow may pipe nextpnr into `tee`.
Where yosys is installed, the model must also match its `DP16KD` byte for
byte, and `brams_map.v` must still map only to `NOREG`, which is the case the
delay assumes. Red on the tree before the fix (both flows named twice), on a
dropped prerequisite, a deleted arc, a changed parameter default, an unequal
arc and the ext-board flow's old nextpnr rule.

<a id="item-176"></a>

### Item 176 — ~~`JopTopBramSim` hangs in `GC.init` under a green CI walk-through, and no `JopConfigBramSim` variant can build~~ — CLOSED 2026-11-05: every BRAM system was built as SDR, and the sims had no verdict to fail

**Found 2026-11-04**, running the README walk-through in a fresh clone before
pushing [item 173](#item-173)'s last step. Neither part is new: each fails the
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
configure what they did; that also closed [item 62](#item-62). Checking
whether CI covered them instead found [item 177](#item-177).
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

<a id="item-177"></a>

### Item 177 — ~~CI's all-compute-units job stopped at a count of 59 written into it, so DoAll's last nine tests never ran with the compute units on~~ — CLOSED 2026-11-05: the sim runs to DoAll's own count, and CI judges every JVM-suite log by it

**Found 2026-11-05**, settling [item 176](#item-176)'s leftovers: whether CI's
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

<a id="item-178"></a>

### Item 178 — The JOP cluster carrier is not made yet: one mesh bitstream builds clean for all four sockets, and questions stay open before the spin

**Opened 2026-11-06** from the carrier designer's handoff, plan v2 of
2026-11-05. It describes four Colorlight i9+ modules (XC7A50T) on one carrier,
sockets U1-U4 = nodes 0-3, each linked to the other three by a 36-pin
source-synchronous mesh. `fpga/cluster-carrier-mesh/` holds the plan as
delivered, the build check (the handoff's test plan, step 1) and its results;
its README has the detail.

**Done 2026-11-08: the build check, as ONE bitstream for all four
sockets.** The plan's 24 per-socket port groups are only ten six-pin bundles,
each pin with one role in every socket, so only a bundle's direction depends
on the socket. The PCB added three socket straps -- SODIMM 120 grounded on
every socket, 122 (LSB) and 124 (MSB) the node number, each tie through
1 kohm; `plan/straps.csv` records them and the design takes its pins from
it -- and `jop.system.MeshPrbsTop` reads them at start-up and then drives
only that socket's TX bundles: nothing before they are read, nothing on a
board that does not ground 120. Its UART pins come the same way, from
`plan/uart.csv`: the RP2350B drives SODIMM 197 on every socket, so the design
receives on 197 and sends on 198 (swapped 2026-11-08 from the fixed pins it
had; the table must give every socket the same two). Its XDC is generated with the RTL from `mesh_pads.csv`.
It builds to one bitstream: setup +5.349 ns, hold +0.029 ns, no DRC check at
all, 48/48 TX lines from ODDRs, 40/40 RX captures in ILOGIC, 8/8 RX clocks
IBUF -> BUFG, every output's buffer switched by a register, every pull in
place. The per-socket builds of 2026-11-06 against the designer's own XDCs
(setup +5.35, hold +0.10 ns) agreed; that flow was replaced, and the XDCs are
kept in `plan/xdc/` as delivered.

The pin plan agrees with the repo's i9+ table (106 pins), the wuxx table (150
pins) and Vivado's package data (banks, functions, and all 12 RX clocks on
the P side of a clock-capable pair). Ball T4 is on pins 51 and 53 both,
confirmed.

**The PCB netlist (the fifth of 2026-11-08)** matches plan v2 on all 72 mesh
nets, with the placement file's resistor designators, and its straps decode
as above. The U4 -> U1 clock stays on pin 192 with a jog around the JTAG
pogo holes; the only other pin that could take it was 198, now the UART TX. The modules' UART, JTAG and reset go to a Waveshare Core2350B (RP2350B),
powered from USB, `1_5V` or `2_5V` through three Schottky diodes, which reads
each module rail on its ADC (100k/100k, 100 nF). Every line it drives has a
series resistor (220 ohm on TCK, TMS and TDI, 470 ohm on the UART and the
reset), which limits what a firmware slip feeds an unpowered module through
its clamp diodes. Each module's UART lines up with a hardware UART (U2 and
U3 with UART0, U1 and U4 with UART1). The reset, SODIMM 194 (ball C17), has
10 kohm to ground at each module, so a module runs until the RP2350B drives
it high: a design that uses it takes high as reset and must not pull it up.
This design does not use it, and Vivado's default pull-down on an unused pin
agrees.

**The PCB layout (the EasyEDA project of 2026-11-09)**, read from its own
file: four layers, JLC04161H-7628, each outer layer 0.21 mm from a solid GND
plane; all 345 signal nets routed pad to pad. Traced driver pad -> 33 ohm ->
receiver pad, the six lines of each link direction agree to 0.25 mm, except
U4 -> U1, whose clock's jog makes it 1.1 mm (about 7 ps) longer than its
data: well inside the handoff's 10 mm. Every line has one via where the plan
changes layer and none where it does not; each resistor is on its driver's
side, 3-7 mm from the driver's pad and at least 1.05 mm from any socket pad.
The 16 Ethernet pairs match within 0.12 mm.

**Findings for the plan's XDC**, to go back to its designer:

- The clk25 group needs `-include_generated_clocks`. Built against the plan
  alone, every RX-to-link-clock crossing is "Timed (unsafe)".
- The 18 TX ports are unconstrained. That is harmless at 50 MHz SDR, where
  the measured skew is 15-188 ps.
- The UART and LED pins need false paths.
- The 100 MHz DDR target needs the RX clock centred: each window is 2.9 ns
  wide and sits 1.4-1.7 ns off centre.

**Open before the board is made:**

- bank VCCO;
- the speed grade;
- the ETH1 LED nets on pins 41/43, which are FPGA balls R2/P6, not PHY
  outputs;
- what each module's flash holds at first power-up: the Atari 800 base
  board's JOP image drives SODIMM 50-66, mesh lines here, until the RP2350B
  reloads it;
- the Ethernet pairs' impedance: 0.1 mm tracks 0.1 mm apart, about
  110-120 ohm differential where the PHYs expect 100 ohm;
- EasyEDA's DRC, for clearances and the pours' and planes' connections.

**Open after it:** the test plan's steps 2-5 -- the bank-voltage bitstream,
per-link PRBS on the board (this design), `MeshPort`, and the cluster
software.

Guard (jop.io, which CI runs): `MeshPrbsLinkTest` (the link logic: launch
edge, lock, error count, no lock on a dead line, each proved red),
`MeshPlanTest` (the bundle table, every net of `mesh_nets.csv` against it,
and each socket's straps as `straps.csv` wires them), `MeshStrapsTest` (the
strap reader) and `MeshPrbsCarrierTest` (the one design in all four sockets,
strapped as `straps.csv` and wired as `mesh_nets.csv`: twelve links clean, no
net driven from both ends, nothing driven before the straps or off the
carrier -- proved red four ways, one of them a port reporting its own
looped-back TX bundle, which only the off-carrier test catches, another two
sockets' straps swapped); and
`jop.config.FpgaPartTest` (the flow's part). The build check itself runs by
hand: `make -C fpga/cluster-carrier-mesh`.

<a id="item-181"></a>

### Item 181 — ~~The major, classic and incremental GC never wait for the halt acknowledgement~~ — CLOSED 2026-12-05: fixed in simulation, and an A-E115FB A/B of 0/10 against 11/11

**Found 2026-12-03** by boundary review B10, and again independently by B16
([item 110](#item-110)). **The absence is verified; the effect is inferred.**

`startCycle` (`GC.java:1443`), `finishCycleNow` (`:1465`) and `gcLocked`
(`:1600`) write `IO_GC_HALT=1` and go straight to `getStackRoots()` →
`scanOtherCoreRoots` and on to mark and compaction. The ONLY spin on
`IO_GC_HALTED` is in `minorGc` (`GC.java:2258`) — item 158's fix covered the
minor path and nothing else. Yet `scanOtherCoreRoots` says at
`GC.java:1937-1940` that it is sound "only because … the collector's spin on
IO_GC_HALTED already waited for every dirty bank". On this path no such spin
exists.

On the RTL side `halted` only means "will stop" (`CmpSync.scala:156-166`,
`Ihlu.scala:410-412`); only `othersHalted` (`IO_GC_HALTED`, read at
`Sys.scala:458`) means stopped, flushed, and every lock owner drained. So,
inferred:

- **With a stack cache** the collector reads a spill region (`GC.java:1945`)
  before that core's flush finishes — 2-4k cycles by item 165's record.
- **Without one** `rootRead` takes the stack-RAM port of a core still running
  toward `sys_gcstop` — item 165's own mechanism, on the path its fix did not
  reach.
- **On Ihlu** (the SMP default) a core that owns a lock is exempt from the
  halt and keeps running through mark and compaction, and a reference it stores
  after mark is lost when the cards are cleared at `GC.java:1657` — item 158's
  shape.

**Who is hit.** Every SMP preset with `hasCardTable` false (the default,
`JopMemoryConfig.scala:42`) runs ONLY these paths. Generational builds reach
them on every fallback from minor to major GC and on `GC.gc()` (JOP's
`System` has no `gc()`; B10 and B16 both wrote `System.gc()`).
`SmpGcTest` avoids major GCs on purpose (`SmpGcTest.java:45-49`), so nothing
has exercised it.

**FIXED IN SIMULATION 2026-12-04; CLOSED 2026-12-05 after a board A/B** (below).

**The test, written first.** `SmpMajorStop` (`java/apps/Small`) keeps core 1
inside `synchronized (lock)` nearly all the time, incrementing a heap field and
counting the increments in a local; core 0 runs six `GC.gc()`.
`JopSmpMajorStopSim` (two cores, BRAM, Ihlu, card table) judges two things:

- **The protocol, in the RTL:** between core 0's halt request rising and the
  acknowledgement (`othersHalted`), core 0 issues no memory WRITE. Waiting is a
  spin on an I/O register; every collector writes its statics or the heap as
  soon as it starts, so a write before the acknowledgement means the collector
  did not wait.
- **The consequence, in the app:** no increment is lost.

**RED on the runtime as it stood:**

| | unfixed | fixed |
|---|---|---|
| collections acknowledged | **0 of 6** -- core 1 owned its lock for the whole of every collection (31k-86k cycles) | 6 of 6 |
| collector writes before the acknowledgement | **1,937** (176-434 per collection) | 0 |
| app | core 0 **crashed** in its report: `ni 010466 ... 255`, then StackOverflowError | `box 14000` = 14,000 increments, `SMPMAJORSTOP OK` |
| longest wait for the world | -- | 2,404 spins |

A first red run gave no verdict at all: after the sixth collection the app
printed nothing for 39M cycles, inside a 1M-iteration wait for the worker.
That wait is now bounded short so a wedged worker reports STALLED. The fixed
collections take ~103k cycles against 31-86k, which is the drain the old code
skipped.

**The fix.** `GC.haltWorld()` writes `IO_GC_HALT=1` and spins on
`IO_GC_HALTED`; `startCycle`, `finishCycleNow`, `gcLocked` and `minorGc` all
halt through it, and nothing else in the runtime writes the halt request. The
wait terminates because the lock manager admits no NEW owner during a halt, so
the exempt set only shrinks (item 158's argument, now in one place). On one
core `IO_GC_HALTED` reads 1 at once (the lock manager's tie-off).

**Regressions, all rebuilt against the fixed runtime:** `JopJvmTestsBramSim`
(single core) 68 of 68; `JopSmpBramSim` PASS; `JopCardMarkSim` PASS;
`JopSmpStackLoopSim` 8 stop-the-worlds, core 1 never executed after the
acknowledgement; and on the stack-cache build (`wukongSdrSmpSim 2`)
`JopSmpStackLoopCacheSim` with `SmpGcTest` -- 16 stop-the-worlds, core 1 never
executed after the acknowledgement, `SMPGC OK`. **The same sim with
`SmpStackLoop` FAILED** -- one pass of five a wrong sum -- and that was
[item 193](#item-193), not this fix: a variant whose eight minor collections
execute exactly HEAD's code failed too; only where the code sits differed.
Item 193's RTL fix (2026-12-04) turns both images green.

**HARDWARE A/B, 2026-12-05: A-E115FB, `ae115fbDdr2Smp 2`** (the EP4CGX150
was unavailable). One bitstream for both arms, which differ only in the
runtime's `GC.java`: the control image is HEAD with `GC.java` from `4f8ca130`
(before the fix), built in a separate clone; the fix image is HEAD.

- **Timing.** The first build missed by 0.210 ns (Slow 100C, from the cores'
  `memCtrl.addrReg` to `LruCacheCore`'s command FIFO; -40C and fast met). Fitter
  seeds 2-5: -0.076, +0.306, +0.037, **+0.410**. Seed 5 was used: every corner
  met, worst hold +0.080 ns. The flow has no seed option; it was run as
  `quartus_fit --seed=5` on the synthesized project. 44,485 LE (39 %).
- **Runs**, interleaved control then fix, 10 rounds, plus one fix run first as a
  sanity check:

| | runs passing | what the app reported |
|---|---|---|
| control (`GC.java` at `4f8ca130`) | **0 of 10** | every run `SMPMAJORSTOP STALLED`: `increments 0 box 968` (969 once), `haltWaitMax 0` |
| fix (HEAD) | **11 of 11** | every run `increments 14000 box 14000 haltWaitMax 3977`, `SMPMAJORSTOP OK` |

Fisher exact p = 1/C(21,10) = 2.8e-6.

The control fails differently from the simulation's lost increments. Core 1
never completes its first 2,000-increment hold: `counted` stays 0 and `box`
stops at 968. So the first major collection, running while core 1 owned the
lock, wedged core 1 mid-hold. The fix's `haltWaitMax` of 3,977 spins is that
same hold being drained before the collector starts. The report is truncated
mid-line in some control runs ("not eve..."); the CH340 drops bytes at 2 Mbaud
on this board (see the A-E115FB notes), and the STALLED verdict appears in all
10.

Evidence (gitignored): `build/item181-hw/runs/{ctl,fix}-N.txt`, and the
seed-1 project in `build/item181-hw/quartus-seed1`.

**Not covered.** 8 cores, and the incremental collector's paths: they share
`haltWorld()`, but no preset that runs them was simulated or run on a board.

Guard: `JopSmpMajorStopSim`, in CI's `card-table-tests` job (it needs a
`java/apps/Small` image, which that job already builds), checking the PASS line
and no `FAIL:`.

<a id="item-182"></a>

### Item 182 — ~~`System.arraycopy` keeps writing to the old copy if a collection moves the array mid-copy~~ — CLOSED 2026-12-05: fixed, red then green in simulation, and an A-E115FB A/B of 0/10 against 10/10

**Found 2026-12-03** by boundary review B16 ([item 110](#item-110)).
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
destination element must be the source's. (This is also [item 192](#item-192)'s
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
[item 181](#item-181) (+0.410 ns at slow 100 °C), loaded fresh for every run.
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
which `arraycopy` got wrong regardless until [item 194](#item-194) (fixed 2026-12-06).

**Guard:** CI's card-table job runs `JopSmpArrayCopySim` and requires its
`PASS:` line.


<a id="item-183"></a>

### Item 183 — ~~Software `idiv`/`irem` and `lrem` give wrong answers at `MIN_VALUE` with a large divisor~~ — CLOSED 2026-12-06: fixed, red then green in simulation

**Found 2026-12-03** by boundary review B14 ([item 110](#item-110)).
**Verified by running `JVM.java`'s code on a desktop JVM against Java's own
operators.**

- **`f_idiv`/`f_irem`** (`JVM.java:278`, `:366`) test `r >= b` signed, which
  overflows once `r` reaches 2^31. With dividend `Integer.MIN_VALUE` and
  |divisor| > 2^30: `MIN_VALUE / 0x7F7FFFFF` gives 0 (Java: −1), `irem` gives
  `0x80000000` (Java: `0xFF7FFFFF`); `MIN_VALUE / 0x80000001` gives 0 (Java: 1).
  The Java path is the DEFAULT for idiv and irem (`JopCoreConfig.scala:227-228`).
  The hardware integer unit is right on all of them (0 mismatches in 19,678
  cases, MIN/−1 included), so `idiv->hw` presets and the rest compute different
  answers.
- **`f_lrem`** (`JVM.java:399`) has the same overflow: `Long.MIN_VALUE %
  Long.MAX_VALUE` gives `MIN_VALUE` (Java: −1). `f_ldiv` avoids it with a
  `(r-1) >= (b-1)` comparison at `:315` and is correct. ldiv and lrem have no
  `BytecodeEntry` and no microcode, so EVERY preset takes this path; the long
  unit's correct divider is unreachable.

**Failing test first:** JvmTests cases `Integer.MIN_VALUE / Integer.MAX_VALUE
== -1`, the matching `irem`, and `Long.MIN_VALUE % Long.MAX_VALUE == -1`, run
in a software-divide simulation — plus the desktop differential the review
used, kept as a unit test of `JVM.java`'s arithmetic. None of the existing
arithmetic tests has a `MIN_VALUE`-with-a-large-divisor case, which is how this
passed DoAll everywhere.

**FIXED 2026-12-06** — red then green in simulation.

**The tests** (`java/apps/JvmTests/src/jvm/math/`): `IntArithmetic.divTest`
and `LongArithmetic.divTest` gained `MIN_VALUE` cases with divisors above
2^30 / 2^62, and both classes gained a `remTest` (neither had any `%` case),
with the same edges plus `MIN_VALUE % -1` and `MAX_VALUE % MIN_VALUE`. Every
expected value checked on a desktop JVM first (both classes `true`).

| runtime | `JopJvmTestsBramSim` (DoAll) |
|---|---|
| HEAD | 66 of 68: `IntArithmetic failed!`, `LongArithmetic failed!` |
| fix | 68 of 68 |

**The fix** (`JVM.java`). In `f_idiv`, `f_irem` and `f_lrem` the
shift-subtract remainder is below 2b, so it can reach 2^31 (2^63), which is
negative as a signed number; `r >= b` then said no. It is now `r < 0 || r >= b`:
a negative `r` is at least 2^31 unsigned, so always at least `b`. `f_ldiv` was
already right (`(r-1) >= (b-1)`), and is unchanged.

The review's desktop differential, rerun on the functions as they stand
(200,000 cases, edges plus random): HEAD wrong idiv 1124, irem 1124, ldiv 0,
lrem 129; fixed 0 in each.

**Regressions:** DoAll 68/68 on all three of CI's DoAll sims:
`JopJvmTestsBramSim` (Java handlers), `JopJvmTestsMcFallbackSim` (microcode
fallbacks) and `JopDcuCacheSim` (all compute units, so the hardware divider
answers the new cases too: the presets now agree).

**Guard:** the new cases are in DoAll, which CI runs on all three. The
differential was not made a unit test: `JVM.java` does not compile on a host
JVM (it needs `Native` and the JOP runtime), so it was run from an extracted
copy of the four functions.

<a id="item-184"></a>

### Item 184 — ~~Hardware float/double: `f2i` is wrong from 2^24 to 2^31, and add/subtract with mixed signs rounds 1 ulp high~~ — CLOSED 2026-12-06: fixed, red then green in unit tests and simulation, and DoAll 3/3 on the Wukong

**Found 2026-12-03** by boundary review B14 ([item 110](#item-110)).
**Verified in Verilator** against Java arithmetic (scratch differential test;
`sim.log` in the session scratchpad).

1. **`f2i`.** `FloatComputeUnit.scala:589` computes
   `shR = (S(23, 10 bits) - aExp).asUInt.resize(5 bits)`. The comment there
   says the branch covers `0 <= exp <= 30`, but for exponents 24-30 the
   subtraction is negative, wraps, and shifts right where it should shift left.
   `(int)16777216f` gives 0 (Java 0x01000000); `(int)1.07374182e9f` gives 0
   (Java 0x40000000). 252 of 13,458 random normal inputs are wrong.
2. **`fadd`/`fsub` and `dadd`/`dsub` with differing signs.** The sticky bit is
   ORed in after the truncated smaller operand is subtracted, and normalisation
   then shifts left, so the result rounds 1 ulp high. `1.0f - 0x1.8p-25f` gives
   `0x3F800000` (Java `0x3F7FFFFF`); `1.0 - 0x1.8p-54` likewise for double.
   Wrong on fsub 1,164 / 16,458, fadd 231, dsub 715 / 7,363, dadd 41.
   `FloatComputeUnit.scala:330-395`, `DoubleComputeUnit.scala` ~373-412.

The software path (`SoftFloat32`/`SoftFloat64`) is exact on both.

**Who is hit:** every preset that puts float or double in hardware —
`ep4cgx150HwFloat`, `wukongDual`, `wukongDdr3Fcu`, `wukongSdrAllCu`,
`wukongFull`. `wukongFull`'s DoAll 66/66 is real; DoAll just has no such case.

**Failing test first:** `FloatComputeUnitTest`/`DoubleComputeUnitTest` cases
for `f2i` at 2^24..2^31 and for mixed-sign add rounding, and a random
differential against the JVM in the unit tests (the review's harness, kept).
Fix together with [item 190](#item-190): both are in the same datapaths.

**FIXED 2026-12-06** (`19b76418`) — red then green in the unit tests and in
simulation, and on the Wukong.

**The tests.** `FloatComputeUnitTest` gains "f2i_exponents_24_to_30" and
"add_mixed_sign_rounding"; `DoubleComputeUnitTest` the rounding case. Each gains
"random_differential_against_jvm": every arithmetic and conversion op,
bit-exact against the JVM, on normal operands with normal results (subnormals
are [item 190](#item-190)), half the pairs drawn within a few binades of each
other so add/sub cancel and round. DoAll's `FloatTest` and `DoubleArith` gain
the same cases, so every preset is held to them (the count stays 68).

| | before | after |
|---|---|---|
| float differential, 6,000 pairs | fadd 380, fsub 362, f2i 174 wrong; fmul, fdiv, i2f exact | none wrong |
| double differential, 3,000 pairs | dadd 167, dsub 166 wrong (every one 1 ulp high); dmul, ddiv, d2i, d2l, d2f, i2d, l2d, f2d exact | none wrong |
| one-off run, another seed: 150,000 float / 80,000 double pairs | | none wrong |
| DoAll, `JopDcuCacheSim` (all compute units) | 66/68: FloatTest, DoubleArith | 68/68 |
| DoAll, `JopJvmTestsBramSim`, `JopJvmTestsMcFallbackSim` | | 68/68 |

**The fix.**
- `f2i` (`FloatComputeUnit`): exponents 24-30 now shift the significand LEFT
  by `exp - 23`; 0-23 still shift right. 31 and above still saturate.
- Mixed-sign add/sub (`FloatComputeUnit` ADD_EXEC, `DoubleComputeUnit`'s
  speculative `addDiffAB`): when the alignment shift lost nonzero bits
  (sticky), the true difference is A - B - e with 0 < e < 1 LSB. The unit
  took A - B and rounded it as "A - B and a bit more". It now takes A - B - 1
  and keeps sticky set: the exact floor plus "something below", which is all
  guard/round/sticky rounding needs, also after the at most 1-bit left
  normalisation that can follow (an exponent difference of 3 or more, the only
  case that sets sticky, leaves the leading bit at most one place down).
  Sticky is set only when B was shifted, so A > B there and the subtraction
  cannot underflow. A carry-in on the existing subtractor; no new adder.

**Hardware, 2026-12-06.** `wukongSdrAllCu` (every bytecode in hardware, SDR,
100 MHz), built in 7 minutes: timing MET, WNS +0.012 ns, WHS +0.066 ns. The
worst path is the microcode fetch (`fetch/ir_reg` -> the ROM address, 13
levels), not a compute unit. `hw_verify` DoAll: 3/3, 68/68 each, so the new
FloatTest and DoubleArith cases pass on the board. Log:
`build/item184-hw/doall-fix.txt` (gitignored). No board control was built:
the red is the same RTL in `JopDcuCacheSim`.

**Not covered:** subnormals ([item 190](#item-190), the same datapaths);
fcmp, not in the differential (its existing tests stand); the EP4CGX150's
`ep4cgx150HwFloat` (its probe is in use elsewhere) and the other Wukong
hardware-float presets, which share these two units.

**Guard:** the differentials and cases in `FloatComputeUnitTest` and
`DoubleComputeUnitTest` (CI's unit-test job), and DoAll's FloatTest and
DoubleArith on every DoAll sim.

**Missed, 2026-12-06** ([item 190](#item-190)): this differential never drew a
pair that cancels by 16 bits or more, and the hardware got every such
subtraction wrong (`(1 + 2^-23) - 1` was 512.0). It now draws nearly equal
pairs a third of the time.

<a id="item-185"></a>

### Item 185 — ~~Stack overflow is raised once per run, and the stack cache's spill-region fault is lost with it~~ — CLOSED 2026-12-06: fixed in simulation, cached and uncached; the recovery itself was broken too

**Found 2026-12-03** by boundary review B11 ([item 110](#item-110)).
**Verified by reading.**

`spOvReg` is only ever SET (`StackStage.scala:307`, `:1471`, `:1481`); nothing
clears it. `Sys.scala:254-255` raises `EXC_SPOV` on its RISING edge. So the
first stack overflow of a run raises StackOverflowError and every later one
raises nothing. Worse, `StackStage.scala:1512` ORs `arFault` — the stack
cache's spill-region edge check, item 133 — into the same sticky level, so
after the first overflow an access past a core's spill region raises nothing
either, and on the cached design nothing then stops writes into the next
core's stack (`StackStage.scala:954-957`).

Several comments say this path does not exist at all: `HwExceptionTest.java:15-16`
("no hardware writes EXC_SPOV"), `DoAll.java:142`, `DeepAll.java:12`,
`JopJvmTestsBramSim.scala:20` ("spOv is not wired"). `Sys.scala:530-535` and
`JopCore.scala:295` show it is wired. No test catches a hardware-raised
StackOverflowError, and `except()`'s reset of SP to `STACK_OFF` has never run
on the stack-cache design.

**Failing test first:** catch StackOverflowError twice in a row, in a cached
and an uncached simulation; both must be caught. Then an AR access past the
spill region after a caught overflow must still fault. Correct the four stale
comments with the fix.

**FIXED 2026-12-06** — red then green in simulation. **The record was half the
story: recovery from a hardware stack overflow did not work even ONCE.**

**What the test found.** `jvm.StackOverflowTwice`, in its own suite
`jvm.SpOvAll` (it must overflow the stack, so not in DoAll), recurses until
StackOverflowError, catches it, three times over, and checks the catching
frame's local and that the suite reaches its last line. On HEAD:

| design | result |
|---|---|
| no stack cache (`JopJvmTestsBramSim`) | `Uncaught exception: StackOverflowError` on the FIRST overflow |
| stack cache (`JopJvmTestsStackCacheBramSim`) as it was | no overflow at all: SP ran to 65,471 and wrapped. The harness sets `spillBaseAddrOverride`, which forced `spillWords` to 0, "unbounded", so `spOvReg` was never assigned (Spinal warned UNASSIGNED REGISTER) |
| stack cache, with the harness given its real 64 KB extent | `Uncaught exception: StackOverflowError` on the first overflow (SP 16,443 against a limit of 16,432) |

Why the first one is uncaught: `JVMHelp.except()` moved SP down to `STACK_OFF`
to make room, so `handleException()` and `f_athrow` ran on top of the OLDEST
frames, `main`'s, overwriting them. `f_athrow`'s unwind must only descend (it
breaks on `next >= fp`, a guard against corrupt frames), and the first link
from those frames points back up to the overflowed stack: break, "uncaught".
Relaxing the guard would only resume on frames the handler had already
overwritten.

**The fix.**
- `StackStage`: `spOvReg` is a registered LEVEL, `sp >= limit`, in both modes,
  not a latch. It falls when a caught overflow's unwind moves SP back down, so
  the next overflow, or an `arFault` pulse, is a new rising edge for `Sys`.
- Stack cache: the limit is `scratchSize + spillWords - overflowHeadroom`,
  with `overflowHeadroom = 128` (was 16). Recovery now runs ON TOP of the
  overflowed stack. Measured: it went 49-51 words past the limit for a small
  overflowing frame, and the frame that crosses the limit is pushed whole
  first (up to ~67 words), so 16 never fitted. 128 of 8,192 words per core. A
  `require` keeps the region at least twice the headroom.
- `JVMHelp.except()`: on a stack-cache core (`Const.STACK_CACHE`) it no longer
  moves SP; StackOverflowError is thrown and caught like any exception.
- **Without a stack cache an overflow is fatal, deliberately.** There are 192
  stack words in all; 128 of headroom would leave 64. `except()` still drops
  SP to `STACK_OFF` there, so the "Uncaught exception: StackOverflowError"
  report can run, and the program ends -- a clear report, never a hang and
  never a resume on overwritten frames. That is what HEAD already did;
  it is now documented as the design.
- `JopCoreConfig.spillWordsOverride`: a harness with its own spill memory can
  state its extent; `JopStackCacheSim` passes its 64 KB BRAM, so cached-harness
  runs overflow as a board does instead of wrapping SP.
- The four comments that said EXC_SPOV is never raised or that a non-cache
  overflow hangs (`HwExceptionTest`, `DoAll`, `DeepAll`, `JopJvmTestsBramSim`)
  now say what happens.

**Red then green** (cached sim, `wukongDdr3`-linked image -- its Const has
the stack-cache constants):

| | result |
|---|---|
| HEAD (latch, SP reset, 16 headroom) | uncaught on the first overflow |
| the fix with only the latch put back | first overflow caught, second never raised: SP ran to 65,471, no verdict |
| the fix | `StackOverflowTwice ok`, `PASS: 1 ok of 1 tests`, max SP 16,369 |

`StackCacheArAccessTest`'s straddle case put SP at 1,070 in a 1,088-word
region and asserted no spOv; with 128 words of headroom that SP is past the
limit (960), so it now asserts spOv IS raised there and falls again once SP is
back at 150 -- a unit test of the level.

**Regressions:** unit tests `StackCacheArAccessTest`, `StackTest`,
`StackSpillGeometryTest`, `StackCacheFlushTest`, `SysFormal` 92/92; DeepAll on
the cached sim 4/4 (`wukongDdr3` image and CI's default-preset image); DoAll on
the uncached sim 68/68; `JopExcIntSim` (item 186) PASS.

**Split out: [item 195](#item-195).** The record also asked that a stack
access past the spill region still fault after a caught overflow. The level
makes `spOv` rise for it (unit-tested), but in the whole machine such an access
-- alone, with no overflow before it -- hangs the program instead of throwing.

**Not covered:** hardware (simulation only); SMP; an overflow inside an
interrupt handler or a synchronized method (the unwind's monitorexit path).

**Guard:** `SpOvAll` on `JopJvmTestsStackCacheBramSim` in CI's deep-stack
DoAll-matrix entry (built for `wukongDdr3`), and the straddle case in
`StackCacheArAccessTest`.

<a id="item-186"></a>

### Item 186 — ~~A caught hardware exception leaves interrupts disabled~~ — CLOSED 2026-12-06: not a defect — the throw itself re-enables them (`f_athrow`'s global lock); shown in simulation, the dependency now guarded by `JopExcIntSim`

**Found 2026-12-03** by boundary review B11 ([item 110](#item-110)).
**Verified by reading.**

`Sys.scala:214-215` clears `intEna` when the exception is acknowledged — which
protects `handleException()`'s second `IO_EXCPT` read. But
`JVMHelp.except()` and `handleException()` (`JVMHelp.java:109-193`) never write
`IO_INT_ENA` back; `interrupt()` does (`:83`). So a caught null pointer or
array-bounds exception leaves interrupts OFF for the rest of the program, while
a divide by zero — thrown in software, `JVM.java:251` — leaves them on. The same
`try/catch` changes whether the scheduler ever runs again depending on which
fault it caught. JopSim does not model `intEna` here, so it cannot show it.

**Failing test first:** enable interrupts, catch a NullPointerException, then
require a timer interrupt to arrive (RTL simulation; RT/threaded apps are who
this hits).

**CLOSED 2026-12-06 — the reading was half right.** The hardware does clear
`intEna` on a hardware exception and nothing in `JVMHelp` writes it back. But
every throw, hardware-raised or not, then runs `athrow`, which is
`JVM.f_athrow()` (`IMP_JAVA`), and `f_athrow` brackets its unwind with
`Native.lock(0)` / `Native.unlock(0)`. Those ARE the `monitorenter` /
`monitorexit` microcode (`JopInstr`), and `monitorexit` writes
`IO_INT_ENA = 1` when `lockcnt` returns to 0 (`jvm.asm`, `monitorexit`). So by
the time the `catch` runs, interrupts are on again — unless the exception was
raised inside a monitor, where they stay off until the enclosing
`monitorexit`, exactly as they would without the exception. The record missed
the unlock; nothing was fixed, because nothing is broken.

**The test.** `java/apps/Small/src/test/ExcIntTest.java`, run by
`JopExcIntSim` (`JopCoreLargeBramHarness`, ep4cgx150Serial image). It raises
a hardware NPE (`getfield` on null), a hardware bounds exception (`iaload`) and
a software divide by zero, catches each, then raises a software interrupt
(`IO_SWINT`) and requires the handler within a bounded spin; the same inside a
`synchronized` block, where the interrupt must be held inside and delivered on
leaving; and two catches back to back. Nothing allocates after setup, because
allocation's `GC.mutex` monitorexit would re-enable interrupts on its own.

| run | NPE / AIOOBE | DIV0 | in a monitor | verdict |
|---|---|---|---|---|
| unchanged code | delivered | delivered | held, then delivered | PASS (3.51M cycles) |
| `f_athrow` without its `lock(0)`/`unlock(0)` (experiment) | **LOST** | delivered | held, then delivered | FAIL |
| `f_athrow` writing `IO_INT_ENA = 0` after the unlock (red-proof) | **LOST** | **LOST** | held, then delivered | FAIL |

The second row is item 186's prediction exactly — the hardware half is real,
and only `f_athrow`'s lock hides it. That coupling is accidental (the lock is
there for SMP, not for interrupts), so it is now written at the lock in
`JVM.java` and held by the sim.

**Changed:** no runtime code, microcode or RTL. A comment at `f_athrow`'s
`Native.lock(0)`; the app; the sim; CI's `card-table-tests` job (it already
builds `java/apps/Small` images) builds `ExcIntTest` and runs `JopExcIntSim`,
judged on its `PASS:` line. No regression sims: nothing that executes changed.

**Not covered — reported, not judged.** With interrupts turned off BY HAND
(`Native.wr(0, IO_INT_ENA)`, no monitor) a caught exception of any kind turns
them ON: `off NPE/AIOOBE/DIV0 ... int=delivered INFO` in the log. That is not
specific to exceptions — any `synchronized` block or allocation in such a
region does the same (`Scheduler.java`'s "DON'T call a method with
synchronized") — and software cannot restore the earlier state anyway: `intEna`
is write-only (`Sys` read address 0 is `IO_CNT`). Making hand-disabled regions
nest with monitors would need a readable enable or a saved state in
`monitorenter`; a design change, not this item. Also not covered: the timer
interrupt (the software interrupt shares the same `intEna` gate), SMP, and
an exception raised inside an interrupt handler (`interrupt()` re-enables on
return anyway).

**Guard:** `JopExcIntSim` in CI's `card-table-tests` job — red if a change to
`f_athrow` (or to `monitorexit`) stops re-enabling interrupts after a caught
exception.

<a id="item-187"></a>

### Item 187 — ~~The microsecond counter is wrong at a clock that is not a whole number of MHz~~ — CLOSED 2026-12-07: an exact rational accumulator

**Found 2026-12-03** by boundary review B15 ([item 110](#item-110)).
**Arithmetic verified; no elaborated build of the affected preset exists to
read.**

`Sys.scala:108` sets `divVal = (clkFreq.toLong / 1000000 - 1).toInt`,
dropping the fraction. `wukongDdr3Smp(6, MigProfile.Ddr3_366)` runs at the MIG
`ui_clk`, 91,675,834 Hz (`MigProfile.scala:42,66`, `JopConfig.scala:2134`):
`divVal` = 90, a 91-cycle tick, and a counter **0.74 % fast**. Every RT
period, `sleep` and `IO_US_CNT` reading on the validated 6-core DDR3 board is
off by that much. The prescaler is the only place the clock reaches Java — all
Java timing is in µs — and nothing checks it: the UART had the same fault and
got `UartBaudTick` (item 49); the PLL check that requires whole MHz
(`PllSpec.scala:121`) does not see the MIG clock. Separately, the 8-bit
`preScale` overflows above 256 MHz with no error.

**Failing test first:** elaborate `Sys` at 91,675,834 Hz and require µs drift
under 0.1 % over 10^6 cycles; and an elaboration failure (not a silent wrap)
for a clock above the prescaler's range. A fractional accumulator like
`UartBaudTick`'s is the obvious fix.

**FIXED 2026-12-07.** `Sys`'s prescaler is a rational accumulator: add `inc`
each cycle, tick and subtract `mod` on reaching it, with `inc/mod = 1e6/clkFreq`
reduced by the gcd (`Sys.usTickRatio`; a fractional rate is rounded to the
Hz, under 1e-8). Exact on average at any whole-Hz clock, error never
accumulating; at 91,675,834 Hz it adds 500,000 modulo 45,837,917. **Not**
`UartBaudTick`'s power-of-two accumulator, which would drift slightly even at
100 MHz: here a whole number of MHz reduces to "add 1 modulo MHz", the old
divider's tick on the old divider's cycle, so nothing changes on those
designs. The width comes from the modulus, so there is no 256 MHz limit
(7 bits at 100 MHz, as small as the old prescaler; 26 at 91.676 MHz).

**Test first** -- `jop.io.SysUsCounterTest` (in CI's `jop.io.*`), counting
cycles as `UartBaudTickSim` does:

| case | before | after |
|---|---|---|
| 10^6 cycles at 91,675,834 Hz: true time 10,908 us | 10,989 us (+0.74 %) | within 1 us |
| 300 MHz, above the old prescaler's range | fails | 1,000 us in 300,000 cycles |
| 80 and 100 MHz, every cycle: `us == cycles / MHz` (regression guard) | pass | pass |

DoAll in Verilator (100 MHz): **44,477,039 cycles, unchanged** -- the
whole-MHz schedule is cycle-identical. `SysFormal`, `jop.io.*`, `jop.core.*`:
250 pass.

**JopSim** reproduced the truncation on purpose (item 189); it now counts
`floor(cycles * inc / mod)`, the accumulator's own count. The JopSim
differential takes `CLK_HZ` (JopSim `-Dclkfreq`, `JopGenGcAppSim clk=`):
`TimerIntTest` at 91,675,834 Hz gives 16/16 lines identical, `rate 92` on both
(the old divider gave 91); CI runs it beside the 100 MHz one.

**Hardware, 2026-12-07: the Wukong, `wukongDdr3Smp 6 Ddr3_366`** (the MIG IP
regenerated for 2727 ps, ui_clk 91.675834 MHz; **timing MET, WNS +0.224 ns,
WHS +0.023 ns**). New `test.UsClockTest` prints `IO_US_CNT` and `IO_CNT` each
time the counter passes another second; the host timestamps the lines. Over
29 s, 31 lines:

| | measured |
|---|---|
| cycles per counted microsecond | **91.6758** (nominal 91.675834; the old divider: 91) |
| the board's clock, `IO_CNT` over host time | 91.7104 MHz |
| `IO_US_CNT` against the host clock | +377 ppm |

The counter is now exact against the clock it runs on. The +377 ppm left is
the CLOCK, not the counter: the design's PLL makes the MIG reference ~400 ppm
high (97.826 against 97.787 MHz, `docs/boards/qmtech-wukong-board.md`), and
`IO_CNT` shows the same. The old divider added +7,400 ppm on top. The MIG IP
was regenerated back for `Ddr3_400` afterwards -- through `wukongDdr3Smp 4
Ddr3_400`: plain `wukongDdr3` names no profile, so it writes no MIG config and
refused against the 366 one (the board doc's restore step now says so).

**Guard:** `SysUsCounterTest`; the 91,675,834 Hz JopSim differential in CI's
`card-table-tests`. `UsClockTest` repeats the board check on any build.

<a id="item-188"></a>

### Item 188 — ~~Timer and interrupt edge cases: a past deadline waits 72 minutes, software interrupt numbers alias, spurious interrupt 0, a lost request~~ — CLOSED 2026-12-07

**Found 2026-12-03** by boundary review B15 ([item 110](#item-110)).
Code verified; the triggers are inferred.

1. **Equality compare.** `timerEqu = usCntReg === timerReg`
   (`Sys.scala:125-127`) fires on equality only, so a deadline written in the
   past fires when the 32-bit µs counter wraps — about 71.6 minutes later.
   `Scheduler.run` guards with `TIM_OFF` (`Scheduler.java:154-158`);
   `RtThreadImpl.startMission` does not: it takes `startTime = now + 10000`
   (`RtThreadImpl.java:365`), busy-waits for every `CMPStart` (`:383-392`), and
   only then writes `IO_TIMER` (`:404`). Core start-up longer than 10 ms leaves
   that core's scheduler dead for 72 minutes. JopSim fires on "past"
   (`IOSimMin.java:230`) and cannot show it.
2. **SWINT aliasing.** The RTL decodes only `log2Up(NUM_INT)` bits
   (`Sys.scala:495`); with three interrupts `wr(4, IO_SWINT)` raises interrupt
   0, the scheduler.
3. **Spurious interrupt 0.** The fetch stage's `intPend` latch outlives the Sys
   flags; `IO_INTCLEARALL` or a mask write while it is set leaves it set, and
   the next enable dispatches `sys_int` with nothing pending: `ack(0)` hits
   nothing, `intNr := 0`, the scheduler runs uninvited
   (`BytecodeFetchStage.scala:406-409`, `Sys.scala:156,203`).
4. **Lost request.** When an ack and a new request for the same source land in
   one cycle, the ack wins (`Sys.scala:167-170`).

3 and 4 are inherited from the VHDL.

**Failing tests first:** write `IO_TIMER = US_CNT - 1` and expect an interrupt
within 1 ms; write 4 to `IO_SWINT` with three sources and expect none; formal
properties in `SysFormal` (it has no timer, priority, ack or mask properties
today) for "no dispatch with nothing pending" and "a request in the ack cycle
is not lost".

**FIXED 2026-12-07.**
1. **Timer** (`Sys`): writing IO_TIMER ARMS a one-shot that fires once the
   counter has reached the deadline (`usCnt - timer >= 0`, signed): a past
   deadline fires at once. A deadline more than 2^31 us ahead counts as passed.
   No more fire at reset or at every wrap.
2. **IO_SWINT** compares the whole number: past the sources, nothing.
3. **Spurious interrupt 0**: `Sys` exports `irqPending` (a source pending now);
   `BytecodeFetchStage` acknowledges only while it holds and drops a latch whose
   request has gone. The pulse/latch interface and its VHDL test vectors stay.
4. **Lost request**: `flag := (flag && !(ack || clearAll)) || req`.

**Tests, red first:** `jop.io.SysInterruptTest` (past deadline, SWINT 3/4/5/7/100,
request in its ack cycle -- red on all three; future deadline fires once, green
before and after); `SysFormal` "a request is never lost" (red, then proven);
`BytecodeFetchStageFormal` "acknowledged only while Sys reports one pending"
(red with the port added and the logic unchanged, then proven). JopSim follows:
`TimerIntTest` now expects `past 1`, `swint5 none`; `jopsim-timer` red on the
old model, green on the new; the differential matches the RTL at 100 MHz and
91,675,834 Hz.

**Regressions:** DoAll in Verilator 44,477,039 cycles (unchanged); JopExcIntSim,
JopInterruptSim, ThreadAll (stack cache) pass; jopsim-* all pass; unit 12 + 771;
formal 152/152.

**Hardware, Wukong `wukongSmp 4`** (timing MET, WNS +0.129 ns): TimerIntTest
prints the RTL's lines (`past 1`, `swint5 none`, `prio 2 1`), SmpGcTest 2/2,
DoAll 3/3.

**Guard:** `SysInterruptTest`; the two formal properties; `jopsim-timer` and the
TimerIntTest differential.

<a id="item-189"></a>

### Item 189 — ~~JopSim does not model the board, and three items' measurements were taken on it~~ — CLOSED 2026-12-07: modelled from the RTL and compared with it in CI

**Found 2026-12-03** by boundary reviews B13, B11 and B15
([item 110](#item-110)). **Run:** DoAll fails under JopSim at its 5th test.

CI's `jopsim-hello` proves only that HelloWorld prints. Nothing compares JopSim
with the RTL (`spinalhdl/src/test` uses `JopSimDefaults`, the Verilator
configuration, not JopSim). Where they differ:

- **Every exception becomes IllegalMonitorStateException.** JopSim enters
  `sys_exc` with `invoke(jjhp+6)` (`JopSim.java:1500-1502`, `case 241`) —
  `JVMHelp.monitorState()`. The microcode moved to `ldi 8` (`except()`) in
  031c1d60 (2026-02-24, `jvm.asm:1384-1388`); JopSim was never updated. DoAll
  prints "Object Static ok" then "ArrayUncaught exception" and exits 0.
  HwExceptionTest T3 passes only because it writes `EXC_MON`.
- **With that fixed (scratch), DoAll fails at test 22, `Except.throw3`**: a
  throw caught one frame down reaches the handler as null. Cause not isolated;
  the hardware passes it.
- **`idiv`/`irem` by zero crash JopSim** with a host `ArithmeticException`
  (`JopSim.java:955, 968`) that its RTS catch does not handle; the hardware
  branches to `f_idiv`/`f_irem` and throws `JVMHelp.ArithExc`.
- **No stack overflow**: a 64K stack with no limit check, so deep recursion
  passes or crashes the host at 64K.
- **Classic GC only**: `IO_CARD_SHIFT` reads 0, so `genActive` is false
  (`GC.java:662`); `IO_ZERO_*`, `IO_GC_HALT`, `IO_ROOT_SEL` writes are ignored
  and `IO_GC_HALTED`, `IO_GC_MUTATOR`, `IO_FPU_CAP`, `IO_SIGNAL`, `IO_LOCK` read
  0. Were `genActive` ever true, `GC.java:2258` would spin forever.
- **Clocks and interrupts**: `IO_US_CNT` is host wall-clock time while
  `IO_CNT` counts simulated cycles; the timer fires on "past" where the RTL
  needs equality ([item 188](#item-188)); priority is reversed (RTL: highest
  index wins, `Sys.scala:183-188`; JopSim: lowest, `IOSimMin.java:236-242`);
  `IO_DEADLINE` stalls JopSim and does nothing on the RTL.
- **Fixed sizes**: `IO_MEM_SIZE` answers 1 MB; the method cache is 4 KB / 16
  blocks (`Cache.java:56`, the hardware default is 8 KB / 64); with
  `-Dcpucnt>1` `monEnter`'s refusal is ignored, so there is no mutual
  exclusion.

**What it corrects in the record.** The bytecode and call counts behind items
[179](#item-179), [54](#item-54) and [55](#item-55) came from JopSim, so they
measure the CLASSIC collector's paths, not the generational one the boards run.
Their application-side counts stand; any GC share in them does not.
*(Re-counted 2026-12-07 under the generational collector, below: there is no
GC share -- the loops never collect -- and every figure stands.)*

**Failing test first:** a CI JopSim run of DoAll that requires its 68 `ok`
lines (red today at test 5); then cases for divide-by-zero caught, and a
`-Dcpucnt=2` lock test. Whether JopSim should model the generational GC, or
the counts should be re-taken on Verilator, is part of this item.

**2026-12-07 — DoAll runs in JopSim, 68/68.** `make -C java jopsim-doall`
(README step 3c, so CI's walk-through runs it) needs DoAll's announced count of
`ok` lines and no "Uncaught exception"; JopSim's exit status is not the
verdict, it exits 0 after an uncaught exception. Red at HEAD: 4 ok of 68. Four
faults, each fixed in turn:

| fault | where | DoAll after |
|---|---|---|
| `sys_exc` invoked `jjhp+6` (`monitorState`), not `jjhp+8` (`except()`) | JopSim | 21 ok, stops at `Except` |
| a throw caught one frame up reached the handler as null | **runtime**, `JVM.f_athrow` | 40 ok, JopSim crashes at `DivZero` |
| `idiv`/`irem` by zero divided on the host | JopSim | 67 ok, `NullPointer` T3 |
| `invokespecial` (private, `<init>`) had no receiver null check | JopSim | **68 ok** |

**The `f_athrow` fault is in the runtime, and only the hardware's register
stack hid it.** On finding a handler it did `Native.setSP(fp+4)` and then
`Native.unlock(0)`. After `setSP` the method's own locals, `t` among them, lie
above SP, and `unlock`'s argument 0 was pushed into exactly `t`'s slot
(traced: `iconst_0` at sp 102 = vp, then `aload_0` read 0). The hardware keeps
the top two stack words in registers A/B, so the 0 never reached stack RAM.
Fixed by unlocking before `setSP`: the same bytecodes, reordered. The interrupt
window is unchanged (after `setSP` only `aload t; areturn` remain, as before;
an interrupt between the unlock and `setSP` lands above this frame).

Hardware-side regressions with the reorder, all in simulation: DoAll 68/68
(`JopJvmTestsBramSim`, 44,477,039 cycles, unchanged), `JopExcIntSim` PASS (item
186: interrupts on after a caught exception), `SpOvAll` 2/2 and `DeepAll` 4/4
on the stack cache (`wukongDdr3` image; cycles unchanged), `JopIhluGcBramSim`
2 cores PASS, `SpOvWrap` PASS. `jopsim-hello` still passes.

**Decided 2026-12-07 by the user: model the generational GC in JopSim** --
it validates the collector, not only counts it -- on the condition (mine)
that the model is written from the RTL and checked against it.

**2026-12-07 — JopSim runs the generational collector, single core, and
prints what the RTL prints.** `IOSimMin` now answers, each from the RTL:

| register / behaviour | from | JopSim |
|---|---|---|
| barrier | `JopCluster` card block | EVERY bus write marks if its word address is in `[lo, hi)` -- `int` stores and the GC's own copies too; scratchpad and I/O do not |
| `IO_CARD_SHIFT`, `IO_CARD_COUNT` | `JopMemoryConfig.cardShift`, `JopCore` | same formula over JopSim's 256K words; COUNT is 32-card WORDS; `-Dcardbudget` (default 16384, 0 = classic) |
| `IO_CARD_DATA`/`IDX`/`CLEAR`/`TENURE_LO`/`HI` | `CardTable` | one table; -1 clears all |
| `IO_ZERO_START`/`END` | `BmbMemoryController` | zeroes at once; marks nothing (the default preset's backend fill bypasses the bus) |
| `IO_GC_HALTED`, `IO_GC_MUTATOR`, `IO_GC_HALT`, `IO_ROOT_SEL` | `Sys` | 1, 0, no-op, no-op -- single-core values |

Without `IO_GC_HALTED` the CLASSIC collector also hung in JopSim, at its first
collection, spinning on a 0 (`MultiArrayGcTest`).

**Tests, red first.** `make -C java jopsim-gc` (README step 3d) requires
"GC: generational" and each app's verdict: `CardMarkTest`, `MultiArrayGcTest`,
and a new `GenBarrierTest`. Red before the model (classic; `CARD FAIL`;
MultiArrayGcTest hung). **With the barrier switched off, `MultiArrayGcTest`
stays GREEN** -- it never stores a young object into a tenured one -- so
`GenBarrierTest` was written to need it: a tenured array is the only path to
young Cells across minor GCs. Barrier off: 1008 of 1024 Cells wrong; on: 0.

**The differential.** `.github/scripts/jopsim-differential.sh Small
GenBarrierTest "GENBARRIER OK"` runs the image in JopSim and in Verilator
(`JopGenGcAppSim`: one core, card table, 1 MB and a 16 KB budget so both have
256K words and 4-word cards) and requires every line to match.
`GenBarrierTest` prints per round the minor-GC count, free memory, nursery and
promoted words, and handles swept, copied and reclaimed -- no times. **All 27
lines identical** (RTL 58.97M cycles). CI runs it in `card-table-tests`.

**2026-12-07 — items 179, 54 and 55 re-counted under the generational
collector: unchanged.** JopSim's per-opcode counts are now printed by
`-Dbcstat=true` (the outlook's section 2 used a scratch copy that printed
them). `LoopKfl`, `LoopUdpIp` and `LoopLift` (`colorlightDbI9PlusSdram`
images) were run to exit under `-Dcardbudget=0` (classic) and the default
(generational). The classic `LoopKfl` run is 12,051,089 bytecodes, the
outlook's own figure, so the old count is reproduced. The generational runs
differ by 230, 450 and 344 bytecodes in 12-23 million, 0.02-0.05 per
iteration, all of it `GC.init` carving the nursery at boot: **the loops never
collect** -- 2-10 `new` and 13-16 `newarray` in a whole run, at startup.
Per iteration, both collectors:

| | Kfl | UdpIp | Lift |
|---|---|---|---|
| bytecodes | 1,205.1 | 2,350.8 | 1,258.3 |
| calls | 22.9 | 38.0 | 12.0 |
| static accesses | 75.3 | 79.1 | 12.1 / 12.0 |
| object field accesses | 0 | 65.0 | 126.0 |
| branches | 203.8 | 212.1 | 149.6 |

The same as the outlook's section 2.1, so the derived figures (simple reads
per iteration, the call share, the statics estimate) stand too. The caveat
"any GC share in them does not" was a possibility, not a finding; there was
none. A workload that allocates in its loop would need GC counted separately.

**2026-12-07 — JopSim's clocks and interrupts are `Sys`'s, and a run that
reads time repeats.** In `IOSimMin`, each from `jop.io.Sys`:

| | was | now (as `Sys`) |
|---|---|---|
| `IO_US_CNT` | host wall clock | simulated cycles through the 8-bit prescaler, `clkFreq/1e6 - 1` reload: ticks every floor(MHz) cycles and wraps above 256 MHz -- item 187 reproduced; `-Dclkfreq`, default 100 MHz (`JopCoreConfig`'s) |
| timer | fired once on "past" | rising edge of `usCnt == timer`, over the microseconds since the last check; a past deadline waits for the wrap (item 188) |
| priority | lowest index | highest index |
| `IO_SWINT` | `1 << val` | `val` cut to `log2Up(NUM_INT)` bits, dropped if `>= NUM_INT` (item 188's aliasing) |
| `IO_INTMASK` | as written | cut to `NUM_INT` bits |
| when taken | every 16th bytecode | every bytecode fetch |
| exception taken | enable untouched | enable cleared (`ackExc`) |
| `IO_DEADLINE` | stalled to the deadline | nothing -- no `Sys` register answers `SYS_BASE + 10` |

**Test, red first.** New `TimerIntTest` prints only what `Sys` DECIDES --
cycles per microsecond over 1000 us, the order of two software interrupts
raised together, where `IO_SWINT` 5 and 3 land, whether a timer 10 us in the
past fires, and that one 300 us ahead fires once and not early -- never a
latency, since JopSim's cycles are an estimate. The RTL (`JopGenGcAppSim`,
2.48M cycles): `rate 100`, `prio 2 1`, `swint5 1`, `swint3 none`, `past 0`,
`future 1 not-early`. JopSim before: `rate 16`/`18` (differing between two
runs), `prio 1 2`, `swint5 none`, `past 1`. `make -C java jopsim-timer`
(README step 3e) runs it twice, requires the runs equal and the RTL's lines;
red on the old JopSim (two runs differ), green now. The differential script
runs it against the RTL in CI too. `jopsim-hello`, `jopsim-doall`,
`jopsim-gc` and `InterruptTest` (`I:TTTTTOK`) still pass.

The differential script also drops blank lines now: the RTL transcript starts
with one, and anchoring on it had matched JopSim's header gap by coincidence.

**2026-12-07 — the stack limit, to the word.** JopSim had a 64K stack and no
limit, so deep recursion ran off the end of its own array. It now raises
EXC_SPOV on the rising edge of the level `sp - 2 >= Const.STACK_LIMIT`, as
`StackStage` and `Sys` do. New `StackLimitTest` climbs to about 40 words below
the limit, then calls `mark()` once per operand of one long expression, each
call a word deeper, printing `Native.getSP()` with inline UART writes -- so the
last line before the report fixes the overflow to a word. Red first: JopSim
crashed (`ArrayIndexOutOfBoundsException: 65536`). **The differential then
found a second fault: every SP JopSim printed was 2 below the RTL's** (`p1a5`..`p1bb`
against `p1a7`..`p1bd`), the overflow at the same point. The microcode boots
with `ldi stack_init; stsp` -- the SP REGISTER is `STACK_OFF` and A and B hold
the top two words, so the Java SP starts at `STACK_OFF + 2`; JopSim started at
`STACK_OFF`, and the RTL compares the register, Java SP - 2, with the limit.
Both fixed: 37 lines identical. On this preset (no stack cache) an overflow is
reported uncaught and ends the program, BY DESIGN (`JVMHelp.except()` drops SP
to `STACK_OFF` for the report), on the board and now in JopSim; `SpOvWrap`
ends the same way in both.

**2026-12-07 — sizes.** The method cache is the hardware default, 8 KB in 64
blocks (was 4 KB / 16), `-Dmcache=<KB>,<blocks>` to override; main memory is
`-Dmemwords` (default 256K words, `JopGenGcAppSim`'s 1 MB, so the differential
compares like with like; the card geometry follows it).

**2026-12-07 — more than one core, as `Ihlu` (the SMP default) and
`JopCluster` have it.** JopSim stepped its cores in cycle lockstep already;
what it lacked:

| | was | now |
|---|---|---|
| locks | one global flag; a refused `monitorenter` was IGNORED | per object, keyed by the reference the microcode hands the lock unit, re-entrant per core; refused: the bytecode retries at the next fetch, the core counts as halted (`lockWait`) |
| GC halt | ignored | a core is halted while waiting for a lock, or while another core's `IO_GC_HALT` is set and it owns no lock (owners drain); halted, it freezes at its next bytecode boundary ("stopped"), clock still running |
| `IO_GC_HALTED` | 1 | every other started core halted AND stopped |
| `IO_GC_MUTATOR` | 0 | cycles with a halt in force and a non-requesting core running (an exempt owner) |
| root port | unanswered | `IO_ROOT_SEL` 22 bits; `IO_ROOT_DATA` answers the target's stack word, its SP register (Java SP - 2), A or B; probe banks (targets 8-15) read 0 |

**Tests, red first.** `SmpGcTest` on 2 cores: before, `STACKROOT ... LOST
(other core's stack is NOT scanned)` -- **yet its summary still said
`SMPGC OK`**, so the check requires both lines, as `JopIhluGcBramSim` does.
New `SmpLockTest`: every core increments one counter `ROUNDS` times inside
`synchronized`, a delay between read and write; exact only under mutual
exclusion. Before: `count 219 want 400`, `SMPLOCK FAIL`. Now `make -C java
jopsim-smp` (README step 3f, ~30 s) passes `SmpGcTest` on 2 and 4 cores (`minors
10 verified 192 errors 0` -- the RTL's 2-core figures) and `SmpLockTest` on 2
and 4. The RTL side is new `JopIhluAppSim` (any app, N cores, IHLU, to its
verdict): `SmpLockTest` `count 400 want 400` on 2 cores, `800` on 4. CI runs it.
JopSim interleaves cores differently from the RTL, so multi-core runs are
compared by verdict, not line for line.

**CLOSED 2026-12-07.** Every gap the item listed is modelled from the RTL or
settled:

| gap (2026-12-03) | now |
|---|---|
| every exception IllegalMonitorStateException; DoAll fails at test 5 | DoAll 68/68 (`jopsim-doall`), four faults fixed, one in the runtime (`f_athrow`) |
| `idiv`/`irem` by zero crash JopSim | to `f_idiv`/`f_irem`, as the microcode |
| no stack overflow | the RTL's limit, to the word, and its boot SP |
| classic GC only | the generational collector, matched to the RTL line for line |
| clocks and interrupts | `Sys`'s, and a run that reads time repeats |
| fixed sizes | the hardware's method cache; memory a parameter |
| `cpucnt>1`: no mutual exclusion | per-object locks, GC halt, root port |
| the counts behind 179, 54, 55 | re-taken under the generational collector: unchanged |

**What JopSim does not model, by decision:**
- **Timing.** Its cycle counts are `bcTiming` estimates; the card-table clear
  and the zero-fill complete at once where the RTL stalls the next access. JopSim
  is checked on what the hardware DECIDES; timing questions go to Verilator.
- **The stack cache.** JopSim models the plain stack RAM; stack-cache presets'
  spill behaviour is the RTL's alone (their `Const.STACK_LIMIT` is still used).
- **CmpSync** (halts every non-owner while any lock is held), Ihlu's table
  capacity and FIFO hand-over order, and the probe banks (read 0).
- **Cores before `IO_SIGNAL`** do not run in JopSim; the RTL's spin in boot code.

**Guard:**
- `make -C java jopsim-doall`, `jopsim-gc`, `jopsim-timer`, `jopsim-smp` (README
  steps 3c-3f, run by CI's walk-through), each proved red on the JopSim before
  its fix.
- `.github/scripts/jopsim-differential.sh` for `GenBarrierTest`, `TimerIntTest`
  and `StackLimitTest` against `JopGenGcAppSim`, and `JopIhluAppSim`
  `SmpLockTest` on 2 and 4 cores -- CI's `card-table-tests` job. The
  differential was proved red with JopSim's barrier switched off.

<a id="item-190"></a>

### Item 190 — ~~The hardware float/double units flush subnormals to zero; Java requires gradual underflow~~ — CLOSED 2026-12-06: fixed, red then green in unit tests and simulation, and DoAll 3/3 on the Wukong

**Found 2026-12-03** by boundary review B14 ([item 110](#item-110)).
**Verified in Verilator.** **Decided 2026-12-03 by the user: the hardware
must compute what Java requires**, not document flush-to-zero as a difference
between presets.

The flush is intended in the source (`FloatComputeUnit.scala:18,112,692`,
`DoubleComputeUnit.scala:715,753,896`), but it changes what a program
computes, and the software path is exact, so the answer depends on the preset:

- `fcmpl(Float.MIN_VALUE, 0f)` gives 0 in hardware, 1 in Java, `fcmp_sw` and
  `SoftFloat32.cmp` — so `fcmpl -> hw` and `fcmpl -> mc` branch differently.
- `Float.MIN_NORMAL * 0.5f` gives 0 (Java `0x00400000`); subnormal ÷
  subnormal gives NaN (treated as 0/0); `(double)Float.MIN_VALUE` and `d2f`
  into the subnormal range give 0.
- About 60 % of fdiv/fmul/ddiv/dmul cases with a subnormal disagree; dcmp is
  wrong on 309 of 2,637.

A second, software-only finding: **software `fcmpl`/`fcmpg`/`dcmp*` push the
raw difference, not −1/0/1** (`SoftFloat32.java:240,247`; `fcmpl(0, 1.0f)`
pushes `0xC0800000`). javac's code only tests the sign, so nothing breaks
today, but it violates the JVM specification and is the default `fcmpl`.

**Failing tests first:** unit-test cases for each line above, and the random
differential of [item 184](#item-184) extended to subnormal operands; a JvmTests
case for `fcmpl` returning exactly −1/0/1. The cost in LUTs and Fmax of
denormal handling must be measured per preset before and after.

**FIXED 2026-12-06** (`d1eaf126`) — red then green in the unit tests and in
simulation, and on the Wukong.

**The fix.**
- **Subnormal operands** are normalised on unpack (`unpackFloat`,
  `unpackDouble`): leading-zero count, shift, exponent `-126 - lz` (down to
  -149) or `-1022 - lz` (down to -1074). Every operation then sees a hidden
  bit; fcmp/dcmp compare them correctly with no change.
- **Results below the normal range**: ROUND first shifts the significand right
  into the subnormal range (exponent -126 / -1022; -126 for `d2f`), the bits
  shifted out joining sticky, and rounds on the next cycle; a result with that
  exponent and no hidden bit packs with exponent field 0, and one that rounds
  up into the hidden bit is the smallest normal. Only an underflowing result
  pays the cycle.
- `f2d` normalises a subnormal float into a normal double; `d2f` no longer
  flushes below the float range, and the bits the shift moves below its round
  bit count as sticky (a near-tie case caught that hole in my own first
  version: 2.5 ulp + e rounded to 2, not 3).
- `x + 0` returns x's own bits instead of re-packing the unpacked value.
- `SoftFloat32.cmp` returns -1/0/1 (`float_cmpl(1.0f, 2.0f)` was
  `-8388608`). `SoftFloat64.cmp` already did.

**A worse bug, found on the way.** A one-off 120,000-pair run of the new
differential failed on `0x0057C000 - 0x0057C062`: ADD_NORM normalised a
cancellation with `resExp - shAmt.asSInt.resize(n)`, reading the 5-bit (6-bit
for double) left-shift count as SIGNED, so a shift of 16 (32) or more moved
the exponent UP. **On every hardware-float preset, `(1 + 2^-23) - 1` gave
512.0 and the double `(1 + 2^-32) - 1` gave 4294967296.0.** Item 184's
differential and DoAll missed it: random pairs almost never agree in their top
16 bits. Fixed by widening first; the 184 differentials now draw nearly equal
pairs a third of the time (red with the old count: fsub 652 of 6,000, dsub 412
of 3,000), and `sub_massive_cancellation` pins it.

**The tests.** Each unit test gains "subnormal_cases" (the record's lines
above), "subnormal_differential_against_jvm" (operands subnormal, small, near 1
and large, every op including the compares; for double also `d2f` into the
float subnormal range and `f2d` of subnormal floats) and
"sub_massive_cancellation". `mul_underflow_to_zero` asserted flush-to-zero
(`1e-20f * 1e-20f == 0`) and now asserts Java's subnormal; the double
`1e-200 * 1e-200` really is 0 and stays. DoAll's FloatTest and DoubleArith
gain subnormal, cancellation and software-`fcmp` cases.

| | before | after |
|---|---|---|
| float subnormal differential, 6,000 pairs | fadd 1,787, fsub 1,787, fmul 1,482, fdiv 2,763, fcmpl/fcmpg 957 wrong | none wrong |
| double subnormal differential, 3,000 pairs | dadd/dsub 746, dmul 497, ddiv 1,298, dcmpl/dcmpg 321, d2f 408, f2d 1,486 wrong | none wrong |
| one-off run, other seeds: all four differentials, 120,000 float / 60,000 double pairs each | | none wrong |
| DoAll, `JopDcuCacheSim` (all compute units) | 66/68: FloatTest, DoubleArith | 68/68 |
| DoAll, `JopJvmTestsBramSim` (software float) | 67/68: FloatTest (the fcmp value) | 68/68 |
| DoAll, `JopJvmTestsMcFallbackSim` | | 68/68 |

**Cost, measured** (`wukongSdrAllCu`, post-route, same flow; item 184's build
as the before):

| | before | after |
|---|---|---|
| `FloatComputeUnit` LUTs / registers | 1,488 / 441 | 1,767 / 441 (+279 LUTs, +19 %) |
| `DoubleComputeUnit` LUTs / registers | 4,213 / 1,076 | 5,071 / 1,406 (+858 LUTs, +20 %) |
| design LUTs / registers | 13,387 / 7,505 | 14,546 / 7,832 (+8.7 % LUTs) |
| WNS / WHS | +0.012 / +0.066 ns | +0.004 / +0.054 ns |

The worst path is the microcode fetch both times (`fetch/ir_reg` -> the ROM
address), not a compute unit; the 8 ps is placement noise on that path.
Reports: `build/item190-hw/{before,after}/` (gitignored).

**Hardware, 2026-12-06.** `hw_verify wukongSdrAllCu JvmTests/DoAll`: 3/3,
68/68 each, timing MET (`build/item190-hw/doall-fix.txt`).

**Not covered:** the other hardware-float presets (`ep4cgx150HwFloat`, whose
probe is in use elsewhere; `wukongDual`, `wukongDdr3Fcu`, `wukongFull`), which
share these units and should now be rebuilt; none was timed here.

**Guard:** the unit tests above in CI's `jop.core.*` suite, and DoAll's
FloatTest and DoubleArith on every DoAll sim.

<a id="item-191"></a>

### Item 191 — ~~The microcode toolchain fails silently~~ — CLOSED 2026-12-08: Jopa refuses what it cannot assemble and writes nothing on an error; the disassembler, the decode stage and the jump table are held to it

**Found 2026-12-03** by boundary review B12 ([item 110](#item-110)). **No live
defect**: every generated ROM and jump table checked agrees end to end. What
is missing is any failure when they would not.

- **Unknown words are dropped.** `Jopa.java:197-202` turns an unknown word into
  `symVal`: a line with no recognised mnemonic emits nothing. In scratch,
  `ldmm 3` and `dupp` produced no ROM word, `ld0 5` assembled as `0e8`, and
  `add pop` as `add`.
- **Missing special labels become 0.** `Jopa.java:404-424` defaults
  `sys_int`, `sys_exc` and `sys_noim` to 0; only `sysGcStopAddr` has a
  `require` (`JumpTable.scala:24`). Unmapped bytecodes default to `noim`, so a
  missing `sys_noim` sends all of them to address 0.
- **Duplicate labels are not detected** (`Jopa.java:304-306`, last wins), and
  any internal label that spells a bytecode name becomes its handler.
- **Outputs are written before the failure** (`Jopa.java:777-779`):
  `rom.mif`, `mem_rom.dat` and `JumpTableData.scala` exist after an undefined
  label, and sbt compiles them.
- **The disassembler has drifted.** `MicrocodeNames.scala` lists `sthw` at
  0x040 (it is 0x140-0x17F, `Instruction.java:173`), calls `ldop` `ldmul`, and
  lacks `lddsp`, `lddsph`, `stop` and `dspmul`; `DecodeStage.scala:42,553,808`
  still decodes a stale STHW at 0x040 that Jopa never emits.
- **Jopa's own table checks are commented out** (`Instruction.java:403-405`).
- **`asm/Makefile:50,58,68` runs `sed -i '1,35d'`**, assuming gcc's
  `stdc-predef.h` preamble is exactly 35 lines.
- **Serial and flash jump tables are never resolved in a test**
  (`JumpTableResolutionTest:66` uses the superset table; the build uses
  `sys.baseJumpTable`).

**Failing tests first:** Jopa on a one-line `foo` must exit non-zero; two
`iadd:` labels must exit non-zero; an undefined label must leave no outputs;
the `require` extended to all four special addresses, tested on serial and
flash; `MicrocodeNames.nameOf` equal to Jopa's name for every
`Instruction.imap` code.

**Closed 2026-12-08 — the assembler refuses what it cannot assemble, and
everything that restates its table is held to it.** The generated microcode is
unchanged.

- **Jopa checks each line (`Jopa.checkLine`).** It now refuses:
  - a word that is no instruction (`foo`, `dupp`, `ldmm 3`);
  - an operand given to an instruction that takes none (`ld0 5`, `add a`);
  - an instruction that needs an operand and has none (a bare `ldi`);
  - two instructions on one line (`add pop`).

  The message names the line.
- **It refuses a second handler for one bytecode** (two `iadd:`). The last one
  used to win. A label that SPELLS a bytecode name still becomes that
  bytecode's handler, because that is the syntax; the duplicate check now
  catches it if the bytecode already has a handler.
- **It refuses a source without `sys_noim`, `sys_int`, `sys_exc` or
  `sys_gcstop`.** Each used to become address 0, the boot code.
- **It writes nothing unless the whole source assembles.** `rom.mif`,
  `mem_rom.dat`, `ram.mif`, `mem_ram.dat` and the jump table are built in
  memory and written at the end. On an error, Jopa deletes any outputs an
  earlier run left, prints "no output written" and exits 1. "Too many
  constants" is an ordinary error now, not an exit part-way through.
- **The instruction table checks itself on every run
  (`Instruction.checkTable`).** It checks that:
  - no 10-bit word is claimed twice, operands included;
  - an opcode leaves its operand bits clear;
  - there is one stack effect per `ir[9:6]` group;
  - no name is used twice.

  These checks existed only in `printTable`/`printVhdl`, whose calls are
  commented out. Proved red by two scratch edits: `lddsph` moved onto
  `lddsp`'s word ("word 0x8 is both lddsp and lddsph"), and `dspmul` made a
  push ("dspmul is PUSH in group 0x4, which is NOP").
- **`asm/Makefile` passes `-nostdinc`** instead of `sed -i '1,35d'`. gcc no
  longer includes `stdc-predef.h`, so there is no preamble to cut. Its output
  equals the old one byte for byte on this gcc, and it no longer depends on
  that preamble being 35 lines on any other.
- **The disassembler agrees with Jopa** (`MicrocodeNames`):
  - `sthw` moved from 0x040 to 0x140-0x17F;
  - `ldmul` renamed `ldop`;
  - `lddsp`, `lddsph`, `stop` and `dspmul` added.
- **The decode stage no longer decodes an `sthw` at 0x040.**
  `MmuInstructions.STHW`, the `hwWr` register, its output and the `HW_WR`
  payload are gone; nothing read them. `docs/architecture/compute-unit-design.md`
  had recorded the `hwWr` decode as removed in March, which was wrong, and now
  says so. The 0x0E1 row is commented `ldop`. `decode.json` lost its `stmul`
  vector (58 vectors), and `ldmul_instruction` is now `ldop_instruction`.
- **The jump table refuses all four special addresses at 0**, not only
  `sys_gcstop`, and names the one missing.
- **The serial and flash jump tables are resolved in a test.**
  `JumpTableResolutionTest` resolves every preset against all three tables.
  JopTop builds a board with `sys.baseJumpTable`, which the existing test never
  used. This is coverage, not a defect: it passed first time.

Guard: `.github/scripts/check-microcode-toolchain.sh` and `MicrocodeToolchainTest`.

- **`.github/scripts/check-microcode-toolchain.sh`** runs in CI's
  `build-microcode` job, which has the JDK and builds `jopa.jar`. It has 15
  checks:
  - a control source that must assemble;
  - nine bad lines, each required to give its own message and leave no file
    behind;
  - four sources, each lacking one special handler;
  - the Makefile's preprocessor runs.

  All 14 refusal checks and the Makefile check were red on HEAD 872ad97d.
  In 13 of the refusal cases Jopa said nothing and exited 0. With the
  undefined label it exited 1 but left all five outputs.
- **`MicrocodeToolchainTest`** (in `jop.pipeline`, so it runs with the unit
  tests) parses `Instruction.java` and checks that:
  - `MicrocodeNames` names every word Jopa can emit as Jopa does, and nothing
    else. It was red on 69 words and the extra 0x040.
  - each named exact-opcode row of `DecodeStage` is Jopa's instruction at that
    word. It was red on 0x040 `sthw` and 0x0E1 `ldmul`.
  - a jump table refuses each special address at 0. It was red: only
    `sys_gcstop` was refused.
  - each boot mode's table has four distinct, non-zero special addresses. This
    was green.

**Evidence.**

- **The microcode is byte-identical:** `jvm.asm` (preprocessed), `rom.mif`,
  `ram.mif`, `mem_rom.dat`, `mem_ram.dat` and the jump table in all three
  variants. The real source trips none of the new checks, and nor does
  `flash-alchitry`.
- **The `ep4cgx150Serial` Verilog**, normalised for line-number names, differs
  only in three places:
  - the removed `io_hwWr` port and its register;
  - the empty 0x040 row;
  - `4'b1110` (stmwdf), written explicitly where it had been the MMU case's
    `default`.

  The ROM and jump-table `.bin` files are identical.
- **Simulations, all at item 138's cycle counts to the cycle:** DoAll 68/68
  at 44,477,152 cycles, DeepAll 4/4 (wukongDdr3, stack cache) at 4,247,474,
  `JopIhluGcBramSim` 2 cores verified=192 at 23,009,541. JopSim ran HelloWorld
  and DoAll 68/68.
- **Suites:** unit 792 (787 + 5 new in `MicrocodeToolchainTest` + 1 new
  resolution test - 1 dropped decode vector), formal 152, `make check-build`,
  and the toolchain guard.

**Not done here:** item 192's `sthw` operation numbers (`sthw 32/37/34…` with
the meaning in comments) are a restated-constant problem and stay with 192.


<a id="item-192"></a>

### Item 192 — ~~Facts restated across languages with nothing tying the copies, and the coverage the round found missing~~ — CLOSED 2026-12-08: one definition for each, every side held to it; the coverage written found a full IHLU lock table silently ignored, and three defects behind it

**Found 2026-12-03** by every review of the round B10-B16
([item 110](#item-110)). Each copy agrees TODAY — verified against generated
`Const.java` files and elaborated Verilog — so nothing is broken; each is a
divergence nobody would see.

**Restated constants**
- GC sub-addresses: `Sys.scala` decodes `is(3)`, `is(8)`, `is(13)`, `is(14)`
  (`:452-453, 477, 523, 525`); `ConstGenerator.scala:368, 394, 404, 426-427`
  restates them as `SYS_BASE + n`; `JopIoSpace` names only 0-7 and 15;
  `jvm.asm:186-188` restates `io_lock`, `io_cpu_id`, `io_signal`.
- Card sub-addresses: `JopCluster.scala:654-668` and `JopCore.scala:401-403`
  use literals instead of `JopIoSpace.CARD_*`; `CardTableTestWiring.scala:49-63`
  is a hand copy of the cluster's wiring, so single-core sims test the copy.
- Exception codes and register: `ConstGenerator.scala:313-323`,
  `jvm.asm:176,181-183`, `BmbMemoryController.scala:645/1106/1111/1348`,
  `Sys.scala:533`; JopSim hardcodes `SYS_EXC = 0xf1`.
- `sthw` operation numbers: `jvm.asm` writes `sthw 32/37/34…` with the meaning
  only in comments; the compute units match `io.op === n` literals.
- `IO_DEADLINE` (SYS+10) has no RTL behind it.
- `EXC_DIVZ` (8) and `EXC_ROLLBACK` (4) have no producer; `EXC_MON` (5) means
  "Ihlu lock table full"; any other code reaches a silent `for(;;)` at
  `JVMHelp.java:192`.

**Coverage gaps**
- `IhluFormal` lacks the three halt properties `CmpSyncFormal` proves
  (`:162, 199, 234`) though Ihlu is the copy the boards run; `haltViolated`
  and `gcHaltActive` appear in no Ihlu test.
- `IO_GC_MUTATOR` is blind to a halted core that still executes
  (`someoneRunning` ignores `stopped` and `stackFlushed`).
- `SysFormal` does not check "write 13 → `gcHalt`" or "read 8 →
  `othersHalted`".
- No test of `aastore`, `arraycopy` or `putstatic` storing a young reference
  into tenured memory across a minor GC (`putfield` only). `arraycopy` is covered since 2026-12-05 by `SmpArrayCopy` ([item 182](#item-182)): young references copied into a promoted `Object[]` survive the next minors.
- Nothing asserts an interrupt raised during a GC stop is taken after release
  (`BytecodeFetchStageFormal.scala:268-270` checks only that it is not taken
  during it); `JopInterruptSim`, `ThreadAll`, `IntHandlerGcTest` are not in CI.
- `EXC_MON` from the microcode path, and `ldiv`/`lrem` by zero, are untested.

**What to build:** a test that parses `jvm.asm`'s `io_*`/`exc_*` constants
and requires them equal to what `ConstGenerator` emits; named `JopIoSpace`
constants used by `Sys`, `JopCluster`, `JopCore` and `ConstGenerator` alike;
the three Ihlu properties, each proved red; and the missing cases above, each
seen to fail first where the code it guards can be broken.

**Closed 2026-12-08 — each restated fact has one definition that every side
is held to, and the missing coverage is written. Writing it found three
defects on the lock-table-full path and one blind spot in the halt counter.**

**Restated constants** (part 1, commit 2ce49426)

- **Sys's register map is `JopIoSpace.SysRd`/`SysWr`**, both directions.
  - Sys decodes those names.
  - ConstGenerator writes them.
  - `asm/src/io.inc`, generated from `JopIoSpace.asmInclude`, is the
    microcode's copy. It replaces `jvm.asm`'s negative numbers, the boot
    device's aliases among them.

  The old named addresses had `SYS_TIMER` on `IO_SWINT`'s sub-address.
  `monitorexit` wrote the unlock register through a symbol named
  `io_cpu_id` (the same address, read side); it now writes `io_unlock`.
- **The exception codes are `ExcCode`.** Sys, the memory controller,
  Const.java and `io.inc` take them from it.
  - `EXC_DIVZ` and `EXC_ROLLBACK` had no producer and are gone.
  - `IO_DEADLINE` had no register behind it and is gone too.
  - `JVMHelp.handleException` names an unknown code where it parked in
    silence.
  - JopSim takes `sys_int`/`sys_exc` from JopInstr.
- **The card registers are `JopIoSpace.CardReg`.** `CardTable.snoop` and
  `CardTable.control` are the one copy of the table's wiring. `JopCluster`
  and `CardTableTestWiring` both call them; the single-core harness had a
  hand copy, so the single-core sims tested the copy.
- **The `sthw` operations are `jop.core.CuOp`.** The four units decode its
  names, and `jvm.asm` writes `sthw CU_LMUL` from `asm/src/cu.inc` where it
  wrote `sthw 34` with the meaning in a comment.
- Evidence for part 1:
  - The microcode's ROM, RAM and jump-table data are identical in all three
    variants.
  - The `ep4cgx150Serial` and `wukongDdr3AllCu` Verilog is identical once
    line-number names are normalised.
  - DoAll, DeepAll and IHLU GC ran at item 191's cycle counts exactly.

**Coverage, and what it found** (part 2)

- **Ihlu never reported a full lock table.** The table-full branch set
  `statusReg`, and the end of `EXECUTE` cleared it in the same cycle, so the
  clear won.
  - A 33rd lock was silently not granted.
  - The core ran on as if it held the lock, so mutual exclusion was gone.
  - Its `monitorexit` found no slot and was ignored.
  - `EXC_MON` was never raised.

  The clear now comes first.
- **The `IllegalMonitorStateException` for a full table could not be
  thrown.** `f_athrow` began with `Native.lock(0)`, which under Ihlu needs a
  slot of its own, so the throw raised `EXC_MON` again and recursed. Under
  CmpSync the same lock stopped every other core for the length of an
  unwind. `f_athrow` now holds interrupts through `IO_INT_HOLD` and releases
  the hold where it ends when `RAM_LOCKCNT` is 0. That is the effect the
  lock pair had on the hold (item 186), without the lock.
  `JopExcIntSim` and the ExcIntTest differential still pass.
- **A failed `monitorenter` kept its lock count.** The exception is located
  at the `monitorenter`, before the `synchronized` block's handler range, so
  no `monitorexit` undoes it. The microcode now uncounts it before raising
  `EXC_MON`; each failure had left the count, and the interrupt hold it
  gates, one high. `Const.RAM_LOCKCNT` is new; `ClassLayoutTest` holds it to
  Jopa's variable order.
- **The halt-violation counter (`IO_GC_MUTATOR`) missed a halted core that
  had not yet stopped.** `halted` means only that the core will freeze at its
  next microcode wait (item 165). `someoneRunning` now counts a core unless
  it is halted AND stopped, in Ihlu and CmpSync. `GC.haltDeltaMax` is
  unaffected: it is read after `othersHalted`, when every core has stopped.
- **Ihlu's "lock owner exempt from gcHalt" property was vacuous.** It assumed
  no lock request was ever made, so no core ever owned a lock. It is replaced
  by a scenario in which core 1 takes a lock, the property asserts that it
  owns it, and core 0 then halts.
- **Already covered or already written:**
  - `aastore` into tenure was covered by `GenBarrierTest` (item 189).
  - `arraycopy` was covered by `SmpArrayCopy` (item 182).

**Guards.**

- `IoSpaceTest` (9) and `ComputeUnitOpTest` (3). All 12 were red against the
  unconverted consumers.
- `IhluFormal`, with the vacuous property removed and 8 new:
  - a lock owner runs through a halt;
  - `haltViolated` while it does, and LOW when the halt is honoured;
  - `othersHalted` FALSE while it does;
  - `haltViolated` while a halted core has not stopped;
  - `gcHaltActive`;
  - a full table is reported, and not while a slot is free.
- `CmpSyncFormal` +1 (halted but not stopped).
- `SysFormal` +2: a write to `IO_GC_HALT` drives the request; a read of
  `IO_GC_HALTED` returns `othersHalted`.
- `BytecodeFetchStageFormal` +1: an interrupt raised during a GC stop is
  taken at the first fetch after it.
- `LockTableFull` (`java/apps/Small`, RTL, 2 cores, in CI).
- `GenBarrierTest` + `putfield` and `putstatic`.
- `DivZero` + `ldiv` and `lrem`.
- New in CI:
  - `LockTableFull`;
  - `JopInterruptSim` (~5.4M cycles);
  - ThreadAll through `JopGenGcAppSim` (~5.8M cycles);
  - `IntHandlerGcTest` in JopSim. It needs ~175M cycles, about half an hour
    of RTL, and JopSim's collector and interrupts are held to the RTL by the
    differentials.

**Red first.**

- The defect properties were red on the unfixed code:
  - Ihlu's full table;
  - halted-but-not-stopped, in Ihlu and CmpSync.
- `LockTableFull` failed at each stage:
  - With HEAD's Ihlu: forty nested locks, no exception (`locks taken: -1`).
  - With only Ihlu fixed: it hung, recursing in `f_athrow`.
  - With `f_athrow` fixed as well: the lock count was left at 2.
  - With all three: OK.
- Every property that passed on first run was shown red by a scratch break
  of the code it guards:
  - the owner exemption removed (2 properties);
  - `violated` tied low;
  - `violated` tied to the request;
  - `gcHaltActive` including the core's own request;
  - `IO_GC_HALT` writing the wrong bit;
  - `IO_GC_HALTED` reading `halted`;
  - the stop dropping the interrupt latch;
  - status raised on an allocation.
- The Java cases were broken in JopSim:
  - `putfield` failed with no card scan (`field 16`);
  - `putstatic` failed with the static roots skipped after the first two
    minor GCs (`static 15`). Both stores moved into a helper method for this:
    from `main`'s frame a stale operand-stack slot kept the new `Cell` alive
    through the conservative stack scan;
  - `ldiv` and `lrem` without their zero check took DoAll to 67/68 each.

**Evidence.**

- The microcode's ROM changed only in `monitorenter`'s failure path.
- Simulations:
  - DoAll 68/68 at 44,477,651 cycles. That is 499 more than before, from
    `f_athrow`'s I/O write and RAM read in place of the monitor microcode.
  - DeepAll 4/4 at 4,247,474.
  - `JopIhluGcBramSim` 2 cores, verified=192, at 23,007,867.
  - JopCardMarkSim, JopExcIntSim, LockTableFull.
  - SmpLockTest on 2 and 4 cores.
- JopSim:
  - the GenBarrierTest, ExcIntTest and TimerIntTest differentials;
  - JopSim HelloWorld and DoAll 68/68.
- Suites: unit 804, formal 163, `make check-build`, and the microcode guard.
- Ihlu's and CmpSync's halt counter now takes `stopped` into a registered
  path. No board timing was rerun for it.

Guard: `IoSpaceTest`, `ComputeUnitOpTest`, the new `IhluFormal`,
`CmpSyncFormal`, `SysFormal` and `BytecodeFetchStageFormal` properties,
`LockTableFull` in CI.

**On hardware, 2026-12-08, at bd3ea8c2.** This covers this item and the
items closed after it: 121, 122, 124-126, 75, 102 and 104-107. Each board was
cold-built in its own clone, then programmed and judged by `hw_verify` one
board at a time.

| board | build | DoAll | `SmpGcTest` (all cores) |
|---|---|---|---|
| Colorlight i5, `colorlightDbI5Sdram` | MET, 51.04 MHz post-route against 40 | 68/68 | -- |
| A-E115FB, `ae115fbDdr2Smp 2` | MET at seed 4: setup +0.158, hold +0.101 ns, all corners | 68/68 | `SMPGC OK`, 192 verified, `haltLeak 0` every round |
| Wukong DDR3, `wukongSmp 4` | MET, WNS +0.000, WHS +0.043 ns | 68/68 | `SMPGC OK`, 192 verified, `haltLeak 0` every round |

- **The A-E115FB 2-core still needs a fitter seed.** On the same path as item
  197's sweep, core 1's `BmbMemoryController.addrReg` into
  `LruCacheCore.cmdFifo`, the slack was:
  - default seed: -0.159 ns;
  - seed 5, which was +0.140 on 2026-12-06: -0.611 ns;
  - seed 3: -0.291 ns;
  - seed 4: +0.158 ns.

  No node from this item's Ihlu or halt-counter changes is among the worst
  paths.
- **The Wukong 4-core met timing with no margin:** WNS +0.000 ns, against
  +0.016 on 2026-12-06.
- **Item 124 held on a real fit.** The A-E115FB's map report shows Quartus
  loading this clone's own `build/microcode/serial/rom.mif` and `ram.mif`,
  with no SEARCH_PATH in the project.
- **`haltLeak` stayed 0 on both SMP boards.** The halt counter now counts a
  halted core that has not yet stopped, and does not fire across a
  collection.


<a id="item-193"></a>

### Item 193 — ~~A stack-cache freeze let three registers move under the instruction it held: a halted core took a wild branch, read the wrong local, or would push the wrong constant~~ — CLOSED 2026-12-04: fixed, red then green in simulation, and a Wukong A/B of 0/20 against 20/20

**Found 2026-12-04** while verifying [item 181](#item-181), as "core 1's locals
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

<a id="item-194"></a>

### Item 194 — ~~`System.arraycopy` treats a `long[]`/`double[]` element as one word~~ — CLOSED 2026-12-06: fixed, red then green in simulation

**Found 2026-12-05** while fixing [item 182](#item-182).
**Inferred from the code; not run.**

`GC.newArray` (`GC.java:2633-2641`) gives a `long[]` (type 11) or `double[]`
(type 7) two words per element (`size <<= 1`), and stores the length in the
handle in ELEMENTS. `System.arraycopy` checks bounds against that element
length, then copies `length` WORDS starting at word offsets `srcOffset` and
`dstOffset`. For `arraycopy(a, i, b, j, n)` on longs it therefore copies the
first half of the words it should, starting at element `i/2` (and, for an odd
`i`, at the low word of one element), into the wrong slots of `b`. No bounds
error is raised, and nothing in the result says the copy is wrong.

The runtime itself does not call it on longs: `Arrays.copyOf(long[])` and
`copyOfRange` loop element by element (`Arrays.java:2890`, `:3202`). Any
application that `arraycopy`s a `long[]` or `double[]` gets the wrong data.
DoAll and JvmTests have no such case.

**Failing test first:** a JvmTests case that copies a `long[]` and a `double[]`
(an odd offset, an overlapping move within one array, and a whole-array copy)
and compares every element. The fix: read the type from the handle
(`GC.OFF_TYPE`) and double the offsets and the length for types 7 and 11, inside
the same per-chunk locking item 182 added.

**FIXED 2026-12-06** — the analysis above was right, and the red run shows it.

**The type code, checked first.** `newarray` passes the bytecode's atype operand
unchanged (`jvm.asm` → `JVM.f_newarray(count, type)` → `JVMHelp.newArrayDesc`
→ `GC.newArray(size, type)`), and all three allocation paths (scopes,
generational `newArrayGen`, classic) write that `type` to `OFF_TYPE`. So a
`long[]` handle holds 11 and a `double[]` 7; `multianewarray`'s inner primitive
arrays get the same codes (`JVM.java` ~933). Reference arrays are 1, objects 0.

**The test.** `jvm.SystemCopy` (already in DoAll, so the count stays 68) gained
`testLong` and `testDouble`. Every value has different high and low words
(`long`: `(0x1100+i) << 32 | (0x7700+i)`; `double`: `i*7 + 0.1`). Each type
runs four cases on 100-element arrays (over the 64-word chunk), and every case
runs whatever the others say, printing its first wrong index: a whole-array
copy; `arraycopy(a, 3, b, 1, 5)` into a fresh `b[10]`, checking the untouched
elements stay 0; an overlapping move down, `arraycopy(a, 3, a, 0, 97)` (copied
ascending); and an overlapping move up, `arraycopy(a, 0, a, 3, 97)` (copied
descending, chunks from the top).

**Red** (HEAD's `System.java`, `JopJvmTestsBramSim`, `ep4cgx150Serial`):

```
SystemCopy: long whole wrong at 50
SystemCopy: long odd wrong at 0
SystemCopy: long fwd wrong at 0
SystemCopy: long bwd wrong at 1
SystemCopy: double whole wrong at 50
SystemCopy: double odd wrong at 0
SystemCopy: double fwd wrong at 0
SystemCopy: double bwd wrong at 1
FAIL: 67 ok of 68 tests, 1 fail, 0 uncaught
```

As predicted: 100 words is 50 elements, and the odd copy writes element 0's
second word.

**Green** (the fix): `SystemCopy ok`, `PASS: 68 ok of 68 tests`.

**The fix** (`System.java`). After the bounds check, which stays in elements
against the handle's element length, `arraycopy` reads `OFF_TYPE` from both
handles; when they are equal and 7 or 11 it doubles `srcOffset`, `dstOffset` and
`length`, and everything after counts words: the chunk loop, the backward
choice (`srcOffset < dstOffset` is unchanged by doubling) and `copyChunk`.
`COPY_CHUNK` (64) is now words. Since it and the doubled length are even, every
chunk boundary, forward or backward, falls between two elements, so no element
is split across a lock release. (A split would only let another core see a
torn long between chunks, which Java allows for a non-volatile long anyway; the
data pointers are re-read per chunk, so it would not misplace data.)

Both handles must agree because a string constant's `char[]` handle, as
JOPizer's `StringInfo` lays it out, has the string's first character where
`OFF_TYPE` would be (it has no type word): a constant starting with `\u0007` or
`\u000b` would read as a wide array on its own. A legal wide copy has the same
type at both ends; a mismatched one is an `ArrayStoreException` in Java, which
this `arraycopy` still does not raise (unchanged).

**Regressions, fixed runtime:** `JopJvmTestsBramSim` 68/68 (above);
`JopSmpArrayCopySim` PASS (`n 32 minors 24 rounds 8 copies 56 overlapped 0 bad 0`, `SMPARRAYCOPY OK.`).

**Not covered:** no hardware run (the change is pure Java and the sim runs the
same image a board would); a long/double `arraycopy` across a collection, which
takes item 182's per-chunk lock like any other.

**Guard:** `jvm.SystemCopy` in DoAll, which CI's `JopJvmTestsBramSim` baseline
and every other DoAll sim run.

<a id="item-195"></a>

### Item 195 — ~~A stack access past the spill region raises spOv, then the program hangs instead of throwing~~ — CLOSED 2026-12-07: the exception was taken one bytecode late

**Found 2026-12-06** while closing [item 185](#item-185). **Seen in
simulation; cause not looked into.**

On a stack-cache core an AR-addressed stack access (`Native.rdIntMem`,
`Native.wrIntMem`: `star` then `ldmi`/`stmi`) past the core's spill region
raises `arFault`, ORed into `spOv` (item 133), which `Sys` turns into
EXC_SPOV. `StackCacheArAccessTest` shows the fault is raised and that the
access reaches no memory. But in the whole machine the exception never arrives
as a StackOverflowError: `jvm.StackOverflowTwice` with only
`try { Native.rdIntMem(60000); } catch (StackOverflowError e) {...}`, and no
stack overflow before it, prints its name and then nothing on
`JopJvmTestsStackCacheBramSim` (`wukongDdr3` image, item 185's fixed RTL and
runtime): 20M cycles, max SP 169, no verdict. With an overflow caught first,
the same access instead ran SP up to 65,091.

**Who is hit:** only code that reads or writes the stack by address past its
region -- `Native.*IntMem` with a bad address, or a corrupted frame walked by
`f_athrow` or the GC's stack scan. Ordinary Java cannot address the stack.

**Failing test first:** the access above, caught as StackOverflowError, in
`SpOvAll`; the trace of where the core goes after the fault (the exception
dispatch at a bytecode boundary vs. the AR access still in flight).

**CLOSED 2026-12-07 -- not a hang: an exception taken one bytecode late.**

`jvm.StackArFault` (new, first in `SpOvAll`): `Native.rdIntMem(60000)` and
`Native.wrIntMem(0x5A5A, 60000)`, each in its own `try`, each must be caught,
and a local must survive. On HEAD it printed `StackArFaultni 008102 000010 000
255` -- `JVMHelp.noim` walking a garbage frame -- and never finished.

**Traced** (`JopStackCacheSim` now takes `JOP_TRACE_AFTER=<text>`
`JOP_TRACE_CYCLES=n` and prints pc/jpc/sp/vp/A/B/exc and stack writes per
cycle): the READ faulted and WAS caught. The WRITE faulted, but the unwind then
called `setSP(74)` with VP at 104 and SP fell to 19, inside the microcode
scratch. The cause is in where the exception is taken:

- The fault reaches bcfetch 3 cycles after `ldmi`/`stmi` is FETCHED (decode;
  `arFault`'s register; `Sys.excPend`'s register), but `nxt` dispatches the next
  bytecode when IT is fetched, and both were `ldmi nxt`/`stmi nxt`. So the next
  bytecode was already dispatched -- possibly executed -- and the exception was
  taken after it, its pc past the access. JOPizer makes a `Native` call one
  byte, so the next bytecode is right there: after the read it was a
  `putstatic` still inside the `try` (caught, by luck); after the write it was
  the `goto` that leaves the `try` (missed, and the unwind went on through the
  callers into a wrong frame).
- The write's fault was a further cycle late: raised from the write itself, a
  cycle after decode.

**The fix.**
- `StackStage`: the write's `arFault` is raised from its decode cycle
  (`io.wrEna`, `selWra < 6`, `outsideRegion(wraddr)`), as the read's is. New
  unit test in `StackCacheArAccessTest`: spOv must rise the same number of
  edges after an `stmi`'s decode as after an `ldmi`'s -- **red 3 vs 2** on
  HEAD, green after.
- `asm/src/jvm.asm`: `jopsys_rdint`/`jopsys_wrint` end `ldmi; nop; nop; nop nxt`
  (and `stmi`), so `nxt` is fetched when the fault arrives and bcfetch takes
  the exception ON the access, its jpc increment suppressed. Measured: one
  `nop` and two `nop`s still failed (the trace shows the next bytecode's
  microcode already running when `exc` arrives); three pass. A pipeline stall
  cannot replace them: the stall would come at decode, after `nxt` had
  dispatched.

| `SpOvAll` on `JopJvmTestsStackCacheBramSim` (`wukongDdr3`) | result |
|---|---|
| HEAD | `ni ...`, no verdict |
| decode-time write fault only | same |
| + 1 nop, + 2 nops | same |
| + 3 nops (the fix) | `StackArFault ok`, `StackOverflowTwice ok`, PASS 2/2 |

**Cost:** 3 cycles per `Native.rdIntMem`/`wrIntMem` on every design (the GC's
own-stack scans, `f_athrow`, `JVMHelp.trace`). DoAll on the uncached default:
44,477,039 cycles against 44,474,872, **+0.005 %**.

**Regressions:** DoAll 68/68, cached DeepAll 4/4, `JopIhluGcBramSim` (2
cores, STACKROOT) PASS, `SpOvWrap` PASS, unit tests 12 + 764, formal 150/150.

**Hardware (2026-12-07):** Wukong `wukongDdr3` (stack cache on, 512-word
default, this fix; Vivado timing MET, WNS +0.013 ns):

| App | runs | result |
|---|---|---|
| `SpOvAll` | 3 | 3/3 -- `StackArFault ok`, `StackOverflowTwice ok` each run |
| `DeepAll` | 3 | 3/3 (4 ok) |
| `DoAll` | 3 | 3/3 (68 ok) |
| `SpOvWrap` | 1 | `Uncaught exception: StackOverflowError`, `JVM exit!` (correct; hw_verify scores any uncaught exception as a crash) |

**Guard:** `StackArFault` in `SpOvAll` (CI's deep-stack entry, now `PASS: 2 ok
of 2 tests`) and the timing test in `StackCacheArAccessTest`.

<a id="item-196"></a>

### Item 196 — ~~Interrupts disabled by hand come back on at the next caught exception, synchronized block or allocation~~ — CLOSED 2026-12-07: the program's enable and the system's hold, apart

**Found 2026-12-06** while closing [item 186](#item-186). **Seen in
simulation** (`JopExcIntSim`'s `off` cases, reported, not judged).

A program that turns interrupts off directly (`Native.wr(0, Const.IO_INT_ENA)`)
and does not hold a monitor gets them back on as soon as it catches ANY
exception (hardware or software): `f_athrow`'s `Native.unlock(0)` is the
`monitorexit` microcode, and `monitorexit` writes `IO_INT_ENA = 1` whenever the
lock count returns to 0. The same happens on leaving any `synchronized` block,
and on any allocation (`GC.mutex`) -- which is why `Scheduler.java` warns
"DON'T call a method with synchronized" where it has interrupts off.

Software cannot restore the earlier state: `intEna` cannot be read back (`Sys`
read address 0 is `IO_CNT`), so `monitorexit` can only assume "on".

**Who is hit:** RT and driver code that masks interrupts by hand around a
critical section and calls anything that allocates, synchronizes or throws
inside it.

**What a fix needs** (a design decision): a readable interrupt-enable bit, or
`monitorenter` saving the enable state at lock count 0 and `monitorexit`
restoring it instead of forcing 1. **Failing test first:** `JopExcIntSim`'s
`off` cases, judged: interrupts off by hand, then a caught exception, a
`synchronized` block and an allocation, each followed by a software interrupt
that must NOT be taken.

**Decided 2026-12-07 by the user:** split the program's enable from a system
hold (not a readable enable with save/restore: the exception path clears the
enable before f_athrow's lock could save it, so that needed a latch anyway).

**FIXED 2026-12-07.**
- `Sys`: `intEna` is IO_INT_ENA, the PROGRAM's. Two holds beside it:
  `monHold` (new IO_INT_HOLD, Sys write 15 -- the free write side of
  IO_FPU_CAP) and `excHold` (set when an exception is taken). Interrupts are
  taken when `intEna && !monHold && !excHold`. A taken interrupt still clears
  `intEna` (its handler re-enables as it returns); a taken EXCEPTION now sets
  `excHold` and leaves `intEna` alone. Writing IO_INT_HOLD = 0 releases both,
  unless an exception is taken that very cycle.
- Microcode (`jvm.asm`): monitorenter writes `io_int_hold = 1` where it wrote
  `io_int_ena = 0`; the monitorexit that takes the lock count to 0 writes
  `io_int_hold = 0` where it wrote `io_int_ena = 1`. Same instruction count:
  the jump table does not move. `f_athrow`'s `unlock(0)` therefore releases the
  exception's hold (item 186's path) without touching the program's enable.
- JopSim models the same: `monHold`, `excHold`, the program's `intEna`.

**Tests, red first:** `ExcIntTest`'s `off` cases are now JUDGED and two added
-- interrupts off by hand, then a caught NPE / AIOOBE / DIV0, a `synchronized`
block, an allocation; a software interrupt must stay held, and be delivered
once the program turns interrupts on. Red: all five `int=DELIVERED-WHILE-OFF`
(`JopExcIntSim` FAIL); green after, the item-186 `on` and `mon` cases
unchanged. `SysInterruptTest` "an exception or a monitor HOLDS interrupts; the
program's enable is untouched" (red on the old Sys). JopSim prints the same 23
lines as the RTL (new CI differential).

**Regressions:** DoAll in Verilator 44,477,039 cycles (unchanged);
JopInterruptSim, ThreadAll, SpOvAll (stack cache), JopIhluGcBramSim,
SmpLockTest (2 cores, RTL) pass; jopsim-* pass; unit 12 + 771; formal 152.

**Hardware, Wukong `wukongSmp 4`** (timing MET, WNS +0.018 ns -- this build's
seed-bound range, +0.016 to +0.129 today): ExcIntTest 13/13 ok, `off` cases
held; TimerIntTest; SmpGcTest 2/2; DoAll 3/3.

**Also fixed here:** CI's formal job failed on item 188's push --
`CacheToMigAdapterFormal` "one order entry per issued command" hit its 300 s
SymbiYosys timeout (3:09-3:35 on earlier CI runs; 5:01 there). Item 188's new
fetch-stage property ran at BMC 6 (2:08 locally, the suites run in parallel);
it is a same-cycle implication, so it now runs at 4 (red without the fix in
3.8 s, green in 41 s), and that adapter suite's timeout is 600 s.

**Guard:** `JopExcIntSim` (the judged `off` cases); `SysInterruptTest`; the
ExcIntTest JopSim differential in CI.

<a id="item-197"></a>

### Item 197 — ~~Without a stack cache, one large frame near the limit wraps SP into the microcode scratch: no StackOverflowError, a hang~~ — CLOSED 2026-12-06: 512 words by default, a margin that holds, and a GC root port that reaches it

**Found 2026-12-06** answering "can we keep 16 slots reserved and have 176
usable". **Red in simulation** (`JopJvmTestsBramSim`, `ep4cgx150Serial`
image).

The non-cache stack is one 256-word RAM with an 8-bit SP; `spOv` is the level
`sp >= stackOverflowThreshold` = 239, leaving 16 words. But the invoke
microcode (`jvm_call.inc`) moves SP up by the callee's `varcnt` (locals minus
args, a 5-bit field: up to 31) in ONE `stsp`, then pushes the 5-word frame. A
call made with SP at 225-238 into a method with enough locals lands SP past 255,
which wraps to the bottom of the RAM -- microcode variables 0-31 and constants
32-63. SP never reads >= 239, so no overflow is raised, and the frame and the
callee's locals are written over the microcode's scratch.

| `jvm.SpOvWrap`: climb to SP >= 227 with small frames, then call | result |
|---|---|
| a method with 31 locals (the test) | `BigFrameOverflow`, then nothing for 60M cycles: **FAIL: no StackOverflowError reported** |
| control: the same climb, a method with 8 locals | `Uncaught exception: StackOverflowError` at 0.86M cycles: PASS |

Only the wrap differs. Operand-stack growth moves SP one word at a time and
always crosses 239 visibly; only the `stsp` jump can skip the 239-255 window.

**Who is hit:** every core with no stack cache (multi-core DDR3, DDR2, SDR
boards without `useStackCache`) running ordinary Java that recurses near the
limit into a method with 18+ locals. A deeper RAM (`ramWidth = 9`) moves the
window, not the hole: the same jump wraps at 511.

**What a fix needs** (none chosen): a margin of at least 31 + 5 + a few (~40
words, so ~152 usable of 192), or the overflow compare made on the
un-truncated value `stsp` writes (the 32-bit TOS) plus a write guard so the
wrapped frame never reaches scratch, or `ramWidth = 9` with the larger margin.

**Failing test:** `jvm.SpOvWrap`, judged by `SimVerdict.fatalStackOverflow`
(`JopJvmTestsBramSim JvmTests SpOvWrap`). Not in CI at 256 words: it is red
there.

**Progress 2026-12-06 -- a deeper non-cache stack, with a margin that holds.**
`stack=<words>[/<margin>]` (a preset switch, like `methodmax=`; `StackOverride`)
sets `ramWidth`; from 512 words up the margin is 64 (`JopCoreConfig.
stackOverflowMargin`), a smaller share of a bigger RAM. `Const.STACK_LIMIT`
(new) is the spOv threshold, so `SpOvWrap` climbs to the real limit at any
size; `GC.STACK_RAM_WORDS` is `Const.STACK_SIZE`, not 256.
`JopJvmTestsBramSim` takes the switch as a third argument and links the image
built with `JOP_PRESET="ep4cgx150Serial stack=N"`.

| `JopJvmTestsBramSim`, no stack cache | result |
|---|---|
| `SpOvWrap`, 512 words, margin 16 (`stack=512/16`, red) | hang, 60M cycles: **the same wrap, at 511** |
| `SpOvWrap`, 512 words, margin 64 | StackOverflowError reported, 0.87M cycles: PASS |
| `SpOvWrap`, 1024 words | reported: PASS |
| DoAll, 512 / 1024 / 256 (default, unchanged) | 68/68 each |
| DeepAll, 512 / 1024 | `DeepRecursion` overflows, reported cleanly -- it needs ~1000 words |
| **DeepAll, 2048 words** | **4/4**: SP to ~1011, deep GC scan, deep throw, deep `rdIntMem` |

Found on the way, both widths fixed: `JopCore.io.debugRamAddr` and
`JopCluster.gcRootRamAddr` were hardcoded 8 bits (elaboration failed at
`ramWidth = 9`). **And a real limit, now guarded:** the cross-core GC root
port's index is `Sys.rootSel(7 downto 0)` and `GC.rootRead` masks
`index & 0xff`, so on a MULTI-core cluster with no stack cache a stack above
256 words would be scanned modulo 256 -- roots missed, live objects
collected. `JopCluster` now refuses `cpuCnt > 1` with `ramWidth > 8` and no
stack cache until `rootSel` is widened.

Unit: `StackDepthTest` (sizes, margins >= 31 + 5 from 512 up, refusals,
`Const.STACK_SIZE`/`STACK_LIMIT`). CI: `SpOvWrap` at 512 and DeepAll at 2048
in the deep-stack DoAll-matrix entry.

**On hardware, A-E115FB (Cyclone IV E, `ae115fbDdr2`, single core), 2026-12-06.**
A control build at the same HEAD and a `stack=512` build, one seed each:

| | control (256) | `stack=512` |
|---|---|---|
| stack RAM | 256x32, 1 M9K | 512x32, **2 M9Ks** |
| M9Ks total | 214 / 432 | 215 / 432 |
| logic elements | 28,833 | 28,894 (+61) |
| JOP clock (`pll1|clk[0]`) setup slack, slow 100C | +0.684 ns | +1.108 ns |
| worst hold, any clock | +0.085 ns | +0.116 ns |

No measurable timing cost: the 512 build is the better of the two on one
seed, i.e. within placement noise. `hw_verify ae115fbDdr2 stack=512` DoAll
**3/3, 68/68 each, timing MET**. `SpOvWrap` on the board: `BigFrameOverflow
Uncaught exception: StackOverflowError`, `JVM exit!` -- right; hw_verify scores
it FAIL only because `--expect-text` rejects any uncaught exception.

**CLOSED 2026-12-06 -- 512 words is the default** (`JopCoreConfig.ramWidth = 9`,
the user's choice over a 40-word margin at 256). `stack=256` restores the
original stack AND its 16-word margin, so the hole remains there, opt-in.

**The default exposed a second defect, multi-core only: the GC lost deep
roots.** The cross-core root port (`Sys.rootSel`) carried an 8-bit stack index
and `GC.rootRead` masked `index & 0xff`, so a collector reading another core's
512-word stack read it modulo 256. `SmpGcTest`'s STACKROOT probe now runs DEEP
when the stack has no cache and is over 256 words -- core 1 recurses past
word 300 before taking the only reference -- and `JopIhluGcBramSim` (2 cores,
no stack cache) now fails on STACKROOT LOST:

| `JopIhluGcBramSim` | probe SP | result |
|---|---|---|
| 256 words (control) | 99 | OK, PASS |
| 512 words, 8-bit index (guard disabled for the run) | 309 | **LOST** (magic 15789, not 0x5A5A0FFF): **FAIL** |
| 512 words, 16-bit index | 309 | OK, PASS, 10 minors, 192 verified |

The fix: `rootSel` is 22 bits, index bits 15..8 in 21..14 (existing fields
unmoved, so an index below 256 encodes as before); `JopCluster` builds the
index as `rootSel(21 downto 14) ## rootSel(7 downto 0)` at `ramWidth` bits;
`GC.rootRead` sets the high byte. The temporary guard refusing multi-core above
256 words is gone.

**Regressions on the default (512):** DoAll 68/68 (`JopJvmTestsBramSim`),
`SpOvWrap` PASS, cached `wukongDdr3` DeepAll 4/4 and `SpOvAll` 1/1 (the
stack-cache path only widens its port types), unit tests 572/572
(`jop.config/pipeline/io/sim/generate`), `SysFormal`/`StackStageFormal` pass.

**Multi-core on hardware at the 512 default, 2026-12-06** (after the push,
`1617cb23`, whose CI went 12/12):

| board | build | `SmpGcTest` (all cores) | DoAll |
|---|---|---|---|
| Wukong DDR3, `wukongSmp 4` | WNS +0.016, WHS +0.045 ns; 54 RAMB36 + 19 RAMB18 | 2/2 `SMPGC OK`, STACKROOT OK at core 1 SP 309 | 3/3, 68/68 |
| A-E115FB DDR2, `ae115fbDdr2Smp 2` | seed 5: +0.140 ns (JOP clock), worst +0.086; 234 M9Ks (+2) | 2/2 `SMPGC OK`, STACKROOT OK at SP 309 | 3/3, 68/68 |

So the cross-core scan reads a root above word 256 on both vendors' boards.

**The A-E115FB 2-core's timing is seed-bound, not stack-bound.** JOP-clock
setup slack, slow 100 C, control at the same HEAD with `stack=256`:

| seed | 256 words | 512 words |
|---|---|---|
| 1 (default) | +0.390 | -0.105 |
| 2 | +0.019 | -1.447 |
| 3 | +0.104 | +0.550 |
| 5 | -- | +0.140 |

Both failing 512 seeds fail on ONE path, and it is not the stack: core 1's
`BmbMemoryController.addrReg` -> `LruCacheCore.cmdFifo` (a LUT-RAM FIFO); no
`StackStage` node is among the ten worst at either seed. The same design at
256 missed on the default seed too at item 181 (-0.210, which is why item 181
ran seed 5). The extra M9K per core moves placement; the weak path is the
cache's command FIFO. A seed is still needed for this preset; a fix for that
path is its own question. Evidence: `build/item197-hw/` (seed projects,
`seed1-output_files`).

**Colorlight i5 (ECP5, `colorlightDbI5Sdram`, open-source flow), 2026-12-07.**
A 256 control from the same HEAD (`stack=256`) and the 512 default, nextpnr
seeds 1-8 each (ECP5 Fmax swings with the seed, item 175), target 40 MHz:

| | 256 words | 512 words |
|---|---|---|
| Fmax over seeds 1-8 | 47.20-54.42 MHz, mean 51.15 | 50.36-53.96 MHz, mean 52.07 |
| DP16KD | 19 / 56 | 19 / 56 -- 512x32 fits the one block 256x32 used |
| LUTs (TRELLIS_COMB) | 13,165 | 13,314 (+149) |

No cost. On the board (seed 1, 50.58 MHz): DoAll **3/3, 68/68**; `SpOvWrap`
`Uncaught exception: StackOverflowError`, `JVM exit!`.

**Not covered:** other presets' hardware builds (EP4CGX150 cannot be loaded:
no blaster), the i9+. Xilinx holds 512 words in the block a 256-word stack
already used (Wukong above); Cyclone IV takes one more M9K per core.

**Guard:** `StackDepthTest`; in CI's deep-stack entry `SpOvWrap` (default),
`JopIhluGcBramSim` (STACKROOT, default) and DeepAll at `stack=2048`; every
DoAll sim now runs at 512.

<a id="item-198"></a>

### Item 198 — ~~Without the stack cache a StackOverflowError cannot be caught; at the 512-word default there may be room to catch it~~ — CLOSED 2026-12-08: a 96-word margin, and the error is caught

**Raised 2026-12-07**, while closing [item 189](#item-189): JopSim and the RTL
both end `StackLimitTest` with "Uncaught exception: StackOverflowError", and
that is the design, not a fault.

**What happens today.** On a design without the stack cache, an overflow
raises EXC_SPOV and `JVMHelp.except()` does
`if (Const.STACK_CACHE == 0 && ... == EXC_SPOV) Native.setSP(Const.STACK_OFF)`
before `handleException()`. Moving SP down to `STACK_OFF` makes room for the
report, but the handler's frames then overwrite the oldest frames (main's), so
`f_athrow`'s unwind -- which must only descend -- cannot reach any handler. The
error is reported uncaught and the program ends (item 185's analysis;
`SpOvWrap` and `StackLimitTest` end this way on the board and in JopSim). With
the stack cache, the hardware leaves `overflowHeadroom` above its limit, the
handler runs on top of the overflowed stack, and a StackOverflowError is
caught like any other exception (`SpOvAll`'s `StackOverflowTwice`).

**Why it may now be possible.** The comment in `except()` says "there are 192
words in all and no room to spare" -- true of the 256-word stack with a
16-word margin. Since item 197 the default is 512 words with a **64-word
margin** above `STACK_LIMIT` (447). The handler might fit in those 64 words
and run on top of the overflowed stack, as on the cached design.

**What has to be established first (no code yet):**
- **The handler's depth.** The path is `sys_exc` -> `except()` ->
  `handleException()` -> `f_athrow` (with its own locals and its calls:
  `f_instanceof`, `Native.lock`/`unlock`) and, while unwinding, possibly a
  synchronized method's `monitorexit`. Measure the deepest SP it reaches above
  the faulting SP -- `StackLimitTest`'s method in JopSim, then on the RTL. If
  it exceeds 64 words with margin to spare, this is not possible at 512.
- **The worst-case entry.** The invoke microcode moves SP up by `varcnt` (up
  to 31) in one `stsp` before the frame push (item 197); an overflow there
  starts the handler that much higher.
- **The level must re-arm** after recovery (item 185) -- `StackOverflowTwice`
  already tests that on the cached design and would run on the plain one too.
- **Presets still at 256** (`stack=256`, a 16-word margin) keep today's
  behaviour; the choice would key on the margin, not on `STACK_CACHE`.

**Test first:** `SpOvAll` (`StackOverflowTwice`) run on a non-cache design --
red today ("Uncaught exception") -- and green after, on the RTL
(`JopJvmTestsBramSim`) and in JopSim; `SpOvWrap`'s expectation changes with it.

**Measured 2026-12-07** (JopSim, `ep4cgx150Serial` image, `except()`'s SP drop
disabled in a scratch build so the handler runs on top of the overflowed
stack; Java SPs, which JopSim and the RTL now agree on to the word, item 189):

| case | overflow taken at | handler's peak | handler depth |
|---|---|---|---|
| `StackOverflowTwice` (small frames; caught, three times) | 449 | 496 | 47 words |
| `SpOvWrap` (a 31-local frame: the invoke raises SP before the check) | 473 | 520 and more | >= 47 |

The stack RAM ends at Java SP 513 (SP register 511). So the 64-word margin
holds the handler for small frames (449 + 47 = 496) but NOT after a large
frame: the overflow can be taken as high as ~485 (limit + 2 + 31 locals + 5
frame words), and 473 + 47 is already past the top -- the handler would run
into the microcode scratch at the bottom of the RAM. (JopSim also faulted in
that case, in `f_instanceof` on a garbage class pointer, though its stack does
not wrap; not run down.)

**So the choice is:** a margin of ~96 words at 512 (limit 415: worst entry
~453 + 47 = 500 fits; 32 usable words fewer), or a shallower handler, or
leave it uncaught by design and close this as measured.

**Decided 2026-12-07 by the user: margin 96, make it catchable.**

**FIXED 2026-12-08.**
- `JopCoreConfig.stackOverflowMargin`: 96 for 512 words and up (was 64), so
  `STACK_LIMIT` is 415 at the default. `StackDepthTest` requires every default
  margin to hold one invoke's jump + the handler's 47 words + the 2 TOS words
  (85); red at 64.
- `JVMHelp.except()` drops SP to STACK_OFF only where the margin does NOT hold
  that (stack=256, a stated stack=512/16); otherwise the handler runs on top of
  the overflowed stack, as on the stack-cache design.
- **A frame-walk bug found on the way.** `f_athrow` and `JVMHelp.trace` stopped
  at `fp > STACK_OFF + 5`, which assumed the Java stack starts at STACK_OFF.
  It starts at STACK_OFF + 2 (item 189), so the boot frame sat at 70, above
  the bound: an exception unwound to the bottom read the microcode's boot
  context as a method and its exception table -- in JopSim it "found" a
  handler there and jumped wild. `Startup.boot()` now records its frame base
  (`JVMHelp.stackBottomFp`, 70) and both walks stop above it.
- **The uncaught report** (printing and the frame trace) is deeper than the
  handler; from an overflowed stack it ran into the microcode scratch and hung
  after "saved sp=" -- on the RTL, `SpOvWrap` ran its full 60M cycles and its
  verdict still passed. Without a stack cache, `f_athrow` now keeps the
  exception and SP in statics, moves SP to the bottom, and reports from there
  (`JVMHelp.reportUncaught`); the trace still reads the frames where they
  are, and now shows the real overflow point. `SimVerdict.fatalStackOverflow`
  requires "JVM exit!" after the report (red on the hang, `SimVerdictTest`).
- Two traps hit and recorded in the code: `JVM`'s methods are the bytecode
  dispatch table and `JVMHelp`'s are invoked by position (`interrupt()` at
  jjhp+0, `except()` at +8), so new methods go at the END of `JVMHelp` and never
  into `JVM`.

**Tests, red first:** new `jvm.SpOvTwice` (StackOverflowTwice alone, three
overflows caught) on `JopJvmTestsBramSim`, the default no-cache design: red
("Uncaught exception: StackOverflowError"), green after (836,139 cycles); in
CI beside SpOvWrap. JopSim: SpOvTwice ok, SpOvWrap a clean report with the
real frames.

**JopSim, a limit found:** inside one bytecode SP can dip below the limit and
rise past it again; the RTL sees every cycle and can take a second, nested
overflow exception (an extra `except()` frame at pc 0), JopSim samples SP at
each fetch and does not. Harmless -- f_athrow unwinds past it -- but the
uncaught traces then differ, so `StackLimitTest` now catches the error and its
differential compares the SP lines, still to the word (38 lines identical).

**Regressions:** DoAll 68/68 (44,477,246 cycles), SpOvWrap (3,468,008 cycles,
was a 60M hang), JopExcIntSim, SpOvAll and DeepAll on the stack cache,
JopIhluGcBramSim pass; ExcIntTest, TimerIntTest, StackLimitTest differentials
match; jopsim-* pass; unit 12 + 773; formal 152.

**Hardware, 2026-12-08: the A-E115FB, `ae115fbDdr2`** (no stack cache; timing
MET, setup +0.655 ns): **SpOvTwice 3/3** -- three overflows caught each run;
SpOvWrap reports `Uncaught exception: StackOverflowError`, its trace from
`saved sp=000478` (the real overflow point), and ends at `JVM exit!` (hw_verify
scores the uncaught report as a crash, as before); **DoAll 3/3**.

**Guard:** `StackDepthTest`; `SpOvTwice` and `SpOvWrap` (now requiring the
report to finish) in CI.

<a id="item-199"></a>

### Item 199 — ~~The project stated no licence and carried vendor files~~ — CLOSED 2026-12-07: GPL-3.0-or-later, hardware designs CERN-OHL-S-2.0, vendor files out of the tree

**Raised and closed 2026-12-07** at the user's request. The README said
"License: TBD - Following original JOP licensing"; there was no LICENSE file;
746 source files stated no licence at all; and the tree carried files under
vendor licences.

**Decided by the user:** follow the original JOP's intention, GPL-3.0-or-later
for everything; CERN-OHL-S-2.0 for the hardware designs; no vendor files in
the repository -- create them from the tooling.

**What was done.**
- `LICENSE` (GPL-3.0), `LICENSES/` (every licence used, by SPDX id),
  `THIRD-PARTY.md`, the README's licence section.
- **The HDL stays GPL**, not CERN-OHL-S: it is derived from JOP's GPL-3.0 VHDL
  and the two cannot be combined. CERN-OHL-S-2.0 covers the physical design
  sources: today the cluster carrier's plan
  (`fpga/cluster-carrier-mesh/plan/LICENSE.md`, with its Source Location); its
  `xdc/` are build inputs and stay GPL.
- **SPDX headers on the 746 files** with no statement, plus three
  extensionless scripts and a `.qpf`. In `java/` and `asm/`, where JOP ports
  and new code are mixed, the header names no copyright holder ("derived from
  JOP ... Authorship: see the git history"); `spinalhdl/` credits Martin
  Schoeberl's JOP as well. Files with their own header -- JOP's GPL,
  OpenJDK's GPL-2.0-only + Classpath exception, GNU Classpath's, the soft-float
  and fdlibm code -- were left as they are and listed in `THIRD-PARTY.md`.
- **Intel's SDRAM tri-state controller** (`fpga/ip/altera_sdram_tri_controller/`,
  Intel FPGA IP License) removed. Quartus 25.1 no longer ships it, so
  `fpga/scripts/fetch-altera-sdram-ip.sh` copies it from 18.1 into
  `build/vendor-ip/` and applies the one-line DQ patch the repo copy carried,
  refusing unless the original line is there exactly once; `quartus.mk` runs it
  before compiling any project that names it. The fetched code equals the old
  copy apart from the patch comment. **EP4CGX150 SDR rebuilt with it: timing
  MET, setup +0.886 ns** (`ep4cgx150Serial`). Not run on hardware (no blaster
  for that board).
- **The A-E115FB DDR2 variation file** (`ip-src/ddr2_64bit.v`, Altera's licence)
  replaced by `ip-src/ddr2_64bit.params.tsv` -- the wizard's 205 parameter
  choices -- and `make_variation.py`, which writes the "Retrieval info" block
  qmegawiz reads. That block round-trips byte for byte, and qmegawiz 18.1
  generated the same 68 files from both, identical apart from the working
  directory named in one simulation path; so the IP is unchanged and a board
  run tests nothing new. `BoardClockTest` reads the PLL reference from the
  `.tsv` now (red with 50 MHz in it, green at 25). First used by the real
  build 2026-12-08 (`make all`, item 198's board run): the IP regenerated from
  the `.tsv`, timing MET, DoAll 3/3 on the A-E115FB.
- **`fpga/bringup/ep4cgx150-eth-ref/` removed**: a port of QMTECH's GMII
  Ethernet example, which carries no licence, with a wizard-generated Altera
  RAM. It stays in git history.
- **`java/lib/jakarta-regexp-1.3.jar` removed**: nothing used it, BCEL 5.2
  included; it predates Apache-2.0.

**Checked unchanged:** the microcode assembles byte-identical (all six ROM/RAM
images against HEAD's); Scala main and test compile; DoAll 68/68 in Verilator
at 44,477,039 cycles, as before; `jopsim-doall`, `-gc`, `-timer`, `-smp`
pass; `make check-build` green.

**Guard:** `.github/scripts/check-licence-headers.sh`, in `make check-build`:
every tracked source file states its licence (an SPDX line or its original
header), no tracked file carries a vendor copyright header, and the licence
texts exist. Proved red on each: a header removed from `StackStage.scala`,
Intel's controller restored under `fpga/ip/`, `LICENSES/CERN-OHL-S-2.0.txt`
removed. Adding `.qpf` to its file types found one more unlabelled file.

<a id="item-200"></a>

### Item 200 — ~~the A-E115FB 2-core misses timing on the default seed, and the seed that passes changes with every edit~~ — CLOSED 2026-12-09: the cache registers its requests; every seed meets

**Filed 2026-12-08** from the hardware run that verified items 192 to 107
([item 192](#item-192)). Item 197 left it as "a seed is still needed for this
preset; a fix for that path is its own question". This is that question.

**One path, every time.** The worst setup path at every failing seed is core
1's `BmbMemoryController.addrReg` (or, at a near seed, `StackStage.a`) into
`LruCacheCore.cmdFifo`. That is a `StreamFifo` the fitter builds in LUT RAM, on
the DDR2 PHY's `clk[0]`, the JOP clock (Slow 1200 mV 100 C).

| date | design | default seed | seed 3 | seed 4 | seed 5 |
|---|---|---|---|---|---|
| item 181 | 256-word stack | -0.210 | -- | -- | passed |
| 2026-12-06 (item 197) | 512 words | -0.105 | +0.550 | -- | +0.140 |
| 2026-12-08 (bd3ea8c2) | 512 words, items 192-107 | -0.159 | -0.291 | **+0.158** | -0.611 |

Seed 5 passed with margin on 12-06 and failed by 0.6 ns two days later. The
changes in between touched nothing on this path. A seed is a sample of the
placement, not a fix: each build of this preset currently needs a sweep, and
the one that passes is luck.

**What the path is.** The address is computed in core 1's memory controller.
It goes through the core-to-cache arbiter combinationally and lands on the LUT
RAM's write port in the same cycle, with core 1's controller placed away from
the cache.

**Candidate fixes:**

- register the cache's command input (one cycle on a miss, which already costs
  many);
- or make the FIFO register its write side;
- or build `cmdFifo` in M9K, which the fitter can place by the cache rather
  than spreading it across LUTs.

Whichever it is, measure what it costs the minor-GC copy phase
([item 167](#item-167) is already a regression there).

**Done when** the default seed meets timing, and seeds 1-5 all do, judged
like the ECP5 boards (item 175: over a seed range, not one). A control build
of the same HEAD without the fix shows the misses. Then DoAll and
`SmpGcTest` on the board.

**Evidence:** `build/item200-hw/seed{3,4,5}.sta.rpt` hold the 12-08 timing
reports with the paths above. The default-seed fit's paths are in this item's
table. Item 197's are under `build/item197-hw/`.

**Closed 2026-12-09 — a register slice in front of the L2 command FIFO.**

- **The fix.** `CacheConfig.registerRequest`, on by default, puts a `stage()`
  between the frontend request and `cmdFifo`. A core's request no longer
  runs through the BMB arbiter and the bridge into the FIFO's write port in
  the same cycle.
- **The read side stays synchronous.** The FIFO's head feeds the tag RAM's
  address, which `LruCacheCore` already names as a critical path, so a
  lower-latency asynchronous read was ruled out.
- **A block fill now also waits for the register to be empty**, so it
  cannot overtake a request already accepted.
- **Timing, `ae115fbDdr2Smp 2`, worst setup slack over all corners (ns):**

  | seed | 1 (default) | 2 | 3 | 4 | 5 |
  |---|---|---|---|---|---|
  | control (HEAD) | -0.159 | -0.046 | -0.291 | +0.158 | -0.611 |
  | with the register | **+0.815** | **+0.149** | **+0.309** | **+0.323** | **+0.332** |

  At the default seed, hold is +0.116 ns, recovery +1.585 and removal
  +0.469.
- **On the A-E115FB, default seed:** DoAll 68/68; `SmpGcTest` `SMPGC OK`,
  192 verified, 0 errors.
- **Wukong `wukongSmp 4` with the register:** WNS +0.016, WHS +0.051 ns, from
  +0.000 the day before; on the board, DoAll 68/68 and `SMPGC OK` on all four cores, 192 verified.
- **Cost: one cycle per L2 request.** DoAll through `JopDcuCacheSim` (a
  zero-latency backend, so the hit path's share is the largest it can be)
  went from 7,625,394 to 7,855,777 cycles, +3.0 %. Real DRAM latency dilutes
  it.
- **Simulation:** the cache unit, MSHR and formal suites pass.

Guard: `CacheRequestRegisterTest` (`jop.ddr3`). It elaborates the cache for
the DDR2 and DDR3 geometries and requires `cmdFifo`'s write data to come from
a register. Its control, `registerRequest = false`, is the old wiring and
shows the check fails on it. The timing itself is held by this item's seed
table, not by CI.


<a id="item-201"></a>

### Item 201 — ~~a board's `make all` regenerates and refits every time, and an edit to the microcode is not rebuilt by `make build`~~ — CLOSED 2026-12-08: the microcode build is incremental and the flows depend on its sources

**Filed and closed 2026-12-08**, left open by item 102, whose guard declared
`microcode` an exception.

**The defects.**

1. **Every asm target was phony and rewrote every output on every call.** A
   board's `make all` lists `microcode`, so it re-dated the jump tables, and
   the RTL stamp, which depends on them, regenerated and the board refitted
   every time.
2. **`serial` and `flash-altera` each re-ran `simulation`**, so one `all`
   assembled the simulation variant three times, concurrently under `-j`.
3. **The other way round: the tables' rule in `fpga/scala.mk` had NO
   prerequisites.** It ran only when a table was missing. An edit to
   `jvm.asm` left `make build` compiling the old microcode; only the phony
   `microcode` target, via `make all`, rebuilt it.
4. **A cold `make -j all` ran asm twice at once:** once through `microcode`,
   once through the tables' rule.
5. **`asm`'s rule for `jopa.jar` made it only when missing**, so an edit to
   `Jopa.java` never reached the microcode.

**The fix.**

- **`asm/assemble.sh` assembles one variant** into a temporary directory and
  installs each output only if its content changed. On an error it removes
  the variant's outputs, as Jopa does (item 191).
- **`asm/Makefile`:**
  - each variant is a stamp depending on the sources (`src/*`,
    `assemble.sh`, `make_ram_mif.py`, the Makefile, `jopa.jar`);
  - `jopa.jar` is always asked of `java/tools`, which rebuilds it only when
    its sources change;
  - `flash-alchitry`, which writes the same directory with other flags,
    always runs and drops `flash-altera`'s stamp;
  - the simulation variant's two `sed` patches were no-ops, since Jopa emits
    both lines, and are gone.
- **`fpga/scala.mk`:** the tables depend on `asm/src`, the asm scripts and
  Jopa's sources.
- **`quartus.mk`/`vivado.mk`:** `microcode: $(UCODE_SCALA)`, the rule the RTL
  stamp depends on, instead of a second call of the assembler.
  `check-bitstream-prereqs.sh` then reported its `microcode` exception stale,
  and it is removed.

**Evidence.**

- All 18 microcode files are byte-identical to the old build's in all three
  variants.
- On `qmtech-ep4cgx150-sdram`, `make microcode` leaves an up-to-date RTL
  stamp up to date. A touched `jvm.asm` runs the tables' rule, which
  regenerates nothing when the content is the same.

Guard: `.github/scripts/check-microcode-incremental.sh` (CI's microcode job).
Against a scratch `OUT`, it checks that:

- a second `asm all` is up to date (`make -q`) and re-dates nothing;
- a touched but unchanged source re-dates nothing;
- one `all` assembles each variant once;
- both board flow files' tables depend on `asm/src/jvm.asm`, and their
  `microcode` reaches asm only through them.

Red on HEAD ae8ffd13 on all four (18 outputs re-dated; simulation assembled
three times).

<a id="item-202"></a>

### Item 202 — ~~after an `OutOfMemoryError`, GcObjSizeTest leaves a handle whose data runs past the heap~~ — CLOSED 2026-12-09: allocation decided where the data goes before collecting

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


<a id="item-203"></a>

### Item 203 — ~~the Alchitry Au (`auSerial`) misses timing inside the core~~ — CLOSED 2026-12-09: its flow now runs the closure directives; six of six runs meet

**Filed 2026-12-09** from item 153's before/after Vivado builds. Both builds
miss setup, on `clk_pll_i` only, with no board-clock path involved:

| build | WNS | failing endpoints | worst path |
|---|---|---|---|
| HEAD (tracked XDC) | −0.258 ns | 24 | stack stage `_zz_io_scDebugBank*` |
| generated XDC (item 153) | −0.145 ns | 16 | fetch `ir_reg` → `romAddrReg_reg_rep_0` |

- **The flow uses project mode with Vivado's default directives.** The
  Wukong's flows pass `TIMING_DIRECTIVES`.
- **Item 153's 2026-09-11 "MET +0.358 ns" no longer holds.** The design has
  grown since.
- **The board is not part of the primary test set**, and nothing here has
  been run on it.

**What to do:**

1. Try the Wukong's directives on this flow.
2. If they are not enough, address the two paths. Note that the second is the
   microcode ROM's address.
3. Judge over several seeds or directive runs, not one. Then DoAll on the
   board.

**Closed 2026-12-09** (agent, then merged; 430c78e9, d26c4e43).

- **The cause was the flow, not the design.** `vivado_build_project.tcl`, used
  only by the Au (the one JOP build in project mode), read none of the
  `JOP_*_DIRECTIVE` variables, so the Au ran Vivado's defaults while the
  Wukong's non-project flows closed the same core on
  Explore/ExtraTimingOpt/AggressiveExplore. It now applies them as run
  properties (`-retiming` in synth_1's MORE OPTIONS; phys_opt after place and
  route). `CLOSURE_DIRECTIVES` is defined once in `fpga/vivado.mk`; the
  Wukong's `TIMING_DIRECTIVES` and the i9+'s `CLOSURE=1` take it from there
  (expansion unchanged, checked with `make --eval`).
- **Results**, final routed reports, auSerial at ce37f84b, all `clk_pll_i`,
  hold met everywhere:

  | run | WNS (ns) | endpoints failing |
  |---|---|---|
  | defaults | +0.091 | 0 |
  | defaults, placer Explore | −0.212 (TNS −1.462) | 16 |
  | `CLOSURE_DIRECTIVES` (the make flow) | +0.104 | 0 |
  | closure, placer ExtraNetDelay_high | +0.047 | 0 |
  | closure, placer Explore / ExtraPostPlacementOpt | +0.261 | 0 |
  | closure, opt Default, placer Explore | +0.228 | 0 |
  | closure, synth Default | +0.104 | 0 |

- **The margin stays thin.** Every worst path is one cone: fetch `ir` →
  decode → the stack cache's bank check → the pipeline freeze enable (fanout
  241) → the microcode ROM's address, 14 levels, 73 % routing. Widening it
  means computing the freeze a cycle earlier -- design work under items
  133/160/193, not a timing fix. Read the routed report of every Au build.
- **The filed −0.145 ns did not reproduce at HEAD**: item 153's "after" build
  had a slightly different netlist (12,947 LUT / 11,381 FF against HEAD's
  12,815 / 11,541) with the same config. The placer-Explore run reproduces the
  same failure shape.
- **Not run on the board** (not in the primary set).

Guard: `.github/scripts/check-vivado-directives.sh` (in `make check-build`).
It fails a flow that passes a `JOP_*` variable its Vivado script never reads,
or a declared closure flow (the Au's bitstream, the Wukong's five) that does
not pass exactly `CLOSURE_DIRECTIVES`. Proved red on ce37f84b (the Au passed
none), with the Tcl unchanged (all six named as unread), and with one Wukong
recipe overriding `JOP_PLACE_DIRECTIVE`.


<a id="item-204"></a>

### Item 204 — ~~`cyc5000Smp` does not fit at 2 cores~~ — CLOSED 2026-12-10: a big/little pair fits at 81 %, and a core without caches now keeps the other core's caches coherent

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
  [item 84](#item-84) (MAX1000) and [item 117](#item-117).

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


<a id="item-205"></a>

### Item 205 — JopSim's stack is bytecode-level, so the stale words a conservative scan reads differ from the board's

**Filed 2026-12-10** from CI run 48391322206, the push of items 202-143.

- **What failed.** The GenBarrierTest differential (item 189) diverged at
  round 2: the RTL kept one extra dead `int[16]` (`p32 c2` against JopSim's
  `p16 c1`), and free memory differed from then on. Both still printed
  `GENBARRIER OK`, `bad0` every round. Reverting only item 202's GC.java
  change made it pass again -- that change moved the code layout, not the
  path GenBarrierTest takes.
- **Not the top two stack words.** Stopping both root scans below their own
  frame's saved registers (where A and B leave stale RAM) changed nothing; the
  diff was identical. Reverted.
- **The dumps.** JopSim (`-Djopsim.stackdump=FILE`) and `JopGenGcAppSim`
  (`stackdump=FILE`, a copy of the stack RAM kept from its write port) dump
  the RAM-resident stack at every `IO_GC_MUTATOR` read -- the collector, just
  before it scans. In GenBarrierTest **13 to 22 slots differ at every one of
  the 66 dumps, from the first**: the RAM's init pattern in slots 64-65,
  uninitialised locals, dead operand slots, the collector's own microsecond
  timestamps, and neighbouring handles (127616 on the board where JopSim has
  127624). JopSim writes every push into one array; the board keeps the top
  two words in registers and writes only what its microcode spills, including
  microcode-internal values a bytecode interpreter never sees. (The two dumps
  also disagree on SP by one word -- the trigger or SP convention; not
  resolved, and it does not change the count of differing slots by much.)
- **So** any statistic the conservative stack scan affects -- free memory,
  promoted words, handles copied and reclaimed -- agrees between the two only
  by luck, and a layout change can end the luck. What GenBarrierTest's guard
  exists for (the barrier) shows in the `bad` counts, which no stale word can
  produce.

**Done:** `jopsim-differential.sh` takes `RETENTION_FIELDS`; CI's GenBarrierTest
step sets `f p c x`, which are compared as `<name>*` and reported (not failed)
in `GenBarrierTest.retention.diff`. Every other token is compared exactly.
Re-proved red: JopSim's barrier off gives `bad65` against `bad0` at round 0,
exit 1; at 845394ac with the barrier on, PASS with 14 retention lines reported.

**Open:**

- Matching the retention fields needs a stack model at microcode level --
  JopSim keeping the board's RAM image (spills on push, nothing written for
  words that stay in A/B, microcode-internal pushes). Large; worth it only if a
  differential needs retention-exact numbers.
- The alternative removes the cause on the board: invoke zeroes a frame's
  locals, so neither model scans stale words. It changes every ROM and costs
  cycles on every call (item 179), and only covers locals.
- The one-word SP disagreement between the two dumps.
- What the stale words cost on the BOARD itself -- dead objects promoted into
  tenure -- is [item 206](#item-206).


<a id="item-206"></a>

### Item 206 — the conservative stack scan promotes dead objects through stale stack words

**Filed 2026-12-10** from [item 205](#item-205). Item 205 is about JopSim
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
- **Possibly related to [item 64](#item-64)** (GcStressTest's free memory falls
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
     are already ~half of Kfl's cycles ([item 179](#item-179)). Changes every
     ROM. Would also make JopSim and the board scan the same locals (item 205).
   - **Clear the dead stack above SP at a GC** does nothing -- the scan stops
     at SP; the stale words are inside live frames.
   - **Precise stack maps** from the linker (JOPizer knows each method's
     reference slots per pc): exact, no call cost, but a large change to
     JOPizer, the image format and both root scans.


<a id="item-207"></a>

### Item 207 — ~~CI runs no test in `jop.net` or `jop.setup`~~ — CLOSED 2026-12-10: both are in the unit job's filter, and a guard names any package that is not

**Found and closed 2026-12-10**, from [item 204](#item-204)'s full local
`sbt test` (1,202 passed, 16 failed).

- **What failed.** `EthDriverTest`, `NetStackTest` and `TcpHostTest` compile
  `java/net/src` against a stub `Const` (`JavaNetStack.scala`). Since
  e79caf5d (2026-12-08, items 121/122) `EthDriver` reads
  `Const.HAS_ETHERNET`, which the stub did not define, so all three suites
  failed at javac: 16 tests.
- **Why nothing saw it.** CI runs ScalaTest only through `testOnly <pkg>.*`
  filters, and `jop.net` and `jop.setup` were in none. The unit job's floor
  (`MIN_TESTS`) cannot notice a missing package: the others keep the count
  above it. `jop.system` and `jop.utils` stay out on purpose (they load
  gitignored Java images; the system sims run as `runMain` steps).
- **Fix.** The stub defines `HAS_ETHERNET = true`; `jop.net.*` and
  `jop.setup.*` join the unit job's filter (31 tests, all passing, reading
  only tracked files).

Guard: `.github/scripts/check-test-packages.sh`, in `make check-build`: every
package under `spinalhdl/src/test/scala/jop/` with a suite must be in a CI
`testOnly` filter or excluded by name with a reason. Red against HEAD's
`ci.yml` (named `jop.net` and `jop.setup`) and with `jop.io.*` removed.


<a id="item-208"></a>

### Item 208 — `xc7a100tDbFull` does not place: its GMII RX clock is on a pin that is not clock-capable

**Filed 2026-12-10** from items 8/168's Vivado runs (agent).

- Placement stops at `Place 30-574`: `e_rxc_IBUF` is on IOB_X1Y92 (pin L5),
  which is not clock-capable.
- `JopConfig.xc7a100tDbFull` passes `params = Map("gmii" -> true,
  "phyDataWidth" -> 8)` WITHOUT `"rxClkNotClockCapable" -> true`, which
  `xc7a100tDbEth` has -- so its generated XDC lacks the
  `CLOCK_DEDICATED_ROUTE FALSE` waiver.
- Its XDC also draws `CRITICAL WARNING [Vivado 12-4739] set_clock_groups ...
  clk_eth_ddr3_clk` (line 130); per earlier findings that may be only the
  synth-time parse -- judge it after link.

**What to do:** set the parameter (or derive it from the board's pin, so a
preset cannot forget it), update `constraint-snapshots/xc7a100tDbFull.snapshot`,
build it, and check the 12-4739 after link. Nothing builds this preset in CI
or cold-check, which is why it went unseen.


<a id="item-69"></a>

### Item 69 — ~~`"*" -> "hw"` forces hardware for a bytecode that has none~~ — FIXED 2026-08-31, and the premise was wrong

> **The heading states the cause backwards, and so did README.** Nothing forces
> `frem` anywhere: it was absent from `BytecodeConfig.all` entirely, and
> `resolve` only iterates that list, so a wildcard could never reach it.
>
> What actually happened: `frem` is implemented in Java
> (`JVM.f_frem` -> `SoftFloat32.float_rem`), and that library is compiled in
> only when `Const.SUPPORT_FLOAT` is set — which `ConstGenerator` derives from
> "does any REGISTERED float bytecode still resolve to Java". Give the FCU all
> the registered ones and the flag goes false, the library is dropped, and
> `f_frem` falls through to `JVMHelp.noim()`. Proven end to end: generating
> `Const.java` for `wukongFull` gave `SUPPORT_FLOAT = false` before the fix and
> `true` after.
>
> Fixed by registering `frem` (and `drem`) under a new `ImpConstraint.JavaOnly`,
> which a wildcard and a group key may not retarget while an explicit
> `frem: hw` is refused by name. Merged with [item 74](#item-74), which is the
> same defect filed twice.

**Found 2026-08-25**, first `DoAll` run on the converted Wukong DDR3 flow:

```
Conversion ok
FloatTestni 056818  019109  010  114
JOP: bytecode 114 not implemented
```

Bytecode 114 is **`frem`**, and it is implemented NOWHERE — not in
`asm/src/jvm.asm`, not in Scala. There is no hardware `frem` and no microcode
`frem`.

`wukongFull` sets `bytecodes = Map("*" -> "hw")`. That forces the HARDWARE
implementation of every bytecode, including one that has none, so
`resolveJumpTable` leaves the entry empty and the JVM traps at run time.
`ep4cgx150Serial` sets only `idiv` and `irem` to `hw`, leaves the rest at their
defaults, and `DoAll` passes 66/66 there — the difference is the wildcard, not
the board.

**Affects every `*=hw` preset**: `wukongFull`, `xc7a100tDbFull`, and the
dual-cluster half at `JopConfig.scala:1301`.

**Not the build-tree conversion, and proved so on hardware.** `wukongDdr3` --
same board, same DDR3, same generated constraints, same converted flow, and
`bytecodes = Map("idiv" -> "hw", "irem" -> "hw")` instead of the wildcard --
runs **DoAll 66/66 with `JVM exit!`**. The only difference between the two is
`"*" -> "hw"`.

| preset | bytecodes | LUTs | timing | DoAll |
|---|---|---|---|---|
| `wukongFull` | `"*" -> "hw"` | 20,514 | +0.349 ns | **dies at FloatTest, `frem`** |
| `wukongDdr3` | `idiv`, `irem` | 12,448 | +0.642 ns | **66/66** |

The converted flow's RTL is also byte-identical to the legacy path's, and
`wukongFull`'s fit reproduces the known-good 20,514 LUTs / +0.349 ns exactly.

**The wildcard needs to mean "hardware where one exists".** Silently producing a
jump-table hole for a bytecode with no implementation is the same failure shape
as [item 17](#item-17), where `needs*Compute` predicates understated CU
reachability and cost ten JVM tests.

> **The remedy proposed here would not have worked**, and the diagnosis above it
> was wrong. A `require` reading "`*=hw` names `frem`" could never fire: `frem`
> was not in `BytecodeConfig.all`, so the wildcard never named it. What the
> wildcard actually did was drive `SUPPORT_FLOAT` false and drop the software
> float library. Fixed 2026-08-31 by registering `frem`/`drem` as
> `ImpConstraint.JavaOnly`, which a wildcard may not retarget and an explicit
> `frem: hw` is refused by name.


<a id="item-70"></a>

### Item 70 — ~~the UART baud is stated three times and the three disagree~~ — CLOSED 2026-12-08: every flow reads the rate from its own build's summary

**Raised 2026-08-25**, after two boards in one session refused to download until
their build's own summary was read.

The rate a bitstream actually uses comes from the CONFIG. It is stated in three
places:

1. **A preset override** — `params = Map("baudRate" -> n)`. Only four presets set
   one: `wukongFull` 1 M, `ae115fbDdr2` 2 M, `colorlightI5Bram/Sdram` 1 M.
2. **A default** — `JopCoreConfig.uartBaudRate` falls back to **2 000 000** for
   every preset that does not override, which is most of them.
3. **Twelve Makefile constants** — `BAUD_RATE`, `UART_BAUD`, `DDR3_UART_BAUD`,
   `BAUD`: seven say 2 M, four say 1 M, and they are what `make download` and
   `make monitor` pass.

Nothing checks that (3) matches (1)/(2), and the bitstream only listens to
(1)/(2).

**Two failures from this in one session.** The Wukong DDR3 flow: the Makefile
says `DDR3_UART_BAUD := 2000000`, `wukongFull` says **1 M**, and downloading at
2 M produced "FPGA not responding" on BOTH the CH340N and the Pico — which reads
exactly like a dead board. Then `wukongDdr3` on the same board, same flow, says
**2 M**, so the correct rate flipped between two presets of the same memory type.

Earlier, the i5's `UartBaudTick` work was prompted by the same class of problem
from the other end: an integer divider that only produced the requested rate on
lucky clocks.

**What to do.** One rate everywhere unless a board cannot reach it — the CH340
boards are the known constraint, and 1 Mbaud is the rate every attached board has
demonstrated. Then:

- the Makefile constants should be DERIVED, not restated. Each build already
  emits its baud in `<Top>.summary.txt`, so `make download` can read it rather
  than carry a constant that is right by coincidence.
- a preset that overrides the rate should say why, at the override.

**Cheap partial fix available now**: `download.py` and `monitor.py` could take
the config directory instead of a baud and read the summary. That removes the
guess at the point where it actually bites, without touching any preset.

**2026-11-03: one board's own console fewer.** `alchitry-au-ddr3-test` kept a
console of its own -- a `BAUD_RATE = 1000000` constant and a `make monitor`
calling `../alchitry-au/monitor.py`, which does not exist -- and
`check-console-baud.sh` only printed it as a note, on every green run. The
exerciser now has a design object (`Ddr3ExerciserDesign`, stating its rate
once) and a `Ddr3ExerciserBuild` main, like the other exercisers, so its
Makefile takes `monitor` from console.mk: the unit's console, at the rate its
build summary records; `make monitor` on `jop-au-1` showed the exerciser's
PASS lines. The guard now FAILS on a board with its own console target; the
i5 (`colorlight-i5`, `BAUD := 1000000`) is the one named exception, and the
guard fails too if it stops being one. Red first: on the unfixed tree it named
`alchitry-au-ddr3-test`. Its `make program` pointed at a bitstream path under
the board directory that nothing writes since the build moved to
`build/ddr3Exerciser/`; fixed the same day, with five more like it (item 94).

**Closed 2026-12-08 — one statement of the rate, the config's, read by every
flow from the build it built.**

- **The Makefile constants are gone.** Items 125 and 126 replaced
  `console.mk`'s inline lookup and `run_bench`'s per-board rates with one
  reader, `fpga/scripts/summary_baud`, which takes the rate from the build's
  own summary.
- **`download.py` and `monitor.py` have no default rate.** They used to
  default to 2000000 and 1000000.
- **`colorlight-i5` was the last board with its own rate.** It kept
  `BAUD := 1000000` and a download target of its own. It now includes
  `console.mk`, as `colorlight-db-i5` does: the console by alias, the rate
  from the summary (1000000 for `colorlightI5Sdram`). Until a module is
  fitted on its ext board it still refuses to download, because no unit has
  a console for it.
- **The preset override and the default remain.** That is the config, the
  one place a rate is stated.

Guard: `.github/scripts/check-console-baud.sh` (in `make check-build`).

- It checks every board's flow against real summaries, now including
  `colorlight-i5`.
- It fails on any board with console targets of its own. Its exception list,
  which named `colorlight-i5`, is empty.
- Red with the old `colorlight-i5` Makefile restored: "own console targets,
  not console.mk's: colorlight-i5".


<a id="item-71"></a>

### Item 71 — the EP4CGX150 BRAM presets do not close timing at 80 MHz

**Found 2026-08-26** while filling in the hardware record for that board.

| preset | setup (Slow 100C) | TNS | on hardware |
|---|---|---|---|
| `ep4cgx150BramSerial` | **−2.544 ns** | −170.3 | prints `Hello World!` |
| `ep4cgx150Bram` | **−3.745 ns** | −447.9 | nothing — no app is embedded |
| `ep4cgx150BramGc` | **−2.870 ns** | −238.9 | 180 bytes of garbage |

All three run at `clkFreq = 80 MHz`, the board's maximum. The SDRAM presets on
the same board close comfortably (`ep4cgx150Serial` +0.626 ns), so this is
specific to the BRAM configurations.

**`BramSerial` passing is the dangerous part.** It downloads and prints
`Hello World!` on a bitstream missing timing by 2.5 ns, and was recorded here as
a hardware pass on that basis before anyone looked at the slack. This document
already says why that is worthless -- *a passing DoAll on a violated bitstream
proves nothing; it can misbehave arbitrarily and the failure would be
intermittent* -- and the check was skipped anyway.

**FIXED three ways.**

*1. The cause.* The critical path is the BRAM READ-DATA path, identical in all
three builds: from an M9K address register inside `BmbOnChipRam`, through the
memory's clock-to-out, through the read mux across the block array, through the
BMB response fabric and into `BmbMemoryController.rdDataReg` -- and on to the
UART FIFO -- in ONE combinational cycle. 15.1 ns for a 32-block array, 16.3 ns
for the 126 blocks the 512KB preset needs, against a 12.5 ns period.
`ep4cgx150Serial` closes at +0.626 ns on the same device at the same 80 MHz
because `BmbSdramCtrl32` REGISTERS read data and breaks the path. Array size is
the SECONDARY term: 32 blocks is already 2.5 ns over.

*2. Why nobody noticed for five months.* `dram_pll.vhd` used to be hardwired to
60 MHz whatever the preset declared, so the silicon ran at 60 while the `.sdc`
claimed 80 -- violated on paper, fine in practice. The declared frequency was
understood to be decorative, and `ep4cgx150BramSmp`'s doc comment says so in as
many words. `DramPllGen` generates the PLL from the preset now
(`clk1 = 50 MHz x 8 / 5 = 80`), which made the declared frequency real and the
violation real with it. **A comment explaining why a value can be ignored
outlives the reason.**

*3. The fix.* Reclocked, all three now MET, all verified on hardware:

| preset | clock | slack | hardware |
|---|---|---|---|
| `ep4cgx150BramSerial` | 60 MHz | **+0.968** | `Hello World!` 3/3 |
| `ep4cgx150BramGc` | 60 MHz | **+0.745** | `Hello World!` (after item 72) |
| `ep4cgx150Bram` | 50 MHz | **+0.388** | fit only -- embeds no app |

`ep4cgx150Bram` needs the lower clock for its 126-block array; it still missed by
0.431 ns at 60 when the others had cleared. `ep4cgx150BramGc` sets 60
explicitly rather than inheriting, so shrinking the base's memory cannot
silently reclock it.

**`hw_verify.py` now REFUSES a violated bitstream** (`--allow-violated` to
override, and the log line records the override). It reads the timing report
that sits beside the bitstream, for all three toolchains: Quartus `.sta.rpt`
(worst setup slack over EVERY corner, not a corner picked by name), Vivado
`fit_summary.txt`, and nextpnr's log -- taking the LAST Fmax verdict per clock,
never the first, because the post-place estimate and the post-route result
disagree (32.56 MHz FAIL then 49.40 MHz PASS on the i5). Every log line now
carries `timing=MET|VIOLATED|unknown`, and a run whose timing is not MET prints
`NOT A VERIFICATION`.

**Two smaller things found alongside**, both config rather than conversion:

- `ep4cgx150Bram` embeds NO application. `JopTopVerilog` sets a `jopFile` only
  for `ep4cgx150BramGc`, so the plain preset produces a bitstream with an empty
  main memory. It is a fit-measurement configuration, not a runnable one, and
  nothing said so.
- `ep4cgx150BramGc`'s garbage output was NOT this violation -- see item 72. It
  survived the reclock unchanged. Attributing it here would have been wrong, and
  plausible.


<a id="item-72"></a>

### Item 72 — every FPGA build got the SERIAL microcode, whatever its boot mode

**Found 2026-08-26**, chasing item 71's leftover symptom. `JopTopVerilog`
resolved the microcode tree with the CONSTANT `MicrocodePaths.serialDir`:

```scala
val withMif = MifPathOverride(config, layout.relativeTo(prjDir, MicrocodePaths.serialDir))
```

`MicrocodePaths` is keyed by `BootMode` precisely so this cannot happen, and its
own doc comment describes `serialDir` as *"the serial directory, which the FPGA
flows load their microcode from"* -- true of every FPGA preset except the
`BootMode.Simulation` ones, which is the assumption that made a constant look
safe. Fixed to `MicrocodePaths.dir(config.system.bootMode)`.

**The symptom was `ep4cgx150BramGc` emitting ~180 identical non-ASCII bytes.**
It boots from preloaded BRAM, was handed the serial boot ROM, and sat in the
download handshake emitting its sync byte forever. It now prints `Hello World!`
from BRAM on hardware.

**Worth noting how nearly this was mis-attributed.** The same preset ALSO missed
timing by 2.870 ns (item 71), which is a complete and plausible explanation for
garbage on a UART. Reclocking it to 60 MHz made timing MET and the garbage
continued unchanged -- only then did the boot ROM come into view. Two independent
defects on one preset, the louder one fully capable of masking the quieter.

Scope: `ep4cgx150Bram`, `wukongBram`, `wukongBramFull` are the other
`BootMode.Simulation` presets. None embeds an application, so none could show
the symptom.

<a id="item-73"></a>

### Item 73 — ~~`ep4cgx150DbVgaDma` misses by −1.011 ns~~ — CLOSED 2026-12-09: the Altera SDR bridge registers its command; every seed meets

Not the BRAM path of item 71 -- a different subsystem. The four worst paths all
END at the same node:

```
BmbSdramCtrl32|AlteraSdramAdapter|altera_sdram_tri_controller|efifo_module|entry_1[40]
```

and start from `BmbMemoryController` (`bcFillCount`, `addrReg`) and from
`VgaBmbDma`'s clock-crossing FIFO. That is two masters arbitrating into the
SDRAM controller's command FIFO, with the arbitration mux on the critical path.
Lowering the clock would close it, but that is a workaround for a real
arbitration path rather than a fix, so it is left open and the preset is
**unverified**. It is the board's only remaining violated flow.

**Closed 2026-12-09** (agent, then merged; 0b631514, 5096eb46).

- **The path, as described:** one cycle from the masters (BmbMemoryController
  `addrReg`/`bcFillCount`, the stack's `a`, VgaBmbDma's clock-crossing FIFO)
  through the BMB arbiter, `BmbSdramCtrl32`'s 32→16 split and its `+1`
  address adder, and AlteraSdramAdapter into `efifo_module|entry_*` (the
  address field).
- **The fix:** `BmbSdramCtrl32` registers its BMB command
  (`io.bmb.cmd.m2sPipe()`, in front of the split) whenever `useAlteraCtrl` --
  **every Altera SDR preset**, the scope chosen by the user: every EP4CGX150
  preset including SMP, `minimum`, CYC5000, MAX1000 SDR and EP4CE6.
  SdramCtrlNoCke (every sim, non-Altera 16-bit SDR), `BmbSdramCtrlWide`
  (Colorlight), DDR2/DDR3 and BRAM builds are unchanged. `registerCmd =
  Some(true|false)` forces it for measurement. Throughput is unchanged (m2sPipe
  ready is `!valid || ready`); latency is one cycle per BMB command.
- **Timing**, final STA, worst corner Slow 1200 mV 100 C, Unconstrained Clocks 0:

  | `ep4cgx150DbVgaDma` | seed 1 | 2 | 3 | 4 | 5 |
  |---|---|---|---|---|---|
  | before, WNS (ns) | −0.289 | +0.035 | −0.950 | −0.867 | −0.816 |
  | after, WNS (ns) | **+0.170** | **+0.499** | **+0.190** | **+0.545** | **+0.333** |

  Into the efifo: −0.95 → +4.7..+5.1 ns; the arbiter path now ends at the new
  register with ~+0.93 ns. `ep4cgx150Serial` over seeds 1-4: +0.463..+0.790
  off, +0.462..+1.180 on -- not worse (worst path there is fetch RAM →
  microcode ROM, unrelated).
- **Cost:** DoApp on SDR at 80 MHz, Kfl 12,941 → 12,545/s (−3.1 %); every
  transaction category exactly +1.00 cycle. 2-core SMP SDRAM boot +4.8 %.
- **Hardware:** the EP4CGX150 has no blaster attached. The CYC5000 (Cyclone V,
  Altera SDR controller, so it carries the register) ran **DoAll 68/68,
  timing MET** at d26c4e43. Its 2-core preset does not fit the device, with or
  without the register -- filed as [item 204](#item-204).
- **Watch:** VgaDma's new worst path is unrelated to the SDRAM -- StackStage
  `a` → the Ethernet `MacRxBuffer` read address, +0.170 ns at seed 1 (−0.289
  there before the fix too).
- `DoAppMemTimeSdrSim`'s 400M-cycle cap stops it inside UdpIp, so it gives no
  UdpIp or Lift score (its comment's ~260M estimate is wrong).

Guard: `spinalhdl/src/test/scala/jop/memory/SdramCommandRegisterTest.scala`. It
walks the generated `BmbSdramCtrl32` backwards from the adapter's
`io_bus_cmd_*` inputs through `assign`s and `always @(*)`, stopping at
flip-flops, and fails if it reaches an `io_bmb_cmd_*` input port. Red on the
parent (address, data, mask, valid, opcode, length and context all reached); a
`registerCmd = Some(false)` control shows the walk reaches the address.
`BmbSdramCtrl32Test` runs its five tests with the register off and on.


<a id="item-74"></a>

### Item 74 — ~~item 69 is wider than `"*" -> "hw"`~~ — MERGED into [item 69](#item-69), FIXED 2026-08-31

> **CORRECTED 2026-09-10 (audit of closed items).** The body still states
> *"`frem` (0x72) has no `BytecodeEntry` at all … `frem` is simply absent"*.
> That was the defect; this item's own fix added it, and
> `JopCoreConfig.scala:230` now reads
> `BytecodeEntry("frem", 0x72, "float", Java, JavaOnly)`. The heading is struck
> through but the body reads as a current statement of the registry.
>
> Also unclosed: `ep4cgx150HwFloat` is recorded as built and MET but **not
> verified on hardware**, and no post-fix record exists.

`ep4cgx150HwFloat` was built and run on hardware for the first time on
2026-08-26 and dies exactly as `wukongFull` does:

```
FloatTest
JOP: bytecode 114 not implemented
```

**It does NOT use the wildcard.** It sets `bytecodes = Map("idiv" -> "hw",
"irem" -> "hw", "float" -> "hw")`. Item 69 says the defect "affects every `*=hw`
preset" and names three; the **`float` group key reaches it too**, so the list
was incomplete and the framing -- *the difference is the wildcard* -- was wrong.

**`frem` (0x72) has no `BytecodeEntry` at all.** Every other float bytecode is in
`BytecodeConfig.all` -- fadd, fsub, fmul, fdiv, fneg, i2f, f2i, fcmpl, fcmpg --
and `frem` is simply absent, so nothing in `resolveJumpTable` can reason about
it. That is the likelier root than either key: a bytecode outside the table
cannot be given an implementation by a config that only knows about the table.
The exact mechanism by which `float -> hw` drops it has NOT been traced; what is
established is the three facts above.

`ep4cgx150HwFloat` is therefore **built and MET (+0.684 ns, 13,714 LE) but
NOT verified** -- it fails for a real reason, on a defect it shares with
`wukongFull` and `xc7a100tDbFull`.

<a id="item-75"></a>

### Item 75 — ~~`ep4cgx150HwMath` is a duplicate of `ep4cgx150Serial`~~ — CLOSED 2026-12-08: it adds `imul` in hardware, and its test asserts the difference

Built for the first time on 2026-08-26. Its generated Verilog is **byte-identical
to `ep4cgx150Serial`'s** apart from the git-hash comment, and both fit at
11,112 LE.

```scala
def ep4cgx150HwMath = base.copy(... bytecodes = Map("idiv" -> "hw", "irem" -> "hw"))
```

`ep4cgx150Serial` already sets exactly that (`JopConfig.scala:507`). The preset
meant something when the base did not, and the base changed underneath it.

**It still looks maintained.** `JopConfigTest` asserts *"ep4cgx150HwMath preset
has IntegerComputeUnit"*, which passes because `ep4cgx150Serial` has one -- the
test never checks that the preset is DISTINCT from its base, so it would pass if
the preset were deleted and aliased. `system-configuration.md` lists it as a
separate configuration in two tables.

**Do not "verify" it on hardware.** A DoAll run would produce a green line for a
bitstream already verified under another name -- coverage that reads as two
configurations and is one. Either give it a distinguishing setting or retire it;
that is a decision, not a cleanup.

**Closed 2026-12-08 — fixed the day it was filed, and never closed.**

- **The fix.** Commit 619b844d (2026-08-26) gave the preset
  `bytecodes = Map("int" -> "hw")`: the whole integer group, `imul`
  included, where `ep4cgx150Serial` has only `idiv`/`irem` in hardware.
- **The test asserts what the preset adds, not what it inherits.** A second
  `JopConfigTest` test, "ep4cgx150HwMath differs from its base — imul is the
  whole point", asserts that the preset has `imul` in hardware and that the
  base does not.
- **Rechecked 2026-12-08.**
  - The normalised Verilog differs from `ep4cgx150Serial`'s by 90 lines,
    most of them the multiplier.
  - The test is red with the preset put back to `idiv`/`irem` ("imul must be
    Hardware, or this IS ep4cgx150Serial").
  - `system-configuration.md`'s compute-unit table still said "ICU
    (idiv+irem)" and is corrected.
- **Not run on hardware.**

Guard: `JopConfigTest` "ep4cgx150HwMath differs from its base — imul is the
whole point".


<a id="item-76"></a>

### Item 76 — the 4-core BRAM SMP stall is gone, cause unknown

`ep4cgx150BramSmp` exists to bisect a failure: at 4 cores SmpGcTest passed in
simulation on both memory models but STALLED on the board with one core starving
deterministically, and its comment concluded *"the remaining difference is
silicon itself."* Built and run for the first time under the new tree on
2026-08-26:

| clock | timing | hardware |
|---|---|---|
| 50 MHz | **MET +1.906 ns** | **`SMPGC OK`, 4 cores** |
| 60 MHz | VIOLATED −0.629 ns | also prints `SMPGC OK` -- NOT a verification |

**The stall does not reproduce.** Something fixed it between then and now and
**which fix is not established** -- the plausible candidates (the CmpSync
reentrancy fix, the GC work) were never tested against this preset.

**Timing closure was the obvious explanation and it is REFUTED.** The preset
defaulted to 60 MHz, which misses by 0.629 ns, and an unclosed design starving
one core is exactly the right shape of story. So the violated build was run
deliberately (`--allow-violated`) and it passes too. One run each -- enough to
kill the hypothesis, not enough to certify the 60 MHz build, which the log
records as `timing=VIOLATED!OVERRIDDEN` and `NOT A VERIFICATION`.

The default is now **50 MHz**, which closes. The 4-core critical path REVERSES
direction relative to the single-core BRAM presets: it runs from core 3's
`BmbMemoryController.addrReg` INTO the shared `BmbOnChipRam` port-A address and
write-enable registers -- four cores arbitrating for one on-chip memory, not the
read-data path out of it (item 71).

**Do not treat this preset as still demonstrating the original defect.**

### Gotcha — `JOP_PRESET` must carry the SAME arguments as `CFG`

Building the Java tree with `JOP_PRESET="ep4cgx150BramSmp"` while the RTL was
built with `CFG="ep4cgx150BramSmp 4 50"` puts the `.jop` under
`build/ep4cgx150BramSmp/` and the bitstream under
`build/ep4cgx150BramSmp-4-50/`. Both commands succeed. `hw_verify` then reports
no image, and the near-miss is worse: a bare preset RESOLVES (to the argument
defaults), so the app tree is built against a different configuration than the
hardware without anything failing.

`BuildLayout` keys on the invocation precisely so two configurations cannot
collide; it cannot help when the operator hands the two halves of one build
different invocations.


<a id="item-77"></a>

### Item 77 — the EP4CGX150 SDRAM Makefile, 701 lines to 195

Converted 2026-08-26 onto `fpga/quartus.mk`. It was the last board Makefile
carrying its own copy of the Quartus flow, and the biggest.

**Cold-verified.** `build/ep4cgx150Serial` deleted and rebuilt end to end through
the new file: fit summary **byte-identical** to the known-good apart from its
timestamp line, timing +0.626 ns unchanged, and **DoAll 66/66** on hardware.

**The bug that prompted it.** `program-smp` programmed
`output_files/jop_smp_sdram.sof` -- the pre-build-tree in-tree path, whose newest
copy was from **23 August** -- while the current bitstream sat in
`build/<config>/`. The comment on `program` recorded that exact defect being
fixed *for `program`*; the SMP twin fifteen lines below was left as it was. Now
an alias for `smp-program`, which re-enters the parameterised rules.

**~150 lines were flows that could not run.** `generate-smp8` invoked
`jop.system.JopSmp8TestVerilog` and `generate-flash-boot` invoked
`jop.system.JopCfgFlashTopVerilog`; **both mains were deleted in `7258661` on
2026-03-13**, five and a half months earlier. Their build, program and full
targets, and the `flash-image`/`flash-jic`/`program-flash` chain hanging off the
flash-boot `.sof`, all went with them. `microcode-flash` ran `make flash` in
`asm/`, where the target is `flash-altera` -- dead the same way.

**Nothing failed, because nothing invoked them.** A Makefile target is only
checked when someone runs it, so a dead one is indistinguishable from a working
one until the day you need it. The same is true of the `.qsf` files they
referenced, which were still tracked.

Also removed: **nine `.cdf` generators**, eleven near-identical lines each.
`quartus_pgm` takes an explicit operation, so the `.sof` goes to it directly.

**Kept deliberately:** `assert-device` (this board shares the Terasic
USB-Blaster with the A-E115FB, and programming the wrong one succeeds silently),
which is why `program` wraps `program-sof` rather than using it; and the
`config_flash_exerciser` / `flash_programmer` in-tree builds, still blocked on
the config-flash pad abstraction. `microcode` moved into `quartus.mk` -- it was
identical on every board.

`uart_test.qsf` is now orphaned here: no target references it, and `UartTestTop`
still exists. It belongs in `bringup/` with the other jigs.


<a id="item-78"></a>

### Item 78 — the A-E115FB DDR2 project generates, and what that took

`ae115fbDdr2` builds from a fully generated Quartus project (2026-08-26).
Assignment-identical to the hand-written `jop_ddr2.qsf`: **506 = 506, zero
differences** either way. Timing **MET on every corner** -- +1.050 ns (Slow
100C), +1.305 (Slow -40C), +1.397 (Fast -40C) -- against the +0.584 ns recorded
for the hand-built August bitstream. 28,614 LE. It programs.

**HARDWARE-VERIFIED**: `DoAll` **66/66, three runs of three**, from the generated
project. (Written first as "not verified, console not patched through"; the
console was connected and the runs were done.)

Both CH340s are attached now and separate correctly by `iProduct` -- `ae115fb`
resolves to `USB2.0-Serial`, `wukong` to `USB Serial` -- which is the only thing
that distinguishes them, since neither carries a serial number.

**Quartus 18.1 runs the generated Tcl unmodified** -- 0 errors, 0 warnings. That
was the main risk (Cyclone IV DDR2 ALTMEMPHY is unsupported past 18.1) and it is
cleared.

Five things were wrong, and only the first was expected:

**1. The DDR2 pins are SOURCED, not transcribed.** `ddr2_pins.qsf` holds ~380
instance assignments of six kinds, and only two of them -- location and
`IO_STANDARD` -- are pin facts. `MEM_INTERFACE_DELAY_CHAIN_CONFIG`,
`OUTPUT_ENABLE_GROUP`, `CKN_CK_PAIR`, `PAD_TO_CORE_DELAY` and
`CURRENT_STRENGTH_NEW` are ALTMEMPHY and SODIMM properties emitted by the vendor
tool. Transcribing them into Scala would make a second copy of a vendor artifact
free to drift from its reference. New `Board.constraintFiles` has the generated
Tcl `source` the file instead -- one source of truth, which is the point.

**2. The board had no clock and no reset.** `PinResolver` finds the clock via a
`CLOCK_*` device and the reset via a `SWITCH`, and `Board.AE115FB` declared
neither -- so the generated project assigned neither and left the 50 MHz input
for the fitter to place wherever it liked. Exactly the floating-SW1 defect of
item 57. Added `CLOCK_50MHz` -> `PIN_AB11` and `SWITCH` reset -> `PIN_N21`.

**3. `PIN_` prefixes are inconsistent in board data**, and a bare name is not an
error: `set_location_assignment A5` names a different KIND of location, so the
pin silently goes unassigned. Altera boards are written both ways because the
Xilinx and Lattice entries in the same table legitimately use bare names.
Normalised in `QsfGenerator`, the only generator that emits `.qsf`, so the data
cannot get it wrong.

**4. The DRAM tops have a reset PORT even though they have no reset BUTTON.**
`resetInput` returned None for DDR2/DDR3 on the grounds that wiring a button into
a per-controller reset is real RTL work -- true, and beside the point:
`ddr2Ctl.io.global_reset_n` is driven from `ClockDomain.current.readResetWire`,
which SpinalHDL materialises as a top-level `reset` input. The port exists
regardless, and omitting it left a REQUIRED INPUT unassigned.

**5. nCEO, and the cost of fixing it in the wrong place.** The A-E115FB puts
`mem_addr[10]` on nCEO, which the configuration-pin releases do not cover, so the
fit failed with `Can't place multiple pins assigned to pin location Pin_K22`.
Adding `CYCLONEII_RESERVE_NCEO_AFTER_CONFIGURATION` for every Cyclone board --
consistent with the block it sits in -- is **not free**: the EP4CGX150, which
does not need it, grew 27 LEs and lost 0.084 ns (11,112 / +0.626 became 11,139 /
+0.542). It is gated on **board AND family** now: the board says whether it needs
it, the family says whether the assignment exists at all. Neither alone is
enough, since emitting an assignment a family does not have makes Quartus REFUSE
the project, as `ACTIVE_SERIAL_CLOCK` already does on Cyclone V. EP4CGX150
re-verified back at 11,112 / +0.626.

<a id="item-78b"></a>

### Item 78b — a vendor DRAM PHY owns its own clock constraints

> **Rediscovered the hard way 2026-08-31.** This item had no anchor and nothing
> linked to it, so writing `GeneratedConstraintsTest` I asserted that every
> board emits a `create_clock`, watched the A-E115FB fail, and briefly took it
> for a serious defect in a board validated on hardware the day before. The fact
> below is what settles it, and the STA report confirms it independently:
> "Unconstrained Clocks: 0", worst-case setup slack +1.050 ns.
>
> An item that cannot be linked to is an item that gets rediscovered.

The generated `.sdc` created the board clock and called `derive_pll_clocks`,
which is right for every other Altera board and wrong here. ALTMEMPHY ships
`ddr2_64bit_phy_ddr_timing.sdc` (pulled in by its `.qip`) and already does both.
Doing it again re-derived the PHY's internal clocks under our constraint instead
of its own, and the board went from the **+0.584 ns** its hand-written project
achieved to **-4.807 ns, TNS -14,397** -- identical RTL, identical pins.

`TimingConstraints` now emits, for Altera + DDR2, only what the PHY does not own:
the four JOP-side I/O false paths. That reproduces the hand-written
`jop_ddr2.sdc` exactly, whose header said so in one line all along.

**Adding a constraint is not conservative.** The instinct that a generated `.sdc`
should say MORE than a hand-written one had it backwards; here the extra two
lines cost 5.4 ns.

### Gotcha — `hw_verify.py` took 2m09s on a DDR2 timing report

The DDR2 `.sta.rpt` is **297,552 lines** of very wide tables and the corner-header
regex backtracked across all of them -- reading as a hang, on a script whose
whole purpose is to fail fast. A substring test before the regex: **0.081s**,
same answer.


<a id="item-79"></a>

### Item 79 — the A-E115FB Makefiles: one converted, one retired

**`fpga/a-e115fb-ddr2`** is on `quartus.mk` (2026-08-26), with
`QUARTUS_DIR ?= /opt/altera/18.1/quartus` -- the include already took it with
`?=`, so pinning the version cost one line. Cold-rebuilt through the new file:
fit identical apart from the timestamp, **DoAll 66/66 three runs of three**.

Quartus **25.1 Lite still supports Cyclone IV E**, so only the DDR2 path needs
18.1, not the device. Worth knowing before pinning anything else to 18.1.

The DDR2 **exerciser** stays in-tree: it is a standalone
`Ddr2ExerciserTopVerilog` design rather than a preset, so converting it means
giving it a `BoardDesign` as the SD and SDRAM exercisers have. Left alone
because the JOP path it existed to unblock now works end to end.

**`fpga/a-e115fb-bram` is RETIRED.** It contained a Makefile and nothing else --
no `.qsf`, no `.qpf`, so `quartus_map jop_bram` had nothing to compile -- and its
`generate` target ran:

```
sbt "runMain jop.system.JopTopVerilog ep4cgx150Bram"
```

**another board's preset**, a Cyclone IV GX config aimed at a Cyclone IV E
project. Same shape as item 66, where the dbfpga flow ran `ep4cgx150Serial` into
a 95-pin project. No `ae115fbBram` preset has ever existed.

Two docs referenced it and both were stale: `stage1-card-table-design.md` still
said "no DDR2 build yet", and `pico-dirtyjtag-setup.md` used it as the
`program-djtag` example for a board that programs over the shared Terasic
blaster, its own Pico being blocked on level shifters. Both corrected.

### Gotcha — the stale baud note that nearly caused a regression

`ae115fbDdr2` declares 2 Mbaud at 75 MHz, and both a memory note and a comment
in the Makefile said that is impossible: 75/(2 x 5) = 7.5, so the divider
rounds to 8 and the rate is 7 % off. **Superseded.** `jop.io.UartBaudTick` was
made FRACTIONAL on 2026-08-18 -- *because of this board* -- and accumulates a
fractional phase instead of an integer divider, reaching 2 Mbaud within
0.0006 %. The preset's own comment says so; the Makefile comment next to it did
not, and even flagged itself "Unverified".

Reading the note instead of the code would have "fixed" a working configuration
down to 1 Mbaud. DoAll 66/66 at 2 Mbaud settles it.


<a id="item-80"></a>

### Item 80 — ~~`PerfCounterVerifySim` fails, and has been failing~~ — FIXED 2026-08-30

`sbt test` on 2026-08-26: **651 succeeded, 1 failed**.

```
[Warning] UNASSIGNED REGISTER (toplevel/jopSystem/pipeline/cu/icu/resultReg : UInt[64 bits])
          with init value, please apply the allowUnsetRegToAvoidLatch tag if that's fine
    at jop.core.IntegerComputeUnit.<init>(IntegerComputeUnit.scala:50)
```

The ICU's 64-bit `resultReg` has no driver, and elaboration refuses.

**PRE-EXISTING, established by bisect rather than assumed.** It fails identically
at `c022296`, before any of this session's changes: same register, same message,
same ~48 s. The failing harness builds `JopCoreConfig` directly with default
bytecodes, so it never sees the `ep4cgx150HwMath` change that made `imul`
hardware -- but "it can't be mine" is a hypothesis, and checking it cost one
worktree.

**The first bisect attempt was worthless and looked conclusive.** The test
"failed at base" in 37 ms -- because `java/apps/JbeBench/JbeBench.jop` is a
gitignored artifact that does not exist in a fresh worktree, so it failed on a
missing file rather than on the defect. A pass/fail comparison across trees is
meaningless until both trees fail the same WAY. Copying the fixture in gave the
real answer. This is the gitignored-artifact CI trap wearing a different hat.

**Not diagnosed.** Whether `resultReg` lost its driver or never had one under
this particular `JopCoreConfig` (no `bytecodes` map, so ICU ops take their
defaults) is open.

<a id="item-81"></a>

### Item 81 — Build port, phase 0: closing the conversions I left half-open

The five-step conversion loop ends with **delete the hand-written file**. On two
boards I ran steps 1-3 and 5, proved the generated project equivalent, and then
did not run step 4 -- leaving a hand-written `.qsf` sitting beside a generated
one, which is exactly the "which did the build read?" ambiguity this workstream
exists to remove.

**Ten tracked files deleted**, all with generated equivalents and no Makefile or
Tcl referencing them:

| board | files |
|---|---|
| `a-e115fb-ddr2` | `jop_ddr2.{qsf,sdc,qpf}`, `jop_ddr2_smp.{qsf,qpf}` |
| `cyc5000-sdram` | `jop_cyc5000.{qsf,sdc,qpf}`, `jop_smp_cyc5000.{qsf,qpf}` |

Both boards' `smp` targets already re-enter `quartus.mk` with the right `REV`,
so the SMP project regenerates from `setup_proj.tcl`. `ddr2_pins.qsf` stays --
it is `Board.constraintFiles` now -- as do the exerciser projects.

**Three leftovers from my own conversions, found while checking the above.**
The CYC5000 conversion was sloppier than the EP4CGX150 one:

- **Four variables nothing read.** `BAUD_RATE = 2000000` was the worst: it
  *looked* like the authority on the wire rate while `console.mk` was deriving
  `BAUD` from the build's own summary. Editing it would have changed nothing --
  the item 70 hazard, re-created by the very commit that removed it elsewhere.
  `SERIAL_PORT` and `JOP_FILE` were subtler: set with `?=` *before* the include,
  so they SHADOWED `console.mk` rather than being dead. `JOP_FILE` pointed at
  the in-tree `java/apps/Smallest/HelloWorld.jop`, not the build tree's copy --
  a live bug. Deleting all four let `console.mk` do its job; `console-info` now
  reports the same port and the same 2000000, read from the bitstream.
- **A second `.cdf` generator rule**, byte-identical to the first, whose
  prerequisite `$(SOF_SMP_FILE)` was **never defined anywhere**. The whole
  `.cdf` class is gone now, as on the EP4CGX150: `quartus_pgm` takes an explicit
  operation, so the `.sof` goes to it directly.
- **A header advertising six targets that did not exist** -- `all`, `run`,
  `full`, `full-smp`, `build-smp`, `generate-smp`. `all`, `full` and `run` were
  dropped by the conversion itself and nothing noticed. Restored; the rest
  corrected to the real names. 146 -> 106 lines, every target dry-run.

**The `build_exerciser` macro is gone.** The EP4CGX150 commit that deleted nine
`.cdf` generators added, in the same file, a `define build_exerciser` carrying
its own copy of `quartus_sh` plus the four `quartus_*` commands -- a SIXTH copy
of the flow, in the file whose header records removing the other five. What
genuinely varies between an exerciser and a JOP preset is only which generator
main runs and whether that main also wrote the project, so `quartus.mk` grew
exactly two knobs:

```make
GEN_MAIN          ?= jop.system.JopTopVerilog
GEN_ARGS          ?= $(CFG) buildtree
GEN_MAKES_PROJECT ?= no
```

An exerciser sets all three and re-enters the same rules. The `cfgName` and
`revision` inside each `*Build` main are exactly the `CFG` and `REV` passed, so
the two halves cannot drift. Both branches dry-run verified: the exercisers emit
the identical command sequence the macro did, and programming now goes through
`program-sof` -- resolving the cable by serial -- instead of a hand-copied
`quartus_pgm` line.

**Net: 1,509 lines deleted, 122 added.** All five `quartus.mk` boards still
dry-run clean, and a config with no build directory still fires the full
eight-step chain.

**Also fixed:** `implementation-notes.md` claimed `make full-smp` and named the
two deleted `.qsf` files, and said the PLL frequency is configurable in
`dram_pll.vhd` -- superseded by `DramPllGen`. A comment explaining why a value
can be ignored outlives its reason.

<a id="item-82"></a>

### Item 82 — Flash boot was removed as collateral (OPEN)

> **The heading used to end "and the docs still say it works".** That half is
> fixed: `README.md`, `docs/boards/flash-boot.md` and
> `docs/boards/flash-boot-artix7.md` all carry a REGRESSED warning. The
> capability is still gone, which is what keeps this open.

Found during the phase 1 board audit, from a question that looked like
bookkeeping: the Alchitry Au keeps its UART flash programmer but the flash-boot
JOP top it programs lost its main in commit `7258661`. Pulling on that gives a
much larger answer.

**Both boards booted autonomously from SPI flash, and both were fully verified.**
`docs/boards/flash-boot-artix7.md` records every milestone as Done, ending with
"Autonomous boot after power-cycle"; `docs/boards/flash-boot.md` says the
EP4CGX150 version "boots autonomously ... with no JTAG connection needed" and
calls the Artix-7 one "also fully working".

**Commit `7258661` (2026-03-13), "Remove IoConfig and legacy tops
JopSdramTop/JopDdr3Top", deleted both flash entry points.** `JopSdramTop.scala`
(928 lines) and `JopDdr3Top.scala` (925 lines) carried `JopCfgFlashTopVerilog`
and `JopDdr3FlashTopVerilog` respectively. The commit message says it moved the
Makefiles "to use JopTopVerilog preset names" -- and it did, for every SERIAL
flow. It provided no flash equivalent, and **no `JopConfig` preset anywhere sets
`bootMode = BootMode.Flash`.**

**Everything around it survived, which is why nothing noticed:**

| piece | state |
|---|---|
| `BootMode.Flash`, `JumpTableInitData.flash`, `MicrocodePaths` | live, keyed on the mode |
| `asm/Makefile` `flash-altera` / `flash-alchitry` | live -- `flash-altera` is in `all` |
| `build/microcode/flash/` | populated right now |
| `FlashProgrammerTop`, `FlashProgrammerDdr3Top` | live, unaffected |
| flash XDC/QSF, Vivado Tcl, `make_flash_image.py`, `flash_program.py` | all present |
| the two generator mains | **deleted** |
| a preset selecting flash boot | **never existed** |

So the tree still builds flash microcode on every `asm` run, for a boot mode no
configuration can select, and has done for five and a half months.

**This is the "validated records decay silently" pattern, one level worse.**
There the record went stale while the code still worked; here the CODE PATH was
removed and the record kept asserting success. Both share the root cause: no CI
job builds an FPGA, so nothing re-derives these claims. The Makefile targets
surviving their implementation is what made it invisible -- `make generate-flash`
failed with an sbt "class not found", which reads like a local environment
problem rather than a deleted feature.

**The fix is a preset, not a Makefile.** An `auFlash` and an `ep4cgx150Flash`
with `bootMode = BootMode.Flash` restore both boards through the normal
`JopTopVerilog <preset>` path, and the flash-boot flow becomes ordinary
config-driven work rather than two bespoke tops. That is the right shape and it
is exactly what the deleted commit was trying to achieve -- it simply dropped
this mode on the way.

**Done meanwhile:** `make generate-flash` on the Alchitry now fails with an
explanation instead of a class-not-found, and both flash-boot docs carry a
REGRESSED banner so the next reader is not misled the way this audit nearly was.

**Not started:** the presets themselves. Neither board has been re-verified.

<a id="item-83"></a>

### Item 83 — Build port, phase 1: auditing the flows before deduplicating them

Three questions per flow: does its generator main exist, does its Tcl exist, is
there a hardware record. Asked before any conversion work, because ~150 of the
EP4CGX150's 701 lines turned out to be **dead rather than duplicated** -- and
deduplicating dead code is worse than leaving it, since the result looks
maintained.

| board | outcome |
|---|---|
| Alchitry Au | 4 flows retired, 252 -> 151 lines, 25 -> 11 Tcl. Flash boot is item 82 |
| MAX1000 | `program` and `download` REPAIRED -- `download` called a nonexistent class in a nonexistent jar |
| DB_FPGA V5 | **live wrong-board hazard fixed** (below) |
| Wukong | 3 orphaned `bench_*.tcl`; kept, see below |
| `ep4cgx150-sdram-test` | foldable onto `quartus.mk` now that `GEN_MAIN` exists (phase 2) |
| `alchitry-au-ddr3-test` | still on the legacy in-tree path |
| Colorlight i5 | closed -- no shared include warranted for a single ECP5 |

**The DB_FPGA V5 could program the wrong board, today.** Its `BUSDEV ?=` was
empty, with a comment instructing the reader to pass the probe selection by
hand. Two dirtyJtag probes are attached to this host right now -- the Wukong's
Pico 2 W at `001:014` and this board's RP2040 at `001:039` -- and a bare
`-c dirtyJtag` takes the lower one. So `make ddr3-program` here programmed the
**Wukong** unless someone remembered to type the workaround, and three further
program targets (`uart-echo`, `loopback`, `txgen`) omitted `BUSDEV` entirely.
Now resolved by serial like every other flow; all four verified selecting
`1:39`. *A hazard that is only avoided when someone remembers to type the
workaround is not avoided* -- the comment sat there describing the danger
accurately while doing nothing about it.

**The MAX1000's `download` was doubly dead:**

```
java -cp java/tools/dist/jop-tools.jar com.jopdesign.tools.SerialDownload
```

`java/tools/dist` holds `jopa.jar`, `jopizer.jar` and `jopsim.jar`; there is no
`jop-tools.jar`, and no `SerialDownload` anywhere in `java/tools/src`. The
project's downloader has been `fpga/scripts/download.py` for a long time.
`program` used a bare `-c USB-Blaster` -- the same wrong-board hazard.

**These were REPAIRED, not retired, and the first attempt got that wrong.** I
read "no hardware" in the triage table as "no such board" and rewrote the file
as a fit check only. The boards exist -- they were the project's ORIGINAL target
and remain one; they are simply not at this site. "Not attached to this host" and
"cannot be tested, ever" are different facts, and a triage table recording the
first does not license acting on the second. Both targets are now implemented
correctly (`download.py`, probe by serial with a fallback) and marked
UNVERIFIED, which is what they actually are. The fit-check value stands
alongside: 8k LEs against the EP4CGX150's 149k catches an area regression early.

**A false positive worth recording.** The DB_FPGA's `DDR3_BITSTREAM` names
`JopDdr3Top.bit`, and `JopDdr3Top.scala` was one of the two files deleted by
`7258661` -- it reads exactly like the stale paths found elsewhere. It is
correct: `JopConfig.entityName` *derives* `JopDdr3Top` for that preset, because
the board sets neither `entityTag` nor `entitySuffix`. **A name surviving its
file is not evidence of a dead path when the name is computed.** Checking cost
one `sed`; assuming would have "fixed" a working flow.

**Kept deliberately: the Wukong's `bench_cu.tcl` and `synth_only.tcl`.** No
Makefile references either, so both matched the orphan pattern -- but they are
cited by `docs/analysis/compute-unit-timing-benchmark.md` and
`docs/analysis/wukong-utilization-sweep.md` as the reproduction recipe for
published tables. **A script referenced only by an analysis document is not
orphaned; it is the evidence.** `bench_icu`, `bench_dcu_only` and
`bench_fcu_dcu` are subset variants of the four-unit run and are cited by
nothing -- flagged, not deleted, pending a decision.

**Also noted:** `docs/boards/flash-boot-artix7.md`,
`docs/architecture/sd-card-boot-loader.md` and
`docs/architecture/serial-remote-debug.md` have CRLF line endings. Editing them
through Python's text mode silently rewrites every line -- an 11-line addition
came out as a 1,121-line diff before it was caught and redone at byte level.

<a id="item-84"></a>

### Item 84 — No MAX1000 configuration is known to fit (OPEN)

The Arrow MAX1000 (10M08 + SDRAM) was this project's original target and is
wanted again: a **1- or 2-core configuration that fits**. Nothing currently
establishes that one does.

`max1000Sdram` exists -- single-core, 80 MHz, `SystemAssembly.max1000` -- and
`fpga/max1000/` carries a hand-written `jop_max1000.qsf`, `.sdc` and PLL. There
is **no recorded fit result** for it, and the board has not been connected to
this host, so the flow has never been run end to end here.

The part is the constraint: a 10M08 has **8k logic elements** against the
EP4CGX150's 149k, so this is roughly 5 % of the area the validated
configurations assume. Two things already measured say where the pressure will
be. The method cache costs **850-869 LUTs per core** (item 53), and it is
FRAGMENTATION rather than capacity that matters -- block count beats block size
(2 KB -> 4 KB/32 blocks gave +34.4 % Kfl). And a 32 KB L2 in front of DRAM buys
only 3-5 %, so it is the first thing to drop. `ep4cgx150McFallback` shows the
compute units can go entirely (`bytecodes = "mc"`) with DoAll still passing,
just slower -- on a part this size that trade is likely mandatory rather than
optional.

Two cores on 8k LEs is the ambitious end; one core is the thing to establish
first, since a single-core fit result is also the number that tells us whether
two is arithmetically possible at all.

**Next action:** run `make -C fpga/max1000 all` for the fit figure. It needs no
hardware -- that is exactly what this flow is good for while the board is
elsewhere -- and it converts an open question into a number.

<a id="item-85"></a>

### Item 85 — Build port, phase 2: the exerciser folds in, and the baud it never reported

`fpga/qmtech-ep4cgx150-sdram-test` now includes `quartus.mk`. It was already
GENERATING everything (item 78: Verilog, PLL, SDC and the Quartus project all
come from `SdramExerciserDesign`), but it still carried its own copy of the four
`quartus_*` commands, its own `quartus_pgm` line with a hand-resolved blaster,
its own `BAUD_RATE = 1000000`, and a monitor pointing at another board's
`monitor.py`. What let it fold in was `GEN_MAIN` / `GEN_MAKES_PROJECT` from
phase 0 -- an exerciser is a standalone `BoardDesign`, not a preset, and those
two knobs are the whole difference. The emitted command sequence is identical.

**The conversion introduced a regression, and catching it produced the better
fix.** `console.mk` derives `BAUD` from the build's own `*.summary.txt` rather
than a Makefile constant (item 70). The exercisers **never emitted a summary**,
so `BAUD` came out EMPTY and `make monitor` would have run with no rate at all
-- strictly worse than the constant it replaced. The rate itself was a literal
`1000000 Hz` buried in the UART setup inside `SdramExerciserTop`.

Fixed at the source rather than by reinstating the constant. The baud is now
DECLARED on the device, where the JOP path already keeps it:

```scala
val uartBaud = 1000000
val devices  = Map("uart" -> DeviceInstance(DeviceType.Uart, ...,
                     params = Map("txOnly" -> true, "baudRate" -> uartBaud)))
```

The RTL divider reads it, `SdramExerciserBuild` writes it into a summary, and
`console.mk` finds it. Verified end to end: `BAUD` resolves to 1000000, and the
generated divider is unchanged at `20'h00013` -- 100 MHz / (1 Mbaud x 5) - 1.
**The summary and the divider can no longer disagree**, which is the property
that mattered; a constant that happens to be right is not the same as one that
cannot be wrong.

**`CONSOLE_TXONLY`.** This design's UART reports results and listens to nothing,
so `download`, `redownload` and `reset` -- which `console.mk` offers every board
-- are meaningless here. Overriding the three recipes in the board Makefile
works but draws `overriding recipe for target` warnings, and **warnings that are
normal are warnings nobody reads**; the flag is the third of the same shape as
`GEN_MAKES_PROJECT`. They now fail with the reason instead of a serial timeout.

**Still open in phase 2:** the MAX1000 stays in-tree -- its `jop_max1000.qsf`
reads `spinalhdl/generated/`, so folding it in needs a MAX1000 `BoardDesign`
first, not just an include.

All six `quartus.mk` boards dry-run clean; 63/63 config and generator tests pass,
`ConstraintDriftTest` included.

<a id="item-86"></a>

### Item 86 — Build port, phase 3a: the Vivado flow, once

The Vivado side never had a shared flow. `vivado.mk` existed but was included by
NO board, so the Make layer was untested -- and the real duplication was never
in Make anyway: it was **56 Tcl scripts, 2,495 lines**, four boards each
carrying its own copy of the same five families.

Three shared scripts now under `fpga/scripts/`, all environment-driven the way
`JOP_CFG_DIR` already reached the non-project builds:

**[Full journal →](status/item-86.md)** — 113 lines of investigation detail.

<a id="item-87"></a>

### Item 87 — Build port, phase 3b: `vivado.mk` finally has a user

`vivado.mk` was written on 2026-08-24 for the two Xilinx boards and then
included by **none of them**. A shared include nobody includes is
indistinguishable from a broken one, and this one was in fact the wrong shape:
it wrapped a per-board `BUILD_TCL` and `BITSTREAM`, which stopped making sense
once phase 3a moved the build itself into `fpga/scripts/`.

Rewritten around what is actually shared -- resolving the config directory,
generating the RTL once per change, programming by serial, and the console --
and the Wukong now includes it.

**It found a live bug.** The Wukong carried four baud constants. `UART_BAUD :=
1000000` was used by `sdram-monitor` and `jop-sdram-monitor`, and
`build/wukongSdram`'s own summary says the bitstream runs at **2000000**. So
monitoring the SDR JOP build listened at half the wire rate and produced
garbage -- which reads as a dead board, not as a wrong constant. Exactly the
item 70 failure mode, still present on this board, found by deleting the
constants and asking the build instead. A fifth constant, `DUAL_UART_BAUD`, had
already been corrected from 115200 by hand at some earlier point; the others had
not been.

**And a latent one in `console.mk` itself.** The baud was extracted with
`awk '{print $3}'`, which is positional:

```
  UART baud:   2000000            <- single system, rate is field 3
  [ddr3] UART baud:   2000000     <- MULTI-system, field 3 is "baud:"
```

The dual-cluster flow therefore resolved `BAUD` to the literal string `baud:`.
Nothing had caught it because **no multi-system board had ever used
`console.mk`** -- the Wukong was the first. Now `$NF`, which is right for both.
`head -1` still takes the first system's rate, correct while both halves run at
2 Mbaud as `wukongDualIndependent` sets them, and documented as the thing to
revisit if a future dual config differs.

**The other duplication removed** was a second copy of `BuildLayout`'s naming
rules living in Make:

```make
DDR3_SMP_DIR = $(REPO_ROOT)/build/wukongSmp-$(DDR3_SMP_CORES)
```

Two copies of a naming rule agree until the day they do not, and the failure is
a path silently pointing at a stale directory or none at all -- which is the
defect `BuildLayoutMain` exists to prevent, and `quartus.mk` already says so in
its header. The SMP flows re-enter with their `CFG` so the name is resolved by
Scala; only the flow actually invoked pays for the sbt round trip.

Verified: all twelve board Makefiles parse, every Wukong target dry-runs, and
the baud now resolves correctly for four Wukong flows and four other boards
(including the exerciser's 1 Mbaud, which differs from every other board's).

<a id="item-88"></a>

### Item 88 — The CI formal failure was a build cache, not a proof

The 2026-08-26 push failed `formal-verification` with **"The job has exceeded
the maximum execution time of 45m0s"**. Every other job passed. It reads as a
formal regression and was reported as one.

**It was neither the push nor the proofs.**

The push touched 41 files -- docs, FPGA Makefiles and `.qsf`s, four
config/generator Scala files, `JopTopVerilog`, one config test. **No RTL, no
formal test, no microcode, no CI config.** The formal suites instantiate
`jop.core.*` / `jop.memory.*` / `jop.io.*` components, none of which changed, so
the job's inputs were byte-identical to the previous green run.

Re-running the same commit reproduced it exactly, which ruled out the first
hypothesis (SMT nondeterminism) -- and the job log then gave it away:

| | green run 03:55 | failing run 14:01 |
|---|---|---|
| first `Run sbt` | 03:55:28 | 14:01:52 |
| next `Run sbt` | 03:56:04 (+36 s) | **14:30:54 (+29 min)** |
| `Building ...` lines | **1** | **307** |
| proof window | ~19 min | ~15 min, then killed |

**The yosys cache HIT -- 290 MB restored -- and `make install` rebuilt yosys
from source anyway**, 27 minutes of it, reaching 88 % before the wall. The
re-run did the same: 318 `Building` lines, 25.5 minutes. The proofs never got
their ~19 minutes and were killed mid-flight with z3 still running.

**Why caching the build tree can never work here.** `make install` re-derives
`kernel/version_*.cc` from the git state, which a restored tree does not
reproduce, so everything downstream is stale on every restore. Fixed by caching
the **installed** tree instead (`make install DESTDIR=...`, restore with
`cp -a`): the install output is a handful of files with no build rules behind
them, so restoring it cannot trigger a rebuild.

**And the budget was always too small for a cold cache.** 25 min build + 19 min
proofs + setup does not fit in 45, and GitHub evicts a cache after 7 days
without a hit -- so any quiet week brings the cold path back, presenting as a
formal timeout rather than as a build cost. Raised to 75.

**What made this expensive to diagnose** is that the job-level wall reports
nothing about what was slow. The project already knew the shape of this: the
comment on `BytecodeFetchStageFormal.withTimeout(900)` says a formal timeout
"should mean 'this property has become intractable', not 'the runner was
busy'". That lesson was applied per-proof and never reconciled at the job level
-- **the per-proof timeouts sum to 400 minutes against a 45-minute budget**, and
twelve of the twenty-three suites set no timeout at all. So the wall always
wins, and always anonymously.

**Still open:** splitting `formal-verification` so a genuine blowup names its
suite. Runtime is dominated by four deep suites (`CacheToMigAdapterFormal` alone
was 540 s, 47 % of the job); the other ~18 finish in about two minutes and would
gate a push far faster.

<a id="item-89"></a>

### Item 89 — The last in-tree board

`qmtech-xc7a100t-dbfpga-v5` was the only board still generating into
`spinalhdl/generated` -- the one remaining place where "everything generated
lives under `build/<config>/`" was not true. It now includes `vivado.mk`, and
its JOP flow writes to `build/xc7a100tDbSerial/`.

**Verified against an exact number, not a plausible one.** The in-tree control
built earlier the same day on identical RTL gave a fit summary to compare
against line for line:

| | control (in-tree) | build tree |
|---|---|---|
| Slice LUTs | 12,872 (20.30 %) | 12,872 (20.30 %) |
| Slice Regs | 11,505 (9.07 %) | 11,505 (9.07 %) |
| Block RAM | 22 (16.30 %) | 22 (16.30 %) |
| Timing | MET, WNS +0.242, WHS +0.052 | MET, WNS +0.242, WHS +0.052 |

Identical excluding the build timestamp. 0 errors, 0 critical warnings.

`UART_BAUD := 2000000` went with it; `console.mk` now derives 2000000 from the
build's own summary, so the constant was right here -- unlike the Wukong's,
which was wrong for two flows (item 87). Being right is not the same as being
checked, and nothing had checked it.

The three bring-up jigs (`uart-echo`, `loopback`, `txgen`) stay in-tree
deliberately: they are not `JopConfig` presets and have no config directory to
belong to -- `UartEchoTop` has its own generator main, and `UartLoopback` and
`UartTxGen` are hand-written Verilog.

**Left in-tree and now stale:** `spinalhdl/generated/JopDdr3Top*`, from the last
in-tree build. Gitignored, so harmless, but the flow no longer writes there.

### Gotcha — two self-inflicted failures that looked like a Makefile bug

The build-tree conversion was reported as a parse-time Makefile error twice
before it was one at all. Neither failure was in the Makefile:

1. A backgrounded `make -C fpga/<board>` inherited a working directory from an
   earlier `cd`, so the relative `-C` resolved inside that same directory.
2. The retry used `until ! pgrep -f 'runMain jop.system.JopTopVerilog'` as a
   waiter. **That literal appears in the waiter's own command line**, so
   `pgrep -f` matched itself and the loop never exited -- the build never ran,
   and the STALE log from attempt 1 was read as its result.

A foreground run had already succeeded in between, so the evidence was
contradictory and the older artefact won anyway. The rule that would have
caught it is already written down: prefer an explicit completion marker in the
log over process-matching, and use absolute paths for anything backgrounded.

<a id="item-90"></a>

### Item 90 — The Alchitry Au, and a warning that was right to leave alone

`alchitry-au` is on `vivado.mk`, generating into `build/auSerial/`. **11 Tcl
scripts -> 7.** The main JOP flow and the flash PROGRAMMER (the live half of
flash boot) now use the shared create/build scripts; `BAUD_RATE = 2000000` is
gone in favour of the rate the build records.

**Two real defects found by converting:**

- `program_bitstream.tcl` hardcoded `vivado/build/jop_ddr3/...`, the
  pre-build-tree path. Once the project moved, `make program` would have loaded
  a **stale bitstream, silently**. It takes the path from the caller now.
  (2026-11-03: `program_flash_programmer.tcl` took it too, but `make
  flash-programmer` never passed one, so it loaded the old path -- item 94.
  Both scripts are gone now; see the end of this item.)
- `project-flash` and `bitstream-flash` had no dependency on `generate-flash`,
  so they would have built from whatever was left in `spinalhdl/generated` --
  pre-conversion bytes. Both now depend on it and fail with the item 82
  explanation instead.

**The probe hazard I flagged was not one, and measuring said so.** Vivado
enumerates exactly ONE target here (`xilinx_tcf/Xilinx/000000A`, `xc7a35t_0`):
it claims the Alchitry's FT2232H and ignores the CYC5000's Arrow blaster and
both dirtyJtag Picos. So `[lindex $hw_targets 0]` is correct -- by accident
rather than by selection, so both program scripts now refuse and list the
targets if more than one appears.

**2026-11-03: the Au loads through its probe, and both scripts are gone.**
Refusing a second target still was not selecting this one, and hw_verify had
loaded the Au through openFPGALoader since its probe was added (2026-09-11:
`-b alchitry_au`, bus:dev from `jtag_probe_map`). `make program` and `make
flash-programmer` now use vivado.mk's `program-bit`, like every other Vivado
board. It takes the loader from the unit (`LOADER` in fpga/unit.mk) rather
than a `LOADER_CABLE ?= dirtyJtag` default -- a second copy of
setup/units.toml, and the reason the Au could not use it.
`check-probe-selection.sh` now fails on a make target that loads through
hw_server; red first, on these two. Every other load target's command is
unchanged: the twelve across the i9+, XC7A100T, Wukong and the DDR3
exerciser, diffed with `make -n` before and after. On `jop-au-1`, `make
program` replaced the running DDR3 exerciser with `auSerial`, whose ready
bytes (0xAA at 2 Mbaud) then appeared.

**Fit moved the way the DB_FPGA's did:**

| | baseline 2026-08-22 | now |
|---|---|---|
| Slice LUTs | 13,407 (64.46 %) | **12,330 (59.28 %)** |
| Slice Regs | 11,624 (27.94 %) | 11,190 (26.90 %) |
| Timing | MET, WNS +0.477 | MET, WNS +0.369 |

Five points of LUT headroom recovered on the tightest part in the fleet, from
RTL work done for other reasons. Same pessimistic-record effect as item 86.

### Gotcha — the four critical warnings are correct, and both "fixes" are worse

This build emits four `set_property expects at least one object` CRITICAL
WARNINGs. One `.xdc` serves three designs that disagree on UART port names --
the presets emit `ser_rxd`/`ser_txd`, `FlashProgrammerDdr3Top` and
`Ddr3ExerciserTop` still use `usb_rx`/`usb_tx` -- so both pairs are constrained
to P15/P16 and whichever is absent warns.

Both obvious clean-ups are wrong, and **both were attempted on 2026-08-26**:

1. **Delete the unused pair.** It is not unused -- it silently unconstrains the
   UART on the two designs that still use it. Caught before doing it, by
   grepping for the names rather than trusting a comment that called them "old".
2. **Guard with `if {[llength [get_ports -quiet $port]]}`.** This one was
   actually done, and it BROKE THE BUILD: in project mode the file is evaluated
   in a pass where `get_ports` does not resolve, so the guard is false and
   **both** pairs are dropped. `DRC UCIO-1`, two unconstrained ports, no
   bitstream. Reverted; the fit after reverting is identical to before.

Leave it unconditional. Four harmless warnings beat an unconstrained UART, and
the reasoning now lives in the `.xdc` so neither attempt gets repeated.

**The wider point**, twice over today: noise is worth reading, not silencing.
`make`'s "overriding recipe" warnings led to `CONSOLE_TXONLY`, which was a real
improvement. These led to a broken bitstream. The difference is whether the
warning is telling you something -- and the only way to find out is to
understand it before acting, not to make it go away.

<a id="item-91"></a>

### Item 91 — Two Altera boards, two cables, and a check that finally has a reason

The level shifters arrived, so the EP4CGX150 now has its own pico-usb-blaster
(serial `e6616408` -- the Pico then believed to be blocked driving 3.3 V into
the A-E115FB's JTAG; that bank measured **3.25 V** on 2026-08-31, so it was
never an over-voltage problem) and the Terasic (`91d28408`) stays on the
A-E115FB. Both are attached at once and both were proven on hardware today:

**[Full journal →](status/item-91.md)** — 108 lines of investigation detail.

<a id="item-92"></a>

### Item 92 — The tree did not build from a clean clone, and the working tree hid it

Asked whether the port survives `git clean`, the safe form of that test is a
fresh clone -- non-destructive, and it answers the same question. It failed:

```
[error] JumpTable.scala:95:39: not found: value FlashJumpTableData
[error]   def flash: JumpTableInitData = from(FlashJumpTableData)
```

**Cause.** `build.sbt` declares all THREE microcode directories as Scala source
roots (`simulation`, `serial`, `flash`) and `JumpTable.scala` references all
three objects unconditionally. Every `sbt` compile therefore needs all three
generated -- but every board flow ran `make -C asm serial`, which builds only
the first two. The FIRST sbt invocation of a cold build dies.

**Why nobody saw it.** `build/microcode/flash/FlashJumpTableData.scala` survives
from some earlier `make -C asm all` and nothing invalidates it, so a working
tree compiles fine forever. And CI has always run `make -C asm all` -- its own
comment records this exact hazard, "a local `make -C asm all` left the flash
variant 16 days stale while CI was fine". CI had the fix; the board flows were
the half that never got it.

Three shapes of one bug:

| | before | after |
|---|---|---|
| `quartus.mk` (6 boards) | `asm serial` | `asm all` |
| `alchitry-au` | own copy, `asm serial` | deleted, inherits `vivado.mk` |
| `vivado.mk` | **no microcode rule at all** | added |
| `qmtech-xc7a100t-wukong` | `all: build` | `all: microcode build` |

**Verified.** Fresh clone, `make -C fpga/qmtech-ep4cgx150-sdram all`, exit 0
through map/fit/asm/sta, and the fit is identical to the working tree's:
11,112 LE, 5650 registers, 268,416 memory bits, 45 pins.

**The general lesson.** A build tree is a cache of decisions nobody is
re-checking. Generated state that no rule invalidates makes a broken dependency
*look* satisfied for months, and the longer it sits the more confident everyone
becomes. A cold clone is cheap (86 MB here) and is the only thing that reads
the dependency graph honestly. Worth doing after any build-system change, not
just when something looks wrong.

Related: `git clean -xfd` would have been the WRONG tool for this. It removes
`.claude/settings.local.json`, all of `build/`, and 77 MB of generated MIG /
clock-wizard IP that is regenerable only from the tracked `mig.prj` through the
slow per-IP scripts. A clone tests more and destroys nothing.

### Gotcha — a backgrounded `( ... ) &` reports its own exit, not the build's

`( make ... ; echo "EXIT=$?" >> log ) &` returns the exit status of the `echo`,
so the completion notification said "exit code 0" for a build that had failed
with 2, and later said "completed" while four Quartus processes were still
running. The `EXIT=` marker in the log was right both times. Read the marker,
not the notification.

<a id="item-93"></a>

### Item 93 — Every converted board, cold — and six layers of hidden dependency

Item 92 cold-built ONE board per toolchain. Doing all twelve found that the
shared includes were only the first layer. Four workers, one clone each (three
in tmpfs), `git clean -xfd` between runs:

| board | result |
|---|---|
| a-e115fb-ddr2 | PASS 487s |
| qmtech-xc7a100t-dbfpga-v5 | PASS 714s |
| cyc5000-sdram | PASS 253s |
| colorlight-i5 | PASS 144s |
| qmtech-ep4cgx150-bram-serial / -sdram-test | PASS after fix |
| qmtech-ep4cgx150-bram | PASS 477s after fix |
| qmtech-xc7a100t-wukong (ddr3-build) | PASS 698s after fix |
| qmtech-xc7a100t-wukong (all / BRAM) | PASS 430s after conversion |

**Six layers, each hidden by the one above it.** Every fix revealed the next:

1. **`UCODE := $(wildcard ...)`.** A wildcard prerequisite expands to EMPTY when
   the files are absent, so `$(GEN_STAMP): ... $(UCODE)` meant "depend on
   microcode only once microcode already exists". Cold-buildability was an
   accident of whether each board's own `all` listed `microcode`.
2. **The wukong bypasses `vivado.mk`'s `generate`** with four bespoke rules, so
   the shared fix did not reach it.
3. **`JopTopVerilog` read the embedded `.jop` from `java/apps/...`** -- a source
   path, and the last build product read out of the source tree.
4. **Nothing built that `.jop`.**
5. **`wukongBram` had never been converted** -- in-tree RTL *and* in-tree `.jop`.
6. **`make -C java all BUILDTREE=1` never worked cold**: `java/tools` hardcodes
   `TARGET_SRC=../runtime/src/jop`, the legacy home of the generated
   `Const.java`.

**And layer 6 had a second bug inside it.** `GEN_SRC` is written relative to
`java/` while `tools/Makefile` runs in `java/tools/`, so the first fix resolved
one level short. **javac does not warn about a sourcepath entry that does not
exist** -- it fails later with `cannot find symbol`, pointing at the symbol
rather than at the path. The fix looked right and was not; only expanding the
variable proved it.

**The result that matters.** After a full build in a cold clone:

```
untracked/modified in java|spinalhdl|asm : 0
spinalhdl/generated                      : absent
```

### Gotcha — iterate on the cheap prefix, not the whole build

Five rounds of this were run as `make all`, paying a full Quartus or Vivado
build (155-714 s) to re-check a failure that surfaces in the first 30 s. Every
bug in the chain -- microcode, `Const.java`, the embedded `.jop` -- fails during
`generate`. Iterating on `make generate` (51 s and 69 s) and spending the full
`all` only on the final confirmation is ~20x faster for the same information.

Cleaning is NOT the cost, and the cold tree is not negotiable: a fresh clone is
227 ms and `git clean -xfd` is 18 ms. Reusing a dirty tree is what hides these
bugs in the first place.

<a id="item-94"></a>

### Item 94 — Nothing generates into the source tree any more (CLOSED)

The eight generators listed as OPEN under item 93 are converted. Every FPGA
flow in the tree now writes to `build/<config>/`, and the legacy
`*TopVerilog` objects that wrote to `spinalhdl/generated` are deleted rather
than left as a trap — running one by hand would have recreated the directory.

| generator | now |
|---|---|
| `UartEcho`, `Ddr3Exerciser`, `FlashProgrammerDdr3`, `SdramExerciserWukong` | `build/<cfg>/rtl` via `StandaloneBuild` |
| `ConfigFlashExerciser`, `FlashProgrammer`, `UartTest` | generated Quartus project, `.qsf`/`.qpf` deleted |
| `Ddr2Exerciser` | generated Quartus project, `.qsf`/`.qpf`/`.sdc` deleted |
| `JopTopVerilog max1000Sdram` | see item 93's MAX1000 entry |

**Every switch was diffed against the file it replaced before being made**, and
the diffs are what made it safe:

- config-flash exerciser: all 8 pins identical; programmer: all 9. Builds are
  637 LEs / 8 pins and 337 LEs / 9 pins.
- DDR2 exerciser: the 8 board pins identical. The 110 `mem_*` assignments in
  the old `.qsf` were redundant -- `ddr2_pins.qsf`, which the generated project
  `source`s, carries them. 7,620 LEs / 118 pins.

**Three generator gaps this exposed, all of the same shape** -- a generator
encoding one flow's naming as if it were universal:

1. `QuartusProject` emitted `ENABLE_CONFIGURATION_PINS OFF` unconditionally. A
   design driving the EPCS needs it `ON` plus four `RESERVE_*` lines or its
   pins stay reserved and it is wired to nothing. Now keyed off whether the
   DESIGN declares a `cfgflash` device, not off what the board carries.
2. `Board.QmtechEP4CGX150` had **no config-flash device at all**, so a
   generated project would silently have dropped all four EPCS pins.
3. `QsfGenerator.toIoStandards` looked up I/O standards by port name, and
   boards spell the reset `"reset"`. The DDR2 exerciser calls it `rst_n`, got
   no standard, and inherited the global 3.3-V LVCMOS on a pin in the 1.8 V
   DDR2 bank -- `Error (169029): Pin rst_n is incompatible with I/O bank 5`. A
   reset port now falls back to the board's `"reset"` entry whatever it is
   called.

**Ports were renamed to the convention rather than aliased in the generators.**
`flash_*` -> `cf_*` on the two EPCS tops, and `clk`/`uart_tx`/`uart_rx` ->
`clk_in`/`ser_txd`/`ser_rxd` on the DDR2 exerciser. Justified because the pins
those names resolve to are *identical* to the ones the board's converted JOP
flow already generates -- the RTL's own comments recorded them.

**The XDC side is still NOT converted**, and deliberately: `XdcGenerator`
filters UART pins on `verilogPort.startsWith("ser_")` and emits the clock as
`clk`, so for the Vivado tops it silently drops pins. See item 93. The Quartus
generators did not have that problem because those tops already used the JOP
spelling.

`uart_test` was a bonus find: a `.qsf` and RTL with **no Makefile target at
all**, so neither could be built by anything. Converted and given a target.

**2026-11-03: six steps that LOAD a bitstream stayed behind.** The builds
moved on 2026-08-29; not every step reading their output moved with them.
`make program` on the Au's DDR3 exerciser ran a Vivado script of its own that
looked in `fpga/alchitry-au-ddr3-test/vivado/build/` and programmed whichever
JTAG target hw_server listed first. The guard written for it found five more:

| board | step | loaded | now |
|---|---|---|---|
| Au | DDR3 exerciser `program` | its own `vivado/build/` | openFPGALoader, the unit's probe and loader, as hw_verify loads it |
| Au | `flash-programmer` | the script's default, `vivado/build/` | openFPGALoader through the unit's probe (item 90) |
| Wukong | `program`, `program-flash` (the default flow, BRAM) | `vivado/build/wukong_jop_bram/` | `build/wukongBram/` |
| Wukong | `sdram-program` | `vivado/build/wukong_sdram_exerciser/` | `build/sdramExerciserWukong/` |
| A-E115FB | `exerciser-program` | `output_files/ddr2_exerciser.sof` | the shared `program-sof` in the exerciser's flow (`assert-device`, cable by serial) |

The Au's flash programmer is the item 90 fix done by half: its script had
taken the path from its caller since then, but `make flash-programmer` never
passed one, so it fell back to the old path -- a default pointing where
nothing writes is the old path surviving the conversion. Both Au program
scripts went later the same day: the Au loads through openFPGALoader now
(item 90).

**Guard: `check-no-intree-bitstream.sh`** (in `make check-build`). In the
fpga/ flows' code, a path to a `.bit`/`.rbf`/`.sof`/`.jic`/`.pof` must start
at a directory the flow computes, or at `build/` through `../`. Red first on
the unfixed tree: six lines in four boards. It cannot see a variable that is
itself a source-tree directory (the bring-up jigs build beside their sources on
purpose).

**Checked:** on `jop-au-1`, `make program` loaded the exerciser through the
unit's probe and `make run` showed 131,981 PASS lines and no FAIL; the Au is
parked on `auSerial` again. The other four by dry run only (`make -n` names
the build-tree file and the unit's probe or cable): none of their builds
exists here.

<a id="item-95"></a>

### Item 95 — ~~The README promises 13 simulations; CI watches a different set~~ — DONE 2026-08-30

Found by pointing a cold agent — no project context, no memory, a fresh clone
from GitHub — at README.md and asking it to build the project and show it
working. It reached `Hello World!` in about 45 s, so the headline path is
sound. Then it found four broken simulations (items 96-99), and the reason
they were all still broken is this item.

**None of the four is in CI, and three were mentioned nowhere in this
document.** The README advertises 13 simulation and test commands; CI runs
`testOnly jop.core.* jop.io.* jop.pipeline.* jop.memory.* jop.ddr3.*
jop.config.* jop.sim.*` plus a JVM-suite matrix. Those two sets are not the
same, and **the difference between them is precisely where the rot is**.

Same shape as the flash microcode nobody built and the PLL tests that
`assume`d themselves into silence: nothing was watching, so nothing said
anything.

**DONE 2026-08-30.** `.github/scripts/run-readme-walkthrough.sh` extracts the
fenced block under "### Build and Run Simulation" from README.md and executes
it. **One CI job calls it: `readme-walkthrough` runs steps 1-8 on every push**
(~13 min). It was two jobs until 2026-09-09 — a nightly `readme-walkthrough-long`
carried step 8, which took 25-50 minutes on a 128 KB heap. Item 147 cut step 8 to
~1 minute, at which point the "long" job ran 4m15s against this one's 12m37s and
both rebuilt steps 1-3 to get there, so it was absorbed.

**The sync problem is solved by construction, not by discipline.** Listing the
commands in the workflow would create two lists that drift apart -- the same
defect this project keeps finding in itself, a constant outliving whatever it
was copied from. There is ONE list, in the README, and CI runs it.

**It found a defect on its first run**, one that had survived two cold-newcomer
walkthroughs: step 2's `sbt compile` executed in `asm/`, because step 1 leaves
you there and step 2 only said "from project root" in a COMMENT. It reported
success while compiling none of the HDL, then self-healed because the later
runMain steps compile from the root. Both agents missed it by running the
commands sensibly rather than literally. **An executable README is stricter
than a careful reader**, which is the point.

Covers the SIMULATION section only. The FPGA section cannot run in CI, so
hardware stays with newcomer runs and the bench.

Related: a seventh symptom of the same class was fixed at the same time — the
documented simulations load `.jop` files that no documented build step
produced. See `java`'s `test-apps` target.

<a id="item-96"></a>

### Item 96 — ~~`JopCoreWithSdramSim` stalls~~ — WITHDRAWN 2026-08-30, never a bug

README step 5. Runs, exits cleanly at its `maxCycles = 500000` cap, and never
prints "GC done" or "Hello World!" — the trace stops after `Small boot / GC
init...`.

**Diagnosed, not merely observed.** The cap is hard with no other exit, so "no
output" could have been a short window. It is not:

- last UART byte at cycle 42,189; nothing for the remaining 457,811
- from ~100 k to 500 k the trace visits **exactly three PC values** (`0638`,
  `02c8`, `02d2`) in a fixed 4:2:1 ratio, near-identical between the
  100k–110k and 250k–260k windows (137/68/273 vs 138/68/273)
- the BRAM sim, which does finish, visits **360** distinct PCs
- BMB cmd/rsp counters keep climbing, so it is issuing real bus traffic

A closed loop in steady state. **More cycles will not help** — this is a real
bug in the SDRAM/memory-controller interaction, not a timeout to tune.

> **RETRACTED 2026-08-30 (`17d3e5c`). The paragraph above is wrong**, and it is
> left standing because the reasoning is instructive: every observation in it is
> accurate, and the conclusion drawn from them is not. More cycles were exactly
> what it needed — the budget was **19x short**. `maxCycles` is now 12,000,000
> in `JopCoreWithSdramSim.scala:111` and the simulation completes.
>
> The three-PC steady state is what a *slow* boot looks like through a narrow
> window, not what a deadlock looks like. Distinguishing the two needs a run
> long enough to falsify the loop hypothesis, and no amount of detail inside the
> window can substitute for that.

Pre-existing: the file was last touched in `4e1c669`, long before the build
port.

<a id="item-97"></a>

### Item 97 — ~~`JopSmpBramSim` fails its own GC check~~ — FIXED 2026-08-30

README step 8. Runs the full 100,000,000 cycles in 22m50s, both cores boot and
print "Hello World!", and then the simulation's own assertion fails:

```
FAIL: Did not see 'GC test start'
```

So the cores are alive and the SMP path works; whatever should trigger the GC
phase of this test does not. Not investigated further.

<a id="item-98"></a>

### Item 98 — ~~`JopInterruptSim` fires 2 of 5 interrupts~~ — WITHDRAWN 2026-08-30, budget was 4x short

```
FAIL: Expected 'I:TTTTTOK' in output, got: '...I:TT'
```

Runs its full 4,000,000-cycle cap. **Deterministic** — reproduced twice with
identical output, once under heavy concurrent load and once on a nearly idle
machine, so it is not a scheduling flake. The README describes this as "5
interrupts, ~2.6M cycles", so the expectation is documented and unmet.

<a id="item-99"></a>

### Item 99 — ~~`JopDebugProtocolSim` NPEs during elaboration~~ — FIXED 2026-08-30

Fails in about 2 s, before any simulation starts:

```
java.lang.NullPointerException: Cannot invoke "spinal.core.Vec.apply(int)"
because the return value of "jop.system.JopCluster.gcRootRamAddr()" is null
    at jop.system.JopCluster.$anonfun$debugCtrl$2(JopCluster.scala:319)
```

An elaboration-time fault, so it is a configuration/wiring problem rather than
a functional one: the debug controller reaches for a GC root RAM address that
this configuration never built.

### Gotcha — a cold agent is only cold if the PATH is cold too

The same walkthrough concluded "no Quartus, no Vivado on this machine" and
chose the Colorlight i5 on that basis. Both vendor tools ARE installed
(`/opt/altera`, `/opt/xilinx`); they are simply not on the default `PATH`,
and the board Makefiles supply absolute paths. The conclusion happened to be
defensible — the i5 is the only board needing no vendor tools — but it was
reached from a false premise, and a newcomer would draw the same wrong
conclusion about what this machine can build.

Separately: a subagent gets none of `.claude/settings.local.json`, which is
gitignored and therefore absent from a fresh clone. So the cold agent had a
narrower permission set than the session that spawned it, and hardware
programming was refused for that reason rather than for anything in the docs.

<a id="item-100"></a>

### Item 100 — ~~The newcomer hardware path, and a JTAG cable that was INTERMITTENT~~ — CLOSED 2026-10-15: a level-shifted Pico cable is reliable on the EP4CGX150

> **CLOSED 2026-10-15.** The question that mattered — can a level-shifted Pico
> cable be relied on for the EP4CGX150 — is answered yes: 30/30 single-try chain
> scans and 10/10 configurations on the pico-usb-debug-jtag carrier (note
> below). The narrower confound, whether August's 3/10 was the breadboard cable
> or the loose board-side plug, cannot be separated now that that Pico is dead,
> and nothing depends on it. Guard: `fpga/scripts/jtag_probe_map
> --assert-device` runs before every program and reports any cable that needs
> a retry as FLAKY.
>

> **2026-10-15 — a Pico blaster is back on the EP4CGX150.** JTAG0 (J5) of the
> pico-usb-debug-jtag carrier: a level-shifted pico-usb-blaster, serial
> `e66440a2`. It configured `jop_dbfpga.sof` in ~72 s and DoAll ran 68/68. A
> different Pico on a PCB rather than a breadboard, so the confound below can be
> tested again, by the same ten single-try detections.
>
> **Tested the same day, ten full cycles:** 30/30 single-try chain scans (ten
> before, one per cycle, ten after; `JTAG_SCAN_TRIES=1`), 10/10 configurations at
> 74-75 s each, DoAll 68/68 after every one, and the cable never re-enumerated.
> A level-shifted Pico at 6 MHz is reliable on this board, so the August 3/10
> was that breadboard cable or the loose plug. Which of the two cannot be
> separated now: that Pico is dead.
>
> **2026-10-12 — the EP4CGX150 has no cable at all now.** The Terasic moved to
> the A-E115FB, which is back on hardware ([item 148](#item-148)). The confound
> below stays unresolved until a working blaster is attached to the EP4CGX150.
>

> **2026-08-31 — measured, and it is not the cable.** The two Altera cables were
> swapped: the Terasic (`91d28408`) onto the EP4CGX150, the level-shifted Pico
> (`e6616408`) onto the A-E115FB. Ten single-try detections each, retries
> disabled (`JTAG_SCAN_TRIES=1`, or the built-in retry hides exactly what is
> being measured):
>
> | | Pico `e6616408` | Terasic `91d28408` |
> |---|---|---|
> | EP4CGX150 | 3/10 (before swap) | **10/10** |
> | A-E115FB | **10/10** | worked (before swap) |
>
> The Pico is fine. It was 3/10 on the EP4CGX150 and is perfect on the
> A-E115FB, so the fault travelled with the BOARD END, not the cable — which is
> the opposite of what the old heading ("a cable that died") asserted.
>
> **BLOCKED 2026-09-09 — the Pico `e6616408` has since FAILED and the A-E115FB
> is powered off ([item 148](#item-148)). The confound below cannot be resolved
> the way it proposes: putting the Pico back on the EP4CGX150 requires a working
> Pico. Either a replacement blaster, or accept the confound as unresolved.**
>
> **The experiment alone carries a confound**: the swap changed which cable AND

**[Full journal →](status/item-100.md)** — 153 lines of investigation detail.


<a id="item-101"></a>

### Item 101 — ~~every hardware record before 2026-08-26 was taken when the declared clock could differ from the silicon~~ — LARGELY RESOLVED 2026-08-31

> **The suspicion came from a decoy file, and the decoy is gone.** The sentence
> that raised this — "confirming whether the 2026-08-15 baseline row was also
> really 60 MHz, **which its own PLL file suggests**" — was reading
> `fpga/qmtech-ep4cgx150-sdram/dram_pll.vhd`, a TRACKED but unbuilt file dated
> 2026-08-15 carrying `clk1 = x6/5` = 60 MHz. Nothing generated from it; the
> Makefile merely listed it as a prerequisite, so it looked live. It was deleted
> in `30496e9` when the template moved in with its generator.
>
> **12 cores was already settled on 2026-08-23**, by the STA clock table rather
> than by any file on disk:
>
> ```
> clk_in       Base       20.000 ns  50.0 MHz
> pll1|clk[1]  Generated  27.777 ns  36.0 MHz   Divide by 25, Multiply by 18
> ```
>
> — with `SMPGC OK`, `cores 12, publishers 11`, `minors 10 verified 192 errors
> 0` on the `14/5` bitstream. That investigation is recorded in item 34 and
> explicitly names the decoy as having "produced a confident and wrong
> conclusion".
>
> **8 cores re-validated 2026-08-31** under the generated flow: PLL `x1/÷1` from
> the 50 MHz input = 50 MHz as declared, timing MET at **+0.532 ns** (Slow
> 1200mV 100C — the binding corner; the -40C models read +2.755 and +7.735 and
> reporting those would flatter it fivefold), 94,847/149,760 LE (63 %), and on
> hardware `cores 8, publishers 7`, `minors 10 verified 192 errors 0`,
> **`SMPGC OK`**.
>
> **What is genuinely unknowable:** what the August bitstreams' hand-maintained
> PLL actually ran at. Those files are gone. It no longer matters, because both
> rows have been re-established under a flow where the PLL is generated from the
> preset.
>
> **Left open only as a habit:** any record still citing a pre-2026-08-26 build
> that has NOT been re-run should say "unverified since", rather than being
> re-dated.

#### The original filing, kept for the reasoning

**Filed 2026-08-31**, from the build-port review. Split out of the note in item
34's 12-core section, where it had been sitting since 2026-08-15 as a sentence
that suspected itself and was never acted on.

Until `DramPllGen` (`99112f3`, 2026-08-26), `dram_pll.vhd` was a hand-maintained
file. A preset could declare one frequency while the PLL ran the silicon at
another, and nothing in the flow compared them — the old note in
`TROUBLESHOOTING.md` even told you to change `clkFreq` to match the PLL, which
is backwards. That is how three BRAM presets sat 2.5-3.7 ns over timing for five
months.

**The specific exposure** is the EP4CGX150 SMP rows validated 2026-08-15: 8
cores recorded at 50 MHz and 12 cores at 36 MHz. If the PLL was actually at 60,
STA signed off against a period the parts never ran at, and both records are
worth nothing. Their own PLL file is what raises the suspicion.

**Not affected:** anything built after 2026-08-26, because the PLL is generated
from the preset. The i5, A-E115FB and Wukong were all re-validated on
2026-08-30 under the fixed flow and are sound.

**Next action is a control build, not reasoning.** Re-run 8 and 12 cores and
read the PLL the build actually generated. This is blocked in practice on the
EP4CGX150's cable ([item 100](#item-100)) being dependable, or the board moving
to the Terasic blaster.

**Do not simply re-date the old rows.** If they are not re-run, mark them
"unverified since 2026-08-26" — an honest gap beats a record nobody trusts.

<a id="item-102"></a>

### Item 102 — ~~the bitstream depends on a `.jop` it does not contain~~ — CLOSED 2026-12-08: the generator says which program a bitstream contains, and only that one is an input

> **Ranked 2026-10-13** (§1, after item 107) after a check against the tree: it
> still holds. `quartus.mk:101` and `vivado.mk:117` make every preset's generate
> stamp depend on `HelloWorld.jop`, now through a `FORCE` rule, so any rebuild
> of that app still means a full refit of serial-boot designs that never
> contain it.

**Filed 2026-08-31**, found by rebuilding the SmpGcTest apps after an 8-core
bitstream and watching `make smp-program` start a fresh Quartus fit.

The chain in `fpga/quartus.mk`:

```
$(SOF_FILE):  $(GEN_STAMP) $(QUARTUS_PRJ)/$(REV).qsf
$(GEN_STAMP): $(SCALA_SRC) $(UCODE) $(UCODE_SCALA) $(JOP_APP_FILE)
JOP_APP_FILE = $(CFG_DIR)/java/apps/Smallest/HelloWorld.jop
```

`JOP_APP_FILE` is gated on `GEN_MAIN` being `JopTopVerilog` — on "is this a
preset?", not on "does this design embed a program".

**For a serial-boot design it embeds nothing.** `ep4cgx150Smp` is
`BootMode.Serial` with SDR memory; its generated RTL loads no program image and
every `.bin` beside it is per-core microcode, jump table or JBC RAM. The program
arrives over UART at download time. Yet rebuilding `HelloWorld.jop` invalidates
the stamp, and a 30-60 minute refit follows for a file the bitstream never
contained.

Most presets are serial-boot, so this is the common case, not the corner.

**Why the dependency exists at all:** a **`BootMode.Simulation`** design boots
from a preloaded image, so the `.jop` IS baked into the bitstream, and there
`$(SCALA_SRC)` does not cover the change — the app must retrigger generation or
the bitstream keeps a stale program.

**The discriminator is the boot mode, not BRAM.** Two BRAM presets on the same
board differ: `ep4cgx150Bram` is Simulation and embeds, `ep4cgx150BramSerial` is
Serial and downloads. `ep4cgx150BramGc` inherits Simulation from
`ep4cgx150Bram` by deriving from it and overriding only `clkFreq`, which is easy
to miss by reading its own definition. `quartus.mk`'s comment says "a BRAM
design that does not serial-boot" — the operative clause is the second half, and
leading with BRAM invites exactly this error.

**The two obvious fixes are both wrong.**

- Gating on boot mode restates configuration in Make, which is exactly the
  duplication this file refuses elsewhere ("two copies of a naming rule agree
  until the day they do not").
- Making it order-only (`|`) fixes the serial case and silently breaks the
  embedded one: a changed program would no longer rebuild the bitstream that
  contains it. A correctness bug traded for a latency one.

**The shape that fits** is to ask the generator, as `CFG_NAME` already asks
`BuildLayoutMain` rather than reimplementing the sanitising rules. A preset
knows whether it embeds an app; Make should not have to guess.

**Workaround until then:** build the apps BEFORE the bitstream, not after.

**Closed 2026-12-08 — the generator records the image, and Make reads the
record.**

- **Worse than filed.**
  - `java all` relinks every app on every call, since each app's `jop`
    target is phony. Through the FORCE rule that re-dated the `.jop` each
    time, so every build of every preset regenerated its RTL. With the old
    `quartus.mk`, two plain re-runs of the `ep4cgx150Serial` stamp both
    regenerated.
  - `ep4cgx150BramGc` embeds `apps/Small`, which the stamp never named.
- **`JopTopVerilog.embedsImage`** (BRAM, not serial boot) gates the preload.
  `generate` writes `rtl/embedded-image.mk` naming the image it read, or
  none, the way a compiler writes a `.d` file.
- **`fpga/app.mk`**, shared by the Quartus and Vivado flows:
  - it builds the `.jop` before the RTL for every preset, order-only;
  - the `.jop` is a normal prerequisite only when the record names it, and
    then through `rtl/embedded-image.jop`, a copy replaced only when the
    bytes differ (relinks are byte-identical);
  - with no record, the old edge stays.
- **End to end:**
  - serial re-runs stay up to date;
  - BramGc reads Small, stays up to date across relinks, and regenerates once
    when the program differs.
- **The RTL is unchanged** for ep4cgx150Serial, ep4cgx150Bram and
  ep4cgx150BramGc (normalised Verilog against a9ee8c1a).
- **Left open:** asm rewrites the microcode on every call, so `make all`
  still regenerates through `microcode`, and a cold `make -j all` runs asm
  twice. `make build` and `make program` no longer regenerate.

Guard: `.github/scripts/check-bitstream-prereqs.sh` (in `make check-build`)
and `EmbeddedImageTest`.

- **The guard** reads every board's rule database, with `CFG_DIR` at real
  generator records: serial, embedded and none.
  - Red on the unfixed tree on all 11 boards.
  - Also red with an order-only edge for everyone, with the record ignored,
    and with a timestamp edge.
- **`EmbeddedImageTest`** holds the fixtures to the generator byte for byte,
  and the deciding cases: Bram/BramGc embed, BramSerial does not.


<a id="item-103"></a>

### Item 103 — ~~the A-E115FB's JTAG bank is not 3.3 V~~ — CORRECTED 2026-10-13: VTREF is 3.3 V, the JTAG pins run at 2.5 V, and a bare Pico is fine either way

> **CORRECTED 2026-10-13.** The measurement below is right and its conclusion is
> not. VTREF on header pin 4 is tied to 3.3 V, while the FPGA's JTAG pins run
> from bank 1, which jumper J2 sets: 2.5 V on this board (checked 2026-10-12;
> [board doc](boards/ep4ce115-ddr2-board.md#io-bank-voltages-jumpers-j1-j2)).
> So the README's old 2.5 V was the right number for the pins. What survives is
> the practical answer: Cyclone IV JTAG inputs take up to 4.1 V AC at VCCIO
> 2.5-3.3 V, so a bare 3.3 V Pico needs no shifter here. The LEDs are not in the
> DDR2's 1.8 V banks either: they, the console and the Ethernet pins sit in the
> jumpered banks, declared 2.5 V since 2026-10-12. This item's own lesson
> applies to it: VTREF was measured, the bank was not.

**VTREF on header pin 4 = 3.25 V** (2026-08-31). The bank is 3.3 V nominal. A
bare Pico clone should have worked on this board all along, with no level
shifting.

**What the record said instead**, in four places: "its own Pico drove 3.3 V into
a JTAG bank that is not 3.3 V"; "the A-E115FB's 1.8 V-banked JTAG"; a README row
saying 2.5 V; and a note in `pico-dirtyjtag-setup.md` saying 1.8 V. The last two
deferred to EACH OTHER about a number neither had measured — and by 2026-08-30
one of them no longer contained the figure it was being cited for.

**Where the wrong number came from.** This board genuinely has 1.8 V banks:
3 to 6 carry the DDR2 interface at SSTL-18, and `clk`, `rst_n` and the LEDs sit
in banks shared with them, which is why they take a 1.8 V I/O standard. All of
that is true and is still documented. It was attributed to the JTAG bank, which
is in neither group.

**What it cost.** The bare Pico's failure on this board was explained by
over-voltage; `fpga/a-e115fb-bram` was retired partly citing it; and a level
shifter was designed and built on that premise. The board-side JTAG plug was
later found loose (see [item 100](#item-100)), which is the leading candidate
for the original failure.

**The shifter was worth building anyway, for the other board.** The EP4CGX150's
bank measures 2.53 V, so a fixed-3.3 V Pico really does overdrive it — that
claim was checked and holds. The two boards' requirements were exactly inverted
in the documentation: the shifter was built for the board that did not need it
and turned out to be necessary on the one that did.

**The lesson is the deferral, not the number.** Two documents pointed at each
other for weeks and neither owned the fact. A measurement nobody had taken read
as a disagreement between sources, which is the shape that makes it survive
review.

<a id="item-104"></a>

### Item 104 — ~~the generators restate board facts as literals~~ — CLOSED 2026-12-08: the clock port, the I/O standard and the PLL clocks come from the config

From the 2026-08-30 review, "suspected" tier. Three findings, one fix pass —
each restates in a generator something the config already knows.

- `TimingConstraints.scala:127` — `pllOutputs = Seq(1, 2, 3)` and
  `Board.scala:105` `alteraClockPath` encode the EP4CGX150's altpll hierarchy.
  MAX1000 uses `c0/c1`; CYC5000 uses `outclk_*` on a path that is not
  `altpll_component` at all. Neither consults `PllSpec`, which exists as the
  single source for PLL shape.
- `QuartusProject.scala:72` states `"3.3-V LVCMOS"` device-wide, three lines
  below a comment reading *"what Quartus CANNOT know stays here: which I/O
  voltage the board wires its banks to"*. `XdcGenerator.scala:128` defaults
  every pin to `LVCMOS33` and never reads `portIoStandards` at all.
- `TimingConstraints.scala:123` says `clk_in`, `XdcGenerator.scala:37` says
  `sys_clk` on port `clk`, `LpfGenerator.scala:85` states it a third way. The
  fact is already in `manufacturer.explicitClockPort`.

**Why this is not urgent and is still real.** What protects the other boards
from the PLL literal is `instanceName.isEmpty` — a DIFFERENT fact from "this
PLL has three outputs". Add an instance name to the MAX1000 and Quartus
discards the entire `set_clock_groups` with a warning.

**The I/O standard half got sharper on 2026-08-31**: see [item 103](#item-103).
Board voltages in this project have been wrong in the docs for weeks at a time,
and a generator that hardcodes one is a place that cannot be corrected by
measuring.

**Closed 2026-12-08.**

- **The PLL third was already gone.** Item 173 made every constraint name the
  design's PLL by its instance and output order (`designPll`,
  `PllVendor.clockPath`).
- **The clock port was live.** `TimingConstraints` put the board clock on
  `clk_in` for every vendor, so its Vivado rendering named a port no Xilinx
  top has, and `XdcGenerator` wrote its own `create_clock` on `clk` beside it.
  - `BoardDesign.clockPort` is now the one answer, from
    `Manufacturer.explicitClockPort`.
  - `TimingConstraints.boardClock` is the one constraint. On Vivado it is
    still named `sys_clk`, the name the tracked `sdr_cdc.xdc` files use.
- **The I/O standard was live.**
  - `Board.ioStandard`/`portIoStandards` are `hw.IoStandard`, rendered per
    toolchain. They used to be each toolchain's own spelling: "LVCMOS33" in
    one field, "2.5 V" in another.
  - One lookup, `PinResolver.ioStandard`, serves QSF, XDC and LPF. Two
    boards disagreeing on a port are refused.
  - The XDC no longer writes LVCMOS33 on every pin, nor the Quartus project
    "3.3-V LVCMOS" device-wide.
- **Output:**
  - QSF, project Tcl, XDC, LPF and hw_verify descriptor are byte-identical
    for 27 presets.
  - The RTL is byte-identical for 11.
  - Only `TimingConstraints`' own Xilinx rendering changes, and no flow reads
    it.
- **Left open:**
  - `XdcGenerator` still writes `CFGBVS VCCO`/`CONFIG_VOLTAGE 3.3` for every
    board.
  - `MeshPrbsTop` writes its own XDC with LVCMOS33.
  - `TimingConstraints`' DDR2 false paths name ports as literals. They are
    held to the real top by the new port test.

Guard: `ConstraintFactsTest` (`jop.config`), 10 tests.

- 5 were red on the unfixed code: the port check on wukongSdram, and the four
  I/O-standard checks.
- The PLL check was proved red by restoring the pre-173 literal.


<a id="item-105"></a>

### Item 105 — ~~assembly navigation assumes the first board is the FPGA~~ — CLOSED 2026-12-08: board order is held irrelevant; uart= resolves per system

`HwVerifyDescriptor.scala:124` and `LpfGenerator.scala:70` use
`assembly.boards.head`; everything else uses `fpgaBoard`
(`boards.find(_.hasFpga).get`). `SystemAssembly`'s `require` guarantees SOME
board carries an FPGA, not the first one.

Safe today only because every composite happens to list the core board first. A
daughter-board-first assembly gives `HwVerifyDescriptor` `FAMILY=unknown` and no
`PROBE_ALIAS`/`CONSOLE_ALIAS` lines, and hands `LpfGenerator` the daughter
board's `ioStandard` and `parkedPins`.

Same root: `UartPartOverride` (`JopConfig.scala:179`) validates against
`fpgaBoard.devices` only, so `JopTopVerilog wukongDualIndependent uart=J11_UART`
is refused even though `assembly.pinMapping` resolves it — `J11UartAdapter` is a
second board in the assembly. Loud rather than silent, but wrong.

**Closed 2026-12-08.**

- **The `boards.head` reads were already gone.** `HwVerifyDescriptor` and
  `LpfGenerator` had used `fpgaBoard` since a87ea06e (2026-10-10), with no
  test.
- **`uart=` still answered a weaker question than the constraints ask.** It
  checked for a part NAME on any board.
  - That passed an LED and an SDRAM chip.
  - On a two-system design it moved both consoles onto one part:
    `wukongDualIndependent uart=J11_UART` put both UARTs on balls A5/A4
    without complaint.
- **Now the part's TXD and RXD must resolve through the assembly**, which is
  the question `PinResolver` asks.
  - `uart=<system>:<part>` moves one system's console.
  - Two systems sharing a ball are refused, and so is `ddr3:PICO_UART0`: it
    reaches J11 too, under another name.
  - An unknown system is refused.
  - The comment at `wukongConsolePart` that said the dual builds "cannot use"
    `uart=` is corrected.

Guard: `AssemblyOrderTest` and `UartPartOverrideTest` (`jop.config`).

- **`AssemblyOrderTest`.** Every multi-board preset, with its FPGA board
  listed last, must generate identical timing, QSF/project, XDC, LPF and
  descriptor. A base-board-first i5 is checked too, with a distinguishing I/O
  standard. Red with `boards.head` restored: colorlightDbI5Eth's descriptor
  said `BOARD=colorlight-atari800-base-v1.0`.
- **`UartPartOverrideTest`.** 5 of 7 were red on the unfixed code. The other
  2 are red with the `fpgaBoard.devices` check restored.


<a id="item-106"></a>

### Item 106 — ~~the device map is keyed by raw strings in three places~~ — CLOSED 2026-12-08: every device is found by its type; there were 23 sites

`BoardDesign.scala:175` is `Map[String, DeviceInstance]`. Two consumers still
match literals rather than `DeviceType.key`:

- `JopConfig.scala:1425` — `filter { case (k, _) => k == "uart" }`. A preset
  naming its UART entry anything else yields an EMPTY device map, which is
  valid: the design elaborates with no UART and no UART constraints.
- `JopConfig.scala:596` — `sys.devices - "vgaText"`, a silent no-op if the key
  differs, which would leave `ep4cgx150DbVgaDma` instantiating both VGA drivers.
- `HwVerifyDescriptor.scala:129` uses the key but as a literal.

Every producer currently writes `"uart"`, so nothing is broken. This is the
surviving family of the `"eth"` / `"ethernet"` bug (item 66), which emitted no
error and simply left the Ethernet clock group out.

**Closed 2026-12-08 — a device is found by its TYPE, never by the name a
preset gave it.** The family of item 66's `"eth"`/`"ethernet"` and item 121's
Const.java lookup.

- **There were 23 sites, not three.**
  - The item's three: `uartOnly`'s `k == "uart"`, `ep4cgx150DbVgaDma`'s
    `devices - "vgaText"`, and `HwVerifyDescriptor`'s
    `deviceType.key == "uart"`.
  - The UART pin wiring itself: `devicePin[Bool]("uart", …)` and
    `devicePins.contains("uart")`, in JopCore's BRAM wrapper,
    JopCoreWithSdram, JopCluster (cores 1+ and the per-core TX), and eight
    places in JopTop.
  - Two `deviceType.key == "uart"` comparisons in JopTopVerilog.
- **A UART named otherwise broke the build.** A core named `"console"`
  failed elaboration with `NO DRIVER ON io_console_rxd`, because the wrapper
  looked for `"uart"`. In a top that did not drive the pin, its TX would
  have been tied idle.
- **`DeviceTypes.nameOf(devices, type)`** is the one lookup, and refuses
  two of a type. On top of it:
  - `devicePinOf`/`hasDeviceOf` on JopCore and JopCluster (the cluster's
    pins are core 0's);
  - `uartOnly` filters by type;
  - `JopConfig.replaceDevice(sys, type, by)` builds `ep4cgx150DbVgaDma`.
- **No preset was affected:** every one names its UART `"uart"`. The
  normalised Verilog of `ep4cgx150DbVgaDma`, `wukongDualIndependent` and
  `ep4cgx150Smp 2` is identical to HEAD's.

Guard: `DeviceNameTest` (`jop.config`), 4 tests, all red first:

- no device lookup in the RTL, the generators or JopConfig uses a literal
  name (red: 23 sites);
- a core whose UART is named `console` elaborates with its TX driven by the
  UART (red: `NO DRIVER ON io_console_rxd`);
- `uartOnly` keeps a UART whatever it is named (red: an empty map);
- `replaceDevice` replaces by type (red: both VGA drivers left).


<a id="item-107"></a>

### Item 107 — ~~`alchitry-au`'s bitstream has no prerequisite on its project~~ — CLOSED 2026-12-08: every board's `all` builds in dependency order

`fpga/alchitry-au/Makefile:73` — `all: microcode generate ips project bitstream`
— and `bitstream:` at line 96 does not depend on `project`. Correct when make
runs them in order; racy under `make -j`. Same shape at `cyc5000-sdram:43` and
`max1000:81`, though those bottom out in `$(SOF_FILE)`, which does carry its
prerequisites.

**Closed 2026-12-08 — prerequisites, not list order.**

- **`alchitry-au`:**
  - `bitstream: project`;
  - `project: $(GEN_STAMP) $(MIG_XCI)`;
  - the MIG is a file remade from `mig.prj` and `create_mig.tcl`, where
    `ips` regenerated it on every call.
- **Reading every board's `all`, not the three named, found two more of the
  same shape:**
  - `alchitry-au-ddr3-test` (`project: generate ips`, `bitstream: project`);
  - the A-E115FB, whose `.sof` did not depend on the DDR2 `.qip` its project
    lists. `smp`, `eth` and `exerciser` never ran `ip` at all.
- **Not racy:** `cyc5000-sdram` and `max1000`, where `generate` and `build`
  meet at the RTL stamp.
- **`microcode` is a declared exception:** a cold `make -j all` runs asm
  twice.

Guard: `.github/scripts/check-bitstream-prereqs.sh`, part 2. On every board,
the last step of `all` must reach every earlier step through prerequisites.

- Red on alchitry-au, alchitry-au-ddr3-test and a-e115fb-ddr2.
- Also red on a stale declared exception.


<a id="item-108"></a>

### Item 108 — ~~README's 16-core claim rests on figures README itself withdrew~~ — CLOSED 2026-10-13: the claim is gone

> **CLOSED 2026-10-13, in the docs review.** `README.md` now states the
> validated ceiling — 1, 4, 8 and 12 cores at 60, 60, 50 and 36 MHz — and that 16
> does not fit (182,501 of 149,760 LE). `qmtech-ep4cgx150-board.md` had the same
> claim as a "16 cores, Working" table and a "16 (verified)" comparison row; both
> are replaced. `implementation-notes.md`'s line is corrected, and
> `ihlu-design-analysis.md` and `smp-performance-analysis.md` carry a dated note
> that their 16-core figures are unsupported. **No guard**: nothing stops a doc
> claiming a core count again.

`README.md` advertises SMP "up to 16-core" on the EP4CGX150 in four places.
The supporting figure — 86 % LE, +1.8 ns slack at 80 MHz — appears undated in
`implementation-notes.md:155`, `ihlu-design-analysis.md` and
`smp-performance-analysis.md`.

Two things undercut it. `README.md:463` explicitly drops SMP resource figures as
undated — *"they have been dropped rather than left undated"* — while keeping
the headline that depends on them. And `JopCluster.scala:59`'s
`require(cpuCnt <= 16)` is an ARCHITECTURAL ceiling from a 4-bit `rootSel`
field, not a fit result; the docs read it as a fit guarantee.

Note the validated ceiling is 12 (and 12 needs `mcache=14/5` to route at all —
see item 34). 16 has never been built successfully: it was measured at 182,501
of 149,760 LE.

<a id="item-109"></a>

### Item 109 — ~~`wukongFull` has never been rebuilt since the frem fix~~ — CLOSED 2026-08-31, DoAll 66/66

> **The closure test was run and it passes.** `wukongFull`, all four compute
> units, `bytecodes "*" -> "hw"`, DDR3 at 100 MHz: timing **MET (WNS +0.349 ns,
> WHS +0.048 ns)**, `Download OK (checksum 0xe3b17aaa)`, and DoAll
> **66/66 with zero failures**, ending `JVM exit!`. `FloatTest ok`,
> `FloatField ok`, `FloatArray ok` — the three that died before.
>
> This is the first time this preset has ever passed DoAll.
>
> **A false start worth recording.** The first attempt streamed all 288 KB, then
> `Checksum timeout: got 0 bytes` and the board went unresponsive. It was not
> the fix and not the baud: `wukongFull` deliberately declares 1 Mbaud rather
> than the 2 Mbaud default (a measured CH340N limit, documented in the preset),
> and the ready handshake had already succeeded at that rate. Downloading
> HelloWorld to the same bitstream gave 889 clean lines, which isolated the
> board as healthy; a reprogram and retry then passed. Transient, cause not
> established — if it recurs on a 288 KB image, that is the thread to pull.

[Items 69/74](#item-69) were closed on 2026-08-31 having proven the MECHANISM:
generating `Const.java` for `wukongFull` gives `SUPPORT_FLOAT = false` before the
registry change and `true` after.

**The closure test was not run.** `wukongFull` has not been built, programmed or
put through `DoAll` since. The claim that it now passes is an inference from the
flag, not an observation of the board — and this project's own record is that a
mechanism proven in isolation is not the same as a design that runs.

Cheap to close: `make -C fpga/qmtech-xc7a100t-wukong ddr3-build DDR3_CFG=wukongFull`,
then program and run DoAll. Until then item 69 should be read as "cause found and
fixed", not "preset works".

<a id="item-110"></a>

### Item 110 — ~~three corpora have never been reviewed~~ — CLOSED 2026-12-03: reviewed by boundary in sixteen rounds; the last seven (B10-B16) filed items 181-192

The 2026-08-30 review scoped to the generator layer, the Makefiles and the
docs — roughly 2,000 lines of new code. It never looked at:

| corpus | lines |
|---|---:|
| `java/runtime/src` — GC, `JVM.java`, SoftFloat | 50,895 |
| `java/tools/src` — jopa, jopizer, jopsim | 46,412 |
| `jop/core` + `jop/pipeline` — the RTL | 5,923 |
| `asm/src` — microcode | 2,982 |

**This is the gap that matters most, and the evidence is in the review itself.**
The `frem` defect lived exactly at the boundary between `JopConfig` and
`JVM.java`: a Scala registry decided a flag, the flag decided whether a Java
library was compiled in, and neither side was wrong on its own. A review scoped
to one corpus is structurally incapable of seeing that, and this project keeps
producing it — `Const.java` per-config (item 47's GOTCHA), the microcode boot
mode handed to the wrong preset (`ep4cgx150BramGc`), the baud that lives in
elaboration and is consumed by a Python downloader.

**Next review should be scoped by BOUNDARY, not by directory.**

---

**SCOPING EVIDENCE, 2026-08-31.** Two crossings found in about twenty minutes of
looking, both of the predicted shape — one fact, several languages, nothing
connecting them.

**B1. The object handle layout.** `GC.java:90` defines `OFF_PTR = 0`,
`OFF_MTAB_ALEN = 1`, `OFF_SPACE = 2`, `OFF_TYPE = 3`, `OFF_NEXT = 4`,
`OFF_GREY = 5`. The array-length offset is then restated twice more as a bare
literal:

```
asm/src/jvm.asm:1992      ldi 1 / add        // arrayref+1 (in handle)
BmbMemoryController:1259  ((addrReg + 1) << 2)   // handle[1]
```

Three languages, three copies of `1`, joined only by comments. Nothing would
notice a divergence, and changing the layout means finding all three by hand.
`OFF_PTR = 0` is implicit in the hardware as "read the handle with no offset",
which is the same dependency wearing no name at all.

**B2. The I/O address space** — historically the first entry in
`TROUBLESHOOTING.md`, "I/O Address Mismatch". `Const.java` is GENERATED
(`IO_BASE = -128`) from a Scala allocator that assigns addresses dynamically in
`0x80-0xFF`. `jvm.asm` carries **12 hand-written** `io_*` constants
(`io_cnt = -16`, `io_wd = -13`, `io_exc = -12`, ...) that must agree with it and
are maintained by hand. A mismatch sends reads and writes to the wrong device,
which is exactly the failure that troubleshooting entry describes.

**Candidate boundaries still unexamined:** boot mode -> microcode variant
(`ep4cgx150BramGc` was handed the serial ROM once); elaboration -> `summary.txt`
-> host tooling (`download.py`, `monitor.py`, `console.mk` all consume the baud
the RTL baked in); and `JopInstr.java`'s IMP_ASM/IMP_JAVA table against
`BytecodeConfig` in Scala, which is the boundary `frem` fell through.

---

**CLOSED 2026-12-03 — round B10-B16.** The first nine boundaries (B1-B9,
2026-08-31 to 09-02) filed their findings as their own items. The last seven
were reviewed in parallel, read-only, each told to search every language for
both sides of its boundary, to check claims against GENERATED artefacts
(`Const.java`, elaborated Verilog, the assembled ROMs) rather than sources, to
mark each finding verified or inferred, and to name the test that would fail.
Where a reviewer could run something, it did: B13 ran DoAll under JopSim, B14
ran the software arithmetic against Java on a desktop JVM and the compute
units in Verilator against Java, B12 assembled broken microcode in scratch.
The key claims were re-checked against the source before filing.

| round | boundary | filed |
|---|---|---|
| B10 | GC stop-the-world: `GC.java` ↔ `CmpSync`/`Ihlu` ↔ `Sys` | [181](#item-181), [192](#item-192) |
| B11 | hardware exceptions: RTL ↔ microcode ↔ `JVMHelp` | [185](#item-185), [186](#item-186), [189](#item-189), [192](#item-192) |
| B12 | microcode encoding and the jump table: Jopa ↔ decode ↔ `JumpTable` | [191](#item-191) — no live defect |
| B13 | JopSim ↔ the RTL | [189](#item-189) |
| B14 | compute units ↔ the software arithmetic ↔ Java | [183](#item-183), [184](#item-184), [190](#item-190) |
| B15 | interrupts and the RT scheduler: `Sys` ↔ fetch ↔ `Scheduler` | [187](#item-187), [188](#item-188), [189](#item-189) |
| B16 | the generational write barrier: card snoop ↔ every heap store | [181](#item-181), [182](#item-182), [192](#item-192) |

Two reviews found [181](#item-181) independently. The round confirms the
scoping's claim: of the twelve items, every defect sat on a crossing — a
collector that trusts a spin only one of its paths performs, a simulator still
calling the handler the microcode moved away from in February, a hardware unit
and a software routine both called `idiv` that disagree. Each half passed its
own tests.

**No guard.** A review is not a mechanism; what it found is guarded, or will
be, in the items it filed.

<a id="item-111"></a>

### ~~Item 111~~ — checks that cannot fail, and checks that never ran — **CLOSED 2026-09-04**

> **CORRECTED 2026-09-10 (audit of closed items) — and the failure was this
> item's own subject.** The closing paragraph asserts that *every* guard in
> `.github/scripts/` carries a `DISCIPLINE:` header and a `PROVED RED` line.
> **Four of ten carried neither**: `check-no-legacy-rtl-path.sh`,
> `check-no-intree-jop-path.sh`, `check-sim-xstate.sh` and
> `run-readme-walkthrough.sh` — all written *after* this item closed, so the
> practice decayed on its first use, including on the guard added for the
> [item 146](#item-146) X-state class failure.
>
> Because the six original guards *are* stamped, spot-checking any one of them
> confirmed the class while the newest guards were unproved.
>
> All ten now carry both, every `PROVED RED` line describes a proof actually
> run, and `check-guard-discipline.sh` asserts the class. Proving them red found
> a real defect: `check-no-intree-jop-path.sh` could not see
> `java/apps/X/Y.jop`, the exact path it exists to reject.
>
> Also: this item's *"all six guards in `make check-build`"* is now **nine**.

**NOT a proposal to test the tests.** That was the first reading of this item and
it is wrong — a guard for every guard never bottoms out, and the regress costs
more than the defects it would catch. Tests are proved capable of failing **when
they are written**, by running them red against the unfixed code, and re-proved
when something makes them suspect. That is a judgement, and automating it would
be the nightmare it sounds like.

What this item is about is narrower: **a check whose output cannot distinguish
"I looked and found nothing wrong" from "I did not look".**

**Three things went wrong, and only the first is about the test itself.**

**(a) Guards that could not fail** — 2026-08-30/31, all three caught by hand:

- `check-status-index.sh` reported *"priority list: 0 entries, none closed"* —
  passing because the extraction regex matched nothing.
- `check-console-baud.sh` first asserted a non-zero exit, which the unfixed tree
  also produced (`No rule to make target 'require-baud'`), then a `grep -i baud`
  which matched that very message.
- `GeneratedConstraintsTest` asserted an invariant that was simply wrong.

**(b) Checks that reported success without EXECUTING** — 2026-09-03, four in a
day, and the worse shape because nothing about the output looks wrong:

- The pre-push simulation gate, twice: `sbt -J-Xmx4g` and `sbt --no-colors` are
  CI-only flags this sbt rejects, and the first version read `tail`'s exit
  status through a pipe rather than sbt's. It announced *"rc=0, zero NO DRIVER"*
  for three simulations that never started — `NO DRIVER` was zero because
  nothing had elaborated.
- `quartus_pgm` is not on the interactive PATH, so five retries against a dead
  JTAG chain printed five blanks that read as five clean detections.
- CR line endings: `grep -cE ' ok$'` returned 0 where the answer was 67, i.e.
  "the board failed every test".
- The `grep` wrapper ([item 135](#item-135)).

**(c) A stale artefact, so the check ran against the wrong thing** —
[item 140](#item-140): a linker change that never reached the image, caught only
because the result was *impossible*.

**What actually works, and none of it is recursive.**

1. **Assert a structural invariant, not a tally.** A count is only evidence to
   a reader who already knows what to expect — and `priority list: 1 entries` is
   a perfectly legitimate value, so the count could never have flagged the
   2026-09-03 renumbering on its own. `1..N contiguous with no gaps or repeats`
   needs no expectation: it is true or it is not. That check is now in
   `check-status-index.sh` and catches the exact corruption that prompted it.
2. **Never accept an exit status as evidence.** Assert on content — a test
   tally, a distinctive phrase, a line count. Every one of (b) is this.
3. **Verify against the ARTEFACT, not the build.** `command grep` the emitted
   `.jop`, read the elaborated Verilog, diff the generated constraint file. A
   build that exits 0 has not said the change took effect ([item 140](#item-140)).
4. **Record red-before-green where it is done.** The discipline is human and
   should stay human; what is missing is durability. "Verified red against the
   unfixed code" in a commit message survives; doing it silently does not, and
   six months on nobody can tell which guards were ever seen failing.

**THE FINITE WORK IS DONE, 2026-09-04. The item stays open for the half that
cannot be finished.**

- **All six guards in `make check-build` proved red**, each by injecting the
  defect it exists to catch and confirming it fails AND names the problem:
  `check-status-index` (a `1. 1. **[#140]` renumbering), `check-workflow-sbt-setup`
  (a removed `setup-sbt` step), `check-docs-structure` (an unclosed fence),
  `check-generator-fallbacks` (a `getOrElse("ep4cgx150Serial")`),
  `check-generated-deps` (a dropped `.sdc: $(GEN_STAMP)`), `check-console-baud`
  (a changed guard message). Two of the *test* steps failed first — a `tail`
  swallowed an exit status, and an injection patched a string that did not
  exist, so the guard "passed" against an unmodified file. Both found by reading
  content.
- **The structural invariant** is in `check-status-index.sh`: the priority list
  must be numbered 1..N, contiguous, no repeats. It catches the exact 2026-09-03
  corruption, which the entry count could not — `1 entries` is a legitimate
  value.
- **`sbt testOnly` with a filter matching nothing exits 0** (`No tests to run`),
  measured on 2026-09-04. `formal-verification` and `simulation-tests` now tee
  their output and assert both that the phrase is absent and that a floor of
  tests ran (50 of 134 actual; 200 of ~500). They use `${PIPESTATUS[0]}`, since
  piping through `tee` otherwise reports tee's status and hides an sbt failure.
- **The practices are written down** in
  [docs/testing-discipline.md](testing-discipline.md), where the next person
  writing a guard will meet them.

**CLOSED 2026-09-04, with the residue moved rather than carried.** What remains
— proving a test red when it is written, re-proving one that becomes suspect —
is a standing practice, and a backlog that carries standing practices stops
being a list of things needing attention and becomes a list of things one ought
to be doing. Those are different documents. The practice now lives in
[docs/testing-discipline.md](testing-discipline.md), and is echoed at the point
of use: every guard in `.github/scripts/` carries a `DISCIPLINE:` header naming
which practice it follows and a `PROVED RED` line recording the defect it was
demonstrated against, and the four tests written to this pattern
(`ArrayCacheBoundsTest`, `CardTableTest`, `JopCardClearStallSim`,
`jvm/StringLiteral`) say the same in their own headers.

That echo is the durable half of practice 4: a guard whose header states how it
was proved red can be re-proved by the next person without archaeology, and one
that carries no such line is visibly untrusted.

<a id="item-112"></a>

### Item 112 — ~~`ConstraintDriftTest` covers 2 presets of 46~~ — CLOSED 2026-12-08: every hardware-verified preset has an oracle; every preset has a snapshot

It compares generator output against tracked oracles for `wukongSdram` and
`wukongDdr3` — and nothing else. `JopTopVerilog.resolveBase` accepts 46 names.

That is the STRONGEST check in the tree: an actual diff against a known-good
file, as opposed to `GeneratedConstraintsTest`'s completeness assertions. It has
roughly 4 % coverage.

The obstacle is real: most tracked `.qsf` files are BOARD pin references whose
port names are the board's rather than the design's, so a direct diff needs a
name mapping. Worth solving for the Altera boards, where the generators had no
drift coverage at all until 2026-08-31.

**Closed 2026-12-08.**

- **It covered 4, not 2.** `wukongSmp` and `xc7a100tDbSerial` were added in
  September. `resolveBase` now accepts 57 names.
- **54 are now diffed** on pins, I/O standards and clock periods, against
  three kinds of oracle:
  - tracked hand-written files: Wukong, DB_FPGA V5, Alchitry Au;
  - board references: QMTECH's EP4CGX150 core/daughter `.qsf`, the
    `fpga/bringup/` designs, and the A-E115FB document's connector table;
  - the deleted projects the CYC5000, A-E115FB and i5 ran from, restored
    verbatim under `spinalhdl/src/test/resources/constraint-oracles/`, and
    the pin lines of jopmin's MAX1000 project.
- **Board names need a mapping, and it is data a test checks:** every rename
  is used, present in its oracle, and one-to-one.
- **No pin disagreed.** There are two known gaps, both deliberate:
  - the A-E115FB's LEDs and console are 2.5 V since the 2026-10-12 jumper
    measurement;
  - `colorlightDbI5Eth` times `e_rxc` at 25 MHz (`TimingConstraints`,
    "EXCEPT RGMII ON AN ECP5").
- **Snapshot only:** `ep4ce6Sdram`, whose hand-written project assigned no
  pins.
- **Nothing generated:** the two Wukong dual presets, which read
  `wukong_dual.xdc`.
- **Every snapshot is regenerated deliberately**, with
  `JOP_UPDATE_CONSTRAINT_SNAPSHOTS=1 sbt "testOnly jop.config.ConstraintSnapshotTest"`.
  That run fails on purpose, so an update never passes silently.
- **Left open:**
  - `wukong_dual.xdc` is compared with nothing;
  - there is no oracle for the i9+ SDRAM balls, the XC7A100T DB's
    peripherals, the DB V5 console, or the i5 base board's parked SDRAM pins
    and `ser_rxd`;
  - the standalone and exerciser tops are outside `resolveBase`.

Guard: `ConstraintDriftTest` and `ConstraintSnapshotTest` (`jop.config`).
Proved red by six scratch edits:

- an EP4CGX150 SDRAM pin: 11 presets;
- the A-E115FB `clk_in` standard: 4;
- the board clock doubled: 31 drift, 51 snapshot;
- LVCMOS25 on the Xilinx LEDs: 28;
- the console's TXD and RXD crossed: 52 of 54 drift, all 55 snapshots;
- a dead, colliding rename: the mapping test.


<a id="item-113"></a>

### Item 113 — ~~`cold-check` covers 3 boards of 12~~ — CLOSED 2026-12-09: every primary board, up to the vendor tool

`cyc5000-sdram`, `alchitry-au`, `colorlight-i5` — one per toolchain, which was
the design. Only the CYC5000 reaches constraint generation; the other two stop
at RTL.

Not covered at all: the EP4CGX150 (the primary board), the Wukong (the one board
with a confirmed shared-rule defect), `max1000`, `a-e115fb-ddr2`, and every
exerciser flow. Every regression `cold-check` was built to catch was of a shape
that could equally have hit those.

**Closed 2026-12-09.**

- **`make cold-check` now runs `.github/scripts/cold-check.sh`.** It runs 12
  flows, each from an empty `build/` in one of 3 parallel clones (one per
  worker), up to the recipe that hands files to the vendor tool:
  - Quartus: `quartus_sh -t setup_proj.tcl`;
  - Vivado: `ddr3-build`, `jop-sdram-build`, `sdram-build`, the i9+'s
    `build`, the Au's `project`;
  - yosys/nextpnr: the i5's `pnr`.
- **`.github/scripts/cold-check-stub.sh` stands in for every vendor tool.**
  It checks that each file the tool would read exists and that the top is a
  module in the RTL, then records the call. Each flow requires that record,
  plus its own list of produced files: RTL, PLL, `.sdc`/XDC/LPF, project
  Tcl, microcode, `.jop`.
- **Time:** 4m50s, against 2m32s for the old three boards.
- **Not covered:** the A-E115FB's `make ip` (qmegawiz needs Quartus 18.1 and
  an X display) and the Xilinx MIGs. Those are vendor-tool steps; the stub
  accepts their outputs as made at fit time.
- **Found on its first run:** the Wukong SDRAM exerciser's `sdram-generate`
  had no microcode prerequisite and could not compile from a cold clone. It
  is fixed. `check-generated-deps.sh` missed it: it reads only rules that
  depend on a Scala source.
- **Declared, not fixed:** the Wukong's `ddr3-build` does not depend on its
  MIG (`ddr3-create-ip` is run by hand). The flow allows exactly that file,
  and goes red when the exception goes stale.
- **Left open:**
  - the SMP, dual and BRAM variants, `alchitry-au-ddr3-test`, the XC7A100T
    DB, `colorlight-db-i5`, the cluster carrier and the other EP4CGX150
    exercisers;
  - two cold-checks run at once with the default `COLD_DIR` would delete
    each other's directory.

Guard: `make cold-check` (`.github/scripts/cold-check.sh`,
`.github/scripts/cold-check-stub.sh`), to run after any change to
`fpga/*.mk`, a board Makefile or `build.sbt`. Red proof: five scratch edits
turned 9 of 12 flows red, each for its own cause:

- a PLL the project names but nothing writes;
- the A-E115FB pin script renamed;
- a Wukong generate without its microcode;
- the i9+ XDC written board-relative;
- the i5's LPF main renamed.

The stale exception was also shown red.


<a id="item-114"></a>

### Item 114 — ~~hardware evidence is discarded after every run~~ — WITHDRAWN 2026-08-31, it never was

> **This item was wrong, and filing it was a failure of the same kind it
> described.** `hw_verify.py` writes the full console text for EVERY run, pass
> or fail, to `<config>/hw_verify.run<N>.txt`, under a comment reading *"Keep
> the console text for EVERY run, pass or fail. A bare PASS with nothing behind
> it is not evidence, and this is the only record that the board actually said
> what the verdict claims."*
>
> The 8-core run of 2026-08-31 has `hw_verify.run1.txt`, 3,350 bytes, containing
> `SmpGcTest: cores 8, publishers 7`, `minors 10 verified 192 errors 0` and
> `SMPGC OK` — the exact lines this item claimed were thrown away.
>
> **How it was got wrong:** I looked at `hw_verify.log`, which is deliberately a
> one-line-per-run INDEX, saw 131 bytes, and concluded the evidence was gone
> without checking whether anything else had been written beside it. Then I
> reprogrammed the board and re-downloaded by hand to "recover" a transcript
> that was already on disk.
>
> The lesson is the one this whole review keeps producing: an absence observed
> in one file is not an absence. It is the same shape as reading a decoy
> `dram_pll.vhd` ([item 101](#item-101)) and as the two documents deferring to
> each other about a voltage neither had measured ([item 103](#item-103)).
>
> **What survives** is a much smaller point: `hw_verify.log` does not say that
> the transcripts exist or where they are, so a reader lands where I landed. One
> line in the summary naming the transcript file would close that.

`hw_verify.py` writes a 131-byte summary line and throws the board transcript
away:

```
2026-08-31T09:05:29 ep4cgx150Smp SmpGcTest run=1/1 expect='SMPGC OK'
ok=0 fail=0 exit=True crash=0 timing=MET PASS
```

The `SMPGC OK`, `cores 8, publishers 7`, `minors 10 verified 192 errors 0` that
constitute the actual evidence are gone. Re-establishing the 8-core record on
2026-08-31 meant programming and downloading by hand to recover them.

**This is how validation decay starts.** A verdict cannot be re-examined; a
transcript can. Every historical hardware claim in these documents is therefore
unauditable, which is exactly the position [item 101](#item-101) found itself
in — and it was resolved by a transcript that happened to be pasted into an item
by hand.

<a id="item-115"></a>

### Item 115 — ~~every simulation reports `Elaboration failed (2 errors)` and then succeeds~~ — CLOSED 2026-12-09: the unassigned registers are tagged, and the first pass is guarded

> **2026-10-13 — a second data point, and the counts match.** `JopCardMarkSim`'s
> first pass reports 6 errors and prints no messages; its restart lists exactly
> six notices: `icu.resultReg`, four `LruCacheCore` fill registers left unassigned
> when the cache is built without fill (`fillWord`, `fillEndWord`, `fillIssued`,
> `fillRsp`, each `UInt[1 bits]`), and one `Mem.readAsync can only be write first`
> in the fetch stage. Six for six. Not proved — the first pass names nothing —
> but it says what to try: tag those registers `allowUnsetRegToAvoidLatch` and
> see whether the count drops by the same number. Whether `JopCoreBramSim`'s pair
> is `resultReg` plus the same `readAsync` note is unchecked.

`JopCoreBramSim` prints

```
[Warning] Elaboration failed (2 errors).
          Spinal will restart with scala trace to help you to find the problem.
```

then re-elaborates, runs, and produces correct output. Deterministic — three
consecutive runs, and it is **pre-existing**: reverting only `JopCoreConfig.scala`
to `origin/main` reproduces it exactly.

The second pass names `UNASSIGNED REGISTER
(toplevel/jopCore/pipeline/cu/icu/resultReg : UInt[64 bits])` at
`IntegerComputeUnit.scala:50`, which is [item 45](#item-45)'s territory — but
nobody has established that the two errors of the first pass ARE that register,
or why the second pass proceeds where the first refused.

Nothing depends on it today. It is filed because a permanent "failed" banner in
every simulation log is a warning that has become normal, and this project has
already learned what those cost (item 100's `overriding recipe`).

**Closed 2026-12-09.**

- **What the two errors were.** `UNASSIGNED REGISTER .../cu/icu/resultReg :
  UInt[64 bits]` with an init value. `IntegerComputeUnit` assigns that
  register only in its multiply and divide states, so the default core never
  assigns it.
- **Why the run carried on.** SpinalHDL's `PhaseCheck` raises it as a
  `PendingError` when the register has no scala trace (the first pass) and as
  a `SpinalWarning` when it has one (the restart).
- **How to see them.** `SpinalVerilogBoot.singleShot`, the first pass alone,
  prints what the banner only counted.
- **The fix is `allowUnsetRegToAvoidLatch`**, as `mulWide` already had.
  LruCacheCore's four registers that only a fill assigns (`fillWord`,
  `fillEndWord`, `fillIssued`, `fillRsp`) did the same to every cache-harness
  sim, and carry the same tag.
- **Nothing generated changes:** both passes make each register its init
  constant. ep4cgx150Serial's Verilog is byte-identical, and DoAll gives 68/68
  at 44,477,651 cycles with no banner.
- **The guard also found `JopSmpDdr3Sim` had never elaborated:** `io.jpc` was
  12 bits against 14. Its harness now takes its widths from `JopCoreConfig`.

Guard: `FirstPassElaborationTest` (`jop.sim`, CI's unit job). It elaborates 13
sim and board top levels through `singleShot` and fails on any first-pass
error.

- Red 10 of 13 on the unfixed RTL; the three cache harnesses stayed red until
  the fill registers were tagged.
- Green 13 of 13.


<a id="item-116"></a>

### Item 116 — ~~`current-status.md` is 491 KB and cannot be read~~ — DONE 2026-08-31

> **CORRECTED 2026-09-10 (audit of closed items).** The consistency guards hold;
> **nothing guards size**, and the split has decayed. The file is back to
> **7,078 lines / 376 KB** from the 4,828 recorded here. The operating rule was
> that sections ≥100 lines move to `docs/status/item-N.md`; six now violate it
> in-file — item 141 (**717 lines**), 131 (232), 136 (226), 128 (155), 129
> (108), 111 (103). Item 141 alone is larger than any of the 18 journals that
> were split out.

9,200 lines. It is the file every session is told to read first.

As of 2026-08-31 `make check-build` keeps it CONSISTENT — every item anchored,
no duplicate anchors, every `#item-N` link resolving, no closed item in the
priority list. None of that makes it usable. The 2026-08-30 review had to be
told not to open it whole, and its own agent worked by `grep` and line ranges.

**Done 2026-08-31: split, plus navigation.** The 18 items whose sections ran to
100 lines or more — 5,046 lines, 58 % of all item text — moved to
`docs/status/item-<N>.md`. Each keeps its heading, its anchor, its opening
summary and its gotchas here, and gains a `Full journal →` link. 9,671 lines to
4,828.

**The anchors deliberately did NOT move.** Every `#item-N` reference in the repo
and in commit messages still resolves against this file, so the split is
invisible to everything that cites it.

**Verified byte-identical**, not eyeballed: each journal was diffed against the
original span, 18 of 18 exact. That mattered — the first attempt bounded each
item from its heading to the NEXT heading, which swallowed the following item's
`<a id=>` line and silently unanchored 18 items. `check-status-index.sh` caught
it immediately, which is why the restructuring was safe to attempt at all: the
guards landed first, on 2026-08-31, and this was the first real use of them.

A navigation header now says which of the three sections answers which question,
and the guard was extended to assert every journal is present and linked.

<a id="item-117"></a>

### Item 117 — ~~nothing prevents a preset that no flow selects~~ — CLOSED 2026-12-09: a test requires a flow or a listed row for every preset

Seven presets are reachable only by typing their names — recorded in
`docs/measurement-presets.md` on 2026-08-31, with the finding that all seven
carry real published results and none has EVER been referenced by a Makefile or
CI job.

Documenting them does not stop an eighth. A test could assert that every name
`resolveBase` accepts is either referenced by a flow or listed as a measurement
vehicle, which would make the choice explicit at the moment a preset is added
rather than discovered by an audit months later.

**Closed 2026-12-09** (agent, then merged).

- `jop.config.PresetSelectionTest` reads every name `resolveBase` accepts.
  Each must be named by a flow -- a Makefile, a `.mk`, `ci.yml`, a CI guard
  script, or a script under `fpga/scripts` or `tools/`; comment lines do not
  count -- or appear in a table row of `docs/measurement-presets.md`. A listed
  preset must still exist and must not be selected by a flow. Adding a preset
  is now an explicit choice: wire it in, or write its row.
- **The audit found 23 unselected presets, not 7.** Five were named only in
  Makefile comments (e.g. "CFG=colorlightDbI5Eth on each of the above"). They
  are in a second table, "Presets driven by hand" -- board variants built with
  `CFG=`, debug-isolation builds, `minimum`/`ep4ce6Sdram` (sizing),
  `wukongSdrSmpSim` (simulation) -- each saying how it is driven.
- **Proved red** on ce37f84b (23 named), and with the table in place by four
  scratch edits, each failing its own case: a new unselected preset, a removed
  flow reference, a listed preset written into a Makefile, and a row for a
  preset that does not exist.
- **First merged run, red in the lead's tree:** it read the A-E115FB's
  generated DDR2 IP Tcl (gitignored, present only where that IP was built),
  whose prose says "minimum", as a flow selecting the `minimum` preset. The
  test now scans only source -- `git ls-files --cached --others
  --exclude-standard` -- so a new, uncommitted Makefile still counts and build
  output never does (fde3424c).

Guard: `spinalhdl/src/test/scala/jop/config/PresetSelectionTest.scala`


<a id="item-118"></a>

### ~~Item 118~~ — a CANCELLED nightly is silent; a failed one is not — **CLOSED 2026-09-04**

Run `33377819507`, 2026-08-31T09:28Z, `schedule` on `main`: **cancelled** after
1h4m13s.

That is [item 47](#item-47)'s failure mode, which is marked FIXED — the
`concurrency.group` gained `github.event_name` precisely so a push could not
kill a scheduled run. No push of mine landed at 10:32.

**Do not assume the fix regressed.** The cancellation coincides with a 12-core
Quartus fit being killed on this host, so runner contention or a self-hosted
resource limit are at least as likely.

**RESCOPED 2026-09-04. The incident is closed; the silence is the item.**

The cancellation has not recurred — four consecutive successful nightlies since
(09-01, 09-02, 09-03, 09-04), and `readme-walkthrough-long`, the only
schedule-gated job, reached `success` in each of the last five scheduled runs.
So the schedule-only coverage is real and is running, which was the thing worth
establishing.

**Superseded 2026-09-09.** `readme-walkthrough-long` no longer exists — item 147
made step 8 fast enough to run on every push, and it was merged into
`readme-walkthrough`. Worth recording *why* that is an improvement and not just
a tidy-up: being schedule-gated is exactly how item 147 hid. Three days of
pushes gave no signal because the only job that ran step 8 ran at 03:00, so a
failure introduced on 09-06 was invisible to every push until someone read a
nightly. "The schedule-only coverage is real and is running" was true, and still
left a three-day detection gap.

**CORRECTED 2026-09-04.** This item claimed "its failure mode is silence" and
that was too broad: GitHub emails the workflow's owner when a scheduled run
FAILS, so a genuine failure does reach a person. That half of the concern was
wrong.

**But the run this item was filed for did not fail — it was `cancelled`**
(verified: run `33377819507`, `event=schedule`, `conclusion=cancelled`), and a
cancellation produces no failure notification. So the one event that prompted
this item is precisely the case that stays silent, and it sat unnoticed until
someone went looking. In 60 runs the only non-success on the schedule is that
one cancellation; there has never been a scheduled `failure` to test the email
path against.

**Incidental, and worth knowing:** the cron is `0 3 * * *`, but that is when the
run is QUEUED — it then waits for a runner, and the runs land between **07:43
and 09:49**. Nothing depends on the hour today, but do not build anything that
assumes 03:00.

**CLOSED 2026-09-04, as a recorded fact rather than an open task.** Failure is
covered by email; the residue is that a CANCELLED scheduled run notifies nobody.
That has happened once in 60 runs, and [item 47](#item-47) already removed the
mechanism — a push killing a scheduled run — that would have made it systematic.

Nothing here needs attention, and a backlog carrying "we could add a notifier"
stops being a list of things needing attention. The fact is written down; if a
second cancellation ever goes unnoticed, this item is the precedent and reopening
it is the right move.

<a id="item-119"></a>

### Item 119 — ~~the object handle layout has no single definition and no coverage~~ — CLOSED 2026-12-08: one definition, `HandleLayout`, and every side held to it

**Boundary review B1 (item 110), 2026-08-31.** `GC.java:90` defines the handle
field offsets. Roughly **25 sites outside it re-express the same layout** across
four languages, joined only by comments.

**Offset 1 (`OFF_MTAB_ALEN`) is written as a bare literal in:**
`BmbMemoryController.scala:1259` (`(addrReg + 1) << 2  // handle[1]`),
`asm/src/jvm.asm:1993`, `jvm_long.inc:333` and `:412` (array length), and
`jvm_call.inc:168` and `:312` — where the SAME word is read as the **method
table pointer** for every virtual and interface call. Word 1 has two meanings
and nothing but the code path discriminates them.

**Offset 0 (`OFF_PTR`) is worse: it is expressed as the ABSENCE of arithmetic**
in at least 14 places — `BmbMemoryController.scala:1055`, four `stmraf`s in
`jvm_long.inc`, two in `jvm.asm`, `System.arraycopy`, `Startup.xastore`. There
is no literal to grep for. Moving it would require an insertion at each, and
the failure lands in the GC's own handle table.

**A second, deliberately decoupled definition exists.**
`java/runtime/src/jvm/java/lang/System.java:17` redeclares
`OFF_MTAB_ALEN = 1`, and line 56 reads `rdMem(srcHandle + /*GC.*/OFF_MTAB_ALEN)`
— the `GC.` qualifier commented out on purpose. Change GC.java and `arraycopy`
keeps the old word as its length, then copies that many words. Silent overrun.

**`OFF_MEM = 5` aliases `OFF_GREY = 5`**, both live: `Memory.java:304` reads the
word `JVM.java:122` writes the grey-list link into. Under the SATB barrier
`getMemoryArea()` can return a grey-list successor cast to a `Memory`.

**COVERAGE: none.** No elaboration `require` mentions a handle offset. The
formal suite drives `handle := 0` and proves only state-machine liveness;
`ArrayCache`/`ObjectCache` treat the handle as an opaque tag.
`BmbMemoryControllerSdramTest` writes only `handle[0]`. And the tests that would
exercise the RTL's bounds check —
`java/apps/JvmTests/src/jvm/Array.java:89,105,113,117` — are **commented out**,
under a live `println("\tupper bound exception comes too late")` at :78. Only
the NEGATIVE index case runs, and that exits at `BmbMemoryController.scala:1044`
without ever reading handle[1].

So the RTL's one and only use of a handle offset has no test, no formal
property and no elaboration check. In the permissive direction DoAll still
reports 66/66, `SmpGcTest` still prints `SMPGC OK`, and every out-of-bounds
array access becomes a silent adjacent-memory read or write.

**`docs/architecture/constant-dependencies.md` names the wrong two sides** —
it says the layout must agree between GC.java and JOPizer. JOPizer has no stake:
it never lays out handles (grep over `java/tools/src` finds only BCEL
`InstructionHandle` noise). The real other sides are the microcode and the RTL,
which that document omits, and it also omits `OFF_ELEM = 6`.

**The fix that fits** is the one the project already uses for the neighbouring
class-struct constants: `ConstGenerator` emits `CLASS_HEADR`, `CLASS_SUPER` and
friends into `Const.java`. The handle offsets are the one constant family it
does not carry, and the mechanism is already there.

**Closed 2026-12-08 — one definition, and every side held to it.**

- **The definition.** `spinalhdl/src/main/scala/jop/memory/HandleLayout.scala`
  names every handle word (PTR 0, MTAB_ALEN 1, SPACE 2, TYPE 3, NEXT 4,
  GREY 5, ELEM 6, MEM 7, SIZE 8) and `require`s at elaboration that they are
  distinct, inside the handle, and that PTR is 0.
- **Word 0 is a requirement, not a parameter.** The RTL and about fourteen
  microcode reads take the data pointer as the handle itself. There is no
  offset to substitute, so the definition states the constraint instead of
  pretending it can move.
- **The RTL.** `BmbMemoryController`'s bounds check reads
  `addrReg + HandleLayout.MTAB_ALEN`, not `addrReg + 1`.
- **Java and JopSim.** `ConstGenerator` writes every field into Const.java as
  `HANDLE_*`. GC.java's `OFF_*` and `HANDLE_SIZE` are now `Const.HANDLE_*`.
  System.java's deliberately disconnected `OFF_MTAB_ALEN = 1` reads
  `Const.HANDLE_MTAB_ALEN`, so `arraycopy` follows a layout change instead of
  overrunning. `JVMHelp.makeHWObject` and JopSim's seven reads of word 1 use
  the name too.
- **The microcode.** All five reads of word 1 are now `ldi HANDLE_MTAB_ALEN`:
  arraylength, laload, lastore, invokevirtual and invokeinterface. The name
  comes from `asm/src/handle.inc`, which `jvm.asm` includes. The microcode is
  assembled before sbt runs, so that file cannot be generated at build time;
  `HandleLayoutTest` requires it to equal `HandleLayout.asmInclude` exactly.
- **`OFF_MEM` has a word of its own: 7.** It was 5, the grey link's word, so
  `Memory.getMemoryArea()` could return a grey-list successor as a `Memory`.
  It is written and read only under `Config.USE_SCOPES`.
- **The documentation.** `docs/architecture/constant-dependencies.md` §2 now
  names the real sides (the RTL, the microcode, the runtime and JopSim, not
  JOPizer) and lists all eight words.
- **The coverage gap** the item also named, the RTL bounds check with no test,
  closed earlier: `Array.java`'s upper-bound cases were re-enabled for items
  119, 128 and 129 and run in DoAll.

**Guard.** `HandleLayoutTest` (in `jop.memory`, so it runs with the unit tests
in CI) has 7 tests, each red before the change:

- handle.inc equals `asmInclude`;
- the microcode has 5 named reads of word 1 and no bare literal beside a
  handle comment;
- Const.java carries every field;
- GC.java takes every offset from Const;
- System.java declares no number;
- JopSim and JVMHelp have no `ref+1`;
- the RTL names the length word.

**Evidence.**

- **The microcode is byte-identical** in all six images.
- **The generated `ep4cgx150Serial` Verilog is identical** to HEAD once
  SpinalHDL's line-number names are normalised. The control was regenerated
  at HEAD from a stash.
- **The Java images grew 10 words**, from Const's new static fields. DoAll ran
  68/68 in the RTL sim at the same 44,477,246 cycles.
- **Other simulations:** SpOvTwice passes, DeepAll 4/4, and
  `JopIhluGcBramSim` 2 cores, verified=192.
- **`JopGenGcAppSim` `MultiArrayGcTest`** printed "MULTIARRAY GC OK" at
  168.6M cycles. It needs a cap above the sim's 100M default, which it hit
  silently on the first try.
- **The JopSim comparison against the RTL** on GenBarrierTest matched line for
  line, and all five JopSim targets passed.
- **Suites:** unit 780, formal 152 and `make check-build` all pass.

Items [138](#item-138) (the class-struct layout) and [192](#item-192) (the
other restated constants) are the same problem for other constant families,
and this mechanism fits them.

<a id="item-120"></a>

### Item 120 — ~~`Const.java`'s dependencies omit every file that decides an I/O address~~ — FIXED 2026-08-31

**Boundary review B2 (item 110), 2026-08-31.** `java/Makefile:47-52`:

```
$(CONST_JAVA): $(CONST_STAMP) \
               .../jop/generate/ConstGenerator.scala \
               .../jop/config/JopConfig.scala \
               .../jop/config/JopCoreConfig.scala
```

Missing: `jop/io/IoAddressAllocator.scala` (the packing rule),
`jop/io/DeviceTypes.scala` and `jop/config/DeviceInstance.scala` (every device's
`addrBits`), and `jop/memory/JopMemoryConfig.scala` (`JopIoSpace` — `SYS_BASE`,
`UART_BASE`, `CARD_BASE`, `ZERO_BASE`).

The RTL is regenerated from Scala on every build. `Const.java` is not. Change
`SdNative.addrBits`, or move `CARD_BASE`, and the hardware moves while
`Const.java` reports "Nothing to be done".

**Exactly the shape of item 60's `.sdc`**: a generated artefact whose
prerequisites omit an input that determines its content, so it is written once
and then silently stale. The observable failure is `TROUBLESHOOTING.md`'s first
entry — reads and writes land on the wrong device, the board looks dead, and
nothing goes red.

Confirmed by reading the Makefile. The stamp at `java/Makefile:29-33` already
exists to catch preset staleness; this is the same fix over a wider input set.

<a id="item-121"></a>

### Item 121 — ~~absent devices collapse to one address, and the HAS_* flags guarding them are never read~~ — CLOSED 2026-12-08: an absent device has an address nothing answers, Const.java finds devices by type, and every driver checks its flag

**Boundary review B2 (item 110), 2026-08-31.** `ConstGenerator.scala:47-50`
resolves an absent device to `"0"`, so on a uart-only preset
(`build/wukongDdr3/.../Const.java:229-244`):

```
IO_ETH = IO_BASE + 0;  IO_SD = IO_BASE + 0;  IO_VGA = IO_BASE + 0;
IO_SD_SPI = IO_BASE + 0;  IO_VGA_DMA = IO_BASE + 0;  IO_CFG_FLASH = IO_BASE + 0;
```

— all aliasing 0x80, with `IO_MDIO = IO_ETH + 8` and `IO_USB = IO_MDIO`.

The generator's own comment says to use the `HAS_*` flags for runtime checks.
**Nothing does:** `grep -rn "HAS_ETHERNET\|HAS_SD_CARD\|HAS_VGA" java/ --include=*.java`
matches only the definitions in `Const.java` itself.
`java/net/src/com/jopdesign/net/EthDriver.java:116-202` drives `IO_ETH + 0..4`
unconditionally.

Harmless today because 0x80 decodes to nothing (`ioRdData := 0`,
`JopCore.scala:377`), so a driver for an absent device reads zeros. It stops
being harmless if I/O space fills enough for the downward packer to reach 0x80,
at which point an absent-device driver writes to a real peripheral.

**The pattern that gets this right is already in the tree**: `GC.java:595,638`
reads `IO_CARD_SHIFT` at run time and derives `genActive = USE_GENERATIONAL &&
cardShift0 != 0`, with the RTL driving `cardRdData := 0` when the preset has no
card table. A device that answers proves itself present. It is the only in-band
probe anywhere, and it is the model the other drivers lack.

**Closed 2026-12-08 — an absent device has an address nothing can ever
answer, Const.java finds each device by its type, and every driver checks that
its device is there.** Done together with [item 122](#item-122).

- **`IO_ABSENT`, 0x80-0x8F, is a block the allocator never hands out**
  (`JopIoSpace.ABSENT_BASE`, reserved in `IoAddressAllocator.allocate`). Every
  device a build lacks is there. It used to be `IO_BASE + 0`, safe only
  because 0x80 is the LAST address the downward allocator reaches. Six
  16-address SD controllers filled the space to 0x80, and the absent
  Ethernet controller's `IO_ETH` was then the sixth SD controller. Such a
  configuration is now refused ("I/O space full"). 16 addresses because that
  is the largest device, so `IO_MDIO` (`IO_ETH + 8`) stays inside the block.
- **Const.java finds a device by TYPE.** It looked up the NAMES `"eth"`,
  `"sdSpi"`, `"vgaDma"`, `"sdNative"`, `"vgaText"`, `"cfgFlash"`, while the
  `HAS_*` flags went by type. So a VGA DMA device named `"vga"` (as
  `QsfGenerator` and `AlteraUtilSweep` name theirs) was present, with
  `HAS_VGA` true, and `IO_VGA_DMA` was 0x80. A build may have one device of
  each such type; a second is refused by name.
- **Per-type flags** `HAS_SD_SPI`, `HAS_SD_NATIVE`, `HAS_VGA_DMA` and
  `HAS_VGA_TEXT` are new. `getInstance()` of `EthMac`, `Mdio`, `SdSpi`,
  `SdNative`, `VgaDma` and `VgaText` returns null without its device.
  `EthDriver.init()` returns false, and `send`/`receive` do nothing. The
  flags are compile-time constants, so a build with the device pays nothing.
  Before, nothing read any `HAS_*` flag. The in-band probe the item pointed
  at (`GC`'s read of `IO_CARD_SHIFT`) was not needed: Const.java is per
  build, so the flag is exact for a single-system build. A multi-system build
  shares one Const.java, and there a flag is true if ANY system has the
  device; that system-level gap is noted under item 122.
- **Removed:**
  - `IO_STATUS2`/`IO_UART2`, fixed at 0xB0/0xB1 inside the allocator's
    range;
  - `IO_USB`/`IO_USB_STATUS`/`IO_USB_DATA`, an alias of the MDIO slot.

  Only JopSim read them, and its `IO_USB_STATUS` case answered an MDIO
  status read with "UART ready" on any preset with Ethernet.
- **Every preset's present devices are where they were** (Const.java diffed
  for all 41), apart from item 122's one move.

**Guard.** `IoAllocationTest` (`jop.config`), red first on all five:

- an absent device's address is never a present device's, even with the
  space full (red: `IO_ETH` was `sd5`);
- every preset's absent devices are at `IO_ABSENT`, where no device is (red:
  no `IO_ABSENT`);
- Const.java finds a device by type (red: `IO_VGA_DMA` 0x80, device at
  0xE8);
- every driver checks its flag (red: none did);
- with item 122, every system's cores place their devices where Const.java
  says.

Guard: `IoAllocationTest`.


<a id="item-122"></a>

### Item 122 — ~~`JopCore` and `ConstGenerator` run the I/O allocator over different device sets~~ — CLOSED 2026-12-08: one allocation per build, which every core and Const.java take

**Boundary review B2 (item 110), 2026-08-31.** Two independent allocation runs
that must agree:

- `JopCore.scala:315-316` allocates from `config.effectiveDeviceDescriptors(ctx)`
  — **one core's** devices.
- `ConstGenerator.scala:41-44` allocates from
  `config.systems.flatMap(_.effectiveDevices).toMap` — the **superset across all
  systems**.

Identical only while every system carries the same device set. A dual-system
preset with different devices per system — the shape `wukongDualSystem` already
uses at `JopConfig.scala:1033-1042` — would give `Const.java` the superset map
while each system's RTL used its own. No `require` compares them.

Not currently reachable: cores 1+ get an empty device map
(`JopConfig.scala:102-107`) and have no auto devices, and the boot-device gap is
covered by the null-UART mux at `JopCore.scala:380-382`.

**SUSPECTED**, not observed. Filed because the divergence would be silent and
the preset shape that triggers it already exists.

**Closed 2026-12-08 — one I/O allocation per build, which every core places
its devices by and Const.java is written from.** Done together with
[item 121](#item-121).

- **`JopConfig.ioAddressMap`** is the build's one allocation, made by
  `IoAddressAllocator.addressMap` over every system's devices.
  - Each system's boot device keeps the fixed boot slot.
  - A name used for two device types is refused.
- **`JopConfig.builtCoreConfig` hands it to every core** as
  `JopCoreConfig.ioBases`. `JopCore` places its devices by
  `IoAddressAllocator.placement`. A core built alone, as the test harnesses
  build one, still allocates over its own devices.
- **ConstGenerator writes from the same map** instead of a second run.
- **The suspicion was right, and not only for different device sets.** On a
  two-system build with Ethernet on one system and an SD controller on the
  other, the second system's RTL put the SD controller at 0xD0 while
  Const.java said 0x80, by name and by allocation.
- **The allocation order is deterministic.** It was the device Map's, hash
  order past four entries, so two same-size devices could swap places
  between two runs. It is now size, then name. No fixed order reproduces
  every preset's old map: this one moves **only `xc7a100tDbFull`'s SD Native
  and VGA text controllers (0xC0 ↔ 0xB0)**, in its RTL and its Const.java
  together. A program built with the new Const.java on a bitstream built
  before this change has those two swapped, so that board needs both
  rebuilt.
- **Evidence:**
  - Const.java's device addresses are identical for every other preset (all
    41 diffed against HEAD).
  - Normalised Verilog is identical for `ep4cgx150Serial` and `wukongFull`.
    For `xc7a100tDbFull` it differs only in those two decodes.

**Left open:** a multi-system build shares one Const.java, so its `HAS_*`
flags say "some system has it". A system without the device reads its address
as `IO_ABSENT`-like dead space, safely. A per-system answer would need the
in-band probe item 121 describes.

Guard: `IoAllocationTest` ("every system's cores place their devices where
Const.java says", with a two-system build that has different devices).


<a id="item-123"></a>

### Item 123 — ~~the `frem` hole is wider than `frem`~~ — FIXED 2026-08-31; `l2f` and `f2l` registered

**Boundary review B5 (item 110), 2026-08-31.** `BytecodeConfig.all` holds 34
entries; `JopInstr.java` marks **49** opcodes `IMP_JAVA`. The 15-name gap is the
hole `frem` fell through, and two more names in it have `frem`'s exact shape:

| bytecode | JopInstr | registry | JVM.java |
|---|---|---|---|
| `l2f` 0x89 | `:257` IMP_JAVA | **absent** | `:503`, gated on `SUPPORT_FLOAT` |
| `f2l` 0x8C | `:260` IMP_JAVA | **absent** | `:527`, gated on `SUPPORT_FLOAT` |

Verified directly. Both are unregistered, so `needsJavaFloat` cannot see them,
and both lose their implementation if `SUPPORT_FLOAT` goes false — exactly how
`frem` failed.

**They are DEFUSED, not fixed, and the defusing is a side effect.** Registering
`frem` as `("frem", 0x72, "float", Java, JavaOnly)` made `needsJavaFloat` — "any
float-group entry resolves to Java" — **a tautology**, since a `JavaOnly` entry
cannot be retargeted by a wildcard or a group key. So `SUPPORT_FLOAT` can never
be false again, and `l2f`/`f2l` ride along. Nothing records that they depend on
this.

**Which makes my own test unfalsifiable.** `SoftFloatLibraryTest`'s fifth case
asserts `cores.exists(_.needsJavaFloat)` for `wukongFull` and `xc7a100tDbFull`.
That predicate is now always true, so the test **can no longer fail** — it
asserts the same thing as its first case. It was written on 2026-08-31 to guard
this exact property, and it is [item 111](#item-111)'s concern appearing in code
written to prevent it, one day later. If someone removes the redundancy by
making `needsJavaFloat` ignore `JavaOnly` entries, `l2f` and `f2l` go with it.

**Fixed 2026-08-31.** `l2f` and `f2l` are registered as `JavaOnly` in the float
group — neither appears in any compute-unit predicate, so like `frem` there is
no hardware to select. `needsJavaFloat` gained an explicit `d2f` clause.

**And the test written to guard this was itself unfalsifiable — three times.**
The first asserted `needsJavaFloat` for two presets; the second asserted it per
gated bytecode; the third asserted it for `d2f` alone. All three stayed green
against a deliberately reverted fix, because the `JavaOnly` entries pin the
predicate true. The version that works asserts the MECHANISM — that the float
group contains a `JavaOnly` entry — which fails the moment `frem` is demoted.
The `d2f` clause is consequently unreachable and is documented as
belt-and-braces rather than tested.

**SUSPECTED cross-wiring: `d2f`.** Registered in group `"double"`
(`JopCoreConfig.scala:250`) while its Java body reads `SUPPORT_FLOAT`
(`JVM.java:560`). Its sibling `f2d` is in `"double"` and reads `SUPPORT_DOUBLE`,
which is consistent. So `d2f` is counted by neither guard. Latent only because
`SUPPORT_FLOAT` is pinned.

**The gate set is wider than `JVM.java`.** `SUPPORT_FLOAT` also gates five
`java/lang/Math.java` methods — `atan:362`, `sin:453/470`, `cos:486/502` — which
throw a plain `RuntimeException` rather than `JVMHelp.noim()`. Had the flag gone
false on a preset using `Math.sin`, the signature would have differed from
frem's and been harder to recognise.

**The structural gap.** Three of the four representations are now cross-checked
pairwise — registry↔ROM by `JumpTableResolutionTest`, registry↔`JVM.java` for
the float group by `SoftFloatLibraryTest`. **`JopInstr.java` is checked against
nothing.** The registry is a hand-maintained subset of it. The assertion that
would have caught `frem` in August, and still catches `l2f`, `f2l` and `d2f`, is:
*every `IMP_JAVA` opcode whose `JVM.java` body reads a `Const.SUPPORT_*` flag
must be registered in a group that keeps that flag true.*

The one existing cross-check for the JopInstr side, `JopInstr.java:476-503`, is
commented out **and** logically dead: it tests `if (staticInfo == IMP_JAVA) { if
(!JopInstr.isInJava(i)) ... }`, and `isInJava` is defined as
`imp(opcode) == IMP_JAVA`, so the inner branch is unreachable.

<a id="item-124"></a>

### Item 124 — ~~on Altera the microcode comes from the `.mif`, and one call site decides which variant~~ — CLOSED 2026-12-08: the path is the boot mode's for every caller, and no search path can substitute another checkout's

**Boundary review B3 (item 110), 2026-08-31.**

**The `.dat` files are not in the bitstream on any Altera board.**
`Parts.scala:45,51-53` give every Altera family `memoryStyle = AlteraLpm`, and
`JopCoreConfig.scala:126,143` build `AlteraLpmRom/Ram` from `"$mifBasePath/rom.mif"`
while **discarding** `initBigInt`/`initData`. Evidence:
`build/ae115fbDdr2/rtl/JopDdr2Ae115fbTop.v:16929` reads
`.LPM_FILE ("../../../build/microcode/serial/rom.mif")`.

**Exactly one call site sets the variant** — `JopTopVerilog.scala:374-375`,
`MifPathOverride(config, … MicrocodePaths.dir(bootMode))`. That is the fix for
the `ep4cgx150BramGc` failure. `JopTopVerilog.generate` has three callers;
the other two (`AlteraUtilSweep.scala:125`, `UtilSweep.scala:100`) do not apply
it and survive on their bases' boot modes.

**The class default is wrong in two ways.**
`JopCoreConfig.scala:121` defaults `mifBasePath = "../../build/microcode/serial"`
— the wrong VARIANT for a Simulation-mode design, and the wrong DEPTH (two
levels, where a generated project sits at `build/<cfg>/quartus`, three).

**Two comments in the tree contradict each other about whether that matters.**
`QuartusProject.scala:158-160` says SEARCH_PATH lets Quartus find the mif by
name from wherever the project is; `JopConfig.scala:277-278` says SEARCH_PATH
does not rescue it because Quartus resolves the literal. If the first is right,
a wrong path resolves silently to the **serial** mif — the known failure, with
no `Error (127001)` to notice. **This is settled by one Quartus run, not by
reading**, and it is the highest-value thing in this item.

**The record omits the deciding fact.** `summary.txt` prints `ROM:`/`RAM:` as
the `.dat` paths, which on Altera nothing reads, and never prints
`mifBasePath`, which decides the outcome. A mif/dat divergence would be
invisible in the file that exists to catch this class.

**Coverage: none.** No `require`, no assertion, no test relates boot mode to
the artefacts it selects. The cheapest fix closing all of it: print
`mifBasePath` into the summary and `require` that the resolved mif directory
ends in `bootMode.dirName`.

**Closed 2026-12-08 — settled by one Quartus run, then made impossible to get
wrong.**

- **What Quartus does.** Measured with quartus_map 25.1 on a minimal
  `lpm_rom` project using the repo's `arom.vhd`. The projects sit three levels
  down, and the serial and simulation `.mif` files differ. Quartus resolves
  the `LPM_FILE` literal against the project directory, then against EACH
  SEARCH_PATH directory, as a relative path and never by basename.
  - A literal that resolves from nowhere is `Error (127001)`, even with
    `rom.mif` in a SEARCH_PATH directory.
  - The old class default, `../../build/microcode/serial`, is
    `Error (127001)` in the repo's layout. **It never silently became the
    serial `.mif`.**
  - **But from a checkout nested three levels inside another**
    (`.claude/worktrees/<name>`), the repo-root SEARCH_PATH turned a correct
    `../../../build/microcode/simulation/rom.mif` into the OUTER checkout's
    file when this one had none: exit 0, no warning. Without the SEARCH_PATH
    it is `Error (127001)`.
  - Both comments were wrong: QuartusProject's "find them by name" and
    `MifPathOverride`'s "Quartus resolves the literal".
- **The path is the boot mode's, made in one place.**
  - `AlteraLpm(mifBasePath)` has no default.
  - `MemoryStyle.of(family, bootMode)` makes the path
    (`MicrocodePaths.mifDirFromQuartus`).
  - `JopConfig.resolvedSystems` re-derives it for every LPM core, including
    one copied from a resolved system with a new boot mode (the idiom
    `JopConfigJvmTestsSim` uses).
  - `MifPathOverride` is gone. `generate` checks each path against the real
    `quartusDir` and calls `bootModeOf` for every caller.
- **The summary records it:** `Microcode:   <variant>
  (build/microcode/<variant>)` for every system, and on LPM the `MIF:` line,
  both from `configSummary`.
- **No SEARCH_PATH in generated projects.** It existed only for the `.mif`
  (e5c434d8). The real ep4cgx150BramGc project maps without it and loads this
  checkout's `build/microcode/simulation/{rom,ram}.mif`.
- **`ep4cgx150Bram`** declared `memoryStyle = Generic` but has been built LPM
  since 2026-08-24, because the override replaced the style. That line is
  removed, so the preset says what is built.
- **Verilog is byte-identical** for ep4cgx150Serial, ep4cgx150Bram,
  ep4cgx150BramGc, ae115fbDdr2, max1000Sdram, `ep4cgx150Smp 2`, wukongSdram
  and colorlightI5Sdram.
- **Not done:**
  - `AlteraUtilSweep` cannot run on HEAD: its `no_icu` entry asks for
    `idiv: mc`, which validation refuses.
  - The unused `arom_sim.vhd`/`aram_sim.vhd` still name a two-level path.

Guard: `MicrocodeVariantTest` (`jop.config`, in CI's unit job), 7 tests:

- every LPM preset's path resolves from its project to its boot mode's
  variant;
- a re-moded resolved system and a hand-set path both build the boot mode's
  microcode;
- the summary lines are present;
- no generated project has a SEARCH_PATH;
- `generate`, called as the sweeps call it, writes the flash `LPM_FILE`.

Six were red on c921ed68. The seventh checks that the presets are not
vacuous.


<a id="item-125"></a>

### Item 125 — ~~`run_bench` hardcodes the baud per board and can address the wrong board~~ — CLOSED 2026-12-08: it takes a preset and derives everything from the build

**Boundary review B4 (item 110), 2026-08-31.** `fpga/scripts/run_bench:41-44`
is the twelfth Makefile constant that never got migrated, with three defects in
four lines:

```
ae115fb)   UART=/dev/ttyUSB0; BAUD=2000000; KIND=quartus ;;
ep4cgx150) UART=/dev/ttyUSB1; BAUD=2000000; KIND=quartus ;;
wukong)    UART=$(... awk '/1a86:7523/{print $1; exit}') BAUD=2000000
```

1. **Baud is hardcoded per BOARD, but baud is per PRESET.** `wukongFull` is
   1 Mbaud and `wukongDdr3` is 2 Mbaud on the same board, so
   `run_bench wukong <wukongFull.bit>` prints garbage.
2. `/dev/ttyUSB0` and `ttyUSB1` are **port paths**, which this project's own
   tooling exists to avoid — they move on every replug.
3. The wukong branch matches VID:PID `1a86:7523`, which `usb_serial_map:11-17`
   records as shared by the Wukong **and** the A-E115FB with no serial number.
   `exit` takes whichever enumerated first, so `run_bench wukong` can drive the
   A-E115FB's console.

`run_bench` takes a bitstream path rather than a config, so as written it
cannot reach the summary. Fixing it means taking a preset or a `CFG_DIR`.

**Closed 2026-12-08 — `run_bench` takes a BUILD, not a board name and a
bitstream.** Reproduced first, with every hardware tool stubbed. The old
script programmed the Wukong with a `wukongFull` (1 Mbaud) bitstream, then
downloaded to `ttyUSB0` at 2000000. `ttyUSB0` was the A-E115FB's CH340, listed
first.

- **The new form** is `run_bench [--dry-run] [--system S] [--instance N]
  <preset> [args] <app.jop> [seconds]` (Python). It takes:
  - the unit from `HwVerifyDescriptorMain`, as `hw_verify` and `unit.mk` do;
  - the bitstream from `build/<config>`, refused if older than the RTL;
  - the rate from `fpga/scripts/summary_baud`, the same reader as
    `console.mk` ([item 126](#item-126));
  - the port from `usb_serial_map --by-id`, using the unit's console alias.
- **Before a board is touched:**
  - the IDCODE check runs before programming;
  - programming goes through `hw_verify.program`, which picks the probe by
    serial;
  - `--system` takes one system's console and rate;
  - `--dry-run` resolves everything and touches nothing.
- **`hw_verify.descriptor`** kept only `[A-Z_]+` keys, so it silently
  dropped every per-system key (`CONSOLE_ALIAS_sdr`, `BAUD_ddr3`). Nothing
  had read them until now.
- **Not run on hardware.** It now programs as `hw_verify` does: Quartus 25.1
  and `sudo openFPGALoader`.

Guard: `.github/scripts/check-run-bench.sh`, in `make check-build`.

- It runs `run_bench` in a scratch tree. `usb_serial_map`, `jtag_probe_map`,
  `download.py`, `sbt`, `sudo`, `openFPGALoader` and `quartus_pgm` are
  logging stubs. The summaries and descriptors are real, from 2026-12-08.
- It checks:
  - no port path, VID:PID or rate in `run_bench`'s code;
  - the dry-run plan for wukongFull (1000000), wukongDdr3 (2000000),
    ae115fbDdr2, and the dual build's first system and `--system sdr` (a
    split-rate summary: 1000000 on wukong-pico-0);
  - the actual sequence: IDCODE check, then program, then download;
  - refusals before any board is touched.
- Red 13/13 on the old script. Also red with the descriptor's BAUD used in
  place of the summary's, and with the IDCODE check skipped.


<a id="item-126"></a>

### Item 126 — ~~the baud derivation is never exercised by its own guard~~ — CLOSED 2026-12-08: the derivation is one script, held to every preset and every board's flow

**Boundary review B4 (item 110), 2026-08-31.** Two gaps in guards added the
same day.

**The derivation has no regression test.** `check-console-baud.sh` passes
`BAUD=` and `BAUD=115200` explicitly, so
`grep -h 'UART baud' … | head -1 | awk '{print $NF}'` (`console.mk:34`) **never
runs against a real summary**. Rename the label, add a field, or change the
per-system prefix at `JopTopVerilog.scala:205` and BAUD silently returns empty
or the wrong token while the guard stays green. The `$NF`-vs-`$3` bug that
`console.mk:24-28` memorialises — a multi-system summary shifted the column and
yielded the literal string `"baud:"` — is itself untested.

**FIXED 2026-08-31: `require-port` now exists**, on `download`, `redownload`,
`reset` and `monitor`, refusing with the alias name and a pointer at
`usb_serial_map --reset`. What remains open is the first half below.

~~**There is no `require-port` beside `require-baud`.**~~ `console.mk:22` is a
`$(shell …)` that yields empty when the board is unplugged, unguarded. With
`SERIAL_PORT` empty, `console.mk:97` becomes `download.py -R  1000000`, and
`download.py:275-306` binds `pos[1]="1000000"` as the **port**. It fails loudly
— "could not open port 1000000" — but names the baud as the port, which is the
same shape the baud guard was written to remove.

**A third, smaller one:** `download.py:298` defaults to 2000000 and
`monitor.py:14` to 1000000 for the same fact. Unreachable through `console.mk`
now that both are guarded; reachable through `run_bench` ([item 125](#item-125))
and by hand.

**Closed 2026-12-08 — the derivation is one script, and both halves of it are
tested.**

- **`fpga/scripts/summary_baud <cfg dir> [system]`** replaces
  `console.mk`'s inline grep/head/awk, and `run_bench`
  ([item 125](#item-125)) calls it too.
  - It takes the first word after `UART baud:`, so neither the per-system
    prefix nor an added field shifts it.
  - It selects the `[SYSTEM]` line. `head -1` gave the first system's rate
    whatever SYSTEM said; that was right only because both halves of every
    dual build run at 2 Mbaud.
  - It refuses a missing summary, a missing line, an unknown system or a
    non-number.
- **`require-baud`** prints the reason.
- **`download.py` and `monitor.py`** require a port and a rate, and refuse
  before opening anything. `monitor.py`'s `/dev/ttyUSB0` default and
  `download.py`'s port guessing are gone.
- **Left open:**
  - `fpga/scripts/download_sizetest.py` still defaults to `/dev/ttyUSB0` at
    115200; it is a diagnostic.
  - `colorlight-i5` keeps its own `BAUD := 1000000` (item 70).

Guard: `ConsoleBaudDerivationTest` and `.github/scripts/check-console-baud.sh`.

- **`ConsoleBaudDerivationTest`** (`jop.config`, unit suite) puts every
  preset's real `configSummary` through make's own BAUD: 48 presets including
  the three dual ones, 54 derivations. Each must equal the config's stated
  rate per system. A split-rate dual must select per system and refuse an
  unknown system.
  - Red on HEAD: SYSTEM=sdr gave 2000000, want 1000000.
  - Red under a fixed-third-column lookup, and under the summary label
    renamed to `UART rate`.
- **`check-console-baud.sh`** runs every board's flow against real summaries
  generated 2026-12-08: single, dual, split-rate dual, and none. It also
  checks that the scripts refuse without a rate.
  - Red on HEAD on all 13 boards: SYSTEM=sdr gave 2000000, and an unknown
    system gave 2000000.
  - The three script calls went on to open `/dev/null`.


<a id="item-127"></a>

### ~~Item 127~~ — the boundary review — **COMPLETE 2026-09-02: nine boundaries, nine with findings**

> **CORRECTED 2026-09-10 (audit of closed items).** The *"Named and not
> reviewed"* list survives verbatim under a heading that says COMPLETE. All four
> have since been reviewed and have items: class-struct layout →
> [item 138](#item-138); GC ↔ card-table → [131](#item-131)/[132](#item-132);
> JOPizer ↔ runtime → [136](#item-136)/[137](#item-137); stack cache ↔
> microcode → [133](#item-133). A reader working the backlog would re-run four
> reviews already done.

**Filed 2026-08-31** so the scoping survives the session. [Item 110](#item-110)
reviewed five boundaries and every one produced findings — items 119 to 126.
The approach works and is not exhausted.

**Reviewed:** the object handle layout; the I/O address space; boot mode ->
microcode variant; elaboration -> host tooling; bytecode implementation across
JopInstr / BytecodeConfig / jvm.asm / JVM.java.

**COMPLETE 2026-09-02.** All four ran. **Nine boundaries, nine with findings** —
the method has still not produced a clean one.

The last two returned the most serious defect of the whole series:
[item 136](#item-136), where a String literal has no valid `OFF_TYPE`, so
`instanceof String` is false, `String[]` stores throw, and
`heapString.equals(literal)` is silently wrong. It was reproduced with a
control, confirmed against the shipped image, and traced to a fix from
2026-08-06 that was validated with "ArrayCastTest 15/15 and DoAll 66/66" —
both true, both uninformative, because JOPizer interns literals and every
`String.equals` in the suite is literal-vs-literal and short-circuits on
`this == anObject`. Also [item 137](#item-137) and [item 138](#item-138).

B6 additionally found [item 135](#item-135) — the shell's `grep` silently
returns nothing for a common invocation — which is a hazard aimed squarely at
this method's central rule.

**PROGRESS 2026-09-01.** Two of the four ran and both produced verified
findings — **GC ↔ card-table hardware** returned [items 131](#item-131)
and [132](#item-132), and **stack cache ↔ microcode** returned
[item 133](#item-133), plus the shared root [item 130](#item-130). The other
two — **class-struct layout** and **JOPizer ↔ runtime** — were killed by an API
session limit partway through and returned nothing; they are still open and the
prompts are reusable as written.

Seven boundaries, seven with findings. The method has still not produced a clean
one.

**Named and not reviewed:**

- **The class-struct layout.** `java/tools/.../ClassStructConstants.java:37` vs
  `ConstGenerator.scala:102` — two definitions of `CLASS_HEADR`, and it is
  COUPLED to the handle layout, since `JVMHelp.java:671,677` and
  `JVM.java:816,857` compute `rdMem(ref + OFF_MTAB_ALEN) - CLASS_HEADR`. The B1
  review found it while looking at something else and did not follow it.
- **GC software <-> the card-table and zero-fill hardware.** `GC.java` reads
  `IO_CARD_SHIFT` at run time to decide `genActive`; that is the only in-band
  device probe in the tree, and the rest of the GC's hardware assumptions are
  not checked at all.
- **JOPizer's link-time layout <-> the runtime's expectations** — the static
  field area, the constant pool, `Startup`'s `<clinit>` interpreter.
- **The stack cache <-> the microcode's spill/fill sequences**, which item 14
  touches from the hardware side only.

**How to run it:** one agent per boundary, each given the crossing already found
so it does not re-derive, and each told the traps — an absence in one file is
not an absence; read whole definitions, because a grep bounded by the next
keyword runs past an inheriting preset; verify rather than assert. That prompt
shape produced findings on five boundaries out of five.

**What it cost and returned:** five agents, roughly 100k tokens each, one
session. Returned a second and third `frem` (`l2f`, `f2l`), a generated file
whose dependencies omitted every input that decides its content, a bounds check
with no test, a benchmark script that can drive the wrong board, and a defect in
a guard written the previous day.

<a id="item-128"></a>

### ~~Item 128~~ — an array-cache hit skipped the bounds check, so out-of-range READS returned adjacent memory — **FIXED 2026-09-01**

> **CORRECTED 2026-09-10 (audit of closed items).** *"One assertion is still
> disabled — `nulla.length`"* is no longer true: [item 129](#item-129) re-enabled
> it on 2026-09-04 and `jvm/Array.java` now runs it under `ok &= caught`.
>
> Still true and unguarded: `ep4cgx150DbFull` is the only preset setting
> `burstLen = 4`, so the burst fill path has no coverage.

**Found 2026-08-31** by re-enabling the tests [item 119](#item-119) reported as
disabled. Hardware-confirmed on `wukongFull` (Wukong DDR3):

```
MISS: arraylength-NPE     nulla.length does not throw
MISS: iaload-upper        ia[3] on a 3-element array does not throw
      iastore-lower       throws correctly
      iastore-upper       throws correctly
```

**The bounds check is asymmetric: stores are checked, loads are not.**

**Mechanism, established from the source rather than inferred.**
`BmbMemoryController.scala:682-694` — on an `iaload` that HITS in the array
cache the controller stays in `IDLE`, sets `readArrayCache := True`, and the
output MUX at `:483` returns `arrayCache.io.dout` directly. It never enters
`HANDLE_READ`, so it never reaches `HANDLE_BOUND_READ`, so it never reads
`handle[1]`. `ArrayCache.scala` has no notion of array length at all — its only
mention of "length" is a comment about tag slicing.

`iastore` has no such path: `:761` always sets `handleIsArray` and enters
`IAST_WAIT`, so the check always runs. That is exactly the split observed.

**Consequence.** `int x = ia[n]` with `n` past the end returns whatever is in
the cached line, silently. Reads are less destructive than writes, but this is
the "permissive direction" [item 119](#item-119) predicted: `DoAll` reports
66/66 while every out-of-bounds read is an adjacent-memory access. The array
cache is present on `wukongFull` (470 `arrayCache` references in its RTL) and
is on by default.

**Diagnosis completed 2026-08-31.** A MISS is fine: `:687-694` enters
`HANDLE_READ` and checks. `useAcache = false` is fine: `:696-702` always enters
`HANDLE_READ`. Only the HIT path is defective, and it has a second half.

**The fill reads past the end of the array.** `:1092-1096` computes
`alignedIndex = (handleIndex >> fieldBits) << fieldBits` and fills a whole line
from there, bounded by the LINE, never by the length. For a 3-element array with
a 4-word line, an in-bounds `ia[0]` fills indices 0,1,2 **and 3** — so the fill
itself performs the out-of-bounds read, and caches it. The full sequence:

```
ia[0]  miss -> bound check passes (0 < 3) -> fill reads 0,1,2,3, caching 3
ia[3]  HIT  -> returns the cached word, no check, no exception
```

**Why the cheap fix is not available.** Clamping the fill to the length and
marking the trailing words invalid would fix both halves at source — but
`ArrayCache.scala:16-17` states a **single valid bit per line**, set on the
first `wrIal` and covering the whole line, explicitly unlike `ObjectCache`,
which has per-field valid bits. Partial fills would need per-element validity.

**FIXED 2026-09-01 (`4b25831`).** `ArrayCache` now carries, per line, a count of
how many of its `fieldCnt` elements are inside the array. The controller
computes it in `HANDLE_CALC` from the `handle[1]` read it has just done in
`HANDLE_BOUND_WAIT` — `min(fieldCnt, length - alignedBase)` — and `hit` requires
`idxLower < elems`. An out-of-bounds element reads as a MISS, which routes the
access to `HANDLE_BOUND_READ` and raises `EXC_AB`.

**A COUNT, not the length.** `fieldBits+1` bits per line rather than
`maxIndexBits`, and a 3-bit compare rather than 24 on the *combinational* hit
path — `io.hit` feeds the controller's state decision in the same cycle. A full
line carries `fieldCnt` and behaves exactly as before; only a line straddling
the end of an array is affected. The fill still over-reads adjacent heap; what
changed is that the over-read word can no longer be returned. Clamping the fill
at source still needs per-element valid bits, which this cache deliberately does
not have — that half is unchanged and remains acceptable, because the read is
within the heap and the word is now unreachable.

**Red before green, and shown to be red.** Three pieces, each of which fails
against the unfixed RTL:

| vehicle | before | after |
|---|---|---|
| `ArrayCacheBoundsTest` (new) — controller-level sim | ia[3] returns the planted `0xDEADDEAD`, `abFire` never asserts | `EXC_AB` raised |
| `ArrayCacheFormal` — new 11th property | assertion fails | proved |
| `jvm/Array.java` iaload-upper, live again | `MISS: iaload-upper` | `Array ok`, `DoAll` 67/67 |

Confirmed by reverting **only** the `inBounds` term and re-running: the new
formal property and both new sim assertions fail; the other nine properties and
every control pass. That is the check [item 111](#item-111) says nothing
performs — done by hand here, not by a tool.

**The control case is half the test.** `an out-of-bounds iaload that MISSES
faults` runs the same read on a COLD cache, where the miss path has always been
correct, and must pass both before and after. Without it, "no exception fired"
and "this harness cannot see an exception fire" are the same output, and a
bounds test that cannot observe a bounds fault passes against any RTL
whatsoever. The `abFire` watcher samples at every clock edge for the same
reason: on a cache hit the controller never goes busy, so a busy-gated poll
would inspect nothing.

**One formal property needed its environment extended, not its statement.** The
bounds term adds a third way to miss — the region is cached but the index is
past the end — and left unmodelled the solver satisfies `tag+index uniqueness`'s
protocol FSM by filling a SECOND line for a `(handle, tagIdx)` already present.
The controller cannot do that: a bounds miss implies an out-of-bounds access,
which raises `EXC_AB` and never reaches `AC_FILL_CMD`. Assumed explicitly, with
that reasoning recorded at the assumption. An environment gap reads exactly like
a defect until it is named.

**Verification.** `sbt test` 666/666 across 66 suites; `ArrayCacheFormal` 11/11;
`JopJvmTestsBramSim` 67/67 with `Array ok` and no `MISS: iaload-upper`.

**Hardware-validated on THREE boards, 2026-09-01.** `wukongFull` first, because
it is the board and preset the defect was confirmed on and the only place a fix
for it can be closed; then the EP4CGX150 and the Colorlight i5. Three vendors,
three toolchains (Vivado / Quartus / yosys+nextpnr) and three memory systems, so
these are not the same measurement three times — which is the point, given how
[often a validated record decays](#item-100) when one board stands in for all.

| board | preset | memory | timing (binding report) | DoAll |
|---|---|---|---|---|
| Wukong XC7A100T | `wukongFull` | DDR3, 1 Mbaud | MET, **WNS +0.235 ns** | **67/67**, `Array ok` |
| QMTECH EP4CGX150 | `ep4cgx150Serial` | SDR, 2 Mbaud | MET, setup **+0.738 ns**, hold +0.317 ns (Slow 1200mV 100C) | **67/67**, `Array ok` |
| Colorlight i5 (ECP5) | `colorlightI5Sdram` | SDRAM 8 MB, 1 Mbaud | PASS, **45.77 MHz** at 40 MHz | **67/67**, `Array ok` |

The i5 figure is the **post-route** one. nextpnr prints the post-place estimate
first — `32.28 MHz (FAIL at 40.00 MHz)` — and reading that line instead has
already invented one board failure in this project. 13,562 of 24,288
TRELLIS_COMB (55 %), so the added term did not move the i5 off its
[EBR-bound](#item-21) shape either.

The `MISS: iaload-upper` line is gone on both. `MISS: arraylength-NPE` still
prints on both, which is [item 129](#item-129) and is the point of having split
it — the two symptoms were filed as one item and only one of them moved.

**It costs slack, and the number is worth keeping.** `wukongFull` closed at
**WNS +0.235 ns**, against **+0.349 ns** for the same preset on 2026-08-31.
`io.hit` is combinational and feeds the controller's state decision in the same
cycle, so the added term is on that path; ~0.11 ns is what a 3-bit compare
across 16 lines costs there. This is the argument for the count rather than the
length made concrete — a 24-bit compare in the same place would have cost more,
and `xc7a100tDbSerial` sits at [+0.001 ns](#item-8) where it would have mattered.

**One path is untested on hardware.** `AC_FILL_CMD`/`AC_FILL_WAIT` branch on
`burstLen > 0`, and **`ep4cgx150DbFull` is the only preset that sets it**
(`burstLen = 4`). Every board validated here takes the non-burst branch. The
burst branch is correct by construction — `acFillElems` is a register the CACHE
consumes on each `wrIal`, not something the fill loop reads, and both branches
issue the same `fieldCnt` writes — but that is an argument, not a measurement,
and `ep4cgx150DbFull` is unbuildable anyway ([item 67](#item-67)).

**Test status.** `jvm/Array.java` was disabled twice over — four assertions
commented out INSIDE a class that was itself commented out of `DoAll.java:42`.
The class is back in the suite, and the `iaload-upper` assertion is live again.
One assertion is still disabled — `nulla.length` — and it is a DIFFERENT defect
with a different cause, now [item 129](#item-129) rather than a loose end of
this one. Its reporter had to be given its own `caught = false`: with the
assertion commented out it was reading the *previous* assertion's result, which
passes, and so stayed silent about an open defect. A disabled assertion that
reports nothing is how this pair stayed invisible in the first place.
<a id="item-129"></a>

### Item 129 — ~~`arraylength` has no null check, so `null.length` reads address 1~~ — FIXED

**Split out of [item 128](#item-128) on 2026-09-01**, where it was filed as a
second symptom of one defect. It is not: the array cache had nothing to do with
it, and fixing the cache did not fix this.

Hardware-confirmed on `wukongFull`, and still reproducing in
`JopJvmTestsBramSim` after the item 128 fix:

```
Array  MISS: arraylength-NPE     nulla.length does not throw
```

**Mechanism.** `asm/src/jvm.asm:1990`:

```
arraylength:
            ldi 1
            add             // arrayref+1 (in handle)
            stmraf          // read ext. mem
```

`stmraf` is `memIn.rdf` — the PLAIN field-read path. It goes nowhere near
`HANDLE_READ`, so `BmbMemoryController`'s null check (`addrReg === 0` →
`EXC_NP`) never runs. On a null reference the microcode computes `0 + 1` and
reads **word address 1**, returning whatever is there as the array's length.

**Why this is worse than it looks.** The value returned is then used as a bound.
`for (int i = 0; i < a.length; i++)` over a null `a` does not throw — it runs
for however many iterations word 1 happens to encode, and every one of those
iterations does an `iaload` on handle 0, which *does* fault. So the observable
failure is an NPE at an unrelated place, several statements later, or a very
long loop first.

**Resolved — see the FIXED note below.** The options considered were a null test in the microcode
before the `add`, but `arraylength` is on the hot path of every array loop and
the JOP idiom for a cheap null test here has not been checked. The alternative —
route `arraylength` through the handle path so the hardware check applies — costs
a state-machine trip on an operation that is currently three instructions.
**Measure before choosing**: the same reasoning that made the item 128 fix a
3-bit compare rather than a 24-bit one applies here.

**Test in place (was failing, now passes).** `jvm/Array.java`'s `nulla.length` assertion is
commented out with a comment naming this item, and its reporter prints
`MISS: arraylength-NPE` on every run of `DoAll` so the gap is visible rather
than silent.


> **FIXED 2026-09-05.** One condition in `BmbMemoryController`, no microcode
> change:
>
> ```scala
> val rdfNullRef = io.memIn.rdf && aoutAddr === 1
> ```
>
> **Why `== 1` and not `== 0`:** the microcode has already added the handle
> offset, so a null reference arrives as address 1. That is exact, not
> approximate — `arrayref+1 == 1` iff `arrayref == 0`, and a live handle can
> never sit at word address 0 because that is what null IS. It holds because
> **The "one producer" justification was WRONG, and is corrected in the code.**
> It came from grepping `asm/src/jvm.asm` alone, which `#include`s
> `jvm_call.inc` and `jvm_long.inc`; `stmraf` has TWELVE producers. The fix is
> still correct, for a wider reason: no `stmraf` may present word address 1
> except a null `arraylength`. `laload`/`lastore` have the identical
> `ldi 1 / add / stmraf` shape and would present 1 on a null array, but sit
> behind a `bz` whose delay slots are exactly those two instructions; the invoke
> paths sit behind `bnz` pointer checks; the rest read heap addresses that
> cannot be 1. That makes eleven microcode null checks load-bearing for this
> hardware check — deleting one as "redundant now the hardware checks nulls"
> would silently lose the NPE.
>
> **The cheaper fix does not work, and this is why.** `rdf` has one producer, so
> the `+1` can move into hardware and the microcode drop `ldi 1; add` — correct
> AND two cycles shorter on the hot path of every array loop. The machine then
> did not boot at all: empty UART after 60 M cycles. `rdf` is REGISTERED in
> `DecodeStage`, so it arrives a cycle after `STMRAF` decodes; with `ldi 1; add`
> ahead of it `io.aout` has settled, but with `stmraf` as the bytecode's first
> instruction it is no longer the arrayref. Isolated by three controlled runs
> (RTL+microcode → dead; microcode only → boots then throws; null check only →
> full boot). Recorded so it is not retried.
>
> **It costs frequency on the ECP5, measured against a control build.** The i5
> fell 53.93 → 46.18 MHz; hoisting the comparator out of the IDLE priority chain
> so synthesis evaluates it beside `aoutIsIo` recovered it to **48.29 MHz**. A
> control build at HEAD without the fix reproduced 53.93 exactly, so this is the
> change and not nextpnr variance — worth stating, because the same 7 MHz swing
> would have been dismissed as noise without the control.
>
> | board | before | after |
> |---|---|---|
> | EP4CGX150 | 85.65 MHz, 11,269 LE | **86.83 MHz**, 11,333 LE |
> | Wukong | WNS +0.315 ns | **WNS +0.407 ns** |
> | Colorlight i5 | 53.93 MHz | **48.29 MHz** (PASS at 40) |
>
> Accepted rather than made conditional: the i5 is the only board affected and
> keeps 8.29 MHz of margin, while the alternative — a microcode null test —
> costs ~6 cycles on EVERY array loop on EVERY board, and making the check
> per-config would give up the guarantee that `null.length` throws everywhere.
>
> **Validated:** `sbt test` 666/666; `JopJvmTestsBramSim`,
> `JopJvmTestsMcFallbackSim` and `JopDcuCacheSim` all 0 MISS; DoAll **68/68 on
> EP4CGX150, Wukong and Colorlight i5**, with `Array ok` and the
> `MISS: arraylength-NPE` line gone from every run. `jvm/Array.java`'s assertion
> is re-enabled and was proved red against the unfixed RTL first.


<a id="item-130"></a>

### Item 130 — ~~`JopTop` silently overrides four `memConfig` fields the preset declares~~ — CLOSED 2026-12-03: what a preset declares is what is built, and the summary says what is built

**Found 2026-09-01**, as the shared root of two separate boundary-review
findings and of a wrong conclusion I reached earlier the same day.

`JopTop.scala:494` and `:504-515` (and again at `:761-771` for the dual-cluster
path) rewrite the per-core config after the preset has been resolved:

```scala
val burstLen = if (sys.cpuCnt > 1 && isSdr) 4 else 0
...
  burstLen = burstLen,
  stackRegionWordsPerCore = 8192,          // or: if (board.useStackCache) 8192 else 0
  useStackCache = (isDdr3 && sys.cpuCnt == 1) || (isSdr && board.useStackCache)
```

**So the preset is not what gets built.** `ep4cgx150DbFull` declares
`burstLen = 4` and `stackRegionWordsPerCore = 1024`; both are discarded. Every
preset's own `useStackCache` is discarded unconditionally.

**Verified against ELABORATED RTL, not by reading** — the BMB length port width
is `burstLengthWidth`, so it reports `burstLen` directly:

| build | `io_bmb_cmd_payload_fragment_length` | effective `burstLen` |
|---|---|---|
| `ep4cgx150Serial` | `[1:0]` | 0 |
| `wukongFull` | `[1:0]` | 0 |
| `colorlightI5Sdram` | `[1:0]` | 0 |
| `ep4cgx150Smp-8-50` | `[3:0]` | **4** |
| `ep4cgx150Smp-12-36` | `[3:0]` | **4** |

**This corrected a wrong conclusion of mine.** I had grepped `JopConfig.scala`,
found `burstLen` set on exactly one preset, and stated that the burst path was
dead on every buildable board. It is not: it is live on every SDR SMP build,
including the hardware-validated 8- and 12-core EP4CGX150s. Concluding from an
absence in one file is the exact trap the boundary-review prompts warn about,
and I walked into it while running them.

**It also breaks a harness that was fixed for precisely this.**
`JopSmpSdramSim.scala:47-58` carries a long comment explaining that the harness
used to hardcode `burstLen = 4` while "the board runs burstLen = 0", and was
corrected to derive from the preset — "TAKEN FROM THE BOARD PRESET, not
hand-rolled … cannot drift again". But `JopConfig.ep4cgx150Smp(n).system
.coreConfig` yields `burstLen = 0`, and the board builds `4`. The fix moved the
divergence rather than removing it, and the comment now asserts the opposite of
what the RTL does. **`ep4cgx150Smp` has `board.useStackCache = false`**
(`Board.scala:718` is `WukongXC7A100T`, the only board that sets it), so the
harness matches the board on that field — by luck, not by derivation.

**Consequence.** Anything reading the preset — a simulation harness, the build
summary, a test, a person — describes a different machine than the one on the
bench. `JopTopVerilog.scala:221` prints "Stack cache: on" from
`sys.coreConfig.useStackCache`, i.e. the PRESET, so the builds that actually
have it say nothing.

**Fix shape:** the override belongs in config resolution, where the preset can
see and record it, not in the top level after the fact. Until then, every one of
these four fields is a place where the preset lies.

**2026-11-05.** The block has lived in `JopConfig.builtCoreConfig` since
`04a32f5`, and the move drifted on its own: the BRAM branch was unreachable, so
every BRAM system was built by the SDR branch -- the preset's size whatever
BRAM `JopTop` was given, and on the Wukong a spill region for a stack cache it
does not have. [Item 176](#item-176) has it; `BramBuildTest` now holds every
BRAM preset to the BRAM branch.

**Closed 2026-12-03.** What was left after the move to `builtCoreConfig`:

- **A preset still declared values the build discarded.** `PresetIsBuiltTest`
  checks every preset's every system: a field it leaves at its default is the
  build's to derive, one it sets must be what is built. Red on four presets,
  all from one declaration: `ep4cgx150DbFull` (and `DbV5Eth`, `DbV5Mii`,
  `DbVgaDma`, built from it) set `burstLen = 4` and
  `stackRegionWordsPerCore = 1024`, carried over from `JopDbFpgaTopVerilog`,
  and one SDR core on a board with no stack cache is built with 0 and 0.
  The declaration is gone. RTL for `ep4cgx150DbFull` and `ep4cgx150DbV5Eth`,
  generated before and after, is identical but for the summary's timestamp.
  No preset sets `addressWidth`, `mainMemSize` or `useStackCache` against
  the build.
- **The summary said "Stack cache: on" from the preset.** It now asks
  `builtCoreConfig`. Red on 22 builds that have the stack cache and said
  nothing -- every Wukong, XC7A100T and Alchitry Au build and the i9+'s two
  Ethernet builds; green after.
- **`JopSmpSdramSim`'s comment** that this record called wrong now describes
  the as-built config, which it reads.
- `jop.config.*`: 229 of 229.

**Guard: `PresetIsBuiltTest`** (both checks), in `jop.config`, which CI runs.

<a id="item-131"></a>

### ~~Item 131~~ — the card-table clear-all dropped every concurrent mark — **FIXED and hardware-validated 2026-09-02**

> **CORRECTED 2026-09-10 (audit of closed items).** *"`CardTableTest` is in
> neither `.github/workflows/` nor the `Makefile`"* is contradicted two lines
> earlier in its own paragraph and by `ci.yml`, which runs it. It is in CI.
>
> ~~Still open: *"DDR2 (A-E115FB) is BUILT AND UNTESTED"*~~ — **CLOSED
> 2026-10-12**, the board back on the Terasic ([item 148](#item-148)). `ae115fbDdr2`
> at HEAD, timing met: DoAll 68/68 (on `ae115fbDdr2Eth`), `CardMarkTest` CARD OK,
> and a 30-minute `GcStressTest` soak of **3,370,278 rounds** with no fault --
> thousands of minor collections, each clearing this board's 64 KB card table,
> the worst case for the fix. Free memory fell as item 64's staircase does on
> every board (0.400 B/round). `GcPauseTest` and `GcMajorPauseTest` pass too
> (corrupt 0).

**Found 2026-09-01** by boundary review B7. **Verified in full**, both halves.

`CardTable.scala:107-112` — one write port, sweep wins:

```scala
val wrEn   = s1valid || io.clrEn || clrAllActive
val wrIdx  = Mux(clrAllActive, clrAllCnt, Mux(io.clrEn, io.clrIdx, s1widx))
val wrData = Mux(clrAllActive || io.clrEn, B(0, 32 bits), newWord)
mem.write(wrIdx, wrData, enable = wrEn)
```

A mark reaching stage 2 while `clrAllActive` has **both its index and its data
replaced** by the sweep's. No stall, no retry, no backpressure — the mark is
lost. `io.clrBusy := clrAllActive` exists at `:84` and **is read by nothing**
(`grep -rn clrBusy spinalhdl/src` matches only its own definition). Someone
built the signal to gate on and never wired it; that is the whole defect in one
line.

The sweep runs `cardWords32` cycles: **4096** on `ep4cgx150Serial`,
`xc7a100tDbSerial` and `wukongDdr3` (16 KB budget over 8 MB), **16384** on
`ae115fbDdr2` (64 KB over 1 GB — 218 µs at 75 MHz), 2048 on `wukongSdram` and
`colorlightI5Sdram`.

Against that, `GC.java:2230-2239`:

```java
if (cardClearEnabled) Native.wr(-1, Const.IO_CARD_CLEAR);   // starts a 4096-cycle sweep
nurseryAllocPtr = nurseryTop;  youngObjects = 0;
Native.invalidate();
...
Native.wr(0, Const.IO_GC_HALT);                             // resume the other cores
```

`Native.wr` to an I/O register never leaves `State.IDLE`, so `notBusy` stays
true and nothing waits. Eight statements — a couple of hundred cycles at most —
then the world restarts with ~3,900 cycles of sweep still to run.

**Why it is a correctness bug and not a slowdown.** `GC.java:2228` states the
safe direction: "Leaving cards dirty is always SAFE, only slower." A dropped
mark leaves the card **clean**, which is the unsafe direction. A tenure→nursery
store in that window is invisible to the next minor GC, and the canonical
generational pattern lands squarely in it: `allocGen` calls `minorGc()`, returns
the object, and the mutator's next act is usually the `putfield` that links it
into an older object. That object then has no other root → collected while live.

**It matches a mystery already recorded in the source.** `GC.java:194-196`
describes exactly this symptom — *"The card for a cross-generation store is
provably marked, and the holder provably lies in a range scanCards() visits, yet
the reference is still lost"* — and `cardClearEnabled` was added as an A/B to
test the clear as a suspect. The A/B was judged worthless because toggling it
perturbs the heap layout. **The RTL answers it without a rebuild.** Whether this
is also [item 64](#item-64)'s 0.42 bytes/round is a separate question and should
be settled by a test, not by the resemblance.

**Nothing would catch it.** `CardTableTest.scala:46-48` defines `clrAll()` as
*assert, then `waitSampling(nWords + 4)`* — the testbench deliberately waits out
the exact window the software does not, so a lossless-marking test coexists
with a lossy design. That is a test shaped around the defect.

**FIXED 2026-09-02.** `clrBusy` now covers the request cycle, the mark-pipeline
drain and the whole sweep, and is routed `CardTable` → `CardCtrlPort.busy` →
`JopCluster` → every core's `pipeline.io.memBusy`. So `Native.wr(-1,
IO_CARD_CLEAR)` does not return until the table is clear, exactly as
`Native.wr(end, IO_ZERO_END)` already waits for the zero-fill DMA.

Three details that are not obvious:

- **`io.clrAll` is ORed into `clrBusy`.** Both state registers set on the next
  edge, so without that term a core sampling busy in the cycle it issues the
  write reads 0 and does not stall — the defect moved one cycle, not removed.
- **The sweep waits for the mark pipeline to drain** before it starts. A write
  already accepted on the BMB is two register stages from the table, so raising
  busy alone would still lose up to two in-flight marks.
- **Busy is broadcast to every core, not just the issuer.** The dangerous mark
  is another core's: on SMP the mutators resume eight statements after the
  clear. Stalling all of them makes "the world is stopped" true for the sweep's
  duration, which is what the software already assumed.

`sbt test` 666/666, and **hardware-validated on all three toolchains 2026-09-02**
— the change adds a stall term to every card-table build, so one board would not
have been enough:

| board | preset | card shift | sweep | timing | DoAll | GcStressTest |
|---|---|---|---|---|---|---|
| Wukong XC7A100T (Vivado) | `wukongFull` | 512 words | 4096 cyc | MET, WNS **+0.315 ns** | **67/67** | **439,450 rounds** |
| QMTECH EP4CGX150 (Quartus) | `ep4cgx150Serial` | 16 words | 4096 cyc | MET, setup **+0.824 ns** (Slow 100C) | **67/67** | **359,753 rounds** |
| Colorlight i5 (yosys/nextpnr) | `colorlightI5Sdram` | 32 words | 2048 cyc | PASS, **53.93 MHz** post-route | **67/67** | **206,451 rounds** |

Three different card shifts, so three different stall durations, and no board
regressed. All three slack figures are slightly BETTER than the same presets
that morning; that is placement variation, not a gain from adding logic — do not
read it as one.

**Three TOOLCHAINS, but only TWO memory systems.** The EP4CGX150 and the i5 are
both SDR — different controllers (`BmbSdramCtrl32`'s 32→16 bridge against
`BmbSdramCtrlWide`'s 1:1) but the same memory type. An earlier draft of this
entry said "three memory systems"; it was wrong.

**DDR2 (A-E115FB) is BUILT AND UNTESTED — 2026-09-02.** It is the single most
valuable board for this change and the one that did not run:

- its `cardTableBudgetBytes` is **64 KB**, not the 16 KB the others use, giving
  `cardWords32 = 16384` — a **4x longer sweep** than any board above, ~218 µs of
  stall per minor GC at 75 MHz. It is the worst case for a blocking clear.
- DDR2 is the one memory path with **no simulation model at all**
  (`Ddr2BlackBox`, Altera ALTMEMPHY vendor IP), so hardware is the only place it
  can be exercised.

The build is done and clean: `ae115fbDdr2`, Quartus, timing MET at the binding
Slow 1200mV 100C corner — **setup +0.779 ns, hold +0.336 ns** (the −40 °C corner
reports +1.304; take the 100 °C one). `DoAll.jop` and `GcStressTest.jop` are
built for the preset.

**It could not be programmed.** `quartus_pgm` read the correct IDCODE
`0x020F70DD` for the EP4CE115, then failed mid-configure with
`Expected JTAG ID code 0x020F70DD ... but found 0xFFFFFFFF` /
`Can't access JTAG chain`; `jtag_probe_map --assert-device ae115fb` now reports
*"found no device in 10 attempts — the cable enumerated but TDO came back
empty"*. The probe (`e6616408`, the level-shifted Pico) is still enumerated, and
so is the board's CH340, but the board emits nothing on the UART.

Reading the right IDCODE once and then losing it is a physical-layer signature,
not a configuration one. On a level-shifted cable VTREF comes from the target,
so a board that has lost power produces exactly this while the probe stays
enumerated — [item 100](#item-100) and the 2026-08-31 cable notes cover the
other candidate, a marginally seated header. **Needs someone at the bench**:
check the board's power and re-seat the JTAG header, then re-run

```
make -C fpga/a-e115fb-ddr2 program
make -C fpga/a-e115fb-ddr2 download JOP_FILE=build/ae115fbDdr2/java/apps/JvmTests/DoAll.jop
make -C fpga/a-e115fb-ddr2 download JOP_FILE=build/ae115fbDdr2/java/apps/Small/GcStressTest.jop
```

Recorded rather than quietly skipped, because "validated on every board" and
"validated on every board that happened to answer" are different claims.

**It also settles [item 64](#item-64), in the negative.** `GcStressTest`'s free
memory still declines at the same rate with the clear made blocking:

| board | rounds | bytes lost | rate |
|---|---|---|---|
| Wukong | 439,449 | 176,412 | **0.4014 B/round** |
| EP4CGX150 | 359,752 | 151,828 | **0.4220 B/round** |
| Colorlight i5 | 206,450 | 87,316 | **0.4229 B/round** |

Item 64 records 0.42 B/round on two boards; this is the same rate on three,
after the fix. So the dropped marks were NOT the cause of that leak, and the
resemblance noted above — a lost reference that "should" have been marked — was
exactly the false lead this item warned against treating as evidence. **One
hypothesis eliminated by measurement rather than argument**, which is what item
64 asked for.

**THE STALL ITSELF IS NOW PROVEN, 2026-09-02** — `JopCardClearStallSim`, and it
is the half no board could test. The three-board validation showed nothing broke
and `GcStressTest` soaked a million rounds, but that would read identically if
the stall were a cycle short or absent: a dropped mark costs a live object only
when a cross-generation store lands in the window AND that object has no other
root. It is rare, statistical and silent. A soak passing is not evidence the
stall happened.

The sim runs `CardMarkTest` on `JopCoreTestHarness` with a **16 KB** card budget
— the real EP4CGX150/XC7A100T figure, giving a 4096-cycle sweep, rather than the
GC sims' 512 B and 128 cycles, which is inside the range an ordinary cache miss
occupies and would prove nothing:

```
longest stall BEFORE the clear (ordinary memory):     51 cycles
longest stall overall:                              4099 cycles
the sweep should be:                                4096 cycles
```

Both halves are asserted: the stall must reach the sweep length, AND ordinary
memory must not — otherwise a slow backend could satisfy it. Removing only
`|| cardBusy` from `JopCore.scala:337` takes the maximum straight back to 51 and
fails the test, so it is falsifiable.

**The first version of this test measured the wrong signal and said the fix did
not work.** It gated on `io.memBusy`, which `JopCore.scala:471` exports as
`memCtrl.io.memOut.busy` alone — deliberately excluding the other stall terms
that reach `pipeline.io.memBusy` at `:337`, `cardBusy` among them. A frozen PC
is the observable that means "not retiring". Recorded because the failure mode
was a confident, specific, wrong accusation against working RTL.

**REPRODUCED 2026-09-01**, so this was never a source-reading argument. The
first version of the test marked card 7 eight cycles into the sweep and read
back `word0=0x0` where `0x80` was expected.

**That test then had to be rewritten, because it asserted something the fix
deliberately does not provide.** The component cannot tolerate an overlapping
mark at all: priority for the mark still loses any mark landing on a word the
sweep has not yet reached, and buffering for replay is unbounded. The overlap
has to be made impossible instead, which moves the guarantee to the interface —
so the test now asserts the property the stall actually rests on: **`clrBusy` is
high from the cycle the request is seen, with no gap, until the table is
clear.** That fails against the old `clrBusy = clrAllActive` (low on the request
cycle) and passes after. Case 6b is the control — a consumer that honours
`clrBusy` loses nothing — and passes both before and after.

Writing the red test first is what exposed this: the fix and the first test
disagreed about what the contract was, and the test was wrong.

**The test ran nowhere WHEN THIS WAS WRITTEN** — both are in CI now (`ci.yml`, `CardTableTest` and `JopCardClearStallSim`). `CardTableTest` is in neither
`.github/workflows/` nor the `Makefile`, which is both why case 6 was never
there to be caught and why it can sit red without breaking CI. Adding it to CI
has to follow the fix, not precede it.

**Fix shape — and the obvious fix is WRONG.** Giving the mark priority over the
sweep does not work: a mark that lands on a word the sweep has not yet reached
is erased when it gets there. Priority only helps for the half of the window
that is already safe. The race is not between two writers, it is between a mark
and a sweep that has not finished, so the two must not overlap at all.

Two that do work:

1. **Make the clear BLOCKING**, the way the zero-fill DMA already is —
   `notBusy` excludes `ZERO_RUN`/`ZERO_WAIT` (`BmbMemoryController.scala:312-317`),
   so `Native.wr(end, IO_ZERO_END)` returns only when the fill is done. The same
   treatment for `IO_CARD_CLEAR` costs the collecting core 4096 cycles (~41 µs at
   100 MHz) against a 12-20 ms minor pause, and needs no software change. This
   matches an existing pattern in the same file and is the recommended one.
2. **Expose `clrBusy` and poll it** before `Native.wr(0, IO_GC_HALT)`. No RTL
   behaviour change, but it needs a new I/O register and it leaves the hazard
   live for anyone who forgets the poll.

Either way the test above is the acceptance criterion, and it asserts the BIT
rather than a cycle count so it stays valid under both.

<a id="item-132"></a>

### ~~Item 132~~ — the card-table read port is stolen by any write, and the invariant that makes that safe is deliberately broken elsewhere — **RTL half FIXED 2026-09-11; the STW half is [item 158](#item-158)**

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
[item 157](#item-157): `mutatorTick` is incremented by nothing anywhere in the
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
item's second consequence describes is [item 158](#item-158): `IO_GC_HALT` is
write-only, nothing reports whether the other cores actually stopped, and a lock
owner is exempt from the halt by design.

Incidentally, every one of those rounds also printed `haltLeak 0` — which is
[item 157](#item-157), and means nothing.

<a id="item-133"></a>

### Item 133 — ~~stack cache: stack walkers served from the spill region~~ — CLOSED 2026-10-02, every arm hardware-validated

**CLOSED 2026-10-02.** The last arm, the RT context switch, passes on hardware:
`jvm.ThreadAll` 3/3 on the Wukong DDR3, a thread 896 words deep switched out from
its deepest frame and back with its locals intact ([item 160](#item-160), which
also fixed the decode-command defect that run exposed). Every arm below is now
green in simulation AND on the board. Guards: `jop.pipeline.StackCacheArAccessTest`
(served read/write, the region-edge fault, the straddling bank, a far local's
cost), `jvm.DeepIntMem`/`DeepGc`/`DeepThrow` in `jvm.DeepAll`, `jvm.ThreadAll`,
`StackCacheDmaFormal`, `DecodeStrobeStallTest`. Left behind, as records rather than
open defects: the critical-path margin it created ([item 162](#item-162)), and the
multi-bank `setSP` walk's transient duplicate bank (below, "measured but not a
defect").


**2026-10-01 (later) — FIXED IN SIMULATION: a stack access the resident window
does not cover is now served from the spill region.** Three defects, each proved
red first.

**1. The original defect — AR-addressed access.** Fixed by serving the word
where it lives, NOT by rotating. Rotation was tried twice (driven from
`selRda`/`selWra == 101`, then latched at `enaAr`) and both were measured worse
(maxSp 11505; 565 fills and maxSp 65462) and reverted. Reading the FSM explains
both: the target is `activeBase -/+ bankSize`, one bank from the ACTIVE bank
rather than the bank that missed, so a word several banks down is unreachable;
and an upward rotation zero-fills, which is wrong once the window has been dragged
below SP for a walker. The fix is a second small controller beside the rotation
FSM that moves ONE word between the spill region and a register through the
stack DMA (`StackCacheDma.single`), stalling the pipeline like a rotation. A read
retries once the word is in `rdAroundData`; a write is caught in the cycle it
happens and parked. Coherent because a non-resident word's current value is in
the spill region. Design: `docs/architecture/stack-cache.md`.

| test | before | after |
|---|---|---|
| `jvm.DeepIntMem` — `rdIntMem`/`wrIntMem` of a word in an evicted frame | `d5 rw+` control, then **`RW-` at d60 (SP 651), d70, d100** — read 0, write lost | all `rw+` |
| `jvm.DeepGc` — live object held only in an evicted frame, full GC from depth | controls `g5+ n100+`, **`g70- g100-`: the object was collected** | all `+` |
| `jvm.DeepThrow` | d58, d60 failing (d58 "Uncaught exception") | **every rung, d40-d100** |
| `StackCacheArAccessTest` (RTL: StackStage + StackCacheDma + RAM) | read-around 0x00000000, write-around left the spill copy at 0 | green |

**THE COLLECTOR DEFECT IS THE WORST OF THEM.** `GC.getStackRoots`/`getYoungRoots`
scan the collector's own stack with `rdIntMem`, so on every stack-cache build a
collection started more than ~60 frames deep missed every root in the evicted
frames and freed live objects. In the red run the same scan also freed
`DeepAll.main`'s own `tc` array: the program then printed `DeepAll done` having
silently skipped `DeepThrow` — heap corruption changing control flow, with no
exception anywhere.

**2. Found by the fix's own test: `f_athrow`'s tail runs with VP far ABOVE SP.**
With the reads fixed, d58 passed and d60 still failed — now with "Uncaught
exception" printed twice. `f_athrow` ends `setSP(fp+4); unlock(0); return t`, and
from d60 on its own frame sits past the initial window. `rotNeedVp` then rotated
the window back UP for VP, and an upward rotation zero-fills, so `t` read back as
0. VP now drives rotation only while `vp0 <= smuxSignal` (the case it was built
for, a frame straddling the window base — always a downward fill), and a local
above SP that the window does not cover is served like an AR access. The new d100
rung (VP and SP more than a window apart, so no window placement covers both)
passes.

**3. Found by asking where the region's edge is: the last bank STRADDLES it.**
Banks sit at `64 + 192k`; the region is 8192 words, which 192 does not divide, so
the bank at [8128, 8320) straddles the end at 8256. A dirty spill of it wrote 64
words past this core's region — into the base of the next core's stack, or, for
core 0 at the top of memory, wrapped to the bottom. NO OVERFLOW NEEDED: SP in
[8128, 8240) is legal and below the spOv limit. Red: *"128 DMA transfers past the
region's end (byte 4096)"* on a 1024-word test region. Every bank transfer is now
clipped at the edge. And an AR or local address past the region now raises
EXC_SPOV instead of being served — a write-around there would be the same
corruption by another route.

**Regression, all green:** `DoAll` on `JopJvmTestsStackCacheBramSim` **68/68**
(it needs an 80M-cycle cap now — the hardwired 30M stopped it in `MathTest`; the
cap is the third argument) with 0 accesses served and the resident set always
contiguous; `StackCacheFlushTest` 4/4; `MicrocodeParkLoopFreezeTest` all;
`StackCacheDmaFormal` 7/7, including a new "single-word transfer never writes a
bank" proved able to fail by mutation; `JopSmpStackCacheSdramSim 2` (SMP with
the cache, the one regression where the region's edge is live) PASS, STACKROOT
over 6 minor GCs, 0 lost. `jvm.DeepAll` serves 1,149 reads and 9 writes (the sim
prints both). A non-cache build generates IDENTICAL Verilog: the full
`ep4cgx150Serial` top, diffed against HEAD with SpinalHDL's line-number-derived
names normalised, 0 lines.

**Measured but not a defect:** the contiguity guard reports 6,936 cycles in
`DeepAll`, none before `DeepThrow` — the rotation FSM's one-bank-at-a-time walk
on a multi-bank `setSP` jump holds a duplicate bank for a while. Worked through
by hand as unobservable under stack discipline (the duplicate is a clean refill of
words above the new SP); a target computed from the window's ends would remove
it. Not done.

**HARDWARE, 2026-10-02 — Wukong DDR3 (`wukongDdr3`: single core, stack cache,
generational GC, 100 MHz), `hw_verify.py`, reprogrammed before every run:**

| bitstream | timing (post-route) | LUTs / regs | `DeepAll` | `DoAll` |
|---|---|---|---|---|
| **fixed** (`08b19a5`) | MET, WNS +0.131 ns, WHS +0.058 ns | 12,974 / 11,575 | **4/4** — every rung of all four tests (3 runs, then 1 more on a rebuild after the control) | **68/68** |
| pre-fix CONTROL (`19b2369`'s RTL) | MET, WNS +0.107 ns, WHS +0.055 ns | 12,697 / 11,452 | **FAIL**: `DeepIntMem ... d60s652RW- d70s742RW- d100s1012RW-`, `DeepGc g5+ n100+ g70- g100-`, then `DeepAll done` with `DeepThrow` never run | — |

Same board, same image (download checksum `0x6d806016` in both), so the
difference is the RTL. The control reproduces the simulation's red run exactly,
INCLUDING the silent skip: on silicon too, the collector freed `DeepAll.main`'s
own array and the program went on to report itself done. The fix costs 277 LUTs
and 123 registers on this build (+2.2 %), and timing is met either way.

**STILL OPEN:** the RT context switch on hardware. In simulation it passes
since 2026-10-02 (`jvm.ThreadAll` phase 2, via [item 160](#item-160)).

---

**2026-10-01 — `f_athrow` IS BROKEN ON A DEEP STACK, red-proved in simulation with
a measured threshold. This is the item's ORIGINAL defect, and the vehicle is
`jvm.DeepThrow` in DeepAll.**

| arm | measured bottom SP | result |
|---|---|---|
| shallow throw, depth 20 | ~248 | **pass** |
| deep recursion, NO throw, depth 120 | ~1168 | **pass** |
| throw at depth 40 | **466** | **pass** |
| throw at depth 55 | **601** | **pass** |
| throw at depth 58 | **628** | **FAIL — "Uncaught exception"** |
| throw at depth 60 | **646** | **FAIL — garbage output** |
| throw at depth 100 | ~984 | **FAIL — mis-resume: skipped the rest of its own frame** |

**Two controls bound it.** Throwing works (shallow passes) and recursing that deep
works (deepNoThrow at depth 120 passes, deeper than every failing throw). Only the
COMBINATION fails. The resident window is stack words 64..639.

**THE CROSSING IS BELOW 639, and the reason matters:** `f_athrow` is itself a Java
method (`JVM.java:737`) and calls more Java inside the unwind
(`f_instanceof`, :768), so the unwind runs with SP ABOVE the throw point. That
higher SP rebases the window and pushes the LOW frames — the ones being unwound —
out of residency. So the threshold in terms of the throw site's SP sits somewhere in
(601, 628], not at 639. Do not quote 639 as the trigger depth.

**THREE DISTINCT SYMPTOMS, all consistent with reading zeros for `pc`/`mp`:** the
handler search finding nothing ("Uncaught exception"), resuming into nonsense
(garbage on the UART), and resuming mid-frame (depth 100 printed its entry marker
and never its exit marker, yet the next arm ran).

**MECHANISM, established in RTL independently of this test** (and confirmed by four
adversarial passes that failed to refute it):
`JVM.java:745-748` reads each frame's pc/vp/cp/mp with `Native.rdIntMem`, which is
`star / nop / ldmi` (`asm/src/jvm.asm:2190-2193`). `star` is 0x01a and latches AR.
Rotation is driven by `smuxSignal`, and `selSmux = 3` — the only case routing an
ADDRESS rather than SP — is selected solely by `stsp`, 0x01b
(`DecodeStage.scala:397`, `when(ir === B"10'b0000011011")`). AR appears NOWHERE in
`StackStage.scala:700-1000`. So the read does not rotate: it returns `ramDout := 0`
(`:511`, the mux default), the matching write is dropped (`:622-631`), and `spOv` is
keyed on `sp` alone (`:1215-1222`) so nothing faults.

**WHY IT WAS NEVER SEEN.** `AthrowTest` throws two frames deep, so SP stays far
inside the window and the whole stack is resident — the unwind is correct there and
always has been.

**TWO ERRORS OF MINE EN ROUTE, both caught by the controls rather than by
reasoning, and worth recording because they are the same error twice:**
- The first `DeepThrow` wedged, and I read that as reproducing the defect. The arm
  markers showed it wedging in the NO-THROW control, before the unwind was reached:
  its frames were wider (two params, three locals vs `deepSum`'s one and two) and at
  200 levels it reached maxSp 21410, past this sim's 16,384-word private spill RAM,
  so it corrupted memory off the end. Without that control it would have been
  reported as an `athrow` reproduction.
- The sweep's "inside the window" point was computed at ~5 slots/frame. The real
  figure is 9.0, measured from two passing points (466 at d40, 601 at d55), so that
  point was at SP ~984 and already outside. **Both errors were asserting a quantity
  instead of measuring it**; the test now reads `Native.getSP()` at the deepest
  frame and prints it before throwing.

Also: adding two `System.out.print` markers moved maxSp from 21410 to 1905 — the
method-cache placement sensitivity this item already records, now reproduced in a
third app.

**NOT YET ON HARDWARE.** This is simulation; item 133's history has sim and hardware
disagreeing in both directions. Unlike the startup fault this should reproduce
deterministically, so one run on a stack-cache board settles it.

**STATUS AT 2026-09-30 — read this before the journals below.** The journals run
chronologically and several of their early conclusions were later refuted by
measurement; this table is what survives.

| | state | evidence |
|---|---|---|
| fetch freeze destroyed pending branch targets (`brdly`, `jpdly` not held) | **FIXED** | cycle trace, red -> green in sim, hardware 6 of 7 -> 0 of 13 on the image where it dominated; guarded by a freeze-transparency property that red-proves the old bug at 2 of 24 phases |
| microcode latched one mis-read into a permanent hang (`bz cpu0_load` into a loop with no exit) | **FIXED**, one ROM word | hardware 35 % -> 0 of 40 gc-first (95 % UB 7.2 %), p = 1.5e-3, `SmpGcTest` 3 of 3, and the mitigation's own escape route (early boot) measured absent 0 of 34 |
| `DeepRecursion` returning the wrong value | **PASSES** | `JopJvmTestsStackCacheBramSim`, maxSp 1905, 20 spills / 10 fills. Repaired by the September stack-cache work, NOT by the freeze fix — a control with the fix removed is identical |
| victim bank chosen by index, leaving a non-resident hole | **FIXED** | 2026-09-15 |
| `spOv` dangling; spill region unbounded | **FIXED** | 2026-09-15, red-proved on `jvm.DeepAll` |
| DDR2/DDR3 reserving a spill region with no stack cache | **FIXED** | 2026-09-24, confirmed in generated RTL, 256 KB recovered at 8 cores |
| multi-bank + rotation flush coverage | **VALIDATED** | sp 1171, three banks + rotation, 15 of 16 runs post-fix |
| the underlying transient that starts it | **SPLIT OUT to [item 161](#item-161)** 2026-10-01 | Symptom fixed twice over and measured absent; cause unknown, five hypotheses eliminated. Filed separately so that two concrete unfixed defects in this item are not queued behind a latent one with no observable effect |
| **AR-addressed stack access does not rotate** | **FIXED in sim 2026-10-01 — served from the spill region, not rotated** (see the top of this item). Was: OPEN — the item's original defect, re-confirmed 2026-09-30 | `selSmux = 3` is selected ONLY by `stsp` 0x01b (`DecodeStage.scala:397`); `rdIntMem`/`wrIntMem`/`int2extMem`/`ext2intMem` all use `star` 0x01a -> AR (`jvm.asm:2190-2193`, `:2230-2233`, `:2269-2272`), and AR appears NOWHERE in `StackStage.scala:700-1000`. Non-resident read returns 0 (`:511`), write dropped (`:622-631`), `spOv` keyed on `sp` alone (`:1215-1222`) so nothing faults |
| `f_athrow` unwind reads zeros below the window | **FIXED in sim 2026-10-01**, `jvm.DeepThrow` d40-d100 green; it also needed the VP > SP fix. Was: OPEN, TEST NOT YET WRITTEN | `JVM.java:742-819` walks `fp` down with `rdIntMem(fp+1..fp+4)`; wrong once `maxSp >= 640`. `AthrowTest.java` exists but is FLAT, so it never exceeds 639 — which is why this never showed |
| RT context switch save/restore is wrong above the window | **PASSES in simulation 2026-10-02** — `jvm.ThreadAll` phase 2, a thread 896 words deep switched out from its deepest frame and back. It needed [item 160](#item-160)'s fixes too: the save area, and decode commands that a stall re-issued (`int2extMem` overwrote the program image). Was: MECHANISM FIXED with the AR path 2026-10-01; TEST BLOCKED by item 160 | Mechanism established: `int2extMem`/`ext2intMem` use the same `star` -> AR addressing, and `jvm.DeepThrow` has now confirmed that mechanism empirically for `f_athrow`. The TEST cannot run because a single `RtThread` needs 262 KB against 234 KB free — measured, `ThreadAll` reports INCONCLUSIVE |
| `prefillThreshold` | **CLOSED 2026-10-01 — deleted** | It was a leftover constant, not a missing feature: the demand path repairs every miss correctly, spilling a dirty victim and filling from memory (`:846-860`) with `rotBusy` freezing fetch and decode (`JopPipeline.scala:204-205`). Prefill would have been a latency optimisation only. Removed rather than left, because a declared threshold nothing reads reads later as a mechanism that exists |

**THE ITEM IS WIDER THAN THE 2026-09-29 VERSION OF THIS TABLE SAID.** Two real
defects found along the way are fixed and hardware-validated, and they were worth
fixing. But the item's ORIGINAL defect — the microcode never being taught the stack
cache exists — is real, was wrongly dismissed on 2026-09-15, and is re-confirmed
with RTL evidence on 2026-09-30. Four independent adversarial passes (two lenses x
two subjects) failed to refute it and found no bound making it unreachable.

**RE-SCOPED 2026-09-15 after measuring.** The heading and opening sentence below
were written from code reading on 2026-09-01 and are wrong in three ways that
matter. Corrected first; the original analysis follows, because most of its
individual findings hold.

1. **"The microcode was never taught the stack cache exists" is the wrong
   frame.** `Native.rdIntMem` presents its address in A, `selSmux = 3` routes A
   into `smuxSignal`, and that DOES drive rotation — see
   [the architecture note](architecture/stack-cache.md#rotation). The path that
   does NOT drive rotation is `vpadd`, i.e. **JVM locals**, which is a different
   and narrower claim.

2. **Microcode locals and JVM locals are different things, and only one is at
   risk.** Microcode locals and constants live in scratch, addresses 0-63,
   exempted by `smuxInScratch` and therefore always resident. JVM locals live on
   the Java stack at `vp0 + offset`. `vp` itself is a microcode variable; `vp +
   offset` is a stack address. Only the latter can fall outside the window.

3. **It is not latent.** `DeepRecursion` FAILS — in simulation and **on real
   hardware** (`xc7a100tDbSerial`, DDR3, shipped topology, the board printed
   `DeepRecursion failed!`). The hardware run was done before any debugging, so
   this is not an artifact of the sim's `separateStackDmaBus = true` harness.

**What is NOT the cause**, each tested rather than argued:

- *Rotation failing to happen.* It happens and is structurally correct:
  `maxSp = 1905`, 14 spills / 7 fills, all rotation states reached, bank bases
  marching 64/256/448 → 640 → … → 1792 and sliding back. 14/7 is right —
  descending both evicts the top bank and fills the one below.
- *Bug #29 regressing.* `4ba87fc` replaced `bcfetch.io.stall := stackRotBusy`
  with `:= fetch.io.frozen`, and `frozen = (pcwait && bsy) || extStall` with
  `extStall := stackRotBusy` — a strict superset. The protection survives.
- *The victim-bank hole.* Real, and FIXED below — and `DeepRecursion` still
  fails with the window contiguous, so it was not the cause either.

**FIXED 2026-09-15 — victim selection by address.** `(activeBankIdx + 2) % 3`
is "farthest from active" in INDEX space. With SP=637 and banks `0[64] 1[256]
*2[448]` it evicted bank 1 — *adjacent* to the active bank — and kept bank 0 at
64-255, the farthest away, leaving `64-255 | HOLE 256-447 | 448-831`. Three
banks exist so the banks either side of a boundary are both resident; that needs
the bases consecutive. Now chosen by distance from `activeBase`.

Guard: `JopStackCacheSim` asserts the three bases are consecutive every cycle.
PROVED RED against the index rule — *"RESIDENT SET NOT CONTIGUOUS at cycle
664906: bases 64 448 640 (gaps 384 192, want 192)"* — and green with the fix,
*"Resident set contiguous: YES (0 violations)"*. That assertion is the only thing
standing behind this fix, because `DeepRecursion` fails either way and cannot
witness it. `sbt test` 678/678.

**FIXED 2026-09-15 — VP is a rotation input.** `DeepRecursion ok`, the first
time it has passed in this tree — **and on hardware**: `xc7a100tDbSerial`, DDR3,
shipped topology, the same board that printed `DeepRecursion failed!` before the
fix. `DoAll` still 68/68 there, timing MET (+0.298 ns).

`needsRotation` saw only `smuxSignal` (SP-derived). The read/write address MUXes
also take `vpadd = vp0 + opd` — a JVM local — and nothing checked that address
for residency; a miss returns 0 silently. Measured before the fix: **9,181
cycles with VP outside every resident bank**, at `vp=1403 sp=1415` with banks
1408/1600/1792 — SP seven words above the window base, so the window reached 568
words above SP and none below, and VP twelve words behind SP fell off the
bottom.

The window now tracks **[VP, SP]**: `rotAddr = Mux(rotNeedSmux, smuxSignal,
vp0)`, with `isUnderflow` and the target base keyed on it so a VP-driven
rotation FILLS real data rather than zero-filling over the caller's locals. SP
keeps priority; VP is fetched once SP is satisfied.

*Tried and measured to have no effect first*: "never evict the bank holding VP".
At the moment of eviction VP was inside the ACTIVE bank, so there was nothing to
protect — VP moved down into the evicted range afterwards. The bug was in VP
movement, not victim selection. Recorded because the reasoning was sound and
someone will have it again.

**The residency counter does NOT go to zero — 7,710 after the fix — and should
not be read as "still broken".** It samples "VP outside every bank this cycle",
which includes the legitimate window between VP moving and the fill completing.
The pipeline stalls through rotation, so the read gets correct data. A sharper
assertion would qualify on an actual VP-relative read, which needs a read-enable
the RTL does not currently expose.

**`DeepRecursion` cannot go in `DoAll`,** and the old comment's reason was
wrong. Without the stack cache it does not fail, it HANGS: 192 usable words
against ~250 needed, and `spOv` is not wired to `EXC_SPOV`. It now has its own
entry point, `jvm.DeepAll`, which `JopStackCacheSim` runs by default — closing
the circularity where `DoAll` said "run via JopStackCacheSim" and that sim ran
`DoAll`.

**Still open in this group**: prefill (documented in
[the architecture note](architecture/stack-cache.md), `prefillThreshold` is
defined and referenced nowhere), the unbounded spill region, the dangling
`spOv`, the cross-core scratch aliasing, and the DDR2 waste.

**Microcode scratch, measured** (`Instruction.java:92,107,144,146`): `stm`,
`ldm` and `ldi` all carry a **5-bit** operand field (`opdSize`), so scratch is
32 variables (0-31) + 32 constants (32-63, via `CONST_ADDR = 32`) = 64 words.
That is why `require(scratchSize == 64, "fixed by JOP microcode")` exists — it
is the sum of two 5-bit address spaces, not a layout choice, and widening either
region is an ISA change (the microcode instruction is 12 bits).

Occupancy, from the generated image: **variables 23/32, constants 28/32.**

**Count occupancy by the FILL PATTERN, not by non-zero.** `Jopa.java:519`
pre-fills unused RAM with `0x12345678`, so a "non-zero" scan counts the filler
and every stack-region initialisation as data. Three separate readings here were
wrong that way before the method was checked — "9 variables", "61 of 62
constants", "constants 32/32 FULL", and a non-existent overlap of the constant
pool into the stack at 64..93. Settled empirically instead: adding a new
constant placed it at index 27, i.e. the 28th slot.

**`Jopa.java:560` is NOT a trap.** It rejects only `constMap.size() > VER_ADDR -
CONST_ADDR` = 62, which is looser than the 32 `ldi` can address — but
`Jopa.java:474` checks every operand against its own `opdSize` mask
(`if (opVal > mask) error("operand wrong")`) and fires first. A 33rd constant is
rejected, just with a message naming the instruction rather than the pool. The
loose check is redundant, not dangerous.

**`bankSize = 192` is a fossil.** `bankPhysicalSize` is 256, so each bank RAM has
64 idle words — 3×64×32 = 6,144 bits per core. The 192 is the classic layout's
arithmetic (a 256-word stack RAM minus 64 scratch), carried forward after scratch
got its own `Mem`. `bankSize = 256` would take the window from 576 to 768 at zero
BRAM cost, but each rotation moves 33 % more data, so it wants measuring against
the spill/fill counters rather than assuming.

**Depth on ordinary code, measured**: `DoAll` peaks at SP 216, `JbeBench` at
169, against a 576-word window; neither rotates. That is not headroom — it
measures how shallow the test and benchmark code is. The only code that goes
deep is the code that is broken.

**Without the stack cache `DeepRecursion` HANGS** rather than failing — 60M
cycles, name printed, nothing after, no exception. That is the dangling `spOv`
(finding #5 below) biting on every non-stack-cache board including the
EP4CGX150. Note `EXC_SPOV` can never be real recovery: raising it needs stack
and the microcode fallback needs stack. The stack cache IS the headroom
mechanism, which is why the cache outranks the exception.

**"It used to pass" is UNVERIFIED.** `docs/analysis/stack-cache-debug-log.md` is
headed *"RESOLVED (Bug #29) … DeepRecursion passes. All 58 JVM tests pass"*, but
that tree cannot be rebuilt today: `4846f31` fails on `PreLinker` and
`SerialJumpTableData`, `dedda43` on `Const.java` generation. A bisect across the
build-tree migration returns SKIP at every point tried, so treat the recorded
pass as a claim, not a baseline.

**Two dead instruments found while measuring this:**

- Every stack-cache counter in `JopStackCacheSim` sat inside
  `if (deepRecursionStarted)`, set only when the UART prints "Deep" — and
  DeepRecursion is excluded from DoAll, the app that sim runs. After 30M cycles
  and 128 passing tests it printed `spills=0 fills=0 maxSp=0` unconditionally.
- The exclusion comment is circular: `DoAll.java:140` says "Run via
  JopStackCacheSim which includes it explicitly", and that sim runs `DoAll`.

---

*Original 2026-09-01 analysis follows. Its individual findings (the victim-bank
hole, the dangling `spOv`, the spill-region bound, the cross-core scratch
aliasing, the DDR2 waste) stand; the framing above supersedes its opening
claim.*

**Found 2026-09-01** by boundary review B9. The single sentence that explains
the whole group: **spill/fill is entirely hardware, and no microcode sequence is
stack-cache-aware.** Unlike `lmul_sw` ([item 18](#item-18)) there is no
unselected alternate implementation here — there is no implementation at all.

Rotation is triggered only by push/pop/`stsp` (`DecodeStage.scala:388-398` sets
`selSmux` for those alone). Every other path into the stack RAM — `vp0-3`,
`vpadd`, `ar`, `dirAddr` — never triggers one. And on a miss the hardware does
not fault: `StackStage.scala:518-527` returns **0** for a non-resident read, and
`:592-602` **silently drops** a non-resident write.

The microcode and runtime do exactly that, at arbitrary depth:

- `jvm.asm:2175-2183` — `jopsys_rdint`/`jopsys_wrint` (`Native.rdIntMem`/`wrIntMem`)
- `GC.java:769` and `:1927` — the root scan walks the WHOLE stack this way
- `JVM.java:726-780` — `f_athrow` walks every frame, then WRITES a faked return frame
- `Scheduler.java:99,149` — `int2extMem`/`ext2intMem`, the RT-thread context switch

**Where it is live.** `useStackCache` is forced on by
[item 130](#item-130)'s override for **every single-core DDR3 build** —
`wukongFull`, `wukongDdr3`, `xc7a100tDbSerial`, `xc7a100tDbFull` — and for the
Wukong's SDR builds. It is **off** on the EP4CGX150 (`Board.scala` sets
`useStackCache = true` on `WukongXC7A100T` only), so the validated 4/8/12-core
EP4CGX150 results are unaffected. Latent rather than firing because ordinary
code never pushes SP past the resident window.

Other findings in the same group, each verified:

- **Cross-core GC root scan reads the 64-word SCRATCH RAM only.**
  `StackStage.scala:665-667` — the debug port is `scratchRam` and the address is
  `resize`d to 6 bits — while `GC.java` scans `j` from `STACK_OFF` up to
  `STACK_RAM_WORDS = 256`. Indices 64-255 alias onto scratch 0-63, which holds
  the microcode's variables and constant pool. Applies to SDR SMP **with** the
  stack cache, i.e. `wukongSdrSmp(n)`, not to the EP4CGX150.

  ~~**REFUSED AT ELABORATION 2026-09-16**~~ — **SUPERSEDED the same day, see
  below**; the `require` was removed when the flush landed. Kept because the
  red proof still describes what was wrong. `wukongSdrSmp(n)`
  is `wukongSdram` with `cpuCnt = n` and the Wukong board sets `useStackCache`
  on SDR, so the combination was reachable and elaborated cleanly, producing RTL
  whose collector reads microcode constants instead of another core's stack.
  `JopCluster` now `require`s `!(cpuCnt > 1 && useStackCache)` with the reason.
  Red-proved: `wukongSdrSmp 2` produced RTL before, is refused after; every
  validated preset (`ep4cgx150Smp`, `wukongDdr3Smp`, `wukongFull`,
  `xc7a100tDbSerial`, `auSerial`, `wukongSdram`) still builds.

  **Both directions are wrong**, which is why it is refused rather than
  tolerated: real roots on another core are never seen, so live objects are
  collected — the exact bug the root port was ADDED to fix, proven by
  `SmpGcTest`'s STACKROOT probe — and the constants read instead pass the
  plausibility filter (`v >= mem_start && v < handleEnd && (v & 7) == 0`) often
  enough to be dereferenced as handles.

  **A wider port is NOT the fix.** A non-resident bank's data is in the spill
  region in main memory, so a faithful read would need a fill while the target
  core is halted and the collector waits; and `rootSel` is 14 bits with no spare
  (13..12 what, 11..8 target, 7..0 index), so exposing bank coverage is a Sys
  change too. The tractable route is to **flush dirty banks when a core halts**:
  a halted core's stack is then wholly in main memory and the collector reads it
  with ordinary loads, no root port for stack words. It composes with
  [item 158](#item-158) — `halted` would mean "stopped AND flushed", so the
  collector's existing spin on `IO_GC_HALTED` covers it. A and B stay on the
  root port; they are registers, not memory. Cost to weigh: up to 3 banks × 192
  words of DMA per core per halt, on a path item 158 just made synchronous —
  gate on `bankDirty`, which already exists.

  **THE REFUSAL WAS LIFTED THE SAME DAY (`6249099`) — the flush above is
  implemented**, so the paragraph beginning "REFUSED AT ELABORATION" describes a
  `require` that no longer exists. `StackStage` gained FLUSH_START/FLUSH_WAIT,
  `othersHalted` now means "halted AND flushed", and `GC.scanOtherCoreRoots`
  reads another core's stack from its spill region on a cached build. That
  commit changed no documentation, which is the only reason this section stood
  for six days saying the opposite of the code.

  **AND THE SPILL BASE WAS WRONG BY 4x — found 2026-09-22, before any
  simulation ran.** `ConstGenerator` asked `JopConfig.effectiveMemWords`, which
  took the size from the memory DEVICE whenever one resolved. `JopTop` takes it
  from the device on the **DDR paths only**; an SDR system keeps the preset's
  `mainMemSize`, a fact written down two dozen lines away in `JopConfig.scala`
  itself. The Wukong carries a 32 MB chip and JOP is built for 8 MB, so on
  `wukongSdrSmp 2` the two generated artefacts disagreed:

  ```
  Const.java   STACK_SPILL_BASE = 8380416      (32 MB - 8192)
  RTL          22'h1fe000       = 2088960      ( 8 MB - 8192)
  ```

  Not merely a different address — 8,380,416 needs 23 bits and the design
  carries a 22-bit word address, so it truncates. Every cross-core root would
  have been read from words nothing ever wrote, in the direction that
  **collects live objects**. It was live on `wukongSdram` (single core) too,
  where the constant is emitted but unused, so a single-core pass would not
  have found it.

  Fixed by making the three `effective*` helpers derive from ONE function,
  `JopConfig.builtCoreConfig`, which is the override block moved out of
  `JopTop` — both of JopTop's copies now call it, and the generated RTL for
  `wukongSdrSmp 2`, `xc7a100tDbSerial` and `ep4cgx150Bram` is unchanged but for
  SpinalHDL's line-number-derived signal names. Guarded by
  `jop.config.StackSpillGeometryTest`, which compares `Const.java`'s
  `STACK_SPILL_BASE` against the elaborated `StackCacheConfig.spillBaseAddr`
  for ten presets and checks the region is inside the addressable range. Red
  against the unfixed code (`8380416 did not equal 2088960`, on `wukongSdram`).

  **Answering one field at a time is what let this through.** The commit that
  introduced `effectiveUseStackCache`/`effectiveStackRegionWords`/
  `effectiveMemWords` did so *because* asking `coreConfig.useStackCache` gave
  the wrong answer — and then got the third helper wrong in the same way, for
  the same reason: three transcriptions of one override block, checked against
  nothing.

  **SIMULATED 2026-09-22 — the collector reads a halted core's stack out of its
  spill region and finds the root.** `JopSmpStackCacheSdramSim` (2 cores, SDR,
  stack cache, Ihlu) runs `SmpGcTest`, whose STACKROOT probe parks a reference
  on core 1's stack and holds it there across minor collections driven by core
  0:

  ```
  STACKROOT minors 6 magic 1515851775 OK (other core's stack IS scanned)
  core1 view: ptr 108218 space 1 type 0 raw 1515851775 field 1515851775
  core0 after: ptr 108218 space 1 type 0 raw 1515851775 PTR-AGREE
  scan calls 8 words 164 cands 6 young 1
    lastYoung 56272 probeHandle 56272 MATCH spMin 64 spMax 90
  ```

  `MATCH` is the load-bearing line: the one young handle the cross-core scan
  found IS the probe's, so the words read back from the spill region are the
  ones core 1 spilled — not a survivor that happened to live. Six minors, the
  count every recorded STACKROOT result is quoted against.

  **What it does NOT cover: `spMin 64 spMax 90`.** Core 1's stack was ~90 words
  deep, which sits entirely in the ACTIVE bank, so `FLUSH_START`/`FLUSH_WAIT`
  walking more than one dirty bank is still unexercised. The probe would have to
  hold its reference deep inside a recursion, so SP crosses a bank boundary,
  before the multi-bank walk is tested. Open.

  **A vehicle needs a heap it can finish in, and that is a MEASUREMENT.** At the
  board's 8 MB nothing collects: `churnUntilMinor` gives up after 20,000
  allocations, the reference survives having never been at risk, and the probe
  prints OK — a pass that exercises nothing. Hence `wukongSdrSmpSim(n)`, which
  differs from `wukongSdrSmp(n)` in `mainMemSize` alone, and hence the sim's
  `STACKROOT minors >= 1` assertion, which is what makes a resized heap fail
  loudly instead of passing quietly.

  **`SMPGC OK` was NOT reached, at either size, and the heap is not the lever.**

  | heap | cap | wall | result |
  |---|---|---|---|
  | 512 KB | 400M cycles | 1h42m | STACKROOT OK, no `SMPGC` verdict |
  | 256 KB | 1,000M cycles | 4h13m | STACKROOT OK, no `SMPGC` verdict |

  Shrinking the heap 4x did not move it: the second run passed the first run's
  cap and kept going for another 600M cycles. So the 8 publish rounds are NOT
  dominated by heap size the way the tenuring phase is — the item 137
  amplification argument applies to the churn ahead of STACKROOT and was
  predicted, wrongly and twice, to apply to the rounds as well.

  **What the rounds are actually spending 1B cycles on is UNKNOWN, and the run
  cannot say.** `SmpGcTest` prints nothing between the STACKROOT block and its
  final verdict, so a changing PC on both cores is evidence they are executing
  and nothing more; round 2 and round 7 look identical from outside. Two things
  are ruled out and no more: the bounded publisher wait never printed
  `SMPGC STALLED`, and no exception or array-bounds fault fired.

  **Do not record this as "the rounds are merely slow" — that is the untested
  hypothesis, not the finding.** The experiment that would settle it is one
  print per round in `SmpGcTest`, then a short run to measure rounds per 100M
  cycles: a rate makes it a budget question, a stall makes it a defect. The cost
  is that `SmpGcTest` is a SHARED fixture — `JopIhluSim`, `JopGcHaltDeadlockSim`
  and the hardware flows all read its output — so a new line has to be checked
  against their judging before it is added.

  ### Hardware, 2026-09-23 — `wukongSdrSmp 2 75` on the Wukong

  **The first timing-clean SMP + stack-cache bitstream exists**, and the first
  hardware evidence that the combination works at all. `SmpCacheTest` **PASS**
  (T1 array, T2 field, T3 rounds, `JVM exit!`): core 1 runs, its writes are
  visible to core 0, and the `IO_SIGNAL` release works — on the same mechanism
  `SmpGcTest` uses. The SDR path, the arbiter and both cores' stack caches are
  sound at 75 MHz.

  ### MULTI-BANK FLUSH — now covered for TWO banks, 2026-09-24

  Every validation of the stop-the-world flush until now reported
  `spMin 64 spMax 90`. The banks are 3 x 192 words above a 64-word scratch
  area — **bank 0 is 64..255** — so a 90-word stack lives entirely in ONE bank
  and the walk across several dirty banks, which is the actual loop, had never
  run. A single-bank pass proves the mechanism starts, not that it terminates.

  `java/apps/Small/src/test/SmpDeepFlush.java` parks a `Young` object in the
  DEEPEST frame of a recursion and holds it there — the reference exists
  nowhere else, so the collector can only keep it alive by scanning the deep
  stack, and each minor GC must halt core 1 and flush every dirty bank first.

  ```
  core1 parked at sp 303 depth 30 (spans banks 0,1)
  minors 6  scanned sp 64..301  words 1430
  core1 read back magic 1515904751 OK        (= 0x5A5ADEEF)
  SmpDeepFlush OK (two banks; three untested)
  ```

  The collector scanned to 301 and the object survived six collections. **The
  multi-bank walk works for two dirty banks.**

  **UPDATE, same day — THREE BANKS *AND* ROTATION ARE NOW COVERED.**

  ```
  core1 parked at sp 478  (spans banks 0,1,2)   scanned 64..476   OK (three banks, no rotation)
  core1 parked at sp 1171 (3 banks + ROTATION)  scanned 64..1169  OK (three banks + rotation)
  ```

  The second is the one that mattered. The three banks initially cover
  **64..639 as one contiguous window**, so an SP of 1171 PROVES the window
  slid: a rotation evicted and rebased a bank while the stack was dirty. The
  collector still read all 6,638 words and the object parked in the deepest
  frame survived six collections. That is the flush's own claim — *"re-entering
  IDLE between each so a rotation would still win"* — finally exercised.
  Repeated 4 of 5 runs (the fifth was the startup fault below).

  **How, given the depth limit.** Reaching SP past 639 needs ~80 plain frames,
  and 7 attempts at `DEPTH 85` never started core 1 at all. So the frames were
  made BIGGER rather than more numerous: 28 live locals is ~37 words per frame,
  so 30 frames reach 1171. Fewer frames also disturbs the image layout less,
  and it started first try.

  **A correction to the framing that prompted this.** Going from one dirty bank
  to two is the qualitative step — it proves the walk ITERATES and terminates
  rather than firing once. Three banks is one more pass of the same loop. The
  genuinely different case was the rotation interaction, and the earlier note
  here treated "three banks" as the gap. It was not; rotation was.

  **An unexplained anomaly, recorded rather than relied on.** One `DEPTH 55`
  run printed `sp 478 (spans banks 0,1,2)` and then a verdict requiring
  `c1Sp > 639`, with `maxScanSp 874` — two reads of a write-once static
  disagreeing inside one method. Re-reading `c1Sp` at verdict time on the next
  build gave `478 / maxScanSp 476`, self-consistent, and every run since has
  agreed with itself. Not reproduced; not used as evidence.

  ### THE STARTUP FAULT — ISOLATED 2026-09-24: a GC while core 1 is parked

  **A minor GC that runs while core 1 is still parked in the microcode
  `cpux_loop` intermittently stops it EVER starting.**

  | order | started | failed | rate |
  |---|---|---|---|
  | gc-then-release | 12 | **7** | **37 %** |
  | release-then-gc | 17 | **0** | 0 % |

  Fisher one-sided **p = 0.0060**.

  **The experiment had to be paired to mean anything.** This fault's rate
  depends on IMAGE LAYOUT, so compiling one variant per order and comparing
  them confounds the question with the thing under test — an early attempt gave
  8-of-8 against 4-of-5 across two builds, which is worth nothing (p ~ 0.38).
  Both orders are therefore compiled into ONE image and chosen per run from
  `IO_US_CNT`'s low bit, so the arms share a layout exactly and differ only in
  when the collection happens.

  **What this does NOT say.** It is observed only on a stack-cache build, and
  whether a plain SMP build (`ep4cgx150Smp`, `wukongDdr3Smp`) shows it is
  UNTESTED — that would separate "the flush of a parked core" from "the halt of
  a parked core" and needs another bitstream. It is also not defect A: A's
  mechanism was the flush freezing a NON-halted core, and a parked core owns no
  lock, so it IS halted during a gcHalt and is flushed legitimately.

  **THE SIMULATION DOES NOT REPRODUCE IT — three configurations tried.**

  | sim configuration | core 1 started |
  |---|---|
  | `wukongSdrSmpSim` (256 KB heap) | yes |
  | board config (`wukongSdrSmp 2 75`, 8 MB) | yes |
  | board config + `JOP_SIM_XINIT=random`, **9 seeds** | yes, all 9 |

  This is not a matter of re-rolling. The simulation is DETERMINISTIC with
  X-state zeroed — two runs of the defect-B chase both froze at exactly cycle
  9,084,330 — so repeating a configuration returns the same answer. Reproducing
  an intermittent HARDWARE fault in a deterministic simulator means finding the
  configuration that lands on the failing side, not rolling again.

  **The X-state hypothesis is NOT yet excluded, and 0-of-3 does not exclude
  it.** A fault that is intermittent on silicon and absent from a zeroed sim is
  the signature of a register read before it is written — which is
  [item 45](#item-45), and which `JopSimDefaults` anticipates: *"randomised
  state that can stop the machine booting is worth fixing on its own merits"*.
  At the hardware rate of 37 %, P(0 failures in 9 seeds) = **0.025**, so after
  nine seeds the X-state hypothesis is SUBSTANTIALLY WEAKENED — unreset state
  is unlikely to be the cause. Note the contrast with defect B, which the
  simulator reproduced on the FIRST attempt at 9.08M cycles: this fault behaves
  differently in kind, not merely in degree.

  **Two sim-only switches exist for this hunt**, both on `FORCE_GC_FIRST` in
  `SmpDeepFlush`, false for hardware: it pins the failing gc-then-release order
  (in sim `IO_US_CNT` is deterministic, so the per-run coin flip would pick one
  arm forever) and it shortens core 0's give-up spin from 400 passes to 12 --
  40M spin iterations cost under two seconds on the board and HOURS in
  Verilator, so a failing sim run would otherwise never finish.

  **THE NO-STACK-CACHE CONTROL WAS TRIED AND IS INCONCLUSIVE (2026-09-25).**
  `wukongSmp 2` — DDR3, two cores, `effectiveUseStackCache=false`, MET
  +0.647 ns — was built as the discriminator between "the FLUSH of a parked
  core" and "the HALT of a parked core". It cannot answer the question:

  - **A stack-depth constraint had to be removed first.** The rotation test's
    wide frames need ~1171 words, which only fit because the stack cache has an
    8192-word spill region; a build WITHOUT one has the 256-word stack RAM, so
    all 12 first runs failed with "stuck mid-recursion" in BOTH arms — an
    overflow, not the fault. `DEPTH 4` (sp ~241) fits both.
  - **At `DEPTH 4` the fault still reproduces on the stack-cache build**:
    3 of 6 gc-then-release failed, 0 of 7 release-then-gc. Consistent with the
    p = 0.006 result at a different depth, so the shallower probe is valid.
  - **But the control build fails uniformly for a DIFFERENT reason**: 13 of 13,
    both arms equally, reporting *"reached the BOTTOM but never published"*.
    Core 0 sees `c1Mark = 0`, so statics DO propagate; it never sees `ready`,
    set four statements later, with `new Young()` in between. Core 1 stalls at
    its FIRST ALLOCATION.
  - **The build is not simply broken**: `SmpCacheTest` PASSES 3 of 3 on it
    (T1 array, T2 field, T3 rounds), so core 1 runs and cross-core statics
    work.

  Uniform failure in both arms cannot discriminate an order-dependent fault, so
  this is recorded as inconclusive, not as evidence for either side. Note also
  that `wukongSmp` at TWO cores is outside the validated set — Wukong DDR3 SMP
  is validated at 4/6/8 — so the allocation stall may be its own defect.

  ### THE CONTROL ANSWERED IT — the STACK CACHE is implicated, 2026-09-26

  `ep4cgx150Smp 2 60` — SDR, **no stack cache** (the board flag is false), no
  spill region, no flush, timing clean (+1.895 ns worst corner), and on a board
  validated at 1/4/8/12 cores. Same app, same paired A/B, `DEPTH 2`:

  | build | gc-then-release | release-then-gc |
  |---|---|---|
  | **SDR + stack cache** (Wukong) | **5 failed of 6** | 0 failed of 6 |
  | **no stack cache** (EP4CGX150) | **0 failed of 9** | 0 failed of 7 |

  Fisher one-sided on the gc-first arms, **p = 0.0020**.

  **So the startup fault is the FLUSH of a parked core, not the HALT of one.**
  A build with no flush at all shows zero failures in exactly the arm where the
  stack-cache build fails 83 % of the time.

  **This contradicts the reasoning behind the fix.** Post-fix
  `gcFlushReq = gcHaltActive && halted`, and a core parked in the microcode
  `cpux_loop` owns no lock, so it IS halted and therefore IS flushed —
  legitimately, by the new rule. Flushing a HALTED core was assumed safe. It is
  not, when that core is parked in microcode rather than in Java. The fix
  closed the case where the core was never halted; this is the case where it
  is.

  **A FIRST HYPOTHESIS HERE WAS WRONG, and the reason is worth keeping.** It
  proposed that the `extStall` freeze lands on the boot loop's `IO_SIGNAL` read
  and the sampled value is lost. **A held level cannot be missed that way** —
  lose one sample and the next poll picks it up, so nothing about it explains a
  PERMANENT failure. And the failure is permanent: core 1 never starts, long
  after core 0's collections have finished. The observation refutes it.

  **THE BETTER HYPOTHESIS: THE FLUSH FSM HANGS.** `extStall := stackRotBusy`
  freezes the fetch PC and IR for as long as `rotBusy` is high. If the flush
  enters `FLUSH_WAIT` and `dmaDone` never arrives, `rotState` never returns to
  `IDLE`, `rotBusy` stays high, and the core is frozen FOREVER — regardless of
  `gcFlushReq` dropping when the GC ends. That fits every observation:
  permanent, intermittent (a race on DMA issue/completion), requires the stack
  cache (p = 0.002), and requires a GC while the core is parked (p = 0.006).

  **This is a loose end left open by defect B's own diagnosis**, which recorded:
  *"NOT YET DISTINGUISHED: whether core 1 is livelocking (IDLE -> FLUSH -> IDLE,
  re-dirtying between passes) or stuck in `FLUSH_WAIT` with a `dmaDone` that
  never arrives."* The sim showed `ROTBUSY=TRUE` with the PC pinned — the same
  signature inferred here. If the real defect is that the flush FSM CAN HANG,
  then `&& halted` did not repair it: it removed one TRIGGER (flushing a
  running lock owner) and a parked core is the trigger that remains. One story
  covers both, and the fix is incomplete rather than wrong.

  **BUILT, AND IT EXONERATES THE FSM IN ISOLATION** —
  `jop.pipeline.StackCacheFlushTest`, 4 tests, all passing in ~4 seconds with
  no board:

  | test | covers |
  |---|---|
  | every dirty-bank combination | all 7 non-empty subsets of the 3 banks |
  | phase sweep | 40 alignments of `gcFlushReq` against the write stream |
  | writes across the flush | the LIVELOCK arm — does not happen |
  | memory stalls mid-transfer | 8 stall depths — the handshake survives |

  So the flush walk TERMINATES: with several dirty banks, at any request phase,
  with the stack still being written, and with the command channel starved.
  That settles defect B's undecided question — livelock versus stuck
  `FLUSH_WAIT` — in favour of NEITHER, at this level, and it weakens the
  hypothesis above rather than confirming it. Worth more than a confirmation
  would have been: seconds and no hardware, against a 37 %-of-the-time board
  reproduction.

  **What the testbench does NOT model is now the suspect.** Its DMA owns a
  PRIVATE single-cycle RAM; the real one shares the cluster ARBITER with the
  other core's traffic and is backed by SDRAM. Starving the command channel did
  not break it, but arbitration is not back-pressure — a response lost or
  misrouted under contention would be a different failure, and the arbiter is
  where items 5 and 31 already say the design is under most stress.

  **Two corrections made while building it**, both of which would have made the
  test lie about its own coverage: `dirAddr` is ramWidth = 8 bits ("Direct RAM
  address from decode (scratch only)"), so the first version could only ever
  dirty BANK 0 while claiming three — real multi-bank coverage needs the AR
  path (`din -> A -> AR`, `selWra = 5`), which is `spWidth` wide; and Verilator
  rejects an instance named `stack` as a C++ reserved word, which is presumably
  why `JopPipeline` calls it `stackStg`.

  **Three measurement errors were made getting here, all mine:** `DEPTH 4` was
  chosen as "241 < 256" and is actually sp 261 against an `spOv` threshold of
  **239** (`(1 << ramWidth) - 1 - 16` — the 16-word margin exists so the
  overflow handler can run), so the first two control attempts measured STACK
  OVERFLOW, not the fault; `make smp-program` re-enters the BUILD, so a loop
  around it re-ran `quartus_map` and a 120 s timeout left the board
  unprogrammed ("FPGA not responding"), where programming the `.sof` directly
  takes 9 s; and `pkill -f` matched its own command line and killed the shell.

  **Also found, incidentally:** `ep4cgx150Smp 2` at its DEFAULT 80 MHz misses
  the Slow 1200mV 100C corner by **-0.155 ns**. The board Makefile leaves
  `MHZ` empty, so a plain `make smp CORES=2` produces it. Not a regression —
  the validated points are 1/4/8/12 cores at 60/60/50/36 MHz, and two cores at
  80 was never among them — but it is an untested default that reads as
  validated. 60 MHz closes with +1.895 ns.

  **THE DEPTH LIMIT REMAINS, and not for want of trying.** Past roughly
  `DEPTH 30` core 1 intermittently never reaches `main()` at all — 3 of 5 runs
  at depth 30, 3 of 4 at depth 50 — while `DEPTH=0` always starts and
  `SmpHangProbe` always starts on the same bitstream.

  **This is NOT defect A returning.** A's mechanism is fixed and `SmpGcTest`
  shows 0 in 44. And it cannot be the recursion: `c1Main` is written by the
  FIRST statement of `main`, before any recursion, so code that runs later
  cannot prevent `main` being reached. What changes with `DEPTH` is the IMAGE
  LAYOUT — which puts this with the method-cache placement fault (the probe
  freeze), not with the flush. Unexplained, and it is what blocks SP > 448.

  Two corrections worth keeping: the failure was called "deterministic" twice
  before enough runs existed to say so — it is intermittent at every depth
  tried. And the first version of this test reported the failure with `wrInt`,
  which allocates, so it truncated mid-print inside a GC — indistinguishable
  from the bug it was looking for. The failure path is fixed strings only now.

  ### DEFECT A WAS THE SAME BUG — fixed by the same line, 2026-09-24

  A and B looked unrelated: B was a deterministic stall mid-run, A an
  intermittent failure where core 1 never reached `main()` at all
  (`mainSeen 0 pubStep 0`). They are one defect at two different times.

  **The mechanism.** `SmpGcTest` prints `tenuring` and then
  `minors after tenuring 2` — core 0 runs TWO MINOR GCs while core 1 is still
  parked in the microcode `cpux_loop` waiting for `IO_SIGNAL`. A parked core is
  spinning in microcode, NOT `halted` by the lock unit. So pre-fix it received
  `gcFlushReq` exactly like a draining lock owner, and the same non-completing
  flush froze it through `extStall` — permanently, before it ever left the boot
  loop. That is precisely `mainSeen 0`.

  **Measured, with the fix as the only variable.** The 2 Mbaud bitstream had
  not been rebuilt, so the pre-fix binary was still on disk and could be run
  against a rebuilt one at the same geometry and the same baud:

  | arm | defect A |
  |---|---|
  | pre-fix, 2 Mbaud | **5 of 25** |
  | post-fix, 2 Mbaud | **0 of 13** |
  | pooled pre-fix (both bauds) | **6 of 45** |
  | pooled post-fix | **0 of 44** |

  Fisher one-sided **p = 0.014**.

  This also retires the idea that A was baud-linked. The earlier 3-of-12 at
  2 Mbaud against 1-of-20 at 1 Mbaud was recorded as suggestive-but-not-claimed
  (p ~ 0.13); it was sampling noise on a defect whose real driver is whether a
  boot-time GC catches core 1 in the loop.

  ### FIXED 2026-09-24 — `SMPGC OK` on hardware, 6 of 6, and in simulation

  **One line.** `Sys.scala`:

  ```scala
  - io.gcFlushReq := io.syncIn.gcHaltActive
  + io.gcFlushReq := io.syncIn.gcHaltActive && io.syncIn.halted
  ```

  Flush only a core that has ACTUALLY STOPPED. The lock-owner exemption then
  works as [item 158](#item-158) designed it: the owner drains — finishes its
  critical section and releases the lock — *then* halts, and only then is its
  stack cache flushed, at which point nothing can dirty a bank and the flush
  completes. `othersHalted` goes true and the collector proceeds.

  | | before | after |
  |---|---|---|
  | simulation | stalled at `R0` | **`SMPGC OK`**, 13.3M cycles, 3m34s |
  | hardware | stalled at `R0`, 9 of 9 | **`SMPGC OK`, 6 of 6** |
  | `lost` / `haltLeak` | — | **0 / 0**, all 48 round-reports |
  | `sbt test` | 680/680 | 680/680 |
  | timing | MET +0.146 ns | MET **+0.456 ns** |

  `haltLeak 0` is item 158's own metric — no mutator advanced during a
  stop-the-world — so the halt is now both SOUND and TERMINATING. Before this
  it could only be one or the other: honouring the exemption meant a mutator
  ran during the collection, and freezing the owner meant the collection never
  finished.

  **This is the first complete `SmpGcTest` on SMP + stack cache, anywhere** —
  8 publish rounds, `minors 10 verified 192 errors 0`, on the board.

  **Why it took a simulation to see.** The exemption (`Ihlu`), the flush
  (`StackStage`) and the freeze (`JopPipeline`'s
  `extStall := stackRotBusy`) are each correct alone and live in three
  different files; the bug exists only at their intersection. And the flush's
  own comment ASSERTED the property that was false — "Nothing can dirty a bank
  meanwhile, the core is halted" — so reading the code confirmed the wrong
  thing. Only the RTL state at the freeze separated them.

  ### ROOT CAUSE of defect B, found in the RTL 2026-09-23

  **The stop-the-world flush is requested of a core that was never halted, and
  a lock owner is exactly such a core.**

  `JopSmpStackCacheSdramSim` reproduces the hardware hang — same phases, same
  `STACKROOT minors 6`, then a stall at `R0` — at only **9.08M cycles**, about
  2.5 minutes. With a PC-freeze detector reading the terms that actually stall
  the pipe:

  ```
  *** CORE PC FROZEN at cycle 9,084,330 ***
    core 0: pc=02c4  gcHaltReg=TRUE   HALTED=false bsy=false ROTBUSY=false
    core 1: pc=0207  gcHaltReg=false  HALTED=false bsy=true  ROTBUSY=TRUE
  ```

  Core 0's PC keeps moving for another 25M cycles, so it is not wedged — it is
  the collector, spinning on `IO_GC_HALTED`. Core 1's PC has not moved in 2M
  cycles.

  **THE CHAIN, every link observed:**

  1. Core 1 holds a lock, so `Ihlu` EXEMPTS it from `gcHalt` --
     `halted := lockWait || (gcHaltFromOthers && !isLockOwner)`. Deliberate,
     and [item 158](#item-158) documents it.
  2. Core 0 asserts `gcHalt` to collect.
  3. `Sys.scala` drives `io.gcFlushReq := io.syncIn.gcHaltActive`, so core 1's
     stack cache is told to flush **even though core 1 was never halted**.
  4. The flush does not complete; `stackRotBusy` stays high; and
     `JopPipeline.scala:204` `fetch.io.extStall := stackRotBusy` is the ONLY
     term that freezes the fetch PC. Hence a frozen PC with `pcwait=false`.
  5. Core 0 waits forever for `othersHalted`, which since `6249099` means
     "halted AND flushed".

  **The code states the assumption it violates.** `StackStage.scala`, in the
  flush trigger this item added:

  > *"Lowest dirty bank first; one per pass, re-entering IDLE between each so a
  > rotation would still win if one were somehow needed. **Nothing can dirty a
  > bank meanwhile -- the core is halted.**"*

  A lock owner is not halted. The exemption and the flush were each correct in
  isolation and were never considered together.

  **NOT YET DISTINGUISHED:** whether core 1 is livelocking (IDLE -> FLUSH ->
  IDLE, re-dirtying between passes) or stuck in `FLUSH_WAIT` with a `dmaDone`
  that never arrives. A PC pinned at exactly `0x0207` for 2M cycles with
  ROTBUSY continuously high favours the second, since a livelock would advance
  an instruction per pass — but `rotState` sits in a nested scope and was not
  sampled, so this is inference.

  **It also explains the method-cache dead end**: no geometry fixed B because B
  was never a method-cache problem. That result belongs to the probe's freeze,
  which is a different fault.

  ### Chased 2026-09-23 — it is NOT where it looked, and STACKROOT PASSES

  **THE STACK-CACHE WORK IS HARDWARE-VALIDATED.** With core 0's spin bounded so
  a failure yields a number instead of silence, `SmpGcTest` on the board prints

  ```
  STACKROOT: ready 1 after 0 spins
  STACKROOT: churn done, minors 6
  STACKROOT minors 6 magic 1515851775 OK (other core's stack IS scanned)
    lastYoung 488200 probeHandle 488200 MATCH spMin 64 spMax 90
  core0 after: ptr 1887895 ... PTR-AGREE
  ```

  Five of six runs. `MATCH` on hardware means the collector read the words core
  1's flush actually wrote — the same verdict the simulation gave, now on the
  real SDRAM at 75 MHz.

  **`ready … after 0 spins` disproves the original reading.** Core 1 had already
  published before core 0 even entered the loop, so the un-instrumented version
  was never stuck at `while (stackProbeReady == 0)`. The silence after the
  `arrays:` line was the run getting FURTHER than its output showed.

  **The remaining hang is in PUBLISH ROUND 0**, and only that. A per-round
  marker prints `R0` and then nothing — the stack probe completes, the rounds
  begin, and round 0 does not finish. The rounds are also what never completed
  in 1,000M simulated cycles, and hardware is ~1500x faster, so the earlier
  reading of that as a mere budget limit is WRONG: it is a real hang, in both
  vehicles, specific to SMP + stack cache (`SMPGC OK` is recorded on
  `ep4cgx150Smp` and `wukongDdr3Smp`).

  **It is INTERMITTENT and layout-sensitive.** One run in six failed earlier,
  at `STACKROOT ABANDONED (core 1 never published)` — and the only difference
  from its neighbours was a print inside the LATER rounds loop, which moves
  code and therefore method-cache behaviour. So core 1 sometimes fails to make
  progress at all. `publisher()` now writes `pubStep[id]` 11..15 through its
  prologue so the next occurrence says whether core 1 never ran (0), died in
  the allocation (11), or got as far as publishing (15).

  ### Soaked 2026-09-23 — TWO defects, and the UART was a third

  Twelve runs at 2 Mbaud, eight more at 1 Mbaud, each a fresh program +
  download. The single "hang" is really three independent faults:

  **A — CORE 1 NEVER STARTS, 3 of 12 (2 Mbaud) and 1 of 8 (1 Mbaud). FIXED
  2026-09-24 — same one-line cause as B, see above.** The run
  reports `STACKROOT ABANDONED, core1 pubStep 0` and exits cleanly. `pubStep`
  is set to 11 by the FIRST statement of `publisher()`, so **0 means core 1
  never entered it at all** — not that it died allocating (11) or before
  publishing (12-14). This is a core-start or `IO_SIGNAL`-release failure and
  has nothing to do with the GC or the stack cache. It survives the baud change,
  so it is not a garbled reading. It is also what made the original hang look
  intermittent.

  **B — PUBLISH ROUND 0 HANGS, 9 of 9 and 7 of 7.** Whenever core 1 DOES start,
  STACKROOT passes (`minors 6`, `MATCH`) and then `R0` prints and `R1` never
  does. Deterministic, at both baud rates. The apparent intermittency was
  entirely defect A.

  **C — THE UART CORRUPTION IS THE FRACTIONAL BAUD DIVIDER, confirmed.** The
  loopback jig had cleared the CH340 and the physical path; this settles where
  it actually is:

  | baud | divider at 75 MHz | perfectly-formed verdict lines |
  |---|---|---|
  | 2 Mbaud | **37.5 — fractional** | **3 of 9 (33 %)** |
  | 1 Mbaud | **75.0 — integer** | **7 of 7 (100 %)** |

  Same design, same board, same app, one number changed. `UartBaudTick` has
  been fractional since 2026-08-18 and 37.5 is exact in AVERAGE RATE, but
  average rate is not per-bit edge placement, and a 2 Mbaud receiver has no
  margin to absorb the difference. This affects ANY board running a non-integer
  divider, not just this one, and it silently corrupts the evidence every
  hardware result is read from. `JopTopVerilog <preset> baud=<n>`
  (`BaudOverride`) exists now so a rate can be changed without a new preset.
  The 1 Mbaud build closes timing too: MET +0.146 ns.

  ### Bisected 2026-09-23 — B reproduces on a CROSS-GENERATION STORE, and is layout-sensitive

  `SmpHangProbe` was walked step by step towards `SmpGcTest`'s round 0, on the
  same bitstream, no new RTL. Each step PASSED until the last:

  | step | core 1 does | result |
  |---|---|---|
  | 1 | start, allocate one object, publish | pass |
  | 2 | + a tenured live set exists | pass |
  | 3 | + core 0 runs a minor GC while core 1 is LIVE | pass |
  | 4 | + core 1 allocates hard, so ITS GC halts core 0 | pass |
  | 5 | + BOTH cores allocate, so either may collect | pass |
  | 6 | + each object stored into a TENURED holder | **FROZE** |

  Step 6's only change is `holders[slot].ref = y` — an old->young reference,
  i.e. the hardware card-marking barrier. Core 1 froze at 6,415 allocations and
  never advanced again through 29 further windows, while **core 0 kept
  running**. So B is not a mutual deadlock: core 1 alone stops.

  Steps 3, 4 and 5 are worth keeping in mind because of what they RULE OUT: a
  collection halting a live core, in EITHER direction, and two cores collecting
  concurrently, all work. The flush-on-halt mechanism this item added is not
  the fault.

  **AND THEN IT STOPPED REPRODUCING.** Adding one more static increment, to
  separate "the allocation survived" from "the barrier survived", made it run
  clean — 2 runs, then 6 more, 30/30 windows each, zero freezes. The counters
  also show the store keeping pace with the allocation (`7227/7235`), so the
  barrier is not slow when it runs at all.

  So B is TIMING- OR LAYOUT-SENSITIVE, exactly like defect A, and one static
  increment is enough to move it. That is a strong hint the two share a root
  cause, and the shape — behaviour changing with code PLACEMENT — points at the
  method cache (item 53's territory) rather than at the collector. UNTESTED.

  ### THE METHOD CACHE CONTROLS IT — 2026-09-23, byte-identical software

  The step-6 freeze is DETERMINISTIC on a given build: 8 of 9 valid runs froze
  at *exactly* 6,415 allocations. Not a timing race — a race varies. So the
  geometry could be compared properly:

  | method cache | froze | valid runs |
  |---|---|---|
  | **13/6** (8 KB, 64 blocks — the default) | **8** | 9, always at 6,415 |
  | **14/5** (16 KB, 32 blocks) | **0** | 9 |

  **The `.jop` was byte-identical across both arms** — md5
  `572cd5765b2c8bd0c505e7626bafadac`, verified before the test. That matters
  because changing `mcache=` also changes `METHOD_MAX_SIZE` in `Const.java` and
  so RELINKS the image: had each arm run its own build, a moved freeze point
  could have been the layout rather than the hardware. An image built for an
  8 KB cache runs safely on a 16 KB one, so the same bytes ran on both. Fisher
  exact p ~ 0.0004.

  **The full matrix, all four geometries, same image throughout:**

  | geometry | size | blocks | froze |
  |---|---|---|---|
  | **13/6** | 8 KB | 64 | **8 of 9** |
  | 13/5 | 8 KB | 32 | 0 of 6 |
  | 14/5 | 16 KB | 32 | 0 of 9 |
  | 14/6 | 16 KB | **64** | 0 of 6 |

  **ONLY the default pairing fails, and neither axis explains it.** Not block
  count — 14/6 carries the same 64 blocks and is clean. Not capacity — 13/5
  carries the same 8 KB and is clean. So the "block COUNT beats size" framing
  from item 53 does NOT apply here, and the guess that it would was wrong. What
  is left is a PLACEMENT interaction: this image's method layout collides in an
  8 KB/64-block cache specifically, and any of the three other geometries
  happens to avoid it.

  **AND IT IS PROBABLY NOT THE SAME FAULT AS SmpGcTest's ROUND 0.** `SmpGcTest`
  was run on the 14/5 bitstream — the geometry that fixes the probe entirely —
  and it still hangs at `R0`, with no STALL report and no `JVM exit!`. Same
  image, same hardware that cures the probe. So the probe's freeze should NOT
  be recorded as a reproduction of B; it is a THIRD phenomenon with similar
  symptoms (core 1 stops, core 0 continues, a cross-generation store required).
  An earlier note here called it a reproduction. That was premature.

  A different program has a different method layout, so a geometry that rescues
  one need not rescue the other — which is consistent with both being
  placement-sensitive without being the same defect.

  **This also explains the Heisenbug.** Every attempt to instrument the app
  hid the freeze — a static increment, a read of `IO_GC_HALTED`, anything.
  That is what a method-cache-placement dependency looks like from the source
  level, and it is why further app-side instrumentation is the wrong tool
  here. The next evidence has to come from the RTL side.

  **Do not read "step 6 froze" as a solved diagnosis.** What is established is
  that a cross-generation store from core 1 can freeze it on this build, and
  that a trivial code-layout change hides it. The reproduction is in
  `java/apps/Small/src/test/SmpHangProbe.java` and is one edit away (move the
  `c1Allocs++` back below the store and delete `c1Stores`).

  **What ruled out the obvious explanations** — `SmpHangProbe`
  (`java/apps/Small/src/test/SmpHangProbe.java`), a bisect vehicle that
  reproduces SmpGcTest's prologue step by step on the SAME bitstream, no new
  RTL. It passes with: core 1 started and allocating; the tenured live set in
  place; and a minor GC running while core 1 is LIVE with dirty stack-cache
  banks. That last one matters — it is the flush-on-halt deadlock hypothesis,
  and it does not reproduce. The mechanism works.

  ---

  **ORIGINAL READING, kept because the reasoning shaped the search and the
  first two observations still stand:**

  **`SmpGcTest` HANGS, reproducibly, twice at the same line.** Core 0 gets as
  far as

  ```
  SmpGcTest: minors after tenuring 2
  layout: cardShift 5 nurseryBase 1888129
  arrays: liveTick 539432 ... holders 539344 len 2
  ```

  and then spins forever on `while (stackProbeReady == 0)`, the flag core 1
  sets five statements after being released. **The cause is NOT isolated.**
  What `SmpCacheTest` rules out is core 1 being dead and cross-core visibility
  being broken; what is left is everything `SmpGcTest` does that it does not —
  which is the GC.

  **A HYPOTHESIS, and it is only that.** Core 1 is released, runs, and dirties
  stack-cache banks. This item's own fix redefined `othersHalted` to mean
  "halted AND flushed", with the flush triggered by `gcHaltActive`. If halting
  a core stalls the path its flush DMA needs, the flush cannot complete and the
  collector waits forever for a core that can never report flushed. That would
  deadlock exactly here: after core 1 starts, at the first GC interaction.
  Nothing has tested it.

  **The simulation could not have caught it**, which is the coverage gap
  recorded above: `spMin 64 spMax 90` means core 1's stack sat entirely in the
  ACTIVE bank, the shallowest case, so a multi-bank flush never ran.

  **NEXT STEP — give core 1 a console.** Only core 0 has a UART, which is why
  `NCoreHelloWorld` was useless as a control (its core 1 only toggles a
  watchdog, a pin, invisible over UART) and why the hang cannot be localised
  from core 0's output alone. Two mechanisms already exist and want joining up:

  - `JopTop` emits `jp1_txd` (per-core TX) and `jp1_wd` (per-core watchdog bit)
    whenever `sys.hasPerCoreUart` — i.e. when any core above 0 carries a Uart
    device in `perCoreConfigs`. No RTL work needed, a preset and an XDC pin.
  - The board's on-board Pico 2 W — the same device as the dirtyJtag probe,
    serial `0B383D0435D957EC` — exposes TWO CDCs on the J11 header:
    `wukong-pico-0` = Pico uart0, J11.4/.3 -> GP13/GP12, **verified on hardware
    2026-08-23**; `wukong-pico-1` = Pico uart1, J11.2/.1 -> GP5/GP4, still
    unverified. Core 0 can stay on the CH340N at E3/F3, so all four J11 pins
    are free.

  **THE PIN PATH IS FULLY DETERMINED — do not re-derive it.** `Board.scala`
  already carries `"J11" -> Map(1 -> "H4", 2 -> "F4", 3 -> "A4", 4 -> "A5")`
  and a `PICO_UART1` device on `J11:2`/`J11:1`, and the rig wiring was
  CONFIRMED against photographs of the board on 2026-09-23: Pico physical pins
  6/7/16/17 = GP4/GP5/GP12/GP13 land on J11.1/.2/.3/.4, exactly as the comment
  at `Board.scala:785-788` says. So:

  ```
  jp1_txd[1] -> FPGA A5 -> J11.4 -> Pico GP13 (UART0 RX) -> CDC0 -> /dev/ttyACM4
  ```

  The Pico's RX is the target because the FPGA is transmitting; GP12/GP13 are
  UART0 and GP4/GP5 are UART1, which is what makes two simultaneous consoles
  possible at all. Remaining work is a `perCoreConfigs` entry giving core 1 a
  Uart (that alone makes `jp1_txd`/`jp1_wd` appear) and one XDC pin.

  **BOTH J11 CHANNELS ARE NOW VERIFIED, and the header is confirmed
  electrically (2026-09-23).** The `wukong-uart-loopback` bring-up jig — which
  removes the FPGA design from the question entirely, RX wired straight back to
  TX — echoes cleanly on the CH340 control, on `wukong-pico-0` (CDC0, uart0)
  AND on `wukong-pico-1` (CDC1, uart1), at 115200 and at 2 Mbaud. The Pico's
  firmware bridges both CDCs, so core 1 may use either.

  The jig loops FOUR candidate pairs at once — J10's G8/G7 and G5/D5 as well as
  J11's A5/A4 and F4/H4 — precisely because its author could not tell which
  header the Pico was jumpered to, and an echo with all four looped does not
  say which one carried it. Rebuilt with the J10 pairs driven to a CONSTANT so
  they cannot echo, both CDCs still echoed: the path is J11. That is an
  electrical answer rather than a reading of the board photos, and it agrees
  with them and with `Board.scala`'s connector map.

  This matters more than it looks, because the channel could NOT have been
  fixed had it been dead: the Debug Probe is attached to the OTHER Pico, so the
  Wukong's Pico 2 W cannot be reflashed over SWD (2026-09-23). Its firmware is
  whatever it is. Settling that with a three-assign jig rather than discovering
  it through a failed 25-minute synthesis is exactly why bring-up jigs are kept
  independent of the build system.

  Same reason the watchdog route is out: `jp1_wd[1]` on a spare J11 pin would
  need Pico firmware to sample a GPIO and report it. The UART reuses a bridge
  that already works and needs no firmware change.

  **Have core 1 print a marker as its FIRST action**, before any allocation.
  Then a first line followed by silence means the channel works and core 1 died
  later; total silence means something earlier. Even on a verified link that
  removes the "is it the core or the channel?" ambiguity from the result.

  With core 1 printing, "did it reach the allocation" stops being inference.

  **Also observed: UART corruption at 2 Mbaud, mid-line — and the first guess
  was WRONG.** Two runs mangled different characters of the same line
  (`pubStep` came back as `pebStp`, then `tubSep`), which was put down to the
  CH340. The loopback jig clears the adapter: 2,840 bytes at 2 Mbaud, zero
  differing, on all three channels with the FPGA as a bare wire.

  That does NOT exonerate the design — it NARROWS THE SUSPECT TO IT. The jig's
  bits are generated by the host's own CH340 and received by the same CH340, so
  it proves the path and the adapter and never exercises JOP's UART
  TRANSMITTER, which is what produced the mangled characters. The arithmetic is
  suggestive:

  | build | clock | 2 Mbaud divider | observed |
  |---|---|---|---|
  | Wukong DDR3 | 100 MHz | 50.0 — INTEGER | `DoAll` 66/66 clean |
  | this SMP SDR | 75 MHz | **37.5 — FRACTIONAL** | mid-line corruption |

  `UartBaudTick` has been fractional since 2026-08-18, and 37.5 is exact in
  AVERAGE RATE — but average rate is not per-bit edge placement. A divider
  alternating 37/38 clocks puts each edge up to half a clock from nominal, and
  a receiver sampling mid-bit at 2 Mbaud has little margin to give. UNTESTED:
  the check is a chatty app at a baud whose divider is an INTEGER at 75 MHz
  (1 Mbaud is exactly 75.0). If the corruption vanishes there, the fractional
  path is implicated. It matters because a corrupted capture can garble the
  verdict line itself — `judge_soak` already knows a capture can be corrupt in the MIDDLE,
  not only at the end, and a single mangled verdict must be read as
  inconclusive rather than as a result.
- **Spill region unchecked against the 16-bit virtual SP.**
  `stackRegionWordsPerCore = 8192` against a hardware range of 65,472; the only
  guard (`JopCoreConfig.scala:437-438`) checks `> 0`. Past SP 8256 the lowest
  core's spill address wraps to word 0 and overwrites the image header.
- **Victim bank chosen by index, not address** (`StackStage.scala:697-702`,
  `(activeBankIdx + 2) % 3`), leaving a 192-word non-resident hole between two
  resident banks after the first rotation.
- ~~**`spOv` is dangling.**~~ **FIXED 2026-09-15.** It was driven by
  `StackStage` and read by nothing outside `JopPipelineTestRom`, so `EXC_SPOV`
  was never raised in any configuration and `JVMHelp`'s recovery was dead code.
  Now routed `StackStage -> JopPipeline -> JopCore -> Sys`, which raises
  `EXC_SPOV` on its rising edge (sticky level, so an edge; placed after the
  write decode so a hardware overflow wins a same-cycle software write).

  RED -> GREEN on `jvm.DeepAll` in the non-cache BRAM sim:

  ```
  before   DeepRecursion                             <- then 60M cycles of nothing
  after    DeepRecursion Uncaught exception: StackOverflowError
  ```

  **And the recovery is real, contrary to the "EXC_SPOV can do nothing" worry**:
  `JVMHelp.except()` resets SP to `Const.STACK_OFF` BEFORE handling, so the
  handler is not asked to run on a full stack — which is what the 16-word margin
  in `stackOverflowThreshold = (1 << ramWidth) - 1 - 16` is for. That code had
  never executed.

- ~~**Spill region unchecked against the 16-bit virtual SP.**~~ **FIXED
  2026-09-15**, by the same mechanism. `spOv` was computed only in the
  single-RAM branch, so a CACHED stack had no limit at all: past its region a
  core's spill address runs into the next core's (bases are carved downward,
  `memWords - (cpuId+1)*words`) or off the end of memory for core 0 — silently,
  because a spill is just a DMA write. `StackCacheConfig` now carries
  `spillWords` from `stackRegionWordsPerCore`, and the cached branch faults at
  `scratchSize + spillWords - 16`, the same margin the single-RAM threshold
  leaves. `spillWords = 0` (unbounded) only when `spillBaseAddrOverride` supplies
  a base whose extent the config cannot know.
- **DDR2 reserves 8192 words/core for a stack cache it never enables**
  (`JopTop.scala:502-505` vs `:515`) — the A-E115FB loses 32 KB of heap for
  nothing. **AND SO DOES MULTI-CORE DDR3, which is worse and IS testable**
  (2026-09-15). The reservation is unconditional for `isDdr3 || isDdr2`, while
  the enable is `(isDdr3 && cpuCnt == 1) || (isSdr && board.useStackCache)`:

  | config | reserves | enables | wasted |
  |---|---|---|---|
  | DDR2 A-E115FB | 8192 | no | 32 KB |
  | DDR3 1 core | 8192 | yes | none |
  | **DDR3 N cores** | **8192 × N** | **no** | **N × 32 KB** |

  `wukongDdr3Smp-6` loses **192 KB** of heap; an 8-core build 256 KB.

  **FIXED 2026-09-24**, by the prescription this note gave itself — the DDR
  branch now carries the same predicate as the enable:

  ```scala
  stackRegionWordsPerCore = if (effectiveUseStackCache(sys)) 8192 else 0
  ```

  | cores | usable words before | after | recovered |
  |---|---|---|---|
  | 4 | 67,076,096 | 67,108,864 | **128 KB** |
  | 6 | 67,059,712 | 67,108,864 | **192 KB** |
  | 8 | 67,043,328 | 67,108,864 | **256 KB** |

  Confirmed in the GENERATED RTL, not by arithmetic: `wukongDdr3Smp 4` now
  emits `32'h04000000` (67,108,864 words) for `IO_MEM_SIZE`, and the reserved
  value `0x03FF8000` appears nowhere in it.

  RED-PROVED first: `StackSpillGeometryTest` gained `wukongDdr3Smp 4` and
  `wukongDdr3Smp 8` plus an assertion that a config WITHOUT a stack cache
  reserves nothing, and failed with *"wukongDdr3Smp 4 has no stack cache, but
  Const carries base=0 words=8192"*. The preset list had only single-core DDR3
  before, which is why the guard written earlier in the day did not catch this.
  `sbt test` 680/680.

  **The DDR2 half is fixed by the same line but CANNOT be verified**: the
  A-E115FB is powered off ([item 148](#item-148)). `effectiveUseStackCache` is
  false for DDR2 entirely, so its 32 KB comes back too — recorded as
  fixed-but-unverified, not folded into the tested claim.

  **Same class as the spill-base defect** found at the start of the same day:
  one predicate written twice, the copies free to disagree. Both now resolve
  through `builtCoreConfig`.
  **SDR is clean** — that branch gates the reservation on `board.useStackCache`,
  the same predicate as the enable, so the two cannot disagree. The EP4CGX150
  reserves nothing (`useStackCache = true` appears once in `Board.scala`, on
  `WukongXC7A100T`). So this is not "the reservation is wrong": one branch of
  the same `if` gates it and the other does not. Fix by giving the DDR branch
  the same predicate; verifiable on Wukong SMP by watching `GC.freeMemory()`
  rise by N × 32 KB.

---

**2026-09-15 — MEASURED, and the framing above is wrong in two ways.**

**1. It is a REGRESSION, not an absent feature.**
`docs/analysis/stack-cache-debug-log.md` is headed *"RESOLVED (Bug #29) … The
DeepRecursion test (200-level recursion) passes. All 58 JVM tests pass."* The
fix it names is still present and wired (`bcfetch.io.stall := fetch.io.frozen`,
`fetch.io.extStall := stackRotBusy`). So this test used to pass and no longer
does — decay, not absence. First suspect for a bisect: `4ba87fc` "jpc free-runs
during a memory-wait freeze" and its same-day `470f050` Revert, which touch
`JopPipeline.scala` and `FetchStage.scala` — exactly the area bug 29 was about.

**2. It fails ON HARDWARE, in the shipped topology.**
`xc7a100tDbSerial` (DDR3, single core, stack cache on), DoAll with
`DeepRecursion` inserted: the board printed **`DeepRecursion failed!`**. So the
`separateStackDmaBus = true` harness is not what makes it fail — that caveat
mattered and was checked before any debugging began.

**And rotation WORKS.** Sim, `maxSp = 1905`, **14 spills / 7 fills**, states
SPILL_S/SPILL_W/FILL_S/FILL_W/ZERO_F all reached, bank bases progressing cleanly
64/256/448 → 640 → 832 → 1024 → 1216 → 1408 → 1600 → 1792 and sliding back down.
14/7 is *correct*: descending both evicts the top bank and fills the one below.
The testbench's own `bankMismatches=0 ramDoutMismatches=0`. The cache does its
job and the recursion still returns the wrong value.

The trace does confirm finding #4 concretely — after the first spill the banks
hold 64-255, 448-639, 640-831, i.e. a **192-word hole at 256-447**, because the
victim is chosen by index rather than address.

**Depth on ordinary code, for calibration**: `DoAll` peaks at SP **216**,
`JbeBench` at **169**, against a 576-word resident window, neither rotating.
That is NOT evidence of headroom — it measures how shallow the test and
benchmark code is. The only code that goes deep is the code that is broken.

**Without the stack cache `DeepRecursion` does not fail, it HANGS** — 60M
cycles, test name printed, nothing after, no exception. That is finding #5
(`spOv` dangling) biting on *every* non-stack-cache board, the EP4CGX150
included: stack overflow wedges the core instead of raising `EXC_SPOV`, and
`JVMHelp.java:110-113`'s recovery cannot run.

Note the architecture argument against prioritising `EXC_SPOV`: raising it needs
stack, and the microcode fallback needs stack, so it can only ever be "die
loudly". The stack cache IS the headroom mechanism, which is why the cache bug
outranks the exception.

**Two dead instruments found while measuring this:**

- Every stack-cache counter in `JopStackCacheSim` sat inside
  `if (deepRecursionStarted)`, set only when the UART prints "Deep" — and
  DeepRecursion is excluded from DoAll, which is the app that sim runs. After
  30M cycles and 128 passing tests it printed `spills=0 fills=0 maxSp=0`
  unconditionally. Now counted every cycle regardless of app.
- The exclusion comment is circular: `DoAll.java:140` says "Run via
  JopStackCacheSim which includes it explicitly", and that sim runs `DoAll`.

**Coverage is zero.** `JopStackCacheSim` is not in CI, and it passes
`separateStackDmaBus = true` with a private 64 KB spill RAM — a topology no real
build uses (`JopCluster.scala:47` defaults it false; `JopTop` never sets it). So
"3-bank rotation verified in BRAM" was verified against an isolated, zero-based
spill memory with no arbiter contention and no address wrap — the two things the
overrun finding is about. `DeepRecursion` is excluded from `DoAll` and runs
nowhere automatically; it allocates nothing, throws nothing and uses no threads,
so it exercises none of the above.

**[Item 14](#item-14) is partly stale**: per-core spill bases landed
(`JopCoreConfig.scala:543-545`). The unbounded region SIZE is the real gap.

---

**2026-09-26 — THE STARTUP FAULT IS LOCALISED. Core 1 is running core 0's
serial DOWNLOAD HANDSHAKE, and it got there before it was ever released.**

Measured, not argued, and it took no new hardware and no resynthesis. The
instrument was already in the failing bitstream: `JopCluster` hangs two probe
banks off the GC root port's spare targets (`8 + core`, `12 + core`), and
`stateCounters(i)(0)` is core `i`'s **live microcode pc concatenated with its
jpc** (`JopCluster.scala:535`). Core 0 can read where core 1 actually is, while
it runs.

`SmpDeepFlush` now does, on its failure path (`probeCore1`). One 12-run soak of
`wukongSdrSmp 2 75 baud=1000000`:

| arm | runs | failed | core 1 pc when it failed |
|---|---|---|---|
| gc-then-release | 7 | **6** | 54, 61, 64, 67, 69, 72, 75 |
| release-then-gc | 5 | **0** | — |

Fisher one-sided, p = 0.0076, and it reproduces the earlier 5/6 vs 0/6.

**EVERY ONE OF THOSE ADDRESSES IS INSIDE `rdy_poll`** — 0x34..0x4b, i.e. 52..75,
the serial downloader's "send 0xAA, poll for the host's 0x55 ACK" loop inside
`cpu0_load`. 54 is `rdy_poll+2` and 75 its timeout tail, so the pc sweeps the
whole loop: core 1 is EXECUTING, not frozen. `halt` is identical in both
samples, so it is not being held halted; `exc` is 0, so it never faulted;
`bmbOut` (BMB commands issued minus responses received) is 0, so no response was
lost. `jpc` is 0 in every sample — core 1 has never executed a single bytecode.

**AND THE PRE-RELEASE BASELINE IS THE CLINCHER.** The probe samples core 1's pc
into a static in the instant BEFORE `Native.wr(1, IO_SIGNAL)` (printed later, so
the measurement does not put UART traffic inside the window whose ordering is
under test). On all six failures that baseline is ALREADY in `rdy_poll`:
59, 63, 64, 66, 69, 71. Core 1 had left the park loop and entered the downloader
**before core 0 wrote the release signal at all.** It escaped a spin on a signal
that was still zero.

**THE LATCH THAT MAKES IT PERMANENT** — `asm/src/jvm.asm:340-356`, ROM 0x0e-0x20:

```
cpux_loop:  read io_signal;  bz cpux_loop    // spin while zero
            read io_signal;  bz cpu0_load    // read AGAIN -- if zero now, BECOME CORE 0
            jmp cpux_boot
```

The second read re-samples a level the first read already cleared, and its zero
case does not go back to waiting: it sends the core into `cpu0_load`, the serial
download handshake, which loops forever with no exit. **One corrupted read of
`io_signal` permanently hijacks a core into the downloader.** `cpux_boot`
(0x11f) goes straight to `invoke_main` and has no path to `rdy_poll`, and
`cpu0_load` has only two entries — `bz cpu0_load` at 0x0b (the `io_cpu_id` read
returned 0) and this one at 0x1d — so the route is one of those two.

It is 0x1d, by the arm asymmetry: 0x0b is executed at BOOT, identically in both
arms, long before core 0 picks an arm in Java. A misread there would fail
release-then-gc at the same rate. That arm has now failed 0 of 11.

**THE MECHANISM, and every measurement fits it:**

1. Core 1 spins on `io_signal` at 0x0e-0x14; it is still zero.
2. Core 0's pre-release GC halts core 1 and flushes its stack-cache banks
   through the shared memory path.
3. One `ldmrd` returns a **spuriously nonzero** value -- core 1 escapes early.
4. It re-reads `io_signal`, gets the true zero, and takes `bz cpu0_load`.
5. It spends the rest of the run sending 0xAA at a host that is not listening.

That accounts for the arm asymmetry (only gc-first collects while core 1 is
still in the spin), for 0 of 9 failures without a stack cache (no flush, no
contention), and for nine X-randomised sim seeds finding nothing (a simulated
memory returns correct data). `bmbOut 0` says the transaction COMPLETED and
returned the wrong value, which is also why the arbiter-contention testbench
[the flush testbench note](#item-133) proposed would have found nothing.

**SO THERE ARE TWO DEFECTS, and the second is the root cause:**

- **The latch (microcode).** A transient read error becomes a permanent hang,
  and the branch target is nonsense for a release protocol. Prescription:
  `bz cpu0_load` -> `bz cpux_loop` at `jvm.asm:355`, which turns the second read
  into a genuine debounce -- two consecutive nonzero reads to proceed, zero goes
  back to waiting. It changes ONE ROM WORD and shifts no addresses, so a
  rebuilt bitstream is a near-perfect A/B against the 6-of-7 rate above.
  UNPROVEN until that synthesis runs; not applied yet for exactly that reason.
- **The corrupted read (memory path).** An `io_signal` read returning the wrong
  data while the core is halted and its stack cache is being flushed. Same shape
  as the two `AlteraSdramAdapter` bugs that cost days on item 1 -- a response
  dropped or misordered **while the consumer is stalled** -- and here the
  consumer is stalled precisely because it has been halted for the flush.

**2026-09-30 — "MITIGATED SO IT CANNOT HAPPEN" IS NOW MEASURED ON BOTH ROUTES, not
argued. The debounce's own escape route was untested; it is not any more.**

The debounce needs TWO consecutive nonzero `io_signal` reads to proceed, so a
single spurious nonzero returns the core to the spin. But two in a row still fall
through to `jmp cpux_boot`, and with the signal unset that is an **EARLY BOOT** —
core 1 entering `main()` before core 0 released it. `SmpDeepFlush` checked *"core 1
never parked"* and had never checked *"core 1 parked TOO SOON"*, and in this app an
early boot would probably still PASS because the `ready`/`done` handshake absorbs
it. So 0-of-23 "no hangs" said nothing about it.

There was an argument that it cannot happen — the two reads are separated by a
`wait`, a halt raises `bsy`, so a halted core parks INSIDE the first read and cannot
reach the second until the halt releases, leaving at most one read corrupted; and
the transient is halt-correlated, with **103 release-then-gc runs across every soak
and 0 failures**. But that is inference from an arm asymmetry, and four mechanism
hypotheses have already died in this item.

So it is now instrumented: `earlyMain` (was `c1Main` already set?) and the parked
`bootPc`, both sampled in the instant before `Native.wr(1, IO_SIGNAL)` and printed
on the PASSING path too, because that is where an early boot would hide.

**34 runs on the shipping bitstream (debounce in, WNS +0.243 ns):**

| | result |
|---|---|
| hangs, gc-first | **0 of 17** here; **0 of 40** pooled over all shipping-state runs (95 % upper bound 7.2 %) |
| early boots | **0 of 34** (95 % upper bound 8.4 %) |
| `OK (three banks + rotation)` | 34 of 34 |
| `bootPc` at the release | 15..22 in every run — all inside the park loop 0x0e..0x16 |

That last row is the substantive one: core 1 was demonstrably still parked in
`cpux_loop` at the moment of release in all 34 runs.

**SO THE ACCURATE CLAIM IS:** the observed failure cannot recur, and the alternative
route the mitigation could have opened does not occur — both measured rather than
reasoned. What remains is the underlying transient, unfixed and latent, whose only
effect now is that a core occasionally takes an extra turn round its wait loop.

**2026-09-30 — THE CLOCK SWEEP IS INCONCLUSIVE, and it caught me quoting an
inflated baseline. The residual transient is ~14-27 % at every clock that works,
and resolving the difference is not affordable.**

The question was whether the remaining transient is TIMING-MARGINAL, which would
explain why no simulation vehicle reproduces it (Verilator has no notion of slack)
and would move the hunt to timing reports. Matched arms — **byte-identical image**
(`1ee54287`), identical microcode (ROM 0x1d = 0x185, pre-debounce so the symptom is
visible), both verified in the bitstream before counting a run:

| clock | WNS | gc-first failures | |
|---|---|---|---|
| 75 MHz | +0.243 ns | **4 of 15 (27 %)** | matched control |
| 70 MHz | +0.862 ns | **2 of 14 (14 %)** | 3.5x the slack |

One-sided Fisher: **p = 0.36**. Nothing supported.

**AND THE BASELINE I HAD BEEN QUOTING WAS INFLATED.** The 12-of-31 (39 %) figure
came from a DIFFERENT image, taken before the read detector was added. On the
matched image the same 75 MHz clock gives 27 %, and 39 % vs 27 % is itself p = 0.32
— i.e. consistent with noise. So the first pass at this sweep ("39 % vs 14 %,
p = 0.096, suggestive of timing") was an artefact of the image confound, which is
the THIRD time in this item that comparing against an earlier-recorded number under
since-changed conditions produced a wrong conclusion. The paired A/B exists to
prevent exactly that WITHIN a run; it was reintroduced BETWEEN runs three times.

**WHY THIS STOPS HERE.** Distinguishing 27 % from 14 % at 80 % power needs roughly
150 gc-first runs per arm — about 600 runs at ~45 s each, seven hours of board time
— for a fault that is now LATENT (the debounce means a mis-reading core retries and
boots). Pooling the matched arms gives **6 of 29, ~21 %**, and that is the best
estimate of the transient's rate.

**A REAL BY-PRODUCT: 60 MHz DOES NOT BRING UP THE SDRAM.** That build is otherwise
healthy — MET at **WNS +1.338 ns**, image byte-identical, ROM verified — but the
download completes and the board never returns its checksum, so the microcode hangs
at the end of the transfer. The SDRAM phase is passed as a fixed **-3.0 ns**
(`Makefile`, `-shift -3.0`), tuned for 75-100 MHz; at 60 MHz it lands elsewhere in
the data window. **So this board's clock is only bring-up-proven at 70-100 MHz**,
and any future attempt to reclock it below that needs a phase sweep first. 80 MHz is
also unusable: it misses timing by **-3.303 ns**.

**WHERE THE TRANSIENT HUNT NOW STANDS — four hypotheses eliminated by measurement:**

| hypothesis | eliminated by |
|---|---|
| generic read-path corruption | hardware: 612 halt events, 0 bad of 186.9M checks, p = 5.6e-58 |
| one-bit address error returning `io_cpu_id` for `io_signal` (they differ in bit 0 of a 4-bit mux select) | hardware: 180 halt events, 19.6M reads, 0 bad, detector proven armed by clearing io_signal first |
| the read value never reaching A (so `zf` is stale and `bz` is not taken) | sim: A = 0 at the `bz` across 24 freeze phases, reference arm armed |
| branch target destroyed (`brdly`) | hardware: no effect on the failing image, p = 0.77 |
| timing-marginal | **inconclusive**, p = 0.36, and not affordable to resolve |

The only vehicle left is CLUSTER-LEVEL simulation — two cores, real arbiter, real
memory — because that is the entire difference between the benches that cannot
reproduce it and the hardware that does. That is a significant build, and the
`JopCore`-level attempt short of it failed its own teeth check.

**2026-09-29 (SECOND MECHANISM FOUND AND FIXED — one ROM word, 35 % to zero) —
the startup fault is closed, and the transient behind it is now LATENT rather than
fatal.**

`asm/src/jvm.asm:356`: the second `io_signal` read's `bz cpu0_load` now reads
`bz cpux_loop`. Same DEPTH-30 image throughout (`md5 c8fc3303…`), same board, same
baud, arm randomised per run:

| bitstream | gc-first failures |
|---|---|
| pre-fix RTL | 7 of 21 (33 %) |
| branch-target fix only | 12 of 31 (39 %) |
| **+ the one ROM word at 0x1d** | **0 of 18** |

One-sided Fisher against the branch-fix-only arm: **p = 1.5e-3**; against the
pre-fix arm, **p = 7.6e-3**. All 34 runs now report
`SmpDeepFlush OK (three banks + rotation)`. Exactly ONE ROM word differs
(0x01d: 0x185 -> 0x1b0, both `bz`, 4096 words, no address shift), timing is
bit-identical (MET, WNS +0.243 ns, 15,039 LUTs), and the new word was verified
present in the bitstream's ROM init before the runs — not inferred from the build
exiting 0.

`SmpGcTest` re-validated on the new ROM, 3 of 3 PASS, `timing=MET crash=0`,
`STACKROOT: ready 1 after 0 spins`, `minors 10 verified 192 errors 0`, `SMPGC OK`.
That matters because the ROM changed for **every board**, not only this preset.

**WHAT IS PROVED: THE ROUTE.** Every failure entered through `bz cpu0_load` at
0x1d. Redirecting that one branch removes the failure completely, so the route is
measured rather than argued.

**WHAT IS NOT PROVED: WHY THE CORE GOT PAST 0x14.** Reaching 0x1d at all means the
FIRST `io_signal` read returned nonzero while the signal was zero. Two candidates
remain and this change is blind to both, because it makes both harmless:

- a genuinely spurious nonzero read (the read-path hypothesis, still untested — the
  `JopCore` vehicle for it failed its own teeth check), or
- the `bz cpux_loop` at 0x14 lost by some mechanism the `brdly` hold does not
  cover; the transparency property covers the park loop under the flush and passes.

So the transient is **real, unexplained, and now LATENT**: a core that mis-reads
goes back to waiting and boots on the next iteration instead of being hijacked into
a downloader with no exit. **"The startup fault is fixed" is now supportable. "The
read path is sound" is not**, and the green soak must not be read as saying so.

**THE SHAPE OF THE WHOLE THING, which is the transferable part.** The microcode
latch turned any transient into a PERMANENT hang, and that is what made two
different transients present as one intermittent fault with one signature. Image
layout then decided which of the two you were looking at — so validating on one
image and declaring the fault fixed was always going to mislead, and did, twice.
The latch was identified early in this item and deprioritised as "a mitigation, not
the repair"; it turned out to be the change that closed the symptom on the image
where the transient hunt had no measurable effect at all. **Removing a fault's
ability to latch is worth doing before its cause is known**, both because it is the
robustness win and because a non-latching fault is far easier to study.

**2026-09-29 (THE REAL RESULT) — THERE ARE TWO MECHANISMS, NOT ONE. The fix
eliminates the fault on one image and does NOTHING on another, and "the startup
fault is fixed and hardware-validated" is wrong as stated.**

Same image bytes, same board, same baud, arm randomised per run — only the
bitstream differs:

| image | pre-fix | post-fix | two-sided p |
|---|---|---|---|
| DEPTH 2 | 6 of 7 (86 %) | **0 of 13** | **1.8e-4** |
| DEPTH 30 | 7 of 21 (33 %) | **12 of 31 (39 %)** | **0.77** |

Both comparisons are individually clean. On the deep image the branch-target fix
makes **no measurable difference at all**.

**SO THE SYMPTOM HAS TWO CAUSES.** The branch-target defect is real — traced in
simulation cycle by cycle, red-proved, and its removal took the DEPTH-2 image from
86 % to zero. On the DEPTH-30 image something else dominates at ~35 % and is
untouched by it. The second mechanism's signature is identical in all 11 failures:
core 1 inside `rdy_poll` BEFORE the release, `bootSp` 66-67, live pc moving,
`exc 0`, `bmbOut 0`, and **0 failures in the release-first arm across 24 runs on
both bitstreams**.

**WHAT THIS CORRECTS.** Layout does not change the RATE of one bug, as this item
has assumed since the paired A/B was designed — it changes **WHICH BUG YOU SEE**.
Every claim of the form "the startup fault is fixed" in the entries below is
therefore too broad; the supported claim is that ONE MECHANISM of it is fixed,
verified on one image. And the reason it was not caught sooner is that the
validation image was chosen for an unrelated reason (DEPTH 2 keeps sp under the
no-cache `spOv` threshold of 239) and then never revisited when it became the
evidence.

**WHAT IS LEFT, and it is now well posed.** `cpu0_load` has exactly two entries.
`bz cpu0_load` at 0x0b tests `io_cpu_id`, which is `B(cpuId, 32 bits)` — a literal
in the read mux — so core 1 cannot take it. With branch-loss removed by the fix,
the only remaining route is **`bz cpu0_load` at 0x1d: the SECOND `io_signal` read
returning zero after the FIRST returned nonzero**. That requires a spurious
nonzero on the first read — the read-path hypothesis, which no test in this item
has managed to exercise.

**THE DISCRIMINATING EXPERIMENT IS ALSO THE FIX.** `asm/src/jvm.asm:355` currently
reads `bz cpu0_load`; making it `bz cpux_loop` turns the second read into a real
debounce — two consecutive nonzero reads to proceed, and a zero goes back to
waiting instead of hijacking the core into the downloader. If the failures enter
via 0x1d, redirecting 0x1d removes them; if they do not, the rate will not move.
One ROM word, no address shift, and it is a strict improvement regardless: no
release protocol has a use for "this core saw the signal and then did not, so it
should become the loader".

**AND THE HUNT NOW HAS WHAT IT NEVER HAD**: a ~35 % reproduction on a known image
with both bitstreams saved, so a candidate fix is answered by ~25 runs instead of
by argument.

**2026-09-29 (STOPPING POINT) — the read-path vehicle was built and FAILED ITS OWN
TEETH CHECK, so the read hypothesis is neither confirmed nor eliminated. The
residual stays unexplained.**

The plan was a `JopCore`-level test, so `BmbMemoryController` and `Sys` are inside
the DUT and the `io_signal` value comes from the design rather than the harness —
the one thing the transparency property is structurally blind to. It was built:
`JopCoreTestHarness` gained an opt-in `extSync` to drive `syncIn.halted` /
`gcHaltActive`, `cpuId = 1` so the core takes the cpux path, `s_out` held false so
it parks in `cpux_loop`, and a sweep of 24 phases x 3 hold lengths.

**It passed all 72 trials, and that means nothing**, because the teeth check
failed: with `brdly := brdly` REMOVED — the defect known to live in that exact
loop, which the pipeline-level sweep catches at 2 of 24 phases — this vehicle still
reported 72 clean trials. A test that cannot see a known bug in its own DUT cannot
be trusted about an unknown one.

**A diagnostic to find out why did not run either** (`scDebugRotState` was not
present in the compiled model), so whether `rotBusy` ever rises in that harness is
still unknown. **Both the vehicle and its diagnostic have been reverted rather than
committed**: an unused capability added for a test that did not work is a liability,
and a green test that proves nothing is worse than no test.

**WHAT A WORKING VERSION NEEDS**, for whoever picks this up:

- Establish FIRST that the fetch stage freezes at all in that harness — count
  cycles with `fetch.io.frozen` high and the `rotState` values reached, and fail
  the test if either is empty. Every vehicle in this item that produced a false
  result did so by not checking it was armed.
- The likely reason it is not armed: the halt arrives as `syncIn.halted` ->
  `Sys.io.halted` -> `memBusy` -> `bsy`, which freezes ONLY at a `wait`. For
  `extStall` to fire, `gcFlushReq && anyDirty` must hold, and whether the park loop
  dirties a bank in that config was assumed, not measured — the pipeline bench
  measured it (`dirty 1` in its traces) and the core-level one did not.
- Hold lengths of 4/12/40 cycles may all be shorter than the flush needs (~86
  cycles in the pipeline bench), so the un-halt may land before anything happens.

**WHERE ITEM 133 ACTUALLY STANDS:**

| | state |
|---|---|
| fetch freeze destroys pending branch targets | **FIXED**, red-proved, hardware-validated 6/7 -> 1/19 (p = 2.0e-4) |
| freeze transparency for the park loop | **GUARDED** by a property with teeth (red-proves the old bug at 2 of 24 phases) |
| `jpdly`, the jump half | held by symmetry, **UNPROVEN** — two vehicles could not arm it |
| residual ~1 in 19 | **OPEN**, cause unknown, NOT depth-related |
| read path (spurious `io_signal`) | **UNTESTED** — vehicle failed its teeth check |
| multi-bank + rotation coverage | **RE-VALIDATED** post-fix: 15 of 16 runs sp 1171, three banks + rotation, OK |

**THE NEXT MOVE IS HARDWARE, NOT SIMULATION.** Four simulation vehicles in this
item produced plausible results that dissolved under a control (the flush
testbench's claimed dirty-bank coverage, the synthetic `jmp` ROM that could not
arm, the jump test that mis-served a read across a freeze and manufactured a
convincing defect, and this one). The residual is ~5% per gc-first run and the
probe already reports core 1's live pc, so 40-60 runs at one fixed configuration
would bound the rate and collect several failing dumps to compare — which is
cheaper and more honest than a fifth bench.

**2026-09-29 (LATER) — "ONCE THE STACK IS DEEP" IS WRONG TOO, and the failing
run's own probe said so. The residual is ~1 in 19 and depth has nothing to do with
it.**

Three things the entry below gets wrong, all in the explanation rather than the
measurement:

1. **The depth mechanism is contradicted by the data already in hand.** It claims
   DEPTH 30 gives "three dirty banks, three flush passes, roughly three times the
   freeze windows". But the failing run reports **`bootSp 000066`** — core 1 is
   parked in `cpux_loop` with a SHALLOW stack, one dirty bank, exactly as at
   DEPTH 2. A core that never reaches `main()` never runs its recursion, so DEPTH
   cannot change its flush. The mechanism was invented to explain a number.
2. **The number does not need explaining.** 1 of 6 against 0 of 13 is Fisher
   one-sided **p = 0.32**. The two are entirely consistent with one underlying
   rate; there is no depth effect to account for.
3. **And that comparison carries this item's own confound.** DEPTH is a
   compile-time constant, so the two arms are DIFFERENT IMAGES — and this item
   records that the fault's rate depends on image LAYOUT, which is why the paired
   A/B was built to randomise the arm WITHIN one image. Comparing two images
   reintroduces exactly what that design removes.

**WHAT IS ACTUALLY ESTABLISHED:**

- The fix works. Pre-fix 6 of 7 against combined post-fix **1 of 19**, Fisher
  one-sided **p = 2.0e-4**.
- **The residual is real but small: one failure in 19 post-fix gc-first runs,
  ~5%.** Not zero, so something remains. Not depth-dependent.
- **The fetch freeze is now transparent for the park loop**, and that is verified
  by a property with teeth rather than by inspection: the new
  "THE FREEZE MUST BE TRANSPARENT" test requires the pc sequence on non-frozen
  cycles to be IDENTICAL to an unfrozen reference, and with `brdly` removed it
  red-proves the known bug at 2 of 24 phases with the divergence printed:

  ```
  ref  ... 0x016 0x00e 0x00f ...   <- branch taken, 0x016 -> 0x00e
  got  ... 0x016 0x016 0x017 ...   <- branch lost, repeats then falls through
  ```

  With the fix in, all 24 phases match. This replaces the earlier sweeps'
  weakness: they assert the pc stays within the SET of loop addresses, which a
  branch to the wrong address inside that set passes.

**WHAT THE TRANSPARENCY PROPERTY CANNOT SEE, and it is now the leading
candidate.** It supplies `memRdData` itself, so the value delivered to `ldmrd` is
the testbench's, not the DUT's. A spurious read result — specifically when a halt
lands between the `stmra` at 0x0f and the `ldmrd` at 0x12 — would take core 1 out
of the park loop with the pc sequence never misbehaving, and this DUT cannot
produce or detect it. The read verification done earlier does NOT cover it: that
ran in Java, in a RUNNING core's deep frame, 0 bad in ~2.7M checks, and never
exercised the park loop's stmra-immediately-before-a-halt pattern.

**THE NEXT VEHICLE IS A LEVEL UP.** `JopCore` rather than `JopPipeline`, so
`BmbMemoryController` and `Sys` are inside the DUT and the read path is the
design's rather than the harness's. Then the same phase sweep over a halt arriving
mid-read, asserting the value `ldmrd` receives equals what `Sys` presented.

**AND A PATTERN WORTH NAMING**, three times in one session: a real delta
(0.213 ns; 1-of-6 vs 0-of-13) got a plausible mechanism attached to it before
anyone checked whether the delta needed one. Both times the refuting evidence was
already collected. The rule that keeps being relearned: quantify the difference
before explaining it.

**2026-09-29 — THE FIX IS NOT COMPLETE. The startup fault still reproduces at
1 in 6 once the stack is DEEP, and the "gone on the board" claim below is wrong.**

Re-running the multi-bank/rotation coverage on the fixed freeze — `DEPTH = 30`,
sp 1171, three banks plus rotation, which is what this app was written for — put
the fault back:

| configuration | gc-first runs | failed |
|---|---|---|
| pre-fix, DEPTH 2 | 7 | **6** |
| post-fix, DEPTH 2 | 13 | 0 |
| post-fix, **DEPTH 30** | 6 | **1** |
| post-fix, DEPTH 30, release-first | 10 | 0 |

The failing run carries the SAME signature, so this is the same defect and not a
new one:

```
core 1 never parked. never reached main()
bootPc 000053 000069  bootSp 000066   <- 0x35, 0x45: already in rdy_poll
core1 A: pc 000068 jpc 0 halt 358526 bmbOut 0 exc 0 sp 67
core1 B: pc 000056 jpc 0 halt 358526 bmbOut 0 exc 0 sp 65
```

pc inside `rdy_poll` BEFORE the release, moving between samples, no exception, no
lost bus response, `jpc` 0. Core 1 is in the downloader again.

**WHY DEPTH MATTERS, and why the DEPTH 2 result was not enough.** At DEPTH 2 core
1's stack is sp 191 — bank 0 only, so ONE dirty bank and ONE flush pass per halt.
At DEPTH 30 it is sp 1171: three dirty banks, three flush passes, plus rotation.
Roughly three times the freeze windows per halt, so a small residual per-freeze
probability becomes visible. **0 of 13 at DEPTH 2 was not evidence of a complete
fix; it was evidence that the shallow case is a weak detector.** The deep
configuration is the sensitive one and should be the vehicle from here.

**WHAT IS STILL TRUE.** Fisher one-sided on pre-fix 6/7 against the combined
post-fix 1/19 gives **p = 2.0e-4**, so holding `brdly` removed the dominant
vulnerable cycle — the phase sweep's one-in-ten — and that part is real,
red-proved and hardware-measured. What is wrong is only the word "gone".

**WHAT TO SUSPECT NEXT**, in order of how cheaply it can be tested:

- **`jpdly`, the untested half.** Held by symmetry, and two vehicles could not
  arm a red proof for it (see the ignored test in
  `MicrocodeParkLoopFreezeTest`). A deeper stack executes more microcode during
  each freeze, so a frozen `jmp` is likelier here than in the shallow case.
- **`jpaddr`/`jfetch`, the bytecode dispatch target.** It has the HIGHEST
  priority in the pcMux and is not in the freeze's hold list either.
  `bcfetch.io.stall := fetch.io.frozen` is supposed to hold `jpc`, `jinstr` and
  `jbcAddr` together, and [item 29](#item-29) records a fix for freezing two of
  the three — but nothing tests that `io.jpaddr` itself survives a freeze.
- **A STALE hold rather than a lost one.** Holding is only correct if the register
  already carries the right target when the freeze starts. If a freeze begins on
  the cycle a target is being COMPUTED, the hold preserves the previous
  instruction's target — a wrong jump rather than a missing one. The 40-phase
  sweep shows this does not happen for the park loop's `bz`; it is unverified for
  every other branch and jump in the microcode.

**AND THE MEASUREMENT VEHICLE IS READY.** `SmpDeepFlush` at DEPTH 30 reproduces at
~1 in 6 with the probe already reporting core 1's live pc, so the next
investigation does not need new instrumentation — only more runs to localise which
instruction the freeze is landing on. Note the earlier runs all report
`spills=20 fills=10`-class rotation, so the flush and rotation paths are both
active in the failing window.

**2026-09-29 — THE 0.213 ns WAS NOT THE FIX. It is placement noise on a path the
fix is not on, and the critical path is somewhere worth knowing about.**

The entry below attributes the WNS drop from +0.456 ns to +0.243 ns to "routing on
the `pcMux` path". **Wrong**, and asserted three times without looking at the
report. The worst path in BOTH builds is the memory controller:

| | source | destination | levels | route % |
|---|---|---|---|---|
| baseline, +0.456 ns | `cores_0/memCtrl/addrReg_reg[19]` | `cores_0/memCtrl/FSM_sequential_state_9_reg[4]/CE` | 22 | 69.2 % |
| with fix, +0.243 ns | `cores_1/memCtrl/addrReg_reg[15]` | `cores_1/memCtrl/FSM_sequential_state_9_reg[0]/CE` | 22 | 68.9 % |

Same structure, different core and different bit — i.e. **which instance of that
path happened to route worst**, which moves run to run. `brdly` and `jpdly` are in
the fetch stage and appear nowhere in either path. On the evidence available the
fix is **timing-neutral**, and the board-wide timing re-check its supposed 0.2 ns
cost would have justified is not needed on its account. The lesson is the one this
document already records about reading the FINAL report rather than reasoning from
a number: a plausible mechanism for a delta is not evidence that it caused it.

**AND THE CRITICAL PATH IS A FINDING IN ITSELF.** `wukongSdrSmp 2 75` is limited
by `BmbMemoryController`'s address register feeding its own FSM state enable — 22
logic levels and **69 % ROUTE DELAY**, which is a placement problem more than a
logic-depth one. [Items 5](#item-5) and [31](#item-31) attribute this family's
clock ceiling to the BMB **arbiter**; on this build the worst path is inside
`memCtrl`, not the arbiter. One board at one core count does not overturn those
items — the arbiter may well dominate at higher core counts or on the DRAM paths —
but it is a measured counter-example and the first place to look if this preset
ever needs a faster clock.

**2026-09-28 (SCOPE CORRECTED, and TWO NEGATIVE RESULTS) — the branch bug needs
an EXTERNALLY triggered freeze, so it is SMP-only. It is NOT this item's
`DeepRecursion` failure and NOT [item 63](#item-63).**

The entry below says "every stack-cache configuration has this". **That is too
broad**, and two controls show why.

**1. `DeepRecursion` was ALREADY GREEN before the fix.** The obvious next thought
after finding the bug was that it also explained this item's headline failure —
`DeepRecursion` returning the wrong value while rotation is structurally perfect
(14 spills / 7 fills, `bankMismatches=0`), which is exactly what a lost branch
looks like. Measured instead of assumed: `JopJvmTestsStackCacheBramSim` on
`JvmTests/DeepAll`, run with the fix and then again with the two holds removed:

```
with the fix     DeepRecursion ok   spills=20 fills=10 maxSp=1905
WITHOUT the fix  DeepRecursion ok   spills=20 fills=10 maxSp=1905
```

Byte-identical, same detection cycle (744309). So `DeepRecursion` was repaired by
one of the September changes — victim-bank-by-address, the `spOv` routing, the
spill bounds — and **not by this fix**. The hypothesis was wrong, and without the
red control it would have been recorded as a second success.

**2. WHY ORDINARY ROTATION IS SAFE, which is what that control really shows.**
Rotation raises `rotBusy` too (`(needsRotation && !canInstantSwitch)` or any
non-IDLE `rotState`), so the reasoning that "every stack-cache build rotates,
therefore every stack-cache build is exposed" looked sound. It is not, and the
phase sweep already contained the answer: exactly **ONE cycle in ten** of the park
loop is vulnerable — the cycle with a branch in flight. A rotation freeze BEGINS
on the stack access that triggered it, so it can never begin on that cycle. The
freeze start is what destroys `brdly`, and rotation's start is synchronised to a
non-branch instruction by construction.

The stop-the-world flush is different precisely because it is **external**:
`gcFlushReq` comes from another core's collector and is asynchronous to this
core's instruction stream, so it can and does land on the branch cycle. That is
the whole exposure.

**3. SINGLE-CORE BUILDS CANNOT REACH IT AT ALL.** `JopCluster.scala:222-235`
tie-offs a lone core's sync port, and `SyncOut.tieOff` sets
`gcHaltActive := False` — *"single core: nothing to flush for"*
(`CmpSync.scala:80`). `Sys.io.gcFlushReq := gcHaltActive && halted` is therefore
false forever on every single-core configuration, `rotState` never enters
`FLUSH_*`, and the only `extStall` source left is rotation, which point 2 shows is
safe.

**SO THE CORRECT SCOPE IS:** the DEFECT is latent in the shared fetch freeze and
would bite any future asynchronous freeze source; the EXPOSURE today is **SMP +
stack cache + the stop-the-world flush**. Nothing single-core is affected, which
also means this fix should not be expected to change any single-core result.

**AND THEREFORE [ITEM 63](#item-63) IS NOT THIS**, on two independent structural
grounds rather than on a judgement call. `wukongSdram` is single-core, so
`gcHaltActive` is hardwired false and no flush can ever run; and even had it been
SMP, `DoAll` peaks at SP 216 against a 576-word resident window and never rotates.
The corruption signature agrees: `#"` where `32` belongs is 0x23/0x22 against
0x33/0x32, **the same bit dropped in two consecutive characters**, which is a
sampling artefact — a lost branch would produce a wrong NUMBER, still printed as
digits. Item 63 stays open on its own terms; it has not been explained.

**2026-09-28 (HARDWARE-VALIDATED) — the startup fault is gone on the board, and
the fix costs 0.213 ns of setup margin.**

`wukongSdrSmp 2 75 baud=1000000`, the same board and the same failing
configuration, with the fix in.

**TIMING FIRST**, because a build can print the right thing while missing timing:

| | baseline | with the fix | delta |
|---|---|---|---|
| WNS | +0.456 ns | **+0.243 ns** | **-0.213 ns** |
| WHS | +0.070 ns | +0.046 ns | -0.024 ns |
| Slice LUTs | 15,046 | 15,039 | -7 |
| Slice Regs | 12,626 | 12,626 | 0 |

MET, so it closes. Area is unchanged — registers identical, LUTs slightly DOWN —
so the cost is routing on the `pcMux` path, not logic. **The remaining margin is
thin and worth re-checking wherever this is enabled at a higher clock or a higher
core count**; [item 8](#item-8) records this family closing at +0.001 ns and
failing one run in seven.

**THE MEASUREMENT.** `SmpDeepFlush`, paired A/B, arm chosen per run from
`IO_US_CNT`:

| arm | pre-fix | post-fix |
|---|---|---|
| gc-then-release | **6 of 7 FAILED** | **0 of 13** |
| release-then-gc | 0 of 11 | 0 of 11 |

Fisher one-sided on the gc-first arms, 6/7 against 0/13: **p = 1.8e-4**.

**THE A/B IS LAYOUT-PERFECT, which is unusual here.** The relinked
`SmpDeepFlush.jop` is **byte-identical** to the image the pre-fix runs used
(`cmp` clean), so the only difference between the two experiments is the
bitstream's RTL — not the image, the board, the clock, the baud or the arm
selection. Every earlier attempt at this comparison had a confound of some kind;
this one has none.

All 24 runs parked core 1 at sp 191 and kept the read verification clean
(~800k iterations x 4 checks per run, 0 bad), which is consistent with a fault
that never corrupted data.

**THE ALL-CORES REGRESSION**, because the fix touches the fetch stage of EVERY
configuration and "the fault is gone" is only half the claim. `SmpGcTest` through
`hw_verify.py`, 3 runs, `timing=MET crash=0 exit=True` on each:

```
STACKROOT: ready 1 after 0 spins      <- where it used to hang forever
R0..R7  lost 0  haltLeak 0  haltWait 355
minors 10 verified 192 errors 0 caught=0@0,
SMPGC OK
```

`sbt test` 689/689 and `make check-build` green before any of this.

**STILL WORTH DOING.** All 24 runs report "one bank only" because `DEPTH = 2` —
chosen to stay under the `spOv` threshold of 239 while the fault was being
measured. The multi-bank and rotation coverage this app was written for (sp 1171,
three banks plus rotation) was validated separately BEFORE the fix and should be
re-run now, since the fix changes the freeze that coverage exercises.

**2026-09-28 (FOUND AND FIXED) — THE FREEZE DESTROYED THE PENDING BRANCH
TARGET. Two lines in `FetchStage`, red-proved in simulation, and the startup
fault is explained end to end.**

`brdly` and `jpdly` were the two registers the fetch-stage freeze did not hold:

```scala
when((pcwait && io.bsy) || io.extStall) {
  pcMux := pc; romAddrReg := romAddrReg; ir := ir; pcwait := pcwait; pc := pc
}   // brdly and jpdly NOT held  <- the defect
```

and leaving them free is not neutral, because `brdly := pc + ir(5 downto 0)` is
**recomputed every cycle**. During a freeze it is recomputed from the HELD pc and
the HELD ir — and the held ir is whichever instruction was in flight, which for a
branch's delay slot is a `nop`, offset 0. So `brdly` becomes `pc + 0`, *"here"*.
A branch latched before the freeze then applies to the address the core is
already sitting at, and the next cycle falls through past the delay slots. **The
branch is not delayed, it is destroyed.**

Everything that looks like the branch mechanism stays intact, which is why this
survived so long: `decode.io.br` IS held (`brReg` is gated by `when(!io.stall)`,
`DecodeStage.scala:410`) and `pcMux := brdly` DOES fire when the freeze lifts.
Only the target has been overwritten.

**THE TRACE, from `MicrocodeParkLoopFreezeTest`** — the real park loop, the real
serial microcode ROM, freeze asserted at cycle 2:

```
 1  pc 0x015  ir 0x1b9  frozen 0  br 0    <- ir = the bz; pc in its delay slot
 2  pc 0x016  ir 0x100  frozen 1  br 1    <- br asserted, freeze begins, pc held
 3..9         ir 0x100  frozen 1  br 1    <- br stays high for the whole freeze
10  pc 0x016  ir 0x100  frozen 0  br 1    <- freeze lifts, br STILL high
11  pc 0x016  ir 0x100  frozen 0  br 0    <- br drops, pc UNCHANGED: target was 0x016
12  pc 0x017                              <- falls through into the second read
20  pc 0x01e  ir 0x185                    <- bz cpu0_load
21            br 1                        <- correctly taken -> the downloader
```

**RED, then GREEN.** Before the fix: escapes to **0x017** — the second
`io_signal` read — at phases 8, 18, 28 and 38, i.e. **period 10, one vulnerable
cycle per lap of the nine-instruction loop**, and identically at freeze lengths
1, 2, 3, 4, 8, 16 and 32. Length not mattering is the tell: the target is
destroyed when the freeze BEGINS, not on the un-freeze cycle the old comment
claimed replays correctly. After holding `brdly`/`jpdly`: **5 of 5 green.**

**TWO CONTROLS, both of which pass, and they carry the argument:**

- *No stimulus at all* — the park loop is a closed cycle, so the sweep is not
  manufacturing escapes. The previous testbench's lesson was that a bench can be
  confidently wrong about what it covers; this is the check for that.
- *The HALT alone, no flush* — clean. `pcwait && io.bsy` can only freeze ON a
  `wait` instruction, and no branch is ever in flight there, so for that arm
  clobbering `brdly` is harmless. `extStall` freezes on ANY instruction, which is
  why the stack cache is what exposed a latent bug in the SHARED freeze.

That second control is the clean version of the `ep4cgx150Smp` comparison the
entry below flags as confounded. The old control's answer was RIGHT —
`ep4cgx150Smp` has `useStackCache = false`, so `stackRotBusy` never rises,
`extStall` is never asserted and the bug cannot fire — but it reached it by
changing board, toolchain, clock and memory controller at the same time. This
arm changes one signal in one DUT.

**WHAT IT EXPLAINS.** A parked core knocked out of `cpux_loop` into `cpu0_load`,
the serial downloader, so core 1 never reaches `main()`: 6 of 7 runs
gc-then-release, 0 of 11 release-then-gc. No corrupted data anywhere, which is
what the read verification independently said (0 bad in ~2.7M checks per run).
`jpc` 0, `exc` 0, `bmbOut` 0, `halt` not advancing — all consistent, because
nothing was wrong except one register's value.

**SCOPE.** Every stack-cache configuration has this, and so would any future user
of `extStall`. The wait-stall arm is safe only by the accident that `wait` is the
only instruction it can freeze on. Not yet validated on hardware: the fix needs a
resynthesis and a rerun of the 6-of-7 arm, which is the remaining step.

**STILL OPEN, and worth a look now the mechanism is known:** [item
63](#item-63)'s one unexplained Wukong SDR startup crash in six runs is a
candidate — same board family, same startup window — but nothing has been
measured, so it is a candidate and not a diagnosis.

**THE MICROCODE LATCH IS NO LONGER THE FIX** but is still worth hardening:
`bz cpu0_load` at `jvm.asm:355` turns any transient into a permanent hang, and
`bz cpux_loop` would make the second read a real debounce. That is defence in
depth, to be judged on its own, not the repair.

**2026-09-28 (later) — THE FLUSH *IS* INVOLVED, and the mechanism is a FROZEN
BRANCH. The correction below over-corrected; the measurement it ordered caught
that.**

Core 1's parked SP, read live off the board on three failing runs:
**66, 66, 67.** `scratchSize` is 64 and is `require`d to be
(`StackStage.scala:30,52` — fixed by the microcode), so bank 0 is 64..255 and a
parked core's stack sits two or three words INSIDE it. `bankDirty(i) := True` on
any pipeline write (`StackStage.scala:633`), and the park loop pushes the `ldi`
constant and the `ldmrd` result and pops them every iteration. So bank 0 is
dirty, `anyDirty` is true, the flush DOES run on a parked core, and `rotBusy` ->
`extStall` IS asserted. The "flush may not be involved" note below is wrong.

**THE RACE, and it predicts the rate.** Three facts that only matter together:

- The halt reaches the core as `bsy` (`fetch.io.bsy := ... || io.memBusy || ...`,
  `JopPipeline.scala:203`, and `memBusy` carries `sys.io.halted`,
  `JopCore.scala:340`). `bsy` freezes the fetch stage ONLY at a `wait`
  instruction — the freeze condition is `pcwait && io.bsy`
  (`FetchStage.scala:229`). So a halted core keeps executing until it reaches a
  `wait`.
- `extStall := stackRotBusy` (`JopPipeline.scala:204`) freezes on **ANY**
  instruction. Its own comment says so: *"Unlike wait-based stall, this can
  freeze on any instruction"* (`FetchStage.scala:224-226`).
- `io.gcFlushReq := io.syncIn.gcHaltActive && io.syncIn.halted` (`Sys.scala`),
  so the flush starts the SAME cycle the halt lands, not after the core has
  parked.

The park loop is 0x0e..0x20 and its `wait`s are at 0x10/0x11, so a core halted
anywhere in 0x12..0x16 is still walking toward them while `extStall` comes up.
Five of the loop's nine slots are `ldmrd`/`nop`/`bz`/two delay slots — and
`brdly`, the branch target, is a register that is NOT in the freeze's hold list
(`FetchStage.scala:229-235` holds `pcMux`, `romAddrReg`, `ir`, `pcwait`, `pc`).
Its inputs are held, so it is stable while frozen; whether the TAKEN branch
survives the un-freeze is a precise cycle question, and the freeze comment
asserts it does ("the frozen instruction replays") without a test.

If it does not, the core falls through 0x15, 0x16 to 0x17, re-reads `io_signal`,
gets the true zero, and `bz cpu0_load` at 0x1d is CORRECTLY taken. Every
measurement fits: no corrupted data (0 bad in ~2.7M checks), pc in `rdy_poll`,
`jpc` 0, `bmbOut` 0, `exc` 0, and ~60% per halt event, which is the right order
for a 5-in-9 landing window.

`decode.io.stall := stackRotBusy` (`JopPipeline.scala:205`) closes the obvious
hole — decode freezes with fetch, so decode cannot walk past the branch while
the PC is held.

**THE DECISIVE TEST, and it needs no hardware and no synthesis.** Drive the REAL
microcode park loop in a pipeline-level simulation and assert `extStall` at every
cycle offset within it, asserting the PC never leaves the loop while `io_signal`
reads 0. That is the same phase sweep `StackCacheFlushTest` does to the DMA,
aimed at the PIPELINE instead — which is what that testbench should have been:
its DUT is StackStage + DMA + RAM, with **no fetch stage and no branches at
all**, so it could not have found this however long it ran.
`JopPipelineTestRom` already exists as a host for exactly this kind of test.

**2026-09-28 — THE READ HYPOTHESIS IS WRONG, AND SO IS THE TITLE ABOVE.**
Two questions from the user broke it, and both were right.

**1. "Core 1 gets a hardcoded cpu id 1, so 0x0b should not be possible."**
Correct, and more strongly than the entry above argued. `IO_CPU_ID` is
`io.rdData := B(cpuId, 32 bits)` (`Sys.scala:459`) -- a LITERAL in the read mux,
fixed at elaboration. There is no memory, no bus and no register in that path to
corrupt. 0x0b is STRUCTURALLY impossible, not improbable; the arm-asymmetry
argument reached the right answer for a much weaker reason.

**2. "How do we get that bad read, and do we see bad reads elsewhere?"**
The read path cannot corrupt the way the entry above claimed. `IO_SIGNAL` reads
`syncIn.s_out`, which is `io.syncOut(i).s_out := io.syncIn(0).s_in`
(`CmpSync.scala:178`) -- a PURELY COMBINATIONAL broadcast of core 0's
`signalReg`, no state and no arbitration -- and an I/O read never leaves the
core, `memCtrl` decodes it locally. **There is no SDRAM, no arbiter and no DMA
response anywhere in that read's path**, so "same shape as the
`AlteraSdramAdapter` bugs" was wrong: that comparison needs a shared response
channel and there is none here.

**AND A HALTED CORE'S READS ARE CLEAN, measured.** `SmpDeepFlush`'s core 1 now
verifies four known values every pass of its deep-frame wait, which is exactly
the window in which core 0 collects:

| runs | reads/run | bad IO_CPU_ID | bad IO_SIGNAL (rd) | bad (rdMem) | bad mem word |
|---|---|---|---|---|---|
| 5 | 669k-803k | 0 | 0 | 0 | 0 |

Exposure is **6 minor GCs per run** -- six halt-and-flush events -- against ~2.7M
checks. The failing window has ~2 halts and fails 6 of 7 runs. Same halts, same
core, same flush, and a Java read loop never mis-reads.

**WHAT SURVIVES: A LOST BRANCH, NOT A BAD VALUE.** Every JOP branch carries two
delay slots -- the `nop`s at 0x15/0x16. If the `bz` at 0x14 or one of its delay
slots is swallowed by a freeze, the core falls through to 0x17, re-reads
`io_signal`, gets the TRUE zero, and `bz cpu0_load` at 0x1d is CORRECTLY taken.
Identical destination, no corrupted data anywhere. That is the family
`extStall := stackRotBusy` makes possible and which an earlier note in this item
suspected before the read story replaced it.

**THE FLUSH MAY NOT BE INVOLVED AT ALL, which makes the heading above wrong.**
The FSM is gated `io.gcFlushReq && anyDirty` (`StackStage.scala:872`) and a clean
cache reports `io.gcFlushDone := !anyDirty && rotState === IDLE` immediately
(:813), with `rotBusy` never asserted and therefore no `extStall`. A core parked
in the microcode `cpux_loop` has barely touched its stack, and microcode locals
live in scratch (0-63), exempt from the cache. If core 1's parked SP is inside
scratch then NOTHING is dirty, no flush runs, and what is left in the failing
window is the HALT alone -- `sys.io.halted` OR'd into `memBusy`
(`JopCore.scala:340`). The probe now samples that SP.

**AND MY OWN TESTBENCH MISSED THE CASE THAT MATTERS.** `StackCacheFlushTest`
sweeps "all 7 non-empty subsets" of dirty banks. The failing configuration is
**zero dirty banks**, which it never tests.

**THE STACK-CACHE CONTROL CARRIES A CONFOUND.** The 0-of-9 arm was
`ep4cgx150Smp 2 60`: different board, different toolchain, different clock,
different memory controller. That is a BOARD comparison, not a stack-cache
control, so "stack-cache-dependent, p = 0.002" overstates what was measured --
the same error [comparison-preset-confounds] already records. The honest control
is the Wukong with `useStackCache` off, same everything else, and it needs a
synthesis.

**What this does NOT change:** core 1 demonstrably ends up executing `rdy_poll`
inside `cpu0_load`, having got there before it was released, and the latch at
`jvm.asm:355` that turns any transient into a permanent hang is real either way.
The prescription stands, but it is a MITIGATION, not the fix -- it stops a
transient from being fatal without saying what the transient is.

**WHAT THIS CORRECTS IN THIS DOCUMENT.** The note above proposing a per-core
UART console for core 1 is superseded: it would have cost a preset, an XDC pin
(`jp1_txd` is constrained by NOTHING today -- it appears only in
`JopTop.scala:160`) and a 25-minute synthesis, to learn whether core 1 reached
Java. The probe banks answered something strictly stronger -- WHERE its pc is --
for a relink. **An instrument already in the bitstream beats a better instrument
that needs a build.** Worth checking for one before designing one.

The flush-FSM testbench's negative result also reads differently now. It was not
wrong, and its suspect ("the arbiter, which this bench does not model") was
wrong: `bmbOut 0` rules out a lost response. What the bench could not model is
a response that arrives with the WRONG DATA, which no amount of arbiter
contention in a single-cycle private RAM will produce.


<a id="item-161"></a>

### Item 161 — ~~a core parked in `cpux_loop` occasionally leaves it early when a GC halt lands~~ — CLOSED 2026-10-07: a read command held through the flush stall, confirmed on hardware

**2026-10-06 — THE CAUSE: [item 160](#item-160)'s held read command, proved red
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


**Split out of [item 133](#item-133) on 2026-10-01**, where it had been the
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
deterministic defects that are worse and cheaper ([`f_athrow`](#item-133) and
[item 160](#item-160)). Recorded in full so a second sighting is recognised as the
second, not the first — the same reason [item 63](#item-63) is filed.

<a id="item-160"></a>

### Item 160 — ~~RT threads could not be constructed, and the scheduler had never run~~ — CLOSED 2026-10-02, ThreadAll 3/3 on hardware

**2026-10-02 — FIXED IN SIMULATION. Three defects, each red first.**

**1. `STACK_SIZE` is the stack SP can reach.** `ConstGenerator` emits `1 << ramWidth`
without a stack cache and `64 + spillWords` with one, and refuses a cache with no
spill region. Guard: `StackSpillGeometryTest` — red as *"wukongSdram:
Const.STACK_SIZE = 65536, but SP can reach at most 8255 ... 261,888 bytes instead
of 32,768"*.

**2. THE SCHEDULER RUNS.** `jvm.ThreadAll` (rewritten: both threads are created
BEFORE `startMission`, which sizes the scheduler's arrays; waits are bounded by the
microsecond counter; the threads print their own progress):

| build | before | after |
|---|---|---|
| `JopJvmTestsBramSim` (no cache) | `free=234536 need=523776 (2 x 261888)`, CONSTRUCT-THREW | `need=1536 (2 x 768)`, **`phase1 tickA=4 ok`**, phase 2 skipped (no cache), `ThreadAll OK` |
| `JopJvmTestsStackCacheBramSim` (cache), image linked for `wukongDdr3` | — | `aDd` then `Uncaught exception` and a flood of `ni` (not-implemented bytecode) |

The second row is the first time a thread deeper than the window was switched
out. The image is `wukongDdr3`'s because the stack-cache BRAM sim's default image is
linked for `ep4cgx150Serial`, whose `Const` has no cache; the two `Const.java`
files differ ONLY in the stack constants (diffed), so the sim now takes the preset as
its fourth argument.

**3. A stall re-issued the previous instruction's COMMANDS.** DecodeStage registers
each instruction's controls and applies them the next cycle, and during a
stack-cache stall it HELD them ("hold previous values"). The stack stage protects
its own registers from that with `rotBusyDly`; nothing protected the other
consumers, and they act in EVERY cycle a command is high:

- the memory controller re-latched `addrReg := A` for a held `stmwa`, after
  `stmwa`'s own pop had changed A. `int2extMem` is `stmwa; ldmi; stmwd` and the
  `ldmi` stalls (a word served from the spill region), so every word of the saved
  deep stack was written to address ~= the loop counter: the bottom of memory,
  where the program image is. That is the `ni` flood. A held `stmra`, `stmwd`,
  `putfield` or `iastore` re-issues the access.
- the compute unit re-pushed / re-started / re-popped.
- the bytecode fetch did the OPPOSITE with `stjpc`: it gated `jpc_wr` with its
  freeze, so the write was dropped in its own cycle and re-applied after the stall
  with A changed. `sys_int` is `stjpc; ldm jjhp` and `ldm` pushes: an interrupt
  arriving with SP one word below a non-resident bank returned to a garbage
  bytecode address.

Not only the new spill-region path: ANY rotation stall straight after a command
did this, e.g. `stmwa; stmwd` where `stmwd`'s pop crosses into a non-resident
bank. The original VHDL pipeline never stalled, so every consumer was written for
one-shot commands. Commands now clear during a stall (fire once), and `jpc_wr` is
applied whether or not its cycle is frozen. Guard: `DecodeStrobeStallTest` — red
as *"asserted for 11 cycles, not 1"* for all ten commands across a 10-cycle
stall; its no-stall control passes either way.

**And a thrash, found the same way.** On every switch away from a deep thread
`Scheduler.run()` sets VP to the next thread's stack (~800 words below its own
SP). `rotNeedVp` rotated for it, but its target is one bank below the active bank,
so it never arrived: a 192-word fill per instruction until `setSP` followed.
Correct, and an unbounded cost in a context switch. VP now rotates only within one
bank of SP (`StackCacheArAccessTest`: one far local cost **769 DMA reads**, now 1).

**After all three:** `ThreadAll` on the stack-cache sim:

```
aDdarRaaphase1 tickA=4 ok
phase2 deepRan=1 sp=896 localsOk=1 ok
ThreadAll OK
```

— a periodic thread ticking while a second one, 896 words deep, is switched out
from its deepest frame and back, locals intact. That is also item 133's last arm.

**HARDWARE, 2026-10-02 — Wukong DDR3 (stack cache), with all of the above:**
`ThreadAll` **3/3** (the same `aDdarRaa` interleaving, deep thread at SP 896),
`DeepAll` **2/2**, `DoAll` **68/68**. Timing MET — but by **+0.006 ns** WNS, down
from +0.131 ns. The worst path is item 133's spill-region detection chain (the
decoded `selRda` → `rdaddr` → bank compare → `rotBusy` → the fetch stage's ROM
address, 14 levels); it was the worst JOP path in the +0.131 ns build too, ending
one register earlier. How much of the 0.125 ns is the command-clearing logic's
extra `rotBusy` fanout and how much is placement is not separated. Computing each
address source's residency from registers, ahead of the `selRda` select, would
take the address MUX and the compare off that chain; not done.

**The bytecode fetch's freeze proof was refined, not just relaxed.**
`BytecodeFetchStageFormal`'s "stall freezes jpc, jinstr and the dispatch address"
failed on the `jpc_wr` change, correctly: a `stjpc` landing during a freeze moves
`jpc` and so `jpaddr`. It now asserts that jpc moves during a freeze ONLY by
`jpc_wr`, to exactly the written value, and keeps the dispatch-address invariant
for every freeze without one. That exception is safe only because the
instruction waiting after `stjpc` is never a dispatch or an operand fetch, so
that is now a guard of its own: `StjpcFollowerTest` checks it over every
assembled ROM (true today: `nop` or `ldm jjhp`).

**CLOSED 2026-10-02.** `RtThread` still has no user in the tree but this test,
which is now the coverage that was missing. Guard: `jvm.ThreadAll` (phase 1 on
every build, phase 2 where there is a stack cache), `StackSpillGeometryTest`,
`DecodeStrobeStallTest`, `StjpcFollowerTest`.

---

**2026-10-01 — the item as found:**

**Found 2026-10-01** while trying to test item 133's context-switch path. MEASURED,
not inferred — the test prints both numbers before allocating:

```
phase1 shallow free=234188 need=261888 CONSTRUCT-THREW
ThreadAll INCONCLUSIVE (thread construction failed)
```

**A single `RtThread` cannot be constructed.** `RtThreadImpl.java:170` is

```java
stack = new int[Const.STACK_SIZE-Const.STACK_OFF];
```

and `STACK_SIZE` is a **hardcoded literal 65536** in `ConstGenerator.scala:216`,
emitted identically for every configuration, cache or no cache:

```scala
|	/** Size of the on-chip stack cache including microcode scratch area */
|	public static final int STACK_SIZE = 65536;
```

65536 is the **16-bit virtual SP range**, not any physical stack — the comment
describes something else entirely. So every thread reserves the maximum addressable
stack, 65,472 ints = **261,888 bytes**, however little it uses. The vehicle here had
234,188 free.

**SCOPE: every BRAM configuration in the tree.** Anything with under ~262 KB of free
heap after its image cannot create one thread. DRAM boards with megabytes would not
notice, which is why nothing has ever tripped over it.

**AND NOTHING HAS EVER RUN IT.** `startMission` appears nowhere outside the runtime
(`command grep` over the whole tree), and the only app use of `RtThread` is
**commented out** (`java/apps/JbeBench/src/jbe/lift/Control.java:36,55`). So
`Scheduler.run()`, the whole-stack save/restore and `RtThreadImpl`'s swap have never
executed. Same shape as the `lmul_sw` finding: an implementation nothing selects
gets no coverage. Note the save/restore ALSO carries item 133's AR defect
(`int2extMem`/`ext2intMem` address through `star` -> AR), so there are two
independent problems stacked in that path and this one hides the other.

**Fix shape:** size the save area from the configuration rather than from a
hardcoded virtual range — the physical stack for a non-cache build, and for a cached
one the actual spill extent, not 2^16. Until then `java/apps/JvmTests/src/jvm/ThreadAll.java`
reports INCONCLUSIVE rather than passing, which is the honest state.

**This blocks item 133's context-switch arm.** Not the mechanism — that is
established in RTL and confirmed empirically for the same AR path by
`jvm.DeepThrow` — but the test, which cannot run until a thread can exist.

<a id="item-162"></a>

### Item 162 — ~~the stack cache's spill-region detection is the Wukong DDR3's critical path~~ — CLOSED 2026-10-03, the Wukong SDR closes timing at 100 MHz

**CLOSED 2026-10-03 — the cheap option, decided.** The DDR3 boards' ~0.1 ns is
ACCEPTED; the restructure that would buy real margin is
[item 163](#item-163), optional. The Wukong SDR, the one build actually failing:

- **80 MHz was tried first and does not run.** The first 80 MHz build reported
  WNS -3.616 ns — every failing path a debug crossing to the 50 MHz `sys_clk`
  that the single-core flow never constrained ([item 159](#item-159); it read
  `wukong_sdr_cdc.xdc` only in the SMP flow). With the constraint: MET
  +0.282 ns. On hardware: the download checksums, and the program never prints
  a line, on both clean attempts (a third captured nothing either way). The SDRAM interface has only ever run at 100 MHz
  with its -3.0 ns clock lead: [item 164](#item-164).
- **100 MHz on the closure directives instead.** The single-core SDR flow was
  the one JOP build on this board still on Vivado's DEFAULT flow ("the SDR JOP
  builds have margin" — measured before the stack cache). With
  `TIMING_DIRECTIVES`: **MET, WNS +0.026 ns**. On the Wukong SDR, `hw_verify.py`:
  **DoAll 68/68, DeepAll 2/2, ThreadAll 2/2** — the first passes of this preset
  on a bitstream that meets timing, and items 133 and 160 confirmed on a second
  memory path.
- **The clock IP now follows the build.** The flow linked the shared 100 MHz
  `sdr_clk` whatever the preset said; it now picks the IP root from the build's
  own summary and `fpga/scripts/check_clk_ip.py` refuses one at another
  frequency (red-tested: it rejects the 80 MHz IP for a 100 MHz build).

Guard: `fpga/scripts/test_check_clk_ip.py` (in `make check-build`) for the IP
check; `hw_verify.py` refuses a timing-violated bitstream. Nothing checks timing
closure itself until a bitstream is built — the reason this item existed.

**Found 2026-10-02**, building the item 160 fix for hardware. `wukongDdr3`, final
post-route report (`timing_summary.rpt`): **WNS +0.006 ns**, WHS +0.070 ns, all
constraints met. The build before item 160's DecodeStage change met by +0.131 ns,
and the pre-item-133 control by +0.107 ns.

The worst path is item 133's detection chain: `fetch/ir_reg` → the decoded
`selRda` → the `rdaddr` MUX → the per-bank range compare (two CARRY4) →
`rotBusy` → the fetch stage's freeze → the microcode ROM address
(`romAddrReg_reg_rep_1/ADDRARDADDR`), 14 logic levels, 9.376 ns. The +0.131 ns
build's worst JOP path was the same chain, ending one register earlier
(`stackStg/..._reg/CE`).

**Not separated:** how much of the 0.125 ns is the command-clearing logic's extra
`rotBusy` fanout (item 160 added `stall` to ~25 decode registers) and how much is
placement. A control build — item 160's RTL without the DecodeStage change —
settles it; reasoning will not.

**Why it matters beyond one board.** Every stack-cache build carries this chain,
and only `wukongDdr3` has been rebuilt since: the DB_FPGA DDR3
(`xc7a100tDbSerial`) and the Wukong SDR/SMP timing records predate it. A met
build at +0.006 ns is a valid result; the same chain on a fuller or faster build
need not be.

**The obvious fix:** compute each address source's residency (vp0..3, vpadd,
ar) from registers, in parallel, and select with `selRda` at the end. That takes
the address MUX and the compare off the decode-to-freeze chain (estimated
~1.5-2 ns), at the cost of ~36 more 16-bit compares per core. Not done.

**2026-10-03 — INVESTIGATED. The margin was never there, and one board has been
failing all along.**

*Fanout hypothesis: ruled out.* A control build of item 160's RTL WITHOUT the
DecodeStage change: +0.050 ns, against +0.006 with it — 0.04 ns, inside the
spread of five closely related Wukong DDR3 builds (+0.006 to +0.131). Vivado is
deterministic for identical input (the same RTL rebuilt gave +0.006 twice), so the
spread is placement sensitivity to small netlist changes, ±0.06 ns or so.

*The obvious fix: measured, and it does not pay on its own.* Residency per
address source, selected last, built: the detection chain fell from 14 levels to
12, WNS went +0.006 -> **+0.035**, for **+297 LUTs**. The worst path did not go
away; it became a PRE-EXISTING chain of almost the same depth into the same
endpoint — IR -> `selSmux` -> `smuxSignal` -> active-bank compare ->
`needsRotation` -> `rotBusy` -> the fetch freeze -> the microcode ROM address.
Reverted from `main`; kept on the local branch `item162-per-source-residency` (one commit, not pushed).

*The near-critical population*, `report_timing -max_paths 40` on the routed
Wukong DDR3, four families, all the stack cache's SAME-CYCLE rotation decisions:

| family | slack | path |
|---|---|---|
| A | +0.006 | IR -> selRda -> `rdaddr` -> bank compare -> rotBusy -> fetch ROM address (item 133's detection) |
| B | +0.121 | `activeBankIdx` -> active base -> victim distance subtract/compare -> victim choice -> bank-base register CE (the September victim-by-address fix) |
| C | +0.238 | IR -> SP mux -> rotation decision -> bank-base register D |
| D | +0.270 | IR -> `rdaddr` -> bank RAM read address, selected by rotBusy |

*The other cached builds — the record that had decayed.* Built at the committed
state and, as CONTROLS, at `7cdc4a7` (the last commit before item 133's RTL):

| build | `7cdc4a7` (pre-133) | `744a22f` (now) | change |
|---|---|---|---|
| Wukong DDR3 (`wukongDdr3`) | +0.107 | +0.006 | −0.10 |
| DB_FPGA DDR3 (`xc7a100tDbSerial`) | +0.127 | +0.068 | −0.06 |
| **Wukong SDR (`wukongSdram`)** | **−0.363 VIOLATED** | **−0.295 VIOLATED** | +0.07 |

Mixed signs: this session's RTL did not cost a measurable margin. But **the Wukong
SDR at 100 MHz misses timing, and did BEFORE item 133** — family B, 14 levels,
bank-base register to bank-base register CE through the victim selection. No timing
record for it existed in the tree; `hw_verify.py` would refuse that bitstream. The
DB_FPGA's 2026-09-15 record (+0.298) was stale too: +0.127 before this session.

**What would actually buy margin** — each step moves the limit to the next
family, so they only pay together:
1. Family B: do the victim-dependent bank-descriptor updates (base, resident,
   dirty) in the state AFTER IDLE, from the registered `rotVictimIdx` /
   `rotTargetBase`, and register the victim choice itself (one settle cycle after
   any change to `activeBankIdx` or a base). Fixes the SDR's failing family.
2. Family C and the SP-mux chain: the same per-source treatment for `sp`, `spm`,
   `spp` and `A` that families A/D get from the reverted patch.
3. Family A/D: the reverted per-source residency patch.

Or, cheaper: run `wukongSdram` at the 80 MHz that its `sdr80` clock IP already
provides, and accept ~0.1 ns on the DDR3 boards.

<a id="item-163"></a>

### Item 163 — OPTIONAL: restructure the stack cache's same-cycle rotation decisions for timing margin

**Filed 2026-10-03, optional by decision** ([item 162](#item-162) took the cheap
route). Every stack-cache build sits within ~0.1 ns of failing at 100 MHz —
Wukong DDR3 +0.006, DB_FPGA DDR3 +0.068, Wukong SDR +0.026 on the closure
directives (-0.295 on the default flow) — and it is not one path but a FAMILY:
the stack cache decides, combinationally and in the cycle it is needed, whether
to rotate, which bank to evict and whether an access must go to the spill
region, and each decision is 12-14 logic levels.

| family | worst slack (Wukong DDR3) | path |
|---|---|---|
| A | +0.006 | IR -> selRda -> `rdaddr` -> bank compare -> rotBusy -> fetch ROM address (item 133's spill-region check) |
| B | +0.121 | `activeBankIdx` -> active base -> victim distance subtract/compare -> victim choice -> bank-base register CE |
| C | +0.238 | IR -> SP mux -> rotation decision -> bank-base register D |
| D | +0.270 | IR -> `rdaddr` -> bank RAM read address, selected by rotBusy |

**Measured: fixing one moves the limit to the next.** Step 3 alone (the
spill-region check by per-source residency) took family A from 14 levels to 12
and WNS from +0.006 to +0.035, for +297 LUTs — because a pre-existing chain of
nearly the same depth (the SP-mux decision) took over. It is kept on the local
branch `item162-per-source-residency`. The three steps only pay together:

1. **Family B and C — the bank descriptors.** Do the victim-dependent updates
   (base, resident, dirty) in the state AFTER IDLE, from the registered
   `rotVictimIdx`/`rotTargetBase`, and register the victim choice itself (one
   settle cycle after any change to `activeBankIdx` or a base, so it is never
   used stale). Both failing families end at the bank-base registers.
2. **The SP-mux decision.** Per-source predicates for `sp`, `spm`, `spp` and
   `A` (in active bank, covered, VP bound), selected by `selSmux` last.
3. **Family A and D.** The branch above.

Cost: a few hours on a subtle controller, and LUTs per core (~300 for step 3
alone); every SMP SDR build pays them per core. The safety net is good now:
`StackCacheArAccessTest`, `StackCacheFlushTest`, `DecodeStrobeStallTest`,
`jvm.DeepAll`, `jvm.ThreadAll`, `JopSmpStackCacheSdramSim`. Worth doing if a
cached build has to run faster, gets fuller, or a margin of ~0.1 ns starts
costing failed builds.

**2026-12-10: no longer optional in effect.** `xc7a100tDbEth`'s make flow now
MISSES on family A (−0.313 ns, closure directives on), and 13 placer runs on
the DB_FPGA presets spread −0.442..+0.207 ns -- see [item 168](#item-168).
Items 8 and 168 wait on this one.

<a id="item-164"></a>

### Item 164 — ~~the single-core Wukong SDR does not run at 80 MHz, although every timing constraint is met~~ — CLOSED 2026-10-10: the clock IP gave the SDRAM a different frequency from the logic

> **CLOSED 2026-10-10 — confirmed on the Wukong itself.** `wukongSdram 80`
> (`make jop-sdram-build SDR_JOP_MHZ=80`) on an IP regenerated with
> `-eth_mhz 80` (`make sdram-create-ip-mhz SDR_MHZ=80`): 50 MHz x 16 = 800 MHz,
> /10 on BOTH outputs, SDRAM clock -85.5 deg. Timing MET (+0.483 ns, closure
> directives). **DoAll 68/68, 2/2 runs** via `hw_verify.py wukongSdram 80`. The
> build that never printed a line now passes the whole suite, with nothing else
> changed. Red first on this board too: `check_clk_ip.py` refuses the original
> 2026-09-22 `-sdr80` IP ("SDRAM clock 80.5147 MHz, system clock 79.9270 MHz").
>
> Guard: `fpga/scripts/check_clk_ip.py`, run by both boards' SDR JOP build before
> Vivado. It computes the ACTUAL CLKOUT0/CLKOUT1 frequencies and refuses an IP
> where they differ or where the system clock is >0.2 % off the build. It was
> proved red on both boards' broken `-sdr80` IPs. Second line:
> `create_sdram_clk_wiz.tcl` refuses to generate such an IP. Not run in CI:
> CI has no Vivado and no IP, so this is a build-time guard.

> **ROOT CAUSE FOUND 2026-10-10 — the clock IP gives the SDRAM a different
> FREQUENCY from the logic.** Not the SDRAM interface, not 80 MHz as a speed.
> `create_sdram_clk_wiz.tcl` always asks for three outputs on one VCO: system,
> SDRAM (system, shifted), and `clk_125` for the GMII. 80 and 125 MHz have no
> common VCO in range (LCM 2000 MHz, against 1200/1600), so clk_wiz
> compromises: a FRACTIONAL divide on CLKOUT0, the only MMCM output that has
> one, and an INTEGER divide on CLKOUT1.
>
> | IP | VCO | CLKOUT0 (logic) | CLKOUT1 (SDRAM) |
> |---|---|---|---|
> | Wukong `-sdr80` (50 MHz in) | 1368.75 MHz | /17.125 = **79.93** | /17 = **80.51** |
> | i9+ `-sdr80` (25 MHz in), first IP | 1131.25 MHz | /14.125 = **80.09** | /14 = **80.80** |
> | 50, 75, 100 MHz (both boards) | multiples of 125 too | integer | same integer |
>
> Two clocks 0.6-0.9 % apart slip a whole cycle every ~1.4 us, so every SDRAM
> access lands at a drifting phase. Each is timed as an ideal clock, so STA is
> MET; the download checksum is computed over the received stream, so it passes;
> the program then reads its own image back corrupt and never prints. The
> achieved CLKOUT1 phase (-84.706 / -83.571 deg, not the -86.4 asked) was the
> visible trace.
>
> **Reproduced on a second board**: the Colorlight i9+ (XC7A50T, 25 MHz input,
> M12L64322A) failed the same way at 80 MHz while 50 and 75 MHz ran. That was the
> discriminating test: the same failure on different silicon, PLL input and
> SDRAM chip had to be in something DERIVED from the frequency. The RTL diff
> between the 75 and 80 MHz builds is six constants, all correct; the MMCM
> settings were the difference.
>
> **Fixed** for that board, red then green:
> - `check_clk_ip.py` now computes what CLKOUT0 and CLKOUT1 ACTUALLY produce and
>   refuses an IP where they differ, or where the system clock is off by >0.2 %.
>   Before the change it passed both broken IPs ("80 MHz ... ok"); after it
>   refuses them and still accepts 50/75/100. It reads the `MMCM_*` fields even
>   for a PLL: clk_wiz leaves `PLL_*` at defaults (x4, /1).
> - `create_sdram_clk_wiz.tcl` refuses to generate such an IP, and gains
>   `-eth_mhz` (default 125, so the Wukong's IPs are unchanged) and `-primitive`.
>   The i9+ passes `-eth_mhz <its MHz>`: the port stays, its frequency no longer
>   constrains the VCO, and 80 MHz comes out 800 MHz / 10 on both outputs.
> - i9+ at 80 MHz on that IP: DoAll 68/68 2/2, timing MET (+0.208 ns, -1 part).
>
> ~~**Still open, for the Wukong only:** regenerate its 80 MHz IP with
> `-eth_mhz 80` (no GMII in `wukongSdram`) and run DoAll. The prediction is that
> it runs.~~ Done -- it runs; see CLOSED above.

> **CORRECTED 2026-10-06.** Two statements below were wrong when written, and the
> record to refute them was already in this file. The 2-core SMP flow
> (`jop-sdram-smp-build`) has linked its OWN clock IP at its own frequency since
> `dbb8d34` (2026-09-23) -- `build/ip/qmtech-xc7a100t-wukong-sdr75` is a 75.0 MHz
> clk_wiz with the same -3.0 ns SDRAM lead -- and `wukongSdrSmp 2 75` ran on this
> board: `SmpCacheTest` PASS, `SmpDeepFlush` (two banks, three banks, rotation),
> `SmpGcTest` 3/3, and item 161's 75 MHz and 70 MHz arms
> ([item 133](#item-133)'s journal). So the -3.0 ns lead is validated at 75 and
> 70 MHz, and the failure is specific to THIS build at 80 MHz: single-core
> `wukongSdram` (`burstLen = 0`, its own top) or 80 MHz itself. Only the
> single-core flow's per-frequency IP is new in item 162.

**Found 2026-10-03** trying [item 162](#item-162)'s cheap option. `wukongSdram`
at 80 MHz: the clock IP is right (80 MHz, SDRAM clock -86.4 deg = -3.0 ns, the
shift held in nanoseconds), the build MEETS every constraint (+0.282 ns, with
`wukong_sdr_cdc.xdc`), the console answers at 2 Mbaud (the ready byte arrives),
and the download checksums (`Download OK (checksum 0xbe053157)`). Then the
program never prints a line — not the first `Small boot` — in 60 s, on both
clean attempts (a third captured nothing either way). The identical images run at 100 MHz (DoAll 68/68).

**So static timing says the SDRAM interface works at 80 MHz and the board says
it does not.** ~~The -3.0 ns SDRAM clock lead has only ever been validated at
100 MHz.~~ (Wrong -- see the correction above.) Unestablished: whether reads, writes or both fail (the download
checksum is computed over the received stream, so it cannot tell), and what the
constraints are missing. Suspects, none tested: the read-capture relationship
at a 12.5 ns period, the generated XDC's SDRAM I/O delays, the controller's
CAS-latency choice at that frequency.

~~**WHY IT MATTERS BEYOND THIS PRESET.** The 2-core SDR flow runs at 75 MHz
([item 31](#item-31): MET +0.315 ns) and nothing records it ever running on
hardware. If the SDRAM interface needs 100 MHz, that flow has a timing result
and no working board. One `SmpGcTest` run on the 75 MHz bitstream settles it.~~
(Wrong -- that flow has run on this board at 75 and 70 MHz; see the correction
above.)

<a id="item-165"></a>

### Item 165 — ~~a GC halt stops a core only at its next memory access, so a collection can run while another core executes, and without a stack cache corrupt that core's locals~~ — CLOSED 2026-11-12: a halted core stops at its next bytecode boundary and is acknowledged only once stopped; on the board an unfixed control computed wrong sums and the fixed build none

**CLOSED 2026-11-12: fixed in RTL, and verified on the board against an
unfixed control.** Both parts of the fix named below:

1. **A bounded stop.** `sys_gcstop` (`jvm.asm`) is `wait; wait; nop nxt`,
   appended to the file so that no other microcode address moved: three ROM
   words in each variant, and jump-table entry 0xF2 (`JopInstr`'s reserved
   `resF2`, which Jopa now reports as `sysGcStopAddr`). While `gcFlushReq` is
   high -- another core's GC halt, and this core no lock owner -- the bytecode
   fetch dispatches it in place of the next bytecode, with the jpc increment
   suppressed as for an exception. Priority is exception > GC stop >
   interrupt, and an interrupt is not acknowledged on a dispatch the stop takes,
   so it stays pending. The halt is part of `bsy`, so the second `wait` holds
   the core at that bytecode boundary until the release, and `nxt` then
   dispatches the bytecode that waited. `JopCore` registers the request first,
   keeping the lock manager's cross-core arbitration off the microcode-address
   path; a cycle late costs at most one more bytecode.
2. **An acknowledgement that means stopped.** Each core reports `coreStopped`
   (`JopCore`): held on a `wait` (`FetchStage.atWait`) with no pending store,
   compute-unit operation or stack-cache transfer (`JopPipeline.waitHeld`), no
   stack write still landing (`StackStage.writesQuiet`), its memory controller
   IDLE and no device busy. `CmpSync` and `Ihlu` AND it into `othersHalted`
   beside `halted` and `stackFlushed`. A halted core cannot leave such a wait,
   so once the acknowledgement rises it stays up until the release.

**Three of those terms were found by the probe, not reasoned out first.**

- **The card-table clear's busy** is the collector's own sweep, which the
  cluster drives into every core. Counted in `coreStopped`, it dropped the
  acknowledgement once per collection, during the collector's own card clear.
- **The memory controller's `!busy`** is also true in the cycle a response
  arrives and in the one-cycle exception states, so `coreStopped` uses its
  IDLE state.
- **A stack write still landing.** The last instruction before the wait writes
  its bank a cycle after decode and marks it dirty a cycle after that, so
  "stopped and flushed" read true for one cycle before that write and the flush
  it triggered. The acknowledgement rose and fell after 1 cycle, twice in 8
  collections. It now waits for the second flush: 4,270-4,278 cycles in those
  collections instead of ~2,135.

**Green 2026-11-12,** the three runs that were red:

| run | collections | acknowledgement | core 1 after it: executed / memory transaction | result |
|---|---|---|---|---|
| `JopSmpStackLoopSim`: no stack cache | 8 | 5 cycles after the halt, never withdrawn | 0 / 0 | every pass right |
| `JopSmpStackLoopCacheSim`: stack cache | 8 | after its flush, never withdrawn | 0 / 0 | every pass right |
| the same, running `SmpGcTest.jop` | 16 | after its flush, never withdrawn | 0 / 0 | `SMPGC OK` |

Core 1 now runs 3-4 cycles into each collection, its way to the stop, all of
them before the acknowledgement.

**Regressions, all on the final RTL:**

- **What CI runs.**
  - The README walk-through, steps 1-8, in a cold clone: OK, including JopSim
    (3b) and the two-core GC simulation (8).
  - The four JVM suites, judged by `check-doall-log.sh`: 68/68, 68/68, 68/68,
    and DeepAll 4/4.
  - Formal: 147 passed. CI's simulation tests: 739 passed, 1 ignored. The
    `hardware` project's tests: 12 passed. Verilog generation: OK.
- **What CI does not run.**
  - `JopSmpStackCacheSdramSim`: STACKROOT OK through 6 minor collections, and
    `SMPGC OK`.
  - `SmpDeepFlush` under the probe: OK (three banks and rotation); 6
    collections, the acknowledgement never withdrawn.
  - `JopJvmTestsSmpBramSim`: 68/68 on two cores. `ParkLoopStallReadTest`: pass.
  - `JopGcHaltDeadlockSim`, 4 cores with CmpSync (a diagnosis harness, not
    pass/fail): neither a crash nor a wedge in 75M cycles. It ended
    "inconclusive" in `SmpGcTest`'s phase 2, with 9 minor collections and
    `lost 0`; its own check reads "Stop-the-world HOLDS". A control run on
    the unfixed tree is IDENTICAL at every 2M-cycle checkpoint to the end --
    collections, phase, and each core's live-tick count -- and ends the same
    way, so the CmpSync-contended stretch from 40M with no collection is not
    this fix's.
- **Each new property was proved able to fail, each with its own mechanism
  broken in a copy:**
  - `stopped` dropped from the acknowledgement: both "not stopped" properties
    fail.
  - jpc advanced on a GC-stop dispatch: the bytecode-fetch property fails on its
    jpc assertion.
  - The jump table's GC-stop branch disabled: "GC stop outranks an interrupt"
    fails, but only at BMC depth 4. At the file's depth 2 none of
    `JumpTableFormal`'s four assertions had ever been checked; all four now run
    at depth 4 and hold.

**Guard:**
- **Simulation.** `JopSmpStackLoopSim` and `JopSmpStackLoopCacheSim` (the
  latter also with `SmpGcTest.jop` and `SmpDeepFlush.jop`) fail on any cycle
  core 1 executes, or has a memory transaction in flight, after the
  acknowledgement. Not run by CI.
- **Formal.** `CmpSyncFormal` and `IhluFormal`: "othersHalted is FALSE while a
  halted core has not stopped", with Ihlu's control. `BytecodeFetchStageFormal`:
  "a GC stop dispatches sys_gcstop, leaves jpc on the bytecode, takes no
  interrupt". `JumpTableFormal`: "GC stop outranks an interrupt when no
  exception", at BMC depth 4 ([item 180](#item-180)).

**On the board, 2026-11-12.** EP4CGX150, `ep4cgx150Smp 8 50`, the
arbiter-limited configuration: 8 cores at 50 MHz. Both bitstreams meet timing
(worst setup slack +0.526 ns for the control). The control is the unfixed
commit `3ec4496` with the same app. All runs via `hw_verify.py`, transcripts in
`build/ep4cgx150Smp-8-50/hw_verify.run*.txt`.

| bitstream | `SmpStackLoop`, 7 cores looping, 8 minor collections | `SmpGcTest` |
|---|---|---|
| unfixed control | **FAIL: 51 wrong sums in 1,736 passes, on all 7 cores** (first 176,090,761) | -- |
| fixed | OK, 3 of 3 runs: 1,687 passes, 0 wrong | `SMPGC OK`, 3 of 3: `minors 10 verified 192 errors 0`, `lost 0`, `haltLeak 0`, STACKROOT OK |

The fixed build makes fewer passes in the same collections because its looping
cores now actually stop for each one.

- **No area cost:** the two 8-core builds use 96,425 and 96,436 logic elements.
- **`SmpStackLoop` changed on the way.** It now keeps every result per core.
  Its first 8-core run stalled because all cores shared one `cpuId` static and
  read back each other's ids; each core now reads `IO_CPU_ID` itself.
- **Twelve cores at the default method cache did not fit.** `ep4cgx150Smp 12 36`
  at `13/6` failed after 6 h 59 min: Quartus gave up routing twice on regional
  congestion, and its last attempt ended with routing resources still needed by
  more than one signal, "Can't fit design in device". That is what [item
  1](#item-1) has recorded since 2026-08-23 -- at 12 cores only the `14/5`
  method cache routes -- so it says nothing about this fix. The 12-core `14/5`
  build was not tried. (The commit that closed this item put the failure down to
  the design growing since August, at "~98% of the device"; both were wrong.)

*Below: the investigation, as recorded before the fix.*

**Investigated 2026-11-12: a GC halt stops a core only at its next memory
access, and the acknowledgement does not wait for that.**

- **Why.** The halt reaches a core as `bsy`, and the fetch stage freezes on
  `bsy` only at a microcode `wait` (`pcwait && io.bsy`, `FetchStage`). In
  `jvm.asm` the local loads and stores, `iinc`, arithmetic, `goto` and the `if*`
  branches have no `wait`, so a loop built from them never stops for a
  collection. Without a stack cache the acknowledgement is `halted` alone, one
  cycle after the halt; with one it is `halted && stackFlushed`, which a running
  core keeps undoing.
- **The collector reads the acknowledgement once** (`GC.java`,
  `while (Native.rd(Const.IO_GC_HALTED) == 0) spins++;`). The comment on
  `gcFlushReq` in `Sys.scala` says a re-dirtied bank "degrades to waiting, never
  to a collector running against a live mutator". That holds only until the
  spin exits.
- **The probe.** `SmpStackLoop` (`java/apps/Small`): core 1 sums 0..19,999 in
  locals, pass after pass, and checks each pass against 199,990,000; core 0
  allocates through 8 minor collections. `StackLoopProbe`
  (`JopSmpStackLoopSim.scala`) counts, in the RTL, the cycles core 1 executes
  while marked halted, and after core 0's acknowledgement.

| run | collections | acknowledgement | core 1 executed after it | result |
|---|---|---|---|---|
| `JopSmpStackLoopSim`: 2 cores, BRAM, no stack cache | 8 | 1 cycle after the halt, never withdrawn | 168,051 cycles, ~20,900 per collection; 157 of them while the root port held its read address | **8 of 9 passes wrong** (first 925,480) |
| `JopSmpStackLoopCacheSim`: `wukongSdrSmpSim 2`, SDRAM, stack cache | 8 | rose 190 times, withdrawn 189 times while held, after 2-2,120 cycles | 2,861 cycles | every pass right |
| the same, running `SmpGcTest.jop` | 16 | rose 17 times, withdrawn once, after 3 cycles | 6 cycles, at most 2 per collection | `SMPGC OK`, STACKROOT OK |

- **The wrong sums are another core's collection reaching into this one's
  locals.** Without a stack cache the collector reads core 1's stack words
  through the root port, and while it reads, that port REPLACES the core's own
  stack-RAM read address (`effectiveRdAddr`, `JopCoreConfig.scala`). A halted
  core that is still running reads the words being scanned in place of its
  locals. That is every SMP build without a stack cache -- all of them but the
  SDR builds on the Wukong and the i9+ (`JopConfig.effectiveUseStackCache`),
  so every validated EP4CGX150 and Wukong DDR3 SMP build.
- **With a stack cache nothing takes the read port,** because the collector
  reads the spill region instead. But the acknowledgement still comes and goes
  while core 1 runs, so the collector's one spin can exit with core 1 executing
  and its spill region going stale behind it.
- **Why the hardware results are clean.** `SmpGcTest`'s and `SmpDeepFlush`'s
  mutators touch memory constantly, so they reach a `wait` within a bytecode or
  two -- 6 cycles after the acknowledgement in 16 collections, above. Neither
  holds a core in memory-free code across a collection.
- **Not measured:** the memory operation that brings a core to its `wait` is
  issued, and executes, inside the stop-the-world.

**A fix needs two parts** (both implemented 2026-11-12, above):

1. **The acknowledgement must mean stopped:** halted, frozen on a `wait` (not on
   the stack cache's rotation stall), memory controller idle, and flushed. That
   stays true until the halt is released. On its own it turns the corruption
   into a collector that waits as long as a memory-free loop runs -- for ever
   behind `for (;;) { }`, which is how both probes' core 1 ends.
2. **The stop must be bounded:** at its next bytecode boundary a GC-halted core
   is dispatched to microcode that waits, the way `sys_int` and `sys_exc` are
   (`JumpTable`), with the jpc increment suppressed as it is for an exception.
   Every core then reaches a `wait` within one bytecode.

**Guard, once fixed:** `JopSmpStackLoopSim` and `JopSmpStackLoopCacheSim`, red
today on "core 1 executed N cycles after the collector's acknowledgement", and
`SmpGcTest.jop` under the same probe.

*Below: the record as filed on 2026-10-06.*

**Found 2026-10-06** by `ParkLoopStallReadTest`, [item 161](#item-161)'s vehicle:
the real `JopCore` as core 1 of 2, halted for a GC at 24 phases of its park loop.
MEASURED in simulation:

- the stall it prints is ~770 cycles at 14 of the 24 phases and ~1,465 at the
  other 10 -- at those the flush ran TWICE;
- a temporary probe of `gcFlushDone` (not committed) at those 10 phases: it went
  TRUE when the first flush finished, then FALSE 2-6 cycles later with a bank
  dirty again, and true again after the second flush. At the other 14 it went
  true once and stayed.

**WHY.** A halt reaches the core as `bsy`, which freezes it only at a `wait`
(`pcwait && bsy` in `FetchStage`). A halted core keeps executing until it gets
there, and when the halt lands past the park loop's `wait`s it pushes again
(`ldmrd`, `ldi io_signal`) after the first flush. `StackStage`'s flush trigger
states the opposite: *"Nothing can dirty a bank meanwhile -- the core is
halted."* [Item 133](#item-133)'s defect B found that assumption false for a lock
OWNER, which is not halted at all, and `gcFlushReq := gcHaltActive && halted`
fixed that case. This is the same assumption failing for a core that IS halted.

**WHY IT MIGHT MATTER.** `othersHalted` is every other core's
`halted && stackFlushed`, and the collector's cross-core root scan rests on
exactly that (`GC.scanOtherCoreRoots`): *"This is sound only because a halted
core is also a FLUSHED one ... the collector's spin on IO_GC_HALTED already
waited for every dirty bank to be written out."* If that spin samples the
acknowledgement inside the window, the collector reads core 1's SP and spill
region while core 1 is still executing and before its second flush; a reference
pushed out of A/B in between would be in neither place it looks.

More generally, a HALTED core is not a STOPPED one until it reaches a `wait`. A
mutator in code that touches no memory -- local arithmetic, `aload`/`astore`,
branches -- can keep running, and moving references between its own stack slots,
after the acknowledgement. [Item 157](#item-157)'s `IO_GC_MUTATOR` / `haltLeak`
cannot see this: it counts cycles of `haltViolated`, a core NOT marked halted,
not a marked core that is still executing.

**NOT ESTABLISHED.** Whether the collector's poll loop can sample a 2-6 cycle
window at all; whether any reference can move inside it; how far a real mutator
runs between a halt and its next `wait` (every bytecode that touches the heap
waits); and what `SmpGcTest`'s and `SmpDeepFlush`'s clean hardware results bound.
No failure has been attributed to it.

**FIRST STEPS.** Count, in a two-core simulation, how often `othersHalted` reads
1 and then 0 within one stop-the-world. Then decide what the acknowledgement
should mean -- e.g. acknowledge only a core that is halted AND frozen at its
`wait`, which would also make `stackFlushed` final.

**No guard.** Open.

<a id="item-134"></a>

### Item 134 — the array-cache line fill is 0.0 % of Kfl's stall, and the benchmark that would show otherwise was never reached

**Measured 2026-09-01** on real SDR (`DoAppMemTimeSdrSim`, W9825G6JH6 at 80 MHz,
single core, `burstLen = 0` — the serial fill path):

| category | txns | stall cyc | stall % | cyc/txn |
|---|---|---|---|---|
| idle/direct | 3,166,392 | 26,269,610 | 41.9 % | 8.30 |
| statics | 2,545,277 | 25,764,278 | 41.1 % | 10.12 |
| element | 225,598 | 3,160,953 | 5.0 % | 14.01 |
| bytecode fill | 2,259 | 2,931,895 | 4.7 % | 1297.87 |
| handle deref | 225,662 | 2,512,581 | 4.0 % | 11.13 |
| bounds check | 225,608 | 2,048,757 | 3.3 % | 9.08 |
| **A$ line fill** | **244** | **2,344** | **0.0 %** | 9.61 |

**244 line fills in 203 million cycles.** Making the array fill infinitely fast
would save 0.0037 % of Kfl's stall. Neither bursting it nor pipelining it is
worth anything on this benchmark, and no design work should proceed on Kfl
evidence.

**The run did not reach Lift, which is the one that matters.** It hit the
400 M-cycle cap during UdpIp (UART tail: `Kfl 12992 1/s ..UdpIp`). Lift is
**78 % indirection** on BRAM ([item 50](#item-50)) — the only benchmark in the
suite where array and handle traffic dominates. So the honest state is: *refuted
for Kfl, unmeasured for the case that motivated the question.*

**What a fix would even be, for when that measurement exists.** Two different
things sit under "burst the array cache":

1. **Bursting** — already implemented (`AC_FILL_CMD` issues one command with
   `length = fieldCnt*4-1`) and already live on SDR SMP via
   [item 130](#item-130)'s override. Replaces 4 × latency with latency + 4:
   on this SDR roughly 34 cycles down to 12.
2. **Pipelining the non-burst fill** — `BC_FILL_LOOP` issues the next read in
   the SAME cycle its response fires; `AC_FILL_WAIT` returns to `AC_FILL_CMD`
   and issues a cycle later. The array fill therefore pays one dead cycle per
   element that the method-cache fill does not. Worth ~1 cycle in 9.6, i.e.
   ~10 % of the fill — **not** the 3x that bursting gives. The cheap fix is not
   the big one.

**And bursting is not a free performance knob** — `e252ecd` enabled it on SDR
SMP for CORRECTNESS: *"Burst reads prevent A$ interleaving corruption on SDR
SDRAM SMP. DDR3 doesn't need bursts: LruCacheCore serializes all access."* The
mechanism of that corruption is not recorded anywhere, and the DDR3 half of the
rationale is now conditional: `l2MshrCount` defaults to 1 (still serialising),
but `wukongDdr3SmpMshr`-style presets raise it, which voids the stated reason
for their own `burstLen = 0` — and those are the presets the DDR3 MSHR scaling
numbers were taken on. **Settle what the corruption actually was before turning
bursting on or off anywhere.**


<a id="item-135"></a>

### Item 135 — the shell's `grep` is a ugrep wrapper that SILENTLY returns nothing for a common invocation

**Found 2026-09-02** by boundary review B6, which caught it only because a
differently-shaped follow-up search contradicted its own earlier result.

`grep` in this environment is a shell function wrapping **ugrep** with `-G` and
`--ignore-files`. With `--include=<glob>` and a recursive root of `.` it returns
**zero hits for files plain grep finds**. Demonstrated here:

```
$ grep -rn --include=*.java "METHOD_MAX_SIZE" . | wc -l
0
$ command grep -rn --include=*.java "METHOD_MAX_SIZE" . | wc -l
5
```

It behaves when the root is a subdirectory (`java/` rather than `.`).

**Why this is a project-level problem and not a shell annoyance.** The whole
boundary-review method rests on one rule — *an absence in one file is not an
absence* — and its enforcement is an exhaustive search. A search tool that
answers "nothing, anywhere" when the truth is "five hits" turns that rule
inside out: it manufactures exactly the false negative the method exists to
prevent, and it does so silently, with an exit status that looks like a clean
result. B6 recorded two intermediate conclusions it had to withdraw.

**Already re-verified.** Every absence claim this session was re-run under
`command grep`, and all three survived: `clrBusy` read by nothing before
[item 131](#item-131)'s fix; the five `ArrayCache` references behind
[item 128](#item-128); `spOv` read only by `JopPipelineTestRom` and `StackTest`
([item 133](#item-133)). The wrapper did not cost a wrong conclusion here, but
that is luck rather than method.

**How to apply:** use `command grep` for any claim of the form "X appears
nowhere" or "nothing reads Y". A `--include` glob with a `.` root is the shape
to distrust. Where the claim is load-bearing, prefer evidence from a generated
artefact over any search at all — B6's ground truth came from
`HelloWorld.jop` and the `.link.txt` dump, and [item 130](#item-130)'s came from
elaborated Verilog; neither can be defeated by a search tool.


<a id="item-136"></a>

### ~~Item 136~~ — a String LITERAL had no valid `OFF_TYPE`, so `instanceof String`, `(String)` and `String[]` stores all failed — **FIXED 2026-09-03**

> **CORRECTED 2026-09-10 (audit of closed items).** *"The only MISS remaining in
> the suite is `arraylength-NPE`"* was closed by [item 129](#item-129) on
> 2026-09-04. There is no MISS remaining; `DoAll` is 68/68.
>
> Still unguarded: the write barrier's conservative handle bound now holds at
> **all six** grey-list push sites, but nothing prevents a seventh unscreened
> copy — which is exactly how [item 141](#item-141) recurred.

**Found 2026-09-02** by boundary review B8, **empirically reproduced with a
control**, and **verified independently against the shipped image**. This is a
regression, not an ancient wart.

**The two halves.** `StringInfo.java:113-121` emits a link-time literal as a
String handle and a `char[]` handle packed together, so word `+3` of the String
is the ARRAY LENGTH:

```
+0  addr+4          String handle -> first field
+1  strcli.methodsAddress    String mtab
+2  addr+5          char[] handle -> first element
+3  string.length()          "array length in the handle"
+4  addr+2          the `value` field
```

`JVM.java:808` (and `:852`) reads `Native.rdMem(objref + GC.OFF_TYPE)` with
`OFF_TYPE = 3` and `IS_OBJ = 0`. For any non-empty literal that word is the
length, so `type != IS_OBJ` and the reference is diverted to
`JVMHelp.arrayCastOk`, which returns false for a non-array target class whose
`CLASS_SUPER > 0` — and `java.lang.String`'s super is `Object`, non-zero.

**Confirmed in `DoAll.jop:44319-44324`**, the shipped image, read directly
rather than inferred:

```
        //      39122   "Format.parseObject(S..."
        39126,  //      String handle points to the first field
        64657,  //       pointer to String mtab
        39127,  //      char[] handle points to the first element
        33,     // array length in the handle          <-- word 39125 = OFF_TYPE
        39124,  //      char ref. points to char[] handle
```

**Reproduced on `JopSim`**, with the control alongside:

```
A instanceof-literal:no     <- "abcd" instanceof String == FALSE
B instanceof-heap:yes       <- the control: a heap String works
C lit.equals(heap):yes
D heap.equals(lit):no       <- built.equals("abcd") FALSE for equal strings
E (String)literal:CCE
F String[]<-literal:THROW   <- sa[0] = "abcd" throws ArrayStoreException
G Object[]<-literal:ok
H String[]<-heap:ok
```

**Consequences in ordinary code.** `String[] a; a[0] = "x";` throws
ArrayStoreException. `(String) map.get(k)` throws ClassCastException. Worst,
`String.equals(Object)` returns **false** whenever the argument is a literal and
the receiver was built at run time — which is the comparison every
`Hashtable`/`HashMap` lookup and every `Vector.contains` performs. Silent wrong
answer, not an exception.

**The regression, and the irony.** `f064a8b` (2026-08-06) — *"jvm: stop
checkcast and instanceof walking garbage when given an array"* — fixed a real
bug by adding this `OFF_TYPE` check. Before it, `f_checkcast` went straight to
`rdMem(objref + OFF_MTAB_ALEN) - CLASS_HEADR`, which is correct for a literal.
The fix for arrays broke literals, because a literal is the one object whose
`OFF_TYPE` word belongs to something else.

**Why nothing caught it, exactly.** `f064a8b` was validated with "ArrayCastTest
15/15 and DoAll 66/66". Every `String.equals` in `java/apps/JvmTests/src/` is
literal-vs-literal — `"a".equals(v.elementAt(0))`, `exc.getMessage()
.equals("ok")` — and JOPizer INTERNS literals, so `this == anObject`
short-circuits before the `instanceof` ever runs. The suite has **zero**
coverage of the path. This is [item 111](#item-111)'s "nothing measures whether
a test CAN fail" in its purest form: 15/15 and 66/66 were both true and both
uninformative.

**A GC hazard after all — this claim was WRONG.** Literal String addresses lie
below `mem_start`, and the write barriers did NOT all apply the conservative
handle bound: two were fixed by [item 141](#item-141) and a third, in
`f_aastore`, was missed by that fix and corrected 2026-09-05. This sentence is
what licensed the gap — it asserted the screen existed everywhere rather than
checking each push site.

**ATTEMPTED 2026-09-03. The fix is identified and validated; it is NOT landed,
because it breaks `TextFormatTest` for a reason five hypotheses failed to
find.**

The fix itself is one constant in `StringInfo.java`: `STR_OBJ_LEN` from
`2+2+1` to `4+2+1`, unpacking the String handle so word +3 is a real
`OFF_TYPE = IS_OBJ` instead of the char[]'s length. `ldc` still pushes `addr+0`
and `JopClassInfo.java:534` needs no change. **Every variant tried makes
`StringLiteral` pass**, and the String half alone is sufficient — widening the
char[] handle too is not needed.

| variant | image words | `StringLiteral` | `TextFormatTest` |
|---|---|---|---|
| baseline, defect present | 74061 | MISS x4 | **ok** |
| **padding control** — old layout, 4 words of trailing pad | 76195 | MISS x4 | **ok** |
| fix `4+4+1` | 76195 | **ok** | `noim` |
| fix `4+2+1`, String handle only | ~75k | **ok** | silent stop |
| fix `4+4+1` + non-zero `OFF_SPACE` | 76195 | **ok** | `noim` |

**The padding control is the load-bearing row.** Identical image size and
identical addresses to the fix, with literal semantics byte-for-byte unchanged —
and `TextFormatTest` passes. That eliminates image size, address shift, cycle
budget and heap pressure in a single run, all four of which had been plausible
and two of which had already been guessed wrong.

**What survives:** `TextFormatTest` breaks in exactly the variants where the
char[] handle leaves `literal+2` and the characters leave `literal+5`. `noim`
dies before printing its own mp/pc/bytecode diagnostic, so the stack is already
corrupt by then — it is a symptom, not the cause. Ruled out along the way:
heap pressure (doubling BRAM changes nothing), cycle budget (50 % more cycles
gives byte-identical output), image size and addresses (the control),
`OFF_SPACE` going from an accidental non-zero to 0 (restoring non-zero changes
nothing), `String` needing more than one field word (it has exactly one),
and `Startup`'s `<clinit>` interpreter (its "not implemented" message is a
different string).

**THE REPRODUCER EXISTS AND HAS LOCALISED IT (2026-09-03).**
`StrLitRepro.java` + `jop.system.StrLitReproSim` (investigation vehicles, REMOVED 2026-09-05 once `jvm/StringLiteral` carried the coverage permanently)
iterate in ~2 minutes against 13 for `JopJvmTestsBramSim`. The app prints a
marker per step, so the last marker names the operation that dies. Baseline
(fix off) runs clean to `Z DONE` while showing the item 136 defect, so the
vehicle is known-good.

**The symptom, reduced as far as it goes:**

```
E1 empty.length=0            <- the app's own ""   -> 0, correct
E2 append(empty) ok
J DecimalFormat constructed
[f1][f2][f3][g1][g2 len=-1 same-as-lit=true]
                             <- DecimalFormat's "" -> -1, and it IS the same
                                interned object (pfx == "" is true)
Uncaught exception:
```

**The same interned literal reports length 0 at one call site and -1 at
another.** `String.length()` is `value.length` — a `getfield` then
`arraylength`, no branches. The first statement of
`DecimalFormat.formatDigitList` is `result.append(positivePrefix)` with
`positivePrefix = ""`, so the bogus length is used as a copy count and the
`append` walks off a zero-length array.

**The image is not at fault — verified word by word.** The empty literal at
24976 emits `OFF_PTR=24982, mtab, 0, 0, char[]ptr=24983, len=0, value=24980`,
and the next literal begins at 24983 = 24976+7+0. A whole-image check found
**196 literals, 0 spacing mismatches**.

**Also ruled out: the caches.** Rebuilding with `useOcache = false,
useAcache = false` gives a byte-identical `len=-1`. So the read path is not
returning a stale value; the memory genuinely differs between the two reads,
which means something WRITES to the literal in between.

**ROOT CAUSE FOUND 2026-09-03, and it is a PRE-EXISTING defect that this fix
merely unmasks.**

The reproducer pinned the write to one statement. Dumping the literal's words
around each step of `new DecimalFormat("0")`:

```
W1 lit@25090 w=25096,31297,0,0,25097, 0,25094
   [c0 +5=0][c1 +5=0][a0 +5=0][a1 +5=0][a2 +5=-1][c2 +5=-1]
W2 lit@25090 w=25096,31297,0,0,25097,-1,25094
W3 "".length()=-1
```

`a1` → `a2` is exactly `positivePrefix = "";` in `applyPattern` — a `putfield`
of a reference, which fires the GC write barrier. The barrier pushes the stored
value onto the grey list, and `-1` is `GC.GREY_END`.

**The push should have rejected the literal and does not.** The gate is

```java
if (ref == 0) return;
if (ref < memStart || ref >= hEnd) return;      // 25090 < 35144 -- should return
if ((ref & 0x7) != 0) return;
...
if (Native.rdMem(ref+OFF_GREY) == 0) {          // "not already on the worklist"
    Native.wrMem(grayList, ref+OFF_GREY);
}
```

Measured on this build: `mem_start = 35144`, `handleEnd = 83104`, and the
literal sits at 25090 — **below `mem_start`, so the range check should have
returned**. It did not. Literals are being pushed onto the grey list today.

**Why nobody has ever seen it.** The push is gated on
`rdMem(ref+OFF_GREY) == 0`, and `OFF_GREY` is offset **+5**. Under the OLD
literal layout, +5 is a character word or the next literal's first word —
non-zero garbage, so the gate stays shut and the barrier silently does nothing.
Verified directly: with the old layout the same probe shows `+5 = 24853`,
unchanged across the whole constructor, and `"".length()` stays 0.

Item 136's fix puts the char[]'s **length** at +5. For every non-empty literal
that is non-zero and nothing changes — but for `""` it is a legitimate **0**,
the gate reads "not on the worklist", and the barrier writes `-1` over the
length. `"".length()` becomes -1, `StringBuffer.append` uses it as a copy count,
and the JVM dies. That is why only `DecimalFormat` broke: `positivePrefix` and
`positiveSuffix` are `""`.

**BOTH FIXED 2026-09-03, in this order:**

1. **[Item 141](#item-141)** — `JVM.f_putfield_ref`/`f_putstatic_ref`
   open-coded the grey-list push without the handle-range screen. Fixed first,
   because item 136 cannot land on top of it.
2. **This item** — `STR_OBJ_LEN` `2+2+1` → `4+2+1`, unpacking the String handle
   so word +3 is a real `OFF_TYPE = IS_OBJ`. The char[] handle stays 2 words;
   widening it as well was tried and is not needed.

**Acceptance:** `StringLiteral` runs with `strict = true` — all eight cases hard
failures — and `DoAll` is **68/68, 136 ok lines over two passes, zero
failures** (corrected 2026-10-13: ONE pass; `JopJvmTestsBramSim` prints the
console again as `Full output:` when it ends, so every line appears twice), with `TextFormatTest ok`. The only MISS remaining in the suite is
`arraylength-NPE`, which is [item 129](#item-129) and unrelated.

**What this cost, and what it bought.** Six wrong hypotheses at 13 minutes each
before the reproducer existed; four sharp 2-minute experiments after. The
reproducer, the word dump and the old-layout control are what turned "a test
fails" into a one-statement root cause. Build it first next time.

**Fix shape — undecided, and the choice matters.** Either give the literal a
real `OFF_TYPE` (costs a word per literal in the image, and moves the `value`
field, which the microcode and `StringInfo` both encode), or make
`f_checkcast`/`f_instanceof` recognise a literal without reading `OFF_TYPE`.
**Write the failing test first** — a `jvm/StringLiteral.java` covering the eight
cases above, with the heap-String control, added to `DoAll`.

<a id="item-137"></a>

### Item 137 — ~~`Startup` interprets a `<clinit>` at 256 words; JOPizer only marks one un-invokable at 512~~ — FIXED

> **CORRECTED 2026-09-10 (audit of closed items). This item is marked FIXED over
> a blocker it names as open.** Its own text lists *"Also blocking:
> `make -C java sim-smallest` and `sim-small` cannot run at all"* — and both
> cited lines are unchanged: `java/tools/src/com/jopdesign/tools/JopSim.java:65`
> is still `static final int MAX_MEM = 1024*1024/4;` and `Startup.java:95` is
> still `mem_size = appEnd + 262144;`. The 2026-09-04 fix addressed the
> interpreter only.
>
> **The blocker was fixed 2026-11-11 as [item 154](#item-154).** JopSim now
> answers `IO_MEM_SIZE`, so `Startup` never takes that fallback in it, and CI
> runs HelloWorld in JopSim on every push.

**Found 2026-09-02** by boundary review B8, reproduced.

- Linker: `JopMethodInfo.java:156-161` — `word1 = codeAddress<<10 | len`, and
  `len` is zeroed (the "interpret me" signal) only when
  `len >= JOPizer.METHOD_MAX_SIZE/4` = **512** words.
- Runtime: `Startup.java:283` — `if (len < 256 && len != 0) Native.invoke(addr);
  else interpret();`, with the comment *"see JOPizer constant on max. method
  length"*. **256 ≠ 512.**

`Startup.interpret()` implements ~30 opcodes — constants, `ldc`, `*astore`,
`dup`, `newarray`, `anewarray`, `arraylength`, `get/putstatic`, `return`. No
arithmetic, no branches, no invoke, no `new`, no `getfield`. Anything else hits
`default:`, prints, and **spins forever** (`Startup.java:426-431`).

So a `<clinit>` between 1024 and 2047 bytes is handed to an interpreter that
cannot run it, while being perfectly invokable by hardware (the method cache
limit is 2048 B). Reproduced:

```
len=386 words (invokable):  "CI" then "JVM interpreter: bytecode 184 not implemented" -> hangs
len=234 words (control):    "CI OK M0 y=42 DONE JVM exit!"
```

**Consequence.** Any class whose static initialiser compiles into that band and
is not a pure constant-array fill bricks the board at boot, before `main()`,
with a message naming a bytecode rather than a class. Not hypothetical: `DoAll`
already contains 339- and 303-word methods (`BigInteger.ensureConstants`,
`BigDecimal$StringBuilderHelper.ensureDigitArrays`) whose bodies are static
initialisers in stock OpenJDK.

**Nothing would catch it:** all 18 `<clinit>`s in `DoAll.jop` are ≤ 55 words, so
the interpreter path is never executed by any test.

**Related, same function:** `JopMethodInfo.java:104-114` waives `len >= 512`,
`mreallocals > 31` AND `margs > 31` for `<clinit>`, but only `len` has a
downstream representation. `word2 = cpoolAddress<<10 | mreallocals<<5 | margs`
has a 5-bit locals field, so a `<clinit>` with ≥32 real locals overflows into
the constant-pool address — every `ldc` in that initialiser then resolves one
slot off. Worst method in the image today has 29. Nothing checks it.

**Also blocking:** `make -C java sim-smallest` and `sim-small` cannot run at all
— `JopSim.java:65` caps `MAX_MEM` at 1 MB while `Startup.java:88` falls back to
`appEnd + 262144`, so every app aborts with `writeMem: wrong address`. Raising
it made both reproductions above take about two minutes. Fixing it in-tree gives
the project a working layout test bed that needs no hardware.

> **FIXED 2026-09-04 (`a6d428b`); the leftovers removed 2026-09-05.**
>
> `Startup.clazzinit` now ALWAYS calls `Native.invoke(addr)`. JOPizer applies
> the same size and locals limits to `<clinit>` as to any other method, so an
> oversized one is a link error naming the class rather than a board that
> bricks before `main()` — and the limit comes from the build rather than a
> literal (see [item 144](#item-144)).
>
> **The first fix left the scaffolding behind, and it was not free.** Removing
> the interpreter's call sites did not remove the interpreter: 107 lines of
> helpers (`readBC8u`, `xastore`, `newarray`, …) with no remaining callers, a
> `static int[] stack` of `MAX_STACK = 100` allocated on **every boot** in
> `clazzinit`, and a method-struct decode whose every output — `len`, `locals`,
> `args`, `cp` — went unused once the decision became "always invoke". All of
> it was still being LINKED: removing it took `DoAll.jop` from 2,955,048 to
> **2,947,264 bytes**, 7,784 bytes out of every image on every board.
>
> The class javadoc still advertised "very simple JVM interpreter for large
> `<clinit>` methods" — the documentation outliving the code by a day, which is
> how the item came to look open.
>
> **Validated:** `sbt test` 666/666; `JopJvmTestsBramSim` 136 ok, 0 MISS, with
> `Clinit ok` / `Clinit2 ok`; DoAll **68/68 on EP4CGX150, Wukong and Colorlight
> i5**. RTL unchanged, so the existing bitstreams were reused and only the
> images reloaded.


<a id="item-138"></a>

### Item 138 — ~~the class-struct layout is restated in four languages and one field has no name at all~~ — CLOSED 2026-12-08: one definition, `ClassLayout`, and every side held to it

> **Ranked 2026-10-13** (§1, after [item 119](#item-119), the same problem for
> object handles) after a check against the tree: it still holds. `Const.java`
> still names header words 0, 3 and 4 only, `JVMHelp.java:313` and `:322` still
> read word 1 as `Native.rdMem(p+1)`, and `ClassStructConstants.CLS_HEAD` is
> still not what JOPizer's emitter is tied to.

**Found 2026-09-02** by boundary review B6. Ground truth taken from a GENERATED
artefact first (`HelloWorld.jop:10471-10479`): header is 5 words —
`0 instSize, 1 staticValueVarAddr, 2 instGCinfo, 3 super, 4 iftab`.

The findings, worst first:

- **Word 1 has no named constant anywhere.** `JVMHelp.java:312-313` and
  `:321-322` read it as `Native.rdMem(p+1)` to find a class's static-field
  block. `Const.java` names words 0, 3 and 4 (`CLASS_SIZE`, `CLASS_SUPER`,
  `CLASS_IFTAB`) and `ClassStructConstants.java` names none of them — **word 1
  is absent from both.** A header reorder driven by the named constants leaves
  `rdMem(p+1)` reading `instGCinfo`, and `makeHWObject` then writes the UART I/O
  address into the class-info table. Symptom: a dead board with no output at
  all, because the corruption happens before the first character.
- **`ClassStructConstants.CLS_HEAD` is not the source of what JOPizer emits.**
  `JopClassInfo.java:350` reserves `CLS_HEAD` words; `:796-841` emits exactly
  five with five hardcoded `println`s and no reference to it. Set `CLS_HEAD = 6`
  and every later address drifts one word per class. `JopWriter.java:88-92`
  guards the special-pointer block's size in exactly this way — the guard
  pattern the project already uses is simply absent here.
- **`CLASS_HEADR` (Scala) and `CLS_HEAD` (Java tools) have no link.** An
  exhaustive `command grep` over `*.java *.scala *.asm *.inc *.v *.vhd` finds
  definitions and uses only: no test, no assertion, no Makefile rule mentions
  both.
- **`JopSim` restates `CLASS_SUPER` and `CLASS_HEADR` as literals** at
  `JopSim.java:327-329` while importing the file that defines them, and nothing
  executes those lines — the only entry points run `HelloWorld`, which has no
  non-`<init>` super call. JopSim is what people reach for when hardware and
  simulation disagree, so its wrong answer would be about *where the bug is*.
- **The special-pointer block's SIZE is guarded, its ORDER is not.** Five
  consumers hold raw indices (`jvm.asm:1110-1128`, `Startup.java:117,125`,
  `:92-93`, `JVMHelp.java:224-225`). Swapping slots 4 and 6 passes
  `JopWriter`'s guard and makes `GC.init` treat a class-info address as the
  static-reference root base.
- **`JOPizer.java:61-66` is six stale constants**, one already self-inconsistent
  (`CLASSINFO_REFARRY` = 7, the same as `CLASSINFO_NONREFARRY`, where the
  pattern of the neighbouring lines gives 9), and the single apparent use passes
  a value into a parameter `StringInfo.dump` never references.
- **`docs/architecture/constant-dependencies.md:302-305` points at the wrong
  file** — it attributes `MTAB2CLINFO`, `MTAB2GC_INFO`, `IMPORTANT_PTRS` and
  `CLINITS_OFFSET` to `ClassStructConstants.java`, which defines exactly two
  constants and none of those. Following the doc leads you to edit the half with
  no effect on the runtime.
- **`Const.RAM_CP = 1` restates the declaration ORDER of `?` variables in
  `jvm.asm`**, where a comment (*"keep order! these vars are accessed from Java
  progs"*) is the only defence. `Jopa.java:237,299` assigns addresses purely by
  source order. `Const.java` has no Make dependency on `asm/src/*`.

**Genuinely clean, and worth recording as such:** the interface bit-table
indexing agrees end to end across four independent restatements; the instance
GC-info bit order agrees and `instSize > 31` is a hard error; the RTL knows
nothing of the class struct at all (so `constant-dependencies.md:296`'s claim
that `METH_STR` is "also in Pipeline method dispatch" is wrong); and
`jvm_call.inc:238/246`'s super-dispatch literals ARE exercised by `DoAll` via
`InvokeSuper`/`SuperTest` — the one place in this boundary a divergence would be
caught.

**Closed 2026-12-08 — one definition, and every side held to it.** The same
mechanism as [item 119](#item-119).

- **The definition.** `spinalhdl/src/main/scala/jop/memory/ClassLayout.scala`
  names the image header (`IMAGE_LEN` 0, `IMAGE_SPECIAL` 1), the class header
  (`CLASS_SIZE` 0, `CLASS_STATICS` 1, `CLASS_GCINFO` 2, `CLASS_SUPER` 3,
  `CLASS_IFTAB` 4, `CLASS_HEADR` 5), `METH_STR`, `CP_CLASS` (-1), the special
  block (`SPECIAL_BOOT` 0 … `SPECIAL_SERIALIZABLE` 7, `SPECIAL_PTRS` 8) and the
  derived `MTAB2*` offsets. It `require`s at elaboration that the header and
  the block are each contiguous with every word named once, and that
  `IMAGE_LEN` and `SPECIAL_BOOT` are 0 — the loader takes the first word as the
  length and `invoke_main` is handed the block's address itself, so those two
  are requirements, not parameters.
- **Header word 1 has a name**, `CLASS_STATICS`. `JVMHelp.makeHWObject` and
  `makeHWArray` read `rdMem(cp + Const.CP_CLASS)` then
  `rdMem(p + Const.CLASS_STATICS)`.
- **JOPizer lays the structures out by name.** `JopClassInfo.dump()` fills a
  `CLASS_HEADR`-word array through `putHeader(…, Const.CLASS_*, …)` and throws
  on a collision or an unfilled word, so a reorder in `ClassLayout` reorders
  what is emitted. `JopWriter` does the same for the image header and the
  special block (`putSpecial`), which guards the block's ORDER as well as its
  size. `ClassStructConstants.CLS_HEAD`/`METH_STR` and `JOPizer.PTRS` are now
  `Const.*`. The six stale constants (`IMPORTANT_PTRS`, `CLINITS_OFFSET`,
  `CLASSINFO_*`, `GCINFO_*`) are gone, with `StringInfo.dump`'s unused
  parameter.
- **The runtime and JopSim.** `Startup`, `GC` and `JVMHelp` read the image
  header and the special slots by name; `GC.init` now takes the block's
  address (`addrSpecial`) rather than a pointer to slot 4. JopSim's boot,
  `invokesuper` and `invokeinterface` use the names.
- **The microcode** includes `asm/src/class.inc` (boot: `IMAGE_SPECIAL`,
  `SPECIAL_JVM`, `SPECIAL_JVM_TO_JVMHELP`; `invokesuper`:
  `CLASS_PTR_BELOW_CP`, `CLASS_SUPER`, `CLASS_HEADR`; `invokeinterface`:
  `IFTAB_BELOW_MTAB`). The microcode subtracts where Java adds a negative
  offset, so the include carries positive distances, each derived in
  `ClassLayout` rather than restated.
- **`RAM_CP`** stays in Const.java, but a test now parses `jvm.asm`'s `?`
  declarations in source order (as Jopa assigns them) and requires `cp`'s
  index to equal it, with nothing before `cp` under a conditional.
- **The documentation.** `constant-dependencies.md` §7 is rewritten around
  `ClassLayout` and no longer attributes `MTAB2*` and `IMPORTANT_PTRS` to
  `ClassStructConstants.java`; `METH_STR` is recorded as absent from the RTL.

**Found on the way: JOPizer DOES lay out handles.** `StringInfo.dump` packs
every string literal into the image as a 4-word `String` handle, then a 2-word
`char[]` handle, then the `value` field and the characters. That is a second
statement of the handle layout, and [item 119](#item-119) recorded that
"JOPizer has no stake" — wrong. `StringInfo` now refuses to link unless
`HANDLE_PTR`, `HANDLE_MTAB_ALEN`, `HANDLE_SPACE` and `HANDLE_TYPE` are 0-3, and
`constant-dependencies.md` §2 names it as a side.

**Guard.** `ClassLayoutTest` (in `jop.memory`, runs with the unit tests) has 7
tests; the first six were red before the change:

- class.inc equals `asmInclude`;
- the microcode includes it, uses each name, and has no bare `ldi N` beside a
  class-structure comment;
- Const.java carries every field, public;
- JOPizer: `CLS_HEAD`, `METH_STR` and `PTRS` come from Const, the dead
  constants are gone, every header word and special slot is placed through
  `putHeader`/`putSpecial` by name, and `StringInfo` checks the handle layout;
- the runtime has no numeric image-header, special-slot or `p+1` reads;
- JopSim has no numeric class-structure reads;
- `RAM_CP` equals `cp`'s declaration index. It passed before the change, as it
  should; swapping `mp` and `cp` in `jvm.asm` turns it red ("declares cp as
  variable 0").

**Evidence.**

- **The microcode is byte-identical**: `mem_rom.dat`, `mem_ram.dat` and the
  jump tables match in all three variants; `rom.mif` differs only in source
  comments.
- **The RTL does not use `ClassLayout`**, so the Verilog was not regenerated.
- **The Java images shift** by Const's new static fields. DoAll 68/68 in the
  RTL sim at 44,477,152 cycles (44,477,246 at item 119).
- **Other simulations:** SpOvTwice 1/1, DeepAll 4/4 (wukongDdr3),
  `JopIhluGcBramSim` 2 cores verified=192, `MultiArrayGcTest` "MULTIARRAY GC
  OK" at 168.6M cycles (600M cap).
- **JopSim against the RTL** on GenBarrierTest matched 26 lines; all five JopSim
  targets passed (HelloWorld, DoAll 68/68, gen GC, timer, SMP).
- **Suites:** `ClassLayoutTest` 7/7 and `HandleLayoutTest` 7/7, unit 787,
  formal 152, `make check-build`.


<a id="item-139"></a>

### Item 139 — ~~`JopCoreWithCacheTestHarness` takes `hasCard = true` and contains no card table, so `JopCardMarkSim` cannot elaborate~~ — FIXED 2026-10-13

> **FIXED 2026-10-13.** Reproduced first, at HEAD: `JopCardMarkSim` stopped on a
> missing `CardMarkTest.jop` (`make test-apps` did not build it), and once that
> was built, at elaboration with `NO DRIVER ON` `io_card_rdData` and `io_card_busy`.
> Both harnesses now build the card table through one helper,
> `CardTableTestWiring` — the BRAM harness's inline wiring moved there unchanged,
> and it is `JopCluster`'s for one core — so a `CardCtrlPort` change reaches both
> or neither. `JopCardMarkSim`: `CARD OK`, 1.64 M cycles. On the refactored BRAM
> harness `JopCardClearStallSim` (stall 4099 cycles, sweep 4096) and
> `JopGenGcBramSim` pass. `make test-apps` builds `CardMarkTest`. Guard:
> `.github/workflows/ci.yml`'s card-table-tests job now runs `JopCardMarkSim` and
> demands its PASS line.
>
> On the [item 115](#item-115) guess below: the 3 errors here were hard
> `NO DRIVER` errors, not item 115's kind. With the wiring in, the first pass
> reports 6 errors, none of them the card table's — see item 115.

**Found 2026-09-02** while building the stall test for [item 131](#item-131).

`JopSmallGcCacheSim.scala`'s harness has exactly one occurrence of the string
`CardTable`, and it is `hasCardTable = hasCard` in the config. There is **no
`CardTable` component**. But `hasCardTable = true` makes `JopCore` expose
`io.card`, and nothing drives it:

```
NO DRIVER ON (toplevel/jopCore/io_card_rdData : in Bits[32 bits])
```

`JopCardMarkSim` is the only caller that passes `hasCard = true`, and it is the
sim whose docstring says it verifies the Stage-1 card-marking barrier
end-to-end and *"Requires CARD OK"*. It cannot have been doing that.

**This is pre-existing, not collateral from item 131.** The harness never had a
table to drive `rdData` from. Item 131's `busy` port merely added a second
undriven signal to the same list — which is how it was noticed.

**It is probably [item 115](#item-115).** That item records *"every simulation
reports `Elaboration failed (2 errors)` and then succeeds; pre-existing,
deterministic, unexplained"*. This harness now reports **3**, one per undriven
card signal, and SpinalHDL's message after the count is *"Spinal will restart
with scala trace to help you to find the problem"* — the two-pass behaviour that
makes a hard error look like a warning followed by a successful run. Worth
checking whether the other sims' 2 are the same shape before closing 115.

**The Stage-1 card table IS hardware-validated** — `CardMarkTest` prints
`CARD OK` on real boards, which is where that claim came from. What is lost is
the simulation half, and with it any pre-silicon coverage of card marking.

**Note the near-miss.** Diagnosing this, I ran `git stash push` on three files
that were already committed. Git had nothing to save, silently created no stash,
and the following `git stash pop` took a **months-old** entry off the stack and
merged it across 31 files. Nothing was lost — `HEAD` was intact, the three
pre-existing stashes are still on the stack, and the working tree was restored
from `HEAD` plus copies — but the before/after comparison it was meant to
produce was invalid, because both runs still had the fix in. **Use a worktree or
`git show <rev>:<path>` for a before/after; never `stash` on committed files.**


<a id="item-140"></a>

### ~~Item 140~~ — `make -C java/apps/<X>` did not rebuild JOPizer, so a LINKER change silently did not take effect — **FIXED 2026-09-04**

**Found 2026-09-03** while bisecting [item 136](#item-136), and it produced an
impossible result rather than a wrong one, which is the only reason it was
caught.

`make -C java runtime && make -C java/apps/JvmTests` rebuilds the runtime and
relinks the application. It does **not** rebuild `java/tools/dist/jopizer.jar`.
So a change to the linker — `StringInfo.java`, `JopClassInfo.java`, anything
under `java/tools/src/com/jopdesign/build/` — is compiled into nothing, every
timestamp looks fresh, and the build exits 0.

The observed shape: `StringInfo.java` was reverted to the unfixed layout, the
app was rebuilt without `make -C java tools`, and the run reported
`StringLiteral ok` **with no MISS lines** — a result that cannot happen with the
defect present. The image told the truth where the source did not:

```
$ command grep -c 'OFF_TYPE: IS_OBJ' java/apps/JvmTests/DoAll.jop
374                      # from a jopizer.jar built 40 minutes earlier
$ command grep -n 'STR_OBJ_LEN =' .../StringInfo.java
37:     final static int STR_OBJ_LEN = 2+2+1;      # the source says otherwise
```

**This is a DIFFERENT trap from the one already recorded.** The known GOTCHA is
that `make -C java all` does not reliably rebuild apps, giving a stale `.jop`;
its fix is `make -C java runtime && make -C java/apps/<X> clean && make ...`,
which is exactly the incantation used here — and it is not enough, because the
staleness is one level further up, in the tool that produces the `.jop`.

**Why it is dangerous rather than annoying.** A linker change that appears to
work is how a false conclusion gets committed. Had the stale jar happened to
agree with the source, nothing would have looked wrong. Four other runs in the
same bisect did include `make -C java tools` and their results stand — that was
luck of habit, not a property of the build.

**FIXED 2026-09-04, and the structure turned out to be simpler than assumed.**

Looking before prescribing changed the fix. The app Makefiles have **no file
targets at all** — `classes:`, `preprocess: classes` and `jop: preprocess` are
phony-style and always run — so the app itself never goes stale. The staleness
was entirely in the jar, which lives in another directory and was never invoked
or checked: the app simply ran JOPizer from whatever was on disk.

`java/tools/dist/jopizer.jar` is already a proper file target over
`find $(SRC_DIR) -name '*.java'`, so the sub-make is incremental. That makes the
fix a single line rather than a dependency graph: `java/config.mk` — which all
eight apps include — declares

```make
.PHONY: tools-fresh
tools-fresh:
	@$(MAKE) -s -C $(TOOLS_DIR)

jop: tools-fresh
```

A rule with no recipe only ADDS a prerequisite to the `jop` target each app
defines later, so one declaration covers all eight.

**Measured, because "always rebuild the linker" sounds expensive and is not:**

| case | cost |
|---|---|
| jar up to date | **28 ms** — a stat and "nothing to be done" |
| after touching a linker source | 1620 ms |

**Red before green, through the documented workflow.** A marker was added to
`StringInfo.dump`, then `make -C java runtime && make -C java/apps/Smallest
clean && make ...` — the incantation the old GOTCHA prescribes:

```
before: marker in emitted .jop: 0     <- the change did not reach the image
after:  marker in emitted .jop: 67
```

**One trap on the way, worth recording.** The first version made `tools-fresh`
the DEFAULT GOAL for every Makefile including `config.mk` — a rule defined in an
include becomes the default if it is the first target make sees, and
`java/runtime` includes this file too, so `make -C java runtime` started trying
to build the tools with `TOOLS_DIR` unset. Fixed with `.DEFAULT_GOAL :=` after
the block, which hands the choice back to the including file's own first target.

**Guarded** in `check-generated-deps.sh`. The obvious check — `make -pn jop |
grep tools-fresh` — reads the real rule database but still executes sub-makes,
so it recursed into `java/tools`, emitted a 200-line dump, and gave an
ORDER-DEPENDENT answer: it reported PerfTest failing on one run and passing on
the next with the edge present both times. A flaky guard is worse than none, so
it asserts the three facts that produce the edge instead — the declaration in
`config.mk`, each app's include, each app's `jop` target — which is
deterministic and needs no build. Proved red by commenting out the declaration,
and again by removing one app's include.


<a id="item-141"></a>

### ~~Item 141~~ — the GC write barrier pushed references BELOW `mem_start` onto the grey list — **FIXED 2026-09-03**

**Found 2026-09-03** while root-causing [item 136](#item-136). Live on every
board; invisible only by accident.

A `putfield` of a reference fires the write barrier, which pushes the stored
value onto the grey list. The push is guarded:

```java
if (ref < memStart || ref >= hEnd) return;
```

Measured on a running system: `mem_start = 35144`, `handleEnd = 83104`, and a
String literal at **25090** — comfortably below `mem_start`. The guard should
have returned. Instead the barrier reached its final gate and wrote
`GC.GREY_END` (-1) into `literal + OFF_GREY`, i.e. `literal + 5`.

**Reproduced** at the time by `StrLitRepro.java` (since removed) with item 136's
layout applied: the word at `literal+5` is 0 before `positivePrefix = ""` and
-1 after, and nothing else in the literal changes.

**Why it has never been noticed.** The final gate is
`if (rdMem(ref+OFF_GREY) == 0)`. With today's literal layout, offset +5 holds a
character or the next literal's first word — non-zero — so the gate stays shut
and the barrier is a silent no-op on literals. Confirmed by the control: same
probe, old layout, `+5` never changes.

**Why it matters even so.** The barrier is writing into the read-only string
table whenever that gate happens to open. Any change to the literal layout, any
literal whose +5 word is legitimately zero, or any other below-heap reference
with a zero at +5, turns a no-op into memory corruption of the program image.
It also means the collector's own invariant — that it only ever touches
addresses in `[mem_start, handleEnd)` — is not actually holding.

**FOUND AND FIXED 2026-09-03 — but the enumeration below was WRONG, and that
is the lesson.** It was called "a fourth path", which implied the set was now
closed. There are FIVE: `pushFast`, `push`, `pushYoung`, and THREE open-coded
pushes in `JVM.java` — `f_putstatic_ref`, `f_putfield_ref` and `f_aastore`.
Only the first two were screened here; `f_aastore` kept the unscreened test
until 2026-09-05, and a review found it precisely because this sentence had
declared the search over. Counting the paths you fixed is not counting the
paths that exist. Original text follows: Not `pushFast`, `push` or
`pushYoung` — all three screen correctly. `JVM.f_putfield_ref` (`JVM.java:1004`)
and `f_putstatic_ref` (`:988`) **open-code the grey-list push** and skip the
screen entirely:

```java
int oldVal = Native.getField(ref, index);
if (oldVal != 0
    && Native.rdMem(oldVal+GC.OFF_SPACE) != GC.toSpace
    && Native.rdMem(oldVal+GC.OFF_GREY)==0) {
    Native.wrMem(GC.grayList, oldVal+GC.OFF_GREY);   // no bounds, no alignment
    GC.grayList = oldVal;
}
```

`GC.java:146` states the discipline — *"push() and pushYoung() screen every
candidate root against the handle area"* — and these two sites predate or
sidestep it. Every reference store whose OLD value is a String literal reaches
that write.

**Fix:** the range and alignment checks inline, at both sites. It deliberately
does NOT delegate to `GC.push()`: that takes `GC.mutex`, which is already held
here, and the global lock is **not reentrant** — the trap that broke the SMP GC
for days.

**Verified.** Reproducer: the literal's words are now byte-identical before and
after the barrier fires (`W1` == `W2`), `"".length()` stays 0, `Z DONE`. Four
simulations green with `StringLiteral` in **strict** mode — `JopJvmTestsBramSim`
and `JopJvmTestsMcFallbackSim` at 68/68, `JopDcuCacheSim` 59/59 through the
cache path, `JopSmallGcBramSim` PASS.

**HARDWARE-VALIDATED ON ALL THREE TOOLCHAINS, 2026-09-03.** A write barrier
changes when the collector marks, so `GcStressTest` is the exercise that counts;
`DoAll` barely touches it.

| board | toolchain | DoAll | GcStressTest | drift |
|---|---|---|---|---|
| Wukong XC7A100T | Vivado / DDR3 | **68/68** | **434,817 rounds** | 0.4016 B/round |
| QMTECH EP4CGX150 | Quartus / SDR | **68/68** | **356,911 rounds** | 0.4218 B/round |
| Colorlight i5 | nextpnr / SDRAM | **68/68** | **204,355 rounds** | 0.4235 B/round |

No bitstream rebuild was needed and none was done — both fixes are Java and
linker only, and `git diff 9546916..HEAD -- spinalhdl/src/main/scala` is empty,
so the boards' RTL still matches HEAD. Checked rather than assumed.

**And it eliminates a second candidate for [item 64](#item-64).** The drift is
unchanged from the pre-fix measurements taken the same day (0.4014 / 0.4220 /
0.4229), so the barrier writing into the image was not that leak either — as
[item 131](#item-131)'s dropped card marks were not. Two down, by measurement
rather than argument.


## 4. Two workstreams, both largely done

**GC (Stage 3)** — generational GC is on by default and hardware-validated on
both the EP4CGX150 and XC7A100T. The minor pause is now **bounded**, which was
the real goal:

| | session start | now |
|---|---|---|
| EP4CGX150 SDR minor pause | 30.54 ms, **growing** | **11.94 ms**, flat |
| XC7A100T DDR3 minor pause | 95.92 ms, **growing** | **19.27 ms**, capped |

"Growing" is the important word — the pause used to increase with the tenured
live set, so no nursery size could have bounded it. It no longer does.

**DDR2 (A-E115FB)** — 1 GB DDR2 verified on hardware, the full stack built:

| piece | status |
|---|---|
| 1 GB memory itself | ✅ 77 passes, ~154 GB, zero errors |
| Half-rate IP (256-bit @ 75 MHz) | ✅ regenerates from a checked-in variation |
| `CacheToDdr2Adapter` | ✅ simulation, 0 mismatches |
| 256-bit cache line | ✅ 7/7 at 32/128/256/512 |
| `ae115fbDdr2` preset + JopTop | ✅ elaborates, no regression to other boards |
| JOP building on the board | ✅ 27% LE, +0.584 ns slack, programs |
| JOP serial handshake | ✅ **fixed and confirmed on hardware** |
| Download > 32 KB | ✅ fixed — the adapter now responds to writes |
| Full GC suite on ~1.07 GB | ✅ JVM 66/66, minor pause 14.1 ms |

## 5. How the serial-boot handshake was fixed (history)

**Resolved and confirmed on all four boards.** Kept because the failure mode is
instructive and the reasoning is reusable.

JOP was sending `0xAA` correctly the whole time — the *receiver* was locked onto
the wrong bit. A gapless stream of 8N1 `0xAA` frames is the repeating pattern
`0010101011`, which offers four phases where a receiver finds a falling edge,
eight data bits and a valid stop bit. `0x4D` is the phase-5 lock (`0x35` and
`0x53` are the other two). Nothing escapes a false lock without an idle line.

The cause was `rdy_send` timing its ACK poll with an instruction count
(`ldi 78`) rather than a real interval. That scales with clock but not with
baud, so at 115200 the loop outran the UART ~4x, the 16-deep TX FIFO never
drained, and the ready bytes went out back-to-back with no idle gap. At 2 Mbaud
on the other two boards the same loop is *slower* than a byte, leaving a ~9 us
gap that lets the receiver resync — which is why this never showed up before.

`rdy_send` now derives a deadline from `io_us_cnt` and tests the sign of
`deadline - now` (wrap-safe). `rdy_timeout_us = 500000` and the counter were
both already defined and unused. Constant-pool cost was zero. `JopCoreBramSim`
still boots to `Hello World!`.

**Confirmed on ALL THREE boards that existed at the time (2026-08-03/04).** The
microcode is shared, so every board was re-run after the change; each emits
`0xAA` at a measured ~0.5 s cadence and completes the handshake. The Colorlight
i5 is listed below too, but it was brought up later (2026-08-05) and so is
independent corroboration on a fourth board rather than part of that run:

| board | clock / baud | ready byte | download | JVM suite |
|---|---|---|---|---|
| A-E115FB (DDR2) | 75 MHz / 1 Mbaud | ✅ 0.51 s | ✅ 0.5 s @ 88 KB/s | ✅ 66/66 |
| XC7A100T (DDR3) | 100 MHz / 2 Mbaud | ✅ ~0.5 s | ✅ 215 KB/s | — |
| EP4CGX150 (SDR) | 100 MHz / 2 Mbaud | ✅ ~0.5 s | ✅ 188 KB/s | ✅ 66/66 |
| Colorlight i5 (SDRAM) | 40 MHz / 1 Mbaud | ✅ | ✅ 4.6 s @ 63 KB/s | ✅ 66/66 |

(i5 row added 2026-08-05, after the three-board run above.)

The i5 could not run the JVM suite in its BRAM stage: `DoAll.jop` is 72,428 words =
**283 KB**, against 64 KB of configured main memory and **126 KB of total EBR on
the LFE5U-25F** — it would not fit even with every block RAM given to main memory
and nothing left for the microcode ROM, JBC cache, stack cache or jump table.
The SDRAM stage (8 MB) removed that limit and it now passes 66/66.

All three return identical checksums for the same image (`0x8f197bc7` for
HelloWorld, `0x2ed0b59a` for DoAll), so the transfers are byte-identical across
boards. The i5's HelloWorld checksum is `0xbdc92b6f`, which does **not**
contradict that: `HelloWorld.jop` is a build artefact (gitignored) and was
rebuilt at 21:25 on 2026-08-04, two minutes after the `wrIntG` fix in `b3fd4e5`
(21:23) — i.e. after the three-board run above. It is a different image, not a
different transfer. Checksums are only comparable across boards for the same
build of the `.jop`. The old instruction-count loop left only a ~9 us idle gap at 2 Mbaud —
which is why those two boards happened to work; the timer version idles ~500 ms
and is baud-independent.

**Two things noted while regressing, neither caused by the microcode change:**
- **XC7A100T timing is marginal**: this build came out at **WNS +0.001 ns**
  (previously +0.117 ns) — placement noise, since the RTL is unchanged and
  microcode is ROM content. One download out of seven produced garbage carve
  values and repeated `Uncaught exception`; it did not reproduce in 5
  consecutive runs afterwards. A regression platform with no timing margin will
  eventually generate false failures — worth re-implementing for margin.
- EP4CGX150 closed at +0.479 ns, 8,386 LE (6%) — healthy.

**Second blocker, found and fixed the same day**: the download hung at exactly
8193 words. 8192 words = 32 KB = the full cache (`LruCacheCore`, 4 ways x 256
sets x 32 B), so word 8192 was the first write that had to evict a dirty line.

Root cause: **`CacheToDdr2Adapter` never responded to writes.** `LruCacheCore`
issues an eviction as a `memCmd` write and then blocks in `WAIT_EVICT_RSP` for a
`memRsp` — its contract is one response per command, writes included, which
`CacheToMigAdapter` honours by pushing a dummy response per write. The DDR2
adapter pushed only from `local_rdata_valid`, which a write never asserts.

The same fix removes a second latent hang: `FILL_DRAIN` waits for
`fillRsp === fillIssued` over the writes `FILL_WRITE` issues, so the GC's
hardware zero-fill (`hasBackendFill = true`) would have deadlocked identically
the first time it ran.

`CacheToDdr2AdapterSim` missed it because it drives the adapter alone and
modelled the DDR2 interface faithfully — where a write *is* fire-and-forget.
New `CacheDdr2EvictSim` wires the real cache to the real adapter at a shrunk
geometry, reproduced the hang (16/17 completions), and now passes 200 line
writes through 184 evictions with full readback verification.

Do not chase these two — both were checked and neither is involved:
`Startup.java:161`'s memory probe (runs only *after* download; `0xAA` is pure
microcode), and the ROM/RAM pair (already `asm/generated/serial/`, per
`JopDdr2Ae115fbTop.summary.txt`).

**Clock**: leave it at 75 MHz. It divides exactly into 1 M, 1.5 M and 3 M baud;
only 2 Mbaud is unreachable (+7.14%), and 83 MHz is worse. Once the handshake is
proven at 115200, 1 Mbaud is a free ~8x download speedup (divider 15, 0.00%
error) — but change one thing at a time.

**The control that still passes**: reprogramming `ddr2_exerciser.sof` prints
`i=1 … e=0000` cleanly. Board, DDR2 and the CH340 path are healthy — the problem
is confined to the JOP design. Keep using that control; it has repeatedly
separated "board broken" from "our design broken".

## 6. GC roadmap — history (superseded by section 1)

1. ~~**GC suite at 1 GB**~~ — **DONE 2026-08-03, all green.** DoAll 66/66,
   GcStressTest 537k rounds clean, MultiArrayGcTest and IntHandlerGcTest OK,
   `free 1,067,359,856 bytes`. Detail in the bring-up doc.
2. ~~**The minor-pause bound is VIOLATED on the A-E115FB**~~ — **FIXED, all
   four boards inside 20 ms** (see the four-board table further down). The
   heading is kept struck through because the investigation below is worth
   reading; the numbers immediately following it are the *starting* state, not
   the current one.

   Measured with `GcPauseTest` (2026-08-04), before any of the fixes:

   | board | fixed us | sweep ns/handle | swept | worst | model predicts |
   |---|---:|---:|---:|---:|---:|
   | EP4CGX150 SDR | 3637 | 1346 | 6168 | **11.94 ms** | 11.94 |
   | XC7A100T DDR3 | 4920 | 1567 | 9687 | **20.11 ms** | 20.10 |
   | A-E115FB DDR2 | 8795 | 1711 | 9687 | **25.38 ms** | 25.37 |

   The model's *shape* is exactly right — `fixed + swept x per-handle` predicts
   all three to within 0.01 ms. Only the constants are wrong:
   `SWEEP_NS_PER_HANDLE` 1600 vs 1346/1567/**1711** measured, and
   `MINOR_FIXED_US` 4500 vs 3637/4920/**8795**. The XC7A100T lands on 20 ms by
   luck: its fixed cost is already over budget (4920) but its sweep is under
   (1567), and the two errors cancel.

   The dominant term is the **root scan**, and it does not track clock — the
   EP4CGX150 and XC7A100T are both 100 MHz yet differ 2.1x (2.211 vs 4.719 ms),
   so it is memory latency. Across SDR -> DDR3 -> DDR2 it is 2.2 / 4.7 / 8.5 ms.

   **Correction to an earlier note here**: adopting the slowest board's numbers
   does *not* tax every board. The EP4CGX150 sweeps 6168 handles — fewer than
   the 9687 cap — because its ~6 MB heap makes the nursery the binding
   constraint, so it is unaffected by any cap change. Only the two large-heap
   boards are cap-bound.

   **APPLIED**: `SWEEP_NS_PER_HANDLE = 1750`, `MINOR_FIXED_US = 8800`, giving
   `MAX_YOUNG_OBJECTS = 6400` (was 9687). Re-measured:

   Four boards, after all the Stage 3 work (constants, tenure-bounded card
   scan, card granularity):

   | board | clock / memory | worst | swept | bound by |
   |---|---|---:|---:|---|
   | CYC5000 SDR | 80 MHz / 8 MB | **10.181 ms** | 6168 | nursery |
   | EP4CGX150 SDR | 100 MHz / 32 MB | **11.943 ms** | 6168 | nursery |
   | XC7A100T DDR3 | 100 MHz / 256 MB | **12.523 ms** | 6400 | object cap |
   | A-E115FB DDR2 | 75 MHz / 1 GB | **14.143 ms** | 6400 | object cap |

   All four now inside the 20 ms target, and `copy` is the dominant phase on
   every one of them (79-82%).

   **Re-measured on the A-E115FB 2026-10-12** (HEAD, board back on the
   Terasic): worst **14.963 ms**, mean 14.940 over 63 collections, still inside
   the target. Copy 12.825 ms (was 11.300, **+13.5 %**), card scan 1.293 (was
   1.931), stack and statics 0.339 (was 0.647), mark 0.285, card clear 0.221;
   sweep 2003 ns/handle (was 1766). The pause repeats to 0.2 %, so the copy
   rise is real. Not isolated: the August `LruCacheCore` restructure for MSHRs
   is one candidate (measured ~6.5 % slower single-core at one MSHR, this
   board's default).

   | board | before | after | swept | status |
   |---|---:|---:|---:|---|
   | EP4CGX150 SDR | 11.942 ms | **11.943 ms** | 6168 | unchanged — nursery-bound, so the cap never binds |
   | XC7A100T DDR3 | 20.109 ms | **14.400 ms** | 6400 | cap now binding, bound holds with 5.6 ms margin |
   | A-E115FB DDR2 | 25.376 ms | **21.633 ms** | 6400 | improved 15%, but **still over the 20 ms target** |

   The EP4CGX150 result confirms the prediction that a global cap change costs
   the small-heap board nothing. The A-E115FB **falsified** the other
   prediction, and in the opposite direction:

   - Predicted <=19.75 ms on the reasoning that the root scan would shrink with
     the young set, as it did on the XC7A100T (4.719 -> 3.847 ms).
   - Measured 21.633 ms, with the root scan **rising** 8.530 -> 10.096 ms.

   Most likely a sampling artefact rather than a real regression: a smaller cap
   means more collections (42 -> 63), so the *worst* of them is drawn from more
   samples. The mean moved the way the model expects — 25.089 -> 19.837 ms, a
   21% improvement, and now under target. Do not read a single worst-case figure
   as the whole story when the collection count changes with the parameter.

   **The "root scan" turned out to be two different scans, and the expensive
   one was pure waste.** `gcTRoots` bundled `getYoungRoots()` (stack + statics)
   with `scanCards()` (dirty-card walk); splitting the timer showed:

   | | A-E115FB |
   |---|---:|
   | stack + static scan | 0.647 ms (3%) |
   | **dirty-card scan** | **7.671 ms (38%)** |

   The obvious optimisation — hoisting `pushYoung`'s statics out of the scan
   loop, per the "statics live in main memory" rule — would have targeted the
   0.647 ms. Measuring first is what stopped that.

   `scanCards` walked the card table across the whole tenure span, but tenure is
   **two used regions with a huge free gap**: compacted data grows up from
   `heapStart` to `copyPtr`, promotions grow down from `tenureTop` to
   `allocPtr`. On the 1 GB board the span scanned was **99.98% free** — 4072
   card-table words to reach 2 words of real work, at ~141 cycles each (two I/O
   accesses per iteration, so no tighter loop would have helped).

   **Fix: scan only `[heapStart, copyPtr)` and `[allocPtr, tenureTop)`.** The
   gap holds no objects, so the write barrier can never mark a card there and
   there is nothing to trace even if a stale bit survived.

   | board | constants only | + card-scan fix |
   |---|---:|---:|
   | XC7A100T DDR3 | 14.400 ms | **12.523 ms** |
   | A-E115FB DDR2 | 19.887 ms | **17.338 ms** |

   Both large-heap boards now clear the 20 ms target with margin;
   `MAJOR OK`, retained 64/64, corrupt 0 on both.

   **Card granularity — done, and it needed no RTL change.** `cardShift` is
   derived as the smallest shift fitting `cardTableBudgetBytes`, so raising the
   A-E115FB budget 16 KB -> 64 KB took cards from 2048 to 512 words, matching
   the XC7A100T's granularity (the same 16 KB budget covers 4x less memory
   there, which is why its card scan was already cheap). Software reads
   `IO_CARD_SHIFT` at runtime, so nothing on the Java side changed.

   Cost: BRAM 15% -> 25% (978,272 bits) on the EP4CE115, timing still closes at
   +0.543 ns, 31,170 LE (27%).

   **A-E115FB minor pause, cumulative:**

   | step | worst | card scan |
   |---|---:|---:|
   | original constants | 25.376 ms | — |
   | retuned constants (cap 6400) | 19.887 ms | 7.671 ms |
   | + scan only used tenure regions | 17.338 ms | 5.122 ms |
   | + 512-word cards | **14.143 ms** | **1.931 ms** |

   **44% off the pause overall**, and comfortably inside the 20 ms target.
   Predicted ~13.5 ms and a 4x card-scan cut; got 14.143 ms and 2.65x — halving
   card size does not quite halve the scanned words, because scattered writes
   dirty proportionally more cards.

   **Next lever is the copy phase**, now **79%** of the pause (11.300 ms) and
   essentially unchanged throughout — see item 4.
3. ~~**Major GC constant**~~ — **FIXED 2026-08-06.** Full history below; the
   outcome is **2214.9 -> 865.6 ms (EP4CGX150) / 689.8 ms (XC7A100T)** at 36k
   live, and the address sort no longer runs at all. Design and validation:
   [gc/major-gc-evacuation.md](gc/major-gc-evacuation.md). Remaining work is
   item 24 (the object-size trade) and item 25 (loose ends).

   The measurement that started it — the recorded next action, time
   `sortUseListByAddress()` separately — on XC7A100T DDR3, 36000 live objects:

   | live objs | pause | mark | compact | **sort** | slide | copy | live words |
   |---:|---:|---:|---:|---:|---:|---:|---:|
   | 6000 | 452.6 | 199.5 | 252.2 | **186.8** | 65.4 | 33.9 | 48244 |
   | 18000 | 1134.5 | 486.3 | 647.3 | **554.6** | 92.8 | 9.4 | 72244 |
   | 36000 | **2214.9** | 915.8 | 1298.2 | **1127.6** | 170.6 | 9.5 | 108244 |

   The merge-sort hypothesis was right: **1127.6 ms of the 1298.2 ms compact
   phase, 51% of the whole pause.**

   **The data copy is 9.5 ms — 0.4%**, and that is the result that changes
   plans. A hardware block-copy engine was the obvious move given the zero-fill
   DMA gets 110.7x on this board; it would take 9.5 ms off 2215. A major GC here
   moves 108k words and spends almost none of its time doing it. **Do not build
   copy acceleration for this pause.**

   **A real defect found while measuring** (bug 29): `push()`/`pushYoung()` ran
   an `imul` bytecode — ~775 cycles of microcode on a preset with no ICU
   multiplier — on every candidate root. Precomputing `handleEnd` took mark
   915.8 -> **422.2 ms** and the pause 2214.9 -> **1720.8 ms**. Remaining at
   36k: sort 1127 (65%), mark 422 (25%), slide 171 (10%), copy 9.6 (0.6%).

   **Next, and not yet chosen** — measure the sort's actual pass count first,
   because per-handle sort cost is *flat* at ~30 µs from n=6024 to 36024 while
   `ceil(log2 n)` goes 13 -> 16, so the obvious `n x passes x constant` model is
   wrong and neither option below can be sized honestly until that is resolved:

   - **Replace the sort** with a linear-time radix distribution over the
     address. Contained, low risk, keeps every existing heap invariant. Each
     pass touches one handle per element (all three words are in the same cache
     line) against the merge sort's two or three scattered handles per step.
   - **Eliminate the sort by evacuating** rather than sliding — what G1,
     Shenandoah and ZGC all do. Source and destination are disjoint, so no
     ordering is needed. JOP suits this *better* than HotSpot: relocating an
     object costs one word (the handle's `OFF_PTR`) instead of a pointer-
     adjustment phase. Cost: needs free >= live, and changes the layout
     invariants `carveNursery` and the tenure-bounded card scan depend on.
     Design note: [gc/major-gc-evacuation.md](gc/major-gc-evacuation.md).

   **Why a desktop JVM does not have this problem**: not software versus
   hardware — the data structure. HotSpot has no handle table, so nothing is
   sorted; references are direct pointers, marking uses a side bitmap, and
   compaction forwards over regions. JOP's handle indirection forces a full
   address sort of every live object on every major GC, and a handle is exactly
   one 256-bit cache line so no walk of the table ever gets spatial reuse. Same
   root cause as item 4.
4. **Copy phase — now the dominant term**, 11.3 ms of a 14.1 ms A-E115FB pause
   (79%) and 10.3 ms of 12.5 ms on the XC7A100T (82%). It barely moved when the
   clock rose because it is **latency-bound, not clock-bound**: 1766 ns/handle
   at 75 MHz is *132* cycles against *162* on the 100 MHz DDR3 board.

   The dead path is already down to two main-memory reads per handle
   (`OFF_NEXT` to walk `youngList`, `OFF_SPACE` to test survivorship) with
   run-splicing removing most writes — so there is no easy fat left. The cost is
   structural: the handle table is **2 MB against a 32 KB cache**, and
   `HANDLE_SIZE` = 8 words = 32 bytes = **exactly one 256-bit cache line**, so
   every handle touched is one compulsory miss with no intra-handle locality.
   ~6400 scattered line fetches to find ~66 survivors.

   Both causes are placement decisions, not algorithmic necessities:
   - `youngList` is a linked list, so walking it needs `OFF_NEXT` from each
     handle. A dense **array of refs** would put 8 per cache line — 8x fewer
     misses for the traversal.
   - The survivor mark lives in the handle (`OFF_SPACE == YOUNG_SURV`), forcing
     a random read each. A dense **bitmap** would be 6400 bits = 200 words
     ~ 25 cache lines instead of 6400.

   Together: ~6400 scattered fetches -> ~825 sequential ones. That is where a
   5-8x copy improvement would come from. **It is a real redesign** of the young
   generation bookkeeping (allocation, marking and sweeping all change), and
   this area has produced subtle premature-collection bugs before — which is why
   `MultiArrayGcTest` and `IntHandlerGcTest` exist.

   **Written up in [gc/copy-phase-redesign.md](gc/copy-phase-redesign.md)** —
   measurements, the structural analysis, a four-stage plan where each stage is
   independently measurable, the constraints that must not break, and the open
   questions (cache pressure being the main one). Not started.

## 7. Hardware setup

| board | cable | how it is programmed |
|---|---|---|
| EP4CGX150 (SDR) | **Terasic USB-Blaster** (`ep4cgx150`, since 2026-10-27; on the carrier's JTAG0 from 2026-10-15 to 10-27) | `jtag_probe_map --cable ep4cgx150`; configures in ~10 s (~72 s on the carrier), NetTest clean after the swap |
| XC7A100T + DB_FPGA V5 (DDR3) | RP2040 on the DB-V5, pico-dirtyJtag | `openFPGALoader` |
| A-E115FB (1 GB DDR2) | **pico-usb-debug-jtag carrier, JTAG0 (J5)** (`ae115fb`, since 2026-10-27) — a level-shifted Pico running pico-usb-blaster, serial `e66440a2`, Quartus name `USB Blaster` (space). On the Terasic (2026-10-12 to 10-27) the chain dropped mid-stream and every configuration failed | `quartus_pgm -c "$(jtag_probe_map --cable ae115fb)"`, after `--assert-device ae115fb`; configures in ~41 s. The JTAG bank is bank 1 at 2.5 V (jumper J2); the header's VTREF is 3.3 V, so a bare Pico would also do |
| Colorlight i5 (ECP5, 8 MB SDR) on its ext board | DAPLink on the ext board (`i5`) | `openFPGALoader -b colorlight_i5` — also the UART bridge. The module moved to the second base board on 2026-10-27 |
| Colorlight i5 (ECP5, 8 MB SDR) on the SECOND fpga-db-colorlight-i5 base board | that unit's RP2040-STAMP, pico-dirtyJtag (`colorlight-db-i5`, since 2026-10-27) | `make -C fpga/colorlight-db-i5 [CFG=colorlightDbI5Eth] program` (`--assert-device`, then openFPGALoader through the stamp); console `colorlight-db-i5-0` at 1 Mbaud. DoAll 68/68 on `colorlightDbI5Sdram` and `colorlightDbI5Eth` |
| CYC5000 (Cyclone V, 8 MB SDR) | on-board Arrow USB Blaster TEI0050 (`cyc5000`) | `openFPGALoader -b cyc5000` on an **.rbf** — see below |
| Alchitry Au V2 (XC7A35T, DDR3) | on-board FT2232H (`alchitry`) | `make -C fpga/alchitry-au program` (Vivado hw target) |

**The Alchitry Au is the smallest part in the set and the only one where fit is
the binding constraint** — XC7A35T, 20,800 LUTs. Brought up end-to-end
2026-08-22 (`auSerial`: build, program, serial download at 2 Mbaud, HelloWorld
and `JbeBench` running). Two things about it are not like the other boards:

- **It needs a 4 KB L2, not the 32 KB default.** With the default it needs
  22,554 LUTs and does not fit. `JopMemoryConfig.l2SetCount = 64` in the
  preset; the size costs nothing measurable — see [item 50](#item-50).
- **Its UART is the FT2232H's interface 1**, sharing vid:pid `0403:6010` with
  the CYC5000's Arrow blaster, so it is resolved by product string as well:
  `usb_serial_map --by-id alchitry`. Reprogram before each download, or use
  `download.py -r` to reset the core over UART without touching JTAG.

**Colorlight i9+ v6.1 (XC7A50T) — evaluated on paper 2026-08-22, not ordered.**
32,600 LUTs, between the Au's 20,800 and the XC7A100T's 63,400, so it would say
where the fit line falls. Its memory is **8 MB of 32-bit-wide SDRAM**
(M12L64322A) — the same width as the Colorlight i5, so `BmbSdramCtrlWide` and
`SdramCtrlNoCke` already cover it (CKE is tied VCC, CS tied GND). Two things to
check before building anything: **DQM0-3 are tied to GND**, so there is no byte
masking and every write is a full 32 bits; and the board itself has **no UART**
— to be solved by a base board carrying an RP2040-stamp for programming and
serial. Board doc: `/srv/git/Colorlight-FPGA-Projects/colorlight_i9plus_v6.1.md`.

Note it is an **SDR** board, so it is not comparable with the Au or the Wukong
DDR3 builds — `createSdr` has no L2 at all. The like-for-like comparison would
be the Artix-7 SDR path (`wukongSdrFull` / `JopSdramWukongTop`), not a DDR3
preset with its part-specific MIG.

The **Alchitry Io V2** daughter board (24 LEDs, 24 DIP switches, 5 buttons,
4-digit seven-segment) is fully pin-mapped in `Board.scala` and wired into
`SystemAssembly.alchitryAuV2WithIo` — but **no preset selects it**, so nothing
drives it. Its only reference outside its own definition is `JopConfigTest`.
Same species as the microcode-fallback coverage gap in item 18: config no
preset selects gets no coverage.

**The CYC5000's Arrow blaster needs two things nobody wrote down.** It is an
FT2232H (`0403:6010`), so its vid:pid is shared with every other FTDI dual-UART
part — `jtag_probe_map` identifies it by serial (`ARA…`) and product string.
`openFPGALoader` needs neither of the following and is the easy path; Quartus
needs both:
- `libjtag_hw_arrow.so` in `quartus/linux64/`. It does **not** ship with
  Quartus in any version — it comes from Arrow/Trenz and is copied in by hand.
  It works in 18.1 as well as 25.1.
- `ftdi_sio` unbound from **interface 0 only**:
  `echo -n 1-8:1.0 | sudo tee /sys/bus/usb/drivers/ftdi_sio/unbind`, then
  `pkill jtagd`. Interface 1 must stay bound — that one is the FPGA UART.
  With the driver present but `ftdi_sio` still attached, `jtagconfig` lists
  nothing, which is what made "Quartus cannot see this board" look true.

Also: `openFPGALoader` refuses a `.sof` for SRAM programming, so the CYC5000
flow converts to `.rbf` with `quartus_cpf` first.

**Why the Pico USB-Blaster clone cannot configure either Altera board — it has
no level shifter.** (SUPERSEDED 2026-08-29 for the EP4CGX150: the
[pico-usb-debug-jtag](https://github.com/peteryates1/pico-usb-debug-jtag)
carrier does exactly what the last paragraph here prescribes, and that board now
programs and runs from a Pico. The analysis below is why, and still applies to
any *bare* Pico.) Pin 4 of the Altera 10-pin JTAG header is VCC(TRGT); a
genuine USB-Blaster powers its output buffers and sets its input thresholds from
that pin, which is how one cable spans 1.5-5 V targets. The Pico is fixed 3.3 V
in both directions. The EP4CGX150's JTAG bank is **2.5 V** (TDI/TMS 10 k pull-up
to 2.5 V, TCK 1 k pull-down, TDO no pull), so:
- Pico -> FPGA (TCK/TMS/TDI) drives 3.3 V into a 2.5 V bank, forward-biasing the
  input clamp diodes into VCCIO. Out of spec and potentially damaging.
- FPGA -> Pico (TDO) presents 2.5 V into an RP2040 input whose V_IH is ~0.65 x
  IOVDD ~ 2.15 V — only ~0.35 V of margin, marginal at 6 MHz over flying leads.

This explains the whole symptom set: IDCODE reads fine (short burst), sustained
shifts corrupt after the first byte, and a 3.5 MB configuration stream never
completes. **No firmware change can fix it** — three were tried and all failed.
Fix is a fixed-direction translator (74LVC8T245 / 74LVC2T45) with VCCB taken
from header pin 4. Avoid TXS0108E (open-drain oriented, poor at 6 MHz push-pull).

One real firmware bug *was* found and fixed on the way: `gpio_init()` leaves
RP2040 pads pull-DOWN, but a target's TDO is high-Z outside Shift states, so a
genuine Blaster reads 1 where the clone read 0. `gpio_pull_up()` on TDO and
DATAOUT now makes the bit-bang reads match the genuine cable byte-for-byte
(verified by usbmon capture). Diagnostic tool: `pico-usb-blaster/jtag_pintest.c`,
which selects the probe by bus:dev — necessary because a genuine cable and the
clone share VID:PID 09fb:6001.

`fpga/scripts/jtag_probe_map` resolves board → USB serial → the selector each
tool needs; `usb_serial_map` does the same for tty devices. **Never hardcode port
paths** — they move on every replug. An alias names whatever the serial is
attached to: a Pico soldered to a board names that board, but the Terasic is a
cable that moves.

## 8. Traps that cost real time — worth reading before debugging hardware

- **Ghost USB devices.** The VM held stale passthrough entries: a physically
  disconnected board still appeared in `lsusb`/sysfs, and writes to it
  "succeeded" at a plausible rate while reaching nothing. This invalidated a
  full day of firmware theories. **Tell: transfers succeed but produce no
  observable effect, and no firmware change alters the throughput.** Disconnect
  and replug everything.
- **Tools that open the first matching VID:PID.** A genuine Altera cable and the
  Pico clone are both `09fb:6001`. `openFPGALoader` ignores `--busdev-num` on
  *both* its dirtyJtag and usb-blaster backends; `program_fpga` used
  `libusb_open_device_with_vid_pid` (now patched to take `bus:dev`).
  `quartus_pgm -c "<cable name>"` selects correctly.
- **The A-E115FB LEDs lie.** The board auto-loads a factory EPCS demo at
  power-up that blinks LED0 and lights the rest — indistinguishable from a
  running design. LED0 blinked with the FPGA *unconfigured*, which is what
  exposed it. Use the UART.
- **Small UART dividers quantise badly.** `UartCtrl` divides by `baud x 5
  samples`; at 75 MHz a 2 Mbaud request gives a divider of 7.5 -> 7 = +7%, far
  outside tolerance and unframeable at any host rate. Keep the divider large.
- **Generational GC is UNSOUND on any preset without `hasCardTable`, and it
  fails silently.** `GC.USE_GENERATIONAL` defaults to true, but the card table
  is per-preset. Without it `JopCore` drives `cardRdData := 0`, so
  `IO_CARD_SHIFT` reads 0, every card read returns 0, and `scanCards` finds
  nothing — the remembered set is permanently empty, every tenured->nursery
  reference is invisible to the minor collector, and those young objects are
  collected while still live. Measured on the CYC5000: **copied 3 survivors
  instead of 66, `corrupt 23`, `MAJOR FAIL`** — while **`DoAll` passed 66/66 on
  the same bitstream minutes earlier**. The mutator cannot see the damage; only
  the collector can. `GcPauseTest`'s verify step is the only thing in the suite
  that catches it.
  **Only three standalone presets set it**: `ep4cgx150Serial`,
  `xc7a100tDbSerial`, `ae115fbDdr2` (plus derivatives). Seventeen do not,
  including every Wukong preset, `max1000Sdram`, `auSerial`, `ep4ce6Sdram` and
  `xc7a100tDbFull` — so any GC result recorded on those boards after
  generational became the default should be treated as suspect.
  **GUARDED as of 2026-08-04.** `GC.init` now reads `IO_CARD_SHIFT` before
  laying out the heap and sets `genActive = USE_GENERATIONAL && shift != 0`
  (hardware never reports below `cardMinShift = 2`, so 0 is an unambiguous
  "absent" sentinel). Without a card table it falls back to the classic
  mark-compact collector, which needs no remembered set and is always safe.
  Verified both ways on the CYC5000 — the same configuration that gave
  `corrupt 23 / MAJOR FAIL` now reports
  `GC: classic (no card table - generational disabled)` with `corrupt 0`,
  `MAJOR OK`.

  **The collector is now named at boot**, so the mode is visible instead of
  inferred from a corrupted heap later:

  ```
  GC: generational, 64-word cards     <- CYC5000
  GC: generational, 512-word cards    <- XC7A100T, A-E115FB
  GC: classic (no card table - generational disabled)
  ```

  Seeing `GC: classic` on a board you expected to be generational is the signal
  that `hasCardTable` is missing from its preset. The other sixteen presets are
  now *safe* but still *slow* — they run classic, so add `hasCardTable` to any
  board where generational performance is wanted.
- ~~**`GC.wrIntG` prints only the low 5 digits.**~~ **FIXED.** It started at
  `if (v >= 10000)`, so any value >= 100000 was silently truncated — on a 1 GB
  board that is every heap figure it prints. A `[carve ...]` line read as a
  ~500 KB heap when the real values were `hStart=535768`, `hSize=267891496`,
  `nSize=1048576`. `GcStressTest` had its own copy of the same printer, which
  wrapped both the round counter and `GC.freeMemory()`. Both now print the full
  32-bit range (and handle `Integer.MIN_VALUE`, which the old code both
  truncated and mis-negated). Verified on the A-E115FB: `f=1067369664`.
  **Related trap that this exposed**: the `[carve ...]` line was appearing at
  all only because `java/apps/Smallest/HelloWorld.jop` was a stale build from
  when `GEN_TRACE` was true. `GEN_TRACE` is `false` in the current source. That
  is the documented "make does not reliably rebuild apps" gotcha showing up as
  a phantom debug line — rebuild the app before trusting anything it prints.
- **A component testbench can model the hardware correctly and the contract
  wrongly.** `CacheToDdr2AdapterSim` faithfully reproduced the DDR2 local
  interface, where a write completes on `local_ready` and returns nothing — and
  passed, while `LruCacheCore` above it was deadlocked waiting for a write
  response. **An adapter has two interfaces; a testbench that only models the
  far one proves half of it.** Wire the real consumer in.
- **Measure completions, not acceptances.** `LruCacheCore` has a 4-deep input
  FIFO, so `frontend.req.ready` keeps asserting after everything behind it has
  stopped. The first version of `CacheDdr2EvictSim` reported PASS on a fully
  deadlocked cache for exactly this reason.
- **A gapless UART stream can lock a receiver into a stable wrong byte.** Sent
  back-to-back with no idle line, one repeated value has several phases that
  yield a valid start bit, eight data bits and a valid stop bit; the receiver
  picks one and never leaves. `0xAA` has three such false locks — `0x35`,
  `0x4D`, `0x53`. **Tell: perfectly clean framing, no aliasing, wrong content,
  and the byte is not explainable by any baud error.** Before blaming the
  sender, check that the line ever goes idle. Any handshake that repeats a byte
  needs its interval timed in real units (`io_us_cnt`), never in instruction
  counts — an instruction count tracks the clock but not the baud, so it
  silently inverts when either changes.
- **`make -C java all` does not reliably rebuild apps.** Force
  `make -C java runtime && make -C java/apps/<X> clean && make -C java/apps/<X> [APP_NAME=Y]`.
  Stale `.jop` files have produced both false passes and false failures.
- **JOP keeps statics in main memory**, so `getstatic`/`putstatic` are memory
  accesses. Hoisting a static out of a hot loop is a real optimisation.
- **`OFF_TYPE` is only read by the collector**, never by `iaload`/`iastore`. An
  array can be completely broken for GC while working perfectly for the mutator —
  which is why DoAll's `MultiArray` passed throughout the multianewarray bug.
- **`checkcast` is not implemented for array types**: `(int[]) someObject` throws.
- **Don't count `dmesg` lines to judge USB stability** — the ring buffer evicts
  them and the count falsely holds constant. Watch `devnum` instead.
- **A flaky USB cable looks exactly like a design failure.** During the
  2026-08-04 `GcPauseTest` run the EP4CGX150's CP2102N vanished from the bus
  mid-test; `download.py` died with "device reports readiness to read but
  returned no data". Nothing in software touched it — the device was simply
  gone from `usb_serial_map` and only returned, at a new devnum, after a
  physical replug. **Tell: the port disappears entirely rather than erroring,
  and it happens partway through sustained traffic rather than at open.**
  **Confirmed to be the cable**: after swapping it out, a `GcStressTest` soak on
  the same board ran **704,984 rounds** (~7M allocations, 10.5 MB of continuous
  2 Mbaud output over ~5 min) with zero serial errors and the devnum constant
  across 145 samples taken every 2 s — far heavier traffic than the run that
  failed. Before believing a mid-run failure on any board, check the tty still
  exists and its devnum has not changed.
- JVM tests deliberately fire hardware exceptions; judge by ok/fail text and
  `JVM exit!`, not `excFired`. Grepping for "exception" also matches the test
  *name* `HwExceptionTest`.
- **Testbench: decide acceptance from the value the DUT actually saw** at that
  edge. Randomising a `ready` signal and then using the new value to decide
  whether the current command was accepted produces duplicated transactions that
  look exactly like an RTL ordering bug.

## 9. Build quick reference

**Running a benchmark on a board** — `fpga/scripts/run_bench <board> <bitstream>
<app.jop> [seconds]`, for `ae115fb` / `wukong` / `ep4cgx150`. It reprograms
first (mandatory: a previous download consumes the ready handshake and the board
then looks dead), asserts the IDCODE (the two Altera boards share one cable),
and picks the per-board UART and baud. (It carried the Wukong at 2037000 until
2026-08-18 — not a typo but a rounding error, now fixed at source by
`jop.io.UartBaudTick`; bitstreams older than that date still need it.) `fpga/scripts/scale_parse.py <log>` recovers `jbe.Scale` results from
the per-core timers rather than the printed `AGGREGATE`, because the CH340 drops
a character every few hundred at 2 Mbaud and has already mangled that line.


```bash
# GC / test apps.  Use `rm -rf build`, NOT `make clean`: clean deletes
# HelloWorld.jop, because JOP_OUT derives from APP_NAME (item 13).
make -C java runtime
rm -rf java/apps/Small/build && make -C java/apps/Small APP_NAME=GcPauseTest
rm -rf java/apps/JvmTests/build && make -C java/apps/JvmTests      # DoAll

# A-E115FB DDR2
cd fpga/a-e115fb-ddr2
make ip                        # regenerate the DDR2 IP (needs Quartus 18.1)
make PROJECT=jop_ddr2 all      # or PROJECT=ddr2_exerciser for the memory test
/opt/altera/18.1/quartus/bin/quartus_pgm -c "USB-Blaster [1-5]" -m JTAG -o "p;output_files/jop_ddr2.sof"
```

**Program, then download — in that order, every time.** The serial bootloader
listens once, right after configuration, so a failed download needs a reprogram
before the retry (the script's own retry cannot work).

| board | program | download |
|---|---|---|
| EP4CGX150 | `make -C fpga/qmtech-ep4cgx150-sdram program` | `… /dev/ttyUSB0 2000000` |
| XC7A100T | `make -C fpga/qmtech-xc7a100t-dbfpga-v5 ddr3-program` | `… /dev/ttyACM0 2000000` |
| Colorlight i5 | `make -C fpga/colorlight-i5 program` | `… <DAPLink by-id> 1000000` |
| CYC5000 | `make -C fpga/cyc5000-sdram program` | `… /dev/ttyUSB2 2000000` |
| Wukong | `openFPGALoader -c dirtyJtag --busdev-num "$(jtag_probe_map --busdev wukong)" <bit>` | `… /dev/ttyUSB3 1000000` |

**The Wukong needs the PATCHED openFPGALoader** (see `jtag_probe_map`'s header):
its Pico 2 W runs dirtyJtag, so two dirtyJtag probes are attached and stock
openFPGALoader silently takes whichever enumerated first. Its Makefile's
`UART_BAUD := 1000000` is right only for a bitstream built after 2026-08-07;
older ones are 2 Mbaud, where the on-board CH340N drops characters.

```bash
python3 fpga/scripts/download.py -e <app.jop> <tty> <baud>
```

**The baud is baked into the bitstream** — the UART divider is fixed at build
time, so downloading at the wrong rate simply never handshakes. It is 2 Mbaud
everywhere except the i5, which is 1 Mbaud over the DAPLink.

**Port paths above are examples, not constants.** They renumber on every replug
— the XC7A100T's `ttyACM0` and the CYC5000's `ttyUSB2` both moved during a
single session. Re-resolve with `fpga/scripts/usb_serial_map` (tty) and
`fpga/scripts/jtag_probe_map` (JTAG) rather than trusting this table.
