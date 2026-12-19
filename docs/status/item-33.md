# Item 33 — ~~`AlteraLpm.createRam` discarded the debug stack-RAM address~~

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 33](../current-status.md#item-33).


~~**`AlteraLpm.createRam` discarded the debug stack-RAM address**~~ —
**FIXED `8ef6aa9`, HARDWARE-VERIFIED 2026-08-12.** The debug read port returned
the wrong word on every Altera build, which is why the cross-core root scan
read `cands 0`. The fix steals the RAM's read port when a debug read is in
flight, so the risk was breaking NORMAL stack reads — and **no simulation
covers this**: every sim uses `MemoryStyle.Generic`.
EP4CGX150 single-core, fresh build, timing met (+2.445 ns setup, TNS 0.000):
**DoAll 66/66, `JVM exit!`**, checksum 0x88e4f517. That also puts `89da8fb`
(the `sys_exc` fix) on silicon for the first time — DoAll fires real hardware
exceptions (`Except`, `HwExceptionTest`, `NullPointer`, `DivZero`,
`AthrowTest`) and all pass.
**STILL NOT COVERED: debug READS themselves.** A plain boot never drives
`debugRamAddr`, so this is "no regression from the fix", not "debug reads
work". Closing that needs the DebugController or a 2-core build, where
`scanOtherCoreRoots` exercises the port via `rootRead`.
Two procedure notes, both of which cost attempts here:
~~**download at 1.5 Mbaud, not 2**~~ — **NO LONGER NEEDED (2026-08-15).** That
was the preset/PLL mismatch: `ep4cgx150Serial` declared 80 MHz while the
shared `dram_pll.vhd` was hardwired to 60, so the console ran at 2e6 x 60/80.
The PLL is now generated from the preset, an `ep4cgx150Serial` build really
does run at 80 MHz, and 2 Mbaud is correct. Still true: **reprogram
immediately before each download** — the ready handshake is consumed once and the board
then waits for data, so a download run standalone times out on `0xAA`.
When probing the port by hand, listen for **>500 ms**: that is the ready-byte
period, and a shorter window reads zero bytes and looks like a dead board.
