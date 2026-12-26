# QMTECH DB_FPGA V4

Daughter board for QMTECH FPGA core boards (V4 variant with CP2102N USB-UART).

Schematic: `QMTECH_DB_For_FPGA_V04.pdf` in `/srv/git/qmtech/DB_FPGA/`

Used with the **EP4CGX150** as the primary JOP platform.

See [DB_FPGA overview](qmtech-db-fpga.md) for version comparison.

## Peripherals

| Peripheral | Component | Connector | JOP component |
|------------|-----------|:---------:|---------------|
| UART | CP2102N USB-to-UART, Mini USB → `/dev/ttyUSB0` | J2:15/16 | `Uart` (up to 2 Mbaud) |
| Ethernet | RTL8211EG PHY, GMII 8-bit | J3 | `Eth` + `Mdio` |
| VGA | Direct RGB 5-6-5, 15-pin D-sub | J3 | `VgaText` (80×30) |
| SD card | microSD, native 4-bit / SPI | J3 | `SdNative` / `SdSpi` |
| 7-segment | 3-digit 2352B, multiplexed | J2 | — |
| LEDs | 5× active-low (LED2-6) | J2 | — |
| Buttons | SW1 (J3) + SW2-SW5 (J2), active-low, FPGA-accessible | J2/J3 | — |
| PMOD | J10, J11 (12-pin each), JP1 (18-pin) | J2 | — |

## Pin Assignments

`Jx_IO N` net name = physical Jx pin N. Pin resolution: DB_FPGA pin → core board connector pin → FPGA pin.
The Jx pin columns below are physical pin numbers. Until 2026-12-22 they were
two lower, the numbering the board definitions dropped on 2026-09-10 (item 151); the
FPGA pin columns were right throughout.

### UART (CP2102N, on J2)

![CP2102N UART schematic (V4, on J2)](images/dbfpga-v4-cp2102n.png)

| Signal | J2 Pin | EP4CGX150 | XC7A100T |
|--------|:------:|:---------:|:--------:|
| TXD (bridge → FPGA RX) | 15 | AD20 | F22 |
| RXD (FPGA TX → bridge) | 16 | AE21 | G22 |

### Ethernet (RTL8211EG, GMII) — on J3

![Ethernet schematic (V4, on J3)](images/dbfpga-v4-ethernet.png)

**Management:**

| Signal | J3 Pin | EP4CGX150 | XC7A100T |
|--------|:------:|:---------:|:--------:|
| MDC | 16 | A20 | B2 |
| MDIO | 15 | A21 | C2 |
| RESET_N | 26 | A15 | F4 |

**Transmit path:**

| Signal | J3 Pin | EP4CGX150 | XC7A100T |
|--------|:------:|:---------:|:--------:|
| GTX_CLK | 29 | C13 | J4 |
| TX_CLK | 22 | B17 | D1 |
| TX_EN | 28 | C14 | G1 |
| TX_ER | 17 | A19 | E5 |
| TXD[0] | 27 | C15 | G2 |
| TXD[1] | 25 | B15 | G4 |
| TXD[2] | 24 | A16 | E2 |
| TXD[3] | 23 | A17 | F2 |
| TXD[4] | 21 | C16 | E1 |
| TXD[5] | 20 | B18 | B1 |
| TXD[6] | 19 | C17 | C1 |
| TXD[7] | 18 | A18 | D5 |

**Receive path:**

| Signal | J3 Pin | EP4CGX150 | XC7A100T |
|--------|:------:|:---------:|:--------:|
| RX_CLK | 37 | B10 | L5 |
| RX_DV | 42 | A8 | N2 |
| RX_ER | 32 | C11 | H1 |
| RXD[0] | 41 | A9 | N3 |
| RXD[1] | 40 | B9 | L4 |
| RXD[2] | 39 | C10 | M4 |
| RXD[3] | 38 | A10 | K5 |
| RXD[4] | 36 | A11 | L2 |
| RXD[5] | 35 | B11 | M2 |
| RXD[6] | 34 | A12 | G9 |
| RXD[7] | 33 | A13 | H9 |

