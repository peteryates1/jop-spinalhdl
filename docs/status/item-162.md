# Item 162 — ~~the stack cache's spill-region detection is the Wukong DDR3's critical path~~ — CLOSED 2026-10-03, the Wukong SDR closes timing at 100 MHz

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 162](../current-status.md#item-162).


**CLOSED 2026-10-03 — the cheap option, decided.** The DDR3 boards' ~0.1 ns is
ACCEPTED; the restructure that would buy real margin is
[item 163](../current-status.md#item-163), optional. The Wukong SDR, the one build actually failing:

- **80 MHz was tried first and does not run.** The first 80 MHz build reported
  WNS -3.616 ns — every failing path a debug crossing to the 50 MHz `sys_clk`
  that the single-core flow never constrained ([item 159](../current-status.md#item-159); it read
  `wukong_sdr_cdc.xdc` only in the SMP flow). With the constraint: MET
  +0.282 ns. On hardware: the download checksums, and the program never prints
  a line, on both clean attempts (a third captured nothing either way). The SDRAM interface has only ever run at 100 MHz
  with its -3.0 ns clock lead: [item 164](../current-status.md#item-164).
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
Reverted from `main`; the local branch `item162-per-source-residency` that held it was deleted 2026-12-12, superseded by [item 163](../current-status.md#item-163)'s step 3 (60a66279).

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
