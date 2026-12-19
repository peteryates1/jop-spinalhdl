# Item 3 — ~~Sixteen presets still run classic GC. Safe but slow~~ — CLOSED 2026-12-13: every preset builds a card table or says why not

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 3](../current-status.md#item-3).


> **2026-12-13: every preset has a card table or a named exemption**
> (c2bcec3a, cac6d023). The count was 13, not sixteen. Nine were omissions
> and are generational now: `ep4cgx150Bram`, `ep4cgx150BramGc`,
> `ep4cgx150BramSerial`, `wukongBram`, `auSerial`, `wukongAuMatch`,
> `xc7a100tDbFull`, and `wukongSdrAllCu` / `wukongSmpMinimal` (both rebuilt
> their core config from a bare default and dropped their base's card table).
> Four stay classic by design, each with its reason in the test: `minimum`
> (the sizing floor), `max1000Sdram` (already over the 10M08, item 84),
> `ep4ce6Sdram` (a retired fit study), `colorlightI5Bram` (EBR-bound stage-1;
> the i5's generational build is `colorlightI5Sdram` -- owner's decision).
> Guard: `GenerationalGcPresetTest` (red on HEAD naming exactly the nine).
> Sims: `wukongBram` generational, DoAll 68/68; the tightest builds
> (`ep4cgx150Bram`, `auSerial`) still meet timing. **On the board so far:**
> `xc7a100tDbFull` -- `GC: generational, 512-word cards`, DoAll 68/68 x2,
> GcPauseTest `corrupt 0`, `MAJOR OK`.
>
> **CLOSED 2026-12-13 -- on the boards** (`hw_verify`, timing MET each):
>
> | preset | board | timing | DoAll | boot | GcPauseTest |
> |---|---|---|---|---|---|
> | `xc7a100tDbFull` | XC7A100T + DB V5 | +0.279 ns | 68/68 x2 | `generational, 512-word cards` | `MAJOR OK`, `corrupt 0` |
> | `wukongSdrAllCu` | Wukong SDR | +0.310 ns | 68/68 x2 | `generational, 32-word cards` | `MAJOR OK` |
> | `auSerial` | Alchitry Au | +0.301 ns | 68/68 x2 | `generational, 512-word cards` | `MAJOR OK`, `corrupt 0` |
> | `wukongBram` | Wukong, BRAM | +0.894 ns | -- (embedded HelloWorld, runs) | not captured: printed before the monitor attaches; the sim shows `generational, 4-word cards` | -- |
>
> Not run on a board: `wukongAuMatch` and `wukongSmpMinimal` (the same card-table
> geometry as the verified DDR3 presets).
>
> **2026-12-18, the EP4CGX150 back:** all three BRAM presets build (timing MET,
> worst +0.107 / +0.121 / +0.113 ns) and run. `ep4cgx150BramSerial`:
> `GC: generational, 4-word cards`, GcTenureDrift `TENURE DRIFT RECOVERED`.
> `ep4cgx150Bram` and `ep4cgx150BramGc` (embedded HelloWorld) print Hello World
> continuously; their boot lines print within moments of configuration and a
> console opened before programming catches them only sometimes -- a pre-item-3
> control build (ecc137ce) showed them once and then not twice, the same as the
> card-table builds -- and JopSim prints `GC: generational, 4-word cards` for the
> embedded image. A first capture of `ep4cgx150Bram` read as a steady garbage
> pattern; the same bitstream recaptured gave clean `Hello World!` bytes, so
> that was the capture, not the design. **Seen in passing:** `wukongSdrAllCu`'s console
> garbled one line -- `retained before 64, after 64, cotrup 0` for `corrupt 0`
> (`MAJOR OK` prints only when the count is 0, so the collector was clean) --
> bytes dropped or reordered on the serial link of this preset; not chased.

**Sixteen presets still run classic GC.** Safe but slow. The cause is a
missing `hasCardTable` in each preset, NOT the old SMP guard -- that is gone
(item 1), so `GC.init` now selects generational on any preset that has a card
table, at any core count. `hasCardTable` is one line each and the boot line
confirms it took effect.
~~The Wukong presets are elaboration-verified only~~ — **confirmed on
hardware 2026-08-07**: a Wukong was attached for the first time and
`wukongFull` boots `GC: generational, 512-word cards`. The sixteen other
presets remain unverified.
