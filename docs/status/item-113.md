# Item 113 — ~~`cold-check` covers 3 boards of 12~~ — CLOSED 2026-12-09: every primary board, up to the vendor tool

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 113](../current-status.md#item-113).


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
