# Item 9 — ~~Pico USB-Blaster needs a level shifter~~ — BUILT, then REGRESSED

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 9](../current-status.md#item-9).


> **Status 2026-08-31.** The level shifter exists and worked: the
> `pico-usb-debug-jtag` carrier (SN74LVC1T45 per signal, referenced to the
> target's VTREF on header pin 4) configured a 4.93 MB `jop_sdram.sof` on the
> EP4CGX150 in 43 s on 2026-08-29, and the board then ran HelloWorld.
>
> **It regressed the next day** — 1 detection in 10, `found 0xFFFFFFFF` (a
> floating TDO), programming failing after 410 s. VTREF measures 2.53 V, so the
> shifter has its reference.
>
> **This item is closed** — the shifter was the ask, and it exists and is
> proven. The cable's dependability is a separate problem and is
> [item 100](../current-status.md#item-100), which carries the evidence.

**Pico USB-Blaster needs a level shifter** — 74LVC8T245 (or 2x 74LVC2T45)
with `VCCB` from JTAG header pin 4. No firmware change can fix it: the clone
drives a fixed 3.3 V into a 2.5 V bank and reads 2.5 V against an RP2040
V_IH of ~2.15 V. Unblocks having both Altera boards connected at once. The
pull-up fix and `jtag_pintest.c` are **uncommitted** in `~/workspaces/pico-usb-blaster`.
