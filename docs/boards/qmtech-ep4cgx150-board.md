# QMTECH EP4CGX150 Core Board

## Overview

Primary JOP development platform. QMTECH EP4CGX150DF27 core board with onboard
SDR SDRAM. Connects to the [DB_FPGA daughter board](qmtech-db-fpga.md) via dual
32x2 pin headers (U4, U5) for Ethernet, UART, VGA, and SD card.
U4 mates with DB_FPGA J3, U5 mates with DB_FPGA J2.

GitHub: <https://github.com/ChinaQMTECH/EP4CGX150DF27_CORE_BOARD>

Reference files: `/srv/git/qmtech/EP4CGX150DF27_CORE_BOARD/`

Schematic: `QMTECH_EP4CGX150DF27_V2.pdf` (core board V2)

## FPGA

- **Device**: Altera Cyclone IV GX — EP4CGX150DF27I7
- **Logic Elements**: 149,760
- **Block RAM**: 6,635 Kbit (504 M9K blocks)
- **Multipliers**: 360 (18x18)
- **PLLs**: 6
- **GX Transceivers**: 4 (3.125 Gbps)
- **Package**: 672-pin FBGA (DF27)
- **Temperature**: Industrial (-40 to +100 C)
- **Speed grade**: 7
- **Core voltage**: 1.2V
- **I/O standard**: 3.3V LVCMOS (general purpose)

## Clock

- **Oscillator**: 50 MHz (PIN_B14)
- **PLL** (`ep4cgx150_pll`, instance `pll`): 50 MHz input. Each design
  defines its own (`JopConfig.ep4cgx150Pll`), and the ALTPLL builder writes it
  into `build/<config>/ip/` (status item 173); outputs in this order, only
  those the design uses:
  - c0: the system clock (JOP cores, memory controller) -- 80 MHz single-core,
    60/50/36 MHz at 4/8/12 cores
  - c1 (SDR): the same frequency, -3000 ps -- SDRAM clock output
  - c2 (VGA designs): 25 MHz -- VGA pixel clock (640x480@60Hz)
- **Ethernet PLL** (`pll_125`, instance `ethPll`): 50 MHz → 125 MHz for the
  GMII TX clock -- a GMII design's second PLL (`JopConfig.gmii125Pll`), since
  125 and 80 MHz cannot share a VCO; MII designs have none

The -3000 ps is a delay, not an angle, at every clock: it sets the SDRAM
chip's setup/hold margins, and a sweep found -4000 ps made no difference.
Quartus implements it at the nearest phase step its VCO offers (-3125 ps at
80 MHz).

## SDR SDRAM

**Component**: Winbond W9825G6JH6 — 256 Mbit (32 MB), 16-bit data bus.

| Parameter | Value |
|-----------|-------|
| Capacity | 256 Mbit (32 MB) |
| Data width | 16-bit |
| Row address | 13-bit (8192 rows) |
| Column address | 9-bit (512 columns) |
| Banks | 4 (2-bit bank address) |
| CAS latency | 3 |
| Speed grade | -6 (6ns CAS, 166 MHz max) |
| I/O standard | 3.3V LVCMOS |

**Address space**: 2^13 rows x 2^9 columns x 4 banks x 16 bits = 256 Mbit = 32 MB

**JOP SDRAM interface** (`BmbSdramCtrl32`): The JOP BMB bus is 32-bit but the
SDRAM is 16-bit. BmbSdramCtrl32 implements a 32-to-16-bit bridge that splits
each 32-bit word into two 16-bit SDRAM accesses. Burst reads (4-word BC fill,
4-element array cache fill) use SDRAM page-mode bursts for efficiency.

The SDRAM controller is an Altera-provided tri-state controller BlackBox
(`altera_sdram_tri_controller`) rather than SpinalHDL's `SdramCtrl`, which
had CKE gating issues under SMP backpressure (see `docs/sdr-sdram-gc-hang.md`).

### Pin Assignments

From `fpga/qmtech-ep4cgx150-sdram/jop_sdram.qsf`:

