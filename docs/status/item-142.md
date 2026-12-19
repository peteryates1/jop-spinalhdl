# Item 142 — ~~the linked image's `<clinit>` ORDER is decided by hash iteration order~~ — CLOSED 2026-12-09: a name-ordered dependency sort, superclass first

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 142](../current-status.md#item-142).


**Raised 2026-09-04.** `OldClinitOrder.findOrder()` is a topological sort over
`clinit`, a Map keyed by `OldClassInfo`:

```java
Set cliSet = clinit.keySet();     // iteration order is not defined
```

Classes with no remaining dependencies are appended **in map iteration order**,
so every tie is broken by hashing rather than by anything meaningful. The result
is a valid topological order — one of many — and which one you get depends on
the JVM's iteration order for that map.

**How it surfaced.** Moving `jopizer.jar` out of `java/tools/dist` and giving
each jar its own classes directory (commit `d31ee3b`) changed what is on the
tool classpath. That alone permuted the `<clinit>` list and changed **every**
`.jop` image by 559 bytes — same (address, class) pairs, different order,
identical file size. A pure build-layout change altered the linked program.

**Why that is only half safe.** Any topological order satisfies the
dependencies the analyser FOUND. If a `<clinit>` depends on another class in a
way the analysis misses, the old order was correct by luck and the new one may
not be. Nothing checks the analysis for completeness, and the failure mode is a
board that does not boot — after the image has been signed off.

**Measured, not assumed:** the order is deterministic for identical inputs (two
clones at different paths produced byte-identical images), so this is not
run-to-run flakiness. It is *input*-sensitive in a way nobody would predict.

**Validated after the change:** DoAll 68/68 on EP4CGX150, Wukong and
Colorlight i5 with the reordered image, so the current order is good on all
three. That is evidence, not a guarantee — the next classpath change reshuffles
it again.

**Fix direction.** Make the tie-break explicit and stable — sort by class name
before appending, or use a `LinkedHashMap`/`TreeMap` keyed on the name — so the
image stops depending on hashing. That makes images reproducible across tool
layouts, and it makes any future change in behaviour a real change rather than a
reshuffle. Separately, the dependency analysis deserves a check: if the order is
arbitrary among valid orders, the build should be able to say so.

**Closed 2026-12-09.**

- **Why the order moved.** The map was keyed by `OldClassInfo`, which hashes
  by identity, so ties were broken by JVM identity hashes. Even the same jar
  invoked two ways gave different tables. Under `-XX:hashCode=2` and `=3`,
  DoAll's image differed from the default link by 22 lines, all in the
  `<clinit>` table; nothing else in the image depends on hashing.
- **The order now.** `findOrder()` repeatedly takes the ready class whose
  name sorts first. A cycle error names its classes.
- **The analysis gained what it missed.** A superclass with a `<clinit>` is
  now a dependency of its subclass (JLS 12.4.2).
- **A probe for missing dependencies.** `-Djop.clinit.tiebreak=reverse`
  takes the name that sorts last, so an app linked both ways shows whether
  its order is only accidentally right. DoAll passes 68/68 in JopSim both
  ways.
- **Every app's table reordered:** the runtime's `com.jopdesign.*` first,
  then `java.*`, then the app's own. Sixteen apps were compared with HEAD's
  linker, and none changed its dependency set.
- **RTL:** `JopJvmTestsBramSim` gives 68/68 at 44,477,651 cycles, unchanged.
  The image differs only in the 20 table lines.
- **Left open:** dependencies through inherited static methods, and through
  virtual or interface dispatch, are still not analysed. The reverse probe
  is how to find them.

Guard: `.github/scripts/check-clinit-order.sh`, run in CI on the baseline
DoAll entry. It requires:

- byte-identical DoAll images under three hash modes;
- a different image with the reverse tie-break;
- seven dependencies from DoAll's sources first in both images;
- a superclass fixture (`fixtures/clinit-order`) first in both.

Proved red on HEAD, and by two scratch edits: the superclass dependency
removed, and the analysis emptied.
