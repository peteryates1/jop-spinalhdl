# Item 15 — ~~`GcPauseTest` on the Wukong boards — never run — DONE~~

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 15](../current-status.md#item-15).


~~**`GcPauseTest` on the Wukong boards** — never run~~ — **DONE
2026-08-07.** Wukong XC7A100T + DDR3, `wukongFull` at 100 MHz: minor pause
**worst 11.840 ms / mean 11.813** over 63 collections, sweep 1624
ns/handle, copy **87%** of the pause (the other boards are 79-82%), major
`MAJOR OK` with retained 64/64 and `corrupt 0`, free 262 MB.
`GcMajorPauseTest` at 36k live: **681.2 ms**, the best of the four boards
measured — sort never runs. (The CYC5000 was measured too — see item 24.)
The A-E115FB DDR2, 2026-10-12: **779.0 ms** at 36k live (mark 447.1, compact
330.3), linear from 223.2 ms at 6k, corrupt 0.
