# Item 220 — ~~Platform plan step 3: devices and configuration as data~~ — CLOSED 2026-12-26: a design is data, a component plugs in, and the cores that are tested are declared

Moved out of `docs/current-status.md` on 2026-12-26 when it closed ([item 155](../current-status.md#item-155)): its entry in the index is [item 220](../current-status.md#item-220).

> **CLOSED 2026-12-26.** Its three "done when" are met:
> - **A preset as a data file gives the same design:** every preset, board and
>   assembly is one, with the RTL identical.
> - **A RegIf peripheral runs on JOP:** the GPIO, and since then two in one design
>   and a SHA-256 unit from its own repository.
> - **The RISC-V core runs in its own repository,** `riscv-spinalhdl`, on the i5.
>
> **Not done, each with its place:** a component that writes memory by itself
> ([item 221](../current-status.md#item-221)); SpinalHDL's upgrade
> ([item 222](../current-status.md#item-222)); a component that brings a board.
>
> **Guard:** `ConfigTomlTest`, `PresetFilesTest`, `BoardFilesTest`,
> `DeviceRegistryTest`, `RegIfGeneratorsTest`, `IoWindowTest`, `TwoDevicesTest`,
> `ComponentsTest`, `TestedCoresTest`, `check-generated-deps.sh`, CI's GPIO and
> component differentials and its `tested-cores` job; `make check-users` for the
> other repositories.

## The item, as it stood when it closed

**Opened 2026-12-25** (owner: the plan's next step, after item 216).

- **Goal:** an open device registry, a system configuration as a data file,
  Fiber at the system level, RegIf register maps with a JOP I/O-bus adapter and
  Java and SVD output, and a wider I/O window for generic peripherals.
- **Done when:** an existing preset written as a data file gives the same
  design; a RegIf peripheral runs on JOP; the RISC-V core (the plan's third
  user) runs in its own repository.
- **Absorbs:** the design side of [item 56](../current-status.md#item-56), and a declared set of
  tested combinations, since free composition makes the gaps of
  [items 18-20](../current-status.md#item-18) everyone's.
- **Rule** (as item 216's): before anything moves, every capability it
  carries has a check that would notice its loss. The generic layer never
  imports `jop.*`.

**Where it stands.** The design is in the journal. The owner chose
(2026-12-25): TOML; the designed order (registry, data, RegIf, window,
Fiber, RISC-V); data files only, once every preset is converted; and the
RISC-V repository at its turn.
- **Step 3.1 done (2026-12-25): the registry is open.** A device type
  states its ports, wiring and typed parameters, and `DeviceRegistry` names
  types by key. A device's parameters are checked when it is made: an
  unknown, retired, mistyped or out-of-range one is refused by name.
- **Held identical on every top:** RTL, ports, constraints and the
  generated Java constants.
- **The case it opens:** a device type from a package of its own
  (`thirdparty.gpio`) builds in a JopTop, bound to the board.
- **Step 3.2 done (2026-12-25): every preset is a data file,**
  `presets/<assembly>/<name>.toml`, names flat, and the Scala presets are gone.
  Its arguments are named switches (`cores=`, `mhz=`, `mig=`, `mshrs=`, `mem=`,
  `cmpsync`); the positional form is refused with its translation. `ConfigToml`
  reads and writes a configuration. RTL and generated sources are identical on
  every top, and with it the first "done when" is met.
- **Step 3.3 done (2026-12-26): RegIf on JOP's I/O bus.** `JopIoBusInterface`
  answers a read in the strobe's cycle. The GPIO (`ep4cgx150Gpio`, on the
  DB_FPGA V4's seven-segment display) is the first device described with RegIf:
  its Java driver, constants, interrupt number and SVD are generated. `GpioTest`
  prints the same in JopSim, on the RTL and on the EP4CGX150. That is the second
  "done when".
- **Step 3.4 done (2026-12-26): the wider I/O window.** A device described with
  RegIf sits at -32768..-257, and the page -256..-1 stays the core's. A build
  with such a device decodes 16 address bits in every core; every other build
  decodes 8, with its RTL unchanged. `IoWindowTest` sweeps the window.
- **Steps 3.5 and 3.6 done (2026-12-26): the RISC-V system,** and with it the
  third "done when". `riscv-spinalhdl`, a repository beside this one, runs C
  programs from the Colorlight i5's SDRAM on VexiiRiscv, built from the
  hardware layer alone: its pins, memory, UART and GPIO, C headers and SVD.
  13 checks, the same in simulation and on the board.
  - **The hardware layer gained** the SDRAM controllers (`hw.memory`),
    peripherals on any bus with a new UART (`hw.periph`), Fiber wrappers, and
    pins asked for from inside a system (`BoardPins`).
  - **Byte writes and bursts work on the SDRAM controllers,** on the i5 too,
    whose memory has no byte masks. JOP asks for neither.
- **Step 3.7 done (2026-12-26): every board and assembly is a data file,**
  `boards/<name>.toml` and `boards/assemblies/<name>.toml`, and the Scala
  definitions are gone. JOP, the Atari 800 and the RISC-V system read the same
  ones. Every top's RTL and generated sources are identical, and no code tests a
  board's name.
- **Step 3.8 done (2026-12-26): a component from its own repository.** Linked
  into `components/`, it is built, simulated and run by the ordinary commands.
  [`jop-sha256`](https://github.com/peteryates1/jop-sha256) is the first: 20 times as fast as software on the
  EP4CGX150. A design may also hold several devices of a RegIf type
  (`ep4cgx150TwoGpio`), and JopSim's device models are the design's own.
- **Step 3.9 done (2026-12-26): the tested cores are declared.** `tested.toml`
  names the 18 the presets have; CI runs DoAll on each every night, and a build
  says whether its core is one.

---

## The design, for the owner's review (2026-12-25)

**The goal** is the plan's step 3
([platform plan](../architecture/platform-roles-and-generic-layer.md#the-plan)):
- an open device registry;
- a system configuration as a data file;
- Fiber at the system level;
- RegIf register maps, with a JOP I/O-bus adapter and Java and SVD output;
- a wider I/O window for generic peripherals.

It is done when three things hold: an existing preset written as a data file
gives the same design; a RegIf peripheral runs on JOP; and the RISC-V core,
the third user, runs in its own repository.

**What exists:**
- **Devices.** `DeviceType` is a sealed trait: UART, Ethernet, SD (SPI,
  native), VGA (text, DMA), config flash, and `Custom`
  (`config/DeviceInstance.scala`).
  - It is matched in 39 places across 26 main files.
  - `jop.io.DeviceTypes` maps keys to top wirings, and
    `IoDeviceDescriptor` with `HasBusIo` is the device interface.
  - Since item 216 a device's ports are requests (`JopPorts.of`).
- **Configuration.** 57 presets are Scala definitions in `JopConfig.scala`
  (2,569 lines), resolved by name in `JopTopVerilog.resolveBase`. Build
  arguments override fields (`uart=`, core counts). TOML is already read,
  through tomlj, for the lab's `setup/*.toml`.
- **Register maps.** `jop.io.DeviceRegisters` (item 211) defines each map
  once and generates `Const.java`. There is no RegIf and no SVD.
- **The I/O window.** `ioAddr` is 8 bits, -128..-1, which the allocator
  (`AllocatedDevice`) fills. Short constants (`bipush`) reach the core's own
  registers; device drivers are hardware objects, whose address sits in the
  handle.
- **Composition.** JopTop wires each device through its `DeviceTopWiring`.
  `JopCluster` sizes its BMB arbiter by hand. Nothing uses Fiber.

**The path.** Each step guards what it moves: the port snapshots, the
normalised RTL and the constraint snapshots stay identical where the
hardware must not change, and `Const.java` with them. Where the hardware
does change, DoAll runs on the boards.
1. **Open the registry,** in plain Scala.
   - `DeviceType` is unsealed, and a component registers its type: key;
     typed parameters with ranges; address size, interrupts and DMA; its
     requests; its driver.
   - The 39 matches become methods on the type or registry lookups.
   - No preset changes.
2. **A preset as a data file.** One preset written as data must resolve to
   a configuration equal to its Scala definition, with identical RTL; then
   the presets move family by family. The data names devices from the
   registry, so a configuration form can take its fields from each device's
   parameters. Item 56's derived configuration (WBNI) lands here as data.
3. **RegIf on JOP's I/O bus.**
   - A `BusIf` for JOP's I/O bus: a same-cycle read, and the word
     sub-address as RegIf's byte address.
   - Java (HardwareObject) and SVD generators from RegIf.
   - A first RegIf peripheral (a GPIO or a timer), with a JopSim model, a
     JopSim-vs-RTL differential, and a run on a board.
4. **The wider I/O window.** `ioAddr` widens so that generic peripherals sit
   in the `sipush` range; -128..-1 stays the core's. The existing devices'
   addresses and `Const.java` stay as they are. DoAll runs on the boards.
5. **Fiber at the system level,** where devices plug in: address,
   interrupt, and pins through requests. JOP's cluster stays one block.
6. **The third user:** VexiiRiscv's MicroSoc, in its own repository, on the
   Colorlight i5. It uses:
   - the board binding (item 216);
   - our SDR controller, through TileLink-to-BMB;
   - RegIf UART and LEDs;
   - a C header exported from the result.

   It is done when a C program built only from the exported platform runs
   from SDRAM.
7. **Boards and assemblies as data files** (added 2026-12-26, owner: after
   the RISC-V system). The 15 boards and 14 assemblies of `hw/Board.scala`
   become files, as the presets did, and JOP, the Atari 800 and the RISC-V
   system read the same ones. What computes stays Scala: PLL builders and the
   rules of an FPGA part. The guard is the same: identical pins,
   constraints and RTL. `JopTopVerilog`'s two tests of a board's name go.
8. **A component from another repository, end to end** (added 2026-12-26,
   owner). Three things stand in its way today:
   - the build commands read a preset file with the built-in device types
     alone, so a file cannot name an outside one;
   - JopSim cannot be given the component's model;
   - a design can hold one device of each type.

   Done when a component builds, simulates and runs from its own repository,
   and a design holds two GPIOs.
9. **Tested combinations, declared** (items 18-20): free composition makes
   their gaps everyone's, so the set a build may choose from is stated and
   each member is checked.

**The owner's choices (2026-12-25), all four as recommended:**
- **TOML** for the data files.
- **The order as designed:** the registry, then the data, RegIf, the
  window, Fiber, and the RISC-V core.
- **Data files only:** once every preset is converted, the Scala
  definitions go. Until then a test holds each converted file to its former
  definition.
- **The RISC-V repository at its turn:** a new repository beside this one,
  created when that step starts.

**The questions, as they were put:**
- **The data format:** TOML, which the lab's setup already reads through
  tomlj, or another (HOCON, JSON, YAML).
- **The order:**
  - as above, which builds the registry and the data before the bus work;
  - or RegIf and the window first, which brings the third user sooner.
- **The Scala presets:** do they go once every preset is data, or stay as an
  API beside the files?
- **The RISC-V repository:** where it lives, and when it starts.

---

## Step 3.1: opening the registry -- the plan (2026-12-25)

**What the survey found.** `DeviceType` is matched in 39 places. Only these
dispatch over the types, so that a new type means editing them:
- `JopPorts.of`, six cases: a device's port requests.
- `DeviceTopWirings`, a table by key plus a VGA special case: a device's
  top-level wiring.
- `DeviceType.all` and `byKey`, which nothing uses.

The other 31 ask about one built-in type by identity: the console UART, the
Ethernet's mode, the VGA's pixel clock, the config flash as boot device. An
open registry leaves those valid, so they stay. The design said all 39 would
become methods; this corrects it.

**Parameters are untyped.** A device's parameters are a `Map[String, Any]`,
read at about 30 sites, each with its own default. Nothing refuses an unknown
name, so a misspelt one is silently ignored. Two defaults disagree:
- with `gmii` and no `phyDataWidth`, the ports are 8 wide (`JopPorts`) and
  the MAC 4 (`Ethernet.macWidth`);
- every preset sets the width, so no build has hit it;
- in every preset the width is the mode's: 8 with GMII, 4 with MII.

**The change:**
1. **`DeviceType` is no longer sealed.** Each type says:
   - its port requests (`ports`), in place of `JopPorts.of`'s match; the
     built-in types use `JopPorts`' naming functions;
   - its top-level wiring (`topWiring`), in place of `DeviceTopWirings`;
   - its parameters (`params`), each typed, with a range and a default, plus
     the rules between them. A `DeviceInstance` with an unknown, mistyped or
     out-of-range parameter is refused when it is made, by name. A retired
     name (`rxClkNotClockCapable`, `txClkNotClockCapable`) is refused with
     its reason.

   The read sites take each value, and its default, from the type.
2. **`DeviceRegistry`** holds the built-in types and any a design adds. A key
   taken twice is refused. Step 3.2's data files name their devices through
   it.
3. **`DeviceType.Custom` goes.** Nothing uses it, and a subclass now does what
   it did, with ports and wiring too.
4. **"Its driver" waits for RegIf** (step 3.3), which generates the Java
   driver. Until then nothing would read it.

**Guards:**
- **Held identical:**
  - the port snapshots (63 tops);
  - the constraint snapshots;
  - every top's normalised RTL (A/B);
  - every preset's `Const.java`, linker properties and hw-verify
    descriptor, and the standalone designs' descriptors (A/B, a new scratch
    capture: nothing checked them across presets).
- **New, each red first:**
  - **A type from outside `jop.config`.** A test package stands in for
    another repository: a device type with pins and a wiring elaborates in a
    JopTop. Its ports are made and bound to a board device, and it gets an
    I/O address and its register constants.
  - **Each parameter refusal.**
  - **The GMII width:** ports and MAC agree with no width given.

## Step 3.1: done (2026-12-25)

**What changed:**
- **`DeviceType` is open.** A type states its own:
  - port requests (`ports`);
  - top-level wiring (`topWiring`);
  - parameters (`parameters`, `DeviceParam`), each a flag or a number with
    its values (`Between`, `OneOf`, `PowerOfTwo`) and a default;
  - retired names, each with its reason;
  - rules between its parameters.

  `JopPorts.of`, `DeviceTopWirings` and `DeviceType.Custom` are gone.
- **`DeviceRegistry`** holds the built-in types (`DeviceRegistry.builtin`),
  plus any a design adds (`builtin + MyType`). A key taken twice is refused.
- **A `DeviceInstance` checks its parameters when it is made.** Refused, by
  name:
  - an unknown name;
  - a retired one, with its reason (`rxClkNotClockCapable`,
    `txClkNotClockCapable`; `JopConstraints` no longer needs its own
    refusal);
  - a value of the wrong type or out of range;
  - an Ethernet with two interfaces, or with a parameter its mode would
    ignore (`gigabit` without RGMII, `rxDelayTaps` without RGMII at 1000,
    `noErPins` or `phyDataWidth` with RGMII);
  - a width other than its mode's;
  - `udpEcho` on a 4-bit MAC, or with `rxCapture`. The MAC refused those
    only when it was built.
- **Every read site takes its value and default from the type.** No
  `params.get`/`getOrElse` is left in main code. A GMII PHY with no width
  now gets 8 lines for its ports and its MAC alike.

**Held identical** (base 611e8900):
- the normalised RTL of all 63 tops;
- every preset's `Const.java`, linker properties and hw-verify descriptor,
  and the 7 standalone designs' descriptors. A scratch capture with no setup
  data; a control run was identical;
- the port snapshots and the constraint snapshots (130 tests).

**New tests:**
- **`DeviceParamTest` (10).** It was written against the old API and ran red
  there: 9 of 10 failed, and the tenth (every preset's parameters accepted)
  holds both ways. The GMII width failed as "4 did not equal 8".
- **`DeviceRegistryTest` (5).**
- **`thirdparty.gpio.OutsideDeviceTypeTest` (5),** with `GpioOut`: a device
  in a package of its own, on the Wukong's J11 beside `wukongSdram`'s
  console. It is bound to J11's balls, made and driven at the top, and given
  `IO_GPIO` and `IO_GPIO_DATA`.

Both suites failed to compile on the old code ("illegal inheritance from
sealed trait DeviceType"). PROVED RED, each by a perturbation that failed
only its own test, then reverted:
- JopTop wiring only the built-in types: "key not found: gpio_out";
- PinResolver binding only them: `Map()`;
- the registry allowing a key twice.

**CI's jobs, run locally:** build-microcode, simulation-tests,
check-build-guards, and the three card-table groups. All passed, including
the six JopSim/RTL differentials: GenBarrier, TimerInt at two clocks,
StackLimit, ExcInt and ArrayCast.

**A gap the outside type found.** CI's unit job runs a fixed list of
packages, and `check-test-packages.sh`, the guard that every test package
is in that list, scanned only `jop/`. So `thirdparty.gpio`'s suite would
have run in no job, with nothing to say so: the first local run counted 15
new tests of 20. The guard now checks every test root.
- It was red on the old `ci.yml`: "test package thirdparty is in no CI
  testOnly filter".
- It turned green once the unit job named `thirdparty.*`.
- It was red again with that name removed.

The unit job then ran all 20 new tests: 1,356 in all, against 1,336 before.

---

## Step 3.2: a preset as a TOML file -- the design (2026-12-25, for the owner's review)

**What a preset is today.** There are 56 names in
`JopTopVerilog.resolveBase`. Each is a Scala value or function in `JopConfig`
(2,569 lines) and holds:
- an assembly, named from `SystemAssembly.all`;
- one system, or two with an interconnect and monitors (the two `wukongDual`
  presets);
- per system: memory, boot mode, clock, core count, PLLs (written by helpers
  such as `xilinxSdrPll`), devices, and the core configuration
  (`JopCoreConfig` and `JopMemoryConfig`, about 50 fields between them).

Many presets are another changed by `copy`. Seventeen take positional
arguments: a core count, MHz, a MIG profile, an MSHR count, a memory size,
or `cmpsync`. The Makefiles pass them (`CFG="ep4cgx150Smp $(CORES)
$(MHZ)"`), and the build tree is named by them (`build/wukongSmp-4/`).
Switches then apply to any preset: `perf`, `uart=`, `mcache=`, `l2sets=`,
`bc=`, `methodmax=`, `baud=`, `stack=`.

**The proposal:**
1. **One file per preset,** `<name>.toml`. It names the assembly, and has a
   table per system with its core configuration, its PLLs and its devices.
   Each device gives its type's key, its board part and its parameters
   (typed by step 3.1).
2. **Read by the classes' own shape.** A generic reader maps a TOML table
   onto a configuration case class through its constructor:
   - each field by name; an absent one takes the class's default;
   - an unknown key, or a value of the wrong type, is refused by name;
   - named values (boot mode, memory style, MIG profile, assembly, jump
     table) by name, clocks in MHz, devices through the registry.

   A field added to a class needs no reader change.
3. **Written by the code, not transcribed.** A writer emits a configuration
   as TOML, giving only the fields that differ from the defaults.
   - Each file is generated once from its Scala definition.
   - A test holds the file equal to that definition (`load(file) ==
     definition`) until the definition goes. Equal configurations make the
     same design by construction.
   - Step 3.1's A/B capture confirms it on the RTL, the constraints and
     `Const.java`.
4. **One preset first,** `wukongSdram`: that is the "done when". Then the
   rest, family by family; a family's Scala definitions go once its files
   pass. Last, `resolveBase` becomes a file lookup and `JopConfig`'s presets
   are gone.

**Open for the owner:**
- **Flat or inheriting files.**
  - Flat: each file is the whole preset. A newcomer reads one file, and a
    change shared by several presets is made in each.
  - Inheriting: `extends = "<preset>"` plus what differs, as `copy` does
    today. The files are smaller, but a preset is read across a chain.
- **Positional arguments.**
  - A file declares its arguments, with defaults, as names with a generic
    meaning (`cores` for the core count, `mhz` for the clock and its PLLs,
    `mig`, ...), and the positional form maps onto them. The Makefiles, CI
    and the build tree are unchanged.
  - Or every preset takes named switches (`cores=4`), and the Makefiles
    change.
- **Where the files live:** `presets/` at the root, beside `setup/`; or
  `spinalhdl/src/main/resources/presets/`, on the classpath.

**The owner's choices (2026-12-25):**
- **Flat files.** Each file is the whole preset.
- **Named switches only** (not the recommendation). Every preset takes its
  arguments as named switches (`cores=4`, `mhz=80`, ...). The positional
  form goes, and the Makefiles, CI, scripts and docs that pass it change
  with it. A configuration's directory follows: it is the preset and its
  sanitised arguments (`BuildLayout.configName`), so `wukongSmp 4`'s
  `build/wukongSmp-4` becomes `build/wukongSmp-cores4`.
- **`presets/` at the root,** beside `setup/`.

### Step 3.2.1: named switches -- the plan (2026-12-25)

What the 17 presets do with their arguments (`JopConfig`):
- **cores:** sets `cpuCnt` on every system: both of `wukongDual*`'s. Ten
  presets also name the system after it (`smp$n`, `ddr3smp${n}mshr$k`, ...),
  and constraint headers print that name (`System: smp2`). `cyc5000Smp`
  builds `perCoreConfigs` from it: one full core, then `n-1` without caches.
- **mhz:** `JopSystem.atClock`, the clock with its PLLs. A DDR3 system's
  clock is its MIG profile's instead.
- **mig:** the config's `migProfile`, and each DDR3 system's clock and PLL
  (`migPll`).
- **mshrs:** `l2MshrCount`. **mem:** `mainMemSize`. **cmpsync:**
  `useCmpSync`.

The plan:
1. **System names stop carrying argument values.** `smp$n` becomes `smp`
   (and likewise for the others), so a switch need not rename. The only
   output change is the constraint headers' `System:` line (A/B on the
   rest).
2. **Switches on any preset:**
   - `cores=` sets every system's core count. Where a preset gives its
     cores their own configurations (`cyc5000Smp`), core 0 keeps its own and
     the others take core 1's; if cores 1 and up differ among themselves,
     `cores=` is refused;
   - `mhz=` retunes every system that makes its own clock, and is refused
     for a MIG-clocked one;
   - `mig=`, `mshrs=`, `mem=` and `cmpsync`, each on every system it can
     apply to.
3. **Guard:** for every parameterized preset over a grid of values, the
   positional form and the switches give equal configurations.
4. **The callers move:** about 108 places in 47 files (tests, Makefiles,
   CI, scripts, docs). Then the positional form is refused, naming the
   switch.

### Step 3.2.1, part 1: system names carry no arguments (2026-12-25)

- **The change.** Twelve system names no longer carry their preset's
  arguments: `smp$n` is `smp`, `ddr3smp${n}mshr$k` is `ddr3smp-mshr`, and
  so on.
- **Red first.** `PresetSwitchesTest`'s first test resolves each
  core-counted preset at two argument lists and compares the names. It
  failed on the old presets: `List("smp2") did not equal List("smp4")`.
  `JopConfigTest`'s `smp4` became `smp`.
- **Held identical:**
  - the normalised RTL of all 63 tops;
  - every preset's `Const.java`, linker properties and hw-verify
    descriptor;
  - the port snapshots.
- **What did change.** The constraint snapshots changed in 13 lines, one
  per affected file, each a header naming the system (`# System: smp2`
  became `# System: smp`). The snapshots were regenerated and reviewed.

### Step 3.2.1, part 2: the switches (2026-12-25)

`PresetSwitches`, on any preset, applied after the preset's base and before
the older switches:
- `cores=` sets every system's core count. Where a preset gives its cores
  their own configurations, core 0 keeps its own and the rest take core
  1's; it is refused if cores 1 and up differ.
- `mhz=` uses `atClock` on every system whose own PLL makes its clock. It
  is refused when no system does: DDR3 runs on its MIG profile's clock, and
  the A-E115FB's DDR2 PHY makes its own.
- `mig=` sets the MIG profile, and each DDR3 system's clock and PLL input.
  It is refused on a design with no MIG.
- `mshrs=`, `mem=` and `cmpsync` set their fields on every core
  configuration.

`PresetSwitches.positional` records what each of the 17 presets' positions
meant.

**The guard (`PresetSwitchesTest`):**
- It covers 75 points over the 17 presets, from every MIG profile to
  `cmpsync`. At each, the positional form and the switches give the same
  configuration as built.
- "As built" means systems resolved. The positional functions derived from
  `base.system`, which is resolved, so they carried sync RAM and the memory
  style already filled in; a switch changes the raw system. That was the
  first failure (`wukongSdram 80` against `mhz=80`), and it is not a
  difference in the design. Resolution is idempotent, so the guard compares
  resolved forms.
- It failed to compile before the switches existed.
- PROVED RED by three perturbations, each reverted:
  - `cores=` dropping the per-core pattern: "cyc5000Smp 2 differs from
    cyc5000Smp cores=2";
  - `mig=` leaving the PLL alone, which the config's own check refused ("its
    PLL ddr3_clk feeds MIG 100.0 MHz, but MIG profile Ddr3_366 demands
    97.787 MHz");
  - `mhz=` retuning MIG-clocked systems too: "wukongDualSmp 1 80 differs".
- Refusals are tested too: `mhz=` on DDR3 or DDR2, `mig=` without a MIG, an
  unknown profile (which `wukongDualIndependent`'s positional form silently
  took as Ddr3_400), and `cores=0`, `cores=two` or `cores=` given twice.

The `jop.config` suites passed: 657 tests. The positional form still works
until its callers move.

### Step 3.2.1, part 3: the callers move, and the positional form is refused (2026-12-25)

- **Each of the 17 presets is one configuration.** `resolveBase` calls each
  function at the resolver's old defaults, and switches vary it.
- **`resolvePreset` refuses anything after a preset's name that is not a
  switch.** The old positional form is translated into the switches it
  became: `ep4cgx150Smp 8 50: a preset's arguments are named switches now
  -- ep4cgx150Smp cores=8 mhz=50`. Anything else is "unknown argument",
  with the switches listed. Red first: `PresetSwitchesTest`'s refusal test
  failed while positions were still read.
- **The guard outlives the positional form.** It now compares the switches
  with the Scala functions at every grid point; `byFunction` mirrors the old
  resolver. Before the positional form went, a test held that mirror equal
  to the resolver, as plain `==`, at all 75 points and at the defaults.
- **The callers moved:**
  - the Makefiles: the EP4CGX150, Wukong DDR3 and SDR SMP, A-E115FB and
    CYC5000 flows. An empty `MHZ` or `SDR_SMP_MHZ` passes no `mhz=`;
  - the cold-check's CYC5000 SMP flow and its directory, now
    `build/cyc5000Smp-cores2`;
  - the usage text of `run_bench`, `hw_verify.py`, `build_layout_dir`,
    `quartus.mk` and `vivado.mk`, and the examples in BuildLayout's and
    JopTopVerilog's comments;
  - README, the Wukong and XC7A100T board docs, `measurement-presets.md`,
    `sample-applications.md`, `build-structure.md`, the utilization sweep,
    and the i9+ bring-up note.

  Records of past runs (journals, closed items, dated measurements, three
  comments recording old bugs) keep the form they were run with, and the
  refusal translates them.
- **The flows' configurations were checked.** Each changed Makefile's
  expansion was printed with `--eval` (`[ep4cgx150Smp cores=12 mhz=36]`,
  `[wukongSdrSmp cores=2 mhz=75]`, and with `SDR_SMP_MHZ=` empty
  `[wukongSdrSmp cores=2]`). Twelve such configurations were resolved,
  each to the intended core count, clock and directory.
- **Held identical:** the normalised RTL of all 63 tops, the generated
  sources of 63 designs, and the 130 snapshot tests.
- **`make cold-check` was clean:** 13 flows from clones of the working
  tree, in 3m48s, the CYC5000 SMP flow and its new directory among them.
  CI's unit job passed with 42 + 1,362 tests, and the build guards passed.

**Left open:** the order of switches names the directory, as it already did
for `mcache=` or `bc=`. So `cores=4 mhz=60` and `mhz=60 cores=4` build in
two directories. A canonical order in `BuildLayout.configName` would merge
them.

### Step 3.2.1, follow-up: switches named in one order (2026-12-25)

The owner chose a canonical order for directory names.
`BuildLayout.configName` now sorts the switches by `PresetSwitches.order`:
- first the preset's own (`cores`, `mhz`, `mig`, `mshrs`, `mem`, `cmpsync`);
- then the build's (`perf`, `uart`, `mcache`, `l2sets`, `bc`, `methodmax`,
  `baud`, `stack`);
- the sort is stable, and anything that is no switch keeps its place after
  them.

So `wukongSmp mhz=90 cores=4` builds in `build/wukongSmp-cores4-mhz90`,
the directory of `cores=4 mhz=90`.

- The resolver now takes its list of build switches from the same place
  (`PresetSwitches.isBuildSwitch`).
- Red first: "wukongSmp-[mhz90-cores4]" did not equal
  "wukongSmp-[cores4-mhz90]".
- No caller changed name: every Makefile, script and CI step already
  passes switches in this order.
- CI's unit job passed with 42 + 1,364 tests, and the build guards passed.

### Step 3.2.2: the TOML reader and writer -- the plan (2026-12-25)

`ConfigToml` turns a `JopConfig` into TOML and back, by the classes' own
shape. It reads each case class's constructor through Scala reflection:
- each field by name; an absent one takes the class's default, and the
  writer leaves out a value equal to it;
- an unknown key, or a value of the wrong type, is refused, naming its
  path.

Values that are not plain data are written by name:
- the assembly (`SystemAssembly.named`) and the MIG profile;
- the jump table (`simulation`, `serial`, `flash`);
- the enumerations (`BootMode`, `ArbiterType`, `PllRole`, `MemoryStyle`,
  `MonitorConfig`).

Two kinds of value need care:
- **Clocks** are written as `"80 MHz"`, or as exact hertz where the value
  is not a whole number of megahertz.
- **A device** is a table of its type's key, its board part, and its
  parameters, typed by its `DeviceParam`s.

**Two traps the round trip must not hide:**
- **Map order.** A Scala `Map` of up to four entries iterates in insertion
  order, and JOP's port, pin and I/O-address order follows the device map's.
  So the writer keeps each map's order, and the reader inserts in the
  file's order (tomlj's key set is unordered; the reader sorts by input
  position, as `UnitsFile` does).
- **Number representation.** `BigDecimal(100)` and `BigDecimal(100.0)` are
  equal but print differently, and generators print PLL frequencies. So a
  number is written as it prints, and read back to the same form.

**Guard:** for every preset, `read(write(c)) == c` and the two print the
same (`toString`). Printing the same checks map order and number
representation, which `==` does not. Refusals are tested by name.

### Step 3.2.2: done (2026-12-25)

**`ConfigToml.write` and `ConfigToml.read`** turn a `JopConfig` into TOML
and back.

**Not by Scala reflection, as the plan had it.** scala-reflect fails on its
first look at any type in package `spinal.core`, and `HertzNumber`, which
two fields hold, lives there.
- Opening that package object, it asserts ("assertion failed: Bool"): the
  package object has a member that clashes with class `Bool`.
- Only later calls succeed, on a half-built table: in the first test run,
  the round trip failed and the next test passed.

So each configuration class is described in `ConfigToml.specs`, a field's
name and kind to a line:
- `JopConfig`, `JopSystem`, `JopCoreConfig`, `JopMemoryConfig`,
  `PllDefinition`, `PllOutput`, `InterconnectConfig`, `WatchdogConfig`;
- defaults and construction come through plain Java reflection, which reads
  no Scala signatures.

A test holds each description to its class: the names
`productElementNames` gives, and every constructor parameter's type with
its type arguments. A field added, renamed or retyped fails it, naming the
class. That is the trade against the plan: a new field needs its line, and
a test says so.

**The format.**
- A system is a `[[systems]]` section.
- Its core and memory configurations, and each device, are sections.
- A PLL's outputs are one inline table a line.
- Maps of scalars (`bytecodes`) are inline.
- A clock is `"80 MHz"` where SpinalHDL's `80 MHz` makes exactly that value,
  else exact hertz (`"91675834 Hz"`).
- A number keeps its scale (`mhz = 100.0`, the MIG input, a Double).
- `wukongSdram` is 30 lines.

**Tests (`ConfigTomlTest`, 10).**
- Every one of the 56 presets survives the round trip. The result is equal,
  prints the same, and writes the same text back.
- The writer gives only non-default fields. A device is its type, its board
  part and its parameters. A clock that is not whole megahertz is written in
  hertz.
- Refused, each by its path: an unknown key at any depth, a wrong type, an
  unknown enumeration name, assembly or device type, a bad device
  parameter, a missing required field, a broken file.
- Before `ConfigToml` existed, the suite failed to compile.
- PROVED RED by four perturbations, each reverted. The first three are the
  cases `==` misses, and only the printed comparison caught them:
  - keys read alphabetically, not in file order: "ep4cgx150DbFull: equal,
    but printed differently";
  - decimals written without their scale: `wukongAuMatch`;
  - every whole clock written as MHz: `wukongDdr3Smp`;
  - a field dropped from a description: "JopMemoryConfig: described ...".

The `jop.config` suites passed: 670 tests.

### Step 3.2.3: wukongSdram as a data file -- the "done when" (2026-12-25)

**What it is.**
- `presets/wukongSdram.toml` is the writer's output for
  `JopConfig.wukongSdram`, 30 lines under an SPDX header and a description.
- `PresetFiles` reads `presets/<name>.toml`. It works relative to the working
  directory, as `setup/` is read, and refuses a file that does not read,
  naming it.
- `resolvePreset` takes a preset from its file before the Scala presets, and
  the switches vary either alike. wukongSdram's case left `resolveBase`, so
  the file is its one definition there.
- `JopConfig.wukongSdram` stays: it is the base that `wukongSdrSmp` and its
  kin are built from, and it is the test's oracle.
- The snapshot suites cover file presets: `ConstraintSnapshots.presetNames`
  is the Scala cases, then the files.

**Build dependencies.** A preset file is an input wherever the Scala sources
are.
- `Const.java` depends on the files, `ConfigToml`, `PresetFiles` and
  `PresetSwitches` (`java/Makefile`).
- Every generate stamp depends on them (`fpga/scala.mk`'s `PRESET_SRC`, in
  `SCALA_SRC`), and so does every unit descriptor (`fpga/unit.mk`).
- `check-generated-deps.sh` holds all three. It was red on the first file:
  "Const.java does not depend on presets/wukongSdram.toml". Then, with each
  fix dropped in turn, the 14 generate stamps and the 14 descriptors
  ("misses 1 of 1 preset files").

**Tests (`PresetFilesTest`, 5).**
- The file gives the configuration its Scala definition gives, equal and
  printing the same.
- The resolver reads a file as written: a temporary presets directory whose
  copy says `cpuCnt = 3`. The switches vary it (`cores=2`).
- No preset is both a file and a Scala case. Every file preset is one the
  snapshot suites cover. A broken file is refused, naming it.
- The suite failed to compile before `PresetFiles`.

**The "done when": an existing preset written as a data file gives the same
design.** With wukongSdram read from its file:
- the normalised RTL of all 63 tops and the generated sources of 63 designs
  were identical, and the 130 snapshot tests passed;
- `make cold-check` was clean, 13 flows in 3m43s. Among them was
  `wukong-sdr`, built from a clone whose one definition of `wukongSdram` is
  the file.
- CI's unit job passed with 42 + 1,379 tests, and the build guards passed.

**Step 3's first "done when" is met:** an existing preset, written as a data
file, gives the same design.

### Step 3.2.4: every preset a data file -- the plan (2026-12-25)

**The owner's choice: a file leaves out what resolution derives.** Many Scala
presets are built from another's `base.system`, which is the resolved
system. They carry three things that resolution fills in anyway:
- sync RAM;
- the memory style, with its microcode path;
- sometimes the method cache's step for the core count.

A file says only what the preset means, and is held equal to its Scala
definition *as built*. A stepped method cache written into a file would also
be wrong under `cores=`: resolution would no longer step it for the new
count.

**How:**
- A converter (`PresetConversion`, test scope) writes each preset. For each
  core configuration it tries every field at its default, and keeps the
  default where the built configuration is unchanged, equal and printing
  the same. So it removes exactly what resolution re-derives, and nothing a
  preset chose.
- Batches: the small boards; then EP4CGX150, A-E115FB and XC7A100T; then
  Wukong and Colorlight. For each batch:
  - its files are written, and each is held equal to its Scala definition
    as built (`PresetFilesTest`);
  - its cases leave `resolveBase`;
  - the A/B runs on every top: RTL, generated sources, snapshots.
- Last, the Scala definitions go, with the converter and the equality test.
  Their direct users move to the resolver and its switches: tests, sims and
  the utilization sweeps. `PresetSwitchesTest`'s comparison with the Scala
  functions retires, its record kept.

### Step 3.2.4, batch 1: the small boards (2026-12-25)

Eleven presets are data files now: MAX1000, CYC5000 (2), Alchitry Au, and
Colorlight (7).
- `PresetConversion` wrote each, leaving out what resolution derives.
- Each file's header carries what JopConfig.scala said about its
  definition: the doc comment or `//` block above it, and the `//` comments
  in its body. Comments from the preset's case in `resolveBase` come too.
- Their cases left `resolveBase`.
- `PresetFilesTest` holds each file to its Scala definition *as built*.
  Raw equality failed first, rightly: `cyc5000Smp`'s definition carries
  what its resolved base filled in. A new test requires every preset file
  to be in that list.
- `PresetSwitchesTest` now checks the new files under switches against
  the Scala functions, at every grid point (`cyc5000Smp cores=1..3`,
  `colorlightDbI9PlusSdram mhz=50..75`).
- Held identical: the normalised RTL of all 63 tops, the generated sources
  of 63 designs, and the 130 snapshot tests.

### Step 3.2.4, batch 2: EP4CGX150, A-E115FB, XC7A100T (2026-12-25)

Twenty-four presets are data files now: the EP4CGX150 family with `minimum`
(15), the A-E115FB (4) and the XC7A100T with the DB_FPGA (5). Their cases
left `resolveBase`.
- The case-moving script first matched `ep4cgx150BramGc` twice. The second
  match was `appImage`, which picks the app a preset embeds and stays. The
  script now looks only in `resolveBase`, and it writes nothing until every
  name is found, so the failed run had changed nothing.
- Held identical: the normalised RTL of all 63 tops, the generated sources
  of 63 designs, and the 130 snapshot tests.

### Step 3.2.4, batch 3: the Wukong (2026-12-25)

The last twenty presets are data files now: the Wukong's, its two dual
designs among them. `resolveBase` has no case left, so every preset the
build knows is `presets/<name>.toml`: 56 files.
- `PresetFilesTest` holds all 56 to their Scala definitions as built.
- `PresetSwitchesTest` checks all 17 that took arguments, from their files
  and under switches, against the Scala functions at all 75 grid points.
- The `jop.config` suites passed: 676 tests.
- Held identical: the normalised RTL of all 63 tops, the generated sources
  of 63 designs, and the 130 snapshot tests. That is so against batch 2,
  and against the capture taken before step 3.1 (611e8900): through all of
  3.1 to 3.2.4, no top's RTL and no generated source changed. The only
  output change is the 13 constraint headers of 3.2.1, part 1.

**Left in 3.2.4:** the Scala definitions go, with their direct users moved
to the resolver: tests, sims and the utilization sweeps. The converter and
the oracle comparisons go with them.

### Step 3.2.4, last part: the Scala presets go (2026-12-25)

The presets are data files only, as the owner chose.

**What changed:**
- **The resolver moved to `jop.config.Presets`** (`resolve`).
  `JopTopVerilog.resolvePreset` delegates, and `Presets("name", "cores=4",
  ...)` is the short form. An unknown preset is refused, naming the files.
- **The 57 Scala preset definitions left `JopConfig.scala`,** 1,499 lines.
  What stays:
  - the PLL builders that tests and sims use;
  - the four configurations that are not presets (`simulation`,
    `auMinimal`, `wukongDual`, `wukongBramFull`, the last now built on
    `Presets("wukongFull")`);
  - the two helpers `DeviceNameTest` holds.

  Three helpers only the presets used went: `wukongDualIndependentMig`,
  `sdram80Pll`, `withoutEth`. A check of every definition before against
  after found nothing else gone. The deletion first took the two
  `private[config]` helpers, whose modifier its pattern did not know; they
  are restored.
- **About 300 calls in 44 files moved to `Presets(name, switches)`.**
  - A script translated each call by its function's own defaults, not its
    preset's: `ep4cgx150BramSmp(2)` meant 50 MHz, its preset 60.
  - Before any definition went, a one-off test proved each of the 76
    distinct literal translations gave its call's configuration as built,
    equal and printing the same.
  - The few with variable arguments (`cores=${cpuCnt}`) take the same
    mapping.
- **Tests that found presets by reflecting on `JopConfig`'s members** (10
  suites) read `AllConfigs`: the preset files, then the Scala
  configurations.
- **Retired, their record kept in the tests' comments:**
  - `PresetFilesTest`'s comparison of each file with its Scala definition
    (all 56 equal as built);
  - `PresetSwitchesTest`'s comparison with the Scala functions (75 points,
    from the Scala presets and then from the files);
  - the converter.

  A new guard: `JopConfig` defines no member named like a preset.
- **Docs that put the presets in `JopConfig.scala` point at `presets/`:**
  the programmer's guide, three peripheral pages, the EP4CGX150 board
  page, measurement-presets, and three architecture pages.

**Held identical**, with the Scala presets gone:
- against the capture taken before step 3.1 (611e8900): the normalised RTL
  of all 63 tops and the generated sources of 63 designs;
- the 130 snapshot tests; the `jop.config` suites (673).

**CI's jobs, run locally:**
- build-microcode, simulation-tests (42 + 1,377), check-build-guards, and
  readme-walkthrough;
- the four JVM-suite sims, `JopJvmTestsBramSim` on its translated preset
  among them;
- the three card-table groups, with the six JopSim/RTL differentials.

All passed. `make cold-check` was clean: 13 flows in 4m0s.

**Step 3.2 is done:** the presets are data files, `presets/`, and nothing
else defines one. The owner has asked that the files be grouped by assembly,
names staying flat; that comes next, as its own change.

### The presets grouped by assembly (2026-12-25)

The owner's choice: `presets/<assembly>/<name>.toml`, one folder per
assembly, twelve in all. The folder is named by the file's own `assembly`.
A preset's name stays flat:
- `JOP_PRESET=wukongSdram` finds it in whichever folder holds it;
- the build directories, Makefiles, snapshots and CI are unchanged.

**What changed:**
- `PresetFiles` lists `<dir>/*/<name>.toml`, and refuses a name found in
  two folders, naming both.
- The 56 files moved with `git mv`, their content unchanged.
- The Makefile wildcards (`fpga/scala.mk`, `fpga/unit.mk`, `java/Makefile`)
  look one folder down.
- The comments and docs that give a path name the folder. One stray
  comment went: `wukongSdrAllCu`'s file had carried a note about
  `wukongSdram`'s case, which sat above its own in `resolveBase`.

**Red first:**
- `PresetFilesTest`'s new tests failed on the flat layout: "presets/
  ae115fbDdr2.toml is in presets, and its assembly is a-e115fb". They hold
  each file to its assembly's folder, refuse a name in two folders, and
  allow nothing loose at the top.
- `check-generated-deps.sh` takes its list from git, so it turned red once
  the files moved and before the wildcards followed: "Const.java does not
  depend on presets/a-e115fb/ae115fbDdr2.toml".

**Held identical** against the capture taken before step 3.1: the
normalised RTL of all 63 tops and the generated sources of 63 designs. The
`jop.config` suites passed (675 tests). CI's unit job (42 + 1,379) and the
build guards passed. `make cold-check` was clean: 13 flows in 3m40s.

## Step 3.3 — RegIf on JOP's I/O bus

**The plan (2026-12-25)**, in four parts:
1. **The bus adapter:** `JopIoBusInterface`, a RegIf `BusIf` for one device's
   window on JOP's I/O bus.
2. **The first RegIf device, a GPIO.** The design allowed a GPIO or a timer.
   - A GPIO uses what a timer does not: pins, a parameter and a
     read-modify-clear register.
   - Each pin reads back through its own pad, so a board proves the pins
     with nothing plugged in.
   - Its output does not depend on time, so JopSim and the RTL can be
     compared line for line.
   - Step 3.6's RISC-V system needs one for its LEDs.
3. **The generators:** the Java driver (a HardwareObject, beside
   `Const.java`) and an SVD file, both from the RegIf description.
4. **Running it:** the JopSim model, the JopSim-vs-RTL differential, and a
   board.

### 3.3.1 — the bus adapter (2026-12-25)

`jop.io.JopIoBus` is HasBusIo's signals as one bundle, and
`JopIoBusInterface(bus)` is RegIf on it.
- **A read is answered in the strobe's own cycle.** RegIf's read data and its
  error flag are wires here. The controller takes the answer once and never
  asks again (item 68).
- **Read data follows the address alone,** as JOP's other devices' do. The
  strobe gates only the effects: a FIFO's pop, a read-clears field.
- **Word w is RegIf's byte 4w.** There are no byte strobes: JOP writes whole
  words.
- **What the bus cannot carry is refused at elaboration:** a RAM (its data
  come a cycle late) and a halt (there is no wait state).

**A fault in RegIf** (spinal.lib 1.12.2): `createReg` records its running
pointer, `attachAddr(regPtr)`, not the address it is given.
- Two registers at one address pass its overlap check.
- Two `createReg` calls at different addresses are refused as one.

The adapter keeps its own claim on each word, refuses a register outside the
device's window, and moves the pointer so that RegIf records the right one.

**Proved red**, one break at a time in the adapter (13 tests):

| Break | Tests failed |
|---|---|
| read data registered, as RegIf's APB adapter has it | 6 |
| effects not gated by the strobe | 2 |
| the word address taken as bytes | 8 |
| RegIf's own overlap check alone | 2 |
| no window check | 1 |

### 3.3.2 — the GPIO (2026-12-25)

`jop.io.Gpio(width)`, 1 to 32 pins, is JOP's first RegIf device. `RegIfDevice`
gives such a device HasBusIo from its bus and its register block.

| Word | Register | Access | |
|---|---|---|---|
| 0 | `OUT` | RW | the level each driven pin has |
| 1 | `DIR` | RW | 1 drives the pin; 0 after reset |
| 2 | `IN` | RO | the pins themselves, two cycles late |
| 3 | `CHANGED` | W1C | set when a pin changes, either way |
| 4 | `INT_ENABLE` | RW | which pins interrupt |

- **`IN` is the pad,** so a driven pin proves its own path.
- **The interrupt is a pulse per change.** Sys keeps a request's flag set
  while the request is high, so a level would run the handler a second time.
  A pulse only on the rise of the OR would lose a second pin's change while
  the first is unread.
- **A change in the cycle of its own clear is kept.**

**In a design:** `DeviceType.Gpio`, key `gpio`, one parameter, `width`. Its
ports are `gpio_0..`, each a tri-state of its own, on the board device's
`IO0..`. The preset `ep4cgx150Gpio` is `ep4cgx150Serial` with 11 pins on the
DB_FPGA V4's seven-segment display:
- the display is the board's own load, so nothing plugged into a header can
  fight a pin the GPIO drives;
- the pins agree with two independent sources, QMTECH's reference `.qsf` and
  LiteX's board file;
- its constraints differ from `ep4cgx150Serial`'s by the 11 pins, and
  nothing else.

`make -C fpga/qmtech-ep4cgx150-sdram gpio` builds it.

**Proved red** (GpioTest, 9 tests). The first run caught four of six breaks.
Two survived, and their tests were made stronger:
- "`IN` reads the output register" passed, because the bench's pads always
  followed the drive. A driven pin is now also shorted to ground.
- "a clear beats a change in its own cycle" passed, because the test counted
  only interrupts. It now slides the change past the clear a cycle at a time
  and checks `CHANGED`: kept at a lead of 0 to 3, cleared from 4.

| Break | Tests failed |
|---|---|
| the interrupt a level | 4 |
| the interrupt on the OR's rise | 2 |
| enabling a pin that has already changed does nothing | 1 |
| `IN` from the output register | 1 (0 before) |
| a clear beats a change in its cycle | 1 (0 before) |
| one pin's input lost | 1 |

### 3.3.3 — the Java and SVD generators (2026-12-25)

A RegIf device's registers are described once, in its RTL. `RegIfMap` reads
the description off the elaborated component as plain data, and three things
are written from it:
- **The Java driver,** `com.jopdesign.hw.<device>`, a HardwareObject beside
  `Const.java` in the build's generated sources. A HardwareObject's field
  index is its register's address, so a word with no register is held by a
  private field.
- **Its constants in `Const.java`:** `IO_`, `HAS_` and `INT_`, each
  register's address, and each field's shift and mask (a `Bool` field is a
  mask alone, as the hand-written maps have it).
- **An SVD file,** `gen/jop.svd`, for a build that has such a device: the
  form debuggers and register viewers read. JOP's file counts addresses in
  words (`addressUnitBits` 32); the generator also writes bytes, for step
  3.6's RISC-V.

`RegIfDeviceType` is what a type states to get them; one from another package
gets the same with no edit here. Every build carries every built-in device's
driver and constants, as with item 211's maps, so an application compiles for
any preset. A device the build lacks is at `IO_ABSENT`.

**Three faults found on the way:**
- **Nothing told Java a device's interrupt number.** `JopCore` counted them
  off while iterating a Scala `Map`, which is in hash order past four
  devices. `DeviceTypes.interruptNumbers` is now the one numbering, used by
  the wiring and by `INT_`. `JopCore` also checks that a device has as many
  interrupts as its type says.
- **Two constants of one name were possible.** A device's name makes
  `IO_<name>`, and a test's SD controller named `card` made `IO_CARD_DATA`,
  the card table's own. Such a file is now refused, naming the constant. No
  preset had one.
- **`Const.java` did not depend on `DeviceRegisters.scala`,** item 211's
  maps. It does now, with every RegIf device's source.
  `check-generated-deps.sh` finds the devices itself, and was red on
  `jop/io/Gpio.scala` first.

**Checked:**
- `RegIfGeneratorsTest`, 19 tests, over the GPIO and a device with what the
  GPIO lacks: a gap, a full word, single bits, two FIFOs. Eight breaks were
  each caught.
- The SVD against ARM's own schema (CMSIS-SVD.xsd, fetched for the check and
  not kept): `ep4cgx150Gpio`'s, the odd device's, and one with a register of
  each of RegIf's 33 access types. All valid; a file with a stray element was
  refused.
- **Held identical** against the capture before step 3.1: the normalised RTL
  of all 63 tops. Each `Const.java` gains the GPIO's 21 lines and loses
  none; the other generated files are unchanged.
- 846 tests in `jop.config`, `jop.io` and `thirdparty`.

### 3.3.4 — the GPIO running (2026-12-26)

`GpioTest` (`java/apps/Small`) uses the GPIO only through what was generated:
the `Gpio` driver, its masks and `INT_GPIO`. It makes 24 checks, and each line
it prints is a decision, never a time:
- each pin alone, high among low and low among high, read back at its pad;
- direction per pin, and 1000 patterns;
- what `CHANGED` holds and what clears it;
- the interrupt: once per change, not from a pin that is not enabled, 200
  for 200 changes, and on enabling a pin that has already changed.

**The three platforms print the same lines:**

| Platform | Result |
|---|---|
| JopSim (`GpioSim`, modelled from the RTL) | `GPIO OK 24 checks` |
| the RTL (`JopGenGcAppSim ... preset=ep4cgx150Gpio`) | the same 33 lines, boot included |
| EP4CGX150 + DB_FPGA V4 | 5 runs of 5; each run's 26 test lines the same as JopSim's |

- **The board build:** `ep4cgx150Gpio` at 80 MHz, 11,241 logic elements,
  worst setup +0.343 ns, worst hold +0.075 ns, no unconstrained clock.
- **DoAll on the same bitstream:** 73 of 73.

The differential takes a preset now (`JOP_PRESET`): the RTL sim uses that
preset's image and its first core's devices, all of them, because a device's
interrupt number depends on the others. CI runs the GPIO's in the
differentials group. The harness has nothing outside the pins, so an undriven
one reads 0, as in `GpioSim`.

**Proved red,** one break at a time:

| Break | Result |
|---|---|
| the RTL wires the GPIO's interrupt to another number than `INT_GPIO` | the RTL's verdict fails |
| the RTL's interrupt a level, not a pulse | the RTL's verdict fails |
| JopSim's write-one-to-clear a plain write | the lines differ from "changed clears" on |

**CI's jobs, run locally:** build-microcode, simulation-tests (42 + 1,428),
check-build-guards, the three card-table groups with every differential,
readme-walkthrough, and the four JVM-suite sims. All passed.

The programmer's guide has the GPIO, and how to write a device with RegIf.

**Step 3.3 is done,** and with it the second "done when": a RegIf peripheral
runs on JOP.

## Step 3.4 — the wider I/O window (2026-12-26)

A generic device, one described with RegIf, now sits at a word address in
-32768..-257: Java's `sipush` range, less the page -256..-1. That page stays
the core's, with its own registers and the devices it had before. The GPIO is
at -264.

**The hazard is an alias.** `ioAddr` carried the low 8 bits, so -264 was -8,
one of Sys's registers. Three choices follow from it:
- **The width is the build's.** A build with a wide device decodes 16 bits,
  in every core. The second core of an SMP build has no devices of its own; at
  8 bits it would take a write meant for the GPIO as one to its own Sys.
- **Every other build still decodes 8,** and its RTL is what it was. So no
  existing board needs a new bitstream, and no tight build pays for the wider
  compare.
- **An absent wide device is at -256..-129** (`IO_ABSENT_WIDE`). Nothing is
  ever placed there, and nothing answers it in either width. The block's 128
  words are the most a wide device may have.

**What changed:**
- `JopIoSpace`'s predicates look at the whole `ioAddr`. A register of the
  core's page needs the high bits to be all ones, in a build that has them.
  `corePageAddress` gives the memory controller the exception register's
  address, which it writes itself in four places.
- `IoAddressAllocator` packs wide devices from -257 down, largest first,
  then by name. They take nothing from the core's page and move nothing in it.
- `DeviceType.wide` says which a type is: true for a `RegIfDeviceType`.
- `Const.java` gives a wide device its address as a plain number, and has
  `IO_ADDR_BITS` and `IO_ABSENT_WIDE`. The SVD's base follows.
- JopSim stopped at any address below -128 as a wild one. It now stops below
  what the build decodes.

**Tests:**
- `IoWindowTest` (Scala, 9 tests) compares the decode with plain numbers over
  every address: all 65,536 in a 16-bit build, with few devices and with many,
  and all 256 in an 8-bit one. It holds the placement in every design, and the
  width of every core, in the configuration and in the elaborated RTL.
- `IoWindowTest` (Java, 8 checks) reads and writes every address of the
  window but the GPIO's, and aims the zero-fill registers' aliases at a live
  array. JopSim and the RTL print the same 17 lines. CI runs it beside
  GpioTest.

**Proved red,** one part at a time looking at the low byte alone:

| Break in the RTL | What failed |
|---|---|
| the memory controller's zero-fill registers | "nor starts the zero-fill" |
| Sys | "every other address reads 0" |
| a device of the core's page | "every other address reads 0" |
| the exception register's address without its high bits | "the memory controller's exceptions arrive" |

The last check was added for its break: nothing else in the app raises a
hardware exception.

A fifth break, a core taking its width from its own devices rather than the
build's, gives a two-core build 16 and 8 bits. The app cannot see it, since it
runs on core 0; the two Scala tests of the width both fail.

**Held identical** against the capture before step 3.1: the normalised RTL of
all 63 tops. Each `Const.java` differs from step 3.3's in the absent GPIO's
address and the two new constants.

**On the EP4CGX150** (2026-12-26), `ep4cgx150Gpio` at 80 MHz, each run's
timing met:

| Build | Logic elements | Worst setup / hold | Runs |
|---|---|---|---|
| one core | 11,189 | +0.210 / +0.110 ns | IoWindowTest 3 of 3, GpioTest, DoAll 73 of 73 |
| `cores=2` | 27,105 | +0.192 / +0.097 ns | IoWindowTest, GpioTest, SmpGcTest |

IoWindowTest's lines on the board were JopSim's.

**Step 3.4 is done.** Next is 3.5, Fiber at the system level.

## Steps 3.5 and 3.6 together — the RISC-V system and its Fiber layer

**The owner's choice (2026-12-26):** Fiber is built with step 3.6, where it has
a user. JopTop's composition stays as it is: device types, the allocator and
pin requests already do for JOP what Fiber would, and Fiber's bus fabric is
TileLink, which JOP does not use.

**The owner's choices (2026-12-26):** VexiiRiscv's generators may be run, at
commit `219739a` only; Debian's `gcc-riscv64-unknown-elf` is the C compiler;
the repository is `riscv-spinalhdl`, local until asked.

**Survey (2026-12-26):**
- **Versions.** VexiiRiscv's current tree uses a SpinalHDL 644 commits ahead
  of our 1.12.2. Its commit `219739a` (2025-05-27, MIT) is the last before
  its sources began to move into SpinalHDL. With our own build file it
  compiles, unmodified, against the released 1.12.2, with Scala 2.13.12 or
  2.12.18. With our 2.13.18 one line of `FetchL1Plugin` does not, so it is a
  subproject with its own Scala version. JOP needs no SpinalHDL upgrade.
  Left out of that compile: its simulators, two demo plugins and its LiteX
  top, which need its RISC-V model.
- **It runs in a system of our own, unmodified.** Its Fiber wrapper adds to a
  plugin list while iterating over it, which Scala 2.13 refuses when run
  (upstream still does it). We make the list, so ours iterates over a
  snapshot. A CPU, RAM, CLINT and PLIC then elaborate under 2.13.12.
- **It fits.** MicroSoc's default is about 3,300 LUT4s and 8 block RAMs in
  yosys, of the i5's 24,000 and 56.
- **The i5's SDRAM cannot write a byte.** The module straps all four DQM to
  ground, so a partial write stores all four bytes. JOP writes whole words
  and never sees it; a C program's byte store would silently spoil its three
  neighbours. The system needs a read-modify-write in front of the
  controller, and the board's description must say so (part 4 below).
- **The Fiber pieces are in 1.12.2:** the TileLink fabric, its APB3 bridge
  (RegIf has an APB3 adapter), and `TilelinkToBmb`, for our SDRAM controller.
- **The SDRAM controllers use nothing of `jop.config`, `jop.io` or
  `jop.system`,** only `spinal.lib`. They sit in `jop.memory`, where the
  RISC-V system may not reach.
- **No RISC-V C compiler on this host.** Debian has `gcc-riscv64-unknown-elf`.

**The plan.** First the generic layer, in this repository; the guard is
identical RTL on all 63 designs.
1. **The SDR SDRAM controller moves** to the generic layer, out of
   `jop.memory`.
2. **RegIf devices without a bus.** A device's registers are described on
   whatever `BusIf` it is given: JOP's I/O bus, or APB3 behind TileLink. The
   GPIO moves this way, and a UART is written this way. The register map, the
   SVD and a C header, new, come from the same description. (RegIf's own C
   header computes a 32-bit field's mask as `1 << 32`.)
3. **The Fiber wrappers:** a RegIf device as a TileLink node with its address
   and interrupt, and a board pin request made from inside the fabric.
4. **Partial writes on a board without byte masks:** a read-modify-write
   stage on BMB, tested against a memory whose DQM is strapped as the
   module's is. A board says whether its masks are wired, and a bus that may
   write part of a word is refused there without the stage.
   - The owner asked whether four bytes could be collected and written at
     once. That avoids the read only when all four are written; one byte
     alone still needs the other three from the memory. So the stage comes
     first, being right in every case. Collecting writes comes after, if
     measurement asks for it, and most simply as VexiiRiscv's data cache,
     once it is checked that the cache writes only whole lines.

Then the new repository, beside this one:

5. **The system:** VexiiRiscv, our SDR controller as its memory, the RegIf
   UART and a GPIO for the LEDs, on the Colorlight i5. Its pins and
   constraints come from the board binding.
6. **The export:** `soc.h`, the linker script and the SVD, from walking the
   fabric. A C program built from these alone runs from SDRAM. That is the
   "done when".

### Part 1 — the SDRAM controllers in the generic layer (2026-12-26)

The SDR SDRAM controllers, their Altera adapter, the block-fill port and the
chips' timings are in the hardware project, as `hw.memory`: eight files out of
`jop.memory`. They needed no change but the package line, and the 29 files
that use them only their imports. The compiler now holds them to naming no JOP
type.

**Held identical:** the normalised RTL of all 63 tops against the capture
before step 3.1, and `ep4cgx150Gpio`'s against step 3.4's, after a cold
compile. The hardware project's 42 tests and 939 of JOP's passed. The Atari
800's repository, which builds on the same project, still compiles.

### Part 2 — RegIf devices without a bus (2026-12-26)

A peripheral takes its bus as a parameter. `hw.periph.RegisterBus` is the port
and RegIf on it; `Apb3RegisterBus` is APB3's, and JOP's I/O bus adds its own
from outside, `jop.io.JopRegisterBus`.
- **The GPIO is `hw.periph.Gpio`.** `jop.io.Gpio` is that on JOP's bus. Its
  RTL, its Java driver, its constants and its SVD are unchanged.
- **The register map and the SVD generator moved** to `hw.periph` too. What is
  Java's stays in `jop`: the constants' names and the driver.
- **`CHeader`** writes a C header: a struct over the registers, each field's
  shift and mask. A gap between registers is a reserved member.
- **`hw.periph.Uart`,** 8N1 with a FIFO each way, for the RISC-V system. JOP's
  console stays `jop.io.Uart`, whose registers the microcode boots through.

**Three things the UART had to get right:**
- **A read must take the byte it returns.** RegIf's APB3 samples the data in
  the setup cycle and pops the FIFO in the next. A byte arriving between the
  two would be taken and never seen. So a byte is offered from its second
  cycle at the head of the FIFO.
- **`RX_VALID` is the FIFO's own.** The first version reported what was
  offered, which drops for a cycle after each read, and a driver draining
  "while RX_VALID" stopped after one byte. The overrun test found it.
- **It sends while the receive line is low.** spinal.lib's `UartCtrl`
  discards every byte to be sent while it sees a break, as from a cable not
  plugged in. This uses its transmitter and receiver, not that.

**Tests:** `PeripheralBusTest` runs the same eight UART tests on both buses,
against a far end that knows only the clock, and the GPIO on APB3. The
arriving-byte test slides the read across the arrival a cycle at a time. The
C header is checked by a C compiler: every register's offset, the struct's
size, and the constants, for the GPIO, the UART and the device with gaps.

**Proved red:**

| Break | Tests failed |
|---|---|
| a byte offered as soon as it is there | 1: APB3's arriving byte, and not JOP's |
| `RX_VALID` as what is offered | 4 |
| `TX_IDLE` when the FIFO is empty | 2 |
| no overrun flag | 2 |
| the divider off by one | 16 |
| bits sent in the wrong order | 6 |
| no member for a gap in the C header | 1 |
| a mask computed in an `Int`, as RegIf's own header does | 1 |

The off-by-one divider first hung the run, a driver polling for what never
came. Each test has a time limit now.

**Held identical:** the normalised RTL of all 63 tops and of
`ep4cgx150Gpio`. CI's unit job (42 + 1,459) and the build guards passed.

### What the plan was missing (review, 2026-12-26)

The owner asked for boards as data, which no step covered, and then for a
review of what else is missing. Each of these was checked in the code:

| Gap | Evidence | Proposed |
|---|---|---|
| **A component from another repository cannot be built by the ordinary commands.** | `Presets.resolve` reads a preset file with the built-in registry alone, so a file cannot name an outside device type | step 3.8 |
| **Nor can it bring its JopSim model,** which the component package promises | `IOSimMin` names `GpioSim` itself | step 3.8 |
| **One device of each type.** A second GPIO or UART is refused | `Const.java` has one address per type; and JopTop drops a second device's ports of the same name | step 3.8 |
| **Only RegIf devices tell Java their interrupt number.** Ethernet, SD, VGA and the UART do not | `INT_` is written for `RegIfDeviceType` alone | done 2026-12-26 |
| **A device's `mapping` in a preset file is accepted and ignored** | only `ConfigToml` reads the field, to write it back; no preset has one | removed 2026-12-26 |
| **A device that writes memory is unsafe:** the collector moves arrays, and the core's caches do not see the write | the plan says so, and no item holds it; the one DMA device today, the VGA's, only reads | [item 221](../current-status.md#item-221) |
| **Nothing checks the other users of the hardware layer** | CI builds JOP alone; the Atari 800's repository was compiled by hand after part 1 | `make check-users`, 2026-12-26 |
| **SpinalHDL is 1.12.2; 1.15.0 is out** | VexiiRiscv's tree has moved 644 commits past 1.12.2, so the pinned commit will age | [item 222](../current-status.md#item-222) |

Looked at and not a gap: the runtime's mixed licences, which the plan still
lists as "to check", were settled by [item 199](../current-status.md#item-199).

**The small ones, done the same day:**
- **Every device's interrupt number is in `Const.java`:** `INT_UART_RX`,
  `INT_UART_TX`, `INT_ETH`, `INT_SD_SPI`, `INT_SD`, `INT_VGA_DMA`,
  `INT_VGA`; -1 where the build has none. `InterruptNumbersTest` holds each to
  the number its device has in every core of every design. The numbers are
  right; that a device raises its interrupt is shown for the GPIO alone.
- **A device's `mapping` is gone,** and a preset file that has one is refused
  by name.
- **`make check-users`** finds the repositories beside this one that build on
  `hardware/`, compiles each, and runs those of its tests that name the
  hardware layer. Proved red on the Atari 800's: a renamed method fails its
  compile, and a moved pin, which compiles, fails its binding suite.

### Part 3 — the Fiber wrappers (2026-12-26)

- **`hw.periph.PeripheralFiber`** puts any RegIf peripheral in a TileLink
  system: a node for an `at` line, whose window is the size of its registers,
  and an interrupt line. RegIf has no TileLink adapter in 1.12.2, so it goes
  through the library's APB3 bridge.
- **A byte load reads its own byte.** RegIf compares the whole byte address,
  so without the lane taken out of it, every byte but a register's first read
  as 0.
- **The interrupt is a level,** as a RISC-V interrupt controller takes it. The
  GPIO's own is a pulse, for JOP's Sys; its level is made only where it is
  asked for, so JOP's RTL has none of it.
- **`hw.binding.BoardPins`** lets a system ask its board for pins where it uses
  them. JopTop lists its requests first, from its configuration; a system
  whose parts connect themselves has no such list. What was asked is what the
  constraints are written from. A port or a ball asked for twice is refused.
- **`RegisterMap.read`** reads a peripheral's map off the built system, so the
  export (part 6) describes what is there.

**Tests:** `PeripheralFiberTest`, 7, is a small system on the Colorlight i5's
pins: the UART and the GPIO on a TileLink bus, with the testbench in the CPU's
place. A string goes out of the UART's pin and one comes in.

**Proved red:** the lane left in the address (1 test), the GPIO's pulse for its
level (1), a window too small (2), a port asked for twice (1), a ball asked for
twice (1). The last survived at first. With the check gone, the build still
failed, on the test's own undriven ports, and that message named both ports.
The test now looks for the refusal's own words.

### Part 4 — byte writes, and any other access, on our SDRAM controllers (2026-12-26)

A RISC-V core stores bytes, and the i5's memory cannot: its chip's mask pins
are tied to ground, so every write stores four bytes. Looking closer, JOP asks
so little of the SDRAM controllers that three more things stood in the way:

| What a TileLink master does | What happened | Now |
|---|---|---|
| stores a byte, on the i5 | the three beside it are overwritten | `WholeWords` reads the word, merges and writes it whole |
| stores a byte, on any board | SpinalHDL 1.12.2's own TileLink-to-BMB bridge drops the byte mask (the line is commented out), so the same | `TilelinkSdram` has its own way across |
| writes a burst, or reads less than a word | every word of the burst lands at its first address; the 16-bit controller joins the wrong halves | `WholeWords` makes single writes, and reads whole words |
| stops taking a read's data | the controller has a place for two words; the rest are lost and the burst never ends | `ResponseRoom` lets a read start only when there is room for all of it |

- **JOP does none of these.** It reads and writes whole words, writes one at a
  time, and its masters take every answer at once. The one that can stall, the
  VGA's DMA, asks only for what its FIFO has room for.
- **The board says whether its masks are wired:** `SystemAssembly.sdramByteMasks`
  reads it from the chip's wiring, where a chip without DQM pins cannot mask.
  `TilelinkSdram.on(bus, assembly)` takes the chip and the masks from the board,
  so no design states either. Where the masks are wired, a byte store goes
  straight through.
- **A merge is safe among masters** because the stage is the memory's only path.

**Tests:** `TilelinkSdramTest`, 13, over TileLink on the real controllers and
SpinalHDL's model of the chip, for three memories: the i5's chip with its DQM
tied to ground, a 16-bit chip, and a 32-bit one with masks. Bytes, halves,
words and bursts of 64 with any mask, against a memory of bytes; four masters
storing into the same words; and a master that asks for four bursts and stops
listening.

**Proved red:**

| Break | Tests failed |
|---|---|
| the i5's masks taken for wired | 3: each of the i5's |
| no room kept for answers | 3: the master that stops listening, on each memory |
| a read asked for at its byte, not its word | 2, on the 16-bit chip |
| a burst's words all at its first | 6 |
| an answer for every word of a burst | 12 |

The second break passed every test at first: the buffer alone was enough for a
master that only hesitated. The master that stops listening was added for it.

### Parts 5 and 6 — the RISC-V system, and what it exports (2026-12-26)

**`riscv-spinalhdl`** is a repository beside this one (local; nothing on GitHub),
and the third user the plan asked for. VexiiRiscv, RV32IM, unmodified, a submodule
at `219739a`, with a boot memory, the board's SDRAM, the RegIf UART and GPIO, a
timer and an interrupt controller, on TileLink. It depends on this repository's
`hardware` project alone, so the compiler keeps it from naming a JOP type.

**A C program built from the exported platform runs from SDRAM.** `soc.h`, the
peripherals' headers, the linker's memory map and the SVD are read off the built
fabric (`riscv.Platform`), and the programs are compiled against those files and
nothing else. No pin, address or memory size is written in that repository.

- **The boot program,** in block RAM, takes a program over the console, a byte
  at a time into SDRAM, sums what the memory then holds, and runs it.
- **The test program,** 13 checks: bytes, halves and words in memory, multiply
  and divide, the LEDs' pins read back, the timer's interrupt and two through
  the controller, and the faults for a byte store to a register and for an
  address with nothing there.

| Where | Result |
|---|---|
| simulation, with the i5's chip and its masks tied off | 13 checks; a damaged program is refused; reset starts it again |
| the Colorlight i5, 40 MHz | the same lines, 6 loads of 6 |

4,795 of the ECP5's 24,288 logic cells, 4 of 56 block RAMs, 64.1 MHz after
routing at a 40 MHz clock, built in 41 s.

**Proved red:**
- With the i5's byte masks taken for wired, the boot program refuses every
  program: the bytes it stores spoil each other, and the sum says so.
- With the GPIO on another interrupt than `soc.h` gives, "a pin interrupts
  once" fails.

**What moved to the hardware layer for it:** the SDRAM's port requests
(`hw.memory.SdramPorts`), the SDRAM as a Fiber node (`SdramFiber`), and the
rules for the pull and the I/O standard a board states for a port
(`SystemAssembly.portPull`, `portIoStandard`). `BoardPins.sdram` asks for the
memory's pins from inside a system. A test holds what it gives equal, record for
record, to what JOP binds for the same memory on five boards.

`make check-users` found the new repository by itself, and runs its simulation.

**With this the third "done when" of item 220 is met.** Left of the plan: 3.7,
boards and assemblies as data; 3.8, a component from another repository; 3.9,
tested combinations. For the RISC-V repository itself, later and only if wanted:
CI of its own, the debugger, and VexiiRiscv's caches (the owner's thought of
collecting writes, taken further).

## Step 3.7 — boards and assemblies as data files (2026-12-26)

**The owner chose** `boards/` at the repository's root, one file per board and one per
assembly in `boards/assemblies/`; and data files only, as for the presets.

**Every board and assembly is a file:** 15 and 14 of them, each named by its file.
`Board.named` and `SystemAssembly.named` read one, and an unknown name is refused with
the known ones. `boards/README.md` has the format.

- **The reader is the hardware layer's** (`hw.BoardFiles`), so that project now
  depends on a TOML library besides SpinalHDL. The build puts the files on the
  classpath with a list of them, so the Atari 800 and the RISC-V system read the
  same ones from their own folders.
- **What computes stays Scala:** the parts and their grades, the PLL builders, and how
  a pin resolves through an assembly.
- **Refused, naming the file and the place in it:** a key nothing reads, a value of the
  wrong kind, a part, standard or pull that does not exist, and a pin given twice.
- **The comments came too.** They hold what was measured and which source each pin came
  from. A script moved them and listed any it dropped.

**Identical to the Scala.** A test compared every file with its definition, and the
order of its maps, which the constraint files' lines follow; it went with the
definitions. Then, against captures from before:

| What | Result |
|---|---|
| RTL of all 64 tops | identical |
| Java constants, linker properties and board descriptors, 57 presets and 7 other designs | identical |
| constraint snapshots | one comment line, which named `Board.scala` |
| the RISC-V system's Verilog, constraints, headers and SVD | identical |
| the Atari 800's binding test | passes |

**A changed board file rebuilds what a changed `Board.scala` did.** The dependency
guard was extended first, and was red on `Const.java`, the 14 generate stamps and the
14 unit descriptors. `Const.java` had never depended on the boards, though the type
of a board's memory chip decides whether there is a stack cache, and so the stack size
it states; now it does.

**No code tests a board's name any more:**
- The check that the clock can make the console's rate ran for the EP4CGX150 alone. It
  now runs for every design with a console, and every preset passes. It also called a
  rate faster than the clock can sample "exact"; elaboration refuses such a design, so
  none was ever built, and the check now says so too.
- The Wukong's MIG folder, and its registered command, are settings beside the
  board's others (`JopBoardSettings`).

**Wrong before, and corrected on the way:** the comments on both QMTECH core boards,
and one board document, gave the headers' I/O as pins 5-58. The tables hold 7-60, which
is right. The MAX1000's first line named the 144-pin package.

**Proved red:** the comparison, on one changed ball, on an assembly's boards swapped and
on two lines of a small table swapped; `BoardFilesTest`, with the file's order lost
and with a device's unknown keys let through; `BaudCheckTest`, with one board checked.

## Step 3.8 — a component from another repository, end to end (design, 2026-12-26)

**Done when** a component builds, simulates and runs from its own repository, through
the ordinary commands, and a design holds two GPIOs.

**What is in the way today,** each checked in the code:

| Gap | Where |
|---|---|
| a preset file can name built-in device types only | `Presets.resolve` reads it with `DeviceRegistry.builtin` |
| the commands compile and search this repository alone | every flow runs `sbt "runMain ..."` from its root; `presets/`, `boards/` and the Java sources are found there |
| JopSim knows its devices by name | `IOSimMin` holds a `GpioSim` |
| two devices of a type are refused | `DeviceTypes.nameOf`, for `Const.java`'s one address per type |
| the second one's ports are dropped in silence | `JopTop.ioPinMap` skips a port name it already has |

**The owner chose** (2026-12-26) the `components/` folder, over building from the
component's own repository; and SHA-256 as the component, in a local repository,
`jop-sha256`.

**A `components/` folder.** A component's repository is cloned or linked
into it (`components/<name>`, ignored by git), and the ordinary commands then see it. A
tree with nothing there builds exactly as today.

- **A component's repository holds** its Scala (the device and its type), its JopSim
  model and any Java API, and presets and boards that use it. Its own sbt build takes
  this repository as source, for its own tests.
- **A preset names an outside type by its Scala object:** `type = "sha256.Sha256Type"`.
  A name with a dot in it is loaded; one without is a built-in key. So nothing joins a
  table as a side effect, and a type's absence is an error that names it.
- **The JopSim model is named by the device type.** The build writes a small Java file
  that creates the models its design has, as it writes `Const.java`, so a missing
  model fails to compile. `GpioSim` moves behind the same interface first.
- **Why not from the component's own folder:** the flows, the microcode, the runtime
  and `build/` are all found from this repository's root. Turning that round is a
  change to every flow, and gains the component nothing it cannot have here.

**Two devices of one type:**
- **In Java,** each has its own `IO_`, `HAS_` and `INT_` constants by its name in the
  design. The driver's `getInstance()` stays the one for the first, and
  `getInstance(Const.IO_LEDS)` gives another.
- **On the top,** a device that is alone of its type keeps today's port names, so no
  design's RTL changes. With two, one keeps them, and the other's carry its name.
- A port name asked for twice is refused, where the second was dropped.

**Order:** two GPIOs first, since that needs no other repository; then the JopSim
models; then `components/`; then the component itself, on a board.

### Part 1 — two devices of one type, and JopSim's models (2026-12-26)

**A design may hold several devices of a RegIf type.** The preset
`ep4cgx150TwoGpio` has a GPIO on the DB_FPGA V4's display and one, `leds`, on its five
LEDs. One of them carries the type's names, and any other its own: `leds_0`,
`IO_LEDS`, `INT_LEDS`, `LEDS_OUT_PINS_MASK`. One driver class serves both,
`Gpio.getInstance(Const.IO_LEDS)`, with a handle for each.

**The other types stay at one a core,** and a second is refused when the design is
made. Until now `Const.java` alone refused it, after the RTL.

**Two silent faults, both found by the test:**
- **Two devices, one set of ports.** The top made `gpio_0` once and dropped the second
  device's, while the constraints bound the name to both devices' balls. The top and the
  constraints now take their names from one function (`DeviceTypes.portRequests`), and a
  port asked for twice is refused.
- **A renamed port.** SpinalHDL called the second GPIO's module `Gpio_1`, took that for
  the port `gpio_1`, letter case aside, and renamed the port `gpio_1_1`. The pin's
  constraint would have named no port. The module is now named by its width, and a last
  phase of every build refuses a device port that came out under another name.

**JopSim knows no device by name.** A model implements `SimDevice`, a device type names
its own, and the build writes `SimDevices.java` from the design. A RegIf device without
one reads 0, and JopSim says so once.

| Where | Result |
|---|---|
| `TwoGpioTest`, JopSim and the RTL | the same lines, 9 checks |
| the EP4CGX150, 80 MHz, +0.085 ns | `TwoGpioTest` 5 of 5, `GpioTest`, DoAll |
| the 63 designs from before the GPIO | RTL identical |
| `ep4cgx150Gpio` | the same but for the module's name, and the signals' with it |
| every JopSim differential of CI, run locally | pass |

**Proved red:** with the module's name and the last phase taken out, three tests; with
the second object built in the first one's handle, 8 of `TwoGpioTest`'s 9 checks.

### Parts 2 and 3 — `components/`, and SHA-256 from its own repository (2026-12-26)

**A component is plugged in by a link in `components/`,** and every ordinary command
sees it: sbt compiles its Scala, a preset is found in it, JopSim takes its model, an
application is built from it, and a board flow builds and programs its design.
`components/README.md` says what one holds. With the folder empty nothing differs.

- **A preset names the type by its Scala object,** `type = "sha256.Sha256Type"`. A name
  nobody has is refused with what is plugged in.
- **It is an input like any other:** a changed component rebuilds `Const.java`,
  `jopsim.jar`, the RTL and the unit descriptor, and `hw_verify` refuses an application
  older than the component's Java.
- **`examples/component`** is a complete one of four short files, a count of the ones
  in a word. CI plugs it in and compares JopSim with the RTL, so the route is tested
  with nothing fetched from outside.

**[`jop-sha256`](https://github.com/peteryates1/jop-sha256)** is the real one, published
the same day (the owner's choice): the unit on any `RegisterBus`,
a Java library that falls back to software, a simulator model, two applications and a
preset. No file of this repository names it but the guides' examples.

| Where | Result |
|---|---|
| its own tests | 8, against Java's SHA-256 on 151 lengths |
| `Sha256Test`, JopSim and the RTL | the same lines, 10 checks |
| the EP4CGX150, 80 MHz, +0.087 ns | `Sha256Test` 5 of 5, DoAll |
| 64 KB there | 19.5 ms, against 399 ms in software: 20 times as fast |
| the same, from bytes | 120 ms against 450 ms: JOP's time goes into making words |

The unit is 1,775 logic elements, no block RAM.

**Its own tests found one fault in it:** RegIf's write pulse is a cycle after the write,
so on a bus that writes in consecutive cycles the message's first word met START and
was lost. START now acts in the write's own cycle.

**Proved red:** each make file's lines taken out, one file at a time; the START fault.

**With this step 3.8 is done.** Not covered: a component cannot bring a board, and one
that writes memory waits for [item 221](../current-status.md#item-221). **Next:** 3.9,
tested combinations declared, the last step of this item.

## Step 3.9 — tested combinations, declared (design, 2026-12-26)

**What CI runs today,** computed from the presets and the suites:

| | |
|---|---|
| ways to choose how the 32 configurable bytecodes are done, one at a time | 68, and CI's DoAll suites execute all 68 |
| different sets of those choices in the 58 presets | 9 |
| sets that a CI suite runs whole | 3: every default, every microcode fallback, everything in hardware |
| presets whose set is one of those | 14 of 58 |

So each choice is tested, and most combinations are not. **The most used one has never
run DoAll in CI:** `idiv` and `irem` in hardware and the rest at its default, which 29
presets have, `ep4cgx150Serial` among them. Boards have run it often, by hand.
Item 22's `lmul` fault was of this kind: each choice right, the pair wrong.

**With the core's other options** (the DSP multiplier, the stack cache, the method cache's
size, the object and array caches) the 58 presets come to **16 different cores.** That is
few enough to run them all: DoAll on one takes 2 minutes 13 seconds here.

**The proposal:**
- **A file, `tested.toml`, names the cores a build may be,** each with its options and the
  preset that is its example. It starts with the 16.
- **CI runs DoAll on every one,** each with its own image, as a matrix read from the
  file, at night. A new core in the file is tested by being there.
- **Every build says which it is:** the summary has a line, `Core: tested, "div"`, or
  `Core: NOT among the tested ones: closest "div", differs in fmul`. A preset whose core
  is not in the file fails a test, so what this repository ships is always covered.
- **Not in the set, and said so in the file:** boards, clocks, core counts and devices.
  Those are a board's to test, and `hw_verify` records them.

**Order:** the file and the test that holds the presets to it; the simulation taking any
of them, the stack cache's harness included; the line in the summary; the CI job.

### Done (2026-12-26)

**The owner chose** all the cores, every night, and a build that says so rather than one
that refuses.

**The count is 18, not 16.** The design left out the card table, which decides which
collector runs. Counted with it, CI had run one of the 18 whole, `default-classic-gc`:
its fallback and all-hardware suites have no card table, and no preset has their cores.

**All 18 pass DoAll on the RTL, 73 of 73,** each with its own preset's image. No fault was
in the untested combinations. What the options are worth, in the suite's cycles (from
block RAM, so not a board's time):

| Core | Million cycles |
|---|---|
| `default`, `default-classic-gc` | 45.3, 45.2 |
| `div`, with or without the stack cache, the caches, `fcmp` | 44.5 to 44.6 |
| `int`, `int-dsp`, `int-dsp-stack-cache` | 32.9, 32.6, 32.5 |
| `float`, `float-stack-cache` | 31.8 |
| `microcode` | 26.3 |
| `long-stack-cache` | 16.0 |
| `no-double`, and with the stack cache | 13.1, 13.0 |
| `all`, `all-stack-cache` | 6.4, 6.3 |

- **`tested.toml`** names each core by a preset that has it, and says what a run does not
  cover: the memory, the clock, more than one core, the devices, the boot microcode.
- **`JopTestedCoreSim`** takes any of them, and refuses to run if the core it made is not
  the one listed.
- **The summary's line** is about the core as built, so a board's rule or a switch that
  changes it shows: `wukongDdr3Smp cores=8` has a method cache no tested core has.
- **CI's `tested-cores` job** takes its matrix from the file, at night and by hand.

**Proved red:** a core taken off the list, naming the preset that has it; and the
remainder's sign taken from the divisor, `int-dsp`: 72 of 73, `IntArithmetic failed!`.
