# FPGA Programming with pico-dirtyJtag

Program JOP FPGA bitstreams using a Raspberry Pi Pico as a USB JTAG adapter
via [pico-dirtyJtag](https://github.com/phdussud/pico-dirtyJtag) and
[openFPGALoader](https://github.com/trabucayre/openFPGALoader).

This is an alternative to the Altera USB-Blaster or Quartus Programmer.
It works with any FPGA that openFPGALoader supports, including all Altera
Cyclone and Xilinx Artix-7 boards used by this project.

## Requirements

- Raspberry Pi Pico (RP2040)
- [Pico SDK 2.2.0](https://github.com/raspberrypi/pico-sdk) at `~/pico-sdk`
- openFPGALoader: `sudo apt install openfpgaloader`
- Debug probe (CMSIS-DAP) for flashing the Pico, or USB cable for UF2 drag-and-drop

## Wiring

Connect the Pico to the FPGA's JTAG header:

| Signal | Pico GPIO | Pico Pin | FPGA |
|--------|-----------|----------|------|
| TCK    | GP2       | 4        | TCK  |
| TMS    | GP3       | 5        | TMS  |
| TDI    | GP4       | 6        | TDI  |
| TDO    | GP5       | 7        | TDO  |
| GND    | —         | 3 or 8   | GND  |

These are the same pins used by the pico-fpga firmware, so no rewiring
is needed when switching between firmwares.

## Building the Firmware

The pico-dirtyJtag source is at `~/pico-dirtyJtag` with these local
modifications from upstream:

1. **Custom pin assignments** in `dirtyJtagConfig.h` — TCK=GP2, TMS=GP3,
   TDI=GP4, TDO=GP5 (upstream defaults are GP16–19).
2. **Multicore disabled** in `dirtyJtag.c` — `#define MULTICORE` commented
   out. The multicore USB handling causes bulk transfer timeouts with Pico
   SDK 2.2.0.
3. **CDC↔UART bridge reliability fixes** in `cdc_uart.c` — used as the JOP
   serial console/download bridge (FPGA UART0 ↔ host `/dev/ttyACM1`):
   - `dma_handler` NULL-guard for uninitialised interfaces (master
     `488f86f`) — an uninitialised `uart_devices[1]` corrupted the TX DMA
     write address so nothing was transmitted.
   - RX→USB forwarding rewrite (master `36809d0`) — the stock
     `FULL_SWO_PACKET`/`n_checks>4` batching (from the SWO-trace use case)
     dropped the tail of small bursts, so the 4-byte JOP download checksum
     came back short and console output lost characters. Now forwards
     received bytes immediately and clamps each `tud_cdc_n_write` to the
     contiguous span before the ring-buffer wrap. Verified: reliable JOP
     downloads at full 2 Mbaud with no host-side throttling.

```bash
cd ~/pico-dirtyJtag/build
PICO_SDK_PATH=~/pico-sdk cmake ..
make -j$(nproc)
```

## Flashing the Pico

Via SWD debug probe:

```bash
sudo openocd -f interface/cmsis-dap.cfg -f target/rp2040.cfg \
  -c "adapter speed 5000; program ~/pico-dirtyJtag/build/dirtyJtag.elf verify reset exit"
```

Or via UF2: hold BOOTSEL, connect USB, copy `dirtyJtag.uf2` to the
RPI-RP2 mass storage drive.

The Pico appears as USB device `1209:c0ca` ("DirtyJTAG"). Verify with:

```bash
lsusb | grep 1209
```

## Programming FPGAs

### Detect

```bash
sudo openFPGALoader -c dirtyJtag --detect
```

Example output for the A-E115FB (EP4CE115):

```
index 0:
    idcode 0x20f70dd
    manufacturer altera
    family cyclone III/IV/10 LP
    model  EP3C120/EP4CE115/10CL120
    irlength 10
```

### Program SRAM (volatile — lost on power cycle)

```bash
# Altera Cyclone IV (.rbf)
sudo openFPGALoader -c dirtyJtag -m output_files/jop_bram.rbf

# Xilinx Artix-7 (.bit)
sudo openFPGALoader -c dirtyJtag design.bit
```

### Makefile targets

The Xilinx boards program over dirtyJtag
through `program-bit` in `fpga/vivado.mk`, which resolves the probe by serial
(`jtag_probe_map --busdev`); the Altera boards use `program-sof` and
`quartus_pgm`. Use the openFPGALoader commands above directly for a board with
no flow of its own.

### Voltage

Compare the FPGA's JTAG bank with the Pico's 3.3 V before connecting them. The voltage on
the header's VTREF pin need not be the bank's: on the A-E115FB it is tied to 3.3 V, while the
JTAG pins are in a 2.5 V bank.

- **A-E115FB**: a bare Pico is within the rating (Cyclone IV JTAG inputs take up to 4.1 V
  there; [board page](boards/ep4ce115-ddr2-board.md#io-bank-voltages-jumpers-j1-j2)).
- **EP4CGX150**: its JTAG bank is 2.5 V; use a level shifter.

The [pico-usb-debug-jtag](https://github.com/peteryates1/pico-usb-debug-jtag) carrier shifts
each signal to the target's own VTREF. Which cable is on which board changes; `setup/` and
`jtag_probe_map` say what it is now.

### Speed

With pico-usb-blaster firmware in place of a Terasic USB-Blaster, at the same 6 MHz clock:

| | Terasic | Pico |
|---|---|---|
| Finding the chain | 1 s | 31 s |
| Configuration | 6 s (3.57 MB) | 43 s (4.93 MB) |
| Throughput | 595 KB/s | 115 KB/s |

The limit is USB latency, not the clock: the Terasic keeps 9-10 packets on their way per
1 ms frame, the Pico about two, and finding the chain is many tiny transfers.

## Tested Boards

| Board | FPGA | Status |
|-------|------|--------|
| A-E115FB | Altera Cyclone IV EP4CE115F23I7 | Working — SRAM programming verified |
| QMTECH EP4CGX150 | Altera Cyclone IV GX | Should work (same openFPGALoader Altera flow) |
| Trenz CYC5000 | Altera Cyclone V | Should work |
| Alchitry Au V2 | Xilinx Artix-7 XC7A35T | Should work (openFPGALoader supports Artix-7) |

## Performance

Programming 3.5 MB (EP4CE115) takes about 60 seconds at the default
6 MHz JTAG clock. This is slower than a USB-Blaster (~6 seconds) but
requires only a $4 Pico and four wires.

## Switching Firmwares

The same Pico and wiring supports two firmwares:

- **pico-dirtyJtag** — FPGA programming via openFPGALoader
- **pico-fpga** — logic analyzer, UART bridge, JTAG scripting

Switch by flashing the desired firmware:

```bash
# To dirtyJtag (FPGA programming)
sudo openocd -f interface/cmsis-dap.cfg -f target/rp2040.cfg \
  -c "adapter speed 5000; program ~/pico-dirtyJtag/build/dirtyJtag.elf verify reset exit"

# To pico-fpga (debug tool)
sudo openocd -f interface/cmsis-dap.cfg -f target/rp2040.cfg \
  -c "adapter speed 5000; program ~/pico-fpga/build/pico_fpga.elf verify reset exit"
```

## VM USB Passthrough

When running inside a VM (QEMU/KVM), the DirtyJTAG USB device must be
passed through to the guest. The VID:PID is `1209:c0ca`, which is
different from the pico-fpga device (`2e8a:000a`). Both need separate
passthrough rules if switching between firmwares.

## Troubleshooting

**"fails to open device"** — run with `sudo`, or add a udev rule:
```bash
# /etc/udev/rules.d/99-dirtyjtag.rules
SUBSYSTEM=="usb", ATTR{idVendor}=="1209", ATTR{idProduct}=="c0ca", MODE="0666"
```
Then: `sudo udevadm control --reload-rules && sudo udevadm trigger`

**"usb bulk read failed -7"** — the multicore build has this issue with
SDK 2.2.0. Ensure `#define MULTICORE` is commented out in `dirtyJtag.c`
and rebuild.

**Device not detected after flash** — in a VM, you need to add the
`1209:c0ca` USB device to the guest after flashing. The old `2e8a:000a`
passthrough rule won't match the new firmware.
