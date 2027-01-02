# FPGA Programming with pico-dirtyJtag

Program JOP FPGA bitstreams using a Raspberry Pi Pico as a USB JTAG adapter
via [pico-dirtyJtag](https://github.com/peteryates1/pico-dirtyJtag), a fork of
[phdussud's](https://github.com/phdussud/pico-dirtyJtag), and
[openFPGALoader](https://github.com/trabucayre/openFPGALoader).

This is an alternative to the Altera USB-Blaster or Quartus Programmer.
It works with any FPGA that openFPGALoader supports, including all Altera
Cyclone and Xilinx 7-series boards used by this project.

## Wiring, building and the firmware's settings

They are the firmware's own, in the repository `pico-dirtyJtag`, so not repeated here:

- its `README.md` has the build of each board (a Pico 2 W, a Pico, an RP2040-STAMP);
- its `LOCAL_SETUP.md` has each board's pins, what was changed from upstream and why.

You need the Pico SDK 2.2.0 and openFPGALoader. With more than one such probe on the machine
openFPGALoader has to be the patched one, which honours `--busdev-num`
(`fpga/scripts/jtag_probe_map` says why).

## Flashing the Pico

Hold BOOTSEL, connect USB and copy `dirtyJtag.uf2` to the drive that appears. Or, without
touching it, by a debug probe on its SWD pins:

```bash
openocd -f interface/cmsis-dap.cfg -c "adapter serial <the debug probe's>" \
  -f target/rp2040.cfg -c "adapter speed 1000" \
  -c "program build/dirtyJtag.elf verify reset exit"
```

**Name the debug probe by its serial number.** Without it openocd takes the first device that
speaks CMSIS-DAP, and a USB-Blaster made from a Pico does too: on 2026-12-29 it took the
A-E115FB's cable. To be sure which Pico
is on the other end, restart it first (`-c "init; reset run; exit"`) and see which one comes
back on USB with a new address.

The Pico appears as USB device `1209:c0ca` ("DirtyJTAG"), `lsusb` shows it.

## A probe that is stuck

A loader that is stopped in the middle, or bytes that are no command, can leave the firmware
waiting for ever: `usb bulk read failed -7`, `Fail to get version`, or a serial port that is
silent. **The firmware from before 2026-12-27 does not come out of it by a USB reset.** Unplug
it, or start it again by a debug probe, as above.

The firmware since then drops what it cannot use and has a watchdog. On a spare Pico it took an
hour of misuse, 6,961 rounds, and answered within 2.4 seconds each time; made to hang, it came
back by itself (2026-12-29, [item 226](current-status.md#item-226)). All the probes
here have it since 2026-12-30. It says how it is, also while it works:

```bash
python3 probe.py                       # in pico-dirtyJtag: every probe
python3 probe.py <serial> restart
python3 probe.py <serial> bootloader   # new firmware without the button
```

## Programming FPGAs

In a project, [`jop load` and `jop run`](programmers-guide.md#a-project-for-a-design-of-this-repository)
find the probe and load the design. By hand:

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
| QMTECH Wukong, XC7A100T + DB_FPGA V5 | Xilinx Artix-7 XC7A100T | in daily use |
| QMTECH XC7K325T development board | Xilinx Kintex-7 XC7K325T | works (2026-12-29) |
| Colorlight i9+, i5 on their base boards | Xilinx Artix-7 XC7A50T, Lattice ECP5 | in daily use |
| A-E115FB | Altera Cyclone IV EP4CE115F23I7 | worked; it has a USB-Blaster now |

## Performance

Programming 3.5 MB (EP4CE115) takes about 60 seconds at the default
6 MHz JTAG clock. This is slower than a USB-Blaster (~6 seconds) but
requires only a $4 Pico and four wires.

## VM USB Passthrough

In a virtual machine the host has to pass the device through, `1209:c0ca`. **A Pico with other
firmware is another device:** a USB-Blaster is `09fb:6001`, the boot loader `2e8a:0003` or
`:000f`. After a change it is gone from the machine until the host passes that one as well.

## Troubleshooting

**"fails to open device"** — run with `sudo`, or add a udev rule:
```bash
# /etc/udev/rules.d/99-dirtyjtag.rules
SUBSYSTEM=="usb", ATTR{idVendor}=="1209", ATTR{idProduct}=="c0ca", MODE="0666"
```
Then: `sudo udevadm control --reload-rules && sudo udevadm trigger`

**"usb bulk read failed -7"** — the probe is [stuck](#a-probe-that-is-stuck).

**Device not detected after flashing** — in a virtual machine, see
[above](#vm-usb-passthrough).
