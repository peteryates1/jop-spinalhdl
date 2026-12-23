# Item 213 — ~~The toolchain to Java 8: JOPizer on BCEL 6, the runtime and apps at `-target 8`, no separate JDK 8~~ — CLOSED 2026-12-23: the linker on BCEL 6.14.1 reads version 52; the runtime and apps compile with the host's javac at `-target 8`; no JDK 8 anywhere

Moved out of `docs/current-status.md` on 2026-12-23 when it closed ([item 155](../current-status.md#item-155)): its entry in the index is [item 213](../current-status.md#item-213).

Opened 2026-12-23 as step 1 of the platform plan
([platform-roles-and-generic-layer.md](../architecture/platform-roles-and-generic-layer.md#the-plan)).

> **CLOSED 2026-12-23.** Five stages, each on main behind its check:
>
> 1. `check-linker-ab.sh` links 31 inputs with two linkers and compares 2385
>    files byte for byte. It was proved red twice, and showed the linker is
>    deterministic under identity hashing.
> 2. JOPizer and PreLinker run on BCEL 6.14.1. All 31 images are
>    byte-identical to BCEL 5.2's.
>    - `Bcel5Attributes` keeps JOP's attribute readers working.
>    - `TransitiveHull` avoids BCEL 6's inverted `ClassSet.add`.
> 3. No deprecated calls are left, and `-Xlint:deprecation -Werror` keeps it
>    so. JOP's old class model is all of JOPizer, so its marks came off; it
>    was not ported.
> 4. The runtime and apps compile with the host's javac at `-source 8
>    -target 8`, with an empty boot class path. The linker reads version 52
>    and refuses `invokedynamic` by name.
>    - JDK 8's `rt.jar` had been supplying three annotation types; the
>      runtime now declares them.
>    - Images change only by javac 9+'s bytecode (DoAll 23 words smaller).
>      CI's JDK 17 and JDK 21 build the same image.
>    - Every CI job that runs an image passed, and DoAll passed 68 of 68 on
>      the EP4CGX150 with timing met.
> 5. JDK 8 is gone from CI and from `setup/host.toml`. A cold clone with only
>    JDK 21 builds and passes.
>
> Guard: `.github/scripts/check-target-javac.sh` (`make check-build`), the
> tools' `-Xlint:deprecation -Werror`, and `.github/scripts/check-linker-ab.sh`
> (by hand, for linker refactors). The summary this item had in `current-status.md` is folded
> into the stage sections below.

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

### Stage 2, BCEL 6: done 2026-12-23

- **The jars.** BCEL 6.14.1, released 2026-11-30, needs Apache Commons Lang
  3.22.0 and Commons IO 2.22.0 at run time. The last dependency-free 6.x
  release, 6.5.0, predates the fix for CVE-2022-42920 (in 6.6.0).
  - All three came from Maven Central, matched their published SHA-1, and
    carry good signatures from a key in Apache Commons' `KEYS`.
  - `THIRD-PARTY.md` records them with their SHA-256 sums. Each ships its own
    `LICENSE` and `NOTICE`.
  - `java/lib/jars.mk` is now the one list of the linker's jars. The old jar
    was named in ten places: nine Makefiles and `check-clinit-order.sh`, which
    now asks the tools Makefile.
- **The copies.** `ClassPath`'s fix became
  `com.jopdesign.common.bcel.JopClassPath`, a subclass that overrides both
  `getInputStream` methods, so nothing shadows the jar. BCEL 6 still asks the
  host class loader first. `InstructionFinder`'s copy is gone: 5.2's own
  already used `java.util.regex`, and BCEL 6's behaves the same on all 31
  inputs.
- **JOP's attribute readers went dead.** BCEL 6 parses annotations,
  `EnclosingMethod` and `StackMapTable` itself, and consults a registered
  reader only for names it does not know. So JOP's readers would never run,
  and every `instanceof` on JOP's attribute classes in the common model would
  quietly fail. That includes the reference finder `AppLoader` uses to decide
  which classes to load. DoAll's inputs carry 1336 `StackMapTable`,
  19 `EnclosingMethod` and 8 `RuntimeVisibleAnnotations` attributes.
  - `Bcel5Attributes.downgrade()` rebuilds, after each parse, every attribute
    BCEL 5.2 did not know (it knew 12) from its own bytes. It goes through
    JOP's reader if one is registered, or becomes `Unknown`.
  - It runs at both parse sites: `AppInfo`, and `JopRepository` (BCEL's
    repository with the call in `storeClass`) for `OldAppInfo` and
    `TransitiveHull`.
  - As under 5.2, PreLinker gets JOP's classes and JOPizer gets `Unknown`,
    because `USE_RTTM` is false and registers nothing.
  - The readers implement `JopAttributeReader`, not BCEL's deprecated
    `AttributeReader`.
  - The 14 visitor methods BCEL 6 added fail loudly if they are ever reached.
- **A BCEL bug.** In BCEL 6.12 to 6.14, `ClassSet.add()` returns true when the
  class was already present (`putIfAbsent(...) != null`). `TransitiveHull`
  therefore never queued a new class, and re-queued every one it had seen
  until JOPizer's heap was gone. `TransitiveHull` now keeps 5.2's `ClassSet`
  and `ClassQueue`, with the same `HashMap` order. The bug is not yet reported
  upstream.
- **A method body replaced whole** (`InjectSwap`). Its local variables still
  pointed into the disposed list: BCEL 5.2 wrote a length of 65535, and BCEL 6
  threw a `NullPointerException`. `MethodCode.setInstructionList` now retargets
  them to the new list.
- **Smaller changes:**
  - `FrameFrame`'s accessors became BCEL 6's static `Frame.getThis()` and
    `setThis()`.
  - The tools build now compiles each jar into an empty directory. The
    deleted copies' classes had stayed in `jopizer.jar` and shadowed BCEL 6's.
- **A/B against 65d28159 (BCEL 5.2):**
  - Identical: all 31 images, and every `.link.txt` and `.stats.txt`. The
    linker stays deterministic under `-XX:hashCode=2`.
  - Different, in two debug outputs that nothing reads:
    - PreLinker's class files, only in `LocalVariableTable` lengths. These are
      the `this` and argument tables MethodGen makes for each method PreLinker
      writes back, and all 4580 differing `javap` lines are such rows. A
      one-instruction method goes from length 0 to 1, which BCEL 6 gets right.
      A range ending at the last instruction is one shorter; both are legal.
    - The `.jop.txt` listing: BCEL 6's `toString` format (`maxStack` for
      `max_stack`, full type names, attribute headings), plus those lengths.

  So the images are byte-identical, as the plan requires. The next A/B
  reference is this commit, which makes stage 3 identical everywhere.
- **Checks:**
  - `check-clinit-order.sh` passes.
  - All six JopSim/RTL differentials pass, run as `ci.yml` runs them.
    GenBarrierTest needs `RETENTION_FIELDS="f p c x"`, which its CI step sets;
    without it, `f` differs by 64 words, which is item 205's stale-stack
    effect.
  - `make check-build` passes.
- **Deprecations now: 201.**
  - BCEL 6: 123. `Constants` 96, `Attribute`'s protected fields 16,
    `InstructionConstants` 10, `FieldOrMethod.getClassName` 1.
  - JOP's old model: 78, unchanged.

  The linker build is 284 classes.

### Stage 3, no deprecated calls: done 2026-12-23

- **BCEL 6's 123.**
  - `Constants` became `Const` in 35 files.
    - `JopClassInfo` also imports JOP's generated `com.jopdesign.sys.Const`,
      so it names BCEL's in full.
    - `OpcodeStats` uses `Const.getOpcodeName()` and `OPCODE_NAMES_LENGTH`,
      because the array is no longer public.
  - `InstructionConstants` became `InstructionConst` in
    `ReplaceAtomicAnnotation`.
  - `Attribute`'s protected fields gave way to their getters in six of JOP's
    attribute classes.
  - `FieldOrMethod.getClassName(cpg)` became the field reference's
    `ObjectType`, in `ReplaceNativeAndCPIdx`. A field reference names a class,
    never an array.
- **JOP's old model: 78 uses, plus 7 `dep-ann` warnings.**
  - Measured first: the deprecated classes and their users are 6806 lines in
    26 files, which is all of JOPizer. Porting it to `com.jopdesign.common`
    would mean rewriting the linker.
  - Item 179's inliner does not need that port: it can be a PreLinker pass,
    and PreLinker already uses the common model.
  - So, as the plan allowed, the marks came off `OldAppInfo`, `OldClassInfo`,
    `OldMethodInfo`, `JopMethodInfo`, `AppVisitor`, `OldClinitOrder` and
    `TransitiveHull`. Each now has a note saying why, and keeps what its mark
    recommended.
  - No item is open for the port.
- **JopSim.** It had one deprecated call: `Class.newInstance()` for
  `-Dioclass`, which is now `getDeclaredConstructor().newInstance()`.
  - The surrounding `catch (Exception)` still falls back to `IOSimMin`.
  - Checked by hand: with `-Dioclass=IOSimMin`, HelloWorld prints with no
    exception. With an unknown class, it reports `ClassNotFoundException` and
    falls back, as before. No differential passes `-Dioclass`.
- **The guard.** `java/tools/Makefile` builds all three jars with
  `JAVAC_FLAGS := -encoding Latin1 -Xlint:deprecation -Werror`.
  - Proved red: `new Integer(1)` planted in `JopWriter` stopped the tools
    build with "warnings found and -Werror specified" (exit 2).
  - JDK 17 (CI's) and JDK 21 (this host's) both build all three clean, with
    `deprecation`, `dep-ann` and `removal` enabled.
  - Jopa still builds with no preset, as CI builds it.
- **A/B against c6ed3476:** 31 inputs and 2385 files identical, each
  repeatable under `-XX:hashCode=2`.

### Stage 4, version 52 and `-target 8`: done 2026-12-23

- **The compile.** `java/config.mk` now holds the target javac for the
  runtime and all eight app Makefiles:
  - `TARGET_JAVAC ?= javac`, which is the host's javac, the JDK that runs the
    tools;
  - `TARGET_JAVAC_FLAGS := -source 8 -target 8 -bootclasspath '' -encoding
    UTF-8 -Xlint:-options`.

  The nine Makefiles lost their `TARGET_JDK_HOME` lines and their
  `include host.mk`, which nothing else there used.
  - The empty boot class path means JOP's runtime is the whole library javac
    sees. javac 8, 17 and 21 all stop at "Unable to find package java.lang"
    when nothing supplies it, so none of them falls back to the JDK.
  - `-encoding UTF-8`: 71 target sources are UTF-8 with non-ASCII bytes, some
    in string literals that reach the image, so the host locale no longer
    decides.
  - The runtime's `.built` stamp now also depends on `config.mk` and its own
    Makefile, so a flag change recompiles it. Before, the runtime said "nothing
    to be done" and kept JDK 8's classes.
- **What `rt.jar` had been supplying: three annotation types.** With the empty
  boot path, DoAll's compile failed with 12 "cannot find symbol" errors on
  `java.lang.Override`, `Deprecated` and `SuppressWarnings`, used by
  `BigInteger`, `BigDecimal`, `Arrays` and `Collections`. JOP's runtime now
  declares them, written fresh under the project's licence, with the JDK's
  retention: `Override` and `SuppressWarnings` at source, `Deprecated` at
  runtime. None reaches an image or PreLinker's output, because a class file
  names an annotation only by a descriptor string. Nothing else was missing.
- **The linker.** `AppInfo` reads class-file versions up to 52. The check now
  refuses, by name, the constant-pool entries `invokedynamic` needs
  (MethodHandle, MethodType, InvokeDynamic; Dynamic, Module and Package come
  later), and versions above 52.
  - Red first: DoAll compiled at `-target 8` stopped at "Classfiles with
    versions 51.0 (Java 7) and above are currently not supported!"
  - A lambda cannot be compiled against JOP's runtime, which has no
    `java.lang.invoke`: javac stops with "class file for
    java.lang.invoke.MethodHandles not found". Compiled against the JDK and
    linked, it is refused: "Class test.Lam has a CONSTANT_InvokeDynamic
    constant (entry 7): it uses invokedynamic ... which JOP cannot run."
  - With the check turned off, stage 2's visitor guard still stops it, but its
    message blames `Bcel5Attributes`. So the check is the clearer first line,
    not the only one.
  - BCEL 6's `ConstantPool.getConstant(i)` throws on the empty slot after a
    long or double, so the check reads the raw array.
  - New attributes need nothing new: `Bcel5Attributes.downgrade` makes them
    unknown, as before. JDK 21 writes `MethodParameters` (56 in DoAll's
    classes) on inner-class constructors and enum `valueOf`, where javac marks
    parameters as mandated; JDK 17 does not. It changes no image.
- **What changes the image** (DoAll, ep4cgx150Serial):

  | javac, flags | words | image |
  |---|---|---|
  | JDK 8, `-target 1.6`, `rt.jar` (before) | 75760 | reference |
  | JDK 8, the new flags | 75760 | identical |
  | JDK 17, the new flags (CI) | 75737 | differs |
  | JDK 21, the new flags (this host) | 75737 | identical to JDK 17's |

  - So version 52, the empty boot path and the annotation types change
    nothing. The change is javac 8 against javac 9 or later, which emit
    different bytecode for the same source:
    - 29 redundant `checkcast`s dropped, all in `Arrays`;
    - an enum's `values()` array built in a `$values()` helper
      (`ElementType`, `RetentionPolicy`);
    - anonymous classes no longer marked `final`. The build pipeline reads
      no class's `final` flag; its one `isFinal()` call is on static fields;
    - a different constant-pool order, so 146 `ldc` are the wide `ldc_w`
      against 67. That alone explains the one moved handler range (in
      `BigDecimal`) in the method-by-method comparison.
  - CI (JDK 17) and this host (JDK 21) build the same image.
  - The JVM that runs the linker: JDK 17 and JDK 21 give the same image words.
    They differ only in some `//` comments in the `.jop`, because JDK 19
    changed how `Float` and `Double` print. The JvmTests Makefile said this
    JVM "sets the image LAYOUT"; that is corrected.
- **Default and static interface methods already work, in JopSim.** They
  compile against JOP's runtime and link with no change. Four dispatch cases
  printed the right values: through the interface, overridden in a subclass,
  a default overriding a default, and a direct call. No suite test covers
  them, so this is an observation, not support.
- **The guard: `check-target-javac.sh`**, in `make check-build`.
  - It asks each of the nine Makefiles, through `make -n` with `TARGET_JAVAC`
    set to a sentinel, for the compile it would run. Each must use the
    sentinel with the whole flag string, and none may run a javac of its own.
  - Then it compiles a probe with those flags: one naming
    `java.util.concurrent.ConcurrentHashMap` must fail, and the same probe
    without that field must compile.
  - Proved red in a copy of `java/` on four defects, each alone:
    - the `-bootclasspath ''` deleted;
    - JDK 8's `rt.jar` as the boot path, the build as it was until today;
    - one app spelling its own flags;
    - one app calling `javac` directly.
- **`check-linker-ab.sh`** cannot take a reference from before this stage: its
  inputs are version 52 now, and that linker refuses them. Its header says so.
- **Checks, all passing.** Every `ci.yml` job that builds or runs an image was
  run here from `ci.yml` itself, each step with its own `env:`.
  - `card-table-tests`, all three groups:
    - the six JopSim/RTL differentials (GenBarrierTest with its
      `RETENTION_FIELDS`, TimerIntTest at both clocks, StackLimitTest,
      ExcIntTest, ArrayCastTest);
    - the image-constants check;
    - tenure drift on the RTL and on JopSim;
    - the component and SMP sims.
  - `jvm-suite-sims`, all four entries:
    - DoAll 68 of 68 on the baseline, the microcode fallbacks and all compute
      units;
    - DeepAll 4 of 4;
    - SpOvAll, SpOvWrap and SpOvTwice;
    - SmpGcTest on two cores;
    - DeepAll at 2048 words;
    - `check-clinit-order.sh`.
  - `readme-walkthrough`, steps 1-8.
  - Outside CI:
    - `make -C java jopsim-doall` (68 of 68), `jopsim-gc`, `jopsim-timer` and
      `jopsim-smp`;
    - the three suites that load `Smallest/HelloWorld.jop` (`JopCoreTest`,
      `JopCoreWithSdramTest`, `JopFileLoaderSpec`), 10 tests. CI leaves them
      out because they needed JDK 6.
  - `make check-build`.
- **Hardware: EP4CGX150 (DB_FPGA), `ep4cgx150DbFull`, DoAll 68 of 68**,
  2026-12-23. `hw_verify.py` recorded `timing=MET`. The bitstream is the one
  that passed DoAll on 2026-12-19, and is no older than its RTL. Worst slack
  is +0.088 ns, over the 63 entries of its timing summary. The image is 75738
  words, against 75761 then: the same 23-word drop as on ep4cgx150Serial.

### Stage 5, no JDK 8: done 2026-12-23

- **CI.** `readme-walkthrough`, `jvm-suite-sims` and `card-table-tests` each
  lost their JDK 8 step. The first two also lost a second "JDK 17" step that
  existed only to restore 17 after it. Seven `TARGET_JDK_HOME` step
  environments went too. Every job that builds Java now sets up JDK 17 alone.
  - `simulation-tests` still leaves out the three suites that load
    `Smallest/HelloWorld.jop`. Its comment blamed JDK 6. It now says that
    they need only a build step, since JDK 17 builds the apps.
- **The setup.** `setup/host.toml`'s `[jdk]` table, which named JDK 8 and 17,
  is gone; nothing had read it since stage 4. `host.mk` and
  `docs/build-structure.md` no longer name `TARGET_JDK_HOME`.
  `test_jop_setup.py` keeps a `[jdk] "8"` entry as fixture data for the
  generic lookup; it names no real JDK.
- **Check: a cold clone of c8ad15a5** with only JDK 21 on the path, and with
  `TARGET_JDK_HOME` and `JAVA_HOME` unset:
  - the README walk-through, steps 1-8, from the microcode to the two-core
    GC sim;
  - DoAll built, and 68 of 68 on JopSim;
  - SpOvWrap on the RTL (`JopJvmTestsBramSim`), "StackOverflowError
    reported";
  - `make check-build`.

  No log names a JDK 8 or `-target 1.6`, and all 378 of DoAll's classes are
  version 52.

### CI red for two pushes, from stage 1's script: fixed 2026-12-23

- **What failed.** CI's `simulation-tests` job failed on d72a1e31 (stages 1-3)
  and on 53972544 (stage 4), in `PresetSelectionTest`: "no listed preset is
  referenced by a flow". Every other job passed.
  - `check-linker-ab.sh` linked DhcpTest in `colorlightDbI5Eth`.
  - The test counts any non-comment mention of a preset under
    `.github/scripts` as a flow selecting it.
  - `docs/measurement-presets.md` lists that preset as driven by hand.
- **Why it was missed.** The local checks ran the image jobs, never the unit
  suites, which read the repository's scripts and docs.
- **The fix.** DhcpTest now links in `ep4cgx150DbFull`, beside NetTest and
  HttpServer. For the linker, the preset supplies only `Const`. The row
  stays, because that preset's bitstream is still built by hand.
  - `PresetSelectionTest` passes.
  - The whole `simulation-tests` job, run from `ci.yml`, passes: 12
    hardware-layer tests and 1099 others.
  - `check-linker-ab.sh HEAD` passes: 31 inputs and 2385 files identical,
    DhcpTest included, each repeatable under `-XX:hashCode=2`.

## Done when

- JOPizer and PreLinker run on BCEL 6 with no deprecated calls, enforced by
  `-Werror`.
- The runtime and apps compile at `-target 8` with the host JDK.
- The differentials and a hardware run pass.
- `TARGET_JDK_HOME` and CI's JDK 8 are gone.

The guards are the A/B check, `-Xlint:deprecation -Werror`, and
`check-target-javac.sh`.

## Open questions

- **The HelloWorld suites in CI: done 2026-12-23, after closing.**
  `JopCoreTest`, `JopCoreWithSdramTest` and `JopFileLoaderSpec` load
  `Smallest/HelloWorld.jop` and had run in no CI job. JDK 6 was the reason.
  - `simulation-tests` now builds the image, then runs `jop.utils.*` and the
    two `jop.system` suites by name. Run from `ci.yml` here: 1109 tests,
    against 1099 before.
  - `check-test-packages.sh` no longer excludes `jop.utils`. It also fails
    when `ci.yml` names a `jop.*` class that no source declares, because a
    renamed suite drops out of a named filter with exit 0. It was proved red
    on both.
- **Java 8 language features stay with step 5.** Lambdas and method
  references need linker work. Default and static interface methods already
  ran correctly in JopSim (stage 4); turning that into support needs a test in
  the JVM suite, which runs on the RTL and on hardware. This item only makes
  the version-52 class files javac emits link.
- **Beyond 8:** javac 21 already warns that `-source 8` will go. A later target
  (11 or above) needs the linker to handle nest-based access
  (`NestHost`/`NestMembers`) and string concatenation through `invokedynamic`
  (avoidable with `-XDstringConcat=inline`). Not this item.
- **The other old jars:** `log4j-1.2.15.jar` and `jgrapht-jdk1.5.jar` are old
  too; not this item unless BCEL 6 forces them.
- **One class model or two.** JOPizer runs on the old model, and PreLinker on
  `com.jopdesign.common`. Porting JOPizer would rewrite 6806 lines in 26 files.
  It is not this item, and no item is open for it.
- **JOP's attribute classes, or BCEL 6's.** `Bcel5Attributes` keeps the common
  model on JOP's own annotation, `EnclosingMethod` and `StackMapTable` classes.
  Moving its users to BCEL 6's classes would remove the shim, with the A/B
  check as the guard. Not needed for any stage here.
