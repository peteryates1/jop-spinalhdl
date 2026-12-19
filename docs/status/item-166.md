# Item 166 — ~~EP4CGX150 Ethernet at 1 Gb/s loses received frames~~ — WORKED AROUND 2026-10-12: the module's RX clock picks up extra edges, so both EP4CGX150 presets run MII at 100 Mb/s

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 166](../current-status.md#item-166).


> **CAUSE FOUND 2026-10-12, a hardware limit.** At 1 Gb/s the EP4CGX150 core
> module's RX_CLK gets an extra edge whenever six or more RXD lines rise
> together, and that byte arrives twice. Nothing in the FPGA design can remove
> it: the pin cannot feed a PLL, and moving the sampling point does not help.
> **Way round, verified on hardware:** Ethernet at 100 Mb/s, MII: no errors on
> any content pattern, and NetTest, DHCP and DNS are clean -- `ep4cgx150DbV5Mii`
> on the DB_FPGA V5, then `ep4cgx150DbFull`, the V4 preset, which moved to MII
> the same day ([below](../current-status.md#item-166-v4)). `ep4cgx150DbV5Eth` keeps GMII to
> reproduce the fault.

**Found 2026-10-12**, closing [item 68](../current-status.md#item-68): with every fix in,
`ep4cgx150DbFull` lost 3-5 % of received frames to CRC errors (2.5 % when GMII
receive first worked here, ffa1982, March), while the Wukong's `wukongFull` --
the same RTL8211EG, MAC and receive adapter -- lost none.

**It follows the core module, not the DB board.** The EP4CGX150 and the XC7A100T
swapped onto the other's DB_FPGA, same RJ45 cable and switch port, ping flood
counted below the stack by `EthRxDiag`:

| Module + board | 98 B frames | 1442 B frames |
|----------------|-------------|---------------|
| EP4CGX150 + DB V4 | 3-5 % | 6 % |
| EP4CGX150 + DB V5 | 7.9 % | 8.4 % |
| XC7A100T + DB V5 | 1 lost in 2,162 frames overall | |

(The XC7A100T build missed timing on its TX clock crossing, which a
receive-only flood does not use; the generator now groups that clock, and
`xc7a100tDbEth` is down to -0.058 ns on a core fetch path.)

**It depends on content, not length.** 400 raw frames of each payload from the
host (`EthRxDiag`, EP4CGX150 + V5):

| Payload | Failed CRC |
|---------|------------|
| the router's DHCP offer (also with a counter changing its FCS) | 99-100 % |
| constant 0x00 or 0xFF | 8-13 % |
| one data line toggling, or one held high | 5-8 % |
| constant 0x55 | 4-5 % |
| random | 2-3 % |
| 0x00/0xFF or 0x55/0xAA alternating (all 8 lines toggle each byte) | frames VANISH: 1-5 of 400 counted at all |

The offer is byte-identical every time (the JOP client's transaction ID is
fixed), so on the V5 DHCP never bound; on the V4 it took seven tries.

**The RX capture shows the mechanism.** `rxCapture` (jop.io.Mac, a logic
analyser on the receive stream as it enters the MAC; `MacRxCaptureTest`,
`EthCapDiag`) recorded the failing frames clock by clock:

- **Duplicated bytes, every time after rising lines.** All 19 duplicated bytes
  followed a transition where 6-8 RXD lines rose and none fell (`00->ff`,
  `01->ff`, `04->ff`, `00->7f`); falling transitions never duplicated a byte.
  The offer's IP broadcast address arrived as five 0xFF bytes, an alternating
  0x00/0xFF frame with about 160 extra bytes. One capture had RX_DV fall with no
  `last` flag, which a clean two-register pipeline cannot do: flip-flops
  disagreed about a clock edge, and that is how whole frames vanish.
- **Marginal sampling on two lines.** 15 of 21 bit flips were RXD[1] or RXD[2]
  keeping their old value while changing.

**Why this module.** RX_CLK (J3:37) lands on ball B10, an ordinary I/O
(DIFFIO_T31p). Its differential partner A10 carries RXD3, and every neighbouring
ball is an RXD line. The DB_FPGA drives RXD0-7 with no series resistors (only
RXCLK has one, 20 ohms, R83). QMTECH publish no Ethernet example for this
module; their GMII example is for the EP4CE15, which also clocks RX from an
ordinary pin (M22), so the pin type alone is not the difference -- the module's
routing is.

**What cannot fix it, measured:**

- **Timing.** Met at every corner, `e_rxc` hold +0.193 ns. The ten capture
  registers sample within 0.13 ns of each other.
- **The sampling point.** Capturing on `e_rxc`'s falling edge lost as many
  frames: an extra clock edge is not a sampling-phase problem.
- **A PLL to clean the clock.** Quartus refuses one fed from B10: error 176554
  directly or through a clock-control block, and 15065 through logic -- "must be
  driven by a non-inverted input pin or another PLL, optionally through a Clock
  Control block". A Cyclone IV PLL takes only a dedicated clock pin.
- Not the wire (PHY receive error counters stay 0), not RX_DV's fan-out, not
  the drain (`dr=0`).

**MII at 100 Mb/s** (`ep4cgx150DbV5Mii`, EP4CGX150 + DB V5, link UP 100M): at most
four data lines switch, against the six that trigger the extra edge.

| Test | Result |
|------|--------|
| 400 frames each: offer, offer with counter, 00/ff, 55/aa, 0x00, 0xFF, one line, random | 0 errors, every frame received |
| ping flood, 2,004 x 98 B + 500 x 1442 B | 0 CRC errors |
| NetTest | 50/50 + 5/5 pings, UDP 22/1400 B and TCP 10/50 KB identical, `Er=0` |
| DhcpTest | BOUND on the first offer, DNS resolved, the lease answers 10/10 |

`Dr=7` in NetTest is the receive buffer overflowing during TCP bursts, recovered
by retransmission. (It held one frame; since 2026-11-10 it holds 16 KB on every
board and TCP drops nothing: [receive buffer](../peripherals/networking.md#receive-buffer).)
The build needed two generator fixes, both test-first in
`GeneratedConstraintsTest`. The SDC now creates the PHY's TX clock `e_txc` and
names the Ethernet PLL only in a GMII design. An MII design also no longer
declares GMII's `e_gtxc`: the fitter had put it on J3:31, the PHY's COL pin.

**Weakened 2026-10-28 by [item 170](../current-status.md#item-170):** "it follows the core module,
not the DB board" rested on ping floods, under which the XC7A100T on the V5
loses 1 frame in 2,162. With toggling payloads it fails on the V5 too -- 28 of
400 random frames counted, 0 of 400 alternating -- while the Wukong passes
every pattern. The module is not the only factor.

<a id="item-166-v4"></a>

**The V4 preset moved to MII** (`ep4cgx150DbFull`, 2026-10-12), measured on the
module's own board before and after, same cable and switch port. The 1 Gb/s
build was the item-68 bitstream, whose RTL differs from the commit before the
move only in port order and generated names. At 1 Gb/s the V4 shows the same
content dependence as the V5 with a different mix: the offer fails less often,
and random payloads mostly vanish instead of failing CRC.

| 400 raw frames each | GMII 1 Gb/s: counted, failed CRC | MII 100 Mb/s |
|---------|-------------------|---------------|
| the router's DHCP offer | 400, 68.5 % | 400, 0 |
| the offer with a counter | 400, 71.5 % | 400, 0 |
| 0x00/0xFF alternating | 1 | 400, 0 |
| 0x55/0xAA alternating | 1 | 400, 0 |
| constant 0x00 | 336, 3.6 % | 400, 0 |
| constant 0xFF | 400, 5.7 % | 400, 0 |
| one data line toggling | 400, 3.0 % | 400, 0 |
| one data line high | 400, 2.5 % | 400, 0 |
| random | 35, then 23 on a repeat | 400, 0 |

Not the switch: between and after the random bursts the 1 Gb/s board went on
receiving other payloads, and at 100 Mb/s the same port delivered all 400
random frames.

| Test, link 100M | Result |
|------|--------|
| ping flood, 2,003 x 98 B + 524 x 1442 B | 0 CRC errors (1 Gb/s: 3.75 % and 4.96 %) |
| NetTest | 50/50 + 5/5 pings, UDP 22/1400 B and TCP 10/50 KB identical, `Er=0` |
| DhcpTest | BOUND on the first offer, DNS resolved, the lease answers 10/10 |
| DoAll | 68/68 (`hw_verify`) |

Timing: setup and hold met at every corner, both PHY clocks included; the one
miss is recovery, -0.243 ns at Slow 100C, on the reset synchroniser into the
VGA domain (`ResetGenerator` to `BufferCC asyncAssertSyncDeassert`), the same
path family as the V5 MII build's -0.670 ns. No pin was placed by the fitter.

**For future boards:** 22-33 ohm series resistors on RXD0-7 (and RX_DV, RX_ER)
at the PHY; RX_CLK on a clock-capable pin; ground pins between RX_CLK and the
RXD lines on the connector.

**A counterpoint, 2026-10-12: an ordinary RX_CLK pin is not enough by itself.**
The A-E115FB also clocks GMII receive from a pin no PLL can take (P5, error
176554), and at 1 Gb/s it received every frame of the same payloads clean -- 400
of each of nine, then 4,000 each of random, the offer and 0x00/0xFF, no errors,
none lost (`ae115fbDdr2Eth`). One known difference: every signal on its core
board's connectors passes a 22 ohm series pack.
