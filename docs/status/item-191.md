# Item 191 — ~~The microcode toolchain fails silently~~ — CLOSED 2026-12-08: Jopa refuses what it cannot assemble and writes nothing on an error; the disassembler, the decode stage and the jump table are held to it

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 191](../current-status.md#item-191).


**Found 2026-12-03** by boundary review B12 ([item 110](../current-status.md#item-110)). **No live
defect**: every generated ROM and jump table checked agrees end to end. What
is missing is any failure when they would not.

- **Unknown words are dropped.** `Jopa.java:197-202` turns an unknown word into
  `symVal`: a line with no recognised mnemonic emits nothing. In scratch,
  `ldmm 3` and `dupp` produced no ROM word, `ld0 5` assembled as `0e8`, and
  `add pop` as `add`.
- **Missing special labels become 0.** `Jopa.java:404-424` defaults
  `sys_int`, `sys_exc` and `sys_noim` to 0; only `sysGcStopAddr` has a
  `require` (`JumpTable.scala:24`). Unmapped bytecodes default to `noim`, so a
  missing `sys_noim` sends all of them to address 0.
- **Duplicate labels are not detected** (`Jopa.java:304-306`, last wins), and
  any internal label that spells a bytecode name becomes its handler.
- **Outputs are written before the failure** (`Jopa.java:777-779`):
  `rom.mif`, `mem_rom.dat` and `JumpTableData.scala` exist after an undefined
  label, and sbt compiles them.
- **The disassembler has drifted.** `MicrocodeNames.scala` lists `sthw` at
  0x040 (it is 0x140-0x17F, `Instruction.java:173`), calls `ldop` `ldmul`, and
  lacks `lddsp`, `lddsph`, `stop` and `dspmul`; `DecodeStage.scala:42,553,808`
  still decodes a stale STHW at 0x040 that Jopa never emits.
- **Jopa's own table checks are commented out** (`Instruction.java:403-405`).
- **`asm/Makefile:50,58,68` runs `sed -i '1,35d'`**, assuming gcc's
  `stdc-predef.h` preamble is exactly 35 lines.
- **Serial and flash jump tables are never resolved in a test**
  (`JumpTableResolutionTest:66` uses the superset table; the build uses
  `sys.baseJumpTable`).

**Failing tests first:** Jopa on a one-line `foo` must exit non-zero; two
`iadd:` labels must exit non-zero; an undefined label must leave no outputs;
the `require` extended to all four special addresses, tested on serial and
flash; `MicrocodeNames.nameOf` equal to Jopa's name for every
`Instruction.imap` code.

**Closed 2026-12-08 — the assembler refuses what it cannot assemble, and
everything that restates its table is held to it.** The generated microcode is
unchanged.

- **Jopa checks each line (`Jopa.checkLine`).** It now refuses:
  - a word that is no instruction (`foo`, `dupp`, `ldmm 3`);
  - an operand given to an instruction that takes none (`ld0 5`, `add a`);
  - an instruction that needs an operand and has none (a bare `ldi`);
  - two instructions on one line (`add pop`).

  The message names the line.
- **It refuses a second handler for one bytecode** (two `iadd:`). The last one
  used to win. A label that SPELLS a bytecode name still becomes that
  bytecode's handler, because that is the syntax; the duplicate check now
  catches it if the bytecode already has a handler.
- **It refuses a source without `sys_noim`, `sys_int`, `sys_exc` or
  `sys_gcstop`.** Each used to become address 0, the boot code.
- **It writes nothing unless the whole source assembles.** `rom.mif`,
  `mem_rom.dat`, `ram.mif`, `mem_ram.dat` and the jump table are built in
  memory and written at the end. On an error, Jopa deletes any outputs an
  earlier run left, prints "no output written" and exits 1. "Too many
  constants" is an ordinary error now, not an exit part-way through.
- **The instruction table checks itself on every run
  (`Instruction.checkTable`).** It checks that:
  - no 10-bit word is claimed twice, operands included;
  - an opcode leaves its operand bits clear;
  - there is one stack effect per `ir[9:6]` group;
  - no name is used twice.

  These checks existed only in `printTable`/`printVhdl`, whose calls are
  commented out. Proved red by two scratch edits: `lddsph` moved onto
  `lddsp`'s word ("word 0x8 is both lddsp and lddsph"), and `dspmul` made a
  push ("dspmul is PUSH in group 0x4, which is NOP").
- **`asm/Makefile` passes `-nostdinc`** instead of `sed -i '1,35d'`. gcc no
  longer includes `stdc-predef.h`, so there is no preamble to cut. Its output
  equals the old one byte for byte on this gcc, and it no longer depends on
  that preamble being 35 lines on any other.
- **The disassembler agrees with Jopa** (`MicrocodeNames`):
  - `sthw` moved from 0x040 to 0x140-0x17F;
  - `ldmul` renamed `ldop`;
  - `lddsp`, `lddsph`, `stop` and `dspmul` added.
- **The decode stage no longer decodes an `sthw` at 0x040.**
  `MmuInstructions.STHW`, the `hwWr` register, its output and the `HW_WR`
  payload are gone; nothing read them. `docs/architecture/compute-unit-design.md`
  had recorded the `hwWr` decode as removed in March, which was wrong, and now
  says so. The 0x0E1 row is commented `ldop`. `decode.json` lost its `stmul`
  vector (58 vectors), and `ldmul_instruction` is now `ldop_instruction`.
- **The jump table refuses all four special addresses at 0**, not only
  `sys_gcstop`, and names the one missing.
- **The serial and flash jump tables are resolved in a test.**
  `JumpTableResolutionTest` resolves every preset against all three tables.
  JopTop builds a board with `sys.baseJumpTable`, which the existing test never
  used. This is coverage, not a defect: it passed first time.

Guard: `.github/scripts/check-microcode-toolchain.sh` and `MicrocodeToolchainTest`.

- **`.github/scripts/check-microcode-toolchain.sh`** runs in CI's
  `build-microcode` job, which has the JDK and builds `jopa.jar`. It has 15
  checks:
  - a control source that must assemble;
  - nine bad lines, each required to give its own message and leave no file
    behind;
  - four sources, each lacking one special handler;
  - the Makefile's preprocessor runs.

  All 14 refusal checks and the Makefile check were red on HEAD 872ad97d.
  In 13 of the refusal cases Jopa said nothing and exited 0. With the
  undefined label it exited 1 but left all five outputs.
- **`MicrocodeToolchainTest`** (in `jop.pipeline`, so it runs with the unit
  tests) parses `Instruction.java` and checks that:
  - `MicrocodeNames` names every word Jopa can emit as Jopa does, and nothing
    else. It was red on 69 words and the extra 0x040.
  - each named exact-opcode row of `DecodeStage` is Jopa's instruction at that
    word. It was red on 0x040 `sthw` and 0x0E1 `ldmul`.
  - a jump table refuses each special address at 0. It was red: only
    `sys_gcstop` was refused.
  - each boot mode's table has four distinct, non-zero special addresses. This
    was green.

**Evidence.**

- **The microcode is byte-identical:** `jvm.asm` (preprocessed), `rom.mif`,
  `ram.mif`, `mem_rom.dat`, `mem_ram.dat` and the jump table in all three
  variants. The real source trips none of the new checks, and nor does
  `flash-alchitry`.
- **The `ep4cgx150Serial` Verilog**, normalised for line-number names, differs
  only in three places:
  - the removed `io_hwWr` port and its register;
  - the empty 0x040 row;
  - `4'b1110` (stmwdf), written explicitly where it had been the MMU case's
    `default`.

  The ROM and jump-table `.bin` files are identical.
- **Simulations, all at item 138's cycle counts to the cycle:** DoAll 68/68
  at 44,477,152 cycles, DeepAll 4/4 (wukongDdr3, stack cache) at 4,247,474,
  `JopIhluGcBramSim` 2 cores verified=192 at 23,009,541. JopSim ran HelloWorld
  and DoAll 68/68.
- **Suites:** unit 792 (787 + 5 new in `MicrocodeToolchainTest` + 1 new
  resolution test - 1 dropped decode vector), formal 152, `make check-build`,
  and the toolchain guard.

**Not done here:** item 192's `sthw` operation numbers (`sthw 32/37/34…` with
the meaning in comments) are a restated-constant problem and stay with 192.
