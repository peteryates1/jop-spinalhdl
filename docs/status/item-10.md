# Item 10 — ~~pico-usb-blaster protocol bug — Quartus handshake does not work~~ — FIXED

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 10](../current-status.md#item-10).


> **Closed 2026-08-31.** It does work: `598c1a0` records a full
> `jop_sdram.sof` configuring the EP4CGX150 in 43 s through this cable, with
> Quartus reporting "Configuration succeeded". The remaining problem is
> reliability, not protocol — see [item 100](../current-status.md#item-100).

**pico-usb-blaster protocol bug** — low-level shift works (IDCODE reads
correctly), so the fault is in byte-shift-mode or response framing. Lower
priority now the level shifter is understood as the real blocker.
