# Documentation

Every page in this folder, by what you may want it for. `make check-build` fails if a page
is missing here or listed as something it is not.

**New here?** Start with [Getting started](getting-started.md): from nothing to a Java
program of your own on JOP, in a simulator or on a board.

## Using JOP

| Page | What it tells you |
|------|-------------------|
| [Getting started](getting-started.md) | Build the platform, run a program, debug it |
| [A project, with `jop`](programmers-guide.md#a-project-for-a-design-of-this-repository) | Your own program for any preset: build, simulate, test, debug, load, run |
| [Getting started in Eclipse](getting-started-eclipse.md) | The same with the plugin, and a design of your own |
| [Java on JOP](java-on-jop.md) | What of Java 8 is there, and what behaves differently |
| [Programmer's guide](programmers-guide.md) | The devices, from Java |
| [Sample applications](sample-applications.md) | The programs that come with it |
| [What operations cost](architecture/software-cost-model.md) | Measured costs, for writing fast code |

### Devices

| Page | What it tells you |
|------|-------------------|
| [Networking](peripherals/networking.md) | The TCP/IP stack, the MAC, and Ethernet on each board |
| [FAT32](peripherals/fat32-filesystem.md) | Files on an SD card |
| [DB_FPGA Ethernet](peripherals/db-fpga-ethernet.md), [SD card](peripherals/db-fpga-sd-card.md), [VGA text](peripherals/db-fpga-vga-text.md), [VGA frame buffer](peripherals/db-fpga-vga-dma.md) | The devices of QMTECH's base board |
| [CH376T](peripherals/ch376t.md) | A USB and SD card chip: its commands, and what was learnt using it |

## Building a design

| Page | What it tells you |
|------|-------------------|
| [Building JOP](build-structure.md) | How a build is put together and what to type |
| [Configuration reference](architecture/system-configuration.md) | Every preset, switch and parameter |
| [Tuning guide](architecture/tuning-guide.md) | What each parameter costs and buys |
| [Measurement presets](measurement-presets.md) | Presets kept for comparisons |
| [Board instances](architecture/board-instances.md) | How the setup knows one board from another of its kind |
| [pico-dirtyJtag](pico-dirtyjtag-setup.md) | A Raspberry Pi Pico as a programmer |

### Boards

| Page | Board |
|------|-------|
| [QMTECH EP4CGX150](boards/qmtech-ep4cgx150-board.md) | Cyclone IV GX, SDR SDRAM |
| [QMTECH Wukong](boards/qmtech-wukong-board.md) | Artix-7, DDR3 and SDR SDRAM |
| [QMTECH XC7A100T](boards/qmtech-xc7a100t-board.md) | Artix-7, DDR3 |
| [QMTECH XC7K325T](boards/qmtech-xc7k325t-board.md) | Kintex-7, DDR3 |
| [A-E115FB](boards/ep4ce115-ddr2-board.md) | Cyclone IV E, 1 GB of DDR2 |
| [Colorlight i5](boards/colorlight-i5-bringup.md) | ECP5, SDR SDRAM, free tools |
| [QMTECH 10CL025](boards/qmtech-10cl025-board.md) | Cyclone 10 LP; no design uses it yet |
| [QMTECH DB_FPGA](boards/qmtech-db-fpga.md), [V4](boards/qmtech-db-fpga-v4.md), [V5](boards/qmtech-db-fpga-v5.md) | The base board of the QMTECH core boards |
| [Configuration flash](boards/config-flash.md) | Reaching the EP4CGX150's flash from a design |

## How it works

| Page | What it describes |
|------|-------------------|
| [Microcode](architecture/microcode.md), [Jopa](architecture/JOPA_TOOL.md) | The instructions, and their assembler |
| [The stack](architecture/STACK_ARCHITECTURE.md), [the stack cache](architecture/stack-cache.md) | A fixed stack, and one kept in memory |
| [Caches](architecture/cache-analysis.md) | Method, object and array cache |
| [Memory controller](architecture/memory-controller-comparison.md) | Beside the original's |
| [Compute units](architecture/compute-unit-design.md) | `int`, `long`, `float` and `double` in hardware |
| [The garbage collector](gc/README.md) | How it collects, and what to know when changing it |
| [Debugging](architecture/serial-remote-debug.md) | What is behind `jop debug` |
| [Shared constants](architecture/constant-dependencies.md) | Numbers that several files must agree on |
| [Simulated display and CH376T](simulation/sim-display-ch376t.md) | Trying the VGA and the USB chip without a board |
| [This JOP and the original](architecture/gap-analysis-vs-original-jop.md) | What is missing here, and what is new |
| [JOP on a custom chip](analysis/performance-outlook.md) | How fast it could be, and against what |

## Working on it

| Page | What it is |
|------|------------|
| [Current status](current-status.md) | **The status file**: what is open, what is done; closed items are in `status/` |
| [The platform's plan](architecture/platform-roles-and-generic-layer.md) | How the repository got its layers; carried out by 2026-12-28 |
| [Bugs and issues](bugs-and-issues.md) | Faults found and fixed |
| [Testing discipline](testing-discipline.md) | What a check has to prove |
| [Formal verification](formal-verification.md) | What is proved, and how to run it |
| [Performance counter captures](measurements/perfcnt/README.md) | Raw measurements from boards |

## Proposals

Not built.

| Page | What it proposes |
|------|------------------|
| [SD card loader](architecture/sd-card-boot-loader.md) | Choosing the program by changing the SD card |
| [A faster copy phase](gc/copy-phase-redesign.md) | A shorter pause of the collector |

## History

How things came to be: plans that were carried out, measurements of their time, and searches
for faults. Each says at its top what replaced it. **Do not take a command, a default or a
number from these.**

| About | Pages |
|-------|-------|
| The configuration system | [design](architecture/configuration-driven-design.md), [constants](architecture/configuration-driven-plan.md), [conversion of the build](architecture/build-port-triage.md), [devices for any board](architecture/peripheral-portability-plan.md) |
| The Java library | [JDK 6](architecture/jdk-porting-plan.md), [JDK 8](architecture/jdk8-upgrade-plan.md) |
| The collector | [options](gc/gc-optimization-options.md), [plan](gc/gc-generational-implementation-plan.md), [stage 1](gc/stage1-card-table-design.md), [stage 2](gc/stage2-generational-design.md), [stage 3](gc/stage3-followups.md), [mark-compact](gc/gc-mark-compact-design.md), [incremental](gc/incremental-gc-analysis.md), [evacuation](gc/major-gc-evacuation.md) |
| Several cores | [an L2 with several misses](architecture/nonblocking-cache-mshr-plan.md), [a lock per object](analysis/ihlu-design-analysis.md), [what limits them](analysis/smp-performance-analysis.md), [the UART from other cores](analysis/uart-non-core0-analysis.md), [two systems on one FPGA](architecture/dual-subsystem-design.md) |
| Caches and pipeline, reviewed | [method cache](analysis/method-cache-review.md), [object cache](analysis/object-cache-review.md), [array cache](analysis/array-cache-review.md), [four stack registers](analysis/4-register-stack-analysis.md), [immediate operands](analysis/stack-immediate-timing.md) |
| Sizes and timing, measured | [EP4CGX150](analysis/ep4cgx150-utilization-sweep.md), [Wukong](analysis/wukong-utilization-sweep.md), [small FPGAs](analysis/small-fpga-utilization.md), [cores on Artix-7](analysis/artix7-core-estimates.md), [stack cache in LUT RAM](analysis/artix7-distram-optimization.md), [compute units](analysis/compute-unit-timing-benchmark.md) |
| Faults searched for | [DDR3 hang](gc/ddr3-gc-hang.md), [SDR hang](gc/sdr-sdram-gc-hang.md), [stack cache](analysis/stack-cache-debug-log.md), [division by zero](analysis/div-by-zero-analysis.md) |
| Boards | [DDR2 on the A-E115FB](boards/ae115fb-ddr2-bringup.md), [starting from flash, Cyclone IV](boards/flash-boot.md), [the same, Artix-7](boards/flash-boot-artix7.md) |
| The whole | [implementation notes](architecture/implementation-notes.md), [test coverage](test-coverage-audit.md) |

Starting from flash cannot be built at present ([README](../README.md)).
