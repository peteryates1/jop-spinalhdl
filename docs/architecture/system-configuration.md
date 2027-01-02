# JOP System Configuration Reference

What a JOP design is made of, and every parameter it has. How to build one is in
[Building JOP](../build-structure.md); what a parameter costs and buys is in the
[tuning guide](tuning-guide.md).

`make check-build` compares the tables on this page with the code and with `presets/`
([item 234](../current-status.md#item-234)), so a default given here is the default.

## Where a configuration comes from

A design is a **preset**, a data file `presets/<assembly>/<name>.toml`, with **switches**
that vary it:

```bash
sbt "runMain jop.system.JopTopVerilog ep4cgx150Smp cores=4 mhz=60"
```

- `presets/<assembly>/<name>.toml` says what is built: cores, memory, clock, devices. Each
  field has the name of a parameter below, and one left out has its default.
- `boards/assemblies/<assembly>.toml` says which boards are plugged together, and
  `boards/<board>.toml` a board's parts, pins and clocks
  ([format](../../boards/README.md)).
- `ConfigToml` reads the files into the Scala classes below. `JopTop`, the one top level
  for every board, is built from them.

```
JopConfig                    # a whole design
├── assembly                 # the boards plugged together, and through them the FPGA
├── systems                  # usually one; two in the Wukong's dual designs
│   └── JopSystem
│       ├── memory           # a memory's role ("sdr", "ddr2", "ddr3") or part, or "bram"
│       ├── bootMode         # Serial, Flash or Simulation
│       ├── clkFreq, plls    # the clock, and the PLL that makes it
│       ├── cpuCnt           # cores
│       ├── coreConfig       # a JopCoreConfig, for every core
│       ├── perCoreConfigs   # or one for each core
│       └── devices          # core 0 gets them
└── migProfile               # DDR3's clock on Xilinx
```

**The build has the last word on some memory fields** (`JopConfig.builtCoreConfig`). For
DDR2 and DDR3 it takes `mainMemSize` and `addressWidth` from the memory on the board. For
every memory it sets `burstLen`, `registerCmdReady` and whether there is a stack cache.

The top level's name comes from the board, the memory and whether there are several cores
(`JopConfig.entityName`), so several presets share one. Their files do not collide: each
configuration has its own folder in `build/`.

## The presets

Every one there is. The clock and the cores are the file's own; `mhz=` and `cores=` change
them. *On its board* is the program that last passed there, in a build that met its timing, and
when: `DoAll` is every test of the JVM, `SmpGcTest` the collector on several cores. `no`: no such
run is on record since the design last had a fault, and it may well work. `jop presets --about`
prints this table, and Eclipse shows it.

#### A-E115FB

| Preset | Memory | MHz | Cores | On its board | What it is |
|---|---|---|---|---|---|
| `ae115fbDdr2` | ddr2 | 75 | 1 | DoAll, 2026-12-30 | The A-E115FB with 1 GB of DDR2; the PHY makes the 75 MHz |
| `ae115fbDdr2Eth` | ddr2 | 75 | 1 | DoAll, 2026-12-25 | The same with Ethernet at 1 Gb/s (GMII) |
| `ae115fbDdr2Smp` | ddr2 | 75 | 2 | DoAll, 2026-12-06 | Several cores |
| `ae115fbDdr2SmpMshr` | ddr2 | 75 | 2 | SmpGcTest, 2026-10-12 | Several cores, and several L2 misses in flight |

#### Alchitry Au V2

| Preset | Memory | MHz | Cores | On its board | What it is |
|---|---|---|---|---|---|
| `auSerial` | ddr3 | 100 | 1 | DoAll, 2026-12-30 | The Alchitry Au V2, with a 4 KB L2 (64 sets) to fit its XC7A35T |

#### Colorlight i5 on its ext board

| Preset | Memory | MHz | Cores | On its board | What it is |
|---|---|---|---|---|---|
| `colorlightI5Sdram` | sdr | 40 | 1 | DoAll, 2026-09-14 | The Colorlight i5 on its ext board: **the board to start with** |
| `colorlightI5Bram` | bram | 40 | 1 | no | The same with its program in 64 KB of block RAM |

#### Colorlight i5 on the fpga-db-colorlight-i5

| Preset | Memory | MHz | Cores | On its board | What it is |
|---|---|---|---|---|---|
| `colorlightDbI5Sdram` | sdr | 40 | 1 | DoAll, 2026-12-30 | The i5 on the fpga-db-colorlight-i5 base board |
| `colorlightDbI5Eth` | sdr | 40 | 1 | DoAll, 2026-12-25 | The same with Ethernet at 100 Mb/s (RGMII) |

#### Colorlight i9+ on the fpga-db-colorlight-i5

| Preset | Memory | MHz | Cores | On its board | What it is |
|---|---|---|---|---|---|
| `colorlightDbI9PlusSdram` | sdr | 50 | 1 | DoAll, 2026-12-30 | The Colorlight i9+ on that base board |
| `colorlightDbI9PlusEth` | sdr | 50 | 1 | DoAll, 2026-12-25 | The same with Ethernet at 100 Mb/s (RGMII) |
| `colorlightDbI9PlusEth1000` | sdr | 50 | 1 | NetTest, 2026-12-25 | The same with Ethernet at 1 Gb/s (RGMII) |

#### Trenz CYC5000

| Preset | Memory | MHz | Cores | On its board | What it is |
|---|---|---|---|---|---|
| `cyc5000Serial` | sdr | 80 | 1 | DoAll, 2027-01-02 | The Trenz CYC5000 |
| `cyc5000Smp` | sdr | 80 | 2 | SmpGcTest, 2027-01-02 | Two cores: the first with every cache, the others without the object and array caches, to fit |

#### Arrow MAX1000

| Preset | Memory | MHz | Cores | On its board | What it is |
|---|---|---|---|---|---|
| `max1000Small` | sdr | 70 | 1 | DoAll, 2027-01-02 | The one that fits: no object or array cache, 32 blocks of method cache ([what each step saves](../status/max1000-fit.md)) |
| `max1000Sdram` | sdr | 80 | 1 | does not fit | The same with every option at its default: 133 % of the part |

#### QMTECH EP4CGX150 with the DB_FPGA V4 (the primary board)

| Preset | Memory | MHz | Cores | On its board | What it is |
|---|---|---|---|---|---|
| `ep4cgx150Serial` | sdr | 80 | 1 | DoAll, 2026-12-29 | The primary board, one core |
| `ep4cgx150Smp` | sdr | 80 | 2 | SmpGcTest, 2026-11-12 | Several cores: 4 at `mhz=60`, 8 at `mhz=50`, 12 at `mhz=36 mcache=14/5` |
| `ep4cgx150DbFull` | sdr | 80 | 1 | DoAll, 2026-12-28 | With the DB_FPGA V4: Ethernet at 100 Mb/s (MII), VGA text, SD card |
| `ep4cgx150DbVgaDma` | sdr | 80 | 1 | no | With VGA from a frame buffer |
| `ep4cgx150Gpio` | sdr | 80 | 1 | DoAll, 2026-12-26 | With a GPIO on the DB_FPGA V4's seven-segment display |
| `ep4cgx150TwoGpio` | sdr | 80 | 1 | DoAll, 2026-12-27 | With a second GPIO on its LEDs |
| `ep4cgx150HwMath` | sdr | 80 | 1 | no | `imul` in hardware as well as `idiv` and `irem` |
| `ep4cgx150HwFloat` | sdr | 80 | 1 | no | Float in hardware |
| `ep4cgx150McFallback` | sdr | 80 | 1 | no | Every bytecode that has a microcode handler uses it: coverage |
| `ep4cgx150NoCache` | sdr | 80 | 1 | no | Without the object and array caches: a measurement |
| `minimum` | sdr | 80 | 1 | no | No compute units: the smallest |
| `ep4cgx150Bram` | bram | 50 | 1 | no | 512 KB of block RAM with the program in the bitstream |
| `ep4cgx150BramGc` | bram | 60 | 1 | no | The same with 128 KB, for the collector |
| `ep4cgx150BramSerial` | bram | 60 | 1 | GcTenureDrift, 2026-12-18 | 128 KB of block RAM, the program over the serial port |
| `ep4cgx150BramSmp` | bram | 60 | 4 | SmpGcTest, 2026-08-13 | The same with several cores |

#### QMTECH EP4CGX150 with the DB_FPGA V5

| Preset | Memory | MHz | Cores | On its board | What it is |
|---|---|---|---|---|---|
| `ep4cgx150DbV5Mii` | sdr | 80 | 1 | NetTest, 2026-10-12 | On the DB_FPGA V5: Ethernet at 100 Mb/s (MII), VGA text, SD card |
| `ep4cgx150DbV5Eth` | sdr | 80 | 1 | no | The same at 1 Gb/s (GMII), which loses frames ([item 166](../current-status.md#item-166)) |

#### QMTECH XC7A100T with the DB_FPGA V5

| Preset | Memory | MHz | Cores | On its board | What it is |
|---|---|---|---|---|---|
| `xc7a100tDbSerial` | ddr3 | 100 | 1 | DoAll, 2026-12-30 | The XC7A100T with the DB_FPGA V5 |
| `xc7a100tDbMii` | ddr3 | 100 | 1 | DoAll, 2026-11-10 | The same with Ethernet at 100 Mb/s (MII) |
| `xc7a100tDbEth` | ddr3 | 100 | 1 | DoAll, 2026-12-27 | The same at 1 Gb/s (GMII), which loses frames ([item 170](../current-status.md#item-170)) |
| `xc7a100tDbFull` | ddr3 | 100 | 1 | DoAll, 2026-12-13 | Every compute unit, Ethernet at 100 Mb/s, VGA text, SD card |
| `xc7a100tDbSmp` | ddr3 | 100 | 2 | no | Several cores |

#### QMTECH XC7K325T development board

| Preset | Memory | MHz | Cores | On its board | What it is |
|---|---|---|---|---|---|
| `xc7k325tDdr3` | ddr3 | 100 | 1 | DoAll, 2026-12-30 | The XC7K325T development board (Kintex-7) |
| `xc7k325tSmp` | ddr3 | 100 | 2 | DoAll, 2026-12-30 | The same with several cores, every compute unit in each |

#### QMTECH Wukong V3

| Preset | Memory | MHz | Cores | On its board | What it is |
|---|---|---|---|---|---|
| `wukongDdr3` | ddr3 | 100 | 1 | DoAll, 2026-12-30 | The Wukong on its DDR3 |
| `wukongFull` | ddr3 | 100 | 1 | DoAll, 2026-12-25 | Every compute unit, Ethernet at 1 Gb/s, SD card; the console at 1 Mbaud |
| `wukongDdr3AllCu` | ddr3 | 100 | 1 | DoAll, 2026-08-08 | Every compute unit, no Ethernet or SD card |
| `wukongDdr3DspMul` | ddr3 | 100 | 1 | DoAll, 2026-08-08 | `imul` in DSP blocks, alone |
| `wukongDdr3Fcu` | ddr3 | 100 | 1 | DoAll, 2026-08-08 | Float in hardware, alone |
| `wukongDdr3Lcu` | ddr3 | 100 | 1 | DoAll, 2026-08-08 | Long in hardware, alone |
| `wukongNoDcu` | ddr3 | 100 | 1 | DoAll, 2026-08-08 | Every compute unit but the one for double |
| `wukongSmp` | ddr3 | 100 | 2 | DoAll, 2026-12-07 | Several cores, every compute unit but the one for double, a 32 KB method cache |
| `wukongDdr3Smp` | ddr3 | 100 | 4 | DoAll, 2026-12-25 | Several cores as in `wukongDdr3` |
| `wukongDdr3SmpMshr` | ddr3 | 100 | 4 | SmpGcTest, 2026-12-14 | The same with several L2 misses in flight |
| `wukongFullSmp` | ddr3 | 100 | 2 | DoAll, 2026-08-08 | `wukongFull` with several cores |
| `wukongSmpMinimal` | ddr3 | 100 | 2 | SmpCacheTest, 2026-08-08 | Several cores without compute units |
| `wukongAuMatch` | ddr3 | 100 | 1 | no | `auSerial`'s design on the larger part: a measurement |
| `wukongSdram` | sdr | 100 | 1 | DoAll, 2026-12-29 | The Wukong on its SDR SDRAM |
| `wukongSdrAllCu` | sdr | 100 | 1 | DoAll, 2026-12-27 | Every compute unit, no Ethernet or SD card |
| `wukongSdrFull` | sdr | 100 | 1 | no | Every compute unit, Ethernet, SD card |
| `wukongSdrSmp` | sdr | 100 | 4 | DoAll, 2026-12-28 | Several cores |
| `wukongSdrSmpSim` | sdr | 100 | 2 | simulation | The same with a small heap, for simulation |
| `wukongBram` | bram | 100 | 1 | HelloWorld, 2026-12-14 | Block RAM, the program in the bitstream; `JopTopBramSim` builds it |

#### QMTECH Wukong V3, two systems in one design

| Preset | Memory | MHz | Cores | On its board | What it is |
|---|---|---|---|---|---|
| `wukongDualIndependent` | ddr3 + sdr | 100 + 100 | 1 + 1 | DoAll, 2026-08-08 | Two systems of one core, alike but for their memory: a measurement |
| `wukongDualSmp` | ddr3 + sdr | 100 + 100 | 2 + 2 | no | Two systems of several cores |


**Which cores are tested.** `tested.toml` names 18 cores, each by a preset that has it,
and CI runs DoAll on every one, every night. A build's summary has a line for it:

```
  Core:        tested, "div": idiv and irem in hardware: what most presets use
  Core:        NOT among the tested ones (tested.toml). Closest is "div"; here fmul is hardware, not java
```

A core that is not there still builds. To test one, add it to the file and run
`.github/scripts/run-tested-core.sh <name>` (about three minutes). A new preset whose
core is not there fails `TestedCoresTest`.


## Switches

They go after the preset's name, in any order. A bare number is refused: `ep4cgx150Smp 8 50`
was the old form, and is now `ep4cgx150Smp cores=8 mhz=50`.

| Switch | What it does |
|---|---|
| `cores=<n>` | The number of cores, 1 to 16 |
| `mhz=<n>` | The clock, with its PLL. Not for a DDR2 or DDR3 system, whose memory sets the clock |
| `mig=<profile>` | DDR3 on Xilinx: the memory's clock, and the system's from it. Only a preset that names a `migProfile` takes it: `wukongDdr3Smp`, `wukongDdr3SmpMshr` and the two dual ones |
| `mshrs=<n>` | L2 misses in flight, a power of two (`l2MshrCount`). Refused by a design with no DRAM L2 |
| `mem=<bytes>` | The size of main memory (`mainMemSize`) |
| `cmpsync` | One lock for all objects in place of one for each (`useCmpSync`) |
| `with=<device>:<preset>,…` | A device as another preset for the same board has it, with its clocks; `with=<device>:no` takes one out. For instance `ep4cgx150Serial with=eth:ep4cgx150DbFull` |
| `perf` | The counters of memory stalls (`hasPerfCounters`) |
| `uart=<part>` | The console on another connector; `uart=<system>:<part>` in a dual design |
| `mcache=<jpcWidth>/<blockBits>` | The method cache's shape, for instance `mcache=14/5` |
| `l2sets=<n>` | The DRAM L2's sets, a power of two (`l2SetCount`). DDR3 and DDR2; refused by a design with neither |
| `bc=<name>:<how>,…` | How a bytecode or a group is done, for instance `bc=float:hw`; see [Bytecodes](#bytecodes) |
| `methodmax=<bytes>` | The largest method the linker accepts, for an image that also runs on a smaller method cache |
| `baud=<n>` | The console's rate, 2,000,000 if the preset does not say |
| `stack=<words>` | The on-chip stack, a power of two from 256 (`ramWidth`) |
| `stackcache=<words>` | A stack cache, and the size of the stack behind it, a power of two from 1,024 |
| `debug` | What `jop debug` needs on a board; `debug=<n>` for `n` breakpoints instead of 8. **`debug=<part>`** gives the debugger the board's second serial line, for instance `debug=PICO_UART0`; without a part it shares the console's |
| `xadc` | The FPGA's temperature and supply voltages, as a device: a Xilinx 7-series board with one system |
| `leds` | The board's LEDs that the design does not use itself, as the device `Leds`; [which](../programmers-guide.md#leds-and-buttons). Refused where there are none |
| `buttons` | The board's buttons but the reset, as the device `Buttons`. Refused where there are none |

## Memory Layout

### Physical Address Space

JOP uses a 32-bit address space partitioned by the top 2 bits:

| Bits [31:30] | Range | Use |
|:---:|---|---|
| `00` | `0x00000000`–`0x3FFFFFFF` | Main memory (BRAM / SDRAM / DDR3) |
| `01` | `0x40000000`–`0x7FFFFFFF` | Reserved |
| `10` | `0x80000000`–`0xBFFFFFFF` | Scratchpad RAM (4KB) |
| `11` | `0xC0000000`–`0xFFFFFFFF` | I/O space |

### Main Memory Map

Without stack cache (`useStackCache = false`):

```
Word Address
0x000000  ┌──────────────────┐
          │   .jop program   │  Code, class data, constants
          │                  │
appEnd    ├──────────────────┤
          │  Handle area     │  handle_cnt * 8 words
          ├──────────────────┤
          │     Heap         │  Object/array data (GC managed)
          │  (grows up →)    │
mem_size  └──────────────────┘
```

With stack cache and per-core stack regions (`stackRegionWordsPerCore > 0`):

```
Word Address
0x000000  ┌──────────────────┐
          │   .jop program   │  Code, class data, constants
          │                  │
appEnd    ├──────────────────┤
          │   Handle area    │  handle_cnt * 8 words
          ├──────────────────┤
          │       Heap       │  Object/array data (GC managed)
          │   (grows up →)   │
memEnd    ├──────────────────┤  memEnd = memWords - cpuCnt * stackRegion
          │  Core N-1 stack  │  Highest-numbered core (lowest address)
          ├──────────────────┤
          │       ...        │
          ├──────────────────┤
          │  Core 1 stack    │
          ├──────────────────┤
          │  Core 0 stack    │  Core 0 at highest address
memWords  └──────────────────┘  Top of physical memory
```

The Java runtime reads `IO_MEM_SIZE` (Sys register 14) to determine `memEnd`.
When `IO_MEM_SIZE` returns 0, `Startup` falls back to `appEnd + 262144`, 1 MB of
heap past the image. JopSim answers the register too, with the end of its own
memory, since 2026-11-11 ([item 154](../current-status.md#item-154)).

### Stack Cache Spill Addressing

Each core's stack spill region starts at `spillBaseAddr` and grows upward:

```
spillBaseAddr = memWords - (cpuId + 1) * stackRegionWordsPerCore
```

Within the region, bank data is written at offset `(bankBase - scratchSize)` words
from `spillBaseAddr`. The 3-bank rotating cache spills/fills individual 192-word
banks via DMA as the virtual stack pointer crosses bank boundaries.

## JopCoreConfig

One core. Defined in `jop/config/JopCoreConfig.scala`.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `dataWidth` | Int | 32 | Data path width (fixed) |
| `pcWidth` | Int | 12 | Microcode address width: 4,096 instructions (fixed) |
| `instrWidth` | Int | 10 | Microcode instruction width (fixed) |
| `jpcWidth` | Int | 13 | log2 of the method cache's bytes: 8 KB. Costs block RAM |
| `ramWidth` | Int | 9 | log2 of the on-chip stack's words: 512, of which 64 are the core's own. 8 until 2026-12-06 ([item 197](../current-status.md#item-197)) |
| `stackOverflowMarginOverride` | Option[Int] | None | Words kept free above the stack for the overflow handler: 96, or 16 with a 256-word stack |
| `blockBits` | Int | 6 | log2 of the method cache's blocks: 64, of 32 words. How many methods fit; costs LUTs |
| `fixedMethodCache` | Boolean | false | The shape was chosen (`mcache=`), so a board's rule for many cores leaves it alone |
| `methodMaxSizeOverride` | Option[Int] | None | A lower limit for a method's size than the cache's |
| `memConfig` | JopMemoryConfig | its defaults | Memory: [below](#jopmemoryconfig) |
| `supersetJumpTable` | JumpTableInitData | simulation | The jump table before `bytecodes` is applied to it; the boot mode's in a build |
| `cpuId` | Int | 0 | This core's number; `JopCluster` sets it |
| `cpuCnt` | Int | 1 | How many cores there are; `JopCluster` sets it |
| `clkFreq` | HertzNumber | 100 MHz | The clock, which the microsecond counter divides; `JopTop` sets it |
| `useCmpSync` | Boolean | false | One lock for all objects (`CmpSync`). If not, each object has its own (`Ihlu`) |
| `useStackCache` | Boolean | false | Ask for a stack cache; [below](#stackcacheconfig) says who gets one |
| `spillBaseAddrOverride` | Option[Int] | None | Where the stack cache's memory is, for a test bench |
| `spillWordsOverride` | Option[Int] | None | How much of it there is |
| `useDspMul` | Boolean | false | `imul` in DSP blocks, if it is in hardware |
| `useSyncRam` | Option[Boolean] | None | How the stack RAM is read; the build takes synchronous |
| `memoryStyle` | Option[MemoryStyle] | None | How memories are described; the build takes Altera's LPM blocks on Altera, plain ones elsewhere |
| `devices` | Map[String, DeviceInstance] | empty | This core's own [devices](#device-configuration). Core 0 without any gets the system's |
| `ioBases` | Map[String, Int] | empty | Where the devices' registers are; the build sets it |
| `bytecodes` | Map[String, String] | empty | How bytecodes are done: [next](#bytecodes) |
| `debug` | Option[DebugConfig] | None | What a Java debugger needs: [below](#debugconfig) |

## Bytecodes

Each of these can be done in more than one way: `java`, a method of the runtime;
`microcode` (`mc`); or `hardware` (`hw`), a compute unit. `bytecodes` maps a name, a group
or `"*"` to one of them; a name counts before its group, and a group before `"*"`:

```toml
bytecodes = { idiv = "hw", irem = "hw", float = "hw" }
```

A way the table does not give is refused, because nothing does it. The compute units a
core has follow from this map: one for each group with something in hardware.

| Bytecode | Group | Default | It can be | |
|---|---|---|---|---|
| `imul` | int | microcode | microcode, hardware | Multiply. Microcode takes about 775 cycles, hardware about 24, or 2 in DSP blocks (`useDspMul`) |
| `idiv` | int | java | java, hardware | Divide. Java takes about 1,300 cycles, hardware about 36 |
| `irem` | int | java | java, hardware | Remainder. As `idiv` |
| `fadd` | float | java | java, hardware | Add |
| `fsub` | float | java | java, hardware | Subtract |
| `fmul` | float | java | java, hardware | Multiply |
| `fdiv` | float | java | java, hardware | Divide |
| `fneg` | float | java | java, microcode, hardware | Microcode turns the sign bit round and needs no unit |
| `i2f` | float | java | java, hardware | int to float |
| `f2i` | float | java | java, hardware | float to int |
| `fcmpl` | float | java | java, microcode, hardware | Compare, NaN gives -1 |
| `fcmpg` | float | java | java, microcode, hardware | Compare, NaN gives 1 |
| `frem` | float | java | java | Remainder |
| `l2f` | float | java | java | long to float |
| `f2l` | float | java | java | float to long |
| `ladd` | long | microcode | microcode, hardware | Add |
| `lsub` | long | microcode | microcode, hardware | Subtract |
| `lmul` | long | java | java, microcode, hardware | Multiply. Microcode needs `imul` in hardware |
| `lneg` | long | microcode | microcode, hardware | Negate |
| `lshl` | long | microcode | microcode, hardware | Shift left |
| `lshr` | long | microcode | microcode, hardware | Shift right, signed |
| `lushr` | long | microcode | microcode, hardware | Shift right, unsigned |
| `lcmp` | long | microcode | microcode, hardware | Compare |
| `dadd` | double | java | java, hardware | Add |
| `dsub` | double | java | java, hardware | Subtract |
| `dmul` | double | java | java, hardware | Multiply |
| `ddiv` | double | java | java, hardware | Divide |
| `i2d` | double | java | java, hardware | int to double |
| `d2i` | double | java | java, hardware | double to int |
| `l2d` | double | java | java, hardware | long to double |
| `d2l` | double | java | java, hardware | double to long |
| `f2d` | double | java | java, hardware | float to double |
| `d2f` | double | java | java, hardware | double to float |
| `dcmpl` | double | java | java, hardware | Compare, NaN gives -1 |
| `dcmpg` | double | java | java, hardware | Compare, NaN gives 1 |
| `drem` | double | java | java | Remainder |

The microcode ROM holds every handler, once for each boot mode. `resolveJumpTable` points
each bytecode at the one chosen, so a configuration does not change the ROM.

## JopMemoryConfig

A core's memory. Defined in `jop/memory/JopMemoryConfig.scala`.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `dataWidth` | Int | 32 | Data path width (fixed) |
| `addressWidth` | Int | 24 | Address width: log2 of the memory's words, and 2 bits for the kind of address |
| `mainMemSize` | BigInt | 8 MB | Main memory. Of an SDR SDRAM that is larger, only this much is used |
| `scratchSize` | BigInt | 4 KB | Scratchpad RAM |
| `burstLen` | Int | 0 | Words in a burst: 4 with several cores on SDR, 0 (single words) otherwise; the build sets it |
| `stackBurstLen` | Option[Int] | None | Words in a burst of the stack cache's page transfers, both ways. None is 8 where a design has a stack cache; 0 is a word at a time |
| `useOcache` | Boolean | true | The object cache |
| `ocacheWayBits` | Int | 4 | log2 of its entries: 16 |
| `ocacheIndexBits` | Int | 4 | log2 of the fields in one: 16 |
| `ocacheMaxIndexBits` | Int | 8 | log2 of the fields an object may have |
| `useAcache` | Boolean | true | The array cache |
| `acacheWayBits` | Int | 4 | log2 of its entries: 16 |
| `acacheFieldBits` | Int | 2 | log2 of the elements in one: 4 |
| `acacheMaxIndexBits` | Int | 24 | log2 of the elements an array may have |
| `ocacheInvalOnStidx` | Boolean | true | Empty the object cache at `stidx`, which keeps its worst case easy to bound |
| `acacheInvalOnStidx` | Boolean | true | The same for the array cache |
| `stackRegionWordsPerCore` | Int | 0 | Main memory behind a stack cache, for each core; 8,192 if there is a cache and this is 0 |
| `hasBackendFill` | Boolean | false | The memory controller can clear a block by itself, which the collector uses |
| `hasCardTable` | Boolean | false | The card table. Without it the collector is not generational |
| `hasPerfCounters` | Boolean | false | Counters of memory stalls |
| `cardTableBudgetBytes` | Int | 0 | Block RAM for the card table; the size of a card follows |
| `l2SetCount` | Option[Int] | None | Sets of the L2 in front of DDR3 or DDR2, of 4 lines each. None is 32 KB: 512 sets on DDR3 (16-byte lines), 256 on DDR2 (32-byte lines) |
| `broadcastStores` | Boolean | false | Show this core's writes to the others' caches though it has none; `JopCluster` sets it |
| `registerCmdReady` | Boolean | false | A register between a core and the arbiter, for timing; the build sets it |
| `l2MshrCount` | Int | 1 | L2 misses in flight, a power of two |

Every preset has the card table but `colorlightI5Bram`, `max1000Sdram` and `minimum`.

## StackCacheConfig

A stack larger than the chip has room for: three banks of the on-chip stack, moved to and
from main memory as the stack grows and shrinks ([design](stack-cache.md)). Defined in
`jop/pipeline/StackStage.scala`; the core's configuration fills it in.

**Who has one** (`JopConfig.effectiveUseStackCache`):

| Memory | One core | Several cores |
|---|---|---|
| DDR3 | always | never |
| DDR2 | if asked, with `stackcache=` | never |
| SDR | on the Wukong and the i9+ always, elsewhere if asked | the same |
| Block RAM | never | never |

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `numBanks` | Int | 3 | Banks (fixed) |
| `bankSize` | Int | 192 | Words in a bank |
| `scratchSize` | Int | 64 | The core's own words, which stay on the chip (fixed) |
| `virtualSpWidth` | Int | 16 | Stack pointer width; more if the stack needs it |
| `spillBaseAddr` | Int | 0x780000 | Where this core's stack is in main memory; see [above](#stack-cache-spill-addressing) |
| `spillWords` | Int | 0 | How large it is, from `stackRegionWordsPerCore` |
| `burstLen` | Int | 4 | Words in a burst of a page transfer; the core's `stackBurstLen` |
| `wordAddrWidth` | Int | 24 | Address width in words |

## Device Configuration

A preset gives a system its devices by name, each with a type, and the part of the board
it uses:

```toml
[systems.devices.uart]
type = "uart"
part = "CP2102N"
```

Core 0 has them all, unless `perCoreConfigs` says otherwise. A new type of device is
described with SpinalHDL's RegIf, and gets its Java driver from that; `jop.io.Gpio` is the
one to copy, and `examples/component/` one from another repository
([components](../../components/README.md)).

### Available Device Types

| Device Type | BMB Component | Description |
|-------------|--------------|-------------|
| `uart` | Uart | FIFOs of 16 bytes for TX and 512 for RX |
| `ethernet` | Eth + Mdio | Ethernet MAC: MII, GMII (`gmii`) or RGMII (`rgmii`, `gigabit`) |
| `sdspi` | SdSpi | SD card via SPI mode |
| `sdnative` | SdNative | SD card native 4-bit mode |
| `vgadma` | VgaBmbDma | VGA framebuffer with DMA |
| `vgatext` | VgaText | VGA text-mode controller |
| `cfgflash` | BmbCfgFlash | SPI config flash (W25Q128/SST26) |
| `gpio` | Gpio | 1-32 pins, each an input or an output (`width`) |
| `xadc` | Xadc | The FPGA's temperature and supply voltages (Xilinx 7-series) |
| `leds` | Leds | The board's lights that the design leaves (`count`, `ownPins`, which the switch `leds` sets) |
| `buttons` | Buttons | The board's buttons, looked at once in 10 ms (`count`, `settleMicros`) |

### I/O Address Map

Addresses are dynamically allocated by `IoAddressAllocator`, in two places
(status item 220, step 3.4).

**The core's page,** word addresses -256..-1, written here as their low byte:

| ioAddr Range | Peripheral | Notes |
|:---:|---|---|
| `0xEE–0xEF` | Boot device (UART or cfgFlash) | Fixed |
| `0xF0–0xFF` | Sys (system registers) | Fixed |
| `0xEC–0xED` | Zero-fill DMA (memory controller) | Fixed |
| `0xE0–0xE7` | Card table | Fixed |
| `0x80–0x8F` | `IO_ABSENT`: every device the build lacks | Never allocated |
| `0x90–0xEB` | Other devices | Dynamically allocated, largest first, then by name |
| `0x00–0x7F` | `IO_ABSENT_WIDE`: a wide device the build lacks | Never allocated |

**The wide window,** word addresses -32768..-257 (`0x8000–0xFEFF`): every
device described with RegIf, packed from the top down, largest first, then by
name. The first is at -257 less its size. A device may have up to 128 words. The
addresses cost its driver nothing: a hardware object keeps the base in its
handle. A device here takes no room from the core's page and moves nothing in
it.

**A build decodes the wide window only if it has a device there**
(`JopCoreConfig.ioAddrBits`, `Const.IO_ADDR_BITS`): 16 address bits then, and 8
otherwise. With 8, an address in the window is an alias of one in the core's
page, so every core of a build has the same width, and no Java address points
into the window without a device.

The allocation runs ONCE per build, over every system's devices
(`JopConfig.ioAddressMap`, status item 122). Every core places its devices by
it (`JopCoreConfig.ioBases`) and `Const.java` is written from it, so the RTL
and the software cannot disagree; they used to run separately.


## DebugConfig

What a Java debugger needs in the hardware, which the switch `debug` sets. Defined in
`jop/debug/DebugConfig.scala`; [how it works](serial-remote-debug.md).

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `breakpoints` | Int | 8 | Breakpoints each core has, 1 to 8 |
| `console` | Boolean | true | It shares the console's UART; if not, the cluster has a port for it (simulation) |
| `microcode` | Boolean | false | Also what is for debugging the microcode |
| `part` | Option[String] | None | The board's device that is its own serial line, with `console` false |

## CacheConfig

The L2 in front of DDR2 and DDR3. Defined in `jop/ddr3/CacheConfig.scala`. `JopTop` fills
it in: `l2SetCount` sets, or if that is None as many as make 32 KB (512 on DDR3, 256 on
DDR2), and as many misses in flight as `l2MshrCount`.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `addrWidth` | Int | 28 | Address width in bits |
| `dataWidth` | Int | 128 | Line width in bits: 128 on DDR3, 256 on the A-E115FB's DDR2 |
| `setCount` | Int | 256 | Sets, a power of two |
| `wayCount` | Int | 4 | Ways: 1, 2 or 4 |
| `hasFill` | Boolean | false | It can clear a block of memory for the collector |
| `fillAddrWidth` | Int | 0 | Address width of that |
| `idWidth` | Int | 0 | Width of a request's tag; 0 allows one request at a time |
| `mshrCount` | Int | 1 | Misses in flight |
| `registerRequest` | Boolean | true | Hold a request in a register first, for timing |

## Sys I/O Register Map

The system device, sixteen addresses from `0xFFFFFFF0` (`IO_BASE + 0x70`). An address
reads one register and may write another.

| Addr | Read | | Write | |
|:---:|---|---|---|---|
| 0 | `IO_CNT` | Clock cycles | `IO_INT_ENA` | Interrupts on or off |
| 1 | `IO_US_CNT` | Microseconds | `IO_TIMER` | When the timer interrupts |
| 2 | `IO_INTNR` | The interrupt being taken | `IO_SWINT` | Raise an interrupt |
| 3 | `IO_GC_MUTATOR` | Cycles a core ran on in a collector's halt | `IO_WD` | Watchdog |
| 4 | `IO_EXCPT` | The exception's code | `IO_EXCPT` | Raise an exception |
| 5 | `IO_LOCK` | Bit 0: waiting for a lock; bit 1: no lock left | `IO_LOCK` | Take a lock |
| 6 | `IO_CPU_ID` | This core's number | `IO_UNLOCK` | Give a lock back |
| 7 | `IO_SIGNAL` | The start signal | `IO_SIGNAL` | Give it |
| 8 | `IO_GC_HALTED` | Every other core has stopped | `IO_INTMASK` | Which interrupts are taken |
| 9 | — | | `IO_INTCLEARALL` | Forget waiting interrupts |
| 10 | — | | — | |
| 11 | `IO_CPUCNT` | How many cores there are | — | |
| 12 | `IO_PERFCNT` | The chosen counter of memory stalls | `IO_PERFCNT` | Choose one, or clear them all (negative) |
| 13 | `IO_ROOT_DATA` | A word of another core's stack | `IO_GC_HALT` | Stop the other cores |
| 14 | `IO_MEM_SIZE` | Where usable memory ends, in words | `IO_ROOT_SEL` | Choose that word |
| 15 | `IO_FPU_CAP` | Bit 0: float in hardware | `IO_INT_HOLD` | Hold interrupts back |

## JopCluster

The cores, the arbiter and the locks. Defined in `jop/system/JopCluster.scala`; `JopTop`
makes one for each system.

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `cpuCnt` | Int | (required) | Cores, 1 to 16 |
| `baseConfig` | JopCoreConfig | (required) | The configuration of each, with its own `cpuId` |
| `romInit` | Option[Seq[BigInt]] | None | The microcode |
| `ramInit` | Option[Seq[BigInt]] | None | The stack RAM's first contents |
| `jbcInit` | Option[Seq[BigInt]] | None | The method cache's first contents |
| `ethTxCd` | Option[ClockDomain] | None | Ethernet's transmit clock |
| `ethRxCd` | Option[ClockDomain] | None | Ethernet's receive clock |
| `vgaCd` | Option[ClockDomain] | None | VGA's pixel clock |
| `separateStackDmaBus` | Boolean | false | The stack cache's own way to memory, for a test bench |
| `perCoreConfigs` | Option[Seq[JopCoreConfig]] | None | A configuration for each core |

- **One core** has the bus to itself. **Several** share it by a round-robin arbiter.
- Cores of one cluster share their memory configuration, but any may leave out its object
  and array caches.
- Core 0 starts the program; the others wait for `IO_SIGNAL`.

## In simulation

A test bench builds the same classes. `JopTopBramSim` builds the preset `wukongBram`
through `JopTop(simulation = true)`, which leaves out the PLL and the reset;
`JopCoreTestHarness` builds a core by itself, and `JopStackCacheTestHarness` one with a
stack cache.
