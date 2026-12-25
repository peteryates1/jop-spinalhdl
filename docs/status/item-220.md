# Item 220 — Platform plan step 3: devices and configuration as data

Journal split out of `docs/current-status.md` on 2026-12-25.
Summary and current state: [item 220](../current-status.md#item-220).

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
7. **Tested combinations, declared** (items 18-20): free composition makes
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
