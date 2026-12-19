# Item 107 — ~~`alchitry-au`'s bitstream has no prerequisite on its project~~ — CLOSED 2026-12-08: every board's `all` builds in dependency order

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 107](../current-status.md#item-107).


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
