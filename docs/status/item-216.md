# Item 216 — ~~Platform plan step 2: boards as their own concern~~ — CLOSED 2026-12-25: boards are data, and the binding and the constraint renderers are generic

Moved out of `docs/current-status.md` on 2026-12-25 when it closed ([item 155](../current-status.md#item-155)): its entry in the index is [item 216](../current-status.md#item-216).

> **CLOSED 2026-12-25.** Its "done when" is met. The Atari 800 builds a board
> from the generic layer's data and generators, and JOP's own builds use the
> same binding in place of `DeviceType.verilogPins`.
> - **The generic layer, `hw.binding`** (the hardware project; it imports
>   nothing of `jop.*`):
>   - `PinBinding` records.
>   - `Request`: a design asks a board device, or any `Resource`, for
>     signals as `PortRequest`s, makes its ports from them (`make`, `adopt`
>     for a library bundle), and binds them to balls (`bind`). A request the
>     board cannot meet is refused.
>   - The timing model, and the XDC, LPF and QSF renderers. They know their
>     tool's syntax and no design's port names.
> - **JOP:**
>   - It names its ports in `jop.config.JopPorts`.
>   - JopTop and the seven standalone tops make every board port from
>     requests; only the vendor DRAM interfaces keep their IP pin files.
>   - `DeviceType.verilogPins`, `DeviceTopWiring.topPins` and
>     `PinResolver.sdramPinMap` are gone.
>   - Its generators are now its layouts over the generic renderers, and its
>     timing and interface constraints are data.
> - **The Atari 800** (atari800-spinalhdl b33b7b1, 30890e9):
>   - its Wukong top makes its ports and its XDC from the same layer;
>   - its Vivado flow reads the generated XDC;
>   - built from each XDC, the two implementations were identical.
> - **Held throughout:**
>   - The RTL was identical after every change: port snapshots and
>     normalised Verilog, on 56 presets and then 63 tops.
>   - The constraint files were byte-identical, or only reordered where a
>     hash-ordered table had set the order (46 files, each proved a
>     permutation).
>   - One real constraint change: the SD exerciser's tri-states now bound
>     bare, after Quartus placed both forms identically.
> - **Behaviour that changed, each red first:** a UART, SD card, Ethernet PHY
>   or SDRAM the board cannot serve is refused by name. Before, its pins
>   were silently dropped.
>
> **Guard:** `PinBindingTest`, `TopPortSnapshotTest`, `TopPortPinTest`
> (presets and standalone tops), the `hw.binding` suites (`RenderersTest`,
> `XdcLineTest`, `RequestMakeTest`, `TimingModelTest`), `UartRequestTest`,
> `EthernetRequestTest` and the constraint snapshots; in atari800-spinalhdl,
> `WukongAtariBindingSpec`.

## The item as the status file held it (opened 2026-12-24)


**Opened 2026-12-24** (owner: the next step after item 179's inliners).

- **Goal:** board binding (`request()`) and the constraint generators out of
  `jop.*`; a board is data, and adding one touches only board files.
- **Done when:** the Atari 800 builds a board from the generic layer's data and
  generators, and JOP's own builds use the same binding in place of
  `DeviceType.verilogPins`.
- **Rule:** before anything moves, every capability it carries has a check
  that would notice its loss. The generic layer never imports `jop.*`.

**Where it stands.** The generators live in `jop.generate` and `jop.config`:
- `PinResolver` (139 lines), `QsfGenerator` (226), `XdcGenerator` (401),
  `LpfGenerator` (223), `TimingConstraints` (328), `QuartusProject` (279);
- `BoardDesign` (120), which already imports only `hw`.

Each generator imports `hw._` and `jop.config._`. `PinResolver` resolves a
pin in three hops, and only the first is JOP's: `DeviceType.verilogPins`
(port to device signal), then `BoardDevice.mapping` (signal to connector),
then `SystemAssembly.resolvePin` (connector to ball). The existing guard is
`ConstraintSnapshotTest`. It freezes every preset's generated constraint
files (55 snapshots: Quartus project Tcl and SDC, XDC, LPF), and
`ConstraintDriftTest` checks some against hand-verified files.

**The plan, in order:**
1. **Guards for what the snapshots miss. Done 2026-12-24.**
   - **`TopPortPinTest`**, the binding's other half. For each of the 55
     presets it elaborates the top as `JopTopVerilog` does and compares its
     port bits with every pin the build reads: the generated constraints, a
     sourced tracked QSF (the A-E115FB's DDR2 pins), and the MIG's
     `mig.prj`. It runs in about 16 s and was proved red both ways.
   - **Its one excuse went with its board.** `GenericEP4CE6`, a placeholder
     whose pins were unverified and whose SDRAM was unmapped, and its
     `ep4ce6Sdram` preset were removed 2026-12-24 (the owner's decision:
     untestable boards stay out). The part, `FpgaDevice.EP4CE6E22`, stays.
   - **`StandaloneConstraintSnapshotTest`** freezes the seven standalone
     builds that render through the generators (the exercisers, the flash
     programmer, the UART test), found from their build objects. It was
     proved red.
2. **Board data right before it moves.**
   - **The litex-boards cross-check as a test. Done 2026-12-24:**
     `hw.LitexBoardsTest`, 817 pins and 9 clock frequencies on 11 boards
     against a committed fixture from litex-boards `a32bc4da`. Five known
     differences are stated exactly. Two are new: the i5's SDRAM data
     numbering, and the EP4CGX150's SDRAM clock on E22 here, J23 in LiteX
     (not checked against the schematic).
   - **The DB_FPGA V5's UART1. Done 2026-12-24.** `TXD1` sat on the
     RP2040's own transmit (GPIO4): it was named from the RP2040's side,
     where UART0 is named from the FPGA's. It is swapped now, and
     `DbV5UartNamingTest` holds both UARTs; it was red on the old data. No
     preset uses UART1, so no snapshot changed.
   - **The A-E115FB's SD card and SMA pins. Done 2026-12-25.** They come
     from the vendor's 2019 pin table, read from the workbook's cells. For
     the SD card the table agrees ball for ball with the board doc's
     socket-pin table, DAT0-3 order included. `Ae115fbVendorPinsTest` holds
     them; it was red first. Neither has run on the board.
3. **A generic binding.** A design asks the board for a resource (serial 0,
   the SDRAM, Ethernet) and gets top-level ports. Their pins, I/O standards,
   pulls and differential pairs are recorded for the generators. Start with
   what JOP uses. **The design is in the journal. Done 2026-12-25:**
   - steps 1 and 2: `hw.binding.PinBinding` and `PinResolver.bindings`,
     which the three generators render (`PinBindingTest`);
   - step 3: every board port of JopTop and of the seven standalone tops is
     a request (`hw.binding.Request`, with JOP's naming in
     `jop.config.JopPorts`), except the vendor DRAM interfaces.
     `verilogPins`, `topPins` and `sdramPinMap` are gone.
   - step 4: the timing model and the XDC, LPF and QSF renderers are in
     `hw.binding`; JOP supplies its layouts and its timing as data.
   - step 5: the Atari 800's Wukong top (atari800-spinalhdl) makes its ports
     and its XDC from `hw.binding`; its spec holds the XDC to the
     hand-written one (53 pins).

   Left: the Atari's Vivado flow still reads its hand-written XDC.
4. **The generators move** out of `jop.*` and take the binding's records,
   not `DeviceType`. Every snapshot stays byte-identical.
5. **JOP's builds use the binding;** `verilogPins` goes. The snapshots stay
   byte-identical.
6. **The Atari 800,** in its own repository, builds its Wukong top from the
   generic layer. Its generated constraints are compared with its
   hand-written `.xdc` (62 pins). It also needs per-signal differential I/O
   standards (TMDS_33, LVCMOS33D) and devices we do not model (HDMI, audio,
   joysticks).

**Carries:** untestable boards stay out of this repository (PR #1);
`GenericEP4CE6` and `ep4ce6Sdram` went on 2026-12-24. What
plugs into a header is an assembly fact: our Wukong declares JOP's two Pico
UARTs on J11, where the Atari runs an SPI link.

---

## Step 3, the binding: a design for review (2026-12-25)

**Where it stands.** Each generator asks `PinResolver` for pins by kind:
- `clockFpgaPin`, `resetFpgaPin`, `ledPins`, `sdramPins`;
- `devicePins`, which goes through `DeviceType.verilogPins`;
- `ioStandard`.

It then writes its vendor's syntax around them. `PinResolver` mixes two
things: `hw`'s board data (devices, connectors, `SystemAssembly.resolvePin`,
I/O standards), which is generic, and JOP's naming of top-level ports
(`verilogPins`, `sdramPinMap`), which is not.

**The design: one record between them.** `hw.binding.PinBinding(port, ball,
ioStandard, pull, diffPair, kind)` is one top-level port bit on one ball. It
lives in the `hardware` project, which imports nothing of `jop.*`.
- **A design gets its bindings** by asking the board for a resource: a
  device by part or role, and an index. The resource's signals resolve to
  balls through the board data. The design names the ports, or keeps a
  default naming.
- **In SpinalHDL**, `request()` creates the top-level IO for the resource
  and records its bindings for the elaboration.
- **The generators** render a `Seq[PinBinding]`, plus the clocks and the
  timing facts, and take no `JopConfig`.

**The path.** Each step keeps all 55 + 7 snapshots byte-identical and
`TopPortPinTest` green:
1. **`PinBinding` and `bindings(design)`.** The second is
   `PinResolver`'s answer as records. A test holds every generator's pin
   lines equal to those records, for every preset.
2. **The generators render from the records.** Their pin sections take a
   `Seq[PinBinding]`, and the `JopConfig` entry points become adapters.
3. **`request()` and a naming policy.** JOP's `verilogPins` and
   `sdramPinMap` become JOP's policy, and `JopTop` takes its ports from
   `request()`. Then `verilogPins` goes.
4. **The generators move** into the generic layer, with the timing facts
   they need as data.
5. **The Atari 800's Wukong top** uses the generic layer, through an sbt
   `ProjectRef` to a checkout or `publishLocal`. Its generated XDC is
   compared with its hand-written one (62 pins). It also needs per-signal
   differential standards (TMDS_33) and devices we do not model.

**The owner's decisions (2026-12-25):** the generic layer lives in the
`hardware` project, as `hw.binding`; step 1 may start, with a stop for
review before step 2.

**Step 1, done 2026-12-25.**
- **`hw.binding.PinBinding(port, ball, kind, ioStandard)`**, with
  `PinKind`: Clock, Reset, Led, SdramClock, Sdram, Device and Parked. The
  last is `Board.parkedPins`: ports a design has but the board does not
  wire, which XdcGenerator and LpfGenerator give free balls.
- **`PinResolver.bindings(design)`** gives the set every generator
  assembles from PinResolver's functions, as records.
- **`PinBindingTest`.** For all 54 presets with constraints and the 7
  standalone designs, the port -> ball pairs in the rendered files equal
  the bindings exactly, and each port is bound once.
  - Red as an empty stub: 61 of 62 failed.
  - Red with one LED bound too many: 19 presets failed, "bound but not
    pinned: led[2]".
  - The first full version missed the parked pins, and the six Colorlight
    presets failed until `bindings` took them.
- **No generated file changed:** every snapshot is byte-identical. The
  unit suites (28 hardware tests and 1,255 others) and the build guards
  pass.

**Step 2, done 2026-12-25: the generators render the records.**
- **The entry points that take records:**
  - `XdcGenerator.generate(design, pins)` and `LpfGenerator.generate(design, pins)`;
  - `QuartusProject.generate(..., layout, pins)`, through
    `QsfGenerator.toQsf`, `toIoStandards` and `ethRxCapture`.

  Each `generate(design)` is now an adapter over `PinResolver.bindings`.
  No generator calls PinResolver's per-kind functions, and
  `PinResolver.ioStandard` is gone.
- **The record carries two facts the generators used to read elsewhere:**
  - the pull. `Board.portPulls` is now typed `hw.PortPull`, where it
    held Vivado's strings. It is not called `Pull` because `spinal.core`
    has one.
  - the reset's polarity, `PinKind.Reset(activeLow)`, which the XDC and
    LPF print.
- **Rules now written once:**
  - `bindings` gates the SDRAM and parked records on the design.
  - A design has one clock binding, on the port its timing names
    (`PinBinding.one`); the XDC and LPF refuse anything else.
  - QsfGenerator refuses a record with a pull: no Altera board asks for
    one, and it renders none.
  - The LPF applies a record's pull on every port. Before, only reset and
    device ports took a board's pull; no board asks for one anywhere else.
- **The tests:** three more in PinBindingTest. Each generator gets records
  the board does not give: every ball moved one record on, every port on
  another I/O standard, every port pulled. Its output must follow them, and
  Quartus must refuse the pull.
  - Red with the record-taking entry points ignoring their records: all
    three failed.
- **A guard it tripped:** GeneratedConstraintsTest's vendor refusal.
  - `QsfGenerator.generate` had reached its Altera check only through
    `pinAssignments`. The Quartus project script had too, and no test
    covered it.
  - `QsfGenerator.requireAltera` is now called by every Quartus entry point.
  - The test covers the project script as well: red, then green.
  - So does `QsfGeneratorMain --pins-only`, which lost the check the same
    way. Nothing invokes it, so its body became `QsfGenerator.pinsOnly`,
    which the test reaches: red, then green.
- **No generated file changed:** all 54 + 7 snapshots are byte-identical.

**Step 3's guard, 2026-12-25 (the owner's order: guard first, then the UART).**
- **`TopPortSnapshotTest`** freezes each preset's top: its module name, then
  every port's direction, name and width, in the module's order. It covers
  all 56 presets, the two-system designs included, in
  `spinalhdl/src/test/resources/top-port-snapshots/`.
  - Every fixture equals its generated module header, and a retake was
    byte-identical.
  - Proved red on all 56 presets twice: by swapping two port declarations,
    and by renaming a port.
  - The top is elaborated by `TopElaboration`, which TopPortPinTest now
    shares.
- **The RTL comparison for each change** uses the Verilog that test leaves
  in `build/standalone/TopPortSnapshotTest-<preset>/`.
  - **Normalisation:** the generator, git-hash and date header lines are
    dropped, and SpinalHDL's source-line names lose their number
    (`when_JopTop_l632` becomes `when_JopTop_l`). The `.bin` memory images
    are compared as they are.
  - **Validated before use:** two runs of unchanged code compare identical,
    and so does a two-line shift of JopTop.scala. A renamed port compares
    different.
  - Each change in step 3 must compare identical, on all 56 presets.

**Step 3, the UART, done 2026-12-25.**
- **The generic half, `hw.binding.Request`:**
  - `PortRequest(signal, port, dir)` is one port a design asks of a board
    device.
  - `Request.bind(assembly, part, requests, kind)` binds each request to
    its ball. It refuses a part the assembly lacks, a signal the part does
    not wire, and a pin that reaches no ball.
  - `Request.make(requests)` makes the ports, in request order and named
    as requested.
  - Binding needs no elaboration, so the generators still run without one.
- **JOP's naming policy, `jop.config.JopPorts`:**
  - `JopPorts.uart` gives TXD out and, unless the UART only transmits, RXD
    in. System 0's ports are `ser_txd` and `ser_rxd`; system n's carry `_n`.
  - JopTop makes its UART ports from it, at the point it used to declare
    them, so the module keeps its port order. A txOnly UART is refused
    there: JopTop's serial boot and console read `ser_rxd`.
  - `PinResolver.devicePins` binds the same requests.
  - `UartPartOverride` checks the same signals.
  - The UART's `DeviceType.verilogPins` table is gone; the other device
    types still name their ports there.
- **The test, `UartRequestTest`.** A UART placed on a part that is no
  UART, or on a part the assembly lacks, is refused by name. Both were red:
  `devicePins` dropped every signal it could not find, so such a UART built
  with unplaced ports. A third test, green before and after, holds that a
  transmit-only UART asks for TXD alone.
- **Identical:** the port snapshots (56 presets), the normalised RTL (56
  presets, against the base capture) and the constraint snapshots (54 + 7).

**Step 3, the reset, the LEDs, the SDRAM and the Ethernet, done
2026-12-25.** The owner chose all four, each in its own commit, with one
review at the end.
- **The request grew:**
  - `PortRequest(port, dir, signals, bus)`. A bus binds bit i as
    `port[i]`, even one bit wide.
  - `PortDir.InOut` is made as a tri-state, which the top's InOutWrapper
    turns into an inout. For it, the hardware project now depends on
    spinalhdl-lib; still SpinalHDL only.
  - `Resource` is any signal -> pin map: a device, or the assembly's LEDs.
  - `Request.adopt` names a library bundle's fields from requests, and
    refuses a field whose direction, width or shape differs.
  - A bit the board parks (`Board.parkedPins`) binds as Parked; any other
    unwired bit is refused.
- **The reset:** JopTop makes `reset_n` from `JopPorts.reset(resetInput)`.
  The Xilinx `resetn` and the DDR2 top's `reset` are SpinalHDL's
  clock-domain resets, so they are bound but not made.
- **The LEDs:** the assembly's LED choice moved from `PinResolver.ledPins`
  to `SystemAssembly.ledMapping`. JopTop makes its `led` bus from
  `JopPorts.leds`.
- **The SDRAM:** `Request.adopt(SdramInterface, JopPorts.sdram(layout))`
  names the interface's fields, and `sdram_clk` is made from
  `JopPorts.sdramClock`. `PinResolver.sdramPinMap`, `sdramPins` and
  `sdramClockFpgaPin` are gone.
- **The Ethernet:** `JopPorts.ethernet(params)` replaces
  `EthernetTopWiring.topPins` and `DeviceType.Ethernet.verilogPins`.
  JopTop's device-port loop makes a requested type's ports from its
  requests.
- **Tests:**
  - `EthernetRequestTest`, red first: a GMII PHY with error pins on the
    A-E115FB's 88E1111, which routes neither, is refused.
  - GeneratedConstraintsTest's two-table test now holds each mode's
    request list to its ports, written out.
- **After each resource:**
  - The port snapshots and the normalised RTL were identical on all 56
    presets.
  - Constraint snapshots changed only in line ORDER, where a hash-map table
    had set it: 23 files for the SDRAM and 13 for the Ethernet. Each was
    proved a permutation of the old file, every line kept.
- **What was left of step 3** after this: the SD (SPI, native), VGA (DMA,
  text) and config-flash device types; the seven standalone tops; and the
  board clock. All three moved the same day (below).

**Step 3, finished 2026-12-25.** The owner chose to finish it, with one
review at the end.
- **The guard reached the seven standalone tops** (the exercisers, the
  flash programmer and the UART test):
  - Each design is a `StandaloneDesign`, whose `elaborate` is its build's
    one generation call, shared by the build and the tests.
  - All seven builds' normalised RTL was identical before and after that
    move.
  - TopPortSnapshotTest freezes their ports, and TopPortPinTest checks
    them against their pins. All agreed; proved red by renaming one.
- **SD, VGA and the config flash are requests** (JopPorts.sdSpi,
  sdNative, vga, cfgFlash). Three things went with them:
  - `DeviceType.verilogPins`;
  - `DeviceTopWiring.topPins`, with `TopPin` and `TopPinType`;
  - JopTop's topPins branch.

  A device JopTop wires must request its ports, and
  `PinResolver.devicePins` binds only requests.
- **The board clock is a request** (JopPorts.clock). JopTop's `clk_in` and
  the standalone tops' are made from it. A Xilinx `clk` is the default
  clock domain's, so it is bound, not made.
- **The standalone tops make their ports from their designs' requests:**
  clock, UART, LEDs, reset, SD, config flash and SDRAM, in their old
  declaration order.
- **Still declared by hand, on purpose:**
  - the DDR2 and DDR3 memory interfaces, which are the vendor IPs'. Their
    pins are the sourced `ddr2_pins.qsf` and MIG's `mig.prj`, which
    TopPortPinTest reads.
  - JopTop's per-core UART debug ports (`jp1_*`), which no preset enables.
- **Identical after each change:**
  - the port snapshots and the normalised RTL, now on 63 tops;
  - the constraint snapshots, except 10 more reorderings (the SD and VGA
    presets and the SD exercisers), each proved a permutation.
- **A finding:** JopTop named its tri-state ports bare (`e_mdio`,
  `sd_cmd`), and the SD exerciser named the bit (`sd_cmd[0]`). Kept as it
  was in step 3, then settled the same day (below).

**The tri-state naming, settled 2026-12-25** (the owner's choice: build both
ways and read Quartus's pin report).
- **What the exerciser's note rested on.** InOutWrapper makes every
  tri-state Bool an `inout [0:0]`. `tristateIndexed` (2026-08-25, a043acaf)
  copied the hand-written project's `sd_cmd[0]` so the generated pins were
  identical to it. It was never tested as a Quartus requirement.
- **Existing builds:**
  - ep4cgx150DbFull (2026-12-19) assigns `-to e_mdio`, `-to sd_cmd` and
    `-to sd_dat_0`.
  - ae115fbDdr2Eth (2026-12-24) assigns `-to e_mdio`.
  - In both pin reports, the `[0]` ports sit on exactly those balls, as user
    assignments, and neither fit report has Critical Warning 169085.
- **The SD exerciser built both ways**, Quartus 25.1:
  - `-to sd_cmd[0]` and `-to sd_cmd` gave identical pin reports: all 11
    pins on the same balls, every one a user assignment.
  - The fit summaries were identical, and neither had 169085.
- **So both forms work, and both tops now name the ports bare**, as JopTop
  always did. `tristateIndexed` and `PortRequest.indexed` are gone, and the
  exerciser's snapshot changed in exactly its five tri-state names. The RTL
  is identical on all 63 tops.
- **The old project's internal weak pull-ups on SD CMD and DAT**, which the
  generated one dropped, were redundant: the DB_FPGA pulls CMD, DAT0-3 and
  CD up with 4.7 kOhm resistors (R68-R74, docs/boards/images/
  dbfpga-v4-sdcard.png).

## Step 4, the generators in the generic layer: a design for review (2026-12-25)

**The goal.** The XDC, LPF and QSF pin renderers live in `hw.binding` and
take only generic data: records, a timing model and board facts. JOP keeps:
- its naming policy (`JopPorts`);
- its timing derivation;
- its Quartus project script (sources, IP, microcode paths).

**What the generators still read from JOP's design** (other than the
records):

| Generator | Reads | Becomes |
|---|---|---|
| all | design name, assembly name (header comments) | a title in the data |
| XDC | board clock (`TimingConstraints.boardClock`) | the timing model's clock |
| XDC | Ethernet mode (RGMII 100/1000, GMII, MII): its own create_clock, groups, input delays, false paths, IOB lines; `Rgmii1000.TxClockMhz`; the Eth PLL's clock name | generic timing primitives that JOP's Ethernet request supplies |
| XDC | `ClockCapablePins` for the dedicated-route waiver | a generic rule: a clock input on a pin that cannot take one |
| XDC | IOB TRUE on SDRAM DQ/DQM | a per-pin register attribute |
| XDC | CFGBVS VCCO, CONFIG_VOLTAGE 3.3, COMPRESS (literals) | board data |
| LPF | the timing model (`TimingConstraints.forConfig`) | the timing model, passed in |
| LPF | drive and default pull, by JOP port name (`sdram_*` 8 mA, `ser_rxd` UP, clock and LEDs NONE) | per-pin attributes the request carries |
| QSF | FAST_INPUT_REGISTER on GMII/MII RX (`ethRxCapture`) | the per-pin register attribute |
| QSF | FAMILY, DEVICE, entity, device-wide I/O standard | the FPGA, the entity name and the board default |

`TimingConstraints` itself (clocks, groups, PLL derivation, false paths, and
its SDC/XDC/LPF renderers) uses no JOP type and can move as it is. Its
derivation, `forConfig`, reads JOP's devices, PLL roles and memory type, so
it stays JOP's.

**The path.** Each step keeps the constraint snapshots identical and leaves
the RTL untouched; step 4 changes no RTL at all.
1. **The timing model moves** to `hw.binding`; `forConfig` stays in
   jop.generate as JOP's derivation.
2. **Records gain per-pin attributes:** drive, the design's default pull,
   and an I/O register. JopPorts sets them, and the LPF, XDC and QSF read
   them instead of rules on port names.
3. **The XDC's Ethernet section becomes timing data:** clocks, async
   groups, input delays, port false paths and the waiver rule. JOP's
   Ethernet request supplies it.
4. **The generators move** (`hw.binding.Xdc`, `Lpf`, `Qsf`), and JOP's
   `XdcGenerator`, `LpfGenerator` and `QsfGenerator` become adapters.
   `QuartusProject` stays JOP's and calls the generic pin section.

Differential pairs (the Atari top's TMDS) wait for step 5, which needs them.

**The owner's choices (2026-12-25), all four as recommended:**
- comments come from the data JOP passes, so files stay byte-identical;
- the LPF's drive and default pull are carried by the requests;
- the Ethernet timing becomes generic primitives;
- the configuration-bank settings become board data.

**4.1, done 2026-12-25: the timing model moved.**
- `hw.binding.TimingModel` and `ClockConstraint` are the model and its
  SDC, XDC and LPF renderings, unchanged.
- The model has a new field, `generator`: each rendering's header names it
  ("Generated by <generator>"), and JOP's derivation sets "JOP
  TimingConstraints". The header text now comes from the data, as chosen.
- `jop.generate.TimingConstraints` keeps `boardClock` and `forConfig`, JOP's
  derivation, which now returns a `TimingModel`.
- `hw.binding.TimingModelTest` holds the model's contract without a JOP
  design. It was proved red with the old literal header.
- Every constraint snapshot is byte-identical.

**4.2, done 2026-12-25: drive and the default pull are data.**
- `PortRequest` and `PinBinding` carry `drive` (mA) and `defaultPull`, the
  design's electrical choices. `PortPull.Off` is new: an explicit
  PULLMODE=NONE.
- JopPorts states what were LpfGenerator's rules on JOP port names:
  - the UART: TX at 8 mA, RX pulled up;
  - the LEDs: 4 mA, no pull;
  - the clock: no pull;
  - the SDRAM: 8 mA, except DQM, CKE and CSn at 4.
- The LPF renders the board's pull, else the default, and the drive, from
  the record. The XDC and QSF still render a board's pull only.
- PinBindingTest hands the LPF a drive and a default pull it would never
  choose itself (12 mA, pulled down) and holds every IOBUF to them. Red with
  the record's drive ignored.
- The Colorlight snapshots hold 151 `DRIVE=8`, 36 `DRIVE=4`, 7
  `PULLMODE=UP` and 22 `PULLMODE=NONE` lines, all byte-identical. The RTL is
  identical on all 63 tops.
- **A change to the design: the I/O register is not a per-pin attribute.**
  The XDC packs the SDRAM's DQ and DQM into IOBs, while the QSF registers
  only the Ethernet's RX inputs, so one flag cannot reproduce both files.
  The register placement joins 4.3 as a primitive, which JOP's derivation
  supplies for each vendor, beside the Ethernet timing.

**4.3, done 2026-12-25: the interface timing is data.**
- `hw.binding.XdcLine` holds the Vivado primitives a design asks for beside
  its pins:
  - comments and blank lines;
  - create_clock and a lone-group async clock;
  - input delays (max or min, rising or falling edge, -add_delay);
  - port false paths, and IOB registers;
  - a route waiver for a clock input, which the renderer writes only when
    the pin cannot take a clock (hw.ClockCapablePins), and refuses for a
    clock with no pin.
- `XdcBlock(after, lines)` places a block after one pin section.
- `jop.generate.JopConstraints` is JOP's derivation, the last code here to
  read JOP's device parameters:
  - the SDRAM's IOB packing, after the SDRAM pins;
  - each Ethernet mode's timing (RGMII 100/1000, GMII, MII), after the
    peripherals' pins, with JOP's comments as data;
  - the Ethernet PHY clock-flag check;
  - the Quartus input registers (`qsfInputRegisters`).
- `XdcGenerator.render(config, pins, blocks)` writes whatever blocks it is
  given, and no longer reads `config.devices`, the PLL roles,
  `XilinxClkWiz` or `ClockCapablePins`. `QsfGenerator.ethRxCapture` renders
  JOP's register ports.
- `hw.binding.XdcLineTest` holds each primitive's syntax and the waiver
  rule. It was red with the waiver written whatever the pin.
- Every constraint snapshot is byte-identical, PhyClockPinTest still passes,
  and no RTL changed.

**4.4, done 2026-12-25: the renderers are generic.** The owner chose that
each file's layout is JOP's: the sections, their comments, their order and
the SDRAM's grouping.
- **The generic renderers in `hw.binding`:**
  - `Xdc.render(header, sections, assembly, fpga, design)`, which adds the
    boards' pulls and the configuration settings;
  - `Lpf.render(header, timing, sections, ...)`;
  - `Qsf`: the pin lines with the `PIN_` normalisation and the pull
    refusal, the per-port standards, the input registers and the global
    assignments.

  Each knows its tool's syntax and no design's port names.
- **`Board.configVoltage`** is each Xilinx FPGA board's configuration bank,
  3.3 V on all four (i9+, Alchitry Au V2, Wukong, XC7A100T core board).
  CFGBVS follows from it: VCCO at 2.5 V or more, GND below. A board that
  states none is refused.
- **JOP's side:**
  - `XdcGenerator.sections` and `LpfGenerator.sections` are JOP's layouts;
    each `generate` renders them through the generic renderer.
  - `QsfGenerator` delegates to `Qsf`, and `QuartusProject` stays JOP's.
  - `JopConstraints` hands over its lines (`sdramPacking`,
    `ethernetTiming`), and `XdcBlock` is gone.
- **`hw.binding.RenderersTest`** holds each renderer with records no JOP
  design makes. It was red with CFGBVS fixed to VCCO.
- **Every constraint snapshot is byte-identical**, and the RTL is identical
  on all 63 tops.

**Step 4 is done.** Step 5 is the Atari 800's Wukong top on the generic
layer, through an sbt `ProjectRef` or `publishLocal`, its generated XDC
compared with its hand-written one. It needs that project, and differential
pairs (TMDS_33).

## Step 5, the Atari 800's Wukong top on the generic layer: a plan for review (2026-12-25)

**The goal.** The Atari 800 project's Wukong top
(`/home/peter/workspaces/atari800-spinalhdl`, `retro.boards.Atari800WukongTop`)
generates its XDC through `hw.binding`:
- from the hardware project's Wukong board data;
- with its own naming policy.

A test in that project holds the result to its hand-written
`boards/wukong-1080/vivado/constraints/wukong_atari.xdc`. Both projects use
Scala 2.13.18 and SpinalHDL 1.12.2.

**What the Atari top binds: 53 pins** (the step-3 design said 62; it is
53):
- the 50 MHz clock, `clk_in` on M21, timed at 20 ns;
- the reset key, `rst_n` on H7;
- HDMI: `tmds_clk_p/n` and `tmds_data_p/n[2:0]` on D4/C4, E1/D1, F2/E2,
  G2/G1, all TMDS_33;
- the Pico 2 W's SPI link on header J11: `fpga_spi_sck` A4, `fpga_spi_mosi`
  A5, `fpga_spi_csn` F4, `fpga_spi_miso` H4;
- the W9825 SDRAM under the Atari's names (`sdram_cke`, `sdram_addr[12:0]`,
  `sdram_dq[15:0]` and so on), all LVCMOS33.

**Already in `hw.Board.WukongXC7A100T`:** the clock, the reset switch
(H7), the HDMI pairs, the J11 header (1-4 = H4, F4, A4, A5) and the W9825.

**What the generic layer still needs (this repo):**
1. `IoStandard.Tmds33`: Vivado's TMDS_33. Quartus and nextpnr have no such
   name, so rendering it there is refused.
2. A design's own I/O standard on a request (`PortRequest.ioStandard`), for
   TMDS_33 on the HDMI outputs. The board's `portIoStandards` are keyed by
   port name, which is one design's naming. A request's standard that
   conflicts with the board's is refused.
3. The rig on J11 as board data: the Pico 2 W's SPI1 link (SCK J11:3, MOSI
   J11:4, CSn J11:2, MISO J11:1), in an assembly with the Wukong, as the J11
   UART adapter is (`wukongWithJ11Uart`).
4. `BITSTREAM.GENERAL.COMPRESS` becomes the design's choice: JOP's is TRUE,
   and the Atari's file has none. `Xdc.render` writes it for every design
   now.
5. The hardware project consumable from another build: an `organization`
   for `publishLocal`, or a `ProjectRef` to a sibling checkout.

**The Atari side** (changes in that repo, with the owner's approval):
6. Its naming policy: `clk_in`, `rst_n`, `tmds_*`, `fpga_spi_*`, and
   lowercase `sdram_*`, as requests over the Wukong's devices.
7. An XDC main: bind the requests, lay out the sections, call
   `Xdc.render`.
8. A test against `wukong_atari.xdc`. Its substance must match: the 53
   (port, pin, IOSTANDARD) triples and the clock. Comments and order may
   differ.
9. Later, and optional: its top makes its ports from the requests, as
   JOP's tops do.

**Noticed on the way:** the Atari top's `io` comments give the SPI pins as
G7, G8, G5 and D5. `wukong_atari.xdc`, which is what builds, says A4, A5,
F4 and H4 (J11). The comments look stale.

**Open for the owner:**
- **The link:** `publishLocal` of the hardware project, which decouples the
  builds and needs an organization and a version; or `ProjectRef` to a
  sibling checkout, which tracks this repo's head.
- **Where the J11 SPI rig lives:** in `hw.Board` beside the J11 UART rig,
  or in the Atari project, as its own Board value.
- **How far:** the Atari's constraints only (items 6-8), or its top's ports
  too (item 9).

**The owner's step-5 choices (2026-12-25):** a `ProjectRef` from the Atari
build to this checkout's `hardware` project; the J11 SPI rig declared in the
Atari project; and the Atari top's ports made from requests too, not only
its constraints.

**5.1, done 2026-12-25: what the generic layer lacked.**
- `IoStandard.Tmds33` (TMDS_33). `IoStandard.nameFor` refuses a standard
  its toolchain has no name for, and the renderers go through it, so
  Quartus and nextpnr refuse TMDS_33.
- `PortRequest.ioStandard`, the design's own standard, which reaches the
  records. JOP's `PinResolver` refuses one that disagrees with the board's
  per-port standard.
- `PortDir.Analog`: a raw `inout(Analog(...))` the design drives itself, as
  the Atari's SDRAM data bus is. `adopt` reads an inout field as one.
- `Resource.clock(boardClock)`, which JopPorts now uses.
- `Xdc.render(..., compress)`: bitstream compression is the design's
  choice. JOP passes true.
- **Tests:**
  - RenderersTest gains TMDS_33 and compression.
  - The new RequestMakeTest elaborates made ports: request order, names, and
    an Analog bus as a raw inout. It was red with Analog made as an output.
- Every JOP constraint snapshot is byte-identical.

**5.2, done 2026-12-25: the Atari 800's Wukong top is on the generic
layer** (atari800-spinalhdl b33b7b1, local).
- **Its build links this checkout's `hardware` project as source:**
  `ProjectRef(file("../jop-spinalhdl"), "hardware")`. Loading it also runs
  this build's plugins; nothing was written to this repo but the
  git-ignored `.bloop/`.
- **`WukongAtariBinding` is the Atari's naming policy:** requests over
  `hw.Board.WukongXC7A100T`, plus a rig board it declares for the Pico 2
  W's SPI1 link on J11 (`picoSpiRig`, the owner's choice):
  - `clk_in`, `rst_n`;
  - `tmds_*` at TMDS_33;
  - `sdram_*`, its data bus `PortDir.Analog`;
  - `fpga_spi_*`.
- **`Atari800WukongTop` makes its io from them** (the owner's choice: the
  ports too). Its SystemVerilog is identical to before once SpinalHDL's
  line-numbered names are normalised; the only differences were a
  nine-line shift. A control run of the old code compared identical first.
  The capture tool had normalised only `.v`, and now normalises `.sv` too.
- **`WukongAtariBinding.xdc`** renders the same requests through
  `hw.binding.Xdc`. `WukongAtariBindingSpec` holds it to the hand-written
  `wukong_atari.xdc` (53 ports, the same pins and standards; the clock; the
  bank). It was red with DQM0 and DQM1 swapped.
  - Its first parser was wrong: a Scala regex matches the whole line, and
    the port pattern stopped at a bus bit's `]`, leaving 14 pins.
  - A Python check made the same mistake on both files and agreed.
  - The size assertion (53) caught it.
- **The Atari's whole suite passes** (30 tests).
- **Still hand-written:** the Atari's Vivado flow reads `wukong_atari.xdc`.
  Switching it to the generated file wants a bitstream built from it and
  run on the Wukong.

**The questions, as they were put (now answered above):**
- **Comments that name JOP** in generated files, such as
  `# Ethernet: RGMII at 100 Mb/s (jop.io.Rgmii100)`. Either they come from
  the data JOP passes, so the files stay byte-identical, or the generic
  layer writes its own and the change is proved comment-only.
- **The LPF's drive and default-pull rules:** carried by the requests, or
  kept as an LPF rule keyed by record kind.
- **The Ethernet timing:** generic primitives (input delay, false path,
  clock group), or an RGMII/GMII interface type in `hw.binding`.
- **The configuration-bank settings** (CFGBVS, CONFIG_VOLTAGE): board data,
  or constants as now.

---

## The litex-boards cross-check is a test (2026-12-24)

**What it does.** `hw.LitexBoardsTest` compares the board layer with
litex-boards, as the hand check of 2026-12-22 did, and CI's simulation-tests
job runs it (`hardware/testOnly hw.*`).
- **LiteX's side** is a committed fixture,
  `hardware/src/test/resources/hw/litex-boards-pins.tsv`: 826 facts from the
  ten LiteX descriptions of our boards, from litex-boards `a32bc4da`.
- **The extraction script** is `hardware/scripts/litex_boards_pins.py`. It
  parses LiteX's Python as text and never imports or runs it. It leaves out
  76 named entries, each with its reason, and stops if one matches nothing.
- **The licence.** The fixture is BSD-2-Clause and carries the source files'
  notices and litex-boards' licence (`LICENSES/BSD-2-Clause.txt`,
  THIRD-PARTY.md).

**What it compares:** 817 pins and 9 clock frequencies on 11 boards.

| board | pins compared |
|---|---|
| EP4CGX150 core | 156 (both headers and 48 on-board pins) |
| XC7A100T core | 112 |
| DB_FPGA V4 | 85 |
| DB_FPGA V5 | 70 |
| Wukong | 57 |
| Colorlight i5 | 83, its ext board's console included |
| Colorlight i9+ | 186, 106 of them SODIMM pins |
| Alchitry Au V2 | 12 |
| MAX1000 | 49 |
| A-E115FB | 7 |

Every pin of ours is compared or listed with its reason. So is every board in
`object Board`; five have no LiteX counterpart.

**Five differences are known,** and each is stated exactly, so a change on
either side fails the test, the difference going away included.
1. LiteX's DB_FPGA VGA colour bits are reversed (V4 and V5).
2. LiteX's V5 names the PHY reset `int_n`.
3. The A-E115FB's A11 clock is 100 MHz here and 27 MHz in LiteX.
4. **New:** the i5's SDRAM data lines are numbered differently; they are
   compared as a set.
5. **New:** the EP4CGX150's SDRAM clock is on E22 here and on J23 in LiteX.
   QMTECH's reference names J23 `sdram_clk_sample`, and our SDRAM has run on
   E22 since 2026-02. This is not checked against the schematic.

**Proved red.**
- With no known differences listed, five boards failed on exactly those.
- Eight scratch edits, each alone, failed with their own messages:
  - a wrong header pin in Board.scala;
  - a wrong fixture pin;
  - a stated difference changed;
  - a renamed one gone;
  - an i5 data ball off the bus;
  - an uncompared new device;
  - an over-broad exemption;
  - an unlisted board.

**Also fixed:** two stale header numbers in `hw.ClockCapablePins`. RX_CLK
and TX_CLK are J3:37 and J3:22. That text reaches no generated constraint
file; every snapshot is unchanged.

**Not caught, by design:** the V5's `TXD1`/`RXD1` naming. LiteX gives the
RP2040's pins no direction, so the test pairs them by GPIO.

Guard: `hw.LitexBoardsTest`, in CI's simulation-tests job.
