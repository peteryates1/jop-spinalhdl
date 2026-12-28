# Numbers that several files must agree on

The hardware, the microcode, the Java tools and the Java runtime share layouts, addresses
and sizes. If two of them disagree the result is seldom an error message: it is a wrong
handler, corrupted data, or a crash far from the cause. So each such number has **one
definition**, the others are generated from it or take it by name, and a test holds the
copies that remain.

Rewritten on 2026-12-28. The page before it, begun in March 2026, listed sixteen groups of
copies with hardly a check among them; most have been removed since.

## One definition

| What | Defined in | Taken by | Held by |
|------|------------|----------|---------|
| Handle: the 8 words in front of every object | `jop.memory.HandleLayout` | RTL; `asm/src/handle.inc`; `Const.HANDLE_*` for `GC`, `System`, JopSim | `HandleLayoutTest` |
| Class structures, image header, special pointers | `jop.memory.ClassLayout` | `asm/src/class.inc`; `Const.CLASS_*`, `SPECIAL_*` for JOPizer, the runtime, JopSim | `ClassLayoutTest` |
| I/O addresses of `Sys` and the boot UART, exception codes | `jop.memory.JopIoSpace`, `ExcCode` | RTL; `asm/src/io.inc`; `Const.IO_*`, `EXC_*` | `IoSpaceTest` |
| I/O addresses of the other devices | `IoAddressAllocator`, per design | `Const.IO_*` | `IoAllocationTest` |
| Interrupt numbers | The device types, per design | `Const.INT_*` | `InterruptNumbersTest` |
| Registers of Ethernet, MDIO and VGA | `jop.io.DeviceRegisters` | RTL; `Const`; the drivers | `DeviceRegisterMapTest` |
| Registers of a device described with RegIf | The device's own Scala class | A generated Java driver and constants | `RegIfGeneratorsTest` |
| Method cache size, longest method | `JopCoreConfig` | `Const.METHOD_CACHE_*`; the linker's `jop-linker.properties` | `JavaToolConstantsTest` |
| Stack: its size, its limit, where it is spilled | `JopCoreConfig`, `JopConfig.builtCoreConfig` | `Const.STACK_*` | `StackDepthTest`, `StackSpillGeometryTest` |
| Memory size | The preset or the board's memory | The heap's end, read from `IO_MEM_SIZE` when the program starts | |
| Console rate | The preset's UART device | The build summary, which `make download` and `run_bench` read | `ConsoleBaudDerivationTest`, `BaudCheckTest`, `check-console-baud.sh` |
| Which microcode a design holds | Its boot mode | The ROM's path or contents | `MicrocodeVariantTest` |
| Clocks | The preset's PLLs | The generated PLL, constraints, UART divider and microsecond counter | A design whose PLL and clock differ does not elaborate |

`Const.java` is generated **for each design**, under `build/<config>/java/gen/`. A program
built for one design and loaded into another has the other's addresses and sizes: that is
the mistake left to make. `make download CFG=…` and `hw_verify.py` take the image from the
design's own folder.

## Copies held by a test

| Copy | Must equal | Held by |
|------|------------|---------|
| `Jopa.ADDRBITS`, `Instruction.INSTLEN` | `pcWidth`, `instrWidth` | `JavaToolConstantsTest`; `JopCoreConfig` allows no other value |
| `Jopa.SCRATCH_LEN` (64) | `Const.STACK_OFF`, where the Java stack begins | `JavaToolConstantsTest`; the stack cache's `scratchSize` is `require`d to be 64 |
| `Const.RAM_CP`, `RAM_LOCKCNT` | Where Jopa puts the microcode's `cp` and `lockcnt` | `ClassLayoutTest` |
| The disassembler's and decoder's instruction words | Jopa's | `MicrocodeToolchainTest` |
| JopSim's memory and card table | The simulation it is compared with | `JavaToolConstantsTest` |
| Status bits in `SdNative.java` | `SdNative.scala` | `SdNativeTest` |

## Copies nothing holds

- **The memory chip.** Its rows, columns and latencies are in `hw/Parts.scala` as read from
  the data sheet. Nothing compares them with the chip on the board; a wrong one shows as
  wrong data.
- **The length of a method in the method cache**: `JopConstants.METHOD_SIZE_BITS` and
  `MethodCache.methodSizeBits`, both 10, that is 1,023 words.
- **Bytecode numbers**, in `JopCoreConfig`'s `BytecodeConfig` and in the Java tools. They
  are the JVM's own and do not change.
- **The timing model** in `java/tools/…/processormodel/JOPConfig.java`, for worst-case time
  analysis, which this JOP does not have.

## Adding one

Define it once, on the side that decides it. Generate the others, or let them take it by
name. Where a copy cannot be avoided, write the test with it, and see it fail with the copy
changed ([testing discipline](../testing-discipline.md)).
