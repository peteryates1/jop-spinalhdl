# QMTECH XC7K325T development board

A Kintex-7 board with 256 MB of DDR3 and a socket for a Raspberry Pi CM4. The largest FPGA
here: 326,080 logic cells, more than three times the Wukong's.

It is not QMTECH's XC7K325T *core* board, which has the same FPGA and the same DDR3 wiring but
other LEDs, buttons and headers. litex-boards' `qmtech_xc7k325t` describes the core board.

- Board file: `boards/qmtech-xc7k325t.toml`; build directory: `fpga/qmtech-xc7k325t`.
- Vendor files: `/srv/git/qmtech/QMTECH_Kintex-7_Development_Board`
  (<https://github.com/ChinaQMTECH/QMTECH_Kintex-7_Development_Board>): schematic V01 of
  2023-11-20, two manuals, and the examples `Test01_led_key` and `Test04_DDR3`.

## What JOP uses

| What | Where | Source |
|---|---|---|
| FPGA | XC7K325T-1FFG676C, JTAG ID `03651093` | hardware manual 2.2.2; read over JTAG 2026-12-29 |
| Clock | 50 MHz on F22, a clock-capable pin | `Test01_led_key`, schematic |
| DDR3 | MT41K128M16JT-125, 16 bits, 1.5 V, FPGA bank 34, no chip select | schematic, `Test04_DDR3` and litex-boards give the same 47 pins |
| LEDs | LED2 R26, LED3 P26, LED4 N26; lit by a 0 | `Test01_led_key`, schematic |
| Reset | SW3, U26; 0 when pressed | `Test01_led_key`, schematic |
| Console | a Pico on PMOD header J11, below | measured |

SW2 is on V26. SW1 is PROGRAM_B: it makes the FPGA load itself again. The configuration flash is
an S25FL128L (16 MB). The board takes 6 V, 2 A.

The CM4 socket's USB, Ethernet and HDMI belong to the CM4, not to the FPGA, so this board gives
JOP no network.

## The serial console on J11

The board has no serial port for the FPGA. In this lab a Pico running dirtyJtag is wired to
PMOD header J11, and to the JTAG header (`BOARD_PICO_AS_PICO2_W`: GP0 TCK, GP1 TDO, GP2 TDI,
GP3 TMS). It is the board's own since 2026-12-30; the day before, the Wukong's Pico 2 W stood
here, on the same pins:

| J11 pin | FPGA | Direction | Pico | Alias |
|---|---|---|---|---|
| 1 | C16 | into the FPGA | GP4, UART1 TX | `xc7k325t-pico-1` |
| 2 | A17 | out of the FPGA | GP5, UART1 RX | `xc7k325t-pico-1` |
| 3 | A18 | into the FPGA | GP12, UART0 TX | `xc7k325t-pico-0` |
| 4 | A20 | out of the FPGA | GP13, UART0 RX | `xc7k325t-pico-0` |

JOP uses pins 1 and 2 (`PICO_UART1`). `fpga/bringup/qmtech-xc7k325t-uart-probe` found the wiring
by listening on all eight pins, so it cannot drive against the Pico however the cable is plugged
in. All four pins are proven with characters (2026-12-30): with
`fpga/bringup/qmtech-xc7k325t-uart-loopback`, 4 MB went out and came back on each channel, both at
once at 2 Mbaud, no byte wrong.

Pins 5 and 11 are ground, 6 and 12 are 3.3 V.

Pins 3 and 4 are for the debugger, `CFG="xc7k325tDdr3 debug=PICO_UART0"`
([how](../architecture/serial-remote-debug.md#a-line-of-its-own)).

At 2 Mbaud the link lost nothing: 3,120,000 characters, none dropped or changed (`UartStream`,
2026-12-29, on the Wukong's Pico).

## Heat

The chip has a small heat sink, 20 x 20 x 10 mm. With twelve cores at work it stayed at 51 °C or
below (2026-12-29). To watch it:

- `make temp` in `fpga/qmtech-xc7k325t` reads the chip's own temperature and supply voltages over
  JTAG, while a design runs. openFPGALoader reads them on Artix-7 only; until it is patched here
  the command refuses.
- JOP reads the same sensor itself, through the device `xadc`
  ([programmer's guide](../programmers-guide.md#available-devices)); `Small/XadcTest` prints the
  readings.
- The FPGA shuts itself down at 125 °C. That needs two things: the setting in
  `constraints/board.xdc`, and the sensor's own, which the design makes since it reads the sensor
  ([item 238](../current-status.md#item-238)). **Bitstreams built before that have it OFF:** the
  MIG owned the sensor there, and turns the over-temperature signal off.
- Every build leaves Vivado's estimate in `build/<config>/vivado/build/power.rpt`.

## Several cores

`make smp CORES=n` in `fpga/qmtech-xc7k325t` builds the preset `xc7k325tSmp`. Twelve full cores
at 100 MHz are the most tried; they fill 91 % of the logic. Eight already fill the path to the
memory. [Item 237](../current-status.md#item-237) has the sizes, temperatures and rates.

## Things to know

- **Vivado 2026.2.** 2025.2 on this host has no Kintex-7 files. The free Basic licence of 2026.2
  covers this chip, synthesis to bitstream; it has to be renewed every year.
- **No on-chip termination on the DDR3.** It needs a reference resistor on each of VRN and VRP
  (U4 and T7), and this board leaves both pins open. The MIG switches it on regardless of its
  project file, so `constraints/board.xdc` takes it off again. The memory runs at 400 MHz
  without it: 234 MB written and read back three times, no bit wrong (`MemSoak`, 2026-12-29).
- **`mig.prj` leaves each pin's I/O standard blank.** With one written there the MIG builds a
  receiver for `ddr3_reset_n`, an output, and the bitstream fails its last check (DRC REQP-83).
