# Item 75 — ~~`ep4cgx150HwMath` is a duplicate of `ep4cgx150Serial`~~ — CLOSED 2026-12-08: it adds `imul` in hardware, and its test asserts the difference

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 75](../current-status.md#item-75).


Built for the first time on 2026-08-26. Its generated Verilog is **byte-identical
to `ep4cgx150Serial`'s** apart from the git-hash comment, and both fit at
11,112 LE.

```scala
def ep4cgx150HwMath = base.copy(... bytecodes = Map("idiv" -> "hw", "irem" -> "hw"))
```

`ep4cgx150Serial` already sets exactly that (`JopConfig.scala:507`). The preset
meant something when the base did not, and the base changed underneath it.

**It still looks maintained.** `JopConfigTest` asserts *"ep4cgx150HwMath preset
has IntegerComputeUnit"*, which passes because `ep4cgx150Serial` has one -- the
test never checks that the preset is DISTINCT from its base, so it would pass if
the preset were deleted and aliased. `system-configuration.md` lists it as a
separate configuration in two tables.

**Do not "verify" it on hardware.** A DoAll run would produce a green line for a
bitstream already verified under another name -- coverage that reads as two
configurations and is one. Either give it a distinguishing setting or retire it;
that is a decision, not a cleanup.

**Closed 2026-12-08 — fixed the day it was filed, and never closed.**

- **The fix.** Commit 619b844d (2026-08-26) gave the preset
  `bytecodes = Map("int" -> "hw")`: the whole integer group, `imul`
  included, where `ep4cgx150Serial` has only `idiv`/`irem` in hardware.
- **The test asserts what the preset adds, not what it inherits.** A second
  `JopConfigTest` test, "ep4cgx150HwMath differs from its base — imul is the
  whole point", asserts that the preset has `imul` in hardware and that the
  base does not.
- **Rechecked 2026-12-08.**
  - The normalised Verilog differs from `ep4cgx150Serial`'s by 90 lines,
    most of them the multiplier.
  - The test is red with the preset put back to `idiv`/`irem` ("imul must be
    Hardware, or this IS ep4cgx150Serial").
  - `system-configuration.md`'s compute-unit table still said "ICU
    (idiv+irem)" and is corrected.
- **Not run on hardware.**

Guard: `JopConfigTest` "ep4cgx150HwMath differs from its base — imul is the
whole point".
