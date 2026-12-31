# Item 243 — ~~Debugging microcode: the boot code, and what a bytecode does~~ — CLOSED 2026-12-31: both, on the simulated design, in a terminal and in Eclipse

Its entry in the index is [item 243](../current-status.md#item-243).

> **CLOSED 2026-12-31,** the day it was opened.
>
> **Guard:** `check-microcode-map.py`, the ROM against the map of its source; `check-microcode-steps.py`, every
> microinstruction of two programs against a machine of its own; `check-java-microcode.py`, from Java into
> it and back; `check-project.py`, `jop microcode`. In `jop-eclipse`, `JopProjectTest`.

---

**Opened 2026-12-31** (owner, 2026-12-30), from [item 231](../current-status.md#item-231). Two uses:
- **The boot code:** from reset, before there is any Java, with the download over the console.
- **What a bytecode does:** from a Java program at a breakpoint down into its microcode, and back.

On the design simulated (`jop-model`), which has the debugger's microcode part: `DebugConfig(microcode =
true)`, steps of a microinstruction, breakpoints on its addresses, all registers
([the protocol](../architecture/serial-remote-debug.md#the-debug-protocol-version-11)). No board's design has it.

- **Steps,** each of use by itself:
  1. ~~Where every address is written~~: 2026-12-31, `jvm.map` beside each ROM, from the
     assembler; `check-microcode-map.py` decodes the ROM and finds each instruction on its line.
  2. ~~The simulated design stops at any microinstruction, the first one after reset on~~:
     2026-12-31, `jop-model --steps <port>`. **Its clock stands still;** the debugger's hardware stops
     only at the next `wait`. What is shown is what the microinstruction finds. `check-microcode-steps.py`
     holds it to a machine of its own that follows the ROM: 15 million of `DoAll`'s microinstructions,
     and all 8.4 million of `DeepAll` with a stack cache, A, B, SP, VP, AR, the stack and the bytecode's position.
  3. ~~`jop microcode`~~: 2026-12-31, a debugger for the terminal
     ([the guide](../programmers-guide.md#a-project-for-a-design-of-this-repository)). With `--board` it is
     the boot loader's, and `jop run` sends it a program. `check-project.py` holds a session of each.
  4. ~~The same in Eclipse~~: 2026-12-31, by `jop microcode --listen`; `JopProjectTest` stops at reset, sets
     a breakpoint in the editor and sees `iadd` add. The plugin's own small simulator is still there,
     for a file alone.
  5. ~~From a Java breakpoint into the microcode of the bytecode and back, in one session~~: 2026-12-31,
     `jop debug --model --microcode <port>`, and in Eclipse *Step into Microcode* and *Back to Java*
     ([how the two take turns](../architecture/serial-remote-debug.md#java-and-the-microcode-in-one-session)).
     `check-java-microcode.py` holds the bytecodes gone through to `javap`'s, one by one, and `jdb`'s place
     afterwards to the bytecode after the last. The boot loader's microcode is a test from Eclipse too.
- **Done when** each use is a test, from Eclipse, on the simulated design.
