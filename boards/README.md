# Boards and assemblies

A board is a PCB: `<name>.toml` here says which FPGA it carries, what else is on it,
and where each signal goes. An assembly is the boards plugged together:
`assemblies/<name>.toml` lists them. A design is built for an assembly.

JOP, the Atari 800 and the RISC-V system read the same files. The build puts them on
the classpath, so it does not matter where a program runs. In Scala,
`Board.named("max1000")` and `SystemAssembly.named("colorlight-db-i5")` read one, and
an unknown name is refused with the known ones.

What a board cannot say is an error, not a silence: an unknown key, an FPGA or an I/O
standard that does not exist, and a pin given twice are each refused, naming the file.

## An assembly

```toml
boards = ["qmtech-ep4cgx150", "qmtech-fpga-db-v4"]
mating = { J2 = "U5", J3 = "U4" }
```

| Key | Meaning |
|---|---|
| `boards` | the boards, by file name; at least one carries an FPGA |
| `mating` | which FPGA-board connector each daughter-board connector plugs into, where their names differ |
| `led-board` | the board whose LEDs the design drives; left out, the FPGA's |

## A board

```toml
fpga = "LFE5U-25F-6BG381C"

[clocks]
CLK25M = { mhz = 25, pin = "P3" }

[[devices]]
part = "EM638325BK6H"
role = "sdr"
[devices.pins]
CLK = "B9"
DQ = ["D5", "C5"]        # DQ0 and DQ1

[connectors.SODIMM]
41 = "U16"
```

A pin is the FPGA's own name for it (`"PIN_A20"`, `"A20"`), or a connector's pin
(`"J2:14"`), which the assembly resolves to one.

| Key | Meaning | Left out |
|---|---|---|
| `fpga` | the ordering code, speed grade included (`hw/Parts.scala` has the parts) | a daughter board |
| `[clocks]` | each clock the board offers, by name | none |
| `[[devices]]` | what is on the board: `part`, `role`, `count` (chips ganged for a wider bus), `pins` | none |
| `[connectors.<name>]` | the FPGA pin behind each connector pin | none |
| `led-active-high` | the LEDs light on a 1 | `false` |
| `reset-active-low` | the reset switch reads 0 when pressed | `true` |
| `ddr3-has-cs` | the DDR3's chip select is wired | `false` |
| `io-standard` | of every pin with none of its own: `LVCMOS33`, `LVCMOS25`, `LVCMOS18`, `TMDS_33` | `LVCMOS33` |
| `[port-io-standards]` | a port's own | none |
| `[port-pulls]` | a port's internal pull: `up`, `down`, `keeper`, `off` | none |
| `[parked-pins]` | an unused pin for a port the board does not wire | none |
| `unused-pins-float` | leave unused pins floating, where another chip drives them | `false` |
| `config-voltage` | of a Xilinx FPGA's configuration bank | |
| `reserve-nceo-as-io` | use a Cyclone's nCEO pin as I/O | `false` |
| `extra-ip-files` | vendor IP the board always needs | none |
| `constraint-files` | vendor constraints to read as they are, not restate: a second copy of a memory PHY's would drift | none |

`Board` in `hardware/src/main/scala/hw/Board.scala` has the reasons behind each.

Two parts have a meaning for every design. `LED` has `led0` up: the design's own lights come first, and the switch
`leds` gives a program the rest, those of a daughter board too. `BUTTONS` has `button0` up, each 0 when pressed: they
are the switch `buttons`'s. The reset is `reset` of a `SWITCH`, and not one of them.

## Adding one

1. Write `<name>.toml`, with an SPDX header, and an assembly that names it.
2. Say in the file where the pins come from, and what was measured.
3. Add the board to `LitexBoardsTest`: compare it with litex-boards, or say why not.

A board declares no PLL: a design makes its own from one of the board's clocks. The
unit on the bench (its probe, console and MAC address) is `setup/units.toml`'s.
Boards nobody can test stay out of this repository.
