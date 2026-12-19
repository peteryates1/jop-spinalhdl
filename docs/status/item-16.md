# Item 16 — ~~Colorlight i5 SDRAM ("stage 2" of that board's bring-up — unrelated to~~

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 16](../current-status.md#item-16).


~~**Colorlight i5 SDRAM ("stage 2" of that board's bring-up — unrelated to
the GC stages elsewhere in this document)**~~ — **DONE** (`a7fdf93`). 8 MB working on
hardware, DoAll 66/66 at 1 Mbaud. `BmbSdramCtrlWide` added for the 32-bit
part; `MemoryControllerFactory.createSdr` selects on `layout.dataWidth`.
Remaining i5 work is ordinary: raise the clock above 40 MHz, and try SMP now
that block RAM is only 21% used. See `docs/boards/colorlight-i5-bringup.md`.
