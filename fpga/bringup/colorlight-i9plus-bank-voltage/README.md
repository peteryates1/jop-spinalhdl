# Colorlight i9+ bank voltages (multimeter jig)

Measures the I/O bank voltages (VCCO) of a Colorlight i9+ module (XC7A50T-FGG484)
on the fpga-db-colorlight-i5 (Atari 800) base board, with a multimeter only. It
answers the cluster carrier's open "bank VCCO" (status item 178, handoff test
plan step 2) and GitHub issue #2.

## How it works

Every SODIMM pin of banks 14, 15, 16, 34 and 35 is toggled if the base board
leaves it free, or wires it only to the SRAM (CE# excepted) or a joystick socket.
Each such pin is driven high for about 2.7 s, then released for about 2.7 s,
when its pull-down takes it to 0 V. That is 108 pins.

A multimeter on one of them alternates between the bank's VCCO and 0 V:

- An unloaded output sits at its bank's real VCCO. The `LVCMOS33` in the XDC is
  only Vivado's label.
- The fall to 0 V proves the probe is on that pin and nothing else holds it.

All the toggled pins move together, so a probe bridging two of them does no
harm. Outputs are `DRIVE 4`, so a slip onto a ground pin is harmless too. Don't
plug in joysticks and don't press the buttons; the button pins are not driven
anyway.

The base board's LEDs D4-D11 and the module LED (A18) light while the pins are
high, which shows the image is running and when to expect a high reading.

Unused balls float (`UNUSEDPIN PULLNONE`): sixteen RP2040 GPIOs land on FPGA
balls. Every pin the jig drives is free on the base board, an SRAM input or
output (the SRAM stays deselected through R23, 10k to 3V3 on CE#), or a joystick
line. No SPI-flash pin of the module (FCS_B T19, D00-D03 P22/R22/P21/R21)
reaches the SODIMM.

## Build and load

```
vivado -mode batch -source build.tcl          # build/BankVoltage.bit
B=$(../../scripts/jtag_probe_map --busdev colorlight-db)
sudo openFPGALoader -c dirtyJtag --busdev-num "$B" --fpga-part xc7a50tfgg484 build/BankVoltage.bit
```

This loads into configuration RAM only. The module's flash image is untouched
and returns at the next power cycle.

## Where to probe

On this base board the SRAM sits under the module, and only the SODIMM socket's
odd row, on the side away from the module, can be reached. The practical points:

| Bank | Probe |
|---|---|
| 14 | SODIMM 171 (any odd pin 161-179) |
| 15 | SODIMM 191 (any odd pin 185-195) |
| 34 | Joystick socket J6 (joystick 1), pins 2, 3, 4, 5 |
| 35 | Joystick socket J7 (joystick 2), pins 1-6, 9; J6 pins 1, 6, 9 |
| 16 | Not reachable: only even SODIMM 180-198, and the module LED (A18) |
| 0 | JTAG connector J2 pin 5 (TDO), with `vcco0.sh`: see below |

Meter ground: pin 8 of either joystick socket, or J2 pin 1. Pin 7 of either
joystick socket is the base board's 3V3, a reference.

Finding the odd-row pins: counting in from the pin-199 end, 199 is ground, then
come 20 toggled pins (197 down to 159: 8 of bank 15, then 12 of bank 14), then
157, ground. The odd pins just past it, 125-155, are the RP2040 stamp's and hold
steady. Every neighbour of a pin in the ranges above is in the same bank and
toggles with it, so a large probe touching two pins still reads the bank. Avoid
197 and 159, next to ground, and 181 and 183, where the banks meet.

### Every toggled pin

For another carrier, where more can be reached:

| Bank | SRAM U3 pins | Joystick sockets | SODIMM pins free on the base board |
|---|---|---|---|
| 14 | 4, 6, 7, 10-13, 22, 23, 26-30 | none | odd 159-181 |
| 15 | 14-21 | none | even 160-178, odd 183-197 |
| 16 | none | none | even 180-198 |
| 34 | 1, 3, 31 | J6 pins 2, 3, 4, 5 | odd 41, 45, 47, 57-67, 73, 75, 77, 81, 85-93, 97, 101, 103, 113, 119-123 |
| 35 | 2, 32 | J6 pins 1, 6, 9; J7 pins 1-6, 9 | 43 (odd), 68 (even) |

The base board's SRAM and joystick nets are all on even SODIMM pins. U3 pins 8
and 24 are the base board's 3V3; U3 pin 5 (CE#) sits at 3V3 through R23.

The full list, with each pin's ball, bank, SODIMM row and base-board net, is the
port list in `BankVoltage.v`. It was generated once from
`fpga/cluster-carrier-mesh/plan/pads.csv` (checked against Vivado's package
data) and the base board's netlist of 2026-10-10.

## Not covered by the bitstream

- **Bank 0 (configuration).** Its pins are dedicated, and on this base board the
  RP2040 stamp drives the JTAG lines. At rest the FPGA leaves TDO undriven, and
  the meter reads a pull-up (3.20 V here), not VCCO_0. `vcco0.sh` puts the TAP in
  BYPASS and shifts ones for about 40 s, then zeros for about 40 s: the FPGA
  drives TDO high, at VCCO_0, then low. The low phase proves the FPGA, not the
  pull-up, holds the line. Probe J2 pin 5 against pin 1 and run:

  ```
  ./vcco0.sh colorlight-db
  ```
- **CFGBVS** is a ball under the chip. It can only be inferred: with VCCO_0 at
  2.5 or 3.3 V it must be tied to VCCO_0.
- **The 25 MHz oscillator's output level.** Probe the four pads of the
  module's oscillator can:
  - one reads 0 V (ground);
  - the highest steady reading is its supply, which its output swings to;
  - the output reads about half the supply on a meter, because it averages a
    square wave.

## Results

High readings in volts, multimeter, 2026-12-23. Bank 0 is TDO driven high by
`vcco0.sh`; driven low it read 0.016 V on both modules.

| Module | Bank 14 | Bank 15 | Bank 16 | Bank 34 | Bank 35 | Bank 0 | Oscillator supply | Base board 3V3 |
|---|---|---|---|---|---|---|---|---|
| V6.1 | 3.32 | 3.32 | not reachable | 3.31 | 3.31 | 3.33 | not probed | |
| V6.0 | 3.3 | 3.3 | not reachable | 3.3 | 3.3 | 3.33 | not probed | 3.31 |

So on both modules every reachable bank is 3.3 V, and CFGBVS is tied to VCCO_0.
That matches what the i9+ designs here declare (`CFGBVS VCCO`,
`CONFIG_VOLTAGE 3.3`, `LVCMOS33`). Bank 16 is still unmeasured: it needs a
carrier that brings out the even SODIMM pins 180-198.

The oscillator was not probed: its pads are small and sit beside the heatsink.
Its output reaches the FPGA only at K4, in bank 35 (3.3 V), where every i9+
design here clocks from it as `LVCMOS33`. So it swings above that input's 2.0 V
threshold, which suggests a 3.3 V part but does not prove one.
