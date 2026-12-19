# Item 43 — ~~Colorlight i5 SDRAM stage is silent~~ — FALSE ALARM, retracted same day

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 43](../current-status.md#item-43).


**Retracted 2026-08-18, hours after being raised.** The i5 SDRAM stage is fine.
It builds (49.65 MHz PASS at 40), programs, boots, and runs both benchmarks:

| | |
|---|---|
| `jbe.DoApp` | Kfl **5580**, UdpIp **2547**, Lift **7713** 1/s at 40 MHz |
| `jbe.Scale` | **287 kacc/s** single core, `CHECK 1645838336` — the same value every other board produces |

**How the false alarm happened, because it is worth not repeating.** The test
sequence was: program, run a download, download fails, then listen raw at a
sweep of bauds — silence at every one. But **the failed download had already
consumed the ready handshake**, which is precisely the trap documented the same
morning in `fpga/scripts/run_bench` and the Wukong board notes: *a previous
download attempt makes a live board look completely silent.* Reprogramming and
listening immediately gives a clean `0xAA` stream.

The download failure underneath it was mundane and also mine: `download.py`
output is block-buffered when piped, so `timeout` killed it and discarded the
buffer, producing no diagnostics at all. `fpga/scripts/run_bench` now runs it
with `python3 -u`.

**Two lessons, both already written down and both ignored in the moment:**

- **Order matters when diagnosing a silent board.** Reprogram immediately before
  listening, or the handshake state confounds the measurement. Writing the trap
  into a script does not help if the debugging is done by hand around it.
- **Silence versus garbage is a real discriminator** — and it only means what it
  is supposed to mean if the board has not been disturbed first.
