# Item 148 — ~~The DDR2 board is off, and its blaster is what failed~~ — BACK 2026-10-12 on the Terasic blaster

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 148](../current-status.md#item-148).


> **BACK 2026-10-12.** The Terasic blaster moved from the EP4CGX150 (which has
> no cable now) to the A-E115FB, and `ae115fbDdr2Eth` passes **DoAll 68/68**:
> DDR2 has hardware coverage again, on a bitstream built at HEAD after a month
> of changes, including the I/O-read re-latch removal (item 68). The same
> build brought up the bottom board's Ethernet at 1 Gb/s
> (`docs/peripherals/networking.md`). Its console CH340 is "USB2.0-Serial" as
> before. The Pico `e6616408` is still dead, so [item 100](../current-status.md#item-100)'s
> experiment stays blocked.

The level-shifted Pico blaster `e6616408` stopped working, and the **A-E115FB
EP4CE115 + 1 GB DDR2 was powered off** as a result (user, 2026-09-07). This is a
decision, not an open fault on the board.

**What it costs: DDR2 has no hardware coverage.** The A-E115FB is the only DDR2
board. Anything touching `CacheToDdr2Adapter`, `ae115fbDdr2` or the DDR2 path is
**simulation-only** until it returns. That is not a theoretical gap —
`CacheToDdr2Adapter` has already produced **two** defects that only hardware or
an ordering-faithful model catches: it never responded to writes at all (the
first dirty eviction deadlocked `LruCacheCore`), and later it acked writes at
**accept** time, which corrupts silently once misses overlap. `CacheToDdr2AdapterSim`
missed the first because it drives the adapter alone; a uniform-latency backend
model cannot find the second by construction.

Report hardware results accordingly: **"3/3 primary boards pass" covers SDR,
32-bit SDRAM and DDR3, not DDR2.**

**It also blocks [item 100](../current-status.md#item-100).** That item's remaining question is a
confound — the 2026-08-31 swap changed the cable *and* re-seated both plugs, and
the resolution was to put the Pico back on the EP4CGX150 and see whether 3/10
returned. That experiment needs a working Pico blaster. It cannot be run.

**Gotcha — the failure looks exactly like a fault worth chasing.** Cable
enumerates, `--assert-device` reports "no device in 10 attempts, TDO came back
empty", `--health` shows the port re-enumerating, and the CH340 console opens
cleanly and returns nothing. Every one of those also describes a real dead
cable, so the diagnosis runs to completion before arriving at a state that was
already known and intended. `jtag_probe_map`'s registry entry now says so at the
point of use.

**Open.** Closing it needs either a working blaster on that board (a replacement
Pico, or the Terasic moved back, which then costs the EP4CGX150 its cable) or a
second DDR2 target.
