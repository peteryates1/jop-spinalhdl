# Item 77 — the EP4CGX150 SDRAM Makefile, 701 lines to 195

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 77](../current-status.md#item-77).


Converted 2026-08-26 onto `fpga/quartus.mk`. It was the last board Makefile
carrying its own copy of the Quartus flow, and the biggest.

**Cold-verified.** `build/ep4cgx150Serial` deleted and rebuilt end to end through
the new file: fit summary **byte-identical** to the known-good apart from its
timestamp line, timing +0.626 ns unchanged, and **DoAll 66/66** on hardware.

**The bug that prompted it.** `program-smp` programmed
`output_files/jop_smp_sdram.sof` -- the pre-build-tree in-tree path, whose newest
copy was from **23 August** -- while the current bitstream sat in
`build/<config>/`. The comment on `program` recorded that exact defect being
fixed *for `program`*; the SMP twin fifteen lines below was left as it was. Now
an alias for `smp-program`, which re-enters the parameterised rules.

**~150 lines were flows that could not run.** `generate-smp8` invoked
`jop.system.JopSmp8TestVerilog` and `generate-flash-boot` invoked
`jop.system.JopCfgFlashTopVerilog`; **both mains were deleted in `7258661` on
2026-03-13**, five and a half months earlier. Their build, program and full
targets, and the `flash-image`/`flash-jic`/`program-flash` chain hanging off the
flash-boot `.sof`, all went with them. `microcode-flash` ran `make flash` in
`asm/`, where the target is `flash-altera` -- dead the same way.

**Nothing failed, because nothing invoked them.** A Makefile target is only
checked when someone runs it, so a dead one is indistinguishable from a working
one until the day you need it. The same is true of the `.qsf` files they
referenced, which were still tracked.

Also removed: **nine `.cdf` generators**, eleven near-identical lines each.
`quartus_pgm` takes an explicit operation, so the `.sof` goes to it directly.

**Kept deliberately:** `assert-device` (this board shares the Terasic
USB-Blaster with the A-E115FB, and programming the wrong one succeeds silently),
which is why `program` wraps `program-sof` rather than using it; and the
`config_flash_exerciser` / `flash_programmer` in-tree builds, still blocked on
the config-flash pad abstraction. `microcode` moved into `quartus.mk` -- it was
identical on every board.

`uart_test.qsf` is now orphaned here: no target references it, and `UartTestTop`
still exists. It belongs in `bringup/` with the other jigs.
