# Where we are

> ## How to read this file
>
> | you want | go to |
> |---|---|
> | **what to work on next** | [§1 Outstanding now](#1-outstanding-now--in-priority-order) — highest first |
> | **whether item N is open** | [§2 All items](#2-all-items--summary) — the scannable index |
> | **why an OPEN item is the way it is** | [§3 Item detail](#3-item-detail-and-journals) — summary and gotchas per open item |
> | **a CLOSED item, or any full investigation** | `docs/status/item-N.md` — every closed item's §2 entry opens with its link |
> | **where NOT to spend effort** | [item 50](#item-50) and [`architecture/tuning-guide.md`](architecture/tuning-guide.md) — the measured negative results |
>
> **Item numbers are stable IDs**, not reading order, and they are referenced
> from other documents and from commit messages. `#item-N` anchors resolve for
> all of them.
>
> **Only open items' detail lives here** since 2026-12-19 ([item 155](#item-155)).
> The file had grown to 17,920 lines, 15,799 of them the detail of 183 closed
> and record items. Each now lives in `docs/status/item-N.md`, and its anchor
> sits on its §2 line, so every `#item-N` link still lands on the item. Nothing
> was deleted -- every line was checked present after the move. **Closing an
> item:** strike its heading, drop its §1 line, move its §2 entry to Closed with
> `<a id="item-N"></a>` and its journal link, and move its section to
> `docs/status/item-N.md`. An open item's section stays under 100 lines; the
> rest of its story goes to its journal.
>
> `make check-build` asserts every item is anchored, no anchor is defined twice,
> every `#item-N` link in the repo resolves, no CLOSED item sits in the priority
> list, every journal is present and linked, §2 lists every item exactly once
> with its Open list equal to §1 (since 2026-10-13), and only open items have
> a section here, none of 100 lines or more (since 2026-12-19).


## 1. Outstanding now — in priority order

One line each, highest first. **This section is the ground truth for what is
open** — an outstanding item from any other document belongs here too, not only
there. Reasoning and journals are in [section 3](#3-item-detail-and-journals);
closed items stay in [section 2](#2-all-items--summary).

**Owner's priority (2026-12-12): correctness, stability and core
functionality first.** Items that wait on hardware not yet built or not on
the bench (the cluster carrier, flash boot, MAX1000) sit at the end.
Re-ranked the same day by that rule: correctness, stability and core
functionality (#64, #206, #41, #167, #53, #3) above the performance projects.
**Re-ranked 2026-12-19 (owner): correctness first** -- what decides whether a
result can be trusted (#210's console, #63's unexplained crash, #205's
JopSim stack, #209's clock-pin gap -- all four closed by 2026-12-20) above #41's timing closure (closed 2026-12-20) and the
performance work.

The order is a proposal, not a decree. It puts work that CORRECTS OR PROTECTS
THE RECORD first — a wrong answer about the product costs one bug, but a wrong
answer about the evidence costs confidence in every result built on it — then
correctness defects, then capability gaps, then performance. A broken capability
nothing depends on ranks below a measurement that could mislead someone.

1. **[#226](#item-226)** — The Pico programmers have to run unattended. The one on the XC7A100T's DB V5 refused every USB request for 40 hours and nothing noticed. All six run firmware that recovers by itself since 2026-12-30; open is a night of the stress test on a Pico 2 W and on `pico-usb-blaster`
2. **[#241](#item-241)** — One Pico for the Kintex and the Wukong: the board `fpga-stack` is ordered and has two JTAG ports, four serial ports and a debug input; our firmware does one JTAG port and two serial ports. Waits for the board
3. **[#237](#item-237)** — The QMTECH XC7K325T development board (Kintex-7) runs JOP with up to twelve full cores; what a real program gains from them and from larger caches is to be measured
4. **[#179](#item-179)** — A method call and its return cost ~130 cycles (measured 2026-12-20: 119 on SDR, 72 % microcode execution, 24 % reads) — about half of Kfl's cycles, a third of UdpIp's, over a quarter of Lift's — and `idle/direct` is mostly their memory reads. The largest performance lever, and it keeps predictability: on-chip method tables, a hardware call sequencer, inlining at link time ([analysis](analysis/performance-outlook.md))
5. **[#54](#item-54)** — Statics are Kfl's largest stall category (41 %) and no cache touches them. Counted 2026-11-11: the whole region is 1.6-2.3 KB in every image, so one block RAM holds it, worth about 16 % of Kfl's cycles; the SMP design is what is left
6. **[#55](#item-55)** — The core stalls on writes whose result it never uses — about 3.5-5 % of cycles, not the `idle/direct` share first blamed on it, which is reads ([179](#item-179)). Needs read-after-write forwarding and an SMP story
7. **[#4](#item-4)** — Copy phase — 79-82% of the minor pause and the dominant remaining term
8. **[#39](#item-39)** — The L2 hit path is serial — 3 cycles per hit, 58-61 % of the DRAM access interval. **[50](#item-50) raises the priority of this**: bytecode fill is a sequential burst and improved only 3 % with a 32 KB L2 in front of DDR3, which is what a 3-cycle hit would predict
9. **[#5](#item-5)** — The BMB arbiter sets the clock ceiling — FREQUENCY, not core count
10. **[#18](#item-18)** — Software/microcode fallback coverage is uneven — 18 of 32 configurables
11. **[#19](#item-19)** — Write the missing `_sw` microcode handlers
12. **[#20](#item-20)** — Decide whether the double group gets microcode at all
13. **[#27](#item-27)** — The `aastore` type check's cost was never measured
14. **[#7](#item-7)** — Root-scan floor: 2.2 / 4.7 / 8.5 ms across SDR / DDR3 / DDR2
15. **[#40](#item-40)** — A leaner MSHR entry — each holds a full cache line of write data a read miss never uses
16. **[#42](#item-42)** — Secondary-hit merging is not implemented — a request to a line being filled replays
17. **[#21](#item-21)** — Colorlight i5 is EBR-bound in BRAM-only builds, not logic-bound
18. **[#11](#item-11)** — Application benchmark exists (`java/apps/JbeBench`) — remaining questions it should answer
19. **[#56](#item-56)** — WBNI: derive the hardware config from the application. **JOPizer static profile DONE**; the remaining bulk is a measurement FRAMEWORK (preferably Java) across the hardware set
20. **[#178](#item-178)** — The JOP cluster carrier (four i9+ on one board, linked by a mesh) is not made yet: one bitstream serves all four sockets, taking its straps and its UART pins from the PCB's tables, and builds clean in Vivado; the PCB netlist matches pin plan v2, and in the layout each link's lines match in length to 1.1 mm. XDC fixes go back to its designer, and bank 16's VCCO, the speed grade, the ETH1 LED pins, the Ethernet pairs' impedance and what the modules' flash holds stay open. Ranked here because the plan has to settle before the board is made **Deferred 2026-12-12 (owner): the board has to be built first.**
21. **[#82](#item-82)** — Flash boot has been unbuildable since 2026-03-13; a hardware-verified capability deleted as collateral **Deferred 2026-12-12 (owner): it is known to have worked; it matters once there is a system to deploy.**
22. **[#84](#item-84)** — No MAX1000 configuration fits the 10M08 — single-core overflows it by a third **Deferred 2026-12-12 (owner): waits for a MAX1000 on the bench; not an important item.**
23. **[#221](#item-221)** — A device that writes memory by itself is unsafe: the collector moves arrays, and the core's caches do not see the write. No device does this today; it blocks the first that would
24. **[#222](#item-222)** — SpinalHDL is 1.12.2 and 1.15.0 is out: an upgrade re-proves every design. Item 220, which it waited for, is closed
25. **[#231](#item-231)** — jop-eclipse, the plugin: a project wizard, a platform page and the microcode editor, on top of what `jop eclipse` does without it
26. **[#244](#item-244)** — A program for JOP cannot have unit tests: JUnit needs reflection, which JOP does not have
27. **[#246](#item-246)** — Which serial port is the board's console, and which its debugger's, is asked, not found
28. **[#247](#item-247)** — The FPGA's design is built and loaded by hand, with one lab's setup
29. **[#248](#item-248)** — Nothing says that a project's copy of the repository is behind
30. **[#249](#item-249)** — A program does not say which design it is for, nor see that it is on another
31. **[#250](#item-250)** — The CYC5000's design misses its timing since some change after 2026-12-10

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

- **[4](#item-4)** — Copy phase — 79-82% of the minor pause and the dominant remaining term
- **[5](#item-5)** — The BMB arbiter sets the clock ceiling — FREQUENCY, not core count
- **[7](#item-7)** — Root-scan floor: 2.2 / 4.7 / 8.5 ms across SDR / DDR3 / DDR2
- **[11](#item-11)** — Application benchmark exists (`java/apps/JbeBench`) — remaining questions it should answer
- **[18](#item-18)** — Software/microcode fallback coverage is uneven — 18 of 32 configurables
- **[19](#item-19)** — Write the missing `_sw` microcode handlers
- **[20](#item-20)** — Decide whether the double group gets microcode at all
- **[21](#item-21)** — Colorlight i5 is EBR-bound in BRAM-only builds, not logic-bound
- **[27](#item-27)** — The `aastore` type check's cost was never measured
- **[39](#item-39)** — The L2 hit path is serial — 3 cycles per hit, 58-61 % of the DRAM access interval
- **[40](#item-40)** — A leaner MSHR entry — each holds a full cache line of write data a read miss never uses
- **[42](#item-42)** — Secondary-hit merging is not implemented — a request to a line being filled replays
- **[54](#item-54)** — Statics are Kfl's largest stall category (41 %) and no cache touches them
- **[55](#item-55)** — The core stalls on writes whose result it never uses — about 3.5-5 % of cycles, not the `idle/direct` share first blamed on it
- **[56](#item-56)** — WBNI: derive the hardware config from the application. JOPizer static profile done; the measurement framework is the bulk
- **[82](#item-82)** — **Flash boot has been unbuildable on BOTH boards since 2026-03-13** — a working, hardware-verified capability removed as collateral by a refactor (OPEN)
- **[84](#item-84)** — No MAX1000 configuration is known to fit — a 1- or 2-core 10M08 setup is wanted (OPEN)
- **[178](#item-178)** — The JOP cluster carrier's mesh builds clean as one bitstream for all four sockets, and its PCB netlist matches the plan; questions stay open before it is made
- **[179](#item-179)** — A method call and its return cost ~130 cycles, about half of Kfl's; `idle/direct` is mostly their memory reads
- **[221](#item-221)** — A device that writes memory by itself is unsafe: arrays move, and the caches do not see the write. None does today
- **[222](#item-222)** — Upgrade SpinalHDL from 1.12.2
- **[226](#item-226)** — The Pico programmers have to run unattended
- **[231](#item-231)** — jop-eclipse, the plugin, cut down to what stock Eclipse cannot do
- **[237](#item-237)** — The QMTECH XC7K325T development board: twelve full cores run; a real program and the method cache to be measured
- **[241](#item-241)** — One Pico for the Kintex and the Wukong: firmware for the board `fpga-stack`
- **[244](#item-244)** — Unit tests of a program for JOP, with JUnit, from Eclipse
- **[246](#item-246)** — Which serial port is the board's console, and which its debugger's, is asked, not found
- **[247](#item-247)** — The FPGA's design is built and loaded by hand, with one lab's setup
- **[248](#item-248)** — Nothing says that a project's copy of the repository is behind
- **[249](#item-249)** — A program does not say which design it is for, nor see that it is on another
- **[250](#item-250)** — The CYC5000's design misses its timing

### Closed

Marked closed in the heading or here, sorted by ID.

- <a id="item-1"></a>~~**[1](status/item-1.md)**~~ — Generational GC is unsound on SMP — RESOLVED (2026-08-15
- <a id="item-2"></a>~~**[2](status/item-2.md)**~~ — `JopIhluGcBramSim` cannot fail — CLOSED 2026-08-16
- <a id="item-3"></a>**[3](status/item-3.md)** — ~~Sixteen presets still run classic GC~~ — CLOSED 2026-12-13: it was 13; nine omissions now build a card table (generational on the board: `xc7a100tDbFull`, `wukongSdrAllCu`, `auSerial` -- DoAll 68/68 x2 and GcPauseTest `MAJOR OK` each; `wukongBram` runs), four stay classic by design with their reasons. Guard: `GenerationalGcPresetTest`
- <a id="item-6"></a>~~**[6](status/item-6.md)**~~ — Major GC constant unexplained — LARGELY FIXED 2026-08-06, 2.6-3.2x
- <a id="item-8"></a>**[8](status/item-8.md)** — ~~XC7A100T timing margin is +0.001 ns — one bad run in seven~~ — CLOSED 2026-12-12: item 163's restructuring took the stack cache off every worst path; `xc7a100tDbSerial` +0.427..+0.649 ns over five placer runs (make flow +0.568), DoAll 68/68 x3 and DeepAll 4/4 x2 on the board. Guard: none in CI (it has no Vivado); `hw_verify` refuses a violating bitstream
- <a id="item-9"></a>~~**[9](status/item-9.md)**~~ — Pico USB-Blaster needs a level shifter (74LVC8T245 or 2x 74LVC2T45)
- <a id="item-10"></a>~~**[10](status/item-10.md)**~~ — pico-usb-blaster protocol bug — low-level shift works, Quartus handshake does not
- <a id="item-14"></a>~~**[14](status/item-14.md)**~~ — Stack cache SDRAM integration — **CLOSED 2026-10-13**, done as [item 133](#item-133): per-core regions, bounded, flushed on halt; `DoAll`, `DeepAll` and `ThreadAll` on the Wukong's DDR3 and SDR
- <a id="item-15"></a>~~**[15](status/item-15.md)**~~ — `GcPauseTest` on the Wukong boards — never run — DONE
- <a id="item-16"></a>~~**[16](status/item-16.md)**~~ — Colorlight i5 SDRAM ("stage 2" of that board's bring-up — unrelated to
- <a id="item-22"></a>~~**[22](status/item-22.md)**~~ — Five `_sw` handlers exist but do not work — RESOLVED. It was two
- <a id="item-23"></a>~~**[23](status/item-23.md)**~~ — `f_multianewarray` handles exactly 2 dimensions — FIXED
- <a id="item-24"></a>~~**[24](status/item-24.md)**~~ — The evacuation trade is untested at larger object sizes
- <a id="item-25"></a>~~**[25](status/item-25.md)**~~ — Two loose ends from the GC work — DONE 2026-08-06
- <a id="item-26"></a>~~**[26](status/item-26.md)**~~ — Reference arrays carry no element class — FIXED
- <a id="item-28"></a>~~**[28](status/item-28.md)**~~ — `DoAll` dies at `CollectionTest` on the Wukong — FIXED
- <a id="item-29"></a>~~**[29](status/item-29.md)**~~ — ~~`BytecodeFetchStage: JumpTable integration` is flaky in CI~~ — **FIXED** (X-state)
- <a id="item-30"></a>~~**[30](status/item-30.md)**~~ — ~~`JopJvmTestsBramSim` — the CI baseline job — intermittently dies~~ — **FIXED** (X-state)
- <a id="item-31"></a>**[31](status/item-31.md)** — ~~the BMB arbiter caps timing closure on both FPGA families~~ — CLOSED 2026-12-13 as a duplicate of [item 5](#item-5): the same arbiter path family, of which this item is the measurement table; item 41's 2026-12-13 changes are the first structural attack on it
- <a id="item-32"></a>**[32](status/item-32.md)** — ~~UART corruption on seed 871203250~~ — CLOSED 2026-12-13, not reproducible: not seen since 2026-08-18 at any seed, and the sims now start from forced known state (`check-sim-xstate.sh`, `JopSimDefaults`), the class of fault it was; the original cause was never found
- <a id="item-33"></a>~~**[33](status/item-33.md)**~~ — `AlteraLpm.createRam` discarded the debug stack-RAM address
- <a id="item-34"></a>~~**[34](status/item-34.md)**~~ — 4-CORE STATUS after the fetch-stall fixes — the SDRAM row is
- <a id="item-35"></a>~~**[35](status/item-35.md)**~~ — `AlteraSdramAdapter` has NO simulation coverage — DONE
- <a id="item-36"></a>~~**[36](status/item-36.md)**~~ — The `stall freezes jpc, jinstr and the dispatch address` formal
- <a id="item-37"></a>~~**[37](status/item-37.md)**~~ — The method cache dominates real memory traffic — CLOSED 2026-11-11: since [51](#item-51)'s 8 KB default, bytecode fill is 3-6 % of stall, re-measured at HEAD
- <a id="item-38"></a>~~**[38](status/item-38.md)**~~ — ANSWERED: stall share is 34-55 % — Measure DoApp's memory-stall fraction — decides between items 37, 39 and 5/31. Where that 34-55 % GOES was then measured on hardware in [50](#item-50)
- <a id="item-41"></a>**[41](status/item-41.md)** — ~~neither 8-core DRAM build closes timing, MSHRs or not~~ — CLOSED 2026-12-20: `wukongDdr3Smp 8` meets at 100 MHz on two placements (+0.011 / +0.220 ns, was -0.501) after three cycle-neutral cuts (snoop event, TOS decodes, HANDLE_READ null check registered), SmpGcTest x2 on all 8 cores and DoAll 68/68 x2 on the Wukong; DDR2 4-core met 2026-12-13; 8-core DDR2 does not fit the EP4CE115, a capacity limit recorded under [53](#item-53). Guard: `SnoopRegisterTest`, `AoutDecodeRegisterTest`, `CardSnoopRegisterTest`
- <a id="item-43"></a>~~**[43](status/item-43.md)**~~ — Colorlight i5 SDRAM "regression" — FALSE ALARM, my own documented trap
- <a id="item-46"></a>~~**[46](status/item-46.md)**~~ — ~~`formal-verification` fails intermittently~~ — **ALREADY FIXED** 2026-08-15 (`6bce639b`, formal timeout 300→900 s)
- <a id="item-47"></a>~~**[47](status/item-47.md)**~~ — ~~A push cancelled the nightly scheduled CI run~~ — **FIXED** (concurrency group)
- <a id="item-48"></a>~~**[48](status/item-48.md)**~~ — ~~No runtime reset: the FPGA had to be reprogrammed before every download~~ — **DONE** (UART escape + button)
- <a id="item-49"></a>~~**[49](status/item-49.md)**~~ — ~~The UART divided the clock by an integer, so the baud was only right on lucky clocks~~ — **FIXED** (`UartBaudTick`)
- <a id="item-50"></a>~~**[50](status/item-50.md)**~~ — Memory-stall profile on real memory, on hardware — DONE. Four boards, plus the dual-system run: the L2 as built is worth 3-5 %
- <a id="item-51"></a>~~**[51](status/item-51.md)**~~ — Method cache — **CLOSED 2026-08-23. DEFAULT 8 KB/64 blocks, +35 % Kfl / +27.7 % UdpIp on four boards** (DDR2, SDR, DDR3; Quartus/Vivado/nextpnr). Fragmentation, not capacity. Both design options it left open were measured away; the remainder became [54](#item-54) and [55](#item-55)
- <a id="item-52"></a>**[52](status/item-52.md)** — ~~The Java tools duplicate the hardware config by hand — three stale copies found while documenting item 51~~ — CLOSED 2026-12-19: JOPConfig's cache copies and JOPizer's method limit deleted (dead), JOPModel returns the linker's generated limit, JopSim's method cache defaults to the preset's generated geometry, Jopa's widths and scratch area and JopSim's harness memory are checked; Jopa refuses a 33rd variable or constant by name. Microcode identical, six differentials pass. Guard: `JavaToolConstantsTest`, `check-microcode-toolchain.sh`
- <a id="item-53"></a>**[53](status/item-53.md)** — ~~the 8 KB method cache default broke 4-core Wukong SMP fit~~ — CLOSED 2026-12-13: at HEAD the 4-core defaults are bound by the compute units (the DCU ~5,300 LUTs/core), not the method cache -- `wukongSmp`'s own 15/6 + double:java is the way, 4 cores its ceiling; the measured rule is the method cache at 14/5 from 8 cores on the Wukong, which takes `wukongDdr3Smp 8` from -0.112 to +0.042 ns; SmpGcTest `SMPGC OK` x2 on the board at 8 cores. Guard: `SmpMethodCacheTest`
- <a id="item-57"></a>~~**[57](status/item-57.md)**~~ — The XDC/QSF generators exist and nothing uses them — DONE 2026-08-31; every board reads generated constraints, and the tracked files are now ConstraintDriftTest's oracles
- <a id="item-58"></a>~~**[58](status/item-58.md)**~~ — `source` inside an XDC was silently ignored by Vivado — **CLOSED 2026-10-12**: the GMII constraints are generated and the shared files deleted
- <a id="item-12"></a>**[12](status/item-12.md)** — ~~`LongComputeUnitConfig` has no enable flag for its base 64-bit ALU~~ — CLOSED 2026-12-09: `withAdd` (ladd/lsub/lneg) and `withLcmp` (lcmp), set from `needsLongAdd`/`needsLongCmp`; the LCMP compare is no longer built where lcmp is microcode (63 of 74 configs). Gating the adder found item 17's cause: `lneg_sw` falls into `ladd_hw`'s `sthw CU_LADD`, so the adder stays on every preset. Guard: `LongAluFlagTest`, `MicrocodeCuReachabilityTest`
- <a id="item-13"></a>**[13](status/item-13.md)** — ~~`java/apps/Small` `make clean` deletes `HelloWorld.jop`~~ — CLOSED 2026-12-09: each Small app builds in `work/$(APP_NAME)`; `clean` removes only that, its `.jop` and JOPizer's side files, and `clean-all` (used by `java/Makefile clean`) removes the directory. Guard: `.github/scripts/check-app-clean.sh` (`make check-build`)
- <a id="item-17"></a>**[17](status/item-17.md)** — ~~`needs*Compute` predicates understate compute-unit reachability~~ — CLOSED 2026-12-10: the path was `lneg_sw` falling into `ladd_hw`; it now falls into `ladd_sw`, and the long adder follows ladd/lsub/lneg = hw alone -- 34 of 44 preset systems drop it (~375 LUT + 198 FF per core). Guard: `MicrocodeCuReachabilityTest` (every `_sw` handler against the CUs the build has), `JopJvmTestsBramSim` 68/68 with no long adder
- <a id="item-45"></a>**[45](status/item-45.md)** — ~~ONE unidentified register is read before it is written; the other ~401 look benign~~ — CLOSED 2026-12-08: no register, and Verilator does not discard Mem init. `BytecodeFetchStageTest` never drove `gcStop` (added by item 165; with X-state randomised it started high on about half the seeds and dispatched `sys_gcstop`), and its JBC write port took a random write at time zero (SpinalSim's `--x-initial-edge` clocks the undriven port once before the test sets any input). The test now drives every input it finds in `io` and loads the RAM it reads through the write port; no RTL change. Guard: `BytecodeFetchStageTest` "JumpTable integration from any power-up state (item 45)"
- <a id="item-59"></a>**[59](status/item-59.md)** — ~~the Colorlight i5 SDRAM build does not meet timing~~ — WITHDRAWN, it passes. I read the wrong line
- <a id="item-60"></a>~~**[60](status/item-60.md)**~~ — Everything generated belongs under `build/<config>/` — DONE 2026-09-04: boards finished 2026-08-31, but the legacy path stayed the DEFAULT in both trees for four more days; both branches now deleted and guarded
- <a id="item-61"></a>~~**[61](status/item-61.md)**~~ — FIXED 2026-08-24 — no app in `apps/Small` built from clean; the runtime is now bulk-compiled and the app named
- <a id="item-62"></a>**[62](status/item-62.md)** — ~~`JopFloatCuBramSim` reads a microcode variant that does not exist, so it has never run~~ — CLOSED 2026-11-05: retired; the float CU runs DoAll on the standard microcode, `JopConfigJvmTestsSim ep4cgx150HwFloat` 68/68
- <a id="item-63"></a>**[63](status/item-63.md)** — ~~one Wukong SDR startup crash in six runs, not reproduced~~ — CLOSED 2026-12-19: explained by item 169 -- the transcript is its stray-byte serial-boot fault to the character (`32` printed `#"`, each byte ANDed with 0xEF), fixed 2026-10-28; on the Wukong the fixed loader boots through 10 and 20 stray bytes into DoAll 68/68. Guard: `SerialBootStackTest`
- <a id="item-64"></a>**[64](status/item-64.md)** — ~~`GcStressTest`'s free memory declines ~0.40 B/round~~ — CLOSED 2026-12-12: NOT a leak. `freeMemory()` is the old generation's gap; each minor GC promotes what is live at that instant (exactly one `int[32]`, 128 B, measured in JopSim, on the RTL and on the XC7A100T), and a full GC gives all of it back. Guard: CI "GC tenure drift is recovered, no leak (JopSim)" (`GcTenureDrift`)
- <a id="item-66"></a>~~**[66](status/item-66.md)**~~ — The EP4CGX150's Ethernet/VGA/SD was lost in migration `8641942` — **preset written back 2026-08-25, pin-identical to the historical project, 15,270 LE, all clocks MET.** Found a dead `"eth"` vs `"ethernet"` predicate that had silently dropped every `set_clock_groups`
- <a id="item-65"></a>**[65](status/item-65.md)** — ~~Both SD exercisers fail on hardware~~ — CLOSED 2026-11-01: SdNative wrote inside NWR, SdSpi moved MOSI with SCLK, the SPI exerciser sent no idle byte before a command and gave up early; both pass on a cold card
- <a id="item-67"></a>**[67](status/item-67.md)** — ~~`ep4cgx150DbFull` runs with `useStackCache = false`; the original had it true~~ — CLOSED 2026-12-19: measured, and it stays off. An SDR preset may now ask for the stack cache (the board's setting was the only switch, so the preset's flag was ignored) and gets its spill region with it. Turned on, `ep4cgx150DbFull` ran DoAll 68/68 x2, DeepAll 4/4 x2, and the TCP/IP stack (ping, UDP/TCP echo, 50 KB TCP echo identical) on the board, but cost +3,297 LE and the 80 MHz margin: seeds 1-5 +0.051/+0.093/−0.033/−0.049/+0.122 ns, against +0.450 at seed 1 without it. Guard: `JopConfigTest` (a preset that asks gets the cache and the region; the EP4CGX150 presets do not ask)
- <a id="item-68"></a>**[68](status/item-68.md)** — ~~EP4CGX150 Ethernet: link comes up at 1 Gbps but NO packets move~~ — **FIXED** 2026-10-12: two causes. `BmbMemoryController` re-latched every I/O read after its strobe, so the MAC's pop-on-read RX register reached the CPU one word late (every board; Wukong A/B). And on the EP4CGX150 the generated SDC named `e_rxc` in a clock group but never created it: the receive domain went untimed and its placement failed hold by -1.763 ns. ping, UDP, TCP, DHCP and DNS on both GMII boards
- <a id="item-69"></a>~~**[69](status/item-69.md)**~~ — `DoAll` died at `FloatTest` on `wukongFull`. NOT because `"*" -> "hw"` forced hardware for `frem` (it could not — `frem` was absent from the registry): the wildcard drove `SUPPORT_FLOAT` false, which dropped the SoftFloat library `frem` runs in. FIXED 2026-08-31
- <a id="item-70"></a>**[70](status/item-70.md)** — ~~UART baud is stated in THREE places that disagree — preset override, a 2 Mbaud default, and 12 Makefile constants~~ — CLOSED 2026-12-08: every flow reads the rate from its build's summary (`fpga/scripts/summary_baud`, items 125/126); `colorlight-i5`, the last board with its own `BAUD := 1000000` and download target, now takes download/monitor/reset from `console.mk`. Guard: `check-console-baud.sh` (no board keeps its own console; the exception list is empty)
- <a id="item-71"></a>**[71](status/item-71.md)** — All three EP4CGX150 **BRAM** presets missed timing at 80 MHz; the BRAM read-data path will not close there — FIXED by reclocking, `hw_verify` now refuses violated bitstreams
- <a id="item-72"></a>**[72](status/item-72.md)** — `JopTopVerilog` gave every FPGA build the SERIAL microcode regardless of the config's boot mode — FIXED
- <a id="item-74"></a>~~**[74](status/item-74.md)**~~ — item 69's scope was too narrow: `"float" -> "hw"` hits the `frem` trap too, not just `"*" -> "hw"` — and `frem` is absent from the bytecode table
- <a id="item-80"></a>~~**[80](status/item-80.md)**~~ — `PerfCounterVerifySim` fails on an unassigned ICU register — pre-existing, confirmed by bisect
- <a id="item-73"></a>**[73](status/item-73.md)** — ~~`ep4cgx150DbVgaDma` misses by −1.011 ns on SDRAM command-FIFO arbitration between the core and the VGA DMA~~ — CLOSED 2026-12-09: `BmbSdramCtrl32` registers its BMB command on every Altera SDR build; VgaDma meets on 5 of 5 seeds (+0.170..+0.545 ns, against −0.950..+0.035), `ep4cgx150Serial` no worse; one cycle per transaction (Kfl −3.1 %). CYC5000 DoAll 68/68 on the board with it. Guard: `SdramCommandRegisterTest`
- <a id="item-75"></a>**[75](status/item-75.md)** — ~~`ep4cgx150HwMath` generates byte-identical RTL to `ep4cgx150Serial` — a preset that expresses nothing, with a test that passes trivially~~ — CLOSED 2026-12-08: fixed 2026-08-26 (619b844d) and never closed: the preset takes the whole integer group in hardware (`int -> hw`, so `imul` too) and its Verilog differs from Serial's by the multiplier; `JopConfigTest` asserts what it ADDS. Guard: `JopConfigTest` "ep4cgx150HwMath differs from its base"
- <a id="item-94"></a>**[94](status/item-94.md)** — Nothing generates into the source tree any more (CLOSED)
- <a id="item-95"></a>~~**[95](status/item-95.md)**~~ — The README advertises 13 simulation commands; CI watched a different set, and the gap is where four broken sims were hiding — **CLOSED: CI executes the README itself**
- <a id="item-96"></a>~~**[96](status/item-96.md)**~~ — `JopCoreWithSdramSim` stalls — WITHDRAWN 2026-08-30, never a bug: the cycle budget was 19x short, and the three-PC steady state was a slow boot seen through a narrow window
- <a id="item-97"></a>~~**[97](status/item-97.md)**~~ — `JopSmpBramSim` runs 100 M cycles, both cores boot, then fails its own `GC test start` check
- <a id="item-98"></a>~~**[98](status/item-98.md)**~~ — `JopInterruptSim` fires 2 of 5 interrupts — deterministic, reproduced twice
- <a id="item-99"></a>~~**[99](status/item-99.md)**~~ — `JopDebugProtocolSim` NPEs during **elaboration** — `JopCluster.gcRootRamAddr()` is null
- <a id="item-100"></a>~~**[100](status/item-100.md)**~~ — The EP4CGX150's intermittent level-shifted Pico cable — **CLOSED 2026-10-15**: a Pico cable on the pico-usb-debug-jtag carrier reads 30/30 single-try and configures 10/10; the old cable-or-plug confound died with that Pico
- <a id="item-101"></a>**[101](status/item-101.md)** — ~~every hardware record before 2026-08-26 was taken when the declared clock could differ from the silicon~~ — LARGELY RESOLVED 2026-08-31
- <a id="item-102"></a>**[102](status/item-102.md)** — ~~the bitstream depends on a `.jop` it does not contain~~ — CLOSED 2026-12-08: the generator records the image it embeds (`rtl/embedded-image.mk`, from one `embedsImage` predicate that also gates the BRAM preload); `fpga/app.mk` builds the .jop before the RTL for every preset but makes it an input only when recorded, through a copy keyed on content because `java all` relinks every app on every call. Before, EVERY build of every preset regenerated and refitted, and ep4cgx150BramGc's stamp named the wrong app. Guard: `check-bitstream-prereqs.sh` (in `make check-build`), `EmbeddedImageTest`
- <a id="item-103"></a>**[103](status/item-103.md)** — ~~the A-E115FB's JTAG bank is not 3.3 V~~ — CORRECTED 2026-10-13: VTREF is 3.3 V, the JTAG pins run at 2.5 V, and a bare Pico is fine either way
- <a id="item-108"></a>~~**[108](status/item-108.md)**~~ — README's 16-core claim rested on figures README itself withdrew — **CLOSED 2026-10-13**: the README and the board doc state the validated 12 and that 16 does not fit
- <a id="item-104"></a>**[104](status/item-104.md)** — ~~the generators restate board facts as literals~~ — CLOSED 2026-12-08: the board clock's port is `BoardDesign.clockPort` (from `Manufacturer.explicitClockPort`) and its constraint `TimingConstraints.boardClock`, which the XDC now writes; I/O standards are `hw.IoStandard` on the board, resolved per port by one lookup (`PinResolver.ioStandard`) for QSF, XDC and LPF, and Quartus's device-wide standard is the FPGA board's; the PLL clocks were already the design's PLL's (item 173). Generated constraints and RTL byte-identical for 27 presets. Guard: `ConstraintFactsTest`
- <a id="item-105"></a>**[105](status/item-105.md)** — ~~assembly navigation assumes the first board is the FPGA~~ — CLOSED 2026-12-08: the `boards.head` reads had gone with a87ea06e (2026-10-10), untested; `uart=` now requires the part's TXD/RXD to resolve through the assembly, takes `<system>:<part>`, and refuses two systems on the same balls (`wukongDualIndependent uart=J11_UART` put both on A5/A4). Guards: `AssemblyOrderTest`, `UartPartOverrideTest`
- <a id="item-106"></a>**[106](status/item-106.md)** — ~~the device map is keyed by raw strings in three places~~ — CLOSED 2026-12-08: every lookup goes by TYPE — `DeviceTypes.nameOf`, `devicePinOf`/`hasDeviceOf` on JopCore and JopCluster, `uartOnly` and `replaceDevice` in JopConfig; there were 23 sites, not 3, and the UART pin wiring in JopCore, JopCoreWithSdram, JopCluster and JopTop was among them (a UART named otherwise left its RX pin undriven). Guard: `DeviceNameTest`
- <a id="item-107"></a>**[107](status/item-107.md)** — ~~`alchitry-au`'s bitstream has no prerequisite on its project~~ — CLOSED 2026-12-08: `bitstream: project`, `project: $(GEN_STAMP) $(MIG_XCI)`, and the MIG is a file target; alchitry-au-ddr3-test had the same shape and the A-E115FB's .sof did not depend on its DDR2 .qip, both fixed; cyc5000-sdram and max1000 were not racy. Guard: `check-bitstream-prereqs.sh`, part 2 (every board's `all`)
- <a id="item-109"></a>**[109](status/item-109.md)** — ~~`wukongFull` has never been rebuilt since the frem fix~~ — CLOSED 2026-08-31, DoAll 66/66
- <a id="item-110"></a>**[110](status/item-110.md)** — ~~three corpora have never been reviewed~~ — CLOSED 2026-12-03: reviewed by boundary in sixteen rounds; the last seven (B10-B16) filed items 181-192, and B12 found no live defect
- <a id="item-111"></a>~~**[111](status/item-111.md)**~~ — checks that cannot fail, and checks that never ran — **CLOSED 2026-09-04**
- <a id="item-112"></a>**[112](status/item-112.md)** — ~~`ConstraintDriftTest` covers 2 presets of 46 — the strongest check in the tree, at 4 % coverage~~ — CLOSED 2026-12-08: 54 of 57 presets are diffed (pins, I/O standards, clocks) against tracked files, board references and restored hand-written projects, with board-name mappings a test holds to their oracles; all 55 presets that generate constraints are snapshotted. Guard: `ConstraintDriftTest`, `ConstraintSnapshotTest` (`jop.config`)
- <a id="item-113"></a>**[113](status/item-113.md)** — ~~`cold-check` covers 3 boards of 12, and the primary board is not one of them~~ — CLOSED 2026-12-09: 12 flows (EP4CGX150, Wukong DDR3 and SDR, A-E115FB DDR2, i5, i9+, CYC5000, MAX1000, Au, three exercisers), each cold-built on one of 3 clones up to stubbed vendor tools that check every file the real tool would read; its first run found the Wukong SDRAM exerciser could not build cold. Guard: `make cold-check` (`.github/scripts/cold-check.sh`)
- <a id="item-114"></a>**[114](status/item-114.md)** — ~~hardware evidence is discarded after every run~~ — WITHDRAWN 2026-08-31, it never was
- <a id="item-115"></a>**[115](status/item-115.md)** — ~~every simulation reports `Elaboration failed (2 errors)` and then succeeds; pre-existing, deterministic, unexplained~~ — CLOSED 2026-12-09: SpinalHDL's first pass refused registers nothing assigns in that configuration (`IntegerComputeUnit.resultReg` without hardware multiply or divide; LruCacheCore's four registers without fill), which the traced restart only warns about; tagged `allowUnsetRegToAvoidLatch`. ep4cgx150Serial Verilog byte-identical; DoAll 68/68 at 44,477,651 cycles with no banner; `JopSmpDdr3Sim`, which did not elaborate at all, fixed. Guard: `FirstPassElaborationTest` (`jop.sim`)
- <a id="item-116"></a>**[116](status/item-116.md)** — ~~`current-status.md` is 491 KB and cannot be read~~ — DONE 2026-08-31
- <a id="item-118"></a>~~**[118](status/item-118.md)**~~ — a CANCELLED nightly is silent; a failed one is not — **CLOSED 2026-09-04**
- <a id="item-117"></a>**[117](status/item-117.md)** — ~~nothing prevents a preset that no flow selects~~ — CLOSED 2026-12-09: every name `resolveBase` accepts must be named by a flow or listed in `docs/measurement-presets.md`; the audit found 23 unlisted, not 7, now a "Presets driven by hand" table. Guard: `PresetSelectionTest`
- <a id="item-119"></a>**[119](status/item-119.md)** — ~~the object handle layout has no single definition and no coverage~~ — CLOSED 2026-12-08: `jop.memory.HandleLayout` is the one definition; the RTL uses it, `ConstGenerator` writes it into Const.java as `HANDLE_*` (GC, System, JVMHelp and JopSim read those), the microcode includes `asm/src/handle.inc`, which `HandleLayoutTest` holds to it; System.java's disconnected copy is gone and `OFF_MEM` has word 7 instead of sharing the grey link's; word 0 is a `require`, not a parameter. HandleLayoutTest 7/7 red then green; microcode and Verilog identical, DoAll 68/68 at the same cycle count
- <a id="item-120"></a>**[120](status/item-120.md)** — ~~`Const.java`'s dependencies omit every file that decides an I/O address~~ — FIXED 2026-08-31
- <a id="item-121"></a>**[121](status/item-121.md)** — ~~absent devices collapse to one address, and the HAS_* flags guarding them are never read~~ — CLOSED 2026-12-08: an absent device is at `IO_ABSENT` (0x80-0x8F), a block the allocator never hands out, where it shared 0x80 with whatever a full I/O space put there; Const.java finds each device by TYPE, not name (a VGA DMA named "vga" had no address); per-type `HAS_*` flags gate every driver (`getInstance()` null, `EthDriver.init()` false); JopSim's dead `IO_STATUS2`/`IO_UART2`/`IO_USB` aliases gone. Guard: `IoAllocationTest`
- <a id="item-122"></a>**[122](status/item-122.md)** — ~~`JopCore` and `ConstGenerator` run the I/O allocator over different device sets~~ — CLOSED 2026-12-08: one allocation per build (`JopConfig.ioAddressMap`), handed to every core as `JopCoreConfig.ioBases` and written into Const.java; the order is size then name, not hash order; a two-system build with different devices was placing them differently. Only `xc7a100tDbFull` moves (SD Native and VGA text swap 0xB0/0xC0). Guard: `IoAllocationTest`
- <a id="item-123"></a>**[123](status/item-123.md)** — ~~the `frem` hole is wider than `frem`~~ — FIXED 2026-08-31; `l2f` and `f2l` registered
- <a id="item-127"></a>~~**[127](status/item-127.md)**~~ — the boundary review — **COMPLETE 2026-09-02: nine boundaries, nine with findings**
- <a id="item-128"></a>~~**[128](status/item-128.md)**~~ — an array-cache hit skipped the bounds check, so out-of-range READS returned adjacent memory — **FIXED 2026-09-01**
- <a id="item-129"></a>~~**[129](status/item-129.md)**~~ — `arraylength` had no null check — FIXED 2026-09-05, one condition in `BmbMemoryController`; DoAll 68/68 on all three boards, costs ~5.6 MHz on the i5 (still PASS at 40)
- <a id="item-124"></a>**[124](status/item-124.md)** — ~~on Altera the microcode comes from the `.mif`, and one call site decides which variant~~ — CLOSED 2026-12-08: settled by quartus_map 25.1 — Quartus resolves an `LPM_FILE` literal against the project and each SEARCH_PATH directory as a relative path, never by basename, so a wrong literal never became the serial `.mif`, but the repo-root SEARCH_PATH made a nested checkout load its parent's `.mif` with exit 0; the path is now the boot mode's for every LPM core and every `generate` caller (no default, `MifPathOverride` gone), checked against the real project directory and printed in the summary; generated projects carry no SEARCH_PATH; board-flow Verilog byte-identical. Guard: `MicrocodeVariantTest`
- <a id="item-125"></a>**[125](status/item-125.md)** — ~~`run_bench` hardcodes the baud per board and can address the wrong board~~ — CLOSED 2026-12-08: `run_bench` takes a preset; the unit, bitstream, probe and console come from the build (`HwVerifyDescriptorMain`, as `hw_verify`), the rate from its summary through `summary_baud` (as `console.mk`), the port from `usb_serial_map --by-id`; no port path, VID:PID or rate of its own; `--dry-run`, `--system`; `hw_verify`'s descriptor keeps per-system keys. Guard: `check-run-bench.sh` (13 checks, in `make check-build`)
- <a id="item-126"></a>**[126](status/item-126.md)** — ~~the baud derivation is never exercised by its own guard~~ — CLOSED 2026-12-08: one reader, `fpga/scripts/summary_baud` (`console.mk` and `run_bench`), takes the first word after the label, selects `[SYSTEM]` instead of the first system, and refuses a non-number; `download.py`/`monitor.py` have no default rate or port. Guards: `ConsoleBaudDerivationTest` (every preset's real summary through make's BAUD = the config's rate, per system) and `check-console-baud.sh` (every board's flow against real generated summaries)
- <a id="item-130"></a>**[130](status/item-130.md)** — ~~`JopTop` silently overrides four `memConfig` fields the preset declares~~ — CLOSED 2026-12-03: the overrides live in `JopConfig.builtCoreConfig`, which the RTL, `ConstGenerator` and the harnesses all read; `ep4cgx150DbFull` no longer declares the burst length and spill region it was never built with (RTL identical); the build summary reports the stack cache as built, on the 22 builds it omitted; `PresetIsBuiltTest` guards both
- <a id="item-131"></a>~~**[131](status/item-131.md)**~~ — the card-table clear-all dropped every concurrent mark — **FIXED and hardware-validated 2026-09-02**
- <a id="item-132"></a>~~**[132](status/item-132.md)**~~ — the card-table read port is stolen by any write, and the invariant that makes that safe is deliberately broken elsewhere — **RTL half FIXED 2026-09-11; the STW half is [item 158](#item-158)**
- <a id="item-133"></a>**[133](status/item-133.md)** — ~~stack cache: stack walkers served from the spill region~~ — CLOSED 2026-10-02, every arm hardware-validated
- <a id="item-136"></a>~~**[136](status/item-136.md)**~~ — a String LITERAL had no valid `OFF_TYPE`, so `instanceof String`, `(String)` and `String[]` stores all failed — **FIXED 2026-09-03**
- <a id="item-137"></a>~~**[137](status/item-137.md)**~~ — the `<clinit>` interpreter — FIXED 2026-09-04 (`a6d428b`), scaffolding removed 2026-09-05: 107 dead lines and 7,784 bytes out of every image
- <a id="item-138"></a>**[138](status/item-138.md)** — ~~the class-struct layout is restated in four languages and one field has no name at all~~ — CLOSED 2026-12-08: `jop.memory.ClassLayout` is the one definition of the image header, the class header and the special-pointer block; `ConstGenerator` writes it into Const.java (header word 1 is `CLASS_STATICS`), the runtime and JopSim read the names, JOPizer fills the class header and the special block by name and its six dead constants are gone, the microcode includes `asm/src/class.inc`; `RAM_CP` is checked against `jvm.asm`'s declaration order. ClassLayoutTest 7/7; microcode identical, DoAll 68/68. Found on the way: JOPizer packs string literals as handles, a copy of the handle layout item 119 missed, now checked at link time
- <a id="item-139"></a>~~**[139](status/item-139.md)**~~ — `JopCoreWithCacheTestHarness` built no card table, so `JopCardMarkSim` could not elaborate — **FIXED 2026-10-13**: one shared helper wires it in both harnesses, `CARD OK`, and CI runs it
- <a id="item-140"></a>~~**[140](status/item-140.md)**~~ — `make -C java/apps/<X>` did not rebuild JOPizer, so a LINKER change silently did not take effect — **FIXED 2026-09-04**
- <a id="item-141"></a>~~**[141](status/item-141.md)**~~ — the GC write barrier pushed references BELOW `mem_start` onto the grey list — **FIXED 2026-09-03**
- <a id="item-144"></a>~~**[144](status/item-144.md)**~~ — The Java tools were config-dependent because javac inlines `Const` — DONE 2026-09-05: JOPizer reads its four values at runtime and is now built once into `build/java/tools`; JopSim stays per-config on purpose
- <a id="item-142"></a>**[142](status/item-142.md)** — ~~the linked image's `<clinit>` ORDER is decided by hash iteration order~~ — CLOSED 2026-12-09: `OldClinitOrder.findOrder()` takes the ready class whose name sorts first (dependencies first, then by name), so the table depends only on the classes and their dependencies; a superclass `<clinit>` is now a dependency of its subclass (JLS 12.4.2); `-Djop.clinit.tiebreak=reverse` gives the opposite tie-break to probe the analysis. Every image's table reordered and no dependency set changed; DoAll 68/68 in JopSim under both tie-breaks and on the RTL at an unchanged 44,477,651 cycles. Guard: `.github/scripts/check-clinit-order.sh` (CI, baseline DoAll entry)
- <a id="item-143"></a>**[143](status/item-143.md)** — ~~`setsid` + process-group kill leaks the serial-holding child, which later looks like dead hardware~~ — CLOSED 2026-12-09: the leak needs job control (setsid forks, `$!` exits, `kill -TERM -$!` gets ESRCH); `fpga/scripts/run_session.py` runs a console command in its own session and stops all of it, and `hw_verify` uses it. Guard: `check-console-session.sh`
- <a id="item-146"></a>**[146](status/item-146.md)** — ~~64 simulations built a Verilator model without the X-state defence, and one of them flaked CI~~ — **FIXED**
- <a id="item-147"></a>**[147](status/item-147.md)** — ~~The nightly GC sim ends when the heap exhausts, so making the program SMALLER made it slower until it blew CI's 90-minute wall~~ — **FIXED**
- <a id="item-148"></a>**[148](status/item-148.md)** — ~~The A-E115FB's Pico blaster failed and the board is powered off, so DDR2 has no hardware coverage~~ — **BACK** 2026-10-12 on the Terasic: DoAll 68/68 and Ethernet at 1 Gb/s.
- <a id="item-149"></a>**[149](status/item-149.md)** — ~~Nine Vivado targets read TRACKED constraints, including the DB V5 flagship; item 57 claimed the opposite~~ — CLOSED 2026-12-09: every JOP Vivado flow reads only its generated XDC (Wukong DDR3/SMP/SDR/SDR-SMP, i9+, Alchitry Au), with timing identical or better in 8 before/after builds; the 11 tracked reads left are declared per board:target (9 by design, 2 gap: `wukong_dual.xdc`, and the Au flash flow blocked by item 82). Guard: `check-generated-deps.sh` (constraint section)
- <a id="item-150"></a>**[150](status/item-150.md)** — ~~Four test apps and `JopIhluGcBramSim` are executed by nothing, and items 2, 23, 24 and 26 cite them as evidence~~ — CLOSED 2026-12-09: `JopIhluGcBramSim` already ran in CI (item 197); `ArrayCastTest` runs as a JopSim/RTL differential in CI wanting `ARRAYCAST OK 36 checks`; `MultiDimTest` and `GcObjSizeTest` run in JopSim through `jopsim-gc` (README step 3d) wanting `MULTIDIM OK 10 checks` and `OBJSIZE OK 5 rows` (32 MB), too long for the RTL in CI; each verdict carries its count. Guard: CI "JopSim against the RTL (array casts)", `make -C java jopsim-gc`
- <a id="item-151"></a>**[151](status/item-151.md)** — ~~`XdcGenerator` produces WRONG constraints for the DB V5: console TX/RX crossed and `resetn` missing~~ — **FIXED**
- <a id="item-153"></a>**[153](status/item-153.md)** — ~~The Alchitry Au V2's tracked XDC contains no `create_clock`, so its top-level `clk` may be entirely unconstrained~~ — CLOSED 2026-12-09: auSerial's flow reads the generated XDC; `no_clock` 197 → 0 and unconstrained endpoints 491 → 0. The board still misses timing inside the core (−0.145 ns, −0.258 at HEAD), filed as item 203. Guard: `check-generated-deps.sh`, `BoardClockDomainTest`
- <a id="item-154"></a>**[154](status/item-154.md)** — ~~JopSim cannot run any image~~ — CLOSED 2026-11-11: it answers `IO_MEM_SIZE` and counts microseconds from its own start, and CI runs HelloWorld in it (`make -C java jopsim-hello`, README step 3b)
- <a id="item-155"></a>**[155](status/item-155.md)** — ~~Item 116's split decayed — past 11,000 lines by 2026-10-13 — and nothing guards section size~~ — CLOSED 2026-12-19: the file was 17,920 lines, 15,799 of them 183 closed and record items' detail; each moved to `docs/status/item-N.md` with its anchor on its §2 line (every `#item-N` link still lands), every line checked present after; the file is about 1,900 lines. Guard: `check-status-index.sh` -- only open items have a section here, none of 100 lines or more
- <a id="item-156"></a>**[156](status/item-156.md)** — ~~two attached boards could not be programmed, and nothing noticed~~ — FIXED 2026-09-11
- <a id="item-157"></a>**[157](status/item-157.md)** — ~~The stop-the-world leak detector is never incremented~~ — FIXED 2026-09-14: `IO_GC_MUTATOR` counts it in hardware
- <a id="item-158"></a>**[158](status/item-158.md)** — ~~Stop-the-world has no acknowledgement~~ — FIXED 2026-09-14: `IO_GC_HALTED` + a grant rule; haltLeak 5213 → 0
- <a id="item-159"></a>**[159](status/item-159.md)** — ~~No asynchronous clock groups in the generated SDR XDC; a 2:1 clock ratio was hiding it~~ — CLOSED 2026-12-09: `XdcGenerator` declares the board clock's domain asynchronous for every Xilinx design (one group, naming only `sys_clk`); the hand-written `wukong_sdr_cdc.xdc`/`sdr_cdc.xdc` are deleted; DB V5's 31 `clk_pll_i → sys_clk` crossings are no longer timed as synchronous. Guard: `BoardClockDomainTest`
- <a id="item-160"></a>**[160](status/item-160.md)** — ~~RT threads could not be constructed, and the scheduler had never run~~ — CLOSED 2026-10-02, ThreadAll 3/3 on hardware
- <a id="item-161"></a>**[161](status/item-161.md)** — ~~a core parked in `cpux_loop` occasionally leaves it early when a GC halt lands~~ — CLOSED 2026-10-07: a read command held through the flush stall, confirmed on hardware
- <a id="item-162"></a>**[162](status/item-162.md)** — ~~the stack cache's spill-region detection is the Wukong DDR3's critical path~~ — CLOSED 2026-10-03, the Wukong SDR closes timing at 100 MHz
- <a id="item-163"></a>**[163](status/item-163.md)** — ~~OPTIONAL: restructure the stack cache's same-cycle rotation decisions for timing margin~~ — CLOSED 2026-12-12: all three steps, with the microcode ROM frozen by its enable; three Artix-7 presets go from −0.147..+0.008 ns worst to +0.189..+0.516 over 15 placer runs, and no worst path is in the stack cache; ~480 LUTs per core, one stall cycle more per DMA rotation. Guard: `JopJvmTestsStackCacheBramSim` (CI) fails on the first cycle the new shadow registers disagree with the bank descriptors; the margin itself has none (CI has no Vivado)
- <a id="item-164"></a>**[164](status/item-164.md)** — ~~the single-core Wukong SDR does not run at 80 MHz, although every timing constraint is met~~ — CLOSED 2026-10-10: the clock IP gave the SDRAM a different frequency from the logic
- <a id="item-165"></a>**[165](status/item-165.md)** — ~~a GC halt stops a core only at its next memory access, so a collection can run while another core executes, and without a stack cache corrupt that core's locals~~ — CLOSED 2026-11-12: a halted core stops at its next bytecode boundary (`sys_gcstop`) and is acknowledged only once stopped; on the EP4CGX150 at 8 cores the unfixed control computed 51 wrong sums, the fixed build none in 3 runs, and `SmpGcTest` passed 3 of 3
- <a id="item-166"></a>**[166](status/item-166.md)** — ~~EP4CGX150 Ethernet at 1 Gb/s loses frames~~ -- **WORKED AROUND** 2026-10-12: extra RX_CLK edges when six or more RXD lines rise together (a hardware limit; no PLL can take the pin), so both EP4CGX150 presets run MII at 100 Mb/s, verified clean on the DB_FPGA V4 and V5
- <a id="item-167"></a>**[167](status/item-167.md)** — ~~REGRESSION: the A-E115FB's minor-GC copy phase is 13.5 % slower than in August~~ — CLOSED 2026-12-13: a control build of August's commit reproduced 11.300 ms exactly; two-thirds of the rise was the per-handle list-walk cycle guard added since, now one down-counter (copy 13.066 -> 12.545 ms, worst pause 14.747 ms); the rest is attributed to the MSHR `LruCacheCore` restructure, not bisected. Guard: CI's `GcTenureDrift` and the JopSim/RTL differentials cover the walks; **no guard on the pause time itself** (no board in CI)
- <a id="item-168"></a>**[168](status/item-168.md)** — ~~`xc7a100tDbEth` misses timing on a core path~~ — CLOSED 2026-12-12 by item 163: make flow +0.780 ns, five placer runs +0.516..+0.780; DoAll 68/68 x3 on the board, timing MET. Guard: none in CI (it has no Vivado); `hw_verify` refuses a violating bitstream
- <a id="item-169"></a>**[169](status/item-169.md)** — ~~stray bytes in the serial-boot handshake shift the microcode stack, and the checksum leak then overwrites the constant table~~ — CLOSED 2026-10-28: the loader's stack is balanced, test-first (`SerialBootStackTest`); the i5 boots cleanly through 10 and 20 stray bytes
- <a id="item-170"></a>**[170](status/item-170.md)** — ~~the XC7A100T on the DB_FPGA V5 loses received frames at 1 Gb/s~~ — WORKED AROUND 2026-12-12: each loss is the PHY dropping its link when many RXD lines switch at once (MDIO); by the owner's decision this board's Ethernet is MII at 100 Mb/s, as the EP4CGX150's -- `xc7a100tDbFull` moved, DoAll 68/68 x2, NetTest and a 50 KB TCP echo clean; `xc7a100tDbEth` keeps GMII to reproduce. The MAC now bounds every received frame. Guard: `JopConfigTest` (Ethernet on the QMTECH core modules is MII except the named reproducers), `MacRxGlitchTest`
- <a id="item-171"></a>**[171](status/item-171.md)** — ~~NetTest's TCP echo never serves again after a connection that does not close cleanly~~ — CLOSED 2026-10-31: every pool slot serves a client, aborted connections are released, silent ones dropped after 30 s; `net_echo_check.py`
- <a id="item-172"></a>**[172](status/item-172.md)** — ~~Parts.scala named every Artix-7 at speed grade -1, and three Vivado boards build -2~~ — CLOSED 2026-10-28: a part lists its grades with the slowest as default, each board sets its own; `FpgaPartTest`
- <a id="item-173"></a>**[173](status/item-173.md)** — ~~generic JOP, hardware support and one lab's setup are not separated~~ — CLOSED 2026-11-03: the setup is `setup/`, the hardware layer `hardware/` -- an sbt project that does not depend on JOP, so the compiler holds the direction -- and JOP `spinalhdl/`; `check-setup-layer.sh`, `check-generated-deps.sh`
- <a id="item-174"></a>**[174](status/item-174.md)** — ~~every JOP image has the same MAC and IP, so two boards cannot share the LAN~~ — CLOSED 2026-10-31: board instances give each unit on the LAN its own MAC and hostname, and NetTest takes a DHCP lease; `InstanceTest`
- <a id="item-175"></a>**[175](status/item-175.md)** — ~~the i5's Fmax moved with unrelated logic: yosys gives ABC9 no block-RAM clock-to-out~~ — CLOSED 2026-11-02: both i5 board flows read a DP16KD model with one; `colorlightDbI5Sdram` 41.61 -> 48.98 MHz; `check-ecp5-bram-timing.sh`
- <a id="item-176"></a>**[176](status/item-176.md)** — ~~`JopTopBramSim` hangs in `GC.init` under a green CI walk-through, and no `JopConfigBramSim` variant can build~~ — CLOSED 2026-11-05: `builtCoreConfig` built every BRAM system as SDR, so the Wukong BRAM read 8192 of its words; one `builtMemType` answers now, the README sims and their runner need a `PASS:` line, and `runSim` infers its memories; and the image loader refuses a program its memory cannot hold, where it truncated DoAll in silence; `BramBuildTest`, `run-readme-walkthrough.sh`, `SimVerdictTest`, `ImageFitTest`
- <a id="item-177"></a>**[177](status/item-177.md)** — ~~CI's all-compute-units job stopped at a count of 59 written into it, so DoAll's last nine tests never ran with the compute units on~~ — CLOSED 2026-11-05: the sim runs to DoAll's own count, and CI judges every JVM-suite log by it; every DoAll sim judges by its own count (`check-doall-verdict.sh`); `check-doall-log.sh`, `SimVerdictTest`, `check-doall-verdict.sh`
- <a id="item-180"></a>**[180](status/item-180.md)** — ~~fifteen formal properties check nothing: below BMC depth 4 an assertion under `pastValidAfterReset()` is never reached~~ — CLOSED 2026-12-03: all fifteen run at depth 4; each was proved red by breaking the feature it guards (12 RTL mutations for the last eleven); `ShiftFormal` "full shift by 31" was itself wrong and is fixed; `FormalDepthGuardTest` fails any BMC depth below 4
- <a id="item-181"></a>**[181](status/item-181.md)** — ~~major, classic and incremental GC never wait for the halt acknowledgement~~ — CLOSED 2026-12-05: every collector halts through `GC.haltWorld()`; A-E115FB DDR2 2-core A/B 0/10 control vs 11/11 fix (p = 2.8e-6)
- <a id="item-182"></a>**[182](status/item-182.md)** — ~~`System.arraycopy` keeps writing to the old copy if a collection moves the array mid-copy~~ — CLOSED 2026-12-05: the copy runs in 64-element chunks under `GC.mutex`, re-reading the data pointers per chunk; `JopSmpArrayCopySim` red then green; A-E115FB DDR2 2-core A/B 0/10 control vs 10/10 fix (p = 5.4e-6)
- <a id="item-183"></a>**[183](status/item-183.md)** — ~~software `idiv`/`irem` and `lrem` give wrong answers at `MIN_VALUE` with a large divisor~~ — CLOSED 2026-12-06: the remainder is compared unsigned; DoAll's `IntArithmetic`/`LongArithmetic` gained MIN_VALUE cases and `remTest`s, red 66/68 then green 68/68 on Java, microcode and hardware divide
- <a id="item-184"></a>**[184](status/item-184.md)** — ~~hardware float/double: `f2i` wrong from 2^24 to 2^31; mixed-sign add/subtract rounds 1 ulp high~~ — CLOSED 2026-12-06: `f2i` shifts left for exponents 24-30; a mixed-sign add/sub takes the floor (A - B - sticky); random JVM differentials in `FloatComputeUnitTest`/`DoubleComputeUnitTest` red then green, DoAll's `FloatTest`/`DoubleArith` too; Wukong `wukongSdrAllCu` DoAll 3/3 68/68
- <a id="item-185"></a>**[185](status/item-185.md)** — ~~stack overflow is raised once per run, and the stack cache's spill-region fault is lost with it~~ — CLOSED 2026-12-06: `spOvReg` is a level; a stack-cache core keeps 128 words of headroom and recovers on top of the overflowed stack (`except()` no longer moves SP onto main's frames, which made every overflow uncaught); without a stack cache an overflow is reported uncaught and ends the program, by design; `SpOvAll` red then green, in CI; the spill-region fault's recovery split out as 195
- <a id="item-186"></a>**[186](status/item-186.md)** — ~~a caught hardware exception leaves interrupts disabled~~ — CLOSED 2026-12-06: not a defect: the hardware does clear `intEna`, but the throw's `f_athrow` takes and releases the global lock, and that `monitorexit` re-enables interrupts; `JopExcIntSim` shows it (green unchanged; red with the lock removed, NPE/bounds lose the interrupt and divide-by-zero does not) and guards it in CI. Hand-disabled regions are still re-enabled by a catch, as by any monitor
- <a id="item-189"></a>**[189](status/item-189.md)** — ~~JopSim does not model the board, and three items' measurements were taken on it~~ — CLOSED 2026-12-07: JopSim runs DoAll 68/68, the generational collector, the board's clocks, interrupts and stack limit, and 2-4 cores with locks, GC halt and root port, each modelled from the RTL; CI compares it with the RTL line for line (3 apps) or by verdict (SMP); the counts behind items 179, 54 and 55 re-taken, unchanged
- <a id="item-187"></a>**[187](status/item-187.md)** — ~~the microsecond counter is wrong at a clock that is not a whole number of MHz~~ — CLOSED 2026-12-07: a rational accumulator (add 1e6, modulo the clock rate, gcd-reduced) replaces the floor(MHz) divider -- exact at any whole-Hz clock, no 256 MHz limit, and the same tick on the same cycle at whole MHz (DoAll's cycle count unchanged); JopSim follows, and CI compares the two at 91,675,834 Hz
- <a id="item-188"></a>**[188](status/item-188.md)** — ~~timer and interrupt edge cases: a past deadline waits 72 minutes, SWINT aliasing, spurious interrupt 0, a lost request~~ — CLOSED 2026-12-07: armed one-shot timer due on reaching or passing; IO_SWINT compares the whole number; the fetch stage takes an interrupt only while Sys reports one pending (irqPending); a request wins over its own ack or clear-all; Wukong 4-core TimerIntTest/SmpGcTest/DoAll pass
- <a id="item-190"></a>**[190](status/item-190.md)** — ~~the hardware float/double units flush subnormals to zero; Java requires gradual underflow~~ — CLOSED 2026-12-06: gradual underflow in both units; a signed shift count that made large cancellations wrong ((1 + 2^-23) - 1 was 512.0) fixed with it; software `fcmp` returns -1/0/1; subnormal differentials and DoAll red then green; Wukong `wukongSdrAllCu` DoAll 3/3 68/68, +279 / +858 LUTs
- <a id="item-191"></a>**[191](status/item-191.md)** — ~~the microcode toolchain fails silently~~ — CLOSED 2026-12-08: Jopa refuses an unknown word, an operand where none is taken or none where one is, two instructions on a line, a second handler for one bytecode and a missing special handler, and writes nothing unless the whole source assembles; its instruction table checks itself on every run; `asm/Makefile` uses `-nostdinc` instead of cutting 35 lines; the disassembler and the decode stage agree with Jopa (the stale `sthw` at 0x040 is gone); the jump table refuses all four special addresses at 0 and every preset resolves against the serial and flash tables. Guards: `check-microcode-toolchain.sh` (15 checks, in CI's microcode job) and `MicrocodeToolchainTest`; microcode byte-identical
- <a id="item-192"></a>**[192](status/item-192.md)** — ~~facts restated across languages with nothing tying the copies, and the coverage the round found missing~~ — CLOSED 2026-12-08: Sys's register map, the exception codes, the card registers and the `sthw` operations each have one definition (`JopIoSpace.SysRd`/`SysWr`/`CardReg`, `ExcCode`, `CuOp`) that Sys, ConstGenerator, the microcode (generated `io.inc`, `cu.inc`), the compute units and the card wiring take; the missing coverage is written, and it found IHLU never reporting a full lock table, `f_athrow` unable to throw for one, a failed `monitorenter` keeping its count, and the halt counter blind to a halted core still running. Guards: `IoSpaceTest`, `ComputeUnitOpTest`, 11 formal properties, `LockTableFull` in CI
- <a id="item-193"></a>**[193](status/item-193.md)** — ~~a stack-cache freeze let the branch target, the local address and the immediate move under the held instruction~~ — CLOSED 2026-12-04: fixed in `1504d2b3`; Wukong SDR 2-core A/B 0/20 control vs 20/20 fix (p = 7.3e-12)
- <a id="item-194"></a>**[194](status/item-194.md)** — ~~`System.arraycopy` treats a `long[]`/`double[]` element as one word~~ — CLOSED 2026-12-06: offsets, length and chunks now count words for types 7 and 11 when both handles say so; `SystemCopy` (in DoAll) red on all eight long/double cases, then green; `JopJvmTestsBramSim` 68/68
- <a id="item-195"></a>**[195](status/item-195.md)** — ~~a stack access past the spill region raises spOv, then the program hangs instead of throwing~~ — CLOSED 2026-12-07: the exception was taken one bytecode LATE (`ldmi nxt`/`stmi nxt` dispatched the next bytecode before the fault reached bcfetch), so a `try` ending at the access missed it and the unwind resumed in a wrong frame; the write's fault was a further cycle late. Fixed: the write faults from decode like the read (unit test red 3 vs 2, then green), and `jopsys_rdint`/`wrint` put 3 instructions before `nxt` (1 and 2 measured insufficient). `StackArFault` in SpOvAll red then green; DoAll +0.005 % cycles
- <a id="item-196"></a>**[196](status/item-196.md)** — ~~interrupts disabled by hand come back on at the next caught exception, synchronized exit or allocation~~ — CLOSED 2026-12-07: Sys keeps the program's enable (IO_INT_ENA) apart from a system HOLD (IO_INT_HOLD, set by monitorenter and by an exception, released by the monitorexit to lock count 0); ExcIntTest's off cases judged, red then green; Wukong 4-core ExcIntTest 13/13
- <a id="item-197"></a>**[197](status/item-197.md)** — ~~without a stack cache, one large frame near the limit wraps SP into the microcode scratch: no StackOverflowError, a hang~~ — CLOSED 2026-12-06: the stack RAM is 512 words by default with a 64-word overflow margin (384 usable, was 176); `stack=<words>` sets another size; the cross-core GC root index widened to 16 bits (an 8-bit one lost core 1's deep roots: SmpGcTest STACKROOT LOST, red then green); `SpOvWrap` red then green; A-E115FB, Wukong 4-core and Colorlight i5 on hardware at 512 (DoAll 3/3 each, SmpGcTest 2/2 on the SMP boards); `stack=256` keeps the original 16-word margin and its hole
- <a id="item-198"></a>**[198](status/item-198.md)** — ~~without the stack cache a StackOverflowError cannot be caught~~ — CLOSED 2026-12-08: the 512-word stack keeps a 96-word margin, which holds the 47-word handler after the largest invoke, so except() no longer drops SP and the error is caught; the frame walks stop at the recorded boot frame (the STACK_OFF+5 bound was 2 words low); an uncaught report runs from the bottom of the stack; SpOvTwice red then green
- <a id="item-199"></a>**[199](status/item-199.md)** — ~~the project stated no licence ("TBD") and carried vendor files~~ — CLOSED 2026-12-07: GPL-3.0-or-later as JOP is, CERN-OHL-S-2.0 for the carrier plan; 749 source files given SPDX headers; Intel's SDRAM controller, the A-E115FB DDR2 variation and a QMTECH-derived jig removed (fetched, generated from our parameters, or retired); `check-licence-headers.sh` in `make check-build`
- <a id="item-200"></a>**[200](status/item-200.md)** — ~~the A-E115FB 2-core misses timing on the default seed, on core 1's address into the L2 command FIFO; the passing seed moves with every edit~~ — CLOSED 2026-12-09: the L2 cache registers each request before its command FIFO (`CacheConfig.registerRequest`, default on); seeds 1-5 all meet (+0.815/+0.149/+0.309/+0.323/+0.332 ns, against -0.159/-0.046/-0.291/+0.158/-0.611 without), DoAll 68/68 and SMPGC OK on the board at the default seed; one cycle per L2 request (+3.0 % on DoAll through a zero-latency cache, the worst case). Guard: `CacheRequestRegisterTest`
- <a id="item-201"></a>**[201](status/item-201.md)** — ~~a board's `make all` regenerates and refits every time, and an edit to the microcode is not rebuilt by `make build`~~ — CLOSED 2026-12-08: asm's variants are real targets that reassemble only when a source changes and replace an output only when its content changes; `all` assembles each variant once; the board flows' microcode tables depend on asm/src and Jopa's sources, and `microcode` goes through them. Microcode byte-identical. Guard: `check-microcode-incremental.sh` (CI's microcode job)
- <a id="item-202"></a>**[202](status/item-202.md)** — ~~after an `OutOfMemoryError`, a handle's data runs past the heap (GcObjSizeTest, JopSim at 1 MB)~~ — CLOSED 2026-12-09: `allocGen` chose nursery or tenure BEFORE its collections, and a major GC on a nearly full heap shrinks the nursery; the object went into a nursery smaller than itself. Red then green in JopSim and on the RTL (GcOomTest, identical counts). Guard: `GcOomTest` in `make -C java jopsim-gc`
- <a id="item-203"></a>**[203](status/item-203.md)** — ~~the Alchitry Au misses timing inside the core on default directives~~ — CLOSED 2026-12-09: the Au's project flow never read the closure directives; it now runs `CLOSURE_DIRECTIVES` (one set in `fpga/vivado.mk`, shared with the Wukong and the i9+), and all six closure runs met (+0.047..+0.261 ns) where defaults met or missed by luck (+0.091 / −0.212). No RTL change; not run on the board. Guard: `check-vivado-directives.sh`
- <a id="item-204"></a>**[204](status/item-204.md)** — ~~`cyc5000Smp` no longer fits at 2 cores~~ — CLOSED 2026-12-10: big/little -- core 1 without the O$ and A$, the global lock (CmpSync) for IHLU -- fits at 7,620 ALMs (81 %), timing MET (+0.404 ns setup); DoAll 68/68 and SmpGcTest (SMPGC OK, STACKROOT OK) on the board. A cacheless core now broadcasts its stores (it did not: core 0 read stale fields and arrays). `make smp` also failed on a fresh clone (fixed). Guard: `JopSmpCacheStressSim little` in CI; cold-check flow `cyc5000-sdram-smp`
- <a id="item-205"></a>**[205](status/item-205.md)** — ~~JopSim's stack is bytecode-level; the stale words a conservative scan reads differ from the board's at every collection~~ — CLOSED 2026-12-19: the retention mask stays by design; what it could hide, a leak on the RTL, is now checked on the RTL (`GcTenureDriftRtl`, 4,000 rounds, recovered; proved red with a planted leak, LEAK 12168); the one-word SP disagreement was JopSim dumping before the read's operand was popped -- SP now agrees at all 66 dumps. Guard: CI's no-leak (RTL) step
- <a id="item-206"></a>**[206](status/item-206.md)** — ~~the conservative stack scan promotes dead young objects through stale stack words~~ — CLOSED 2026-12-13: measured, and it costs nothing worth a remedy -- zero young survivors reachable only from the stack in GcStressTest and GenBarrierTest, on JopSim and the RTL; the JBE workloads (Kfl, UdpIp, Lift, DoApp) and DoAll never reach a minor GC; a full GC keeps 5-6 dead arrays. **No guard.** (a measurement, by a local instrumentation patch; the remedies were not built)
- <a id="item-207"></a>**[207](status/item-207.md)** — ~~CI ran no test in `jop.net` or `jop.setup`, and `jop.net`'s three suites had not compiled since 2026-12-08~~ — CLOSED 2026-12-10: the stub `Const` lacked `HAS_ETHERNET` (16 failures nothing ran); both packages are in the unit job's filter now (31 tests). Guard: `check-test-packages.sh` (check-build) fails on a test package no CI `testOnly` filter runs
- <a id="item-208"></a>**[208](status/item-208.md)** — ~~`xc7a100tDbFull` does not place~~ — CLOSED 2026-12-12: the dedicated-route waiver for a PHY clock now follows from its package pin (`hw.ClockCapablePins`, from Vivado's device data), and the per-preset flags it forgot are refused; the preset places, meets by +0.346 ns, DoAll 68/68 x2 on the board. Guard: `PhyClockPinTest` (every Xilinx preset's XDC against the pin data)
- <a id="item-209"></a>**[209](status/item-209.md)** — ~~the clock-pin check covers Xilinx only; Altera and Lattice accept a clock on an ordinary pin silently~~ — CLOSED 2026-12-20: `hw.ClockCapablePins` holds every device's dedicated clock inputs from each vendor's own data (Vivado, Quartus's device database, Trellis), and a clock on an ordinary Altera or Lattice pin must be listed with its reason -- three are (EP4CGX150 DB RX_CLK B10 and TX_CLK B17, item 166; A-E115FB RX_CLK P5); every board oscillator is on a dedicated input. Guard: `ClockPinTest`
- <a id="item-210"></a>**[210](status/item-210.md)** — ~~the Wukong's console drops or swaps bytes at 2 Mbaud, in every SmpGcTest run; once in five it garbled the verdict~~ — CLOSED 2026-12-19: measured at full line rate with a new instrument (UartStream + uart_stream_check.py): the CH340N garbles 17,543 bytes per million at 2 Mbaud, the A-E115FB's CH340 1,172, the EP4CGX150's CP2102N 0 -- JOP's UART is clean; ConsoleRate gives CH340-class consoles 1 Mbaud by part; SmpGcTest 5/5 on the Wukong with no garbled line, DoAll 68/68 x2 on the A-E115FB. Guard: `ConsoleRateTest`
- <a id="item-211"></a>**[211](status/item-211.md)** — ~~the Ethernet and VGA drivers restate their RTL's register bits, and nothing ties the copies~~ — CLOSED 2026-12-19: `jop.io.DeviceRegisters` defines the MAC, MDIO, VGA text and VGA DMA maps; the RTL decodes by it (Verilog equivalent), Const.java carries it, the four drivers, EthDriver and six apps use it (~110 sites by number); VgaText.java's two registers the RTL never had removed. Guard: `DeviceRegisterMapTest`
- <a id="item-212"></a>**[212](status/item-212.md)** — ~~the linker gives every compile-time constant a word in each image; Const alone costs 239 words, never read~~ — CLOSED 2026-12-19: BuildVT gives a ConstantValue static no word (a read of one would now fail the link); 385-499 words saved per image; it exposed hardware-object handles written into ANOTHER class's statics (HardwareObject had none), seven drivers sharing one, and every handle 2 of its 8 words -- each driver now owns a whole handle in its own statics; differentials, DoAll on JopSim, RTL and the board, NetTest with ping and TCP echo on the board. Guard: `check-image-constants.sh`, `DeviceRegisterMapTest`
- <a id="item-213"></a>**[213](status/item-213.md)** — ~~the toolchain needs a separate JDK 8 to compile JOP code at `-target 1.6`, because the linker (BCEL 5.2) reads only Java 6 class files~~ — CLOSED 2026-12-23: JOPizer and PreLinker on BCEL 6.14.1, all 31 images byte-identical across the port (A/B check); no deprecated calls, `-Werror` keeps it so; the runtime and apps compile with the host's javac at `-source 8 -target 8` with an empty boot class path (JDK 8's rt.jar had supplied three annotation types), the linker reads version 52 and refuses invokedynamic by name; images change only by javac 9+'s bytecode (DoAll -23 words), CI's JDK 17 and JDK 21 build the same image; every CI job that runs an image, DoAll 68/68 on the EP4CGX150 (timing met), and a cold clone with only JDK 21 pass; JDK 8 gone from CI and the setup. Guard: `check-target-javac.sh`, the tools' `-Xlint:deprecation -Werror`, `check-linker-ab.sh` (by hand)
- <a id="item-214"></a>**[214](status/item-214.md)** — ~~the Ethernet driver's PHY bring-up depends on how fast its own code runs; a gigabit-only MAC is offered 10/100~~ — CLOSED 2026-12-24: every wait in `EthDriver.init` timed by the microsecond counter; autonegotiation restarted 200 ms after the PHY reset (the Wukong's window, measured, is about 2.5-2.65 s; restarts from 0.15 to 2.5 s were clean); a gigabit-only MAC offered 1000BASE-T only; a failed MDIO read no longer taken as a link. NetTest at 1000M with a lease on the Wukong 9/9 (inliner off, simple, general), the A-E115FB and the i9+ gigabit preset 4/4 each, at 100M on the i9+, the i5 and the EP4CGX150. Guard: `EthDriverPhyTest` (CI simulation-tests)
- <a id="item-215"></a>**[215](status/item-215.md)** — ~~concurrent Java app builds in one tree race on `build/.buildlayout.dir`, `java/config.mk`'s answer file for the build directory~~ — CLOSED 2026-12-24: each build-directory query, `java/config.mk`'s and `fpga/scripts/build_layout_dir`'s, has its own directory from mktemp, `build/.buildlayout.XXXXXX/`, holding its answer and its log; it is removed once read and kept on a failure, whose error names that log. A file per preset would still race two builds of one preset. A fresh clone builds the Java tree and an app; app builds for wukongFull and ae115fbDdr2Eth started together passed 5 rounds, each in its own tree; check-build-guards, simulation-tests and cold-check (13 flows) pass. Guard: `check-layout-query-race.sh` (`make check-build`)
- <a id="item-216"></a>**[216](status/item-216.md)** — ~~Platform plan step 2: boards as their own concern~~ — CLOSED 2026-12-25: board binding and the constraint renderers are `hw.binding`: requests, records, the timing model, and the XDC/LPF/QSF renderers. JOP's tops make every board port from requests, and `DeviceType.verilogPins`, `topPins` and `sdramPinMap` are gone. The Atari 800's Wukong top builds from the same layer (atari800-spinalhdl 30890e9); its Vivado implementation is identical to the one from its hand-written XDC. The RTL stayed identical on 63 tops throughout. Guard: `PinBindingTest`, `TopPortSnapshotTest`, `TopPortPinTest`, the `hw.binding` suites (`RenderersTest`, `XdcLineTest`, `RequestMakeTest`, `TimingModelTest`), `UartRequestTest`, `EthernetRequestTest` and the constraint snapshots; `WukongAtariBindingSpec` in atari800-spinalhdl
- <a id="item-217"></a>**[217](status/item-217.md)** — ~~the network stack does not watch the link after `init()`: a link that comes up later, or drops and returns, goes unused~~ — CLOSED 2026-12-25: `NetLoop.poll` reads BMSR every 500 ms (otherwise a clock read and a compare; once while up, so the latched-low bit shows a drop, twice while down); a change is printed, a drop stops DHCP and gives up the address, a link that comes up starts DHCP one look later -- started at once, its first DISCOVER went unanswered when the link was 29-162 ms old (measured on both boards) and the lease waited 4 s; NetTest, DhcpTest and HttpServer wait for a link. The Wukong (1000M) and the i9+ (100M), the link held down from software: late, 3 of 3 each, 518-538 ms from `Link UP` to the lease; drop and return, 10 of 10 each, 513-539 ms; normal, 4 of 4 each, 11-33 ms. Guard: `LinkWatchTest` (CI simulation-tests)
- <a id="item-218"></a>**[218](status/item-218.md)** — ~~JOP's `RuntimeException` extends `Throwable`, not `Exception`: `catch (Exception)` misses runtime exceptions~~ — CLOSED 2026-12-25: `RuntimeException extends Exception`, as the original JOP's library and JLS 11.1.1 have it (the JDK class-library port, 309f4518, had changed it); ExceptionHierarchyTest (DoAll's 72nd) was red on probes A-F and is green; NullCheckInlineTest now also catches its NPE as an Exception. DoAll 73/73 twice on the EP4CGX150, Wukong DDR3, A-E115FB and i5, and on the 8-core Wukong with SmpGcTest; every image-linking CI job passes in a fresh worktree. Guard: `ExceptionHierarchyTest` (DoAll, CI jvm-suite-sims)
- <a id="item-219"></a>**[219](status/item-219.md)** — ~~`throw null` raises no NullPointerException~~ — CLOSED 2026-12-25: `f_athrow` throws `JVMHelp.NPExc`, the microcode's own NullPointerException, for a null reference (JVMS 6.5), one statement and no method added to JVM.java; ThrowNullTest (DoAll's 73rd) was red on probes A-D and is green. DoAll 73/73 twice on four boards and on the 8-core Wukong. Guard: `ThrowNullTest` (DoAll, CI jvm-suite-sims)
- <a id="item-220"></a>**[220](status/item-220.md)** — ~~Platform plan step 3: devices and configuration as data~~ — CLOSED 2026-12-26: presets, boards and assemblies are data files; device types are open, and one described with RegIf gets its Java driver, constants, SVD and JopSim model from its description; such devices sit in a wide I/O window, several of a type if wanted; a component from another repository is plugged in by a link (`jop-sha256`, 20 times as fast as software); a RISC-V system runs on the i5 from the hardware layer alone (`riscv-spinalhdl`); and the 18 cores the presets have are declared in `tested.toml` and run DoAll every night. The RTL of the 63 designs from before stayed identical throughout. Guard: `ConfigTomlTest`, `PresetFilesTest`, `BoardFilesTest`, `DeviceRegistryTest`, `RegIfGeneratorsTest`, `IoWindowTest`, `TwoDevicesTest`, `ComponentsTest`, `TestedCoresTest`, `check-generated-deps.sh`, CI's GPIO and component differentials and its `tested-cores` job; `make check-users` for the other repositories
- <a id="item-223"></a>**[223](status/item-223.md)** — ~~Platform plan step 4: a platform on its own, and the newcomer path~~ — CLOSED 2026-12-26: `make -C java platform JOP_PRESET=<preset>` writes an archive with that design's Java library, linker, simulator and bitstream and a `jop` command; with a JDK alone it builds and simulates, on Linux, Windows and macOS, and with openFPGALoader it loads and runs a board, on the Colorlight i5, the EP4CGX150 and the A-E115FB. Its images are byte for byte this repository's. `docs/getting-started.md` goes from a clone to a running program. Guard: `check-platform.sh`, `check-platform-run.py`, `PlatformManifestTest`, `FpgaPartTest`, and CI's `platform`, `platform-alone` and guide steps
- <a id="item-224"></a>**[224](status/item-224.md)** — ~~Platform plan step 5: Java 8's language and library, debugging, Eclipse~~ — CLOSED 2026-12-28: of 56 programs, one feature each, 53 print what desktop Java prints, 23 did before, and the three others are by design or outside it; default methods, lambdas and Java 8's library but for streams, files, threads and dates. `jop debug` lets any Java debugger into a program, in the simulator and on a board, with the same answers as on desktop Java, and `jop eclipse` builds, runs and debugs from Eclipse with nothing installed in it, held against the EP4CGX150. The plugin is [item 231](#item-231). Guard: `check-java8.sh`, `check-java-api.sh`, `check-debug.py`, `check-debug-rtl.sh`, `check-eclipse.py`
- <a id="item-225"></a>**[225](status/item-225.md)** — ~~The microcode's `invokesuper` looks for null in the wrong word~~ — CLOSED 2026-12-29: gone from the microcode (45 words), from JopSim and from the instruction table; nothing had used it since item 224. DoAll passes on all five boards with new bitstreams. Guard: `JopInstructionTest`, every instruction of JOP's own in the microcode is emitted by something
- <a id="item-227"></a>**[227](status/item-227.md)** — ~~A deeper stack: 8,192 words behind a stack cache whatever a preset says, no stack cache on DDR2, and a 16-bit pointer~~ — CLOSED 2026-12-27: `stackcache=<words>`, or a preset's own `stackRegionWordsPerCore`, sets the size, the A-E115FB's DDR2 gets a stack cache if it asks, and the pointer is as wide as the size needs. With 131,072 words a program goes past word 65,536 and back on the A-E115FB with the collector at the bottom, and on a two-core Wukong one core keeps the object the other holds there. `SmpDeepFlush` had passed with a collector that skipped half the stack, and does not now. Guard: `StackCacheSizeTest`, `LongStack` (CI, on the RTL)
- <a id="item-228"></a>**[228](status/item-228.md)** — ~~The stack cache moves one word at a time~~ — CLOSED 2026-12-28: bursts of 8 words both ways, a line of the L2 at a time on DDR; a deep call costs 206 cycles on the A-E115FB instead of 408, and 187 on the Wukong's SDRAM instead of 320. Guard: `StackPageTransferTest`, `BmbCacheBridgeBurstTest`, `StackCacheDmaFormal`
- <a id="item-229"></a>**[229](status/item-229.md)** — ~~A real-time mission cannot start on several cores~~ — CLOSED 2026-12-28: the other cores get their threads, a second mission is refused, and the collector finds what the switched-out threads of every core hold; it had looked at its own core's alone. Guard: `SmpMission` (`jopsim-smp`, and on the RTL in CI)
- <a id="item-230"></a>**[230](status/item-230.md)** — ~~An interrupt or exception that meets a freeze is lost~~ — CLOSED 2026-12-27: on a design with the stack cache, an interrupt that arrived while a bank was moved could be acknowledged and not taken, with interrupts left off for good: on the A-E115FB a program got four timer interrupts and never another. Now only a fetch that goes ahead acknowledges. Guard: `DeepInterrupt` (CI, on the RTL), and a property of `BytecodeFetchStageFormal`
- <a id="item-232"></a>**[232](status/item-232.md)** — ~~After a reset at the wrong moment no interrupt is ever taken again~~ — CLOSED 2026-12-28: a reset leaves the count of held locks as it was, and above 0 it kept interrupts off, in every program until the FPGA was loaded anew. The start-up sets it to 0; no bitstream changes. Guard: `TimerIntTest` with `AFTER_RESET=1` (CI, on the RTL)
- <a id="item-233"></a>**[233](status/item-233.md)** — ~~A young collection can free what an old object refers to~~ — CLOSED 2026-12-28: the last word of the card table was not read if the last card was the first in it, one heap in 32, with one core as with several. Guard: `CardEdgeTest` (`jopsim-gc`)
- <a id="item-234"></a>**[234](status/item-234.md)** — ~~The documents have fallen behind the code~~ — CLOSED 2026-12-28: what users follow is corrected, 37 old pages are marked as history, `docs/README.md` lists every page; and `l2sets=` works on DDR2 (it was ignored). Guard: `check-docs-facts.py` (`make check-build`), `L2SetsTest`
- <a id="item-235"></a>**[235](status/item-235.md)** — ~~Three settings that nothing builds, and a display simulation that shows nothing~~ — CLOSED 2026-12-28: `arbiterType`, `interconnect` and `monitors` are gone, and a test holds every setting to a reader; the simulation reads the screen back in CI, and found the text display itself wrong: since 2026-03-18 the last four and a half rows were the first ones again. Guard: `ConfigTomlTest`, `VgaTextTest`, `JopVgaBramSim`
- <a id="item-236"></a>**[236](status/item-236.md)** — ~~Every DDR3 board used half its memory~~ — CLOSED 2026-12-29: the MIG counts 16-bit words and was given byte addresses, so the upper 128 MB were the lower ones again, and a program with more than that alive wrote over itself; four models of the MIG had the same mistake. 234 MB written and read back on the XC7A100T and the XC7K325T. Guard: `CacheToMigAdapterAddressTest`, `MemSoak`
- <a id="item-238"></a>**[238](status/item-238.md)** — ~~JOP should read the FPGA's temperature and supply voltages~~ — CLOSED 2026-12-29: the device `xadc`, on any 7-series board. The design has the chip's one sensor now and gives the DDR3 controller its temperature. The controller had turned the shutdown at 125 °C off; it is on, and was seen to work. Guard: `XadcTest`, `XadcDesignTest`
- <a id="item-240"></a>**[240](status/item-240.md)** — ~~A program load sticks when the computer is busy for a moment~~ — CLOSED 2026-12-29: `download.py` and `jop run` caught up after a pause faster than the line, and a Pico 2 W's serial bridge dropped 4,096 bytes; 14 of 60 loads stuck on the XC7K325T, now none. Guard: `test_download.py`, `check-platform-run.py`
- <a id="item-239"></a>**[239](status/item-239.md)** — ~~The Alchitry Au's FPGA runs at 86 to 89 °C, past the 85 °C its grade is made for~~ — CLOSED 2026-12-30: with a 20 x 20 x 10 mm heat sink 64 °C, at most 75 °C after an hour and 40 minutes of tests, all of which pass
- <a id="item-242"></a>**[242](status/item-242.md)** — ~~The debugger shares the console's serial port, also where a board has two~~ — CLOSED 2026-12-30: `debug=<part>` gives it the second one, `--debug-port` in `jop debug` and `jop eclipse`; all of `check-debug.py` passes so on four boards
- <a id="item-243"></a>**[243](status/item-243.md)** — ~~Debugging microcode: the boot code, and what a bytecode does~~ — CLOSED 2026-12-31: on the simulated design, whose clock stands still between two microinstructions; from reset on, the boot loader's too, and from a Java breakpoint into the microcode of the bytecode and back; `jop microcode`, and Eclipse. Guard: `check-microcode-map.py`, `check-microcode-steps.py`, `check-java-microcode.py`, `check-project.py`
- <a id="item-245"></a>**[245](status/item-245.md)** — ~~A project is offered drivers for devices its design does not have~~ — CLOSED 2026-12-31: a platform's library has the drivers of its design's devices and no others, and `jop` says which device is missing; `com.jopdesign.hw.Led` switches a light; the second `SysDevice`, `SerialPort` and `HardwareObject`, in `com.jopdesign.io`, are gone. Guard: `PlatformLibraryTest`, `check-project.py`

### Records

Un-struck sections that §1 does not list: records of completed work. Three
open findings sat here unranked until 2026-10-13; [102](#item-102) and
[138](#item-138) were put in §1 then; 138 is closed now and [139](#item-139) is fixed.

- <a id="item-44"></a>**[44](status/item-44.md)** — a methodological record, not a defect: the compute floor C is per-configuration, so a single-core latency decomposition needs C measured for that configuration (moved from §1 2026-12-13)
- <a id="item-76"></a>**[76](status/item-76.md)** — the 4-core BRAM SMP stall no longer reproduces, and timing was tested as the cause and REFUTED
- <a id="item-77"></a>**[77](status/item-77.md)** — the EP4CGX150 SDRAM Makefile is converted: 701 → 195 lines, and ~150 of those lines were flows DEAD since March
- <a id="item-78"></a>**[78](status/item-78.md)** — the A-E115FB DDR2 project is generated now, and building it found four separate defects
- <a id="item-78b"></a>**[78b](status/item-78b.md)** — a vendor DRAM PHY owns its own clock constraints
- <a id="item-79"></a>**[79](status/item-79.md)** — the A-E115FB Makefiles: one converted, one retired
- <a id="item-81"></a>**[81](status/item-81.md)** — Build port, phase 0 — the ten superseded project files deleted, and three leftovers from my own conversions
- <a id="item-83"></a>**[83](status/item-83.md)** — Build port, phase 1 — the board-by-board flow audit, and a live wrong-board programming hazard on the DB_FPGA V5
- <a id="item-85"></a>**[85](status/item-85.md)** — Build port, phase 2 — the SDRAM exerciser folded onto the shared flow, and the baud it never reported
- <a id="item-86"></a>**[86](status/item-86.md)** — Build port, phase 3a — three shared Vivado scripts, proven equivalent by control build; and the DB_FPGA DDR3 build has quietly got 43 % smaller
- <a id="item-87"></a>**[87](status/item-87.md)** — Build port, phase 3b — `vivado.mk` finally has a user, and it found a live baud bug and a latent one
- <a id="item-88"></a>**[88](status/item-88.md)** — CI "formal verification failure" was a yosys cache that hits and rebuilds anyway — not the push, not the proofs
- <a id="item-89"></a>**[89](status/item-89.md)** — Build port — the DB_FPGA V5 was the last board generating in-tree; now on `vivado.mk` and the build tree
- <a id="item-90"></a>**[90](status/item-90.md)** — Build port — the Alchitry Au converted; and a cosmetic-warning "fix" that unconstrained the UART
- <a id="item-91"></a>**[91](status/item-91.md)** — Two Altera boards, two cables, and a check that finally has a reason
- <a id="item-92"></a>**[92](status/item-92.md)** — The tree did not build from a clean clone, and the working tree hid it
- <a id="item-93"></a>**[93](status/item-93.md)** — Every converted board, cold — and six layers of hidden dependency
- <a id="item-134"></a>**[134](status/item-134.md)** — the array-cache line fill is 0.0 % of Kfl's stall, and the benchmark that would show otherwise was never reached
- <a id="item-135"></a>**[135](status/item-135.md)** — the shell's `grep` is a ugrep wrapper that SILENTLY returns nothing for a common invocation

## 3. Item detail and journals

The OPEN items only, grouped as they were created; each closed or record item's
detail is in `docs/status/item-N.md`, linked from its §2 entry.


### Toolchain and platform

The [platform plan](architecture/platform-roles-and-generic-layer.md#the-plan):
one item per step, opened when the step starts. Step 1,
[item 213](#item-213) (the toolchain to Java 8), closed 2026-12-23. Step 2,
[item 216](#item-216) (boards as their own concern), closed 2026-12-25. Step 3,
[item 220](#item-220) (devices and configuration as data), closed 2026-12-26.
Step 4, [item 223](#item-223) (a platform on its own, and the newcomer path), closed
the same day. Step 5, [item 224](#item-224) (Java 8, debugging, Eclipse), closed
2026-12-28; what is left of it, a plugin for Eclipse, is [item 231](#item-231).

<a id="item-226"></a>

### Item 226 — The Pico programmers have to run unattended

**Opened 2026-12-27** (owner). It covers every probe that is a Pico: `pico-dirtyJtag` on
the XC7A100T's DB V5, the Wukong and both Colorlight base boards, and `pico-usb-blaster` on
the A-E115FB's carrier. Each is in a repository of its own.

**What happened.** On 2026-12-27 the DB V5's probe refused every USB request, even for its
own name, at once and not after a timeout. It had been attached again 40 hours earlier,
when nothing else was. `usb_serial_map --reset` brought it back whole: the FPGA's ID, and
DoAll 75 of 75 over its serial bridge. What put it in that state is not known; it fits a
Pico that had lost its USB address while the host still used it, for then the hub refuses
in its place. On
2026-12-10 the same probe had needed the power switched.

**What the firmware can do to itself,** by reading it:
- **A command that is unknown or cut short is never dropped** (`cmd_handle`). It stays in
  the buffer, and all that follows waits behind it.
- **Then the serial bridge stops as well:** the main loop serves it only while no JTAG data
  waits, and once that buffer is full some always does.
- **A new USB connection clears nothing.** `pico-usb-blaster` does start afresh.
- **Answers can run past their buffer:** 512 bytes for commands of up to 1,024.
- **Waits without an end:** the JTAG shift in both, and the SWD probe in the blaster.
- **Neither has a watchdog,** and dirtyJtag's command to enter the boot loader is empty, so
  a new firmware needs a hand on the board or an SWD probe.

**Steps:**
1. **Written 2026-12-27, not run:** `stress.py` in pico-dirtyJtag, a host that misbehaves.
   It needs a probe with nothing on its JTAG pins: the spare Pico.
   **Run 2026-12-29,** on it. The old firmware stops answering in the first round, and a USB
   reset does not bring it back. The new one had one more fault: a half-sent command waited
   2 s from the LAST byte, so a host that kept asking kept it alive. With that mended: 6,961
   rounds in an hour, back within 2.4 s, never started again; and made to hang three times, its
   watchdog brought it back each time. **The night, to 2026-12-30: passed.** 69,971 rounds in ten
   hours, back within 2.4 s each time, never started again.
2. **Written, tested on the build machine, and by step 1 on a probe:** the faults above, and one more
   found on the way: after `03 00 00`, a transfer of no bits, dirtyJtag's code waits for
   ever, by its test on the build machine. 20 breaks of the new code, each by itself, were
   noticed by `make -C test`; the change to the UART's DMA interrupt has no test there.
3. **The same:** a watchdog; leaving the bus and coming back when no host has configured the
   probe for 5 seconds; and its version, why and when it started, and what went wrong how
   often, by `probe.py`, also while it is at work. One file for both firmwares.
4. **The same:** `probe.py <serial> bootloader`. In this virtual machine the boot loader's
   own USB device has to be passed through as well.
5. ~~On this side, a check of all probes that says which does not answer, and resets that
   one.~~ Done 2026-12-27: `fpga/scripts/usb_health [--reset]`, for probes and consoles.
   It asks what every device must answer and no driver minds. To be run by a timer: the
   owner's choice. And `jtag_probe_map` tells a dead probe from a dead board.
6. openFPGALoader reads away what a killed loader left unread, before it asks for the
   version (local patch, built, not installed).
7. ~~The new firmware onto each probe.~~ **Done 2026-12-30, all six** (owner at the bench):

   | Probe | Loaded by | Made to hang | FPGA loads | Serial channels, 4 MB out and back at 2 Mbaud | DoAll |
   |---|---|---|---|---|---|
   | XC7K325T, the former spare | debug probe | 3 times, back each time | 40 of 40 | both | 75 of 75 |
   | Wukong, Pico 2 W | debug probe | 3 times, 7 s | 40 of 40 | both | 75 of 75 |
   | XC7A100T, DB V5 | debug probe on JP4 | once, 7 s | 40 of 40 | both, the second for the first time | 75 of 75 |
   | Colorlight i9+ | debug probe on U4 | once, 7 s | 40 of 40 | both | 75 of 75 |
   | Colorlight i5 | debug probe on U4 | once, 7 s | 40 of 40 | the first; the second is not connected on that unit | 75 of 75 |
   | A-E115FB, `pico-usb-blaster` | BOOTSEL | 3 times, 11 s | 10 of 10, Quartus, 41 s each | none | 75 of 75, twice |

   Each counted no fault of its own. On the A-E115FB's, the debug probe on J2 and the serial
   port on J1 were not tried with the new firmware. From here on a new version needs no hand on
   the board, but the boot loader's USB device has to be passed through to this machine.

**And one was wedged by accident, 2026-12-27,** by the first of those faults. To show step 6's fault, three answers
were left unread on the Colorlight i9+'s probe. The installed loader took them for the
version, spoke an older protocol, and "found" an FPGA with the IDCODE `52221010`. What it
sent, `03 20 FF`, is a transfer of 1,056 bytes to this firmware, whose buffer holds 1,024:
it waits for the rest until it is restarted. Switching its
power brought it back the same day.

**A third one, 2026-12-29:** the Wukong's Pico 2 W, moved to another board. JTAG and its second
serial port worked; the first took characters and sent none. `usb_serial_map --reset` mended it.

**What counts** (owner, 2026-12-29): that it does not happen, or that it can be mended from here
when it does. That something notices by itself is not needed.

**Done when** the stress test runs for a night on each kind of probe, and one that is
stopped on purpose comes back by itself. The second is met by all six. The night was run on a
Pico with `pico-dirtyJtag`; not on a Pico 2 W, nor with `pico-usb-blaster`, for the test needs a
probe with nothing on its JTAG pins, and none is left. The Wukong's Pico 2 W comes free with
[item 241](#item-241) (owner).

<a id="item-244"></a>

### Item 244 — Unit tests of a program for JOP, with JUnit, from Eclipse

**Opened 2026-12-31** (owner: "develop, test and run junits against our code too"). JUnit itself cannot run on JOP:
it finds and calls the tests by reflection, which JOP does not have
([Java on JOP](java-on-jop.md#the-library)).

- **JUnit 5** (owner, 2026-12-31). A test is written as for JUnit, in the project's folder `test`, and the editor knows its names.
  1. ~~`jop test`~~: 2026-12-31 ([the guide](programmers-guide.md#a-project-for-a-design-of-this-repository)). `Tests.java` finds
     the tests on the computer, in the compiled classes, and writes the program that calls them; JOP's own
     `org.junit.jupiter.api` (`java/junit`) is with every platform. A failure has its line: `JVM.f_athrow` notes who threw, if a
     test run asks (`Trace`), and the linker's table for the debugger names the place. One that hangs, or ends JOP, is given up
     and the others run without it.
     **Held to the real JUnit:** 56 results of `fixtures/junit`, each with its message and line, are the same in the simulator, in
     hardware simulation and on the Wukong as JUnit 5.14 says they are (`check-tests.py`; CI has it asked again).
  2. ~~**Run As > JOP Unit Tests** in Eclipse~~: 2027-01-01, its results in Eclipse's JUnit view, by `jop test --xml`; a new project has the
     folder. Seen from Eclipse in the simulator; hardware simulation and the board are in the menu, and not yet tried from there.
- **Not there:** tests with parameters, extensions, `assertTimeout`, `assertLinesMatch`.
- **Seen on the way:** the linker refused every annotation with an `int` in it (`T` for `I` in `AnnotationElementValue`).
- **Done when** a test that fails and one that passes are told apart in all three places, from Eclipse.

<a id="item-246"></a>

### Item 246 — Which serial port is the board's console, and which its debugger's, is asked, not found

**Opened 2026-12-31** (owner, who wants what `usb_serial_map` and `jtag_probe_map` do in Eclipse: filled in if
possible, and else a list to choose from; "generic for any user - not just our set up"). So nothing of
`setup/` is used: that is one lab's.

- **Made 2026-12-31:** `Ports.java`, in `jop run`, `jop debug --board` and `jop ports`.
  1. *The last one used* for this kind of board, by its adapter's name, in the user's own settings
     (`~/.config/jop`). First, because the ready sign does not say which design a board has.
  2. *The board says so.* JOP's boot loader sends its ready sign until a program comes. A board whose program is
     over is silent.
  3. *The debugger's line* says nothing. It is the other port of the console's adapter, or it is named once.
- **Nothing is sent** to find them, and a port that another program has open is left alone:
  `check-ports.py`, with three other devices, holds it to that. On the Wukong, among 19 ports, the console was
  found, and its debugger, on another adapter, after it was named once.
- **In Eclipse** the page has the list, and an empty field means that it is found.
- **Not made:** boards whose adapter is part of them (Alchitry Au, MAX1000), by its USB name. Which design
  a board has: [item 249](#item-249).
- **Done when** a new project runs and is debugged on a board without a port being named, on a computer
  with no `setup/`.

<a id="item-247"></a>

### Item 247 — The FPGA's design is built and loaded by hand, with one lab's setup

**Opened 2026-12-31** (owner: the same as for the ports "needs to happen for the build and deploy to fpga"; before,
2026-12-30, as a step of [item 231](#item-231)). `make -C fpga/<board> bitstream` and `program` need to know the folder,
the switches, and `setup/`: where the tools are (`host.toml`), and which programmer is at which board (`units.toml`).

- **Meant:** `jop bitstream` and `jop load` in a project, and the same in Eclipse, for any user:
  1. *The tools* (Vivado, Quartus, yosys and nextpnr, openFPGALoader) are found on the path or where they
     install themselves, or are named once in Eclipse's preferences. One that is missing is named, with where to get it.
  2. *The programmer* is found by asking each for its chip: the design has the FPGA's identity
     (`fpga-idcode` in `platform.toml`). Several that fit are a list to choose from.
  3. *A design that misses its timing* is not loaded without a word.
  4. *Run on the board* knows if the board holds another design, and offers to load the project's, and to build it
     if nobody has: "we need to be able to use any of the presets in that list" (owner, 2026-12-31, who chose
     `wukongFullSmp`, had no bitstream of it, and was told of ports).
  5. *The list* says which presets are for a board and which for simulation or comparison, and which have been seen
     to work there.
- **Made 2026-12-31:**
  - **One recipe for each maker's tools,** `fpga/design/Makefile`: `make -C fpga/design CFG="<preset> <switch>..."`. What it has to know of a
    design is written from the design (`DesignFlow`, `build/<config>/design.mk`). For `xc7k325tDdr3` it gave, bit for bit, the bitstream
    of the board's own Makefile. Built by it, all in time: `wukongDdr3`, also with
    `debug=PICO_UART0`, `colorlightDbI5Sdram`, `ep4cgx150Serial`, `ae115fbDdr2`. `cyc5000Serial` misses its timing by both recipes, by the same
    0.570 ns ([item 250](#item-250)).
    `DesignFlowTest` holds every preset to having all of it, `check-design-flow.sh` the steps for each kind of design.
  - **The design's fingerprint** (`fpga/scripts/fingerprint.py`) decides whether anything is to be built, and is in the bitstream as
    the chip's user code: JTAG reads it back while the design runs, on all three makers' FPGAs.
  - **`jop bitstream`, `jop load`, `jop fpga`;** and `jop run` loads the design if the board has another one. The programmer is found by asking each
    for its chip (`Programmer.java`), the console by the board's coming up. `check-load.py`.
  - **In Eclipse,** *Run on the Board* offers to build what is not built; the project's menu has *Build* and *Load*.
  - On the bench, from projects of a preset and a program, `jop run` alone: XC7K325T, Colorlight i5, EP4CGX150.
- **Made 2027-01-01, 5.:** [the page of presets](architecture/system-configuration.md#the-presets) has the program that last passed on
  each one's board, in a build that met its timing, and when, from the verdicts of `hw_verify`; 44 of 60 have one. `jop presets --about`
  prints it, and Eclipse shows it where a preset is chosen. `check-docs-facts.py` holds the page to the presets, `check-project.py` the command to the page.
- **To do:** the A-E115FB on the board by `jop run`; the designs with two systems, each of which has a console of
  its own; the DDR2 controller, which Quartus makes with a screen; that a bitstream older than the repository is said to be so.
- **`setup/` stays** for the lab's own scripts; nothing of a project's needs it.
- **Done when** a project's design is built, loaded and run on a board from Eclipse, on a computer with no `setup/`.

<a id="item-248"></a>

### Item 248 — Nothing says that a project's copy of the repository is behind

**Opened 2026-12-31** (owner: "integrate or reuse the git plugin to indicate the jop repo needs a pull"). The wizard clones
`jop-spinalhdl` into a project; what comes later is not there, and nobody says so.

- **Eclipse's Git plugin alone is not enough:** it counts commits behind only after a fetch, and does not know a folder
  that Eclipse is told not to look through.
- **Meant:** the plugin fetches in the background when Eclipse starts, at most once a day, which a preference turns off;
  a project that is behind says by how many commits, with a button to update it. `git pull --ff-only`: a copy
  with changes in the way is left as it is, and that is said. The next build makes what is new.
- **With the Git plugin installed** the copy is in its *Git Repositories* view (`RepositoryUtil.addConfiguredRepository`),
  as an option of ours and not a requirement.
- **Made 2027-01-01,** in the plugin (`JopCopy`, `Updates`; `JopCopyTest` and `UpdatesTest`, on repositories made there): a popup
  with *Update it*, *Update jop-spinalhdl* in the project's menu, a page *Repository* in its properties, and the preference with its *Default*. Only
  for a project's own copy: the one in the preferences is for its owner to look after.
- **To do:** the entry in the Git plugin's view, if it is still wanted.
- **Done when** a copy that is behind is seen to be, and is updated, in a test with a repository of its own.

<a id="item-249"></a>

### Item 249 — A program does not say which design it is for, nor see that it is on another

**Opened 2026-12-31** (owner: the name of the board or preset in `Const.java`, "displayed in the console on start up").

- **Meant:**
  1. ~~`Const` has the preset's name with its switches, and the board's; the start prints them with the cores and the
     clock, before anything can go wrong.~~ 2026-12-31: `Const.MADE_FOR`, as in `JOP xc7k325tSmp on
     qmtech-xc7k325t, 2 cores, 100 MHz`; it was `Small boot`. `MadeForTest`, on every preset.
  2. That is what the PROGRAM was made for. Since [item 247](#item-247) the FPGA's design has a fingerprint, as the chip's user code, and
     `jop run` in a project compares: a board with another design gets the right one. Left is a program
     that comes some other way, an image by `download.py`, which cannot ask.
- **To be seen:** what the texts cost in the smallest images, a character being four bytes; which scripts
  read the start's lines; and what the number is made of, so that a change that does not matter is not one.
- **Done when** a program loaded into the wrong design says which two do not fit.

<a id="item-250"></a>

### Item 250 — The CYC5000's design misses its timing

**Found 2026-12-31** ([item 247](#item-247)): `cyc5000Serial`, 80 MHz, builds with a setup slack of -0.570 ns, by the board's own recipe
and by the common one alike. The build of 2026-12-10 that was still there had +0.137 ns, and nobody has built it since.

- **To be found:** which change did it. `cyc5000Smp`, at 2 cores, was not looked at. The README's table says +0.697 ns, of
  2026-12-10 as well.
- `jop run` does not load it: a design that misses its timing is refused.
- **Done when** it is in time, or its clock is one that it keeps.

<a id="item-241"></a>

### Item 241 — One Pico for the Kintex and the Wukong

**Opened 2026-12-30** (owner). **Waits for the board** (owner, the same day). `fpga-stack` 1.0 is ordered (EasyEDA, `~/boards/fpga-stack`;
frozen, a change is a 1.1). One Pico on it takes the place of the two boards' programmers:

| Connector | For | Pico |
|---|---|---|
| J5, J6 | JTAG of the Kintex and of the Wukong, each with a pin that senses the target's 3.3 V | TCK, TDO, TDI, TMS, sense: GP12-15 and 11; GP22, 26-28 and 21 |
| J1, J2 | two serial ports of the Kintex | GP0/1, GP4/5: the chip's own UARTs |
| J3, J4 | two serial ports of the Wukong | GP19/20, GP17/18: only by PIO |
| J7 | the Pico's own debug pins | |

**The aim** (owner): one Pico serves both FPGA boards. If that proves a problem, two boards, one
each. And two of them linked through their debug pins, so that each can reset and load the other.

**The link needs no other board.** J1 to J4 are signal, ground, signal, as J7 is (SWCLK, ground,
SWDIO), and every line is a plain resistor away from its GPIO: 330 ohm. So the firmware can make
one of them a debug probe, and a straight 3-wire cable goes from it to the other board's J7. By
reading; not tried. **But two serial ports on each FPGA board are wanted** (owner): the console,
and the debugger's. One Pico for both boards then has none left for the link; with one Pico each,
two are left.

**There already, in pico-usb-blaster,** on the A-E115FB's carrier:
- a CMSIS-DAP probe beside the JTAG port, in use (`src/cmsis_dap`);
- branch `dual-jtag`: two JTAG ports in one image, as two USB interfaces. Both worked, by Quartus
  and openFPGALoader. **Open there:** with one port under full load the other could read "TDO is
  stuck at 0" for some 50 s. Suspected: bytes left over from one session reach the next.

**Steps:**
1. The JTAG code of pico-dirtyJtag for two ports, each with its own buffers, so that neither waits
   for the other: a USB interface each. The test on the build machine first, with one port flooded.
2. Two serial ports by PIO at 2 Mbaud, beside the two UARTs. The chip has eight PIO state machines:
   two for JTAG, four for these, one for the debug probe.
3. openFPGALoader takes the first interface always: a choice of port (local patch, as the choice of
   device was), and the lab's settings with it.
4. The debug probe on a serial connector that is free, from pico-usb-blaster.
5. The sense pins: no JTAG into a board without power, and `probe.py` says which has it.
6. On the hardware: both ports loaded at once, all serial ports at once, then
   [item 226](#item-226)'s night, with the Pico 2 W that comes free.

<a id="item-237"></a>

### Item 237 — The QMTECH XC7K325T development board

**Opened 2026-12-29** (owner). It has a Pico of its own since 2026-12-30 (on the
Wukong's the day before): JTAG, and the console on PMOD header J11. [Its document](boards/qmtech-xc7k325t-board.md)
has the pins, the console and what is particular to it.

**Done 2026-12-29:** board, assembly, unit and probe; the preset `xc7k325tDdr3`, one core at
100 MHz, built with Vivado 2026.2 (the free Basic licence): 14,050 LUTs of 203,800, slack
+0.961 ns, 1.0 W by Vivado's estimate. DoAll 75 of 75, 234 MB of its DDR3 written and read back
three times, and 40 to 44 °C on the chip. The memory test found [item 236](#item-236).

**Open:**
1. ~~How many full cores.~~ **Twelve fit, and eight already fill the path to the memory**
   (below).
2. **Larger caches.** The L2 is measured (below). Still to do: what a real program gains, on
   several cores, from a larger L2; and the method cache's size (`mcache=`).
3. ~~The small heat sink.~~ It is enough: 51 °C at most with twelve cores at work.
4. `make temp` needs an openFPGALoader that reads the sensor on Kintex-7: one line, tried in a
   private build, not installed.

**Several cores, measured 2026-12-29 and 30.** Preset `xc7k325tSmp`, `make smp CORES=n`: every
core with all its compute units in hardware, four misses in flight, 100 MHz.

| Cores | L2 | LUTs | Block RAM | Slack | Hottest | `Scale` |
|---|---|---|---|---|---|---|
| 2 | 32 KB | 36,910 (18 %) | 33.5 | +0.485 ns | 45 °C | 863 |
| 4 | 32 KB | 67,451 (33 %) | 43.5 | +0.715 ns | 46 °C | 1,450 |
| 8 | 32 KB | 123,785 (61 %) | 63.5 | +0.334 ns | 48 °C | 2,156 |
| 8 | 128 KB | 123,810 (61 %) | 90.5 | +0.406 ns | 50 °C | 2,286 |
| 8 | 512 KB | 123,986 (61 %) | 209.5 | +0.402 ns | 52 °C | 3,605 |
| 12 | 32 KB | 185,008 (91 %) | 84 | +0.209 ns | 51 °C | 2,207 |
| 12 | 512 KB | 185,291 (91 %) | 230 | **-0.246 ns** | not run | not run |

`Scale` is in thousand accesses a second, all cores together. Each design that was run passed
`SmpGcTest`, DoAll 75 of 75, `XadcTest`, and the benchmarks' own sums.

**What the L2 is worth.** `ScaleL2`, all cores together, each core's data beside the next one's:

| Data in all | 8 cores, 32 KB | 8 cores, 128 KB | 8 cores, 512 KB | 12 cores, 32 KB |
|---|---|---|---|---|
| 8 KB (12 KB) | 3,568 | 3,568 | 3,568 | 3,564 |
| 32 KB (48 KB) | 3,536 | 3,568 | 3,568 | 1,980 |
| 128 KB (192 KB) | 1,816 to 1,864 | 3,552 | 3,568 | 1,860 |

- **It counts whether the data of all cores fits,** and then it is worth about twice.
- **`Scale` shows the best case:** its data is 512 KB, just what the largest L2 here holds. It is
  not what a program gains.
- **Some 3,570 is the most the shared path carries,** with every access found in the L2, for eight
  cores as for twelve. More cores help only programs that go to the memory less.
- **Data at equal distances collides.** The L2 has four ways, and the cores' 64 KB buffers lie one
  after another: with eight cores even 1 KB each ran at 2,400 in 32 KB and 128 KB. `ScaleL2`
  measured only that until 2026-12-30; now it does both. Those figures move by up to a quarter
  from run to run.

<a id="item-231"></a>

### Item 231 — jop-eclipse, cut down to what stock Eclipse cannot do

**Opened 2026-12-28** (owner), from step 5.8 of [item 224](#item-224). The repository is
`github.com/peteryates1/jop-eclipse`, some 16,000 lines and 222 tests, last changed in February 2026.
- **What went stale:** its own list of boards and devices, the Java 6 build, synthesis, and
  version 1.0 of the debug protocol. The `jop` command and the Makefiles do these now, so
  they go.
- **What it would be:** a wizard that does what `jop eclipse` does; a page that shows a
  project's platform and changes it; the microcode editor and its simulator, held against
  today's `jvm.asm`. It calls the `jop` command and keeps no facts of its own.
- **What it is to do** (owner, 2026-12-30): everything from Eclipse, no `make` by hand. A JOP
  project picks a preset, or an FPGA board and a set-up of its own; from there its simulator is
  made, and code is run, debugged and tested on it. The simulated machine has stand-ins for the
  devices, Ethernet and VGA among them, and its serial port is a Linux pseudo-terminal, so that a
  terminal in Eclipse, or PuTTY beside it, connects to it as to a board.
  **Run and Debug make what is needed,** as the build of the project's JOP nature: the program's
  image when its Java has changed, the simulator when the project's settings have.
- **How** (proposed): the plugin only calls the `jop` command, so all of it works without Eclipse
  too. A project has one file with its preset or board and its changed settings; presets are
  such files already. The page for a set-up of one's own is made from `ConfigToml`'s
  description of every setting. A design of one's own needs this repository and sbt; with a
  platform's folder alone the design is given, and the folder can carry its `jop-model`.
  | Device of the model | Stands in for it |
  |---|---|
  | UART, and the debugger's line | a pseudo-terminal each; `jop run --port` then works on it as on a board |
  | SD card | an image file |
  | GPIO, LEDs, buttons, XADC | values shown and set |
  | Ethernet | the computer's network, by a TAP device or a socket |
  | VGA | a window; at two million cycles a second about one picture a second |
- **Order** (owner, 2026-12-30). Done: the UART, the project file and its commands
  ([the guide](programmers-guide.md#a-project-for-a-design-of-this-repository)), the wizard, the page
  and the launches. a design of the project's
  own, begun from a preset (`jop design`), and [the guide](getting-started-eclipse.md). To do:
  1. the deeper settings of the design file on the page; the switches and the devices are there since
  2026-12-31 (`jop settings`, `SwitchSettings`: a value is offered if the design resolves with it and
  has it; `with=<device>:<preset>`, `DevicesOverride`); ~~2. microcode~~ ([item 243](#item-243)); then, since
  2026-12-31, unit tests ([item 244](#item-244)) only the drivers a design has ([item 245](#item-245)), and the board's ports found ([item 246](#item-246));
  3. the FPGA's design built and
  loaded from Eclipse ([item 247](#item-247)); 4. the devices, one by one; 5. the plugin's tests on GitHub, and in 4.42.
- **Steps:**
  1. ~~Build what is there and run its tests.~~ Done 2026-12-30, Maven 3.9.9 in a copy. A clone does
     not build: it needs a `jopsim.jar` that is not in the repository, and an `icons` folder that
     was empty and so was never kept. With today's jar and without the folder: 344 tests, 324
     pass, 15 are skipped, and 5 fail, all of its target for the old JopSim, which goes.
  2. The microcode part. ~~The editor against today's `jvm.asm`~~: done 2026-12-30, its
     instructions are held to `Instruction.java` by a test.
     **To run microcode, the hardware's description in simulation** (owner, 2026-12-30), not the
     plugin's own simulator, which does nothing for arrays, fields and `sthw` and has no method
     cache. That one stays until it is seen how the other does.

     | One core with the debugger's part, on block RAM, running DoAll | Cycles a second |
     |---|---|
     | SpinalSim, looking at the pins every cycle, as `JopDebugSim` does | 138,000 |
     | SpinalSim, not looking | 1,190,000 |
     | **The same Verilator model in a C++ program, looking every cycle** | **1,985,000** |
     | A board | 100,000,000 |

     **Made 2026-12-30:** `make -C java model JOP_PRESET=<preset>` writes
     `build/<config>/model/jop-model`, in 20 s: the preset's cores, caches, compute units and
     microcode on block RAM. DoAll on it is 75 of 75, 48 million cycles in 21 s. `jop debug` takes it
     for its simulator (`JOP_SIMULATOR`), and all of `check-debug.py --model` passes with one core
     (`xc7k325tDdr3`) and two (`wukongSdrSmp cores=2 mhz=75`). JopSim does DoAll in 1.3 s; it stays
     the quick one, and `check-debug-steps.py` holds it to the RTL. **Its serial ports, the same day:**
     `--console` and `--debug-line` are pseudo-terminals, and with `--board` it is a board to
     `jop run --port` and `jop debug`: DoAll 75 of 75, and all of `check-debug.py` over the two
     ports. What is typed in a terminal is the program's input. **To do:** the plugin steps
     microinstructions on it; CI; the other devices.
  3. ~~What goes, goes~~: 18,000 lines, 2026-12-30, on the branch `jop-command`.
  4. ~~The wizard and the page.~~ 2026-12-30. A new JOP project is a name and a preset; its builder is
     `jop make`, a mistake in `jop.toml` is a problem at its line, and the page changes that file.
  5. ~~Run and debug~~, 2026-12-30: in the simulator, on the simulated design and on the board, by
     `jop`. `JopProjectTest` does all of it in Eclipse's windows (2025-12), 62 tests in all, on the
     Kintex too (`JOP_BOARD`). It found three faults of `jop`'s: no Altera preset could be simulated as
     a design (`JopModelTest`); `cores=99` was not refused without Verilator (`PresetSwitchesTest`);
     and a terminal that came late to `jop model --console`, or read slowly, missed the output
     (`check-project.py`): the program begins when a terminal has opened the port.
  6. The same in the newest Eclipse: 4.42 needs a Java 25 JDK for its tests; the plugin loads there.
     The repository's own CI, with a jop-spinalhdl beside it.
- **Later, if wanted:** debugging microcode on a board. The design's part for it is
  `DebugConfig(microcode = true)`, the messages are in 1.1
  ([the table](architecture/serial-remote-debug.md#the-debug-protocol-version-11)).
- **Done when** someone with the plugin and this repository makes a project by the wizard, runs and debugs it, and edits microcode, each shown by a test in Eclipse.

<a id="item-221"></a>

### Item 221 — A device that writes memory by itself is unsafe

**Opened 2026-12-26** (owner, from the review of the platform plan's gaps,
[item 220](#item-220)). A DMA device needs two things from the core that no
device can provide:
- **An array that stays where it is.** The collector moves arrays, and Java
  reaches one through its handle. An address handed to a device can be stale
  before the transfer ends, and the device then writes into whatever lives
  there.
- **A write the caches see.** A device's write goes to memory past the array
  and object caches, so a core can go on reading the old value.

**Today nothing breaks:** the VGA's DMA is the one such device, and it only
reads. It takes a raw address, though, so its framebuffer must not be a Java
array the collector may move; that is to be checked too.
- **Ways out:** memory that never moves (`Memory.getImmortal`), a pin flag the
  collector respects, or a copy through a fixed buffer; and invalidation by
  the driver, or DMA writes joining the snoop bus the cores already use.
- **Done when** a test device writes into a buffer while the collector runs and
  the caches hold it, and every read is right, in simulation and on a board.
- **Until then** no device type that writes memory is added.

<a id="item-222"></a>

### Item 222 — Upgrade SpinalHDL from 1.12.2

**Opened 2026-12-26** (owner). JOP, the hardware layer and the Atari 800 build
on SpinalHDL 1.12.2 (April 2025); 1.15.0 is out.
- **Why:** the RISC-V system pins VexiiRiscv at the last commit that fits
  1.12.2 ([item 220](#item-220)); its tree has moved 644 SpinalHDL commits
  past that. Faults worked around here may be fixed there.
- **The cost:** the generated Verilog of every design can change, so identical
  RTL cannot guard it. It needs the simulations, the formal proofs, timing on
  the tight builds, and the boards.
- **When:** it waited for item 220, so that one thing changed at a time; that
  closed 2026-12-26.
- **First step:** build with the newest release and count what differs, the
  normalised RTL included.

### Performance

<a id="item-4"></a>

### Item 4 — Copy phase — 79-82% of the minor pause and the dominant remaining term

**Copy phase — 79-82% of the minor pause** and the dominant remaining term.
Latency-bound, not clock-bound: 132 cycles/handle at 75 MHz against 162 at
100 MHz. The handle table is 2 MB against a 32 KB cache and a handle is
exactly one 256-bit line, so ~6400 compulsory misses to find ~66 survivors.
Plan in [gc/copy-phase-redesign.md](gc/copy-phase-redesign.md). The 5-8x
estimate is **asserted from transaction counts, not measured**.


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


<a id="item-7"></a>

### Item 7 — Root-scan floor: 2.2 / 4.7 / 8.5 ms across SDR / DDR3 / DDR2

**Root-scan floor: 2.2 / 4.7 / 8.5 ms** across SDR / DDR3 / DDR2. Tracks
memory latency, not clock (the SDR and DDR3 boards are both 100 MHz yet
differ 2.1x), so it will grow again on slower memory.

### Hardware / infrastructure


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

<a id="item-42"></a>

### Item 42 — Secondary-hit merging is not implemented — a request to a line being filled replays

**Secondary hits replay rather than attach.** A request to a line
already being filled is bounced back through `IDLE` instead of joining the
MSHR that is already fetching it. Deliberate: the one-in-flight-miss-per-set
rule makes merging an optimisation rather than a correctness requirement, and
leaving it out kept the first implementation tractable. Pure throughput, no
correctness impact.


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

**Current state (2026-12-24): both inliners are ON by default
(`INLINE=general`, the owner's decision) -- the simple one, then step 4's
general one, at 48 bytes. `INLINE=simple` links with the simple one alone,
`INLINE=` with neither.** Inlining is the third remedy of three; the other
two (below) are RTL work, not begun.
- **Step 4, `INLINE=general`:** jcopter's `InlineOptimizer` transformation
  with a static selection; callees up to `INLINE_MAXSIZE` bytes (48).
  - **On the EP4CGX150:** over simple, Kfl +10.5 %, UdpIp +1.5 %, Lift +2 %
    (over no inlining: +16.5 / +3.4 / +19.7 %), image +7 %.
  - **Checks:** every CI job passes with it on. CI now runs DoAll with the
    simple inliner alone as well.
  - **GeneralInlineTest:** proved red by five planted defects.
  - **On every primary board** (owner: other boards before deciding): DoAll
    70 of 70 twice on all six presets. NetTest got a lease everywhere except
    the Wukong, where 5 of 7 runs linked at 100M, which its GMII MAC cannot
    carry. The inliner had only lengthened a driver wait by about a fifth.
    The driver is fixed ([item 214](#item-214)): with the general inliner,
    the Wukong now links at 1000M with a lease in every run.
  - **On an SMP build** (`wukongDdr3Smp 8`): SmpGcTest `SMPGC OK` twice, all 8
    cores, every round `lost 0 haltLeak 0`, `verified 192 errors 0`; DoAll 70
    of 70 twice.
  - **A null check correct on JOP (2026-12-25):** callees that need one are
    inlined with `dup; ifnonnull; invokestatic JVMHelp.nullPoint()`, which
    throws the microcode's own NullPointerException; jcopter's `athrow` of
    null catches nothing typed on JOP. Over the general inliner without it:
    UdpIp +7.6 %, Kfl +0.2 %, Lift +0.5 %, image +2.4 % (EP4CGX150).
    NullCheckInlineTest, DoAll's 71st, is red under nine planted defects;
    `check-inline-nullcheck.sh` keeps its callees inlined. With item 217's
    link watch, on every primary board and `wukongDdr3Smp 8`: DoAll 71 of 71
    twice, SmpGcTest twice, and a NetTest lease on all six Ethernet presets.
- **Default on:** `INLINE ?= general` in `java/config.mk` since 2026-12-24
  (simple from earlier the same day). `CallCost` and `jbe.micro` are excluded
  from both inliners (`NO_INLINE`), held so by `check-inline-exclusions.sh`. A line-number nondeterminism the inliner
  exposed is fixed (`MethodCode`); CI now relinks DoAll under another hash
  mode (`check-linker-ab.sh HASH_ONLY=1`).
- **Five faults found and fixed on 2026-12-24, each with a test (journal):**
  - a try range ending at an inlined call;
  - BCEL 6's orphaned line entries;
  - two in jcopter's null checks;
  - code reading the running method's constant pool or stack registers
    (hardware-object factories) moved into another class.
- **Stages 1-3:** jcopter's `SimpleInliner` ported and made correct on JOP
  (`InlineTest`); on the EP4CGX150 Kfl +5.5 %, UdpIp +1.8 %, Lift +17.2 %.
- **JopSim under-counts calls about 4x** (`JopInstr` charges an invoke 30
  cycles). Stage 1's JopSim figures (-2.3 / -1.0 / -5.1 %) understate the
  gain about three times; use the board's.

Plan below the measurements.

**Measured 2026-12-20.** A static call and
return is **118.7 cycles** on SDR at 100 MHz -- `CallCostSim sdr` and the Wukong
board (`wukongSdram perf`) agree to 0.1 cycle -- of which **86 are microcode
execution (72 %)**, 28.7 simple-read stalls (24 %), 3.9 method-cache lookup;
virtual 153.5, interface 182.1. On BRAM 95, which is the microcode's 94
microinstructions: ~57 bookkeeping (13 decoding args/locals/cp bit fields, 17
sp/vp arithmetic), ~28 the four reads and their waits.

The remedies against the numbers:

- **Inlining in JOPizer** (software only, removes the whole call): monomorphic
  callees of 8 words or less are ~10 % of Kfl's cycles and ~15 % of UdpIp's and
  Lift's (JopSim `-Dcallstat`); 11 of UdpIp's 15 such calls are virtual and need
  devirtualising first.
- **A hardware call/return sequencer**: the ~57 bookkeeping cycles of every call,
  roughly 15-22 % on the three benchmarks; the largest RTL job.
- **On-chip method tables and constant pool**: the 24-28 % that is reads, on
  SDR; more on DDR2/DDR3, not yet measured there.

**The plan (2026-12-23): port the original JOP's inliner.** The original JOP
optimiser, jcopter (Stefan Hepp, 2011, GPL-3.0), has `SimpleInliner`. It is
written against the same `com.jopdesign.common` model PreLinker uses here,
which is unchanged apart from item 213's BCEL 6 edits. Its scope:
- getters, wrappers and stubs: at most five instructions and a return;
- no branches, no local stores, no exception handlers;
- only where the caller gets no larger, which suits JOP's method-size limit;
- class-hierarchy devirtualisation, sound because the application is closed.

1. Port it into PreLinker, OFF by default. Check: `check-linker-ab.sh` finds
   every image identical with it off. With it on, count the sites it inlines
   in the three loop benchmarks.
2. Turn it on for tests: the differentials, the JVM suite, and a new JVM test
   for what inlining must keep (a null receiver's exception, overridden
   methods, static and instance fields).
3. Measure Kfl, UdpIp and Lift in JopSim and on a board, then decide the
   default.
4. **Chosen 2026-12-24 (owner), done the same day, and the default from the
   same evening after every primary board and an 8-core SMP build:** a
   general inliner for callees with locals, branches and several calls (Kfl
   got half its potential from 1-3, UdpIp an eighth). It is jcopter's
   `InlineOptimizer` code transformation, with a static selection in place of
   its WCET-driven one, and it has passed the same three stages. The null
   check its UdpIp callees needed, correct on JOP, was added 2026-12-25.

**[Full journal →](status/item-179.md)**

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


<a id="item-178"></a>

### Item 178 — The JOP cluster carrier is not made yet: one mesh bitstream builds clean for all four sockets, and questions stay open before the spin

**Current state:** the carrier (four i9+ on one board, linked by a mesh) is not
made yet. One bitstream serves all four sockets, taking its straps and UART pins
from the PCB's tables, and builds clean in Vivado; the PCB netlist matches pin
plan v2, and each link's lines match in length to 1.1 mm. XDC fixes go back to
its designer; bank 16's VCCO, the speed grade, the ETH1 LED pins, the Ethernet
pairs' impedance and what the modules' flash holds stay open. **Deferred
2026-12-12 (owner): the board has to be built first.**

**[Full journal →](status/item-178.md)**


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


<a id="item-84"></a>

### Item 84 — No MAX1000 configuration is known to fit (OPEN)

The Arrow MAX1000 (10M08 + SDRAM) was this project's original target and is
wanted again: a **1- or 2-core configuration that fits**. Nothing currently
establishes that one does.

`max1000Sdram` exists -- single-core, 80 MHz, assembly `max1000` -- and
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
| Alchitry Au V2 (XC7A35T, DDR3) | on-board FT2232H (`alchitry`) | `make -C fpga/alchitry-au program` (openFPGALoader since 2026-11-03) |
| QMTECH XC7K325T development board (DDR3) | a Pico, pico-dirtyJtag (`xc7k325t`, since 2026-12-30) | `make -C fpga/qmtech-xc7k325t program`; console `xc7k325t-pico-1` at 2 Mbaud |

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
4-digit seven-segment) is fully pin-mapped (`boards/alchitry-io-v2.toml`) and in
an assembly, `alchitry-au-v2-io-v2` — but **no preset selects it**, so nothing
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
| XC7K325T | `make -C fpga/qmtech-xc7k325t program` | `make -C fpga/qmtech-xc7k325t download` |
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
