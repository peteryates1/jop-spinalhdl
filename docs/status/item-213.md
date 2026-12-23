# Item 213 — The toolchain to Java 8: JOPizer on BCEL 6, the runtime and apps at `-target 8`, no separate JDK 8

Opened 2026-12-23 as step 1 of the platform plan
([platform-roles-and-generic-layer.md](../architecture/platform-roles-and-generic-layer.md#the-plan)).
Summary and current state: [item 213](../current-status.md#item-213).

---

## Why

- javac stopped producing `-target 6` in JDK 12 and `-target 7` in JDK 20.
  Eclipse 4.33 accepts 8 and up only. Every runtime and app build here still
  needs a separate JDK 8 (`TARGET_JDK_HOME`, from `setup/host.toml`).
- JOPizer and PreLinker read class files with BCEL 5.2 (`java/lib/bcel-5.2.jar`,
  2006), which cannot parse the constant-pool entries of versions 51 and 52.
- [Item 179](../current-status.md#item-179)'s software remedy, inlining at link
  time, should be built on the new reader, not on 5.2.

Decided by the owner on 2026-12-23: upgrade BCEL to 6.x rather than patching
5.2, fix the deprecated calls in the same change, and work on main.

## Measured before starting (2026-12-23)

- **The linker build** (`java/tools/Makefile`: javac on `JOPizer.java` and
  `PreLinker.java`, the rest pulled in by `-sourcepath`) compiles 288 classes:
  `com.jopdesign.build` 49, `common.code` 53, `common.graphutils` 40, the rest of
  `common` and `wcet.annotations`, and 10 classes from the two copied BCEL files.
  97 source files import `org.apache.bcel`.
- **Deprecation warnings** (javac 21, `-Xlint:deprecation`): 81 in all.
  - 78 are uses of JOPizer's own deprecated class model: `JopMethodInfo` 22,
    `OldClassInfo` 20, `OldAppInfo` 18, `OldMethodInfo` 13, `AppVisitor` 3,
    `OldClinitOrder` 2.
  - 3 are BCEL's: `FieldOrMethod.getClassName(ConstantPoolGen)`.
  - BCEL 6 will add its own (`Constants` becomes `Const`, and so on).
- **Two BCEL classes are copied into the tools,** under
  `java/tools/src/org/apache/bcel/util/`. They shadow the jar's classes of the
  same name:
  - `ClassPath`: "MS FIXED: don't lookup first in current JVM class loader". It
    keeps the host JDK's classes from standing in for JOP's runtime, so the fix
    must survive.
  - `InstructionFinder`: possibly only because 5.2 used Jakarta Regexp.

  Both carry a GPL header with a 2010 copyright line, over Apache-2.0 BCEL code
  by M. Dahm (`$Id ... 2006`).
- **The version check:** `AppInfo.java:1572` rejects class files above 50.
- **Who names the jar:** `bcel-5.2.jar` appears in `java/tools/Makefile`, the
  Makefiles of eight apps, and `.github/scripts/check-clinit-order.sh`.
- **JDK 8 in CI:** one job of `ci.yml` installs it beside 17.
- **A modern javac compiles the runtime at 8.** JDK 21's javac with
  `-source 8 -target 8 -bootclasspath <empty dir>` compiles the whole runtime
  from JOP's sources (the sourcepath `gen:src/jop:src/jvm:src/jdk`, from
  `Startup.java`). That is 60 classes with no errors, `java/lang/Object.class` at
  major version 52, and only "obsolete option" warnings. The empty boot class
  path also guarantees no JDK class stands in for a JOP one. Today's JDK 8 build
  passes no `-bootclasspath`, so `rt.jar` sits beside JOP's sources and javac
  picks between them (`-Xprefer:newer`); worth confirming that nothing relies on
  that.

## The plan

Each stage lands on main behind the check named, and keeps every image
byte-identical until stage 4.

1. **The guard: an A/B linker check.** A script links the same class files with
   two linkers and compares every output byte for byte:
   - the reference `jopizer.jar` is built from a given revision in a detached
     worktree (never `git stash`);
   - the candidate is HEAD's;
   - the inputs are the apps any documented simulation loads, over the presets
     the CI differentials use.

   Before it is trusted:
   - the linker's output must be deterministic (two runs of one linker
     identical), or that is fixed first;
   - the check must fail on a deliberate one-line change to the linker's
     output (red first).

   It stays for later linker refactors, such as item 179's inliner turned off.
2. **BCEL 6.** Take the current 6.x release, record its checksum, and keep the
   Apache-2.0 NOTICE. Then:
   - replace every reference to the old jar;
   - port the API changes;
   - rebase `ClassPath`'s fix, preferably into a JOP class outside
     `org.apache.bcel`, so nothing shadows the jar;
   - drop `InstructionFinder` if BCEL 6's own does the same job;
   - restore the Apache notice on anything copied that stays.

   Check: A/B identical, `check-clinit-order.sh`, the six differentials.
3. **No deprecated calls.** BCEL 6's first. Then JOPizer's own old model: port
   its users to the `common` model, or remove the deprecation where it is still
   the only implementation. Its size is measured first; if it is large, it
   becomes its own item. Then `-Xlint:deprecation -Werror` in the tools build,
   so deprecations cannot return. Check: A/B identical.
4. **Version 52 and `-target 8`.** Accept major version 52 in `AppInfo`. Compile
   the runtime and apps with the host JDK at `-source 8 -target 8` and an empty
   boot class path. The images change here, so the checks are:
   - the six JopSim/RTL differentials;
   - DoAll and the CI simulations;
   - a hardware run on a primary board, with timing checked first.

   The linker must ignore what version 52 adds and does not need, such as
   `StackMapTable`. javac's `--release 8` cannot be used, because it refuses a
   boot class path.
5. **Remove JDK 8.** Take out `TARGET_JDK_HOME` (the Makefiles, `host.mk`,
   `setup/host.toml`), the CI job's JDK 8, and the docs that ask for it. Check:
   a cold clone builds and passes with only the host JDK.

## Progress

### Stage 1, the A/B check: done 2026-12-23

`.github/scripts/check-linker-ab.sh [<rev>]`, run by hand. It takes about
7 minutes, so it is in neither `make check-build` (seconds) nor CI.

- **What it compares.** PreLinker's whole output directory, plus the `.jop`
  with JOPizer's side files (`.txt`, `.link.txt`, `.stats.txt`) and anything
  else either step writes; their console logs are left out. Each input is
  compiled once by its own Makefile's `classes` target, copied, and linked by
  each linker from the same absolute paths and working directory.
- **The reference** comes from `git archive` of `java/tools`, `java/lib` and
  `java/runtime` at the revision, rather than from a worktree. That leaves
  nothing registered to clean up, and the working tree is never touched. Both
  jars are built by the host javac against one `Const.java`. The `Const` fields
  the linker uses are the same in every current configuration; the two that
  vary (`METHOD_CACHE_BYTES`, `METHOD_MAX_SIZE`) appear only in comments.
- **Inputs: 31.**
  - The 24 app/configuration pairs CI links, in `ep4cgx150Serial`, its
    `stack=2048` variant, and `wukongDdr3`.
  - 7 that the docs build outside CI: NetTest, DhcpTest and HttpServer (the
    network and FAT32 libraries), Smallest, ZeroBench, GcPauseTest, and
    JbeBench's LoopKfl. They are built in `ep4cgx150DbFull`,
    `colorlightDbI5Eth` and `colorlightDbI9PlusSdram`.
  - The linker reads the same four `jop-linker.properties` values in all 70
    configurations built here. So its output depends on the class files alone,
    and the inputs are chosen for variety of code.
- **Determinism, measured first.** HEAD (cfea68b2) was run against itself on
  the first 24 inputs, 1855 files: all identical. Each was identical again
  with every identity hash 1 (`-XX:hashCode=2`), which the check repeats on
  every input of every run. So the linker's output is a function of its input
  over the whole set, not only in DoAll's `<clinit>` table, which is item
  142's check.
- **Red first,** with each fault in the working tree and restored by
  `git checkout`:
  - (a) the `<clinit>` table's count written one too high: all 24 inputs
    DIFF, in the `.jop` alone;
  - (b) `-instsize` written for `-instSize`: all 24 DIFF, in `.link.txt`
    alone. So the side files are compared, not only the image.
- **It links as the build does.** The reference link of DoAll and HelloWorld
  is byte-identical to the images `make -C java/apps/...` builds.
- **Green:** 31 inputs, 2385 files, identical; 6 min 46 s.
- **Side effect.** Like any build, it runs `make -C java tools runtime` for
  each configuration, which rebuilds `build/java/tools/jopizer.jar` from the
  working tree.

Next: stage 2, BCEL 6.

## Done when

- JOPizer and PreLinker run on BCEL 6 with no deprecated calls, enforced by
  `-Werror`.
- The runtime and apps compile at `-target 8` with the host JDK.
- The differentials and a hardware run pass.
- `TARGET_JDK_HOME` and CI's JDK 8 are gone.

The guard is the A/B check plus `-Xlint:deprecation -Werror`.

## Open questions

- **Java 8 language features stay with step 5.** Lambdas and default methods
  need linker work. This item only makes the version-52 class files javac emits
  for Java 6-level source link.
- **Beyond 8:** javac 21 already warns that `-source 8` will go. A later target
  (11 or above) needs the linker to handle nest-based access
  (`NestHost`/`NestMembers`) and string concatenation through `invokedynamic`
  (avoidable with `-XDstringConcat=inline`). Not this item.
- **The other old jars:** `log4j-1.2.15.jar` and `jgrapht-jdk1.5.jar` are old
  too; not this item unless BCEL 6 forces them.
