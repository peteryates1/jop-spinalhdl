# Item 125 — ~~`run_bench` hardcodes the baud per board and can address the wrong board~~ — CLOSED 2026-12-08: it takes a preset and derives everything from the build

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 125](../current-status.md#item-125).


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
    `console.mk` ([item 126](../current-status.md#item-126));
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
