# Item 78 — the A-E115FB DDR2 project generates, and what that took

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 78](../current-status.md#item-78).


`ae115fbDdr2` builds from a fully generated Quartus project (2026-08-26).
Assignment-identical to the hand-written `jop_ddr2.qsf`: **506 = 506, zero
differences** either way. Timing **MET on every corner** -- +1.050 ns (Slow
100C), +1.305 (Slow -40C), +1.397 (Fast -40C) -- against the +0.584 ns recorded
for the hand-built August bitstream. 28,614 LE. It programs.

**HARDWARE-VERIFIED**: `DoAll` **66/66, three runs of three**, from the generated
project. (Written first as "not verified, console not patched through"; the
console was connected and the runs were done.)

Both CH340s are attached now and separate correctly by `iProduct` -- `ae115fb`
resolves to `USB2.0-Serial`, `wukong` to `USB Serial` -- which is the only thing
that distinguishes them, since neither carries a serial number.

**Quartus 18.1 runs the generated Tcl unmodified** -- 0 errors, 0 warnings. That
was the main risk (Cyclone IV DDR2 ALTMEMPHY is unsupported past 18.1) and it is
cleared.

Five things were wrong, and only the first was expected:

**1. The DDR2 pins are SOURCED, not transcribed.** `ddr2_pins.qsf` holds ~380
instance assignments of six kinds, and only two of them -- location and
`IO_STANDARD` -- are pin facts. `MEM_INTERFACE_DELAY_CHAIN_CONFIG`,
`OUTPUT_ENABLE_GROUP`, `CKN_CK_PAIR`, `PAD_TO_CORE_DELAY` and
`CURRENT_STRENGTH_NEW` are ALTMEMPHY and SODIMM properties emitted by the vendor
tool. Transcribing them into Scala would make a second copy of a vendor artifact
free to drift from its reference. New `Board.constraintFiles` has the generated
Tcl `source` the file instead -- one source of truth, which is the point.

**2. The board had no clock and no reset.** `PinResolver` finds the clock via a
`CLOCK_*` device and the reset via a `SWITCH`, and `Board.AE115FB` declared
neither -- so the generated project assigned neither and left the 50 MHz input
for the fitter to place wherever it liked. Exactly the floating-SW1 defect of
item 57. Added `CLOCK_50MHz` -> `PIN_AB11` and `SWITCH` reset -> `PIN_N21`.

**3. `PIN_` prefixes are inconsistent in board data**, and a bare name is not an
error: `set_location_assignment A5` names a different KIND of location, so the
pin silently goes unassigned. Altera boards are written both ways because the
Xilinx and Lattice entries in the same table legitimately use bare names.
Normalised in `QsfGenerator`, the only generator that emits `.qsf`, so the data
cannot get it wrong.

**4. The DRAM tops have a reset PORT even though they have no reset BUTTON.**
`resetInput` returned None for DDR2/DDR3 on the grounds that wiring a button into
a per-controller reset is real RTL work -- true, and beside the point:
`ddr2Ctl.io.global_reset_n` is driven from `ClockDomain.current.readResetWire`,
which SpinalHDL materialises as a top-level `reset` input. The port exists
regardless, and omitting it left a REQUIRED INPUT unassigned.

**5. nCEO, and the cost of fixing it in the wrong place.** The A-E115FB puts
`mem_addr[10]` on nCEO, which the configuration-pin releases do not cover, so the
fit failed with `Can't place multiple pins assigned to pin location Pin_K22`.
Adding `CYCLONEII_RESERVE_NCEO_AFTER_CONFIGURATION` for every Cyclone board --
consistent with the block it sits in -- is **not free**: the EP4CGX150, which
does not need it, grew 27 LEs and lost 0.084 ns (11,112 / +0.626 became 11,139 /
+0.542). It is gated on **board AND family** now: the board says whether it needs
it, the family says whether the assignment exists at all. Neither alone is
enough, since emitting an assignment a family does not have makes Quartus REFUSE
the project, as `ACTIVE_SERIAL_CLOCK` already does on Cyclone V. EP4CGX150
re-verified back at 11,112 / +0.626.