GMII TX requires 125 MHz clock on GTX_CLK (FPGA PLL). RX_CLK is source-synchronous from PHY.

With the EP4CGX150 core this PHY runs at 100 Mb/s, MII: TXD[3:0] and RXD[3:0],
both clocks from the PHY, GTX_CLK unused (`ep4cgx150DbFull`, 2026-10-12). At
1 Gb/s the module's RX_CLK ball, B10, picks up an extra edge when six or more
RXD lines rise together, and 3-5 % of frames failed CRC (status item 166).

### VGA (RGB 5-6-5) — on J3

![VGA schematic (V4, on J3)](images/dbfpga-v4-vga.png)

| Signal | J3 Pin | EP4CGX150 | XC7A100T |
|--------|:------:|:---------:|:--------:|
| HS | 44 | A6 | M5 |
| VS | 43 | A7 | M6 |
| R[4] | 57 | D1 | T2 |
| R[3] | 56 | B1 | P1 |
| R[2] | 59 | E2 | U2 |
| R[1] | 58 | C1 | R2 |
| R[0] | 60 | E1 | U1 |
| G[5] | 51 | C5 | P6 |
| G[4] | 50 | A4 | T3 |
| G[3] | 53 | A3 | N1 |
| G[2] | 52 | C4 | P5 |
| G[1] | 54 | A2 | M1 |
| G[0] | 55 | B2 | R1 |
| B[4] | 46 | B6 | J1 |
| B[3] | 45 | B7 | K1 |
| B[2] | 48 | A5 | P3 |
| B[1] | 47 | B5 | R3 |
| B[0] | 49 | B4 | T4 |

Pixel clock: 25 MHz for 640×480@60 Hz (FPGA PLL).

### SD Card (Native 4-bit / SPI) — on J3

![SD Card schematic (V4, on J3)](images/dbfpga-v4-sdcard.png)

| Signal | J3 Pin | EP4CGX150 | XC7A100T | Native | SPI |
|--------|:------:|:---------:|:--------:|--------|-----|
| CLK | 11 | B21 | A3 | SD_CLK | SPI_CLK |
| CMD | 12 | A22 | A2 | CMD | MOSI |
| DAT[0] | 10 | A23 | A4 | DAT0 | MISO |
| DAT[1] | 9 | B23 | B4 | DAT1 | — |
| DAT[2] | 14 | B19 | C4 | DAT2 | — |
| DAT[3] | 13 | C19 | D4 | DAT3/CS | CS |
| CD | 8 | B22 | A5 | Detect | Detect |

Note: V5 gives J3:8 to the RP2040's UART0 RX (GPIO1) and leaves its card detect
unconnected (pull-up only), so only V4 has an FPGA-readable card detect.

### 7-Segment Display (3-digit 2352B, active-low) — on J2

![7-segment display schematic (V4, on J2)](images/dbfpga-v4-7seg.png)

| Signal | J2 Pin | EP4CGX150 | XC7A100T |
|--------|:------:|:---------:|:--------:|
| Segment A | 31 | AF15 | L23 |
| Segment B | 26 | AD18 | K25 |
| Segment C | 28 | AF17 | K22 |
| Segment D | 32 | AF16 | L22 |
| Segment E | 34 | AD16 | R26 |
| Segment F | 29 | AC17 | M26 |
| Segment G | 25 | AC18 | K26 |
| Decimal point | 30 | AD17 | N26 |
| Digit 1 sel | 33 | AC16 | P26 |
| Digit 2 sel | 27 | AE17 | K23 |
| Digit 3 sel | 35 | AE14 | M25 |

### LEDs (active-low) — on J2

![LED schematic (V4, on J2)](images/dbfpga-v4-led.png)

