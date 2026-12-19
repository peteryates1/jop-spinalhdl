# Item 159 — ~~The generated SDR XDC declares no asynchronous clock groups~~ — CLOSED 2026-12-09: generated for every Xilinx design, from the board clock alone

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 159](../current-status.md#item-159).


**Found 2026-09-23 while lowering the Wukong SMP SDR clock to close timing
([item 31](../current-status.md#item-31)), and it is a measurement-integrity defect rather than a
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

**This is [item 153](../current-status.md#item-153) one board over**: a timing result that looks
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
  **`jop-sdram-build` READS IT since 2026-10-03** ([item 162](../current-status.md#item-162)): its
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
