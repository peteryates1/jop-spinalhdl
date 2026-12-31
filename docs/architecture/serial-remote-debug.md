# Debugging a Java program on JOP

`jop debug` lets any Java debugger, `jdb` or an IDE, debug a program on JOP: breakpoints,
steps, frames, variables, objects, exceptions. It works with the simulator, and with a
board over its console's serial port, or one of its own, since 2026-12-27
([status item 224](../current-status.md#item-224), steps 5.5 and 5.6). How to use it is in
[Getting started](../getting-started.md).

## The parts

```
 jdb, Eclipse       jop debug (com.jopdesign.platform)          JOP
+-----------+  JDWP  +-----------+---------+  debug protocol  +-----------------------+
| debugger  | <----> | Debugger  | Target  | <--------------> | JopSim's DebugPort,   |
|           |  TCP   | + Symbols |         |  socket or UART  | or jop.debug in RTL   |
+-----------+        +-----------+---------+                  +-----------------------+
                         reads image.jop.debug, from the linker
```

- **JOP** knows addresses and words. It halts, steps, and shows its memory and stack.
- **`image.jop.debug`** says what they mean: each class's fields, methods, lines and local
  variables, with their addresses. The linker writes it beside every image
  (`com.jopdesign.build.DebugInfo`), and the image's CRC is in it.
- **`Debugger`** answers the debugger as a Java virtual machine does, in Java's own
  debugger protocol, JDWP.

An object's number is the address of its handle, which stays when the collector moves the
object. A thread is a core. Methods of `com.jopdesign.sys`, which carry out bytecodes and
start the program, are not shown: their caller is still at that bytecode.

`jop build --debug`, and `jop debug` on a source file, compile with the variables' names
and link without inlining, since a method copied into its caller has no frame to show.

## The hardware

It is in a design that is built with `debug` after the preset's name, or
`debug=<breakpoints>` for fewer than eight:

```
make -C fpga/qmtech-ep4cgx150-sdram CFG="ep4cgx150Serial debug" generate build
make -C java platform JOP_PRESET="ep4cgx150Serial debug"
```

One core on the EP4CGX150 grows from 11,319 logic elements to 13,048, no block RAM; two on
the Wukong from 17,338 LUTs to 18,779; one on the i5 from 13,902 cells to 15,278. Without the switch there is nothing of it.

| Part | What it does |
|---|---|
| `DebugLink`, in `jop.io.Uart` | **Shares the console's line,** the one serial line every board has. A break and a `D` make it the debugger's, as a break and an `R` reset the board; nothing a program can be sent looks like either. From then on commands come in, and what the program prints goes out in frames of its own. |
| or a line of its own | `debug=<part>` after the preset's name: a second UART with the ports `dbg_txd` and `dbg_rxd`, at the console's speed ([below](#a-line-of-its-own)). The console's UART is then as in any design. |
| `DebugProtocol` | Bytes to commands, answers to bytes |
| `DebugController` | Does what they say, for all the cores. It reads and writes memory as one more core on the bus. |
| `DebugStop`, one to a core | Stops it, and holds its breakpoints |

- **A core stops between two bytecodes.** The fetch that should stop runs `sys_gcstop` in
  place of its bytecode, as it does for the collector; that waits.
- **One that waits for a lock** cannot come that far if the core that has the lock is halted
  as well. It is held where it waits, in the middle of `monitorenter`.
- **A collection under way ends first,** since it holds the other cores in the middle of
  whatever they do.
- **The stack is read and written the program's way,** through the stack stage. So it does
  not matter whether a word is in the RAM, in the stack cache or out in memory.
- **What is written to memory** is not in the object and array caches, so every core empties
  its own.

**To start a program halted,** `jop debug --port` resets the board and asks its cores to
halt while the boot loader waits. They do so at their first bytecodes. It gives the line
back for the boot loader to take the program, and asks for it again.

### A line of its own

Where the board has a second serial line, the debugger can have it (since 2026-12-30,
[item 242](../current-status.md#item-242)). The console is then left alone: what the program
prints comes as it is, and it can be read while the debugger stops and steps.

| Preset of | Switch | Console |
|---|---|---|
| XC7K325T | `debug=PICO_UART0` | `PICO_UART1` |
| Wukong | `debug=PICO_UART0`, or `PICO_UART1` | CH340N |
| XC7A100T with the DB V5 | `debug=RP2040`, whose second channel it takes | the RP2040's first |
| Colorlight i9+ on its base board | `debug=STAMP_CDC1` | `STAMP_CDC0` |

```
jop debug Hello.java --port <the console> --debug-port <the debugger's>
```

`jop debug` loads the program over the console, prints what it prints, and ends when it ends.
Both have the console's speed. A part the board does not have, and the console's own, are
refused, with the parts there are.

### The hardware as a program

`make -C java model JOP_PRESET=<preset>` makes `build/<config>/model/jop-model`: the preset's own
processor, made C++ by Verilator, with some two million cycles a second. It runs an image, and
`jop debug` uses it in the simulator's place:

```
build/xc7k325tDdr3/model/jop-model Hello.jop          # or jop model, and jop debug --model
JOP_SIMULATOR=$PWD/build/xc7k325tDdr3/model/jop-model jop debug Hello.java
```

**As a board,** it waits for a program on a serial port, a pseudo-terminal under the name given;
`jop` and any terminal use it as they use a board's, and one after another programs run on it:

```
build/xc7k325tDdr3/model/jop-model --board --console /tmp/jop --debug-line /tmp/jop.debug
jop run Hello.jop --port /tmp/jop
jop debug Hello.java --port /tmp/jop --debug-port /tmp/jop.debug     # a platform made with debug=<part>
```

`--console` also goes with an image, which begins when a terminal has opened that port; the terminal is
the program's `System.out` and `System.in`.

**With `--steps <port>`** it connects to whoever listens there, and its clock can stand still
between any two microinstructions, from reset on: steps, breakpoints, a trace, the registers, the
stack. The commands are at the head of `Steps` in `jop-model.cpp`.

#### Java and the microcode in one session

`jop debug --model --microcode <port>` has two at one program: the Java debugger, and on that port who
looks at the microcode ([item 243](../current-status.md#item-243)). They take turns, by a line of text each
way; the commands are at the head of `Microcode` and `MicrocodeBeside`:

| | |
|---|---|
| `in <core>` | From a halt of Java's. When Java's debugger lets the thread go, the clock stops at the first microinstruction of its next bytecode |
| `out` | The bytecode is finished, and Java stands at the next |
| `java asks`, `java itself` | It is Java's again: its debugger is to ask for the halt, or hears of it, since it is at a breakpoint of its own |

- **The core runs, for Java's debugger,** all the time that it is in the microcode. While the clock
  stands still nothing in the design could answer it.
- **From one bytecode to the next** the debugger's hardware halts the core, as in a step of Java's, and it is let
  go again without a word to either. So `out` lands exactly at the bytecode after the last one seen. The microcode of
  that halt, `sys_gcstop`, is not shown.
- **After `c`,** on to a breakpoint, the core runs freely. From there `out` can be a few bytecodes later.
- **A breakpoint in the microcode that Java's program runs into** is a visit: `c`, and whatever Java was
  about goes on, a step too.

`check-java-microcode.py` holds it to `javap`: the bytecodes of a line one by one, and `jdb` at the one after.

It has the microcode's part too (`DebugConfig(microcode = true)`): steps of a microinstruction and
breakpoints on its addresses. Its main memory is block RAM, up to 16 MB, so its cycles are not a
board's, and a second of its time is about a minute; there is no L2, and of the devices only the
system's own and the console's UART.

## The debug protocol, version 1.1

A frame is `A5`, the type, a length of two bytes, the core (`FF` for all, where it says
so), the data, and a CRC-8/MAXIM of all but the `A5`. Numbers have their high byte first.
The next command comes after the answer to the last. A damaged frame is dropped.

| Type | To JOP | Data | Answer |
|---|---|---|---|
| `01` | halt, one core or all | | `80`, and `C0` once halted |
| `02` | go on, one core or all | | `80` |
| `04` | one bytecode | | `80`, then `C0` |
| `06` | status | | `85`: 1 if halted, and 2 more if it has not started; why |
| `07` | go on until VP is here or below; or into a method | VP; and from, to: 4 bytes each | `80`, then `C0` |
| `10` | registers | | `82`: 16 words; 4 is SP, 5 VP, 2 and 3 the stack's top two words, 15 the next bytecode's address in bytes |
| `11`, `12` | read stack, memory | from, count, 4 bytes each | `83`, `84`: up to 16 words |
| `14`, `16` | write memory, stack | where, word | `80` |
| `20` | breakpoint | 2, and a bytecode's address in bytes | `80`: its slot |
| `21` | take one away | slot | `80` |
| `F0`, `F1` | are you there; what are you | | `88`, `87` |
| `F2` | the line is the program's again | | `80` |

`81` is no, with a reason: 1 not halted, 2 no breakpoint is free, 4 no such address, 5 no
such breakpoint, `FF` anything else. Two come by themselves:
- `C0`, a core has halted: why (0 by hand, 1 breakpoint, 2 step, 3 reset) and which slot.
- `C1`, from a board whose debugger shares the console's line: what the program prints.

A design made with `DebugConfig(microcode = true)`, which only the simulations and `jop-model` have, also
knows `03`, one microinstruction; breakpoints of type 0, on a microinstruction, and 1, on a
position in the method cache; and all of `10`'s registers, whose other numbers are 0
otherwise.

- **A breakpoint is an address in memory,** the method's code and the position in it. A
  position in the method cache can be another method's a moment later. JopSim has 255
  breakpoints, the hardware up to eight.
- **`07` is what a step over a call or out of one needs.** Coming back by a return, by an
  exception or out of a recursion are all the same to it. **With a range of memory** it
  stops as well where a method begins whose code is in there: that is a step into the
  library, which may call the program's own code.
- **A core told to go on does the bytecode it was halted at,** breakpoint or not, and
  before any interrupt.
- **`16` refuses the stack's top two words,** which are in registers.

## What it does not do

- **Run a method for the debugger:** `print shape` in `jdb` shows no `toString`, and a
  breakpoint's condition cannot call one.
- **Show `RtThread`s** as threads of their own.
- **Stop in what is not there:** the linker leaves out methods that nothing calls.
- **Change code, or watch a field.**
- **More than eight breakpoints on a board.** One of them is the debugger's own while it
  waits for exceptions, as `jdb` always does.
- **Give a program on a board its input** while the debugger has the line. When it takes
  the line, a program that reads the console finds a zero byte or two.

## The check

`.github/scripts/check-debug.py` runs one program on desktop Java and on JOP, holds the
same `jdb` session with both, and compares what `jdb` says, line by line. JOP is the
simulator; or with `--rtl` the hardware's description, simulated (`check-debug-rtl.sh`,
which also steps it beside JopSim, 20,000 bytecodes); or with `--port` a board. CI runs the
first two.

What no debugger gets to see has tests of its own, `jop.debug.*`: refusals, damaged frames,
the line changing hands in the middle of a word, and each rule by which a core stops.
