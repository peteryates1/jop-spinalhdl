# Item 67 — ~~`ep4cgx150DbFull` has `useStackCache` off; the original had it on~~ — CLOSED 2026-12-19: measured on the board, and it stays off

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 67](../current-status.md#item-67).


> **2026-12-19 — closed: the cache works here, and costs the 80 MHz margin.**
> On SDR, `effectiveUseStackCache` read the FPGA board's setting alone, so a
> preset's `useStackCache` was silently ignored (item 130's trap). A preset
> may now ask for it, and the spill region follows the decision (8192 words a
> core), as on DDR. Turned on, `ep4cgx150DbFull` (seed 1) ran on the board:
> DoAll 68/68 x2 (generational, 16-word cards), DeepAll 4/4 x2, and NetTest --
> link up 100M, ping 5/5, `net_echo_check` PASS, 50 KB random TCP echo
> identical. The cost: +3,297 LE (15,196 -> 18,493) and +10,240 memory bits,
> and the margin at 80 MHz. Over fitter seeds 1-5 setup was +0.051, +0.093,
> **−0.033**, **−0.049**, +0.122 ns; without the cache seed 1 gave +0.450.
> Seed 3's worst path is the stack stage's `a` register into a stack-cache
> RAM address (the cache's own logic); seed 4's is the MAC RX buffer's
> `push_currentPtr` into its RAM (placement pressure from the larger design).
> A build that fails timing two times in five is not a default for a board
> whose priority is stability, and nothing is known to need the cache here
> (the original's reason was never recorded), so the preset keeps it off
> (owner, 2026-12-19). Re-open if a measurement wants it: the paths above are
> where to start. Guard: `JopConfigTest` -- an SDR preset that asks gets the
> cache and its region; `ep4cgx150DbFull`, `ep4cgx150Serial` and
> `ep4cgx150Smp 4` do not ask (red on 0db2f89a, which turned it on).

> **2026-10-13 — the gate is gone.** Item 14 closed: the stack cache is
> hardware-validated on external memory ([item 133](../current-status.md#item-133)). Turning it on
> here is now a choice to measure, not a dependency to wait for.

**Raised 2026-08-25** when the DB_FPGA preset was written back (item 66).

`JopDbFpgaTopVerilog`, the configuration that ran the working TCP/IP stack, set
`useStackCache = true`. The restored preset sets it **false**, matching
`ep4cgx150Serial`.

That was deliberate: stack-cache SDRAM integration is still open -- it is
verified in BRAM but needs per-core stack regions -- so turning it on at the
same time as restoring the peripherals would have made the first build back
differ from the known-good configuration in TWO places rather than one. If the
restored build misbehaves, the cause should not have two candidates.

Revisit once the stack cache lands, or sooner if a measurement wants it: the
original chose it for a reason that is not recorded, and the Ethernet driver
moving whole frames is the obvious guess.