**SDRAM clock**: PIN_E22

**Control signals:**

| Signal | Pin |
|--------|-----|
| `sdram_CSn` | PIN_H26 |
| `sdram_CKE` | PIN_K24 |
| `sdram_WEn` | PIN_G25 |
| `sdram_RASn` | PIN_H25 |
| `sdram_CASn` | PIN_G26 |

**Bank address:**

| Signal | Pin |
|--------|-----|
| `sdram_BA[0]` | PIN_J25 |
| `sdram_BA[1]` | PIN_J26 |

**Address bus [12:0]:**

| Signal | Pin |
|--------|-----|
| `sdram_ADDR[0]` | PIN_L25 |
| `sdram_ADDR[1]` | PIN_L26 |
| `sdram_ADDR[2]` | PIN_M25 |
| `sdram_ADDR[3]` | PIN_M26 |
| `sdram_ADDR[4]` | PIN_N22 |
| `sdram_ADDR[5]` | PIN_N23 |
| `sdram_ADDR[6]` | PIN_N24 |
| `sdram_ADDR[7]` | PIN_M22 |
| `sdram_ADDR[8]` | PIN_M24 |
| `sdram_ADDR[9]` | PIN_L23 |
| `sdram_ADDR[10]` | PIN_K26 |
| `sdram_ADDR[11]` | PIN_L24 |
| `sdram_ADDR[12]` | PIN_K23 |

**Data mask:**

| Signal | Pin |
|--------|-----|
| `sdram_DQM[0]` | PIN_F26 |
| `sdram_DQM[1]` | PIN_H24 |

**Data bus [15:0]:**

| Signal | Pin |
|--------|-----|
| `sdram_DQ[0]` | PIN_B25 |
| `sdram_DQ[1]` | PIN_B26 |
| `sdram_DQ[2]` | PIN_C25 |
| `sdram_DQ[3]` | PIN_C26 |
| `sdram_DQ[4]` | PIN_D25 |
| `sdram_DQ[5]` | PIN_D26 |
| `sdram_DQ[6]` | PIN_E25 |
| `sdram_DQ[7]` | PIN_E26 |
| `sdram_DQ[8]` | PIN_H23 |
| `sdram_DQ[9]` | PIN_G24 |
| `sdram_DQ[10]` | PIN_G22 |
| `sdram_DQ[11]` | PIN_F24 |
| `sdram_DQ[12]` | PIN_F23 |
| `sdram_DQ[13]` | PIN_E24 |
| `sdram_DQ[14]` | PIN_D24 |
| `sdram_DQ[15]` | PIN_C24 |

### Other Pins

| Signal | Pin | Function | Designator |
|--------|-----|----------|-----|
| `clk_in` | PIN_B14 | 50 MHz oscillator | Y1 |
| `led[0]` | PIN_A25 | Core board LED 0 | D1 |
| `led[1]` | PIN_A24 | Core board LED 1 | D2 |
| `sw[0]` | PIN_AD23 | Core board push switch 0 | SW1 |
| `sw[1]` | PIN_AD24 | Core board push switch 1 | SW2 |

![LEDS](images/ep4cgx150-leds.png)
- D3 (Furthest from U4) - 3V3 power indicator.

![SWITCHES](images/ep4cgx150-switches.png)
- SW3 (Nearest to U5) - wired to nCONFIG and reloads fpga from flash.

UART, Ethernet, VGA, and SD card pins are on the DB_FPGA daughter board.
See [QMTECH DB_FPGA Daughter Board](qmtech-db-fpga.md) for pin assignments.

## JOP Configuration

The single-core configuration is the `ep4cgx150Serial` preset,
`presets/qmtech-ep4cgx150-db-v4/ep4cgx150Serial.toml`: SDR SDRAM, serial boot,
80 MHz, console on the CP2102N, card table and backend fill on. The DB_FPGA
presets (`ep4cgx150DbFull` and the V5 variants) add Ethernet, VGA and SD.

