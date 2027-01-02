# DB_FPGA Daughter Board — Ethernet (RTL8211EG)

Ethernet on the QMTECH DB_FPGA daughter board's RTL8211EG PHY, which speaks
GMII at 1 Gb/s (8-bit, 125 MHz) and MII at 100 Mb/s (4-bit, 25 MHz) on the
same J3 pins.

**On the EP4CGX150 core board JOP runs it at 100 Mb/s, MII** — `ep4cgx150DbFull`
on the DB_FPGA V4 and `ep4cgx150DbV5Mii` on the V5, both verified 2026-10-12
with ping, UDP and TCP echo, DHCP and DNS, and no receive errors on any
payload. At 1 Gb/s this core board's RX_CLK pin (B10) picks up extra edges when
six or more RXD lines rise together, so received frames are lost depending on
their content — the router's DHCP offer 68-100 % of the time. No PLL can take
that pin, so the FPGA cannot clean the clock up
([status item 166](../current-status.md#item-166)). `ep4cgx150DbV5Eth` keeps
GMII to reproduce it, and `xc7a100tDbEth` drives the same PHY at GMII from the
XC7A100T core board on the V5.

Build steps, per-board results and the TCP/IP stack are in
[networking.md](networking.md).

## Pins

The pins on J3, and the FPGA's behind them, are in
[the DB_FPGA V4's page](../boards/qmtech-db-fpga-v4.md#ethernet-rtl8211eg-gmii--on-j3); the V5's are the
same. In MII mode only `e_txd[3:0]` and `e_rxd[3:0]` carry data, the PHY supplies
the transmit clock on `e_txc`, and `e_gtxc` is not declared at all. What a build uses is
generated from `boards/qmtech-fpga-db-v4.toml` and `boards/qmtech-fpga-db-v5.toml`.

## RTL8211EG PHY Configuration (from DB_FPGA schematic)

- PHY Address: 0 (detected by MDIO scan; ID `001C C915`)
- AN[1:0] = 11 (auto-negotiation, advertise all)
- RXDLY: 2ns, TXDLY: 2ns
- SELRGV: 1 (3.3V I/O)
- COL/Mode: 0 (GMII interface)

## Clocking

Three clock domains, asynchronous to each other:

| Clock | Source | Frequency | Domain |
|-------|--------|-----------|--------|
| system | the design's PLL | 80 MHz on `ep4cgx150DbFull` | CPU, memory, I/O read mux |
| TX | GMII: the design's Ethernet PLL (`pll_125`, `JopConfig.gmii125Pll`, 50 MHz × 5/2), driven out on `e_gtxc`. MII: the PHY, on `e_txc` | 125 / 25 MHz | `MacTxBuffer` pop side, PHY TX |
| RX | the PHY, on `e_rxc` | 125 / 25 MHz | `MacRxBuffer` push side, byte packing |

The dual-port RAMs in `MacRxBuffer` and `MacTxBuffer` cross between the PHY
clock domains and the system clock.

**GMII** (the Ethernet device's `gmii` parameter): 8 data bits each way. The
FPGA makes the 125 MHz transmit clock and drives it to the PHY on `e_gtxc`;
`e_txc` is unused. The PHY returns a source-synchronous 125 MHz on `e_rxc`, and
the receive data is captured in I/O-element registers clocked by it. The
driver advertises 1000BASE-T FD (MDIO registers 0, 4, 9) because
`Const.ETH_GIGABIT`, which the generator derives from `gmii`, is true. Since
status item 214 it advertises no 10/100: a GMII build carries nothing on a
100M link.

**MII** (no `gmii`; `phyDataWidth` 4): 4 data bits each way, both clocks from
the PHY at 25 MHz, and no `e_gtxc` port — when an MII design still declared
one, the fitter placed it on a pin the PHY drives (item 166).
`Const.ETH_GIGABIT` is false, so the driver advertises no 1000BASE-T and the
link comes up at 100 Mb/s even on a gigabit switch.

### RX clocking at 1 Gb/s: source-synchronous, not mesochronous

The PHY's `e_rxc` is a clock-data-recovery (CDR) recovered clock — it is
**not** phase-locked to the FPGA's reference oscillator. This makes
mesochronous clocking (using a PLL-generated 125 MHz) unreliable for
data capture.

Tested approaches and results (100-packet ping tests at 1 Gb/s, February 2026):

| Approach | ICMP Ping Loss |
|----------|----------------|
| PLL mesochronous 0° phase | 24% |
| PLL mesochronous 90° phase | 14% |
| PLL mesochronous 180° phase | 34% |
| CRC check disabled (mesochronous) | 30% |
| **Source-synchronous e_rxc rising edge + FAST_INPUT_REGISTER** | **2.5%** |
| Source-synchronous e_rxc falling edge + FAST_INPUT_REGISTER | 16% |

The mesochronous approaches all showed CRC errors because the PLL clock
has a random and drifting phase relationship with the PHY's recovered clock.
Disabling CRC checking confirmed the data was genuinely corrupted (not a
CRC checker bug) — upper-layer checksums (IP/ICMP) caught the same errors.

The correct approach uses `e_rxc` directly as the capture clock, with the input
registers in the I/O element (`FAST_INPUT_REGISTER`). Sampling on the **rising
edge** gave the best result (~2.5% ICMP loss); falling edge was worse (16%).

**The remaining ~2.5 % was not timing margin, and it was not harmless.** It was
put down to the column I/O clock routing at the time. Item 68 (2026-10-12)
then found the receive domain had gone untimed in the generated project; with
that fixed, the EP4CGX150 still lost 3-5 % of received frames. Item 166 traced
it to the board: `e_rxc` on PIN_B10 picks up extra edges when six or more RXD
lines rise together, so the loss depends on frame content, and the router's
DHCP offer was among the worst cases — DHCP could not bind. B10 is a column I/O
pin that cannot reach the global clock network, and no PLL can take it either
(Quartus error 176554), so the clock cannot be cleaned up inside the FPGA. That
is why the EP4CGX150 presets run MII.

## Configuration

The Ethernet device is part of the preset, in its file (`presets/<assembly>/<name>.toml`):

```toml
# presets/qmtech-ep4cgx150-db-v4/ep4cgx150DbFull.toml -- the DB_FPGA V4, MII at 100 Mb/s
[systems.devices.eth]
type = "ethernet"
part = "RTL8211EG"
phyDataWidth = 4

# presets/qmtech-ep4cgx150-db-v5/ep4cgx150DbV5Eth.toml -- the V5, GMII at 1 Gb/s, kept to reproduce item 166
[systems.devices.eth]
type = "ethernet"
part = "RTL8211EG"
gmii = true
phyDataWidth = 8
rxCapture = true
```

`rxCapture` adds the MAC's receive-stream capture, the logic analyser that
found the extra RX_CLK edges (`Mac.scala`; read out by the `EthCapDiag` app).

Key files, under `spinalhdl/src/main/scala/jop/`:
- `presets/qmtech-ep4cgx150-db-v4/ep4cgx150DbFull.toml` and the V5 presets, at the repository's root -- the presets above
- `boards/qmtech-fpga-db-v4.toml` and `qmtech-fpga-db-v5.toml`, at the repository's root -- the DB_FPGA's J3 pins
- `io/DeviceTopWiring.scala` — the PHY clock domains, the 125 MHz PLL for GMII, the TX/RX adapters
- `io/Eth.scala` — the device: `Mac` (TX/RX buffers around SpinalHDL's `MacEth`) plus `Mdio`
- `generate/TimingConstraints.scala`, `generate/QsfGenerator.scala`, `generate/XdcGenerator.scala` — the constraints

## Constraints

Generated from the preset into `build/<config>/quartus/`; there is no
hand-written constraint file any more. `ep4cgx150DbV5Eth` (GMII) gets:

```sdc
create_clock -period 20.000 -name clk_in [get_ports clk_in]
create_clock -period 8.000 -name e_rxc [get_ports e_rxc]
derive_pll_clocks
derive_clock_uncertainty
set_clock_groups -asynchronous \
    -group {dramPll|altpll_component|auto_generated|pll1|clk[1] dramPll|altpll_component|auto_generated|pll1|clk[2] dramPll|altpll_component|auto_generated|pll1|clk[3]} \
    -group {ethPll|altpll_component|auto_generated|pll1|clk[0]} \
    -group {e_rxc}
```

plus `FAST_INPUT_REGISTER ON` for every receive pin in the `.qsf`, so each is
captured in its I/O element. An MII design (`ep4cgx150DbFull`) creates `e_txc`
as well, in a group of its own, and names no Ethernet PLL; both PHY clocks are
created at 8 ns, tighter than MII's 40 ns needs.

**Every clock a group names must be created.** Quartus drops a group that names
a clock nobody created, with only a warning (332174) — which is how the GMII
receive domain went untimed until 2026-10-12 (item 68).
`GeneratedConstraintsTest` now requires every grouped clock to be created or
derived, and `GmiiRxCaptureTest` that every receive pin feeds one register.

## Historical Issues

### RX_CLK picks up extra edges at 1 Gb/s (worked around 2026-10-12, status item 166)

With item 68 fixed, 3-5 % of received frames still failed, depending on their
content. A capture of the MAC's receive stream (`rxCapture`) showed a byte
arriving twice whenever six or more RXD lines rose together: extra edges on
`e_rxc`. The loss followed the EP4CGX150 core onto the DB_FPGA V5, where the
XC7A100T lost 1 frame in 2,162. Both EP4CGX150 presets moved to MII at
100 Mb/s: every payload received, DHCP and TCP working.

### The receive domain went untimed, and I/O reads came back one word late (fixed 2026-10-12, status item 68)

The link came up at 1 Gb/s and no packets moved. Two causes, and the EP4CGX150
had both. `BmbMemoryController` re-latched every I/O read after its strobe, so
the MAC's pop-on-read RX register reached the CPU one word late — on every
board. And the generated SDC named `e_rxc` in a clock group without creating
it: Quartus dropped the group with only a warning, the receive domain went
untimed, and that placement failed hold by 1.763 ns inside the MAC. Frames
arrived with words out of order behind a CRC check that passed. The same
missing `create_clock` as the 2026-02-25 entry below, this time in generated
constraints.

### Missing `create_clock` for PHY clocks (fixed 2026-02-25)

The original 100Mbps MII SDC had `set_false_path` between e_rxc/e_txc and the
PLL clock, but never declared `create_clock` for e_rxc or e_txc. Without
`create_clock`, Quartus did not recognise these signals as clocks, so the
entire PHY clock domains were **unconstrained**. This caused systematic data
corruption on Ethernet RX: every other 32-bit word had its lower 16 bits zeroed.

The SDC also referenced stale PLL clock names
(`pll|altpll_component|auto_generated|pll1|clk[N]`) instead of the actual
names used by Quartus 25.1 (`pll|altpll_component|pll|clk[N]`).

### Mesochronous PLL RX clocking causing 14-34% packet loss (fixed 2026-02-28)

The initial GMII implementation used a mesochronous approach: an FPGA PLL
generated a 125 MHz clock (same frequency as the PHY's `e_rxc`) to capture
RX data. This worked poorly because `e_rxc` is a CDR-recovered clock with
no phase relationship to the FPGA's oscillator. The random phase offset
caused intermittent setup/hold violations on RX data capture, manifesting
as CRC-32 errors and 14-34% packet loss depending on PLL phase shift.

Various PLL phase offsets were tested (0°, 90°, 180°) with 90° being best
at ~14% loss. Disabling CRC checking confirmed data was genuinely corrupted
(upper-layer IP/ICMP checksums caught the same errors).

The fix was to use `e_rxc` directly as the capture clock (source-synchronous)
with `FAST_INPUT_REGISTER ON` constraints to place input registers in the
I/O block. This provides proper setup/hold margins because `e_rxc` and
`e_rxd` have a guaranteed timing relationship from the PHY.

### e_rxd pin swap causing 100% CRC failure (fixed 2026-02-25)

During the MII-to-GMII upgrade, `e_rxd[5]` and `e_rxd[6]` pin assignments
in `jop_dbfpga.qsf` were **swapped** compared to the reference design:

| Signal | Reference (correct) | JOP (incorrect) |
|---|---|---|
| e_rxd[5] | PIN_B11 | PIN_A12 |
| e_rxd[6] | PIN_A12 | PIN_B11 |

This caused 100% CRC failure on all received frames at 1Gbps. Swapping bits
5 and 6 in the data stream corrupts every byte, making CRC-32 verification
impossible. The fix was to match the reference design pin assignments exactly.

**Lesson**: Always cross-verify FPGA pin assignments against the reference
design pin-by-pin, especially for multi-bit buses where transposition errors
are easy to introduce and hard to diagnose.
