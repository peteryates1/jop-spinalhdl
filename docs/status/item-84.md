# Item 84 — ~~No MAX1000 configuration fits the 10M08~~ — CLOSED 2027-01-02: `max1000Small` fits and works

Its entry in the index is [item 84](../current-status.md#item-84).

> **Guard:** the nightly build of its design, whose fitter fails if it outgrows the part; `test_max10_sram_svf.py`

**2027-01-02: `max1000Small` fits and works.** One core at 70 MHz in 6,678 of the 10M08's 8,064
logic elements (83 %), 26 of 42 M9K, timing met by +0.978 ns (setup) and +0.099 ns (hold).
`max1000Sdram`, every option at its default, needs 133 %.

| | `max1000Sdram` | `max1000Small` |
|---|---|---|
| Object cache, array cache | 16 entries each | none |
| Method cache | 8 KB in 64 blocks | 8 KB in 32 blocks |
| `idiv`, `irem` | Java | the divider |
| Other arithmetic | `imul`, `ladd` and their like in microcode; `lmul`, float, double in Java | the same |
| Card table (the generational collector) | none | 4 KB, 64-word cards |
| Stack on the chip | 512 words | 512 words |
| Clock | 80 MHz | 70 MHz |

## Where the logic went

Quartus's table by entity, `max1000Sdram` after synthesis (LUTs, registers):

| Part | LUTs | Registers |
|---|---|---|
| Method cache, 64 blocks | 2,729 | 1,296 |
| Memory controller's own | 1,384 | 571 |
| Object cache | 1,186 | 712 |
| Stack stage, with the shifter | 894 | 186 |
| Array cache | 757 | 891 |
| SDRAM controller and its FIFOs | 597 | 572 |
| Bytecode fetch, 241 of it the jump table | 435 | 125 |
| `Sys` | 236 | 127 |
| UART | 227 | 158 |
| Microcode fetch and decode | 211 | 83 |
| `UartResetEscape` | 116 | 61 |
| Compute units: none are built | 4 | 3 |

A design of one core has no lock unit: neither CmpSync nor Ihlu is in the table.

## What each step is worth

Each is a whole Quartus 25.1 build, at 80 MHz but for the last three. Slack is the worst setup slack.

| Step | Logic elements | Change | M9K | Slack, ns |
|---|---|---|---|---|
| `max1000Sdram` | 10,698 (133 %) | | 20 | does not fit |
| Without object and array cache | 6,944 (86 %) | -3,754 | 18 | -0.571 |
| ... method cache 8 KB in 32 blocks: **the base of the rest** | 5,503 (68 %) | -1,441 | 18 | -0.559 |
| base, 4 KB in 32 blocks | 5,551 | +48 | 14 | -0.440 |
| base, 4 KB in 16 blocks | 4,839 (60 %) | -664 | 14 | -0.264 |
| base, 2 KB in 16 blocks | 4,783 (59 %) | -720 | 12 | -0.142 |
| base, with the divider | 6,153 | +650 | 18 | -0.680 |
| base, with the divider and a multiplier (`useDspMul`) | 6,805 | +1,302 | 18 | -0.329 |
| base, with the card table, 4 KB | 5,981 | +478 | 26 | -1.022 |
| base, with the object cache | 6,875 | +1,372 | 19 | -0.296 |
| base, with the array cache | 6,846 | +1,343 | 19 | -0.910 |
| base, `hasBackendFill` | 5,696 | +193 | 18 | -0.595 |
| **`max1000Small`**: divider, card table, 70 MHz | **6,678 (83 %)** | +1,175 | 26 | **+0.978** |
| ... 16 KB in 32 blocks | 6,694 | +1,191 | 34 | +0.376 |
| ... 8 KB in 16 blocks, with the object cache | 7,349 (91 %) | +1,846 | 27 | +0.557 |

- The change of the first step is against a build that the fitter gave up, so it is larger than
  the two caches are when each is added to a core that fits (2,715 together).
- **Blocks cost logic, bytes do not.** The method cache is 2,742 LUTs at 64 blocks, 1,293 at 32, 605 at 16.
- No configuration met 80 MHz as Quartus builds it here. Neither its settings for area nor for speed were
  tried, nor other seeds: there was no need.
- The microcode ROM and the stack RAM with its first contents work: `SINGLE IMAGE WITH ERAM` and the LPM
  memories are right for the part.
- `useDspMul` still builds the integer unit's own multiplier, some 440 LUTs, which then only
  `lmul` in microcode would use. Not changed here.

## Tests

In simulation (`run-tested-core.sh`, on block RAM): DoAll 75 of 75 on this core; also on the one with no
divider and no card table, and on the one with `useDspMul`, the divider and the card table.

On the board, all with `timing=MET`:

| Program | |
|---|---|
| JvmTests/DoAll | 75 of 75, three runs of three |
| Small/GcStressTest, 300 s | 503,127 rounds, the free floor steady at 5,364,888 bytes |
| Small/GcTenureDrift | `TENURE DRIFT RECOVERED`, 32 minor collections |
| Small/MemSoak | `MEM OK`: three passes of 4.4 MB, no word wrong |

## What it costs in speed

JbeBench, on the board. The full core is the Wukong's on SDR at 100 MHz
([performance outlook](../analysis/performance-outlook.md)), an older measurement on another board.

| | Kfl | UdpIp | Lift |
|---|---|---|---|
| `max1000Small`, a second | 10,563 | 3,276 | 6,136 |
| cycles an iteration | 6,627 | 21,367 | 11,408 |
| full core, cycles an iteration | 6,128 | 14,296 | 5,545 |
| 16 blocks and the object cache instead, a second | 10,563 | 3,608 | 10,778 |

The last row is the better one for programs that use objects, and passes DoAll on the board (one run), but
fills 91 %. `max1000Small` is the one with room to spare.

## Loading it: Quartus's file writes the flash

`make -C fpga/design` could not finish for this board: it converts to `.rbf`, and a MAX 10 has none. What
`quartus_cpf` makes of a `.sof` is an `.svf`, **and that one enables in-system programming, erases the
DSM bits and programs the ICB in the chip's flash** before it configures the SRAM.
`fpga/scripts/max10_sram_svf.py` keeps the SRAM's part alone, and refuses to write a file with any other
instruction. The board's flash has not been written; after a power cycle it has its old design.

The same recipe also failed at its last line for a switch with a slash in it (`mcache=12/5`).

Guards: `test_max10_sram_svf.py` and `test_hw_verify.py` in `make check-build`; `check-design-flow.sh`;
`div-no-caches-small` in `tested.toml`, which CI runs every night. That it still fits is checked by nothing
but a build with Quartus.

## Open

- Starting from the chip's own flash.
- Two cores. By estimate, not by a build: the smallest here is 4,783 logic elements, some 3,800 of them the
  core with its UART, so two with the one SDRAM controller and the lock unit come to more than the part has.

## As it was opened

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
