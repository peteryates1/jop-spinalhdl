# Item 144 — ~~The Java tools are per-configuration only because javac inlines constants~~ — DONE

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 144](../current-status.md#item-144).


> **CORRECTED 2026-09-10 (audit of closed items).** The item is sound — the built
> `jopizer.jar` contains no `Const.class` (`unzip -l` confirms) — but a **guard
> now argues the opposite**: `check-no-intree-jop-path.sh` still explains itself
> with *"jopizer.jar embeds Const.class … so it is a PER-CONFIGURATION
> artefact"*, which this item made false. The guard's assertion still works;
> only its stated reason misleads. Corrected 2026-09-10.

> **Closed 2026-09-04.** JOPizer is now ONE artefact that is told which machine
> it is linking for. It lives in `build/java/tools/jopizer.jar` and contains no
> `Const.class`.

**What it was.** `JopMethodInfo` read `Const.METHOD_MAX_SIZE`, derived from the
preset's method cache. `Const`'s fields are `static final int`, so javac
**inlines** them: the limit was baked into the class file, jopizer.jar became a
per-configuration artefact, and in one shared location it went stale in a way
make could not see — the current config's `Const.java` is older than the jar the
previous config left behind, so a preset switch rebuilt nothing. Reproduced:
build A ran 2 compile steps, building B ran **0**, and B linked with A's
constants.

**The whole dependence was four values** — `METHOD_MAX_SIZE`,
`METHOD_MAX_LOCALS`, `METHOD_MAX_ARGS` (JopMethodInfo) and `MEM_TM_MAGIC`
(ReplaceAtomicAnnotation). `ConstGenerator` now emits them as data beside
`Const.java` (`jop-linker.properties`), and `com.jopdesign.build.LinkerConfig`
reads them at runtime from `-Djop.linker.config=<file>`, which every app
Makefile passes. **No defaults**: linking with another machine's limits yields
an image whose methods cannot be invoked, discovered on hardware rather than at
link time.

Verified: every app image is byte-identical to the compiled-in version
(`DoAll.jop` 2,954,863 bytes), and `jopizer.jar` carries no `Const.class`.

**A second defect found while testing this, and fixed.** JOPizer ended with
`catch(Exception e) { e.printStackTrace(); }` — every link error was printed and
then swallowed, so it **exited 0 and left a zero-byte `.jop`**. The build
reported success. It now removes the partial file and exits 1: leaving it means
the next make finds a `.jop` newer than its prerequisites and skips the
rebuild, so one failed link silently poisons every build after it. Found only
because the "missing config must fail loudly" test asserted on the exit status
as well as the message.

**JopSim stays per-configuration, deliberately.** Its 38 `Const` references are
the I/O map — `IOSimMin` models the addresses the hardware decodes. That is not
a tool setting the simulator should be handed; it is the machine being
simulated. It also produces no artefact anything else consumes, so a stale one
misleads a person reading its output rather than corrupting a build. It keeps
`build/<config>/java/tools`.
