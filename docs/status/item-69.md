# Item 69 — ~~`"*" -> "hw"` forces hardware for a bytecode that has none~~ — FIXED 2026-08-31, and the premise was wrong

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 69](../current-status.md#item-69).


> **The heading states the cause backwards, and so did README.** Nothing forces
> `frem` anywhere: it was absent from `BytecodeConfig.all` entirely, and
> `resolve` only iterates that list, so a wildcard could never reach it.
>
> What actually happened: `frem` is implemented in Java
> (`JVM.f_frem` -> `SoftFloat32.float_rem`), and that library is compiled in
> only when `Const.SUPPORT_FLOAT` is set — which `ConstGenerator` derives from
> "does any REGISTERED float bytecode still resolve to Java". Give the FCU all
> the registered ones and the flag goes false, the library is dropped, and
> `f_frem` falls through to `JVMHelp.noim()`. Proven end to end: generating
> `Const.java` for `wukongFull` gave `SUPPORT_FLOAT = false` before the fix and
> `true` after.
>
> Fixed by registering `frem` (and `drem`) under a new `ImpConstraint.JavaOnly`,
> which a wildcard and a group key may not retarget while an explicit
> `frem: hw` is refused by name. Merged with [item 74](../current-status.md#item-74), which is the
> same defect filed twice.

**Found 2026-08-25**, first `DoAll` run on the converted Wukong DDR3 flow:

```
Conversion ok
FloatTestni 056818  019109  010  114
JOP: bytecode 114 not implemented
```

Bytecode 114 is **`frem`**, and it is implemented NOWHERE — not in
`asm/src/jvm.asm`, not in Scala. There is no hardware `frem` and no microcode
`frem`.

`wukongFull` sets `bytecodes = Map("*" -> "hw")`. That forces the HARDWARE
implementation of every bytecode, including one that has none, so
`resolveJumpTable` leaves the entry empty and the JVM traps at run time.
`ep4cgx150Serial` sets only `idiv` and `irem` to `hw`, leaves the rest at their
defaults, and `DoAll` passes 66/66 there — the difference is the wildcard, not
the board.

**Affects every `*=hw` preset**: `wukongFull`, `xc7a100tDbFull`, and the
dual-cluster half at `JopConfig.scala:1301`.

**Not the build-tree conversion, and proved so on hardware.** `wukongDdr3` --
same board, same DDR3, same generated constraints, same converted flow, and
`bytecodes = Map("idiv" -> "hw", "irem" -> "hw")` instead of the wildcard --
runs **DoAll 66/66 with `JVM exit!`**. The only difference between the two is
`"*" -> "hw"`.

| preset | bytecodes | LUTs | timing | DoAll |
|---|---|---|---|---|
| `wukongFull` | `"*" -> "hw"` | 20,514 | +0.349 ns | **dies at FloatTest, `frem`** |
| `wukongDdr3` | `idiv`, `irem` | 12,448 | +0.642 ns | **66/66** |

The converted flow's RTL is also byte-identical to the legacy path's, and
`wukongFull`'s fit reproduces the known-good 20,514 LUTs / +0.349 ns exactly.

**The wildcard needs to mean "hardware where one exists".** Silently producing a
jump-table hole for a bytecode with no implementation is the same failure shape
as [item 17](../current-status.md#item-17), where `needs*Compute` predicates understated CU
reachability and cost ten JVM tests.

> **The remedy proposed here would not have worked**, and the diagnosis above it
> was wrong. A `require` reading "`*=hw` names `frem`" could never fire: `frem`
> was not in `BytecodeConfig.all`, so the wildcard never named it. What the
> wildcard actually did was drive `SUPPORT_FLOAT` false and drop the software
> float library. Fixed 2026-08-31 by registering `frem`/`drem` as
> `ImpConstraint.JavaOnly`, which a wildcard may not retarget and an explicit
> `frem: hw` is refused by name.
