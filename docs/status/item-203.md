# Item 203 — ~~the Alchitry Au (`auSerial`) misses timing inside the core~~ — CLOSED 2026-12-09: its flow now runs the closure directives; six of six runs meet

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 203](../current-status.md#item-203).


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
