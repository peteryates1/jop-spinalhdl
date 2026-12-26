# QMTECH XC7A100T Core Board

## Overview

QMTECH Artix-7 core board with onboard DDR3 SDRAM. Connects to the
[DB_FPGA daughter board](qmtech-db-fpga.md) via dual 32x2 pin headers
(U2, U4) for Ethernet, UART, VGA, and SD card.
U2 mates with DB_FPGA J2, U4 mates with DB_FPGA J3.

GitHub: <https://github.com/ChinaQMTECH/QMTECH_XC7A75T-100T-200T_Core_Board>

Reference files: `/srv/git/qmtech/QMTECH_XC7A75T-100T-200T_Core_Board/XC7A100T/`

Schematic: [QMTECH_XC7A75T_100T_200T-CORE-BOARD-V01-20210109.pdf](https://github.com/ChinaQMTECH/QMTECH_XC7A75T-100T-200T_Core_Board/blob/main/XC7A100T/Hardware/QMTECH_XC7A75T_100T_200T-CORE-BOARD-V01-20210109.pdf)

## FPGA

- **Device**: Xilinx Artix-7 — XC7A100T-FGG676
- **Logic Cells**: 101,440
- **LUTs**: 63,400
- **Flip-flops**: 126,800
- **Block RAM**: 4,860 Kbit (135 x 36 Kbit BRAM)
- **DSP slices**: 240
- **Package**: FGG676 (676-pin BGA)
- **Speed grade**: -2
- **GTP Transceivers**: 8 (6.6 Gbps)

## Clock

- **Oscillator**: 50 MHz (PIN U22, LVCMOS33)
- DDR3 MIG generates internal clocks from 50 MHz reference (333 MHz DDR3 clock)
- JOP system clock: separate PLL from 50 MHz input (target 100 MHz)

## DDR3 SDRAM

**Component**: Micron MT41K128M16JT-125 — DDR3L, 2 Gbit (256 MB), 16-bit data bus.

| Parameter | Value |
|-----------|-------|
| Capacity | 2 Gbit (256 MB) |
| Data width | 16-bit |
| Row address | 14-bit |
| Column address | 10-bit |
| Banks | 8 (3-bit bank address) |
| Speed | DDR3L-1333 (667 MHz data rate) |
| Voltage | 1.35V (SSTL135) |
| Burst length | 8 (fixed for DDR3) |

This is the same DDR3 chip family (MT41K128M16) as the Alchitry Au V2. The
existing JOP DDR3 subsystem (MIG + BmbCacheBridge + LruCacheCore + CacheToMigAdapter)
should work with only pin reassignment and MIG regeneration for the new board.

### DDR3 Pin Assignments

From `/srv/git/qmtech/QMTECH_XC7A75T-100T-200T_Core_Board/XC7A100T/Software_XC7A100T/DDR3.ucf`:

**Address bus [13:0]:**

| Signal | Pin |
|--------|-----|
| `ddr3_addr[0]` | E17 |
| `ddr3_addr[1]` | G17 |
| `ddr3_addr[2]` | F17 |
| `ddr3_addr[3]` | C17 |
| `ddr3_addr[4]` | G16 |
| `ddr3_addr[5]` | D16 |
| `ddr3_addr[6]` | H16 |
| `ddr3_addr[7]` | E16 |
| `ddr3_addr[8]` | H14 |
| `ddr3_addr[9]` | F15 |
| `ddr3_addr[10]` | F20 |
| `ddr3_addr[11]` | H15 |
| `ddr3_addr[12]` | C18 |
| `ddr3_addr[13]` | G15 |

**Bank address [2:0]:**

| Signal | Pin |
|--------|-----|
| `ddr3_ba[0]` | B17 |
| `ddr3_ba[1]` | D18 |
| `ddr3_ba[2]` | A17 |

**Control signals:**

| Signal | Pin | I/O Standard |
|--------|-----|-------------|
| `ddr3_ras_n` | A19 | SSTL135 |
| `ddr3_cas_n` | B19 | SSTL135 |
| `ddr3_we_n` | A18 | SSTL135 |
| `ddr3_cke` | E18 | SSTL135 |
| `ddr3_odt` | G19 | SSTL135 |
| `ddr3_reset_n` | H17 | LVCMOS15 |

**Clock (differential):**

| Signal | Pin |
|--------|-----|
| `ddr3_ck_p` | F18 |
| `ddr3_ck_n` | F19 |

**Data bus [15:0]:**

| Signal | Pin |
|--------|-----|
| `ddr3_dq[0]` | D21 |
| `ddr3_dq[1]` | C21 |
| `ddr3_dq[2]` | B22 |
| `ddr3_dq[3]` | B21 |
| `ddr3_dq[4]` | D19 |
| `ddr3_dq[5]` | E20 |
| `ddr3_dq[6]` | C19 |
| `ddr3_dq[7]` | D20 |
| `ddr3_dq[8]` | C23 |
| `ddr3_dq[9]` | D23 |
| `ddr3_dq[10]` | B24 |
| `ddr3_dq[11]` | B25 |
| `ddr3_dq[12]` | C24 |
| `ddr3_dq[13]` | C26 |
| `ddr3_dq[14]` | A25 |
| `ddr3_dq[15]` | B26 |

**Data mask and strobe:**

| Signal | Pin |
|--------|-----|
| `ddr3_dm[0]` | A22 |
| `ddr3_dm[1]` | C22 |
| `ddr3_dqs_p[0]` | B20 |
| `ddr3_dqs_n[0]` | A20 |
| `ddr3_dqs_p[1]` | A23 |
| `ddr3_dqs_n[1]` | A24 |

### System Pins

| Signal | Pin | I/O Standard | Bank | Function |
|--------|-----|-------------|------|----------|
| `sys_clk` | U22 | LVCMOS33 | 13 | 50 MHz oscillator (MRCC capable) |
| `sys_rst_n` | P4 | LVCMOS33 | 34 | User button SW2 (active low) |
| `led[0]` | T23 | LVCMOS33 | 14 | Core board LED 0 (D5, active low) |
| `led[1]` | R23 | LVCMOS33 | 14 | Core board LED 1 (D6, active low) |

### U2/U4 Connector Mapping

The U2 and U4 headers are 32x2 pin (64 pins each), with signal pins 7-60
(27 I/O pairs per header). On the DB_FPGA daughter board, the mating
connectors are labeled J2 and J3. **U2 mates with DB_FPGA J2, and U4 mates
with DB_FPGA J3** (verified by physical inspection). Note: DB_FPGA "IO" signal
numbering (e.g., J3_IO7) does not match physical pin numbers due to header
mirroring — always use the FPGA pin from the tables below.

From schematic `QMTECH_XC7A75T_100T_200T-CORE-BOARD-V01-20210109.pdf`:

**U2** (Banks 13, 14, 15 — active-high, LVCMOS33) — mates with DB_FPGA J2:

![U2 connector pinout](images/xc7a100t-u2-pinout.png)

Odd pins (left side of header) on the left, even pins (right side) on the right.

| Pin | FPGA | Pin | FPGA |
|:---:|:----:|:---:|:----:|
| 1 | GND | 2 | GND |
| 3 | 3V3 | 4 | 3V3 |
| 5 | GND | 6 | GND |
| 7 | D26 | 8 | E26 |
| 9 | D25 | 10 | E25 |
| 11 | G26 | 12 | H26 |
| 13 | E23 | 14 | F23 |
| 15 | F22 | 16 | G22 |
| 17 | J26 | 18 | J25 |
| 19 | G21 | 20 | G20 |
| 21 | H22 | 22 | H21 |
| 23 | J21 | 24 | K21 |
| 25 | K26 | 26 | K25 |
| 27 | K23 | 28 | K22 |
| 29 | M26 | 30 | N26 |
| 31 | L23 | 32 | L22 |
| 33 | P26 | 34 | R26 |
| 35 | M25 | 36 | M24 |
| 37 | N22 | 38 | N21 |
| 39 | P24 | 40 | P23 |
| 41 | P25 | 42 | R25 |
| 43 | T25 | 44 | T24 |
| 45 | V21 | 46 | U21 |
| 47 | W23 | 48 | V23 |
| 49 | Y23 | 50 | Y22 |
| 51 | AA25 | 52 | Y25 |
| 53 | AC24 | 54 | AB24 |
| 55 | Y21 | 56 | W21 |
| 57 | Y26 | 58 | W25 |
| 59 | AC26 | 60 | AB26 |
| 61 | GND | 62 | GND |
| 63 | VIN | 64 | VIN |

**U4** (Banks 34, 35 — active-high, LVCMOS33) — mates with DB_FPGA J3:

![U4 connector pinout](images/xc7a100t-u4-pinout.png)

| Pin | FPGA | Pin | FPGA |
|:---:|:----:|:---:|:----:|
| 1 | GND | 2 | GND |
| 3 | VCCO | 4 | VCCO |
| 5 | GND | 6 | GND |
| 7 | B5 | 8 | A5 |
| 9 | B4 | 10 | A4 |
| 11 | A3 | 12 | A2 |
| 13 | D4 | 14 | C4 |
| 15 | C2 | 16 | B2 |
| 17 | E5 | 18 | D5 |
| 19 | C1 | 20 | B1 |
| 21 | E1 | 22 | D1 |
| 23 | F2 | 24 | E2 |
| 25 | G4 | 26 | F4 |
| 27 | G2 | 28 | G1 |
| 29 | J4 | 30 | H4 |
| 31 | H2 | 32 | H1 |
| 33 | H9 | 34 | G9 |
| 35 | M2 | 36 | L2 |
| 37 | L5 | 38 | K5 |
| 39 | M4 | 40 | L4 |
| 41 | N3 | 42 | N2 |
| 43 | M6 | 44 | M5 |
| 45 | K1 | 46 | J1 |
| 47 | R3 | 48 | P3 |
| 49 | T4 | 50 | T3 |
| 51 | P6 | 52 | P5 |
| 53 | N1 | 54 | M1 |
| 55 | R1 | 56 | P1 |
| 57 | T2 | 58 | R2 |
| 59 | U2 | 60 | U1 |
| 61 | GND | 62 | GND |
| 63 | VIN | 64 | VIN |

27 I/O pairs per header (54 I/O pins each, pins 7-60, 108 total). Pins
1-2, 5-6, and 61-62 = ground; pins 3-4 = bank power (3V3 for U2,
VCCO_34_35 for U4); pins 63-64 = VIN (unregulated input power).
Several U4 pins are also bank VREF inputs (B2, G9, M5, P5) — these are
normal I/O when VREF is not used.

> **QMTECH 64-pin header invariant:** Across every QMTECH core board and
> daughter board with two 32×2 (64-pin) headers, the power/ground pins are
> always at the same positions: pins **1, 2, 5, 6, 61, 62 = GND**, pins
> **3, 4 = 3V3** (or bank VCCO), pins **63, 64 = VIN**, and pins **7–60**
> are I/O. Use this invariant when reading any QMTECH connector schematic.
> (NB: an earlier version of this doc placed I/O at pins 5–58 instead of
> 7–60, missing the second GND pair — that error is corrected here per
> the QMTECH schematic `QMTECH_XC7A75T_100T_200T-CORE-BOARD-V01-20210109.pdf`
> and `U2.png`/`U4.png`.)

### DB_FPGA Peripheral Pin Assignments (XC7A100T)

Derived by mapping the [EP4CGX150 cross-reference](qmtech-ep4cgx150-board.md#dbfpga-peripheral-to-connector-cross-reference)
connector pin numbers to XC7A100T FPGA pins via the tables above. The DB_FPGA
connector pinout is identical across all QMTECH core boards.

> **Note:** the FPGA-pin column in the tables below has been correct all
> along (back-traced through the DB_FPGA `J3_IO N` net names, which equal
> physical J3 pin N). Earlier revisions of these tables paired those FPGA
> pins with J3 pin numbers derived from the off-by-2 U4 table — those J3
> pin numbers were 2 lower than the actual J3 pin and have now been
> corrected. The V5 UART entry is the only one independently verified by
> hardware loopback test.

- **ETH, VGA, SD** are on DB_FPGA **J3** (mates with core board **U4**)
- **PMODs, JP1** are on DB_FPGA **J2** (mates with core board **U2**)
- **UART**: V4 CP2102N is on DB_FPGA **J2** (mates with **U2**); V5 RP2040 UART0 is on DB_FPGA **J3** (mates with **U4**)

**UART (V4: CP2102N on J2 pins 15/16, V5: RP2040 UART0 on J3 pins 7/8):**

| Signal | V4 DB_FPGA | V4 FPGA | V5 DB_FPGA | V5 FPGA |
|--------|:----------:|:-------:|:----------:|:-------:|
| TX (FPGA->bridge) | J2-15 (U2) | F22 | J3-8 (U4) | A5 |
| RX (bridge->FPGA) | J2-16 (U2) | G22 | J3-7 (U4) | B5 |

The RP2040 **UART0** bridge appears on the host as `/dev/ttyACM1` (DirtyJTAG
CDC0). It is the **working** JOP serial-download/console port — verified at
2 Mbaud (`download.py ... /dev/ttyACM1 2000000`). Port map on this board:
`ttyACM0` = Debug Probe, `ttyACM1` = DirtyJTAG CDC0 (FPGA UART0 bridge),
`ttyACM2` = DirtyJTAG CDC1 (GPIO MUX control).

A separate attempt to expose RP2040 **UART1** (GPIO4/5 → J2_IO42/IO41) was
abandoned — that path never became responsive regardless of FPGA pin
configuration (tested mirrored R25/P25 and direct T24/T25). It is unrelated
to the working UART0 bridge above.

**DirtyJTAG firmware note:** reliable full-speed download requires the
CDC↔UART bridge to be lossless. The stock `cdc_uart.c` RX→USB forwarding
batched with a `FULL_SWO_PACKET`/`n_checks>4` heuristic (from the SWO-trace
use case) and dropped the tail of small bursts — the 4-byte download
checksum came back short and test output lost characters, which hung large
downloads (`DoAll.jop`). Fixed by forwarding received bytes immediately and
clamping each `tud_cdc_n_write` to the contiguous span before the ring
wrap (pico-dirtyJtag master `36809d0`). Lowering the FPGA baud is **not**
the fix — it just moves the loss to the host→FPGA direction. See
[pico-dirtyjtag-setup.md](../pico-dirtyjtag-setup.md).

V5 note: RP2040 UART0 → DB_FPGA net `J3_IO7/IO8` → J3 pins 7/8 → U4 pins
7/8 → FPGA B5/A5. Verified by hardware loopback test (10/10 echo passes).
On QMTECH boards the `Jx_IO N` net name uses the same number as the
header pin (i.e. `J3_IO7` is on J3 pin 7), and J3 mates pin-for-pin with
core-board U4. (Older revisions of this doc paired UART0 with J3 pins
5/6 — those pins are GND on every QMTECH 64-pin header; the FPGA pin
B5/A5 was always right, only the J3 pin number was wrong.)
RP2040 UART0: GPIO0 (TX) -> B5, GPIO1 (RX) -> A5.
UART1: GPIO4 (TX) -> R25, GPIO5 (RX) -> P25 (unverified).
Requires `dsrdtr=True` and `dtr=True` when opening serial port.

**SD Card (DB_FPGA J3 -> core board U4):**

J3 pin numbers verified from `dbfpga-v4-sdcard.png` (J9 connector pins
1–9 carry nets `J3_IO14`, `J3_IO13`, `J3_IO12`, VDD, `J3_IO11`, VSS,
`J3_IO10`, `J3_IO9`, `J3_IO8`). Each `J3_IO N` net is on J3 pin N.

| Signal | J3 Pin | FPGA Pin |
|--------|:------:|:--------:|
| SD_CLK | 11 | A3 |
| SD_CMD | 12 | A2 |
| SD_DAT0 | 10 | A4 |
| SD_DAT1 | 9 | B4 |
| SD_DAT2 | 14 | C4 |
| SD_DAT3/CS | 13 | D4 |
| SD_CD | 8 | A5 |

**Ethernet (RTL8211EG, GMII — DB_FPGA J3 -> core board U4):**

| Signal | J3 Pin | FPGA Pin |
|--------|:------:|:--------:|
| MDC | 16 | B2 |
| MDIO | 15 | C2 |
| RESET_N | 26 | F4 |
| RXC | 37 | L5 |
| RXDV | 42 | N2 |
| RXD[0] | 41 | N3 |
| RXD[1] | 40 | L4 |
| RXD[2] | 39 | M4 |
| RXD[3] | 38 | K5 |
| RXD[4] | 36 | L2 |
| RXD[5] | 35 | M2 |
| RXD[6] | 34 | G9 |
| RXD[7] | 33 | H9 |
| RXER | 32 | H1 |
| GTXC | 29 | J4 |
| TXEN | 28 | G1 |
| TXER | 17 | E5 |
| TXD[0] | 27 | G2 |
| TXD[1] | 25 | G4 |
| TXD[2] | 24 | E2 |
| TXD[3] | 23 | F2 |
| TXD[4] | 21 | E1 |
| TXD[5] | 20 | B1 |
| TXD[6] | 19 | C1 |
| TXD[7] | 18 | D5 |

**VGA (RGB 5-6-5 — DB_FPGA J3 -> core board U4):**

J3 pin numbers verified from `dbfpga-v4-vga.png`: HS = `J3_IO44`,
VS = `J3_IO43`, RED MSB = `J3_IO57`, etc.

| Signal | J3 Pin | FPGA Pin |
|--------|:------:|:--------:|
| HS | 44 | M5 |
| VS | 43 | M6 |
| R[4] | 57 | T2 |
| R[3] | 56 | P1 |
| R[2] | 59 | U2 |
| R[1] | 58 | R2 |
| R[0] | 60 | U1 |
| G[5] | 51 | P6 |
| G[4] | 50 | T3 |
| G[3] | 53 | N1 |
| G[2] | 52 | P5 |
| G[1] | 54 | M1 |
| G[0] | 55 | R1 |
| B[4] | 46 | J1 |
| B[3] | 45 | K1 |
| B[2] | 48 | P3 |
| B[1] | 47 | R3 |
| B[0] | 49 | T4 |

## JOP Configuration

This board uses the same MT41K128M16 DDR3 chip as the Alchitry Au V2 and
Wukong V3. The unified `JopTop` supports this board via three presets:

```bash
# Serial boot, DDR3, single-core
sbt "runMain jop.system.JopTopVerilog xc7a100tDbSerial"

# Full I/O (Ethernet + VGA + SD + DSP imul), single-core
sbt "runMain jop.system.JopTopVerilog xc7a100tDbFull"

# SMP with N cores
sbt "runMain jop.system.JopTopVerilog xc7a100tDbSmp cores=4"
```

Board definitions: `boards/qmtech-xc7a100t.toml` + `boards/qmtech-fpga-db-v5.toml` (V5 with RP2040).
Assembly: `boards/assemblies/qmtech-xc7a100t-db-v5.toml`.

### Build & Serial Download (working — verified 2026-07-25)

The DDR3 build is complete and verified on hardware: the full JVM test
suite (`DoAll.jop`, 66 tests) passes over serial download at **2 Mbaud**,
DDR3, single-core. Post-route WNS ≈ +0.07 ns.

```bash
cd fpga/qmtech-xc7a100t-dbfpga-v5

# One-time: generate the MIG IP (the PLL is the design's, built with it)
make ddr3-create-ip

# Generate Verilog + build bitstream
make ddr3-build

# Program the FPGA (DirtyJTAG RP2040 on DB_FPGA V5)
make ddr3-program

# Download a .jop over the RP2040 UART0 bridge (/dev/ttyACM1, 2 Mbaud)
python3 ../../fpga/scripts/download.py -e \
  ../../java/apps/JvmTests/DoAll.jop /dev/ttyACM1 2000000
```

**Reprogram before every download.** Once JOP boots it stops sending the
`0xAA` ready byte, so a second `download.py` against a running JOP just
times out. Re-run `make ddr3-program` (which resets the FPGA back into the
boot handshake) before each download.

The serial loader has **no per-byte handshake** — the host free-streams
and the FPGA counts words until `heap == size`, so a single dropped byte
hangs the FPGA forever (no checksum, then a host-side timeout). Reliable
full-speed transfer therefore depends on a lossless USB↔UART bridge; see
the DirtyJTAG firmware note below.

### Address Flow

Same as Alchitry Au V2:

```
JOP pipeline → BmbMemoryController → BMB bus → BmbCacheBridge → LruCacheCore → CacheToMigAdapter → MIG
  28-bit word     (aoutAddr<<2).resized   30-bit byte   addr(27:0)→28-bit   28-bit cache    28-bit MIG
  [27:26]=type                            [29:28]=00    strips type bits     line addr       app_addr
```

## FPGA Resource Budget

XC7A100T vs other JOP platforms:

| Resource | XC7A100T | XC7A35T (Au V2) | EP4CGX150 |
|----------|:--------:|:---------------:|:---------:|
| LUTs / LEs | 63,400 | 20,800 | 149,760 |
| Block RAM | 4,860 Kbit | 1,800 Kbit | 6,635 Kbit |
| DSP / Mult | 240 | 90 | 360 |

Expected JOP capacity on XC7A100T (based on Wukong V3 builds):

| Config | LUTs (est.) | % of XC7A100T |
|--------|:-----------:|:-------------:|
| 1-core + DDR3 cache | ~4,000 | 6% |
| 4-core SMP | ~18,000 | 28% |
| 8-core SMP | ~36,000 | 57% |
| 12-core SMP | ~54,000 | 85% |

The XC7A100T has 3x the logic of the Alchitry Au V2's XC7A35T, making 8-core
SMP feasible.

## FPGA I/O Banks

| Bank | Voltage | Primary Function |
|------|---------|------------------|
| 13 | 3.3V | SYS_CLK (U22) + U2 connector (Bank 13 GPIO) |
| 14 | 3.3V | LEDs (T23, R23) + U2 connector (Bank 14 GPIO) |
| 15 | 3.3V | U2 connector (Bank 15 GPIO) |
| 16 | 1.35V | DDR3 (all: address, data, control, DQS, DM, clock) |
| 34 | 3.3V | U4 connector (Bank 34 GPIO) + user button (P4) |
| 35 | 3.3V | U4 connector (Bank 35 GPIO) |

Bank 34/35 VCCO is configurable: remove R14/R15 (0-ohm) and inject custom
voltage (e.g., 2.5V or 1.8V) via U4 pins 3-4.

## Power

- **Input**: 5V DC via DC-050 jack (5.5mm x 2.1mm) or U2/U4 VIN pins
- **Current**: 2A recommended
- **1.0V** (VCCINT): MP8712 DC/DC
- **1.8V** (VCCAUX): TPS563201
- **1.5V** (mixed): TPS563201
- **3.3V** (I/O + config): TPS563201
- **VCCO_34_35**: TPS563201, default 3.3V, disconnectable via R14/R15
- **D4**: Green LED, 3.3V power indicator
- **D1**: Red LED, FPGA_DONE indicator

## Example Projects

In `/srv/git/qmtech/QMTECH_XC7A75T-100T-200T_Core_Board/XC7A100T/Software_XC7A100T/`:

| Project | Description |
|---------|-------------|
| Test01_led_key | LED blink + button test (50 MHz reference) |
| Test04_DDR3_mig_7series | Xilinx MIG DDR3 controller + traffic generator |

For DB_FPGA peripheral examples, see `/srv/git/qmtech/CYCLONE_IV_EP4CE15/Software/`
(same daughter board, different FPGA pin assignments).

## Daughter Board

Connects to [QMTECH DB_FPGA daughter board](qmtech-db-fpga.md) via U2/U4 headers.
The U2/U4 connector mapping above provides the FPGA pin for each connector pin.
To determine DB_FPGA peripheral pin assignments for this core board, cross-reference
the DB_FPGA connector pinout with the tables above.

For reference, the EP4CGX150 core board's [cross-reference table](qmtech-ep4cgx150-board.md#dbfpga-peripheral-to-connector-cross-reference)
shows which DB_FPGA connector pins correspond to which peripherals — the connector
pin numbers are the same across all QMTECH core boards, only the FPGA pin names differ.
