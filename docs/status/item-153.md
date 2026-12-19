# Item 153 — ~~the Alchitry Au's tracked XDC has no create_clock~~ — CLOSED 2026-12-09: the JOP flow takes the generated XDC, which clocks clk

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 153](../current-status.md#item-153).


Found 2026-09-10 while closing [item 149](../current-status.md#item-149)'s gaps.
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
refused the board and nobody ever programmed it ([item 156](../current-status.md#item-156)). An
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
  2026-09-11 "MET +0.358" no longer holds. Filed as [item 203](../current-status.md#item-203).

Guard: `check-generated-deps.sh` and `BoardClockDomainTest`. Both were red on
86463914.

- `check-generated-deps.sh` fails if `alchitry-au:project` reads the tracked
  file.
- `BoardClockDomainTest` requires every Xilinx preset's XDC to create its
  board clock, auSerial's on `clk`.
