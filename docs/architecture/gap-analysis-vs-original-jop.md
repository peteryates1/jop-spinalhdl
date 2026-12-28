# This JOP and the original

What the original JOP has that this one has not, and the other way round. The original is
the VHDL one (`/srv/git/jop.original`), written from 2001 on by Martin Schoeberl and others.
Read anew against both trees on 2026-12-28; the page of March 2026 that this replaces listed
much as missing that has been built since, and called new what the original had too.

## In short

| | Original | Here |
|---|---|---|
| Processor and microcode | Complete | Complete |
| Caches | Method, object, array, a data cache | Method, object, array; an L2 in front of DDR2 and DDR3; a stack cache |
| Several cores | Five arbiters, a global or per-object lock, transactional memory, a network on chip | A round-robin arbiter, a global or per-object lock |
| Memories | SRAM, SDRAM, DDR through Xilinx's MIG | SDRAM, DDR2, DDR3, block RAM |
| Java library | JDK 1.1 to 1.6 in parts, CLDC | Most of Java 8's `java.base` |
| Real-time Java | RTSJ, SCJ levels 0 and 1 | `RtThread` only |
| Worst-case time analysis | Yes | **No** |
| Collector | Copying, and can run beside the program | Generational, with a hardware card table, on several cores |
| Debugging | A debug kernel, UDP | Any Java debugger, on the simulator and on a board |
| Boards | More than 50, of their time | Nine FPGA boards, in the [README](../../README.md) |

## What is missing here

### For real-time work

This is the real gap: JOP was designed for programs whose worst-case time is known.

| Missing | In the original | Why it matters |
|---------|-----------------|----------------|
| Worst-case time analysis | `java/tools/src/com/jopdesign/wcet` | Without it no bound is known, only measured |
| An arbiter with fixed time slots (TDMA) | `sc_arbiter_tdma.vhd` | With round robin, how long a core waits depends on the others |
| RTSJ and SCJ | `java/target/src/rtapi/javax` | The standard interfaces of real-time Java |
| Scoped memory, in use | `Memory.java`, checks in `mem_sc.vhd` | The class is here, switched off (`Config.USE_SCOPES`), and without the hardware's checks |

The caches keep the choices that make analysis possible (FIFO replacement, method and stack
apart from data), but DRAM behind an L2, the generational collector and the general inliner
were chosen for speed.

### Devices

The devices here are the UART, Ethernet, SD card (SPI and native), VGA (text and frame
buffer), the configuration flash and GPIO; see the
[programmer's guide](../programmers-guide.md). The original also has:

| Missing | In the original | Remark |
|---------|-----------------|--------|
| I2C, a general SPI master | `sc_i2c.vhd`, `sc_spi.vhd` | SpinalHDL's library has controllers for both; a device here is described [with RegIf](../programmers-guide.md#writing-a-device-with-regif) |
| USB | `sc_usb.vhd` | An FTDI chip's parallel port |
| Keyboard and mouse, AC97 sound | in `ext/` | |
| Sigma-delta converter, multiply-accumulate unit | `sc_sigdel.vhd`, `sc_mac.vhd` | |
| LEGO Mindstorms | `sc_lego.vhd` | For one robot |

### The rest

| Missing | Remark |
|---------|--------|
| Fixed-priority and fair arbiters, transactional memory, network on chip | Research into many cores |
| SRAM controllers; bridges to Avalon, AHB and Wishbone | No board here has SRAM |
| Scratchpad RAM | Private memory with a fixed access time, for real-time code |
| A general data cache | The object and array caches do its work |
| CLDC, a user interface library, YAFFS2 | |
| SLIP, PPP, TFTP, NFS, SMTP | The network stack here has ARP, IP, ICMP, UDP, TCP, DHCP and DNS |
| Programs: Oebb, Tal, Lego and others; the benchmarks JemBench and PapaBench | The JBE benchmarks Kfl, UdpIp and Lift are here (`java/apps/JbeBench`) |

In the library, `Thread`, files, streams (`java.util.stream`), reflection and dates are not
there; [Java on JOP](../java-on-jop.md) says what is, and `java/runtime/java8-gaps.txt` lists
every difference from Java 8.

## What is new here

- **Java 8**: its language and most of its base library, compared with desktop Java test by
  test.
- **Debugging** with `jdb` or an IDE, on the simulator or a board, over the console's line:
  [how it works](serial-remote-debug.md).
- **The generational collector**, which stops and scans every core: [the garbage
  collector](../gc/README.md).
- **Arithmetic in hardware**: units for `int`, `long`, `float` and `double`, each chosen by
  bytecode ([compute units](compute-unit-design.md)). The original had an FPU as a device.
- **A stack cache** in place of a fixed stack ([stack-cache.md](stack-cache.md)).
- **Object and array caches on several cores**: a write by one core removes the word from
  the others' caches.
- **DDR2 and DDR3 behind an L2** that can have several misses in flight.
- **Ethernet at 1 Gb/s**, `java.net` sockets, DNS, and an HTTP server for files on the SD
  card; **FAT32** with long file names.
- **A design is a data file**: the Verilog, pins, timing constraints, Java constants and
  boot image all come from one preset ([Building JOP](../build-structure.md)).
- **Proofs and tests** in CI: [formal verification](../formal-verification.md), and a
  simulator compared with the hardware step by step.
