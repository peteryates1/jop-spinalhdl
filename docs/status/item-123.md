# Item 123 — ~~the `frem` hole is wider than `frem`~~ — FIXED 2026-08-31; `l2f` and `f2l` registered

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 123](../current-status.md#item-123).


**Boundary review B5 (item 110), 2026-08-31.** `BytecodeConfig.all` holds 34
entries; `JopInstr.java` marks **49** opcodes `IMP_JAVA`. The 15-name gap is the
hole `frem` fell through, and two more names in it have `frem`'s exact shape:

| bytecode | JopInstr | registry | JVM.java |
|---|---|---|---|
| `l2f` 0x89 | `:257` IMP_JAVA | **absent** | `:503`, gated on `SUPPORT_FLOAT` |
| `f2l` 0x8C | `:260` IMP_JAVA | **absent** | `:527`, gated on `SUPPORT_FLOAT` |

Verified directly. Both are unregistered, so `needsJavaFloat` cannot see them,
and both lose their implementation if `SUPPORT_FLOAT` goes false — exactly how
`frem` failed.

**They are DEFUSED, not fixed, and the defusing is a side effect.** Registering
`frem` as `("frem", 0x72, "float", Java, JavaOnly)` made `needsJavaFloat` — "any
float-group entry resolves to Java" — **a tautology**, since a `JavaOnly` entry
cannot be retargeted by a wildcard or a group key. So `SUPPORT_FLOAT` can never
be false again, and `l2f`/`f2l` ride along. Nothing records that they depend on
this.

**Which makes my own test unfalsifiable.** `SoftFloatLibraryTest`'s fifth case
asserts `cores.exists(_.needsJavaFloat)` for `wukongFull` and `xc7a100tDbFull`.
That predicate is now always true, so the test **can no longer fail** — it
asserts the same thing as its first case. It was written on 2026-08-31 to guard
this exact property, and it is [item 111](../current-status.md#item-111)'s concern appearing in code
written to prevent it, one day later. If someone removes the redundancy by
making `needsJavaFloat` ignore `JavaOnly` entries, `l2f` and `f2l` go with it.

**Fixed 2026-08-31.** `l2f` and `f2l` are registered as `JavaOnly` in the float
group — neither appears in any compute-unit predicate, so like `frem` there is
no hardware to select. `needsJavaFloat` gained an explicit `d2f` clause.

**And the test written to guard this was itself unfalsifiable — three times.**
The first asserted `needsJavaFloat` for two presets; the second asserted it per
gated bytecode; the third asserted it for `d2f` alone. All three stayed green
against a deliberately reverted fix, because the `JavaOnly` entries pin the
predicate true. The version that works asserts the MECHANISM — that the float
group contains a `JavaOnly` entry — which fails the moment `frem` is demoted.
The `d2f` clause is consequently unreachable and is documented as
belt-and-braces rather than tested.

**SUSPECTED cross-wiring: `d2f`.** Registered in group `"double"`
(`JopCoreConfig.scala:250`) while its Java body reads `SUPPORT_FLOAT`
(`JVM.java:560`). Its sibling `f2d` is in `"double"` and reads `SUPPORT_DOUBLE`,
which is consistent. So `d2f` is counted by neither guard. Latent only because
`SUPPORT_FLOAT` is pinned.

**The gate set is wider than `JVM.java`.** `SUPPORT_FLOAT` also gates five
`java/lang/Math.java` methods — `atan:362`, `sin:453/470`, `cos:486/502` — which
throw a plain `RuntimeException` rather than `JVMHelp.noim()`. Had the flag gone
false on a preset using `Math.sin`, the signature would have differed from
frem's and been harder to recognise.

**The structural gap.** Three of the four representations are now cross-checked
pairwise — registry↔ROM by `JumpTableResolutionTest`, registry↔`JVM.java` for
the float group by `SoftFloatLibraryTest`. **`JopInstr.java` is checked against
nothing.** The registry is a hand-maintained subset of it. The assertion that
would have caught `frem` in August, and still catches `l2f`, `f2l` and `d2f`, is:
*every `IMP_JAVA` opcode whose `JVM.java` body reads a `Const.SUPPORT_*` flag
must be registered in a group that keeps that flag true.*

The one existing cross-check for the JopInstr side, `JopInstr.java:476-503`, is
commented out **and** logically dead: it tests `if (staticInfo == IMP_JAVA) { if
(!JopInstr.isInJava(i)) ... }`, and `isInJava` is defined as
`imp(opcode) == IMP_JAVA`, so the inner branch is unreachable.
