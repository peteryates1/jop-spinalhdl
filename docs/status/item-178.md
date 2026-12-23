# Item 178 — The JOP cluster carrier is not made yet: one mesh bitstream builds clean for all four sockets, and questions stay open before the spin

Journal split out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)).
Summary and current state: [item 178](../current-status.md#item-178).

---

**Opened 2026-11-06** from the carrier designer's handoff, plan v2 of
2026-11-05. It describes four Colorlight i9+ modules (XC7A50T) on one carrier,
sockets U1-U4 = nodes 0-3, each linked to the other three by a 36-pin
source-synchronous mesh. `fpga/cluster-carrier-mesh/` holds the plan as
delivered, the build check (the handoff's test plan, step 1) and its results;
its README has the detail.

**Done 2026-11-08: the build check, as ONE bitstream for all four
sockets.** The plan's 24 per-socket port groups are only ten six-pin bundles,
each pin with one role in every socket, so only a bundle's direction depends
on the socket. The PCB added three socket straps -- SODIMM 120 grounded on
every socket, 122 (LSB) and 124 (MSB) the node number, each tie through
1 kohm; `plan/straps.csv` records them and the design takes its pins from
it -- and `jop.system.MeshPrbsTop` reads them at start-up and then drives
only that socket's TX bundles: nothing before they are read, nothing on a
board that does not ground 120. Its UART pins come the same way, from
`plan/uart.csv`: the RP2350B drives SODIMM 197 on every socket, so the design
receives on 197 and sends on 198 (swapped 2026-11-08 from the fixed pins it
had; the table must give every socket the same two). Its XDC is generated with the RTL from `mesh_pads.csv`.
It builds to one bitstream: setup +5.349 ns, hold +0.029 ns, no DRC check at
all, 48/48 TX lines from ODDRs, 40/40 RX captures in ILOGIC, 8/8 RX clocks
IBUF -> BUFG, every output's buffer switched by a register, every pull in
place. The per-socket builds of 2026-11-06 against the designer's own XDCs
(setup +5.35, hold +0.10 ns) agreed; that flow was replaced, and the XDCs are
kept in `plan/xdc/` as delivered.

The pin plan agrees with the repo's i9+ table (106 pins), the wuxx table (150
pins) and Vivado's package data (banks, functions, and all 12 RX clocks on
the P side of a clock-capable pair). Ball T4 is on pins 51 and 53 both,
confirmed.

**The PCB netlist (the fifth of 2026-11-08)** matches plan v2 on all 72 mesh
nets, with the placement file's resistor designators, and its straps decode
as above. The U4 -> U1 clock stays on pin 192 with a jog around the JTAG
pogo holes; the only other pin that could take it was 198, now the UART TX. The modules' UART, JTAG and reset go to a Waveshare Core2350B (RP2350B),
powered from USB, `1_5V` or `2_5V` through three Schottky diodes, which reads
each module rail on its ADC (100k/100k, 100 nF). Every line it drives has a
series resistor (220 ohm on TCK, TMS and TDI, 470 ohm on the UART and the
reset), which limits what a firmware slip feeds an unpowered module through
its clamp diodes. Each module's UART lines up with a hardware UART (U2 and
U3 with UART0, U1 and U4 with UART1). The reset, SODIMM 194 (ball C17), has
10 kohm to ground at each module, so a module runs until the RP2350B drives
it high: a design that uses it takes high as reset and must not pull it up.
This design does not use it, and Vivado's default pull-down on an unused pin
agrees.

**The PCB layout (the EasyEDA project of 2026-11-09)**, read from its own
file: four layers, JLC04161H-7628, each outer layer 0.21 mm from a solid GND
plane; all 345 signal nets routed pad to pad. Traced driver pad -> 33 ohm ->
receiver pad, the six lines of each link direction agree to 0.25 mm, except
U4 -> U1, whose clock's jog makes it 1.1 mm (about 7 ps) longer than its
data: well inside the handoff's 10 mm. Every line has one via where the plan
changes layer and none where it does not; each resistor is on its driver's
side, 3-7 mm from the driver's pad and at least 1.05 mm from any socket pad.
The 16 Ethernet pairs match within 0.12 mm.

**Findings for the plan's XDC**, to go back to its designer:

- The clk25 group needs `-include_generated_clocks`. Built against the plan
  alone, every RX-to-link-clock crossing is "Timed (unsafe)".
- The 18 TX ports are unconstrained. That is harmless at 50 MHz SDR, where
  the measured skew is 15-188 ps.
- The UART and LED pins need false paths.
- The 100 MHz DDR target needs the RX clock centred: each window is 2.9 ns
  wide and sits 1.4-1.7 ns off centre.

**Open before the board is made:**

- bank 16's VCCO. Banks 14, 15, 34, 35 and 0 were measured at 3.3 V on a
  V6.0 and a V6.1 module on 2026-12-23
  (`fpga/bringup/colorlight-i9plus-bank-voltage/`). Bank 16 carries `uart_rx`
  (SODIMM 198) on every socket and link 3 between U1 and U4 (180, 192), and it
  reaches only even pins 180-198, which no base board here brings out;
- the speed grade;
- the ETH1 LED nets on pins 41/43, which are FPGA balls R2/P6, not PHY
  outputs;
- what each module's flash holds at first power-up: the Atari 800 base
  board's JOP image drives SODIMM 50-66, mesh lines here, until the RP2350B
  reloads it;
- the Ethernet pairs' impedance: 0.1 mm tracks 0.1 mm apart, about
  110-120 ohm differential where the PHYs expect 100 ohm;
- EasyEDA's DRC, for clearances and the pours' and planes' connections.

**Open after it:** the test plan's steps 2-5 -- the bank-voltage bitstream for
bank 16,
per-link PRBS on the board (this design), `MeshPort`, and the cluster
software.

Guard (jop.io, which CI runs): `MeshPrbsLinkTest` (the link logic: launch
edge, lock, error count, no lock on a dead line, each proved red),
`MeshPlanTest` (the bundle table, every net of `mesh_nets.csv` against it,
and each socket's straps as `straps.csv` wires them), `MeshStrapsTest` (the
strap reader) and `MeshPrbsCarrierTest` (the one design in all four sockets,
strapped as `straps.csv` and wired as `mesh_nets.csv`: twelve links clean, no
net driven from both ends, nothing driven before the straps or off the
carrier -- proved red four ways, one of them a port reporting its own
looped-back TX bundle, which only the off-carrier test catches, another two
sockets' straps swapped); and
`jop.config.FpgaPartTest` (the flow's part). The build check itself runs by
hand: `make -C fpga/cluster-carrier-mesh`.
