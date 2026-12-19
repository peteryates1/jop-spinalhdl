# Item 173 — ~~Generic JOP, hardware support and one lab's setup are not separated~~ — CLOSED 2026-11-03: the setup is `setup/`, and the hardware an sbt project of its own that does not depend on JOP

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 173](../current-status.md#item-173).


**Raised 2026-10-28** by the user, planning per-board MAC addresses for more
i9+ modules on Atari-800-derived base boards. Three layers:

- **Generic**: basic JOP for every board and environment -- the core,
  microcode, runtime, net stack, tools, generators and flows.
- **Hardware support**: boards, modules and parts that anyone with the same
  hardware can use -- `Parts.scala`, board designs, assemblies, presets, the
  per-board Makefiles and board docs.
- **A setup**: one lab's physical units -- which module sits on which base
  board, what is fitted and working on each, its probe and console serials,
  its network identity, and the host's toolchain locations.

**Where setup facts sit today** (2026-10-28):
- `Board.scala`: 25 probe, console and loader-cable fields on board DESIGNS.
  A second physical copy of a PCB therefore becomes a copied board
  (`ColorlightAtari800BaseV1Unit2`) and a copied assembly.
- `fpga/scripts/jtag_probe_map` (18 entries) and `usb_serial_map` (14): this
  lab's serial numbers inside generic tools.
- Flow defaults: host paths under `/opt` -- JDK 8 and 17, Quartus 18.1 and
  25.1, Vivado 2025.2.
- `NetConfig`: one MAC and one IP for every board ([item 174](../current-status.md#item-174)).

**Meanwhile:** no new setup facts go into the generic or hardware layers.
Board instances (item 174) are the first piece of the setup layer, and start
outside `Board.scala`.

**Agreed order (2026-10-28):** untangle inside this repo first -- the three
layers as packages or sbt subprojects, with a guard that dependencies point
only downward. Separate repos may follow: the user wants the layers usable
on their own, so that JOP is easier to get running on new hardware (getting
the original JOP running took years). If so, the setup layer would move first,
to its own private repo, since this repo is public. A generic/hardware split
would come only when they stop changing together.

**Board designs cleaned 2026-10-31:** every unit's probe, console and loader
moved off `Board.scala` into `jop.setup.Instances`, and `Board` lost the four
fields. Eight units: `jop-i9plus-1`, `jop-i5-1`, `jop-ep4cgx150-1`,
`jop-xc7a100t-1`, `jop-wukong-1` and `jop-ae115fb-1` are on the LAN, with
MACs `02:4a:4f:50:00:01`..`06` and their names as hostnames; `jop-au-1` and
`jop-cyc5000-1` have no network connection, so no MAC. A unit has one MAC
per Ethernet port in use and its image carries port 0's: the Colorlight
modules have a second PHY that JOP may drive later (user). Colorlight's i5/i9 ext board is NOT a unit: no module is fitted
(the only i5 is jop-i5-1's, and that base board may take a second i9+), so
the `colorlightI5*` presets reach nothing until one is. A unit
may be built as several assemblies -- the EP4CGX150 with either daughter
board, the Wukong with or without its J11 adapter. Test first: `InstanceTest`
holds every preset's descriptor (probe, console, loader, tool) to what it said
before the move, green on both sides, and failed first on `Board` still
declaring the fields, on unit-less Ethernet presets, and on a unit spanning
two assemblies. `check-probe-selection.sh` now reads only the instances and
fails if `Board.scala` declares a unit fact again (proved red four ways).
`UnitAccess` and `NetIdentity` moved to `config/UnitFacts.scala`, which
`Const.java` now depends on (red first in `check-generated-deps.sh`; Board.scala,
their old home, never was a prerequisite). Found on the way: the descriptor
cannot describe a two-system preset (`wukongDualIndependent`, `wukongDualSmp`
die on `CORES=`), so hw_verify has never run them. Only the MAX1000 and the
generic EP4CE6 have no unit; neither has Ethernet.

**Form decided 2026-11-01 (user): TOML files in `setup/`** at the
repository root (`JOP_SETUP` names another directory), read only through
`fpga/scripts/jop_setup.py`: Python imports it, bash and Make run it. Chosen
over a Scala package because Make, bash, Python and Scala all need these
facts, a lookup must not start sbt, and the directory can move to a private
repository as it is.

**Step 1 done 2026-11-01: probes and consoles.** `setup/probes.toml` (11
probes, with the expected IDCODEs folded in) and `setup/consoles.toml` (14
consoles) replace the heredoc tables in `jtag_probe_map` and `usb_serial_map`,
and take the lab history out of their comments. The reader refuses what bash
would misread without a sound: a `|` inside a field, an unknown key (a
misspelt `idcode` would drop a board's chain check), an unknown probe kind,
and an IDCODE that is not eight hex digits. `test_jop_setup.py` (16 tests) was
written first and red against a reader that only joined fields. Every
registry answer that does not touch a chain -- `--boards`, both listings,
`--serial`/`--cable`/`--busdev` for 12 aliases, `--tty`/`--by-id` for 15 --
was identical before and after; only the usage text changed. `--assert-device`
read the EP4CGX150 (Quartus) and the XC7A100T (openFPGALoader) through the new
table. Guard: `check-setup-layer.sh` fails on any setup serial outside
`setup/` and the records. It was red first on the two tools and on two board
Makefiles (a hardcoded by-id fallback in `colorlight-i5`, a serial in a
`cyc5000-sdram` comment). `check-probe-selection.sh` now reads the registry
through the setup; re-proved red two ways.

**Step 2 done 2026-11-01: the units.** The eight units are
`setup/units.toml`; `jop.setup.Instances` keeps only the lookups, over what
`UnitsFile` reads (tomlj 1.1.1, the one new dependency). Assemblies are named
by `SystemAssembly.name`, found by reflection (`SystemAssembly.all`) so that a
new design cannot be left out. Both readers refuse an unknown key (a misspelt
`loader-cable` would make a unit a quartus unit, the CYC5000 class), a wrong
type and a MAC two units share. Scala also refuses an assembly or part the
designs lack, and Python a probe or console the registries lack.
`UnitsFileTest` (12 tests) was written first: red because it did not compile,
then red on tomlj's `containsStrings`, which TOML 1.0 deprecates. Its last
test holds Scala's reading of the lab's units to `jop_setup.py table units`.
`InstanceTest` held every preset's descriptor, MAC and hostname unchanged
(43/43 with the Colorlight suites). `java/Makefile` makes `Const.java` depend
on `units.toml`: red first in `check-generated-deps.sh`.
`check-setup-layer.sh` now also fails on a unit DEFINED outside `setup/` -- its
name as a whole string literal outside the tests, or one of its MACs. It was
red first on the eight names in `Instances.scala`, and on a MAC pasted into a
Makefile. `check-probe-selection.sh` reads the units through `jop_setup.py`;
re-proved red three ways. Found on the way: the i5 Ethernet bring-up frame
(`make_frame.py`, 2026-10-26) sent from `...:00:05`, picked before units had
MACs and since issued to `jop-wukong-1`. Its MAC is now an argument, taken
from `jop-i5-1` (...02), and the sim's frame check reads `frame.hex` instead
of hardcoding the bytes; its 18 checks pass, and the frame check fails
against the old frame.

**Step 3 done 2026-11-01: the flows.** No board Makefile says how its board
is reached. `fpga/unit.mk` (included by `quartus.mk`, `vivado.mk` and
`console.mk`) asks the descriptor -- hw_verify's own selection -- for the unit
the preset in `CFG` is built for, or the one `INSTANCE=` names. The answer is
cached per config in `build/<config>/unit.desc` and remade when `units.toml`
or the config sources change: one sbt start, then a sed. The user chose this
over Makefiles declaring their assemblies for a sbt-free lookup. An
exerciser's descriptor comes from its design object (`GEN_MAIN=...Build` ->
`...Design`). `make unit-info` shows the answer. Thirteen board Makefiles lost
`BOARD_ALIAS`/`CONSOLE_ALIAS`. Five files that handed the registry tools a
literal alias now take it from the unit, or as an argument. One was
`alchitry-au-ddr3-test`, which also fell back to a hardcoded by-id path.

A unit may route consoles by UART part (`consoles` in `units.toml`, the
user's choice). The Wukong's CH340N is its default; its Pico 2 W's CDCs carry
PICO_UART0/J11_UART and PICO_UART1. The descriptor picks per system, and no
longer dies on a two-system preset: `SYSTEMS=` and `CONSOLE_ALIAS_<system>`.
The Wukong's dual targets take `SYSTEM=ddr3`/`sdr` instead of naming the
CDCs. Red first, against the old descriptor: `wukongDdr3 uart=PICO_UART0` got
the CH340's alias, and `wukongDualIndependent` died in `.system`.

Every board directory resolves the probe and console it did before, for its
default `CFG` and the alternates tried (DbV5Eth, DbFull, xc7a100tDbMii, the
Colorlight Eth presets). Three differences, all intended:
- `max1000` now has none. It has no unit; before, it named a `max1000` probe
  alias that does not exist.
- The Colorlight ext board has none, since no module is fitted.
- `wukongDualIndependent` without `SYSTEM` gets its first system's Pico CDC,
  not the CH340, which carries nothing in a dual build.

On hardware, through the new flow and without rebuilding (`make -o`): the
EP4CGX150 (Quartus; `assert-device` read 028040DD through the unit's probe)
and the XC7A100T (Vivado, dirtyJtag busdev 1:5) each programmed and printed
`Hello World!` through the unit's console. The Wukong's dual halves resolved
to the Pico's if03 (ddr3) and if01 (sdr).

`check-setup-layer.sh` now also fails on a board Makefile that sets the
aliases, or on a literal alias handed to a registry tool. It was red first on
13 Makefiles, the Wukong's `CONSOLE_DUAL_*` pair, `console.mk`'s INSTANCE
override and six literal aliases. A `SERIAL_PORT` given on the command line
skips the unit lookup, so `check-console-baud.sh` starts no sbt. `make
check-build` with no cached descriptors takes 11 s.

**Step 4 done 2026-11-01: the host's tools.** `setup/host.toml` maps each
tool and version to its directory: Quartus 25.1 and 18.1, Questa 25.1,
Vivado 2025.2, JDK 8 and 17. The flows name the version they need --
`QUARTUS_VERSION ?= 25.1` in `quartus.mk`, `18.1` for the A-E115FB,
`VIVADO_VERSION ?= 2025.2` -- and `host.mk` (repository root) supplies the
directory. It reads a cache in `build/setup/`, remade when `host.toml`
changes, and defines `$(call host_tool,<tool>,<version>,<VARIABLE>)` as each
variable's default. An environment or command-line setting still wins; CI
sets `TARGET_JDK_HOME` that way. Scripts ask `jop_setup.py host <tool>
<version>`. With neither a setting nor an entry, the first use stops make with
`this host has no quartus 25.1: add it to .../host.toml ..., or set
QUARTUS_DIR`; `TARGET_JAVAC` became deferred, so `make clean` does not need a
JDK.

26 lines in 23 files lost their `/opt` paths: 9 Java Makefiles, the Quartus
and Vivado fragments and boards, both verification flows, `hw_verify`,
`jtag_probe_map`, `run_bench`, two `util_sweep.sh` and `run_vivado.sh`.
`test_jop_setup.py` (35 tests) gained 7 host tests, written first. Verified:
- `make check-build` passes. Its first run also caught `MAKEFILE_LIST` now
  ending in the cache, which pointed `quartus.mk`'s later includes into
  `build/setup/`.
- A full Java build compiled with the host's javac 8. `Const.java` was
  regenerated (units.toml had changed) with the same MAC and hostname.
- `assert-device` scanned with 18.1's `quartus_pgm`.
- The EP4CGX150 programmed through 25.1's and printed `Hello World!`.
- `make -n` names the host's Vivado.

`check-setup-layer.sh` now also fails on a `host.toml` directory anywhere
outside `setup/` (red first on all 26 lines). It also fails on `jop.setup`
read outside an entry point: red with `jop.setup.Instances.all` planted in
`object Board`.

**The hardware layer, agreed 2026-11-02 (user).** Boards and modules must be
usable by any SpinalHDL project, not only by JOP. That splits the "hardware
support" layer above in two:
- **Hardware**: FPGA devices, other parts, boards, composite boards and the
  board docs. It depends only on SpinalHDL.
- **JOP's support for that hardware**: the presets, the clocks JOP asks for,
  `DeviceInstance` (JOP's I/O devices), the `fpga/` Makefiles, and the JOP
  settings still on `Board` (`useStackCache`, `entityTag`/`entitySuffix`). It
  depends on the hardware layer and on generic JOP.

The model (user):
- A **Board depends on its FPGA**, never the reverse. The types already point
  that way: `Board.fpga` is an `FpgaDevice`, and `Parts.scala` knows no board.
- An **FPGA module is a Board** with an FPGA and other components on it; it
  needs no type of its own.
- **Boards contain boards.** A board's design declares the connector; a
  composite board says which board sits in which connector, and composites
  nest. `SystemAssembly` (a list of boards and a connector-mating map) is the
  flat form, and is where [item 105](../current-status.md#item-105)'s `boards.head` lives.
- **Clocks.** A board offers its clocks: every oscillator, with its frequency
  and the pin it reaches. Some boards have several. A design's PLL definition
  picks one as its reference and states the outputs it wants. Each FPGA
  family supplies the mechanism that builds that PLL, reused by every design.
  Families may share one: altpll serves Cyclone IV GX, Cyclone IV E and
  MAX 10.

Today: every board declares exactly one `CLOCK_*` device, and
`Board.clockFreq` takes the first, defaulting to 50 MHz when there is none.
The PLL hangs off the board: `pllType` names one of 8 `PllType`s, and
`hasEthPll` adds a second PLL (`EthPll`, `pll_125.v`) on two boards. The
family mechanism exists for one family: `PllVendor.generate(spec)`,
implemented only for ECP5 (`LatticeEcpPll`, through ecppll), builds the i5's
PLL from a `PllSpec`. But that spec sits on the board's `PllType`, with its
input a literal 25 and its outputs JOP's. The EP4CGX150's PLL comes from a
separate generator (`DramPllGen`) that hardcodes the board's 50 MHz; the
others wrap IP made outside the generators. These PLLs are the only code in
`Board.scala` that depends on JOP: the blackbox imports, and the i5's
Ethernet frequency read from `jop.io.Rgmii100`.

**Found 2026-11-02: the A-E115FB declares `CLOCK_50MHz` on AB11, which is a
25 MHz clock.** Its board doc lists CLK25M on AB11 and CLK100M on A11, and
both PLLs fed from AB11 -- the DDR2 PHY's and `pll_125.v` -- are built for a
40000 ps input. It is latent: on this board the DDR2 PHY's own SDC times
`clk_in` (the timing report shows 40 ns), and `TimingConstraints` leaves that
clock to the PHY. The wrong number does set SpinalHDL's default clock-domain
frequency (`JopSpinalConfig`); whether anything in that build reads it is not
checked. A PLL builder fed from the board's clocks would build from it. The
board doc also calls the DDR2 reference a 27 MHz oscillator, which the IP
contradicts. The EP4CGX150's and the CYC5000's hand-made PLLs match the
clocks their boards declare. Fixed in step 5, without changing a bitstream.

**Order agreed 2026-11-02 (user):** first, each board declares all its
clocks by name, with a test holding every hand-made PLL's input to the clock
declared on its pin; then the PLL definitions move into the designs, one FPGA
family at a time, ECP5 first since its builder exists.

**Step 5 done 2026-11-02: a board offers its clocks, a design picks one.**
`Board.clocks` declares every clock a board has, each a `BoardClock` with a
name, frequency and pin. The ten `CLOCK_<n>MHz` devices became declared
clocks, named as the board doc names them (the A-E115FB's CLK25M and CLK100M)
or `CLK<MHz>M`. A design takes one in: `BoardDesign.inputClock` is the clock
the design names (`clockName`) or the assembly's only one, and is refused on
an assembly with several when the design names none. It replaces
`Board.clockFreq`, which took a board's first clock or 50 MHz, and the old
`PinResolver.clockFpgaPin`, which took the first clock of ANY board in the
assembly while the frequency came from the FPGA board's -- two lookups that
agreed only because no other board declared a clock. The generators,
`JopSpinalConfig` and `JopTop` read the design's input clock.

`BoardClockTest` (12 tests) was written first. It maps every file that states
a PLL's input -- altpll files, the DDR2 MegaWizard variation, the clk_wiz
scripts, the i9+ Makefile's `-in_freq` -- to the board clock that feeds it,
and was red on exactly the A-E115FB's two. It refuses a PLL input anywhere in
the tree that no row covers (proved red by dropping the i9+ row). It pins two
files no row can check. The MAX1000's `max1000_pll.v` is a fit-check stub
that passes its 12 MHz input straight through, while `max1000Sdram` assumes
80 MHz: an image built today would run its UART and timers 6.7x slow. And
`fpga/ip/ep4ce6_pll.vhd`, which `PllType.AlteraEp4ce6` names, has never been
committed, so the generic EP4CE6 cannot be built. Neither board is a unit
here; the Altera PLL builder is what fixes both. The A-E115FB declares
CLK25M and CLK100M; its presets and the DDR2 exerciser name CLK25M, and the
exerciser's `clkMhz` now comes from that clock instead of a literal 25.

Nothing built changes. The generated constraints of all 45 presets and the 7
exerciser designs are identical before and after. The one difference was in
an XDC the comparison made the Xilinx generator write for the A-E115FB
designs (sys_clk 20 -> 40 ns) -- no flow writes one, since the A-E115FB is a
Quartus board -- and the generators now refuse another vendor's part
(GeneratedConstraintsTest, red first on exactly that XDC). That refusal also
caught `ConnectorResolutionTest` reading the Altera preset `ep4cgx150DbFull`'s
pins through the XDC generator; it reads the Quartus assignments now.
The Verilog of `ep4cgx150Serial`, `wukongDdr3`, `colorlightI5Sdram`,
`ae115fbDdr2` and `ae115fbDdr2Eth` is byte-identical, so the wrong 50 MHz
never reached a bitstream. The A-E115FB board doc's "27 MHz DDR2 reference",
written before bring-up, now says what the IP says.

**Step 6 done 2026-11-02: the first family, ECP5 -- a design defines its
PLL, the family builds it.** A `PllDefinition` -- the board clock it takes,
by name, what it must produce, and the names of its IP module and netlist
instance -- belongs to a design's system (`JopSystem.pll`). `FpgaFamily.pll`
supplies the builder: `PllVendor` GENERATES the IP with the vendor's tool and
INSTANTIATES it. It moved from `jop.generate` to beside the families, since
nothing in it is JOP's, and gained `instantiate`; ECP5's `LatticeEcpPll` is
the first. The i5's PLL left its board (`PllType.LatticeEcp5I5`, the `I5Pll`
blackbox): the four i5 presets share `JopConfig.colorlightI5Pll` -- CLK25M
in; 40 MHz system, 40 MHz SDRAM at 315 deg, 50 MHz RGMII TX -- and
`Board.scala` no longer reads JOP's RGMII code. A system built for another
frequency than its PLL's system output is refused (a detuned UART reads as a
dead board), and so is a PLL on another clock than the design takes in: one
clock input today. `PllGenMain` generates from the design's definition and
refuses a `--module` the design does not instantiate. The exercisers define
their PLL from their `clkMhz` where the family has a builder
(`Pll.forDesign`): on the i5 the SD exerciser builds its own one-output
`pll_sys_40mhz` instead of borrowing JOP's three-output one.

`PllDefinitionTest` (6 tests) was written first and did not compile against
the old code: no `JopSystem.pll`, no family builder, no `PllDefinition`.
`PllVendorTest` now elaborates the builder's instance and holds its ports to
the module ecppll writes. The generated `pll_jop_i5.v` is byte-identical. The
four i5 presets' Verilog is identical except SpinalHDL's names that embed
`JopTop.scala` line numbers (`when_JopTop_l296` -> `l300`; four lines were
added there). The SD exerciser's netlists on the EP4CGX150 and the Wukong are
byte-identical.

Built through the board's own flow (`make -C fpga/colorlight-db-i5`, whose
`PllGenMain` call now reads the design's definition): post-route 41.61 MHz,
PASS at 40. A control routed from the Verilog captured BEFORE the change, with
the same tools, LPF and seed, gives exactly 41.61 MHz too, so the step moved
nothing. On `jop-i5-1` it programmed through the unit's probe (`assert-device`
read 41111043) and ran HelloWorld: download checksum OK at 1 Mbaud, 284 lines
in 25 s; the board is parked in its handshake.

**The 9 MHz below `colorlightDbI5Eth` (50.72 MHz on 2026-10-28) is not a
regression, settled 2026-11-02.** A control build at that day's commit
(107305c) routes this preset at exactly 41.61 MHz, and its Verilog is today's
once line-number names are normalised; the 10-28 Ethernet netlist and today's
route identically, seed for seed. Over seeds 1-8 Ethernet gives 48.30-53.15 MHz
and this preset 41.61-46.89 (seed 1 is its worst), so about 6.6 MHz is the
netlist and the rest the seed. The netlist part is synthesis. The fetch stages'
RTL is identical in both, but yosys maps the bytecode RAM -> microcode ROM
address cone (the critical path) in 13 LUT levels here and 10 there. yosys
0.52's ECP5 `DP16KD` model carries no timing, so ABC9 takes the RAM's outputs
as arriving with the clock (nextpnr: 5.8 ns later) and lets its area recovery
deepen that cone up to the slowest path it does see: here memory controller ->
UART RX FIFO pop (14 levels, 6591 ps), with Ethernet a shallower one (5800 ps).
Giving `DP16KD` a clock-to-out confirms it (a `cells_sim.v` copy with
`(posedge CLKx => (DOxN : DIxN)) = <ps>` arcs, read before `synth_ecp5 -run
coarse:`): 46.68-49.52 MHz at 5300 ps, the physical value (ABC then deepens
the flop paths instead), and 48.98-54.02 MHz at 2500 ps, scaled to ABC's wire
model, for 136 more LUTs. Both i5 flows do this since [item 175](../current-status.md#item-175),
which put this preset at 48.98 MHz. It may also be why item 129's comparator
in the memory controller's IDLE chain cost the i5 7 MHz on a path through
the fetch stage (unverified).

**Step 7, Altera's ALTPLL (2026-11-02).** 7a: Cyclone IV GX, Cyclone IV E
and MAX 10 build the PLLs their designs define (`AlteraAltpll`, d2b1538). The
builder writes a module instantiating `altpll` with each output's reduced
ratio and phase and the input period, and Quartus picks the counters when it
compiles. Everything else is the parameter set of the hand-written
`pll_125.v`: a one-output 125 MHz spec reproduces every parameter of both
copies. An output may state its phase as a delay (`phasePs`); the
EP4CGX150's -3000 ps is one. ecppll refuses a delay rather than round it.
7b: the MAX1000 and the generic EP4CE6 define their PLLs, 80 MHz and the
SDRAM's copy at -3000 ps. The Verilog generator writes them beside the RTL
(`DesignPlls`), the projects read them, and the SDC names their outputs by
role through the builder. The MAX1000's pass-through stub and
`SmallFpgaPll.scala` are gone. The EP4CE6 is a Cyclone IV E part now; it was
filed under Cyclone IV GX, so its project named a family the device is not
in. Every other Altera preset's project and SDC is byte-identical. Quartus
implements both PLLs, x20/3 from 12 MHz and x8/5 from 50, with the SDRAM
output at -3125 ps, the nearest step to -3000 (warning 15559 says so). Then
both fits stop on logic: the MAX1000 at 8,970 combinational nodes against
8,064 ([item 84](../current-status.md#item-84)), the EP4CE6 at 7,138 against 6,272. Neither board
is a unit here, so a fit is all either can be held to.

7c: the EP4CGX150's designs define their PLL (`JopConfig.ep4cgx150Pll`): the
system clock, on SDR the SDRAM's copy at -3000 ps, and 25 MHz where a VGA
device needs it. Those are the outputs `DramPllGen`'s template gave every
design, less the ones a design does not use (its 50 MHz c0, and c3 without
VGA). A preset derived at another clock takes its PLL along
(`JopSystem.atClock`); copying `clkFreq` alone is refused. The six exercisers
on the board declare theirs: the SD, UART and flash ones a system-only
`pll_sys_80mhz` (`Pll.systemOnly`, which `Pll.forDesign` builds too), the
SDRAM exerciser the presets' shape at 100 MHz. `DramPllGen`, its template,
`DramPll` and `PllType.AlteraDramPll` are gone, and with them the SDC's fixed
c1/c2/c3 numbering: outputs are named by role through the builder. Dumped
before and after, the 19 Altera presets' projects and SDCs differ only by the
PLL file, the renamed outputs (same roles in the same groups) and a comment.
Quartus builds `ep4cgx150DbFull` with the identical PLL -- VCO 400 MHz, M 8,
N 1, the same counters, the system clock compensated, the SDRAM output at
-3125 ps -- and every timing slack equals the previous day's build to the
picosecond (+0.720 ns system setup at 100 C, +29.991 VGA). `ep4cgx150Smp 4 60`
takes x6/5, its SDRAM output at -2917 ps (the nearest step to -3000 at that
VCO), and meets timing (+0.775 ns). On `jop-ep4cgx150-1`, `ep4cgx150DbFull`
passes DoAll 68/68; the board is parked in its handshake.

7d: a GMII design defines its 125 MHz transmit-clock PLL
(`JopConfig.gmii125Pll`), a second PLL beside its system one: 125 MHz cannot
share an 80 MHz VCO from 50 (that needs 2000 MHz; Cyclone IV stops at 1300).
A system's PLLs are `JopSystem.plls`. A role comes from one output across
them, and `Pll.build` merges them by role. `ep4cgx150DbV5Eth` defines both;
`ae115fbDdr2Eth` only the 125 MHz one, since its DDR2 PHY makes the system
clock; MII designs none. `EthPll`, `Board.hasEthPll`, `Board.ethIpFiles` and
both boards' `pll_125.v` are gone, and the builder is held to the hand-written
files' recorded parameter set. Dumped before and after, every SDC is
byte-identical (the clock is still `ethPll|...clk[0]`). The GMII projects read
the generated file, and the three MII projects stop listing a `pll_125.v`
they never instantiated. Quartus implements both PLLs as before (x5/1 from
25 MHz, x5/2 from 50, 0 ps) and both builds meet timing (worst +0.132 and
+0.086 ns). `ep4cgx150DbV5Eth`'s slacks equal a control build at the previous
commit exactly; its +0.224 ns system setup, down from +0.736 on 2026-10-12,
predates this step. On `jop-ae115fb-1`: DoAll 68/68; NetTest linked at
1000M, took a DHCP lease, answered ping 10/10 and UDP and TCP echo, and passed
`net_echo_check.py`'s three checks. The board is parked in its handshake.

**Step 8a, Xilinx's clk_wiz (2026-11-02): the builder.** Artix-7 builds the
PLLs its designs define (`XilinxClkWiz`); no design uses it yet. `generate`
writes the IP's definition, a Tcl file that creates the clk_wiz, for the
Vivado flow to source in the build that uses it. Its configuration is the
hand-written scripts' (held by `XilinxClkWizTest`), with outputs named by role
(`clk_sys`, `clk_sdram`, `clk_eth`, `clk_mig_sys`, `clk_mig_ref`) and one reset
convention (`reset`, active high). The definition reads back the MMCM Vivado
chose and refuses any output further from its request than the design allows:
an output is exact unless it states a tolerance (`PllOutput.tolerancePpm`), and
its frequency may be fractional, for MIG's 97.787 MHz. Run through Vivado
2025.2, the item-164 split (80 MHz from 25 beside 125) is refused at 79.927 MHz,
912 ppm off. Every validated shape gets the hand-made IPs' MMCM settings: M 20
for SDR and DDR3 at 100 MHz, M 16 and -85.5 deg at 80, M 40 for the i9+ at 50.
One generated IP synthesised in a non-project session (`synth_ip`). The
Ddr3_366 MIG clocks cannot be exact from 50 MHz (97.826 and 200.893 MHz), so
those designs will state tolerances. A PLL builder may take a reset now; ECP5
and ALTPLL refuse one rather than drop it. Next (8b): the Wukong's designs
define their PLLs, the flows source the definitions (`JOP_PLL_TCL`), and the
create-ip scripts, per-frequency IP roots and `check_clk_ip.py` go.

**Step 8b (2026-11-02): the Wukong's and the i9+'s designs define their
PLLs, and clk_wiz builds them in the build that uses them.** Every preset on
the two boards defines its PLL: `JopConfig.xilinxSdrPll` (the system clock,
the SDRAM's copy 3.0 ns early, and the Ethernet clock where a design has one:
GMII's 125 MHz, RGMII's 50), `JopConfig.migPll` (MIG's input at what the
preset's MigProfile demands, the 200 MHz reference, GMII's 125 MHz), or the
BRAM design's system clock. No design keeps an output it does not use: the
hand-made SDR IP carried an unused 125 MHz output into every SDR design,
which caused item 164's split at 80 MHz and needed `-eth_mhz` to avoid. A
derived preset that drops Ethernet drops its output; one at another clock
moves its PLL (`atClock`). Each half of the dual defines its own, under names
unique across systems; `wukongDual`'s 50 MHz SDR half ran on the shared
100 MHz IP until now. The SDRAM exerciser defines its own. A preset whose PLL
feeds MIG another input than its profile demands is refused; `MigClockCheck`
read that from the clk_wiz script, and still checks the board's MIG IP. A
DDR3 design's PLL is reset from the board's reset, as its hand-wired wizard
was; nothing else resets one.

The flows: generating a design writes its clk_wiz definition into
`build/<config>/ip/`, and both Vivado build scripts create, generate and
synthesise it in the run (`JOP_PLL_TCL`); `DesignPlls` removes a definition
an earlier generation left. Gone: the Wukong's three clk_wiz scripts, `make
create-ip`, `sdram-create-ip` (and `-smp`, `-mhz`), `dual-create-ip`, the
per-frequency IP directories, the i9+'s `create-ip`, `check_clk_ip.py` and its
test, the MIG clock fragment (`ddr3_clocks.tcl`) with its guard,
`PllType.XilinxWukong` and `XilinxColorlightI9Plus`, and their blackboxes.
Vivado names a derived clock `<port>_<module>`, so the hand-written CDC
constraints now name `clk_sys_sdr_clk`, `clk_sdram_sdr_clk` and `clk_eth_*`,
and the generated XDC names the GMII clock from the design's PLL. These
resolve only once the IP's netlist is linked, as the old names did: Vivado
defers them at synthesis, where the IP is a black box. `XilinxDesignPllTest`
was written first and red on all 11 of its tests; a twelfth, for the dual, was
red on its own. Dumped before and after, the 22 Xilinx presets' XDCs are
identical except the two GMII clock-group lines.

Built with Vivado 2025.2, each definition reported every output exact, with
the hand-made IPs' MMCM settings (M 20 at 100 MHz, M 40 for the i9+ at 50):
- `wukongSdram`: WNS +0.027 ns, WHS +0.072 (2026-10-03: +0.026, +0.059).
- `wukongFull`: +0.022 (10-12: +0.049), its GMII clock `clk_eth_ddr3_clk`.
- `colorlightDbI9PlusSdram` +3.588 (10-10: +2.896); `colorlightDbI9PlusEth`
  +0.370 (10-11: +0.597).
- `wukongDdr3` misses by 0.024 ns (TNS -0.084) on the fetch stage's
  `ir_reg` -> `romAddrReg` in ui_clk. A control build at the previous commit,
  with the hand-made IP, gives the identical numbers, and the two netlists
  differ only in the PLL instance: the miss predates this step (10-02 was
  +0.006 on older RTL). Not run on hardware.
- `wukongDualIndependent`: every clock group meets; only the 5 ns
  `set_max_delay` placement guidance on the SDRAM outputs fails, -0.364 ns,
  as the design doc records it (-0.378). Its generation had failed since
  2026-08-26 (`JopTopVerilog` read `config.system`, which refuses two
  systems); fixed, test first (`bootModeOf`).

On hardware: `jop-i9plus-1` passes DoAll 68/68 (`colorlightDbI9PlusSdram`),
and `colorlightDbI9PlusEth`'s NetTest linked at 100M, took a DHCP lease,
answered ping 10/10 and UDP echo 10/10, and passed `net_echo_check.py`'s three
checks. `jop-wukong-1` passes DoAll 68/68 on `wukongSdram` and on `wukongFull`,
whose NetTest linked at 1000M with the same results; both halves of the dual
download and run HelloWorld. Both boards are parked in their handshakes.

**Step 8c (2026-11-02): the XC7A100T's and the Au's designs define their
PLLs -- every Artix-7 design does now.** The XC7A100T + DB_FPGA V5 presets
and the Au's take `JopConfig.migPll` from their board clocks (CLK50M,
CLK100M); `xc7a100tDbMii` drops the Ethernet output (MII's clocks come from
the PHY), and `xc7a100tDbFull` adds VGA's 25 MHz pixel clock -- which the
hand-made wizard never had, so that preset had never elaborated; it does now.
The Au's DDR3 exerciser defines its own, reset from the board as before. The
two boards' flows source the definitions (`JOP_PLL_TCL`); the Au's run in
project mode, through `vivado_create_project.tcl`. Gone:
`create_ddr3_clk_wiz.tcl` (XC7A100T), `create_clk_wiz.tcl` (Au), their
create-ip steps, `PllType.XilinxDdr3ClkWiz` and `jop.ddr3.ClkWizBlackBox`; no
Artix-7 board declares a PLL. The generated XDC now refuses a GMII design
whose PLLs make no Ethernet clock, where it fell back to a pattern that could
match nothing. The Au DDR3 test's `ips` target looked for the IP under
`../alchitry-au/vivado/ip/`, where nothing has written it since August, so it
regenerated both every time; it checks `build/ip/alchitry-au` now.

`XilinxDesignPllTest` grew to cover the four boards first and was red on 7
tests; its flow check found a build it did not know, the Au's flash
programmer, which runs on the board's 100 MHz clock with no PLL. Dumped
before and after, the 22 Xilinx presets' XDCs differ only in two GMII
clock-group lines (`xc7a100tDbEth`, `xc7a100tDbFull`).

Built with Vivado 2025.2, each definition reported both MIG clocks exact:
- `xc7a100tDbSerial`: WNS +0.002 ns, WHS +0.026; DoAll 68/68 on
  `jop-xc7a100t-1`, which is parked in its handshake.
- `Ddr3ExerciserTop` (Au, project mode): +0.793, WHS +0.067.
- `auSerial` (project mode): misses by 0.344 ns (TNS -4.807) on the fetch
  stage's `ir_reg` -> `romAddrReg`, the path `wukongDdr3` misses by 24 ps.
  A control build at the previous commit, with the Au's hand-made
  `clk_wiz_0`, misses too (-0.329, TNS -3.755) at 12,938 LUTs (62 %): the
  Au's DDR3 preset stopped meeting 100 MHz with the design's growth since its
  last met build (9,211 LUTs on 2026-08-22, WNS +0.477), not with this step.
  On 2026-11-03, with the Au attached (`jop-au-1`), `Ddr3ExerciserTop`
  rebuilt at step 9's commit (the same WNS and WHS, both MIG clocks exact)
  ran 142,820 loops of its three DDR3 tests in 90 s, every one PASS (the
  host dropped some 200 loops' worth of its 1 Mbaud console; nothing that
  arrived was a FAIL). `auSerial` cannot count as a hardware pass until it
  meets timing; the Au is parked on it, in its handshake.

**Step 9 (2026-11-02): Cyclone V, and no board declares a PLL.** The
CYC5000's hand-written `cyc5000_pll.vhd` called itself an altera_pll and was an
`altpll` instance, which Quartus implements on Cyclone V's fractional PLL in
integer mode: so Cyclone V takes the ALTPLL builder too, which names output n
`generic_pll<n+1>~PLL_OUTPUT_COUNTER|divclk` there instead of `pll1|clk[n]`.
The CYC5000's designs define their PLL (`JopConfig.cyc5000Pll`: 80 MHz from
CLK12M and the SDRAM's copy at -2500 ps, this board's validated lead), and the
builder reproduces every parameter of the hand-written file except its areset
(tied off, as everywhere) and `valid_lock_multiplier` (altpll's default, 1).
That was the last `PllType`: `PllType`, `PllIpFile`, `Board.pllType`,
`Pll.create`, `Cyc5000Pll` and the file are gone, `Board.scala` imports
nothing of JOP, and a design that defines no PLL is refused at elaboration
(only a DDR2 design, which runs on its PHY's clock, defines none). Tests first:
7 red, among them a recorded copy of the file's parameters and the Quartus
clock names. Dumped before and after, the 19 Altera presets' projects and SDCs
differ in one line, the CYC5000's PLL file. Quartus 25.1 builds the identical
PLL -- integer mode, VCO 1200.0048 MHz, M 200, N 2, C 15, both outputs
80.00032 MHz, the SDRAM's at 288 deg (-2.5 ns) -- under the predicted names,
and meets timing: Fmax 87.55 MHz, setup +0.956 ns, hold +0.289 at the slow
corner (2026-09-14: 85.42, +0.792, +0.377), hold +0.079 at the fast one. The
Fitter's PLL report matches 2026-09-14's line for line but for the instance
names. Rebuilt at this commit on 2026-11-03, with the same results,
`jop-cyc5000-1` passed DoAll 68/68 and the GC soak (599,123 rounds in 300 s,
the free-memory floor steady after the same 114,688-byte drop as on
2026-09-14), and is parked in its handshake.

**Step 10 (2026-11-03): the hardware layer is an sbt project of its own.**
`hardware/` (package `hw`) holds the FPGA devices and families, the boards
and their assemblies, and each family's PLL builder -- `Parts.scala`,
`Board.scala`, `ColorlightSodimm.scala`, `PllSpec.scala`, `PllVendor.scala`
and `MigProfile.scala`, moved from `jop.config` -- and depends on SpinalHDL
alone. The root project depends on it (`build.sbt`), so a hardware source
that names a JOP type does not compile: the compiler holds the direction.
Red first: compiled on their own, the six files failed on one JOP type,
`MemoryStyle`, six times, all of it `FpgaFamily.memoryStyle`. Three JOP
choices moved off the hardware, with the same answers: how JOP builds its
memories on a family (`MemoryStyle.of`: LPM on Altera, Generic elsewhere);
what JOP names its top entity on a board and whether an SDR build gets the
stack cache (`JopBoardSettings`, keyed by board name, for the seven boards
that set `Board.entityTag`, `entitySuffix` or `useStackCache`); and where the
MIG configuration is written (`jop.generate.MigPrjGenerator`, which was
`MigProfile.emit` and writes into the flows' `build/ip/`). The compiler could
not see the last two, since a string or a flag names no JOP type. As agreed
with the user, `BoardDesign` and the constraint generators stay on JOP's
side: `BoardDesign` names JOP's `DeviceInstance`, so they move only with a
device type that is not JOP's. `AlteraAltpllTest` moved with the layer
(12 tests; CI runs `hardware/testOnly hw.*` before the unit suites, under the
same no-tests-ran check); the other PLL and clock tests take their specs from
JOP's presets and stay.

**Found on the way, and guarded first:** every flow found the Scala sources it
regenerates from by searching `spinalhdl/src/main/scala` -- four copies of
one `find` in `quartus.mk`, `vivado.mk` and the two ECP5 boards, and the unit
descriptor's own in `unit.mk`. After the move a changed pin, clock or PLL
builder would have rebuilt nothing, and the build would have succeeded on
the previous run's RTL and constraints. `check-generated-deps.sh`'s new
section 3 holds every rule that elaborates from Scala to every main source of
every sbt project in the tree (the unit descriptor to the hardware layer's).
It was red on 27 rules in 15 boards with the files moved and the flows
unchanged, then green once `fpga/scala.mk` (one search over each top-level
`*/src/main/scala`) replaced the four copies and `unit.mk` took the hardware
layer in. Four more proofs are in its header; one of them found the check
passing a board whose Makefile stops on an error, because make prints what it
read before stopping, so the check now also fails a board that make cannot read.

**Nothing built changes.** Dumped before and after for all 45 presets and 8
designs: entity names, stack-cache decisions and spill regions, resolved and
MIF-overridden memory styles, and the generated QSF, XDC, LPF, SDC, Quartus
project and PLL files are identical, except that each generated PLL file's
header names its generator `hw.AlteraAltpll` or `hw.XilinxClkWiz`. The RTL of
12 presets is identical too. They cover every family and memory type, every
board with a JOP setting, and a two-system build. The only differences are the
build summaries' timestamps and the signal names SpinalHDL takes from source
line numbers (`when_JopTop_l632` is now `l633`, for one added import line).
CI's unit-test command as the workflow now runs it passes: the hardware
project's 12 tests, then 688 in the root project (1 ignored). So do
`jop.setup.*`, `jop.generate.*` and `make check-build`.

**Closed 2026-11-03.** The three layers are separate inside this
repository. The setup is `setup/`, read only through `jop_setup.py` and
tomlj. The hardware is `hardware/`, which compiles without JOP. JOP and its
support for that hardware are `spinalhdl/`. Not done, on purpose:
- Generic JOP and its support for the hardware still share one sbt project.
- `BoardDesign` and the constraint generators wait for a device type that is
  not JOP's.
- The A-E115FB's board entry names its vendor IP and pin file by paths under
  `fpga/`. That is data, which a separate repository would have to carry with
  the board.
- The lab-specific tests (`InstanceTest`'s descriptor table) stay in
  `spinalhdl/src/test`. They would move with the setup if it gets a
  repository of its own.

Guard: `.github/scripts/check-setup-layer.sh` (setup facts stay in
`setup/`), `.github/scripts/check-generated-deps.sh` section 3 (the flows
rebuild from both projects), and the compiler: `hardware/` has no dependency
on JOP.
