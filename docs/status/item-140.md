# ~~Item 140~~ — `make -C java/apps/<X>` did not rebuild JOPizer, so a LINKER change silently did not take effect — **FIXED 2026-09-04**

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 140](../current-status.md#item-140).


**Found 2026-09-03** while bisecting [item 136](../current-status.md#item-136), and it produced an
impossible result rather than a wrong one, which is the only reason it was
caught.

`make -C java runtime && make -C java/apps/JvmTests` rebuilds the runtime and
relinks the application. It does **not** rebuild `java/tools/dist/jopizer.jar`.
So a change to the linker — `StringInfo.java`, `JopClassInfo.java`, anything
under `java/tools/src/com/jopdesign/build/` — is compiled into nothing, every
timestamp looks fresh, and the build exits 0.

The observed shape: `StringInfo.java` was reverted to the unfixed layout, the
app was rebuilt without `make -C java tools`, and the run reported
`StringLiteral ok` **with no MISS lines** — a result that cannot happen with the
defect present. The image told the truth where the source did not:

```
$ command grep -c 'OFF_TYPE: IS_OBJ' java/apps/JvmTests/DoAll.jop
374                      # from a jopizer.jar built 40 minutes earlier
$ command grep -n 'STR_OBJ_LEN =' .../StringInfo.java
37:     final static int STR_OBJ_LEN = 2+2+1;      # the source says otherwise
```

**This is a DIFFERENT trap from the one already recorded.** The known GOTCHA is
that `make -C java all` does not reliably rebuild apps, giving a stale `.jop`;
its fix is `make -C java runtime && make -C java/apps/<X> clean && make ...`,
which is exactly the incantation used here — and it is not enough, because the
staleness is one level further up, in the tool that produces the `.jop`.

**Why it is dangerous rather than annoying.** A linker change that appears to
work is how a false conclusion gets committed. Had the stale jar happened to
agree with the source, nothing would have looked wrong. Four other runs in the
same bisect did include `make -C java tools` and their results stand — that was
luck of habit, not a property of the build.

**FIXED 2026-09-04, and the structure turned out to be simpler than assumed.**

Looking before prescribing changed the fix. The app Makefiles have **no file
targets at all** — `classes:`, `preprocess: classes` and `jop: preprocess` are
phony-style and always run — so the app itself never goes stale. The staleness
was entirely in the jar, which lives in another directory and was never invoked
or checked: the app simply ran JOPizer from whatever was on disk.

`java/tools/dist/jopizer.jar` is already a proper file target over
`find $(SRC_DIR) -name '*.java'`, so the sub-make is incremental. That makes the
fix a single line rather than a dependency graph: `java/config.mk` — which all
eight apps include — declares

```make
.PHONY: tools-fresh
tools-fresh:
	@$(MAKE) -s -C $(TOOLS_DIR)

jop: tools-fresh
```

A rule with no recipe only ADDS a prerequisite to the `jop` target each app
defines later, so one declaration covers all eight.

**Measured, because "always rebuild the linker" sounds expensive and is not:**

| case | cost |
|---|---|
| jar up to date | **28 ms** — a stat and "nothing to be done" |
| after touching a linker source | 1620 ms |

**Red before green, through the documented workflow.** A marker was added to
`StringInfo.dump`, then `make -C java runtime && make -C java/apps/Smallest
clean && make ...` — the incantation the old GOTCHA prescribes:

```
before: marker in emitted .jop: 0     <- the change did not reach the image
after:  marker in emitted .jop: 67
```

**One trap on the way, worth recording.** The first version made `tools-fresh`
the DEFAULT GOAL for every Makefile including `config.mk` — a rule defined in an
include becomes the default if it is the first target make sees, and
`java/runtime` includes this file too, so `make -C java runtime` started trying
to build the tools with `TOOLS_DIR` unset. Fixed with `.DEFAULT_GOAL :=` after
the block, which hands the choice back to the including file's own first target.

**Guarded** in `check-generated-deps.sh`. The obvious check — `make -pn jop |
grep tools-fresh` — reads the real rule database but still executes sub-makes,
so it recursed into `java/tools`, emitted a 200-line dump, and gave an
ORDER-DEPENDENT answer: it reported PerfTest failing on one run and passing on
the next with the edge present both times. A flaky guard is worse than none, so
it asserts the three facts that produce the edge instead — the declaration in
`config.mk`, each app's include, each app's `jop` target — which is
deterministic and needs no build. Proved red by commenting out the declaration,
and again by removing one app's include.
