# Item 68 — ~~Ethernet links at 1 Gbps but no packets move~~ — FIXED 2026-10-12: two causes, and the EP4CGX150 had both

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 68](../current-status.md#item-68).


> **1. The I/O read re-latch (every board).** `BmbMemoryController` re-latched
> every I/O read from the same address, without the read strobe, until the next
> memory operation (`ioRdPending`, added on 2026-03-01 at 21:04 for an I/O FPU
> that was removed on 2026-03-10 -- seven hours AFTER the networking commits that
> verified ping/UDP/TCP/DHCP on this board). The MAC's RX data register pops its
> FIFO on the strobe, so `ldmrd` got the NEXT word: the length read returned the
> first data word, every frame reached the stack one word late and was dropped,
> and the clear-on-read stats always read zero -- the `Rx=0 Er=0 Dr=0` below. The
> re-latch is gone; an I/O read is answered once, in its read cycle.
>
> - **Wukong `wukongFull`** (RTL8211EG, GMII at 1000M: this item's PHY and
>   interface), same day, same tree, only the re-latch differing. With it:
>   `Link UP 1000M`, the board's gratuitous ARPs on the wire, 0/50 ping, no UDP
>   or TCP -- this item's symptom. Without it: ping 50/50, UDP and TCP echo
>   identical (10 KB and 50 KB), DHCP BOUND, DNS, DoAll 68/68.
> - **Colorlight i9+** (RGMII at 100M), where it was found on 2026-10-11 with
>   `EthRxDiag`: ping/UDP/TCP/DHCP/DNS and DoAll 68/68 on the fixed controller.
> - **The UART RX data register has the same shape.** A burst read back with
>   consecutive `Native.rd(IO_UART)` came back one byte late with the last byte
>   twice, 6 of 6 bursts, on the i9+ and the Wukong with the re-latch; 6 of 6
>   intact without it on all three boards (`UartBacklog`).
> - **Tests**: `BmbMemoryControllerTest` ("an I/O read returns what the device
>   presented in the read cycle") and `JopUartBacklogTest` (real pipeline,
>   microcode and Uart) failed before the fix and pass after.
> - The one reader that could have relied on the re-latch, IHLU's lock status in
>   `monitorenter`, was measured in a 2-core sim: the read lands 9 cycles after
>   the lock write, once IHLU has answered (74 of 74 read 0 in their own read
>   cycle).
>
> **2. The EP4CGX150's receive clock was never timed.** With the re-latch gone
> the EP4CGX150 still showed this item's symptom -- `Link UP 1000M`, its
> gratuitous ARPs on the wire, 0/50 ping -- and `EthRxDiag` showed why: frames
> arrived with their words out of order and wrong top bytes, behind a CRC check
> that passed. The generated SDC (19dcd51, 2026-08-24) put `e_rxc` in
> `set_clock_groups` and never created it, so Quartus dropped the group
> (`Warning (332174): ... e_rxc could not be matched with a clock`) and left the
> 125 MHz receive domain untimed: "Unconstrained Clocks: 1", which `hw_verify`
> does not read. The fitter routed `e_rxc` locally, 2.85 ns of skew over its
> 136 registers, and fixed no hold in it. Re-timed at 8 ns without a refit,
> that placement fails hold by **-1.763 ns** (slow 100 C; -0.923 ns fast
> -40 C), register to register inside the MAC. The hand-written `jop_sdram.sdc`
> had sourced `rtl8211eg_gmii.sdc`, which creates the clock -- this exact bug
> was found and fixed once before, ddbf310 (2026-02-25) -- and the generated
> project also dropped `rtl8211eg_gmii.qsf`'s FAST_INPUT_REGISTER on the
> receive inputs (9dfd889, 2026-08-26).
>
> Fixed in the generators: `TimingConstraints` creates `e_rxc` at 8 ns for every
> Ethernet design, and `QsfGenerator.ethRxCapture` puts the GMII receive capture
> flops in the I/O element. `GeneratedConstraintsTest` failed before and passes
> after: every clock a generated `.sdc` groups must be created or derived,
> `e_rxc` at 8 ns, and the ten FAST_INPUT_REGISTER assignments (it had never
> covered an Ethernet preset).
>
> | EP4CGX150, same day, Wukong and i9+ parked | ping 64 B | TCP 50 KB | CRC errors, 98 B / 1442 B frames |
> |---|---|---|---|
> | re-latch removed only | 0/50 | nothing back | every frame scrambled |
> | + `e_rxc` created | 47/50 | 44,976 B back | 4.6 % / 6.0 % |
> | + I/O-element capture | 48/50 | identical | 3.2 % / 2.8 %; re-run 3.1 % / 5.8 % |
> | + one register per pin (final) | 48/50 | identical | 3.8 % / 7.8 % |
>
> Error rates: `EthRxDiag` flooded with 2,000 98-byte and 500 1442-byte frames.
> Final bitstream: setup +0.306 ns, hold +0.088 ns, `e_rxc` met at every corner,
> no unconstrained clocks; ping, UDP and TCP echo (10 KB and 50 KB identical),
> DHCP BOUND, DNS, the lease answers 10/10. Its one violation is the recovery
> path into a reset synchroniser in `dramPll` c3 (-0.276 ns), the same structure
> as before this work. The Wukong's rebuild with the same receive adapter: ping
> 50/50, UDP and TCP identical, DHCP, DNS, `Er=0 Dr=0`.
>
> The last row is RTL hygiene, not a fix: the GMII adapter computed `last` from
> the raw RX_DV pin, so the pin fanned out through the fabric to the preamble
> detector, the CRC checker and the buffer's cleanup. Every receive pin now
> feeds one register (`GmiiRxCaptureTest`). It removed a real hazard -- re-timed
> at zero input delay, RX_DV's loads spanned -0.91 to +0.90 ns of hold slack --
> but did not change the loss.
>
> **What is left is not this item:** 3-5 % of frames still fail CRC on this
> board, March's own figure was "~2.5 %" (ffa1982), and the Wukong, same PHY and
> MAC, loses none. [Item 166](../current-status.md#item-166).

**Found 2026-08-25**, first hardware run of the restored `ep4cgx150DbFull`
(item 66) on the EP4CGX150 + DB_FPGA V4, cable in, switch connected.

| test | result |
|---|---|
| `NetTest` | `Link UP 1000M`, `UDP:7`, `TCP:7`, `GARP`, `Ready`, then `Rx=0 Er=0 Dr=0` indefinitely |
| `DhcpTest` | `Link UP 1000M`, `DHCP: start` → `DHCP: timeout, restart`, repeating |

**The DHCP timeout is a real failure: there IS a DHCP server on that switch.**
So the board sends DISCOVER and either the frames never reach the wire, or the
offer comes back and the receive path drops it.

What is established:

- **PHY and MDIO work.** Auto-negotiation reaching 1000M is a conversation with
  the RTL8211EG over the management interface, so that path is sound.
- **The MAC sees nothing at all.** `Rx=0` with `Er=0 Dr=0` — not corrupt
  frames, not dropped frames. Nothing.
- **The stack drives TX.** GARP on startup, DISCOVER on a retry loop.

What is NOT established: whether frames leave the PHY. Nothing on this host can
see that segment — it is a NAT'd VM on 192.168.122.0/24 that routes 192.168.0.x
via the gateway.

**The board cannot ping out**, so that diagnostic is unavailable as things
stand: `ICMP.java` has no `sendEchoRequest`. `TYPE_ECHO_REQUEST` appears only as
a constant and in the receive path, and `pingSentCount` counts REPLIES — which
is also why `NetTest`'s `Tx=0` says nothing about the GARP.

**Where to start.** The counters distinguish the halves cheaply: a host on
192.168.0.x pinging the board tests RX and the reply path in one step, and a
capture on that segment shows immediately whether DISCOVER is on the wire. Note
this configuration is not otherwise identical to the one that worked in March —
`useStackCache` is off (item 67) and the design has grown since — but neither of
those would plausibly silence the MAC.