| Signal | J2 Pin | EP4CGX150 | XC7A100T |
|--------|:------:|:---------:|:--------:|
| LED[2] | 40 | AD14 | P23 |
| LED[3] | 39 | AC14 | P24 |
| LED[4] | 38 | AD15 | N21 |
| LED[5] | 37 | AC15 | N22 |
| LED[6] | 36 | AE15 | M24 |

### Buttons (active-low) — SW1 on J3, SW2-SW5 on J2

![Switches schematic (V4)](images/dbfpga-v4-switches.png)

| Signal | Pin | EP4CGX150 | XC7A100T |
|--------|:---:|:---------:|:--------:|
| SW1 | J3:7 | C21 | B5 |
| SW2 | J2:44 | AD10 | T24 |
| SW3 | J2:43 | AC10 | T25 |
| SW4 | J2:42 | AF12 | R25 |
| SW5 | J2:41 | AF11 | P25 |

### PMOD J10 (12-pin, 2×6) — on J2

![PMOD J10/J11 schematic (V4, on J2)](images/dbfpga-v4-j10-j11.png)

| PMOD Pin | J2 Pin | EP4CGX150 | XC7A100T |
|:--------:|:------:|:---------:|:--------:|
| 1 | 17 | AF20 | J26 |
| 2 | 19 | AE19 | G21 |
| 3 | 21 | AC19 | H22 |
| 4 | 23 | AE18 | J21 |
| 7 | 18 | AF21 | J25 |
| 8 | 20 | AF19 | G20 |
| 9 | 22 | AD19 | H21 |
| 10 | 24 | AF18 | K21 |

Pins 5/6 = GND, 11/12 = 3.3V. No peripheral conflicts.

### PMOD J11 (12-pin, 2×6) — on J2

| PMOD Pin | J2 Pin | EP4CGX150 | XC7A100T |
|:--------:|:------:|:---------:|:--------:|
| 1 | 7 | AF24 | D26 |
| 2 | 9 | AC21 | D25 |
| 3 | 11 | AE23 | G26 |
| 4 | 13 | AE22 | E23 |
| 7 | 8 | AF25 | E26 |
| 8 | 10 | AD21 | E25 |
| 9 | 12 | AF23 | H26 |
| 10 | 14 | AF22 | F23 |

Pins 5/6 = GND, 11/12 = 3.3V. No peripheral conflicts.

### JP1 GPIO Header (18-pin, 2×9) — on J2

![JP1 header schematic (V4, on J2)](images/dbfpga-v4-jp1.png)

| JP1 Pin | J2 Pin | EP4CGX150 | XC7A100T |
|:-------:|:------:|:---------:|:--------:|
| 1 | — | 3.3V | 3.3V |
| 2 | — | GND | GND |
| 3 | 60 | AD4 | AB26 |
| 4 | 59 | AC4 | AC26 |
| 5 | 58 | AE3 | W25 |
| 6 | 57 | AD3 | Y26 |
| 7 | 56 | AF5 | W21 |
| 8 | 55 | AF4 | Y21 |
| 9 | 54 | AD6 | AB24 |
| 10 | 53 | AD5 | AC24 |
| 11 | 52 | AE6 | Y25 |
| 12 | 51 | AE5 | AA25 |
| 13 | 50 | AF6 | Y22 |
| 14 | 49 | AE7 | Y23 |
| 15 | 48 | AF8 | V23 |
| 16 | 47 | AF7 | W23 |
| 17 | 46 | AF9 | U21 |
| 18 | 45 | AE9 | V21 |

Pins 3/4 have 4.7K pull-ups. No peripheral conflicts (VGA is on J3).

## Power

- 3.3V from core board via headers
- Ethernet PHY: 1.0V + 3.3V analog, 100 nF decoupling, 4.7 µF bulk
- 4.7 kΩ pull-ups on MDIO
- 330 Ω current-limiting on LEDs