What a build actually contains is printed in its summary,
`build/<config>/rtl/<Entity>.summary.txt` — preset, clock, PLL (generated per
build into `build/<config>/ip/ep4cgx150_pll.v`), baud, devices and microcode. Read
that rather than restating values here: `JopTop` overrides some `memConfig`
fields a preset declares (status [item 130](../current-status.md#item-130)).

### Address Flow

```
JOP pipeline → BmbMemoryController → BMB bus → BmbSdramCtrl32 → SDRAM
  25-bit word     (aoutAddr<<2).resized   27-bit byte   32→16 bridge    16-bit
  [24:23]=type                            [26:25]=00    2 accesses      W9825G6JH6
```

## SMP Scaling

Validated on hardware with `SmpGcTest` (`SMPGC OK`), each core count at the
clock its own preset sets (`make smp CORES=N`, plus `MHZ=36` at 12):

| Cores | Clock | Status |
|:-----:|:-----:|--------|
| 1 | 60 MHz | `SMPGC OK` |
| 4 | 60 MHz | `SMPGC OK` |
| 8 | 50 MHz | `SMPGC OK` |
| 12 | 36 MHz | `SMPGC OK`; routes only with the method cache cut to `mcache=14/5` |
| 16 | — | **does not fit**: 182,501 LE against the device's 149,760 |

The clock falls with core count because the BMB arbiter sets the critical path
(status [item 5](../current-status.md#item-5)). Measured there: 1 core 7,870 LE,
2 cores 19,439 LE, 4 cores 38,372 LE. `JopCluster`'s `require(cpuCnt <= 16)` is
an architectural ceiling (the GC root port's core field is 4 bits), not a fit
result. Two cores at the 80 MHz default miss timing by 0.155 ns; 60 MHz closes.

Until 2026-10-13 this section listed 1-16 cores as "Working" at 80-100 MHz, 16
of them at 86 % LE; nothing in the tree supports those figures, and 16 has never
been built successfully (status [item 108](../current-status.md#item-108)).

### SDRAM Bandwidth Under SMP

SDR SDRAM at 80-100 MHz with 16-bit bus:
- Peak bandwidth: 100 MHz x 2 bytes = 200 MB/s
- Effective (with row activation, refresh, 32→16 bridge overhead): ~100-130 MB/s

With N cores sharing the SDRAM through a round-robin arbiter:
- Per-core bandwidth depends on method cache, object cache, and array cache hit rates
- Cache hit rates are typically >90% for compute-bound JOP workloads
- Main SDRAM pressure comes from: BC fill (miss), GC handle scanning, memCopy

The 32→16-bit bridge means every 32-bit access requires 2 SDRAM cycles. Burst
reads (BC fill = 4 words = 8 SDRAM accesses) amortize row-activation overhead.

## Configuration and Boot

**JTAG programming**: USB-Blaster via JTAG header on core board.

**Flash boot**: EPCS128 serial configuration flash. **It cannot currently be
built**: the tops that generated flash-boot bitstreams were deleted in `7258661`
(2026-03-13) and no preset sets `BootMode.Flash` (status
[item 82](../current-status.md#item-82)). What it did — the flash holds both the
FPGA bitstream and the JOP application binary:
- Offset 0x000000: FPGA bitstream (.rpd format)
- Offset 0x800000: JOP application (.jop binary)
- See `fpga/scripts/make_flash_image.py` for image creation

**Serial boot**: Default mode. FPGA loads via JTAG, then JOP application is
downloaded over UART at 2 Mbaud using `fpga/scripts/download.py`.

The download protocol streams all 32-bit words (MSB-first) without per-byte
echo, then verifies an XOR checksum:

1. Host streams all words as raw bytes in 4 KB chunks (~190 KB/s at 2 Mbaud)
2. FPGA computes running XOR checksum as each word is stored to SDRAM
3. FPGA sends 4-byte XOR checksum back (MSB-first)
4. Host verifies checksum — sends ACK (0x00) on match, NACK (0xFF) on mismatch
5. On NACK, FPGA resets and host retries (up to 3 attempts)
6. On ACK, FPGA boots the downloaded application

## FPGA Build

All build files are in `fpga/qmtech-ep4cgx150-sdram/`.

| Target | Command | Description |
|--------|---------|-------------|
| Single-core | `make all` | microcode + generate + build (`ep4cgx150Serial`) |
| Single-core, end to end | `make full` | the above + program + download + monitor |
| SMP | `make smp CORES=N`, `make smp-program`, `make smp-verify` | `ep4cgx150Smp N`; `smp-verify` runs `SmpGcTest` through `hw_verify` |
| DB_FPGA | `make dbfpga`, `make dbfpga-program` | `ep4cgx150DbFull`: Ethernet (MII, 100 Mb/s) + VGA text + SD |
| DB_FPGA, VGA DMA | `make dbfpga-vgadma` | `ep4cgx150DbVgaDma`; misses timing by 1.011 ns (status item 73) |
| Microcode fallbacks | `make mc-fallback` | `ep4cgx150McFallback`, coverage for the microcode implementations |
| GPIO | `make gpio` | `ep4cgx150Gpio`, the serial design with a GPIO on the DB_FPGA V4's seven-segment display |
| Two GPIOs | `make two-gpio` | `ep4cgx150TwoGpio`, that and a second GPIO on the V4's five LEDs |

Everything is generated into `build/<config>/`, including the constraints:
`build/<config>/quartus/*.sdc` (50 MHz input, PLL-derived clocks, the PHY clocks
created and grouped) and the pin assignments in the `.qsf`. The flash-boot
targets are gone with flash boot itself (status item 82).

## SignalTap Debug

The hand-written QSF this section describes is gone: projects are generated
now, with `ENABLE_SIGNALTAP OFF` and no SignalTap configuration. What it had —
a 96-signal SignalTap II configuration (commented out by default). Signals include memory controller state, BMB bus handshake, SDRAM
bus, microcode PC, and Java bytecode PC. Useful for debugging SDRAM timing
issues and pipeline stalls. Enable by uncommenting the SignalTap section in
`jop_sdram.qsf`.

## U4/U5 Connector Mapping

The U4 and U5 headers are 32x2 pin (64 pins each) at 0.1" pitch. These
connect the core board to daughter boards (e.g. DB_FPGA). U4 mates with
DB_FPGA J3, U5 mates with DB_FPGA J2.

From core board schematic `QMTECH-EP4CGX150GX-CORE-BOARD-V01`.

**U4** (Banks 5, 6, 7 -- mates with DB_FPGA J3):

![EP4CGX150 U4 Connector Pinout](images/ep4cgx150-u4-pinout.png)

Carries ETH, VGA, SD card signals when DB_FPGA is attached.

**U5** (Banks 3, 4 -- mates with DB_FPGA J2):

![EP4CGX150 U5 Connector Pinout](images/ep4cgx150-u5-pinout.png)

Carries CP2102N UART, 7-segment display, LEDs, PMODs J10/J11, JP1 signals when DB_FPGA is attached.

| Pin | U4 | U5 |
|:---:|:----:|:----:|
| 1 | GND | GND |
| 2 | GND | GND |
| 3 | 3V3 | 3V3 |
| 4 | 3V3 | 3V3 |
| 5 | GND | GND |
| 6 | GND | GND |
| 7 | C21 | AF24 |
| 8 | B22 | AF25 |
| 9 | B23 | AC21 |
| 10 | A23 | AD21 |
| 11 | B21 | AE23 |
| 12 | A22 | AF23 |
| 13 | C19 | AE22 |
| 14 | B19 | AF22 |
| 15 | A21 | AD20 |
| 16 | A20 | AE21 |
| 17 | A19 | AF20 |
| 18 | A18 | AF21 |
| 19 | C17 | AE19 |
| 20 | B18 | AF19 |
| 21 | C16 | AC19 |
| 22 | B17 | AD19 |
| 23 | A17 | AE18 |
| 24 | A16 | AF18 |
| 25 | B15 | AC18 |
| 26 | A15 | AD18 |
| 27 | C15 | AE17 |
| 28 | C14 | AF17 |
| 29 | C13 | AC17 |
| 30 | B13 | AD17 |
| 31 | C12 | AF15 |
| 32 | C11 | AF16 |
| 33 | A13 | AC16 |
| 34 | A12 | AD16 |
| 35 | B11 | AE14 |
| 36 | A11 | AE15 |
| 37 | B10 | AC15 |
| 38 | A10 | AD15 |
| 39 | C10 | AC14 |
| 40 | B9 | AD14 |
| 41 | A9 | AF11 |
| 42 | A8 | AF12 |
| 43 | A7 | AC10 |
| 44 | A6 | AD10 |
| 45 | B7 | AE9 |
| 46 | B6 | AF9 |
| 47 | B5 | AF7 |
| 48 | A5 | AF8 |
| 49 | B4 | AE7 |
| 50 | A4 | AF6 |
| 51 | C5 | AE5 |
| 52 | C4 | AE6 |
| 53 | A3 | AD5 |
| 54 | A2 | AD6 |
| 55 | B2 | AF4 |
| 56 | B1 | AF5 |
| 57 | D1 | AD3 |
| 58 | C1 | AE3 |
| 59 | E2 | AC4 |
| 60 | E1 | AD4 |
| 61 | GND | GND |
| 62 | GND | GND |
| 63 | VIN | VIN |
| 64 | VIN | VIN |



27 I/O pairs per header (54 I/O pins each, 108 total). Pins 1-2, 5-6 and
61-62 = GND, 3-4 = 3V3, 7-60 = I/O signals, 63-64 = VIN.

### DB_FPGA Peripheral to Connector Cross-Reference

The DB_FPGA daughter board's peripherals map to these connector pins.
Connector names are DB_FPGA designators: J2 resolves through U5 (Banks 3,4),
J3 resolves through U4 (Banks 5,6,7). Pin numbers are physical connector
pin numbers, as in `boards/`.

| Function | Connector | Pins | FPGA Pins |
|----------|:---------:|------|-----------|
| UART TX | J2 | 15 | AD20 |
| UART RX | J2 | 16 | AE21 |
| SD CLK | J3 | 11 | B21 |
| SD CMD | J3 | 12 | A22 |
| SD DAT0 | J3 | 10 | A23 |
| SD DAT1 | J3 | 9 | B23 |
| SD DAT2 | J3 | 14 | B19 |
| SD DAT3/CS | J3 | 13 | C19 |
| SD CD | J3 | 8 | B22 |
| ETH MDC | J3 | 16 | A20 |
| ETH MDIO | J3 | 15 | A21 |
| ETH RESET | J3 | 26 | A15 |
| ETH RXC | J3 | 37 | B10 |
| ETH RXDV | J3 | 42 | A8 |
| ETH RXD[0:7] | J3 | 41-33 | A9,B9,C10,A10,A11,B11,A12,A13 |
| ETH RXER | J3 | 32 | C11 |
| ETH GTXC | J3 | 29 | C13 |
| ETH TXEN | J3 | 28 | C14 |
| ETH TXER | J3 | 17 | A19 |
| ETH TXD[0:7] | J3 | 27-18 | C15,B15,A16,A17,C16,B18,C17,A18 |
| VGA HS | J3 | 44 | A6 |
| VGA VS | J3 | 43 | A7 |
| VGA R[4:0] | J3 | 60,58,59,56,57 | E1,C1,E2,B1,D1 |
| VGA G[5:0] | J3 | 55,54,52,53,50,51 | B2,A2,C4,A3,A4,C5 |
| VGA B[4:0] | J3 | 49,47,48,45,46 | B4,B5,A5,B7,B6 |
| 7-Seg data | J2 | 31,26,28,32,34,29,25,30 | AF15,AD18,AF17,AF16,AD16,AC17,AC18,AD17 |
| 7-Seg scan (digits 1-3) | J2 | 33,27,35 | AC16,AE17,AE14 |
| LEDs [2:6] | J2 | 40,39,38,37,36 | AD14,AC14,AD15,AC15,AE15 |
| DIP SW [2:6] | J3,J2 | J3:7, J2:44,43,42,41 | C21,AD10,AC10,AF12,AF11 |
| PMOD J10 | J2 | 17,19,21,23,18,20,22,24 | AF20,AE19,AC19,AE18,AF21,AF19,AD19,AF18 |
| PMOD J11 | J2 | 7,9,11,13,8,10,12,14 | AF24,AC21,AE23,AE22,AF25,AD21,AF23,AF22 |
| JP1 GPIO | J2 | 45,46,47,48,49,50,51,52,53,54,55,56,57,58,59,60 | AE9,AF9,AF7,AF8,AE7,AF6,AE5,AE6,AD5,AD6,AF4,AF5,AD3,AE3,AC4,AD4 |

## Daughter Boards

The EP4CGX150 core board connects to daughter boards via the U4/U5 headers
described above.

**DB_FPGA**: See [QMTECH DB_FPGA Daughter Board](qmtech-db-fpga.md) for
peripheral details and pin assignments.

## Comparison with Other JOP Platforms

| Feature | EP4CGX150 (SDRAM) | EP4CE115 (DDR2) | XC7A35T (DDR3) |
|---------|:-----------------:|:---------------:|:--------------:|
| LEs / LUTs | 149,760 | 114,480 | 20,800 |
| Block RAM | 6,635 Kbit | 3,888 Kbit | 1,800 Kbit |
| Memory type | SDR SDRAM | DDR2 SODIMM | DDR3 |
| Memory size | 32 MB | 1 GB | 256 MB |
| Memory bus | 16-bit | 64-bit | 16-bit |
| Peak BW | 200 MB/s | 5.3 GB/s | 3.2 GB/s |
| Max JOP cores | 12 (validated; 16 does not fit) | 8 run `SmpGcTest`, on builds that miss timing | 2-3 (estimated) |
| JOP Fmax | 80 MHz single-core; 36-60 MHz SMP | 75 MHz | 100 MHz |
| Status | Primary platform | 1 GB DDR2 platform, on hardware | GC working |

The EP4CGX150's advantage is logic capacity (12-core SMP validated). The EP4CE115
and XC7A35T have far more memory bandwidth but fewer logic resources. The ideal
large-scale JOP platform would be an EP4CE115-class FPGA (or larger) with DDR2/DDR3
and the DB_FPGA daughter board for I/O.

## Reference Projects (QMTECH)

In `/srv/git/qmtech/EP4CGX150DF27_CORE_BOARD/`:

| Project | Description |
|---------|-------------|
| Project01_Test_Led | LED blink test |
| Project04_SDRAM | SDRAM read/write test |

For DB_FPGA peripheral examples (Ethernet, UART, VGA, SD card, 7-segment),
see the EP4CE15 examples in `/srv/git/qmtech/CYCLONE_IV_EP4CE15/Software/`
which use the same daughter board with different pin assignments.

## Runtime reset (2026-08-18)

The FPGA no longer has to be reprogrammed before each download. Two triggers:

- **UART**, no pin cost: `make redownload JOP_FILE=<app>.jop`, or
  `download.py -r <app>` / `-R` for reset-only. The wire protocol is a BREAK
  followed by `'R'`; a break cannot be forged by data, so an application
  reading from the host can never be reset by what it receives.
- **Button SW1** (PIN_AD24), active low, 10 ms debounce — the escape hatch for
  when the serial link itself is wedged. `sw0` (PIN_AD23) stays free.

Note `pyserial.send_break()` does NOT work through this board's CP2102N: the
ioctl is accepted and nothing reaches the wire. `download.py` therefore makes
the break out of ordinary data by briefly dropping the host baud and sending
`0x00`. See item 48 in `docs/current-status.md`.

Measured: 10/10 bare resets from a running application returned to the
bootloader, 8/8 reset-and-redownload cycles succeeded.
