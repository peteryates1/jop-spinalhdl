# Item 137 — ~~`Startup` interprets a `<clinit>` at 256 words; JOPizer only marks one un-invokable at 512~~ — FIXED

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 137](../current-status.md#item-137).


> **CORRECTED 2026-09-10 (audit of closed items). This item is marked FIXED over
> a blocker it names as open.** Its own text lists *"Also blocking:
> `make -C java sim-smallest` and `sim-small` cannot run at all"* — and both
> cited lines are unchanged: `java/tools/src/com/jopdesign/tools/JopSim.java:65`
> is still `static final int MAX_MEM = 1024*1024/4;` and `Startup.java:95` is
> still `mem_size = appEnd + 262144;`. The 2026-09-04 fix addressed the
> interpreter only.
>
> **The blocker was fixed 2026-11-11 as [item 154](../current-status.md#item-154).** JopSim now
> answers `IO_MEM_SIZE`, so `Startup` never takes that fallback in it, and CI
> runs HelloWorld in JopSim on every push.

**Found 2026-09-02** by boundary review B8, reproduced.

- Linker: `JopMethodInfo.java:156-161` — `word1 = codeAddress<<10 | len`, and
  `len` is zeroed (the "interpret me" signal) only when
  `len >= JOPizer.METHOD_MAX_SIZE/4` = **512** words.
- Runtime: `Startup.java:283` — `if (len < 256 && len != 0) Native.invoke(addr);
  else interpret();`, with the comment *"see JOPizer constant on max. method
  length"*. **256 ≠ 512.**

`Startup.interpret()` implements ~30 opcodes — constants, `ldc`, `*astore`,
`dup`, `newarray`, `anewarray`, `arraylength`, `get/putstatic`, `return`. No
arithmetic, no branches, no invoke, no `new`, no `getfield`. Anything else hits
`default:`, prints, and **spins forever** (`Startup.java:426-431`).

So a `<clinit>` between 1024 and 2047 bytes is handed to an interpreter that
cannot run it, while being perfectly invokable by hardware (the method cache
limit is 2048 B). Reproduced:

```
len=386 words (invokable):  "CI" then "JVM interpreter: bytecode 184 not implemented" -> hangs
len=234 words (control):    "CI OK M0 y=42 DONE JVM exit!"
```

**Consequence.** Any class whose static initialiser compiles into that band and
is not a pure constant-array fill bricks the board at boot, before `main()`,
with a message naming a bytecode rather than a class. Not hypothetical: `DoAll`
already contains 339- and 303-word methods (`BigInteger.ensureConstants`,
`BigDecimal$StringBuilderHelper.ensureDigitArrays`) whose bodies are static
initialisers in stock OpenJDK.

**Nothing would catch it:** all 18 `<clinit>`s in `DoAll.jop` are ≤ 55 words, so
the interpreter path is never executed by any test.

**Related, same function:** `JopMethodInfo.java:104-114` waives `len >= 512`,
`mreallocals > 31` AND `margs > 31` for `<clinit>`, but only `len` has a
downstream representation. `word2 = cpoolAddress<<10 | mreallocals<<5 | margs`
has a 5-bit locals field, so a `<clinit>` with ≥32 real locals overflows into
the constant-pool address — every `ldc` in that initialiser then resolves one
slot off. Worst method in the image today has 29. Nothing checks it.

**Also blocking:** `make -C java sim-smallest` and `sim-small` cannot run at all
— `JopSim.java:65` caps `MAX_MEM` at 1 MB while `Startup.java:88` falls back to
`appEnd + 262144`, so every app aborts with `writeMem: wrong address`. Raising
it made both reproductions above take about two minutes. Fixing it in-tree gives
the project a working layout test bed that needs no hardware.

> **FIXED 2026-09-04 (`a6d428b`); the leftovers removed 2026-09-05.**
>
> `Startup.clazzinit` now ALWAYS calls `Native.invoke(addr)`. JOPizer applies
> the same size and locals limits to `<clinit>` as to any other method, so an
> oversized one is a link error naming the class rather than a board that
> bricks before `main()` — and the limit comes from the build rather than a
> literal (see [item 144](../current-status.md#item-144)).
>
> **The first fix left the scaffolding behind, and it was not free.** Removing
> the interpreter's call sites did not remove the interpreter: 107 lines of
> helpers (`readBC8u`, `xastore`, `newarray`, …) with no remaining callers, a
> `static int[] stack` of `MAX_STACK = 100` allocated on **every boot** in
> `clazzinit`, and a method-struct decode whose every output — `len`, `locals`,
> `args`, `cp` — went unused once the decision became "always invoke". All of
> it was still being LINKED: removing it took `DoAll.jop` from 2,955,048 to
> **2,947,264 bytes**, 7,784 bytes out of every image on every board.
>
> The class javadoc still advertised "very simple JVM interpreter for large
> `<clinit>` methods" — the documentation outliving the code by a day, which is
> how the item came to look open.
>
> **Validated:** `sbt test` 666/666; `JopJvmTestsBramSim` 136 ok, 0 MISS, with
> `Clinit ok` / `Clinit2 ok`; DoAll **68/68 on EP4CGX150, Wukong and Colorlight
> i5**. RTL unchanged, so the existing bitstreams were reused and only the
> images reloaded.
