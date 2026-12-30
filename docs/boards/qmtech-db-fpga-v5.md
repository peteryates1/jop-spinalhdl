# QMTECH DB_FPGA V5

Daughter board for QMTECH FPGA core boards (V5 variant with RP2040).

V5 replaces the V4's CP2102N USB-UART, 7-segment display, and board LEDs with an
RP2040 that provides DirtyJTAG (FPGA programming) and a CDC UART bridge. There is
**no dedicated UART chip** on V5 — serial communication comes from the RP2040's USB
CDC ACM interface, or from a module plugged into the extension connectors.

Schematic: `/srv/git/qmtech/DB_FPGA_with_RP2040/DB_FPGA_V5-20221108.pdf`

Used with the **QMTECH XC7A100T Core Board** as our secondary JOP test platform.

See [DB_FPGA overview](qmtech-db-fpga.md) for version comparison.

## RP2040 (DirtyJTAG + UART bridge)

The RP2040 runs `pico-dirtyJtag` firmware (`BOARD_PICO`, `CDC_UART_INTF_COUNT=2`).
Source: `/home/peter/workspaces/pico-dirtyJtag/`

**USB ID**: `1209:c0ca` (DirtyJTAG)

USB interfaces:
- `/dev/ttyACM0` — UART0 bridge (GPIO0/1 → J3 pins 7/8 → FPGA B5/A5 on XC7A100T)
- `/dev/ttyACM1` — UART1 bridge (GPIO4/5 → J2 pins 42/41 → FPGA R25/P25 on XC7A100T). It works
  since the firmware of 2026-12-30: 4 MB out and back at 2 Mbaud. The one before left both pins off

**UART0 requirements**: open with `dsrdtr=True` and `dtr=True` — the CDC bridge
stops forwarding when DTR is deasserted.

**Programming**: `sudo openFPGALoader -c dirtyJtag design.bit`

**Reflash firmware** (if needed): hold SW1 (`RP2040_QCS`) + tap SW3 (`RP2040_RUN`) → mount RPI-RP2
→ `cp /home/peter/workspaces/pico-dirtyJtag/build/dirtyJtag.uf2 /media/peter/RPI-RP2/`

**Or by a debug probe on JP4,** the RP2040's debug pins: pin 1 SWCLK, **pin 2 SWDIO, pin 3 GND**.
Ground is at the end, not in the middle as on a Pico, so a Pico's cable does not fit as it is.
Loaded this way 2026-12-30.

### RP2040 GPIO → FPGA Connector Mapping

`J3_IO N` net name = J3 physical pin N (no offset). Verified by hardware loopback test.

| RP2040 | DB_FPGA Net | J3 Pin | XC7A100T FPGA | EP4CGX150 FPGA | Function |
|:------:|:-----------:|:------:|:-------------:|:--------------:|----------|
| GPIO0 | J3_IO7 | 7 | B5 | C21 | UART0 TX (RP2040→FPGA RX) |
| GPIO1 | J3_IO8 | 8 | A5 | B22 | UART0 RX (FPGA TX→RP2040) |
| GPIO2 | J2_IO44 | J2:44 | T24 | AD10 | — |
| GPIO3 | J2_IO43 | J2:43 | T25 | AC10 | — |
| GPIO4 | J2_IO42 | J2:42 | R25 | AF12 | UART1 TX (RP2040→FPGA RX) |
| GPIO5 | J2_IO41 | J2:41 | P25 | AF11 | UART1 RX (FPGA TX→RP2040) |
| GPIO16 | J1_5 | — | JTAG TDI | JTAG TDI | DirtyJTAG |
| GPIO17 | J1_4 | — | JTAG TDO | JTAG TDO | DirtyJTAG |
| GPIO18 | J1_3 | — | JTAG TCK | JTAG TCK | DirtyJTAG |
| GPIO19 | J1_6 | — | JTAG TMS | JTAG TMS | DirtyJTAG |
| GPIO25 | — | — | — | — | RP2040 LED (not FPGA-accessible) |

GPIO6-15 and GPIO20-23/26-27 conflict with V4 7-segment/LEDs (removed on V5).
GPIO28-29 conflict with V4 CP2102N UART position (replaced by RP2040 on V5).

### Buttons

| Button | Function |
|--------|----------|
| SW1 | `RP2040_QCS`: BOOTSEL (hold during reset to enter USB mass-storage mode) |
| SW2 | `RP2040_KEY` |
| SW3 | `RP2040_RUN`: reset |

None of them is FPGA-accessible. The FPGA reset comes from the core board (e.g., P4 on XC7A100T).

## Peripherals (shared with V4)

Ethernet, VGA, SD card, and PMODs use the same J3/J2 connector pins as V4.
See [V4 doc pin tables](qmtech-db-fpga-v4.md#pin-assignments) — J3 pinout is identical.

| Peripheral | Connector | JOP component | Notes |
|------------|:---------:|---------------|-------|
| Ethernet (RTL8211EG, GMII) | J3 | `Eth` + `Mdio` | Same J3 pins as V4 |
| VGA (RGB 5-6-5) | J3 | `VgaText` (80×30) | Same J3 pins as V4 |
| SD card (native / SPI) | J3 | `SdNative` / `SdSpi` | Same J3 pins as V4 |
| PMOD J10, J11, JP1 | J2 | — | Same J2 pins as V4; none shared with the RP2040 |

The RP2040's GPIOs take J2_IO15/16 and J2_IO25-44 (GPIO6-15 are J2_IO40-31), the
area V4 gives its UART, 7-segment display, LEDs and buttons SW2-SW5. PMOD J11
(J2_IO7-14), J10 (J2_IO17-24) and JP1 (J2_IO45-60) share none of them. Until
2026-12-22 this note put GPIO6-15 on J2 pins 38-29 and said they overlapped the
PMODs; neither was right.
