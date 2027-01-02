# Getting started in Eclipse

JOP is a processor that runs Java bytecode itself. This page takes you from nothing to a
program of your own on it, written, run and debugged in Eclipse: first in a simulator, which
needs no hardware, then on a board. [Getting started](getting-started.md) does the same from
the command line.

## Set it up, once

You need Linux with a JDK (21), [sbt](https://www.scala-sbt.org/download/), gcc, make and
Python 3.11 or later, Maven 3.9 to make the plugin, and Eclipse 2025-12 or later with its Java
tools. With [Verilator](https://verilator.org) and g++ you can also run programs on the design
itself, simulated.

```
git clone -b jop-command https://github.com/peteryates1/jop-eclipse
cd jop-eclipse
mvn clean verify -DskipTests
```

In Eclipse, **Help > Install New Software > Add > Local**, and choose
`jop-eclipse/com.jopdesign.site/target/repository`. Tick **JOP Eclipse Tooling**, go through to
the end, and let Eclipse start again. The plugin is not signed, so it asks whether you trust it.

## A first program

1. **File > New > Project > JOP > JOP Project.** Give it a name. It needs a copy of
   `jop-spinalhdl`, the repository JOP is made from: **Clone a Copy for This Project** fetches one into
   the project, or choose one you have, which projects can share. (With a fork of your own, put its address in
   **Window > Preferences > JOP** once, and it is offered from then on.) Then choose a design: they are listed under the board they are for, each with
   the program that last passed on that board, and when. `colorlightI5Sdram` is a good one to begin with. You need no board for the simulator.
2. **Finish.** The project has a program, `Hello.java`, and its design is made: about a minute,
   and longer the very first time, when sbt downloads what it needs. After that nothing is made
   again until something has changed.
3. **Right-click the project > Run As > JOP Program in the Simulator.** The console shows JOP
   starting, and then `Hello from JOP, 1 to 100 is 5050`.

**Now change it** and run it again. The editor knows JOP's library, so what JOP does not have is
marked as an error while you type. [Java on JOP](java-on-jop.md) says what differs.

## Look inside it

Double-click in the margin beside the `println` for a breakpoint, then **Debug As > JOP Program
in the Simulator**. Eclipse stops there. The Variables view has `sum`: change it, press
**Resume**, and the program prints your number. Stepping and conditions work as in any Java
program. What does not is having JOP run a method for you, as Eclipse's Display view does.

## Test it

Unit tests are JUnit 5's, in the project's folder `test`, and the editor knows their names:

```java
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class SumTest {
    @Test void adds() { assertEquals(3, 1 + 2); }
}
```

**Right-click the folder, or one test > Run As > JOP Unit Tests in the Simulator,** or in another of the three places below. They
run on JOP itself, and Eclipse's JUnit view has the results. A double click there goes to the test. Tests with parameters and extensions of
JUnit are not there.

## The three places it can run

| Run As, Debug As > JOP Program | It is | It needs |
|---|---|---|
| in the Simulator | quick, and what you want most of the time | nothing more |
| in Hardware Simulation | the design itself, exact, some fifteen times slower | [Verilator](https://verilator.org) |
| on the Board | the real thing | the board, holding this design |

**A terminal of its own.** In hardware simulation the program's console can be a serial port.
In **Run > Run Configurations** choose the one *(hardware simulation)*, and set *Serial port to make* to
`/tmp/jop`. Run it, and open `/tmp/jop` in PuTTY (*Serial*, any speed) or another terminal. The
program begins when the terminal has opened the port. What you type is its input.

## JOP's own microcode

JOP runs each Java bytecode by a few microinstructions of its own, and starts with some before there
is any Java. **Debug As > JOP Microcode, from Reset** stops it, in hardware simulation, at the very first.

- **F6** does one microinstruction, **F7** goes on to the next bytecode, **F8** to a breakpoint.
- **The sources** are in the project's folder `microcode`; `jvm.asm` is the main one. Double-click beside a
  line for a breakpoint: `iadd:`, for instance, to see an addition. The outline has all labels.
- **The Variables view** has the stack's top two words, A and B, the other registers, the stack, and the
  microcode's own variables. What has just changed is marked.
- **The boot loader** is another program than the one a simulation starts with. In **Run > Debug
  Configurations**, tick *The boot loader* and name a serial port to make, `/tmp/jop` for instance. In a
  terminal, `jop run --port /tmp/jop` sends it the project's program, and waits while you look. Sending resets the board, so it stops
  at the start once more.

**From your Java program into it, and back.** Debug the program *in Hardware Simulation* and stop at a
Java breakpoint.

1. **Run > Step into Microcode** goes to the first microinstruction of the next bytecode. The button is in
   the Debug view too.
2. Go on with F6, F7 and F8 as above. F7 goes from bytecode to bytecode of your line. Java's thread shows
   as running meanwhile, and its variables have to wait.
3. **Run > Back to Java** finishes the bytecode, and Java stands at the one after it.

A breakpoint in the microcode also stops a program that Java's debugger runs: at `imul:`, for
instance, to see your program's next multiplication. After F8, which lets the program run freely, *Back to
Java* can land a few bytecodes later.

The sources are the repository's: change one and save, and the next build has it.

## Your own design

**Right-click the project > Properties > JOP** shows what the project is for.

- **Settings** has what is most often changed: cores, clock, caches, stack, which arithmetic is done
  in hardware, the debugger, and the devices of the board: network, SD card, screen, pins. A device
  is taken as another design for the board has it, clocks and all. Choose a line, and below it is what it means and what it can be in this
  design; one that is grey says why it cannot be set. A changed one is bold, and **Default** beside
  it puts the design's own value back.
- **Program** has the program to run and the board's serial ports, to choose from those connected. One that
  is chosen is kept by its adapter's name, so that it is found again when Linux gives it another number.
- **Design** has the presets, to choose another. **Make It a Design of Its Own** there copies the design's file into the project as `design.toml`, and
  opens it: clocks, cores, caches, compute units and devices are yours to change. Save it, and
  the design is made again. A mistake is a problem at its line.

## On a board

Connect the board, and **Run As > JOP Program on the Board**. What is missing is done or asked for:

1. **The design is not built yet:** Eclipse offers to build it. That is the work of the FPGA maker's tools, in ten to thirty
   minutes, once for each design and its settings. You can go on working; the Progress view shows it, the console
   what the tools say.
2. **The board has another design,** or none: yours is loaded. It stays until the power goes.
3. **The serial port** is found, by the board coming up.

**The project's menu > JOP FPGA Design** has *Build* and *Load into the Board*, to do either by itself.

You need the tools for your FPGA. They are found where they install themselves; `VIVADO_BIN` or
`QUARTUS_BIN` in the environment names others:

| Board's FPGA | Tools |
|---|---|
| AMD (Xilinx) | [Vivado](https://www.xilinx.com/support/download.html), free for these |
| Altera (Intel) | [Quartus Prime Lite](https://www.altera.com/downloads), free; a design with SDRAM needs the files of an 18.1 beside it |
| Lattice ECP5 | yosys, nextpnr, Project Trellis: [packages of your system](getting-started.md#on-a-colorlight-i5) |
| any | [openFPGALoader](https://github.com/trabucayre/openFPGALoader), which loads it |

**Two boards with the same FPGA** are connected: `jop load` in a terminal lists their programmers, and the one that you name once, as in
`jop load --programmer <number>`, is remembered.

**To debug on the board,** set *Debugger on the board* to `yes` in **Properties > JOP > Settings**: that is another design, to be built
once. Then **Debug As > JOP Program on the Board**.

**To see it on the board itself,** switch a light: `com.jopdesign.hw.Led.set(true)`. One that blinks all the time is the
design's own.

**The library has the drivers of your design's devices** and no others. If the editor does not know `EthMac`, the
design has no network: **Properties > JOP > Settings** may offer one.

## Keep it up to date

A project's own copy of `jop-spinalhdl` is asked once a day what is new. If it is behind, a small window says so, with **Update it**;
**Update jop-spinalhdl** in the project's menu does the same at any time, and **Properties > JOP > Repository** shows how far behind it is. A copy in which
you have changed something that is in the way is left as it is. With Eclipse's Git plugin the copy is in its
**Git Repositories** view too: **Pull** there brings the same, and the next build makes what is new. **Window > Preferences > JOP** turns the daily question off.

## If it does not work

| It says | It means |
|---|---|
| `Say where jop-spinalhdl is` | **Window > Preferences > JOP** has the folder of the repository |
| a problem at `jop.toml` or `design.toml` | the design cannot be made as it is written there |
| `it cannot be made; ...make.log says why` | something is missing on your computer; that file has the details |
| `Which project?` | a run configuration names no JOP project |
| `no JOP answers on /dev/...` | load the FPGA first; or it is another port: a board with two may have them the other way round |
| nothing is built | **Project > Build Automatically** is off |

*The project, running, debugging, the serial port, the settings and the design of its own are
run in Eclipse 2025-12 by the plugin's own test, `JopProjectTest`; cloning is tested from a copy on
the same computer; the installation was tried in
a new Eclipse 2025-12 on 2026-12-30. On a board it was run on the QMTECH XC7K325T, not on the
i5.*
