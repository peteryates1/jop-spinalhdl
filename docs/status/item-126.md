# Item 126 — ~~the baud derivation is never exercised by its own guard~~ — CLOSED 2026-12-08: the derivation is one script, held to every preset and every board's flow

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 126](../current-status.md#item-126).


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
now that both are guarded; reachable through `run_bench` ([item 125](../current-status.md#item-125))
and by hand.

**Closed 2026-12-08 — the derivation is one script, and both halves of it are
tested.**

- **`fpga/scripts/summary_baud <cfg dir> [system]`** replaces
  `console.mk`'s inline grep/head/awk, and `run_bench`
  ([item 125](../current-status.md#item-125)) calls it too.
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
