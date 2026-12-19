# Item 170 — ~~The XC7A100T on the DB_FPGA V5 loses received frames at 1 Gb/s when the data toggles, and each loss blacks the receiver out~~ — WORKED AROUND 2026-12-12: the PHY drops its link; this board's Ethernet is MII at 100 Mb/s

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 170](../current-status.md#item-170).


> **WORKED AROUND 2026-12-12, by the owner's decision** -- the EP4CGX150's
> way round ([item 166](../current-status.md#item-166)) on the other module. Each "blackout" is the
> PHY dropping its link, following how many RXD lines switch at once (the
> MDIO evidence below); a board-side remedy (series resistors on RXD0-7, or a
> PHY drive-strength register if the RTL8211E has one) was not pursued.
>
> - `xc7a100tDbFull` is MII now (no 125 MHz transmit clock; its XDC matches
>   `xc7a100tDbMii`'s). Built: **timing MET, WNS +0.382 ns**. On the board:
>   **DoAll 68/68 x2**; NetTest `Link UP 100M`, DHCP bound, ping 5/5,
>   `net_echo_check` echo / reset / idle PASS (10 KB each), and a **50 KB
>   random TCP echo identical** in 0.4 s -- the transfer that came back
>   changed at 1 Gb/s. `Er=0 Dr=0`.
> - `xc7a100tDbEth` keeps GMII, to reproduce the fault; `xc7a100tDbMii` is
>   unchanged.
> - Step 1, the MAC's frame bound, is done (below) and helps every board.
> - The changed 1 Gb/s echo is not pursued: it needs 1 Gb/s on this board.
>
> Guard: `JopConfigTest` "Ethernet on the QMTECH core modules is MII, except
> the named 1 Gb/s reproducers" (`ep4cgx150DbV5Eth`, `xc7a100tDbEth`) --
> red on `xc7a100tDbFull` before it moved; and `MacRxGlitchTest` for the
> frame bound (6 of 18 red on the unfixed MAC).

**Found 2026-10-28**, rerunning NetTest on `xc7a100tDbEth` once item 169 was
fixed. The board boots and answers ping and UDP, but TCP echo of random data
stops partway -- 41,904 of 51,200 bytes back, the prefix correct -- and the MAC
counts receive errors (`Er=3`). The Wukong passed the same `net_check` at
1 Gb/s on 2026-10-27, TCP 50 KB in 1.7 s.

**Below the stack** (`EthRxDiag` counting what the MAC accepts; 400 UDP
broadcasts of each payload from the host at 200 frames/s, payloads of
1400-1406 bytes; the host and switch are common to all three columns):

| payload | XC7A100T + V5, 10-28 build | same, 10-12 build | Wukong, `wukongFull` |
|---|---|---|---|
| constant 0x00, 0xFF, 0x55 | 400, 400, 400 | 400, 400, 402 | all 400 |
| alternating 0x00/0xFF | **0** (1 CRC error) | **0** (1) | 401 |
| alternating 0x55/0xAA | **0** (1) | **1** (0) | 400 |
| random | **28** (1) | **14** (1) | 400 |
| incrementing | 346 (0) | 400 (0) | 405 |

Frames counted; CRC errors in brackets; no drops in any run. The Wukong's
extras are other broadcasts on the LAN landing in a window.

**One bad frame blacks the receiver out.** A fresh boot sending random data
FIRST counted 32 of 200 random frames, then 0 of 200 incrementing -- a payload
that had passed 346 of 400 in the run above -- and 1 of 200 alternating. One
CRC error per window, and the frames after it vanish uncounted, for the rest of
the window. TCP shows the same: about 30 random segments get through, the
board's last echo leaves 2.8 s in, and the host's next segment is sent nine
times over 72 s (exponential backoff) before one is acknowledged, 17 s later.
The board never retransmits because nothing of its own is unacknowledged; it
simply hears nothing. This is item 166's signature -- frames that vanish,
RX_DV falling with no `last` -- on the other module.

**What it corrects.** Item 168's "clean both ways at 1000M" came from 19 frames
of zeros and pings; item 166's "it follows the core module, not the DB board"
from ping floods. Neither payload toggles enough to show this, and pings pass
here too (20/20 and 5/5).

**Candidates, not separated:**
- RX_CLK reaches this module on L5, which is not clock-capable: the generator
  sets `CLOCK_DEDICATED_ROUTE FALSE` (general routing) and false-paths the RX
  inputs, so the capture is never timed. The Wukong's RX_CLK is on P4, which
  is clock-capable, and has a dedicated route.
- The DB_FPGA drives RXD0-7 with no series resistors (item 166).

The capture phase does not look like the main lever. Two builds placed apart
differ only on the incrementing payload; the toggling ones fail on both. Item
166 found that sampling on the other clock edge lost as many frames.

**MII at 100 Mb/s works here (2026-10-28, `xc7a100tDbMii`).** It was
test-first: GeneratedConstraintsTest's new MII case failed until XdcGenerator
learnt MII, which it never had. An MII design on a Xilinx board got neither
PHY clock. Both clocks reach ordinary balls on this core board: RX_CLK is L5
and TX_CLK is D1 (`IO_L23N_T3_35`), neither clock-capable by Vivado's pin
data. Each is created at 8 ns and allowed a general route. Timing met,
+0.013 ns (-0.278 after placement, recovered in routing), with both PHY clocks
timed: `e_rxc` +1.061 ns, `e_txc` +1.493 ns.
- EthRxDiag, the table above at 100 Mb/s: every payload received (400 or more
  counted; the rest are other broadcasts), 0 CRC errors, 0 drops.
- NetTest: ping 20/20 and 5/5; UDP 22/1400 B and TCP 10/50 KB identical (50 KB
  in 6.8 s); `Er=0`. `Dr=6-9` is the receive buffer overflowing in TCP bursts,
  recovered by retransmission, as on the EP4CGX150.
- DoAll 68/68 through `hw_verify`, timing MET.

**A test trap, and what it changes above.** Every JOP image transmits from
02:00:00:00:00:01: NetTest's periodic gratuitous ARP, EthRxDiag's keepalive.
So a second JOP board on the LAN pulls that MAC to its own switch port, and
unicast frames for the board under test go there instead. The first MII
NetTest run, with EthRxDiag still running on the Wukong from the control,
received almost nothing (`Er=0 Dr=0`). Broadcasts reach every port, so the
EthRxDiag tables are unaffected, but the 1 Gb/s NetTest runs above were taken
before this was checked. Rerun with no frame from that MAC for 12 s before
boot, 1 Gb/s still fails, differently: ping, UDP and TCP 10 KB pass, and the
50 KB echo came back CHANGED -- 48,716 of 51,200 bytes, not a prefix of what
was sent, `Er=1`. The stack verifies TCP checksums on receive (`TCP.java:130`),
so how changed data reached the echo is not known. The earlier pre-check --
ping .123 while the board sits in its handshake -- cannot catch any of this:
with a cached ARP entry those pings go unicast to whichever port last carried
the MAC.

**2026-12-12: the blackout is the PHY dropping its link, not the FPGA.**
`EthRxDiag` now reads the PHY over MDIO in every S line (BMSR, whose link bit
latches low; PHYSR 0x11, live link and speed; RXERC 0x18, the PHY's own
receive-error count). On `xc7a100tDbEth` at 1 Gb/s, built with step 1 below
(timing MET +0.224 ns): frames count normally, and in the same half second as
the one CRC error BMSR and PHYSR show **link down** (speed falls back);
~3.5 s later the link returns at 1000M and frames count again. RXERC stays 0.
So each "blackout" is one 1000BASE-T retrain.

| payload | RXD0-7 switching per byte | frames of 400 (two runs) |
|---|---|---|
| constant 0x00 / 0x55 | 0 | 400-402 |
| constant 0xFF | 0 | 215 (er 1, link drop), then 400 |
| incrementing | ~1 | 400, 400 |
| random | ~4 | 18, 16 (er 1, link drop) |
| alternating 0x00/0xFF, 0x55/0xAA | 8 | 0-11, 1 (link drop) |

**Why the payload matters at all:** 1000BASE-T scrambles the data on the
cable, so the line signal does not depend on it. The only place the payload
appears unscrambled is the PHY's GMII receive outputs, RXD0-7 at 125 MHz into
the FPGA -- and the losses follow how many of them switch at once. That is
simultaneous-switching noise in the PHY's own output drivers disturbing the
PHY, which fits everything known: the DB_FPGA has no series resistors on
RXD0-7 (item 166), MII (4 lines at 25 MHz) is clean on this board, and the
Wukong -- the same RTL8211EG -- is clean at 1 Gb/s. The capture timing and
RX_CLK's general route (the first candidate below) cannot drop the PHY's link.
(Constant 0xFF losing the link once is the one point the switching count does
not explain; a run of 0xFF still switches every line at each frame boundary.)

**Remedies, none tried:** series resistors (~22-33 ohm) on RXD0-7 at the PHY
(a board rework); an RTL8211E register that weakens the GMII output drive or
slew, if it has one (not established); or 1 Gb/s is not offered on this board
and MII is its Ethernet mode, as it already is for the EP4CGX150 (item 166).

**Step 1 DONE 2026-12-12** (03296407): `jop.io.MacRxFrameBound` in front of
MacEth's receive stream, in its receive clock and reset, mirroring
`MacRxPreamble`'s state. `MacRxGlitchTest` (18 cases, GMII and MII: CRC
error, doubled byte, RX_ER, RX_DV drop/flicker, SFD pulses, merged frames,
RX_DV held high, random pins) found three real faults, red on the unfixed
code (6 of 18) and green after: a burst ending on its SFD also lost the NEXT
good frame (spinal.lib `MacRxPreamble` enters a frame on an SFD that carries
`last`); RX_DV held past 1522 bytes was invisible until it fell, then one
drop; and a 1523-byte frame with a good FCS was delivered (EthDriver then cut
it at 1536 silently). Now an SFD on a burst's last beat is cleared, and the
beat that makes a frame longer than 1522 bytes (802.3 clause 3.2.7) ends it
with `error`. ~30 LUTs. Every logically clean glitch already cost only its
own frame; the RTL cannot black the receiver out, which the MDIO result
above confirms from the other side.

**Next (as filed):**
1. Bound a frame in the MAC's receive path, by a maximum length or by RX_DV
   falling, so that one glitch costs one frame rather than seconds of traffic.
   That helps every board.
2. The changed 50 KB echo at 1 Gb/s: a frame that passed both the CRC and the
   TCP checksum, or the stack's own retransmission. Unexplained.

The 1 Gb/s cause on the V5 is still unseparated; with MII working there it
matters only if 1 Gb/s on this board does.

The probe for this is scratchpad tooling, not in the tree: `rx_patterns.py`
(the sender and S-line attribution) driving `EthRxDiag`.
