# Debugging a Java program on JOP

`jop debug` lets any Java debugger, `jdb` or an IDE, debug a program on JOP: breakpoints,
steps, frames, variables, objects, exceptions. It works with the simulator since
2026-12-27 ([status item 224](../current-status.md#item-224), step 5.5); a board over its
serial port is step 5.6. How to use it is in [Getting started](../getting-started.md).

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

## The debug protocol, version 1.1

A frame is `A5`, the type, a length of two bytes, the core (`FF` for all, where it says
so), the data, and a CRC-8/MAXIM of all but the `A5`. Numbers have their high byte first.

| Type | To JOP | Data | Answer |
|---|---|---|---|
| `01` | halt, one core or all | | `80`, and `C0` once halted |
| `02` | go on, one core or all | | `80` |
| `04` | one bytecode | | `80`, then `C0` |
| `06` | status | | `85`: 0 running, 1 halted, 2 not started; why |
| `07` | go on until VP is here or below | VP, 4 bytes | `80`, then `C0` |
| `10` | registers | | `82`: 16 words; 4 is SP, 5 VP, 2 and 3 the stack's top two words, 15 the next bytecode's address in bytes |
| `11`, `12` | read stack, memory | from, count, 4 bytes each | `83`, `84`: up to 16 words |
| `14`, `16` | write memory, stack | where, word | `80` |
| `20` | breakpoint | 2, and a bytecode's address in bytes | `80`: its slot |
| `21` | take one away | slot | `80` |
| `F0`, `F1` | are you there; what are you | | `88`, `87` |

`81` is no, with a reason. `C0` comes by itself: why (0 by hand, 1 breakpoint, 2 step, 3
reset) and which slot.

- **A breakpoint is an address in memory,** the method's code and the position in it.
  Version 1.0, the hardware's, has a position in the method cache, where another method
  may be a moment later.
- **`07` is what a step over a call or out of one needs.** Coming back by a return, by an
  exception or out of a recursion are all the same to it.
- **A core told to go on does the bytecode it was halted at,** breakpoint or not.

**What the hardware lacks for step 5.6:** register 15, breakpoints of type 2, `07`, `16`, stack
positions of more than 16 bits, stopping between two bytecodes when halted by hand, and a
preset that has it.

## What it does not do

- **Run a method for the debugger:** `print shape` in `jdb` shows no `toString`, and a
  breakpoint's condition cannot call one.
- **Show `RtThread`s** as threads of their own.
- **Stop in what is not there:** the linker leaves out methods that nothing calls.
- **Change code, or watch a field.**

## The check

`.github/scripts/check-debug.py` runs one program on desktop Java and on JOP, holds the
same `jdb` session with both, and compares what `jdb` says, line by line.
