# Platform, roles and a generic board layer

**Status: [the plan](#the-plan) is the plan of record since 2026-12-23; the
rest is the reasoning behind it**, from the owner's and Claude's discussion of
JDK 8, Eclipse and the repository's structure (2026-12-22/23), with what was
measured to support it. Each step becomes a status item when it starts; step 1
is [item 213](../current-status.md#item-213). They extend Phases 8 and 9 of
[configuration-driven-design.md](configuration-driven-design.md) and the three
layers of [board-instances.md](board-instances.md).

## Why

- **The Java 6 toolchain is going.** javac stopped producing `-target 6` in JDK
  12 and `-target 7` in JDK 20; Eclipse 4.33 (2024) accepts `--source`,
  `--target` and `--release` only from 8 up. Until item 213's stage 4
  (2026-12-23), every app build here needed a separate JDK 8
  (`TARGET_JDK_HOME`) to compile at `-target 1.6`.
- **Starting should be easy.** The owner spent years getting JOP running; a new
  user should get from a clone to a running program quickly.
- **The board layer should serve more than JOP.** The goal is "like LiteX, but
  for SpinalHDL": boards, parts and configurations that other RTL can use. JOP
  is one processor that can sit on it; others should stay possible.

## Three roles

| Role | Does | Needs |
|---|---|---|
| **0: component author** | writes SpinalHDL components: accelerators (crypto, multi-data stream functions), peripherals | Scala, SpinalHDL, simulation, FPGA tools |
| **1: system integrator** | picks a board and components, configures a system, builds its platform | FPGA tools |
| **2: app developer** | writes software against a platform, simulates, debugs on simulation or a board | a JDK; no FPGA tools except to program a board |

The roles are generic, not JOP's. One person often holds all three. **The
repository must not require Eclipse at any level**, least of all level 0;
Eclipse is a front end on top.

The model is Intel's and Xilinx's: a component description (`_hw.tcl`, IP
Packager), a system tool (Platform Designer, IP Integrator) and an Eclipse-based
software tool that imports a hand-off (`.sopcinfo` into the Nios II tools, `.xsa`
into Vitis) and never opens the FPGA tools.

## The platform: what level 1 hands to level 2

A platform is a self-describing, exported `build/<config>/`. Most of it exists
today; it needs a manifest and has to stand alone.

| Part | Why level 2 needs it |
|---|---|
| The configuration record (preset, arguments, `summary.txt`) | what the system is: clock, cores, caches, devices, baud |
| Bitstream and programming files (`.sof`/`.rbf`/`.bit`) | to program a board |
| Microcode and jump table | JopSim runs the same configuration |
| Runtime and library built for this configuration | javac copies `static final` values from `Const.java` into the classes, so the library is per configuration |
| The linker version | the image format must match the microcode |
| Register maps | for drivers, headers and debugger register views |
| Debug capabilities | whether the debug controller is in the bitstream, and on which link |

- **Built from the repository, not downloaded.** No prebuilt bitstreams or jars
  are published (owner, 2026-12-22; open to more discussion).
- **Programming needs no vendor tool.** openFPGALoader loads all three families
  (Altera from a `.rbf`); on Altera it does not check CONF_DONE. Quartus
  Programmer and Vivado Lab Edition are the vendor programming-only installs.
- **Simulation at level 2 is JopSim by default.** It is pure Java and the CI
  differentials hold it to the RTL. RTL simulation needs sbt, Verilator and a
  C++ compiler, so it is optional at level 2.
- **The newcomer path** is JopSim with no hardware, then the Colorlight boards
  (yosys and nextpnr, a scriptable install), then the vendor boards, which stay
  fully supported.

## Layers

| Layer | Contents | Today |
|---|---|---|
| **Boards** | parts, boards, assemblies, clocks and PLLs, programmers, standard resource names | the `hardware` sbt project; the compiler keeps it free of JOP |
| **Components** | memory controllers (SDR, DDR2, DDR3, L2), the BMB interconnect, peripherals (UART, Ethernet, SD, VGA, SPI flash) | in `jop.*` packages; 3 of the 32 files in `jop/memory` and `jop/ddr3` name a JOP type, and those are JOP's own memory controller, its configuration and stack DMA |
| **Integration** | configuration as data, composition, the device registry, constraint generation, platform export | in `jop.config` and `jop.generate`, tied to JOP |
| **Flows and setup** | one flow per vendor toolchain; the lab's `setup/` data | generic apart from `fpga/app.mk` and `fpga/console.mk` |
| **On top** | JOP as one processor; Atari 800 as a design with no processor; other cores later | |

**Generalise from two real users, not ahead of them.** Keep JOP types out of
the generic layers' interfaces now, enforced by the compiler as `hardware`
already is. Move code into those layers when a second user needs it: Atari 800
for boards and flows, another processor for components and the platform.

## The component package (level 0 to level 1)

1. **The RTL and a description:** typed parameters with ranges (they become the
   fields of a configuration form), address size, interrupts, DMA, pins.
2. **The register map, defined once.** The RTL decode, the Java driver, a C
   header and a debugger view all come from it (the item 211 pattern).
3. **A Java driver and API**, which joins the platform's library.
4. **A JopSim model**, with a JopSim-vs-RTL differential test. Without one, an
   app using the component can only run in RTL simulation or on a board.
5. **Its own SpinalHDL tests and one system-level test.**

A component may live in its own repository as an sbt project depending on the
core; sbt can depend on a git repository as source, so nothing is published.
Since 2026-12-26 one is plugged in by a clone or a link in `components/`, and the
ordinary commands build it ([how](../../components/README.md)). `jop-sha256` is the
first.

**The open extension point is the I/O device**, with DMA where it needs one
(`IoDeviceDescriptor`, `HasBusIo`, `busDmaBmb`). Compute units stay inside the
core. Two things the core owes a DMA device, which a component cannot provide:

- **Arrays move.** The collector compacts the heap and Java reaches an array
  through its handle, so an address handed to a device can go stale mid-transfer.
  Needed: a region that never moves (`Memory.getImmortal` exists), a pin flag the
  collector respects, or a copy into a fixed buffer.
- **DMA bypasses the core's caches.** A device's writes reach memory without
  the array and object caches seeing them. Needed: driver-side invalidation, or
  DMA writes joining the snoop bus the cores already use.

**Opening the device registry and configuration as data are one design.**
`DeviceType` was a sealed trait of seven members (`config/DeviceInstance.scala`).
Since step 3.1 ([item 220](../current-status.md#item-220)) it is open:
- a type states its own ports, wiring and typed parameters;
- `DeviceRegistry` names the types by key.

A data file names devices from the registry, and the configuration form takes
its fields from each device's typed parameters. The registry was opened first
as plain Scala; the data format builds on it.

## Composition: SpinalHDL's Fiber

Surveyed 2026-12-22 from the `spinalhdl-core` 1.12.2 sources and VexiiRiscv's
`soc/micro/MicroSoc` (commit `00a1e557`).

- **What it is:** elaboration-time threads in phases (setup, build, patch,
  check). A `Handle` is a value another part of the design loads later, and
  reading one waits until it is loaded. Components can negotiate parameters
  before any hardware exists.
- **How MicroSoc uses it:** each peripheral is a plain `Component` wrapped in a
  small Fiber class that negotiates its TileLink parameters, takes an address
  (`node at 0x10003000 of bus32`), wires its interrupt and exports its pins to
  the top level with `.toIo()`. After elaboration, `Bsp` walks the fabric
  (`MemoryConnection.getMemoryTransfers`) and writes `soc.h` with every
  peripheral's address. Parameters are a Scala class filled from the command
  line (`scopt`).
- **What fits:** system-level composition, distributed address maps and
  interrupts, automatic pin export, and walking the result afterwards to export
  a platform.
- **What it does not cover:** pins, I/O standards, constraints, projects and
  flows. Its bus fabric is TileLink. BMB's composition (`BmbInterconnectGenerator`)
  is the older `Generator` API, marked "old API" in the source.
- **Proposed use:** at the system level, where devices plug in, not inside the
  JOP core. `JopCluster` already sizes its `BmbArbiter` by hand for cores, the
  debug port, DMA devices and stack DMA; it can stay one block.

## Register maps: SpinalHDL's RegIf

`spinal.lib.bus.regif` describes registers and fields once and generates C
headers, JSON, HTML, UVM RALF, SystemVerilog headers and SystemRDL. It has bus
interfaces for APB3/4, AHB-Lite, AXI-Lite, Wishbone and memory/BRAM buses; none
for BMB or JOP's I/O bus, and no Java or SVD output. Candidate: RegIf as the
single register definition, with a bus interface for JOP's I/O bus and Java
(HardwareObject) and SVD generators added, instead of growing `DeviceRegisters`.
A peripheral written this way attaches to any processor's bus.

**JOP's negative I/O addresses** (checked 2026-12-23). RegIf describes registers
relative to a device's base and never picks the base, so the allocator still
places devices; the JOP adapter turns its word sub-address into RegIf's byte
address. RegIf can answer a read in the same cycle (`readSync = false`, as its
Wishbone adapter does), which JOP's I/O read needs.

- **Why devices sit at -128..-1:** a constant there is Java's `bipush` (2 bytes,
  2 cycles). `sipush` (-32768..32767) is 3 bytes and 3 cycles; anything wider is
  an `ldc`, a constant-pool read from memory.
- **The microcode does not limit peripherals.** Of the devices it reaches only
  the boot device (the UART, or the config flash in flash boot); the other I/O
  names in `jvm.asm` are Sys registers (CPU id, boot signal, lock, exceptions,
  microsecond counter). `ldi` is a 5-bit index into a 32-entry table of full
  32-bit constants, so an address's value never matters to it. The table is
  full (32 of 32), which matters only to new microcode.
- **Only the core's own registers use the short form.** All of the runtime's
  `Native.rd`/`Native.wr` calls on `Const.IO_*` reach Sys, the boot UART, the
  card table and zero-fill. The device drivers (UART, Ethernet, SD, VGA) are
  hardware objects: the address sits in the handle, and a field access costs the
  same wherever the device is.
- **Room exists.** The top quarter of the word address space decodes as I/O,
  but `ioAddr` passes only the low 8 bits, so most of it is aliases.

Done 2026-12-26 ([item 220](../current-status.md#item-220), step 3.4): the core's
page, -256..-1, keeps its registers and the devices it had, and a device
described with RegIf sits at -32768..-257. `ioAddr` is 16 bits in a build with
such a device and 8 in every other. The drivers, hardware objects, lose nothing.

## Board binding: the piece nobody has

Neither Fiber nor `spinal.lib` places pins: `VivadoConstraintWriter` writes only
timing constraints. Ours does, but through JOP:

- `PinResolver`, `QsfGenerator`, `XdcGenerator`, `LpfGenerator`,
  `TimingConstraints`, `QuartusProject` and `BoardDesign` live in `jop.generate`
  and `jop.config`.
- They bind a design's ports to board signals through `DeviceType.verilogPins`,
  a JOP-only table.

The generic layer needs LiteX's `platform.request()` in SpinalHDL: a design
asks the board for a resource ("serial 0", "the SDRAM", "HDMI"); it gets
top-level ports whose pins, I/O standards, pulls and differential pairs are
recorded for the generators. That replaces `verilogPins`, and it can be the
`.toIo()` of a Fiber wrapper.

## Board data: reuse litex-boards

litex-boards (BSD-2-Clause, 261 board files) covers almost every board here.
Cross-checked by hand on 2026-12-22 against our `hardware` layer (litex-boards
commit `a32bc4da`), parsed without executing it. Since 2026-12-24 the check is
a test that CI runs, `hw.LitexBoardsTest` ([status item 216](../current-status.md#item-216)). Its fixture holds
LiteX's pins for our boards, extracted from that commit by
`hardware/scripts/litex_boards_pins.py`; rerun the script to move to a newer
commit. The test compares 817 pins and 9 clock frequencies on 11 boards:

| Board | Pins compared | Result |
|---|---|---|
| QMTECH EP4CGX150 core | both headers (108) and 48 on the board | agree, except the SDRAM clock |
| QMTECH XC7A100T core | both headers (108) and 4 on the board | agree |
| DB_FPGA V4, V5 | 85 and 70 header pins | agree, except LiteX's errors below; the LEDs and digit selects are numbered differently |
| Wukong | 57: the hand check's 53 and J11's first 4 | agree; ours is LiteX's revision 3, and we also describe its SDR SDRAM |
| Colorlight i5 | 81 on the module, 2 on the ext board | positions agree; SDRAM data lines numbered differently |
| Colorlight i9+ | 80 on the module, 106 SODIMM pins | agree |
| Alchitry Au V2, MAX1000 | 12 and 49 | agree |
| A-E115FB | 7 | agree; the clock on A11 differs |
| QMTECH XC7K325T development board | none by the test | LiteX has QMTECH's core board; the clock and the 47 DDR3 pins the two share agreed by hand, 2026-12-29 |

Each board's clocks are compared for frequency too. The two PHYs on a
Colorlight module share MDC, MDIO and reset, so those three balls count once
for each PHY: the hand check's 78 and 77 are the distinct balls. Every pin of
ours is compared or listed with the reason it is not, and so is every board.

- **LiteX is wrong in two places:** DB_FPGA VGA colour bits reversed (the
  schematic's resistor weights put R[4] on J3_IO57); the V5 PHY reset (J3_IO26
  is PHYRSTB, not INTB).
- **A board version differs:** LiteX gives the A-E115FB a 27 MHz clock on A11,
  as the vendor's schematic and 2018 documents do. The vendor's 2019 documents
  say 100 MHz, still calling the board V2; ours is printed `CLK100M_PIN_A11`
  and A11 measures 99,998,604 Hz.
- **The test found two more:** LiteX numbers the i5's 32 SDRAM data lines
  differently (the DQM pins are tied low, so the order cannot change what is
  read back; compared as a set); and it drives the EP4CGX150's SDRAM clock from
  J23, ours from E22. QMTECH's core-board reference drives E22 and names J23
  `sdram_clk_sample`; not checked against the schematic.
- **Each difference is stated exactly** in the test, with its reason: a change
  on either side fails it, including the difference going away.
- **Ours were wrong too:** the DB_FPGA docs' header pin numbers were two low
  (fixed 2026-12-22), and the V4 buttons and 7-segment digit selects were
  assigned to the wrong nets in the docs.
- **Conclusion:** positions are trustworthy; bit order, naming and polarity vary
  by board, and some boards are thin. Import as data through a converter, each
  imported board unverified until checked on hardware. Take LiteX's standard
  resource names and its per-board programmer entry.

## The second user: Atari 800

Compared 2026-12-22 (`~/workspaces/atari800-spinalhdl`, commit `7e66e0c`). Its
board knowledge is hand-written `.xdc`/`.lpf`/`.qsf` files, `pin-mapping.md`
notes and per-board scripts; it has no board model.

- **The data agrees:** all 62 of its Wukong pins sit on pins ours describes,
  with the same functions. Its `fpga-db-colorlight-i5` is our
  `ColorlightAtari800BaseV1`; reset, LEDs and stamp UART match, and the i5 and
  i9+ SODIMM-to-ball maps agree on all 164 entries.
- **What it would need:**
  1. Board binding and constraint generation without JOP (above).
  2. Devices we do not model: on the base board HDMI, audio, two joysticks, the
     console buttons, SRAM and RJ45 LEDs; HDMI on the stock i5 extension board.
  3. Per-signal differential I/O standards (TMDS_33 on Artix-7, LVCMOS33D on
     ECP5).
  4. Parts and boards: Cyclone 10 LP and the 10CL025, the LFE5U-45F, and its two
     RP2040-STAMP carriers.
  5. Rig facts kept out of board definitions: our Wukong declares JOP's two Pico
     UARTs on J11, where Atari runs an SPI link.

## The third user: a RISC-V core

Agreed 2026-12-23, for step 3 of [the plan](#the-plan), not before.
Each user checks only the parts it touches:

| Part of the generic layer | JOP | Atari 800 | RISC-V |
|---|---|---|---|
| Boards, pins, clocks, constraints | yes | yes | yes |
| Memory controllers (SDR, DDR2, DDR3) | yes | no | yes |
| Peripherals on a non-JOP bus (RegIf) | no | no | yes |
| Composition through Fiber | maybe | no | yes |
| Platform export for another language (a C header) | no | no | yes |
| Level 2 with another toolchain (C, gdb, Eclipse CDT) | no | no | yes |

Atari 800 has no processor bus, generic peripherals or software stack, so
before step 3 a RISC-V core would only repeat what Atari checks. Without one,
the peripheral and memory layers would be shaped by JOP alone.

- **Its own repository,** depending on the generic layer through sbt as a
  component would. It cannot reach `jop.*`, so it enforces the dependency rule
  and tries out the repository split.
- **VexiiRiscv's MicroSoc as the start:** already Fiber-based and already
  writing a C header. Its on-chip RAM is replaced by one of our memory
  controllers through SpinalHDL's TileLink-to-BMB bridge, its UART and LEDs by
  RegIf peripherals.
- **On the Colorlight i5:** open toolchain, the newcomer board, SDR SDRAM; LiteX
  already runs VexRiscv there, a known-good comparison.
- **Done when** a C program built only from the exported platform runs from
  SDRAM, with pins from the board binding, peripherals from RegIf, and no
  hand-written constraints or addresses.
- **Kept small:** one board, one demo, its own CI, and no support beyond being
  the third user.

## JDK 8

- **No RTL or microcode change.** Java 8 class files add one instruction,
  `invokedynamic`, which the linker translates away (each lambda becomes a
  generated class, as Android's D8 and RetroLambda do). Default methods are
  resolved in the linker. Only remote debugging touches microcode or RTL.
- **Java 6 code keeps running; the Java 6 toolchain goes.** javac 8 compiles
  Java 6 source, and a version-52 reader also reads version-50 files.
- **The first step is the class-file reader.** JOPizer used BCEL 5.2, which
  predates class-file versions 51 and 52. It moved to BCEL 6 with `-target 1.6`
  images unchanged, and the runtime and apps now compile at `-target 8` with
  the host's javac ([item 213](../current-status.md#item-213), 2026-12-23).
  Default and static interface methods work since 2026-12-26
  ([item 224](../current-status.md#item-224), `InterfaceMethodTest`).
  Item 179's inliner should be built on the new reader. Pass order: translate
  lambdas, build the class hierarchy (with default methods), devirtualise,
  inline.
- **"Runs the same" needs a named API profile** (what JOP's library provides,
  compiled against in Eclipse) and a **desktop-vs-JOP differential**: the same
  programs on a desktop JDK 8 and on JopSim, outputs compared.
- **Earlier plans to build on:** `jdk8-upgrade-plan.md` and
  `jdk-porting-plan.md` (March 2026).
- **Licensing, settled by [item 199](../current-status.md#item-199)
  (`THIRD-PARTY.md`):** the runtime holds 77 files with Oracle/Sun headers
  ("GPL v2 with Classpath exception") and about 90 mentioning GNU Classpath, in
  a GPL-3.0-or-later repository. GPLv2-only code is generally considered
  incompatible with GPLv3. A library kept under GPLv2 with the Classpath
  exception would also let applications link to it without becoming GPL.

## Eclipse

- **Repository:** `github.com/peteryates1/jop-eclipse` (last push 2026-02-24).
  Worth keeping: the nature, classpath container, launches, perspectives,
  microcode editor, debug model, protocol codec and transports (matching
  `jop.debug`, written the same week) and 222 tests.
- **Stale:** it restates the repository's facts (`boards.json`,
  `PeripheralRegistry`, the old source layout, JDK 1.6, gcc). **The plugin asks
  the repository and never keeps a copy**, through a small command-line or sbt
  interface returning JSON, as `BuildLayoutMain` already answers Make.
- **Reuse:** JDT compiles app code directly once the target is 8. Java-level
  debugging goes through a JDWP proxy to Eclipse's own Java debugger.
  jop-eclipse's debug model stays for microcode-level debugging. TM Terminal
  provides the serial console; Eclipse Embedded CDT would serve a RISC-V core.
- **Existing debug pieces:** `serial-remote-debug.md` (`jop debug`, a JDWP proxy that
  works with the simulator since 2026-12-27) and
  `spinalhdl/src/main/scala/jop/debug/` (halt, step, register/memory/stack
  reads, up to 8 hardware breakpoints per core; tested in simulation, no preset
  enables it). A hardware JPC breakpoint compares a method-cache-relative PC, so
  on its own it does not name a method.
- **SpinalHDL in Eclipse (level 0):** Scala IDE has been dead upstream since
  2018. One fork, `nbauma109/scala-ide`, had a one-person revival in early 2026
  (Scala 2.12/2.13 builds; status unknown). The better route is Metals (the Scala
  language server, active) through LSP4E (Eclipse's language-server and
  debug-adapter client, active). Metals reads `build.sbt` and can debug SpinalHDL
  simulations. Level 0 is not blocked on this: Metals already works in VS Code
  and IntelliJ.

## Build system

Today: 45 Makefiles (about 5,200 lines), two sbt projects, gcc's preprocessor
for the microcode, Python scripts and the vendor tools. sbt can own everything
on the Java side: microcode (with a Java preprocessor in place of gcc),
`Const.java`, runtime, library, apps, JOPizer, JopSim and the simulations.
Vendor flows can become sbt tasks that run the existing TCL; `spinal.lib.eda`
has thin `QuartusFlow`, `VivadoFlow` and `EfinixFlow` precedents. The Makefiles
carry hard-won fixes (items 102, 107, 113), so moving the flows is a port, not
a tidy-up. App developers need none of this: a platform plus the library and
linker jars is enough.

## The plan

Plan of record since 2026-12-23 (owner). One status item per step, opened when
the step starts, closed with its own guard; this section is the umbrella and
each item links back here. Steps are detailed in their item when they start.

**Rules for every step:**

- Main, not a branch: each change lands behind a check that would notice what
  it broke.
- Before anything moves, every capability it carries has a check that would
  notice its loss. Flash boot ([item 82](../current-status.md#item-82)) was
  lost to a refactor without one.
- Dependencies point one way: the generic layer never imports `jop.*`, so the
  repository can split later.
- After a runtime, microcode or linker change, all six JopSim/RTL differentials
  run.

### Step 1 -- the toolchain to Java 8 ([item 213](../current-status.md#item-213))

- **Goal:** no separate JDK 8 install; the linker on a reader that knows Java 8
  class files.
- **Done when:** JOPizer and PreLinker run on BCEL 6 with no deprecated calls;
  the runtime and apps compile at `-target 8` with the host's JDK; the
  differentials and a hardware run pass; `TARGET_JDK_HOME` and the CI's JDK 8
  are gone.
- **First:** an A/B check that every image is byte-identical between the old and
  new linker, while still at `-target 1.6`.
- **Unblocks:** [item 179](../current-status.md#item-179)'s inliner and step 5's
  lambdas.
- **Done 2026-12-23**, all five conditions met; item 213 is closed. The A/B
  check (`check-linker-ab.sh`) stays for later linker refactors.

### Step 2 -- boards as their own concern ([item 216](../current-status.md#item-216))

**Closed 2026-12-25.** The binding and the constraint renderers are
`hw.binding`; JOP's tops make their ports from requests, and the Atari 800's
Wukong top builds from the same layer
([item 216](../current-status.md#item-216)).

- **Goal:** board binding (`request()`) and the constraint generators out of
  `jop.*`; a board is data and adding one touches only board files.
- **Done when:** Atari 800 builds a board from the generic layer's data and
  generators, and JOP's own builds use the same binding in place of
  `DeviceType.verilogPins`.
- **Carries:** the litex-boards cross-check as a test (done 2026-12-24,
  `hw.LitexBoardsTest`); untestable boards stay out (PR #1); the V5
  `TXD1`/`RXD1` swap; the A-E115FB's SMA and SD pins.

### Step 3 -- devices and configuration as data ([item 220](../current-status.md#item-220))

**Closed 2026-12-26.** Presets, boards and assemblies are data files; a device described
with RegIf gets its Java, SVD and simulator model from its description; a component from
another repository is plugged in by a link; the RISC-V system runs on the i5; and the
tested cores are declared ([item 220](../current-status.md#item-220)).

- **Goal:** an open device registry, a system configuration as a data file,
  Fiber at the system level, RegIf register maps with a JOP I/O-bus adapter and
  Java and SVD output, and a wider I/O window for generic peripherals.
- **Done when:** an existing preset written as a data file gives the same
  design; a RegIf peripheral runs on JOP; the RISC-V core
  ([the third user](#the-third-user-a-risc-v-core)) runs in its own repository.
- **Absorbs:** the design side of [item 56](../current-status.md#item-56), and
  a declared set of tested combinations, since free composition makes the gaps
  of [items 18-20](../current-status.md#item-18) everyone's.

### Step 4 -- the platform and the newcomer path ([item 223](../current-status.md#item-223))

**Closed 2026-12-26.** An archive with a JDK alone builds and simulates, and loads and runs
the Colorlight i5; `docs/getting-started.md` starts from a clone
([item 223](../current-status.md#item-223)).

- **Goal:** `build/<config>/` exported as a self-describing platform, the hand-off
  from level 1 to level 2; JopSim, then the Colorlight i5, then vendor boards.
- **Done when:** an app is built and run on JopSim and on an i5 from a platform
  alone, with no FPGA tools; a newcomer's guide goes from clone to running
  program.

### Step 5 -- Java 8 language and library, Eclipse, debugging ([item 224](../current-status.md#item-224))

**Closed 2026-12-28.** Java 8 programs give a desktop's output in the simulator and on a
board, `jop debug` serves any Java debugger, and `jop eclipse` writes a project for stock
Eclipse ([item 224](../current-status.md#item-224)). The plugin is an item of its own
([231](../current-status.md#item-231)).

- **Goal:** lambdas and default methods in the linker; the library profile
  (collections and functional interfaces, streams later); Eclipse without a
  plugin, then jop-eclipse; Java debugging over a UART through the JDWP proxy.
- **Done when:** the profile's tests give the same output on a desktop JDK 8
  and on JopSim, and a debugging session runs in Eclipse against a board.

### Alongside

- **One build system:** each step moves the flows it touches into sbt; the
  vendor flows go last, as a port that keeps their fixes.
- **Splitting the repository:** library, generic layer, JOP, boards, Atari,
  once step 3 has made the dependencies point one way.

## Answered (owner, 2026-12-23)

- **Prebuilt platforms:** none for now; revisit once building from the
  repository is easy.
- **Library profile:** start with collections and functional interfaces; add
  streams later.
- **Debug link:** all three, depending on the setup; start with the UARTs (the
  console UART and a second debug UART).
- **Generic peripherals:** RegIf-style bus-independent registers, with JOP's I/O
  bus as one adapter. How that meets the negative I/O addresses is under
  [Register maps](#register-maps-spinalhdls-regif); the convention can change.
- **Splitting the repository:** yes, at some point: library (licence), generic
  framework, JOP, Atari. Each part should be reusable without the others where
  possible, so dependencies only point one way from now on: the generic layer
  never imports `jop.*`.
- **Eclipse order:** a setup that needs no plugin first, then the plugin for
  what remains. The repository provides a classpath for the platform's library,
  ready-made launch configurations for the build, JopSim, programming and the
  console, and Eclipse's own "Remote Java Application" launch through the JDWP
  proxy. jop-eclipse then adds what stock Eclipse cannot do: project wizard,
  platform picker, configuration form, microcode debugging.
- **A third user:** a RISC-V core at step 3, in its own repository; see
  [The third user](#the-third-user-a-risc-v-core).
- **The class-file reader:** upgrade BCEL to 6.x, not patch 5.2, and fix the
  tools' deprecated BCEL calls in the same change; on main, not a branch.
- **Boards nobody can test do not go in this repository** (PR #1, a Digilent
  Arty S7-25, 2026-12-07). Boards are a separate concern from most of the
  repository, which is what step 2 starts to make true.

## Open questions

None recorded; new ones go here.
