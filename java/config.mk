# SPDX-License-Identifier: GPL-3.0-or-later
# This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
# Processor (Martin Schoeberl et al.). Authorship: see the git history.

# ---------------------------------------------------------------------------
# Shared build configuration for the Java/JOP tree.
#
# Included by java/Makefile, java/runtime/Makefile and every java/apps/*/Makefile.
# Each includer sets JAVA_DIR (path to java/) and PROJECT_ROOT (repo root)
# before including.
#
# WHAT THIS EXISTS FOR. Const.java is generated from JopConfig and is PER
# CONFIGURATION -- ep4cgx150Serial and wukongSmp differ in SUPPORT_FLOAT today
# and will differ in more. It was generated into java/runtime/src, a source tree
# shared by every configuration, so whichever build ran last decided what every
# subsequent .jop contained. See docs/current-status.md item 60.
#
# BUILDTREE=1 puts Const.java, the compiled classes and the .jop images under
# build/<config>/java/ instead. Opt-in, and the default is byte-for-byte the old
# behaviour, so nothing that is not converted changes.
# ---------------------------------------------------------------------------

JOP_PRESET ?= ep4cgx150Serial

# The components plugged into components/ (status item 220, step 3.8): their Scala
# and presets decide Const.java, and their Java is there for an app or the
# simulator that names it.
JOP_COMPONENTS     ?= $(PROJECT_ROOT)/components
COMPONENT_JAVA     := $(abspath $(wildcard $(JOP_COMPONENTS)/*/java/src))
COMPONENT_APPS     := $(abspath $(wildcard $(JOP_COMPONENTS)/*/java/apps))
COMPONENT_SIM      := $(abspath $(wildcard $(JOP_COMPONENTS)/*/java/sim))
export COMPONENT_JAVA COMPONENT_SIM

# BUILDTREE IS GONE, AND ITS ABSENCE IS THE POINT. It selected between this
# layout and writing build products into the source tree, and it defaulted to
# the SOURCE TREE -- so the correct layout needed a flag and everything that
# had not been explicitly converted silently kept the old behaviour. Board
# flows passed BUILDTREE=1; a bare `make -C java` did not, which is how the
# shared-source-tree Const.java survived long after the boards had moved.
#
# The variable is still ACCEPTED on the command line so the four board
# Makefiles that pass BUILDTREE=1 keep working, and it is ignored: there is one
# layout now, so there is nothing left to select.

# APP_NAME is the main class and is NOT unique -- apps/Smallest and apps/Small
# are both "HelloWorld". The directory is, so it keys the output location.
APP_DIR_NAME := $(notdir $(CURDIR))

RUNTIME_SRCS := $(TARGET_DIR)/src/jop $(TARGET_DIR)/src/jvm $(TARGET_DIR)/src/jdk

# Ask BuildLayout for the directory rather than reimplementing configName here:
# a second copy of the sanitisation rules would go stale the first time an
# override spelling changed, and the symptom would be a silently split build
# directory rather than an error.
#
# Exported by java/Makefile so sub-makes reuse it and pay the sbt start once.
#
# READ THE ANSWER FROM A FILE, NOT FROM SBT'S LOG.
#
# This used to scrape stdout for `^[info] build/...`. That prefix is not this
# program's output -- it is sbt re-logging a forked run's stdout at INFO -- so
# it depends on the sbt version and the log level in force. CI ran at a level
# where those lines never appeared: sbt SUCCEEDED, printed the directory, and
# the scrape saw nothing, which was then reported as "produced no directory for
# preset", pointing the reader at the preset rather than at the parse. Five CI
# jobs failed that way on 2026-09-04.
#
# ONE ANSWER FILE AND ONE LOG PER QUERY (status item 215). Each query gets a
# directory of its own from mktemp, build/.buildlayout.XXXXXX/: sbt writes the
# answer to `dir` there and its output to `log`. Until 2026-12-24 there was
# one build/.buildlayout.dir and one .buildlayout.log per TREE, removed,
# written and read back in three steps, of which only the middle one is sbt --
# so a lock around sbt did not order them. Two app builds for different
# presets ran at once: the A-E115FB's query removed the file between the
# Wukong's sbt and its `cat`, the Wukong build stopped with "wrote no
# directory", and the log it named held the A-E115FB's run. Had the
# A-E115FB's sbt finished before that `cat`, the Wukong build would have read
# the A-E115FB's directory and compiled against its Const.java. A per-preset
# file would not have done: two builds of ONE preset race the same way.
#
# The directory is removed once its answer is read. A failed query keeps it,
# and the error names its log. A fresh directory cannot hold an earlier run's
# answer, so a failure is never read as a success, and sbt's output is kept
# rather than sent to /dev/null -- the old `2>/dev/null` made a real error and
# an empty parse indistinguishable, which is why the message named the wrong
# cause. fpga/scripts/build_layout_dir asks the same way for the board flows;
# .github/scripts/check-layout-query-race.sh races two queries of each.
ifeq ($(origin JOP_CFG_DIR), undefined)
  JOP_LAYOUT_QUERY := $(shell cd $(PROJECT_ROOT) && mkdir -p build && mktemp -d build/.buildlayout.XXXXXX)
  ifeq ($(JOP_LAYOUT_QUERY),)
    $(error could not make a directory for the BuildLayoutMain query in $(abspath $(PROJECT_ROOT))/build)
  endif
  JOP_CFG_DIR := $(shell cd $(PROJECT_ROOT) && \
                   fpga/scripts/one_sbt "runMain jop.generate.BuildLayoutMain $(JOP_PRESET) --out $(JOP_LAYOUT_QUERY)/dir" \
                     > $(JOP_LAYOUT_QUERY)/log 2>&1; \
                   [ -s $(JOP_LAYOUT_QUERY)/dir ] && cat $(JOP_LAYOUT_QUERY)/dir && rm -rf $(JOP_LAYOUT_QUERY))
  ifeq ($(JOP_CFG_DIR),)
    $(error jop.generate.BuildLayoutMain wrote no directory for preset "$(JOP_PRESET)" -- see $(abspath $(PROJECT_ROOT)/$(JOP_LAYOUT_QUERY)/log))
  endif
endif

# A BOARD INSTANCE GETS ITS OWN JAVA TREE (status item 174, step 4). The image
# carries the unit's MAC and hostname (Const.java), so two units of one preset
# cannot share a tree; the bitstream is still the preset's. JOP_INSTANCE=<name>
# (a name from setup/units.toml) selects build/<config>/java/<name>/. Unset,
# the tree is the preset's, as before, and the one unit of an assembly is
# picked up automatically.
JAVA_OUT   := $(PROJECT_ROOT)/$(JOP_CFG_DIR)/java$(if $(JOP_INSTANCE),/$(JOP_INSTANCE))
GEN_SRC    := $(JAVA_OUT)/gen
CONST_JAVA := $(GEN_SRC)/com/jopdesign/sys/Const.java
CONST_ARGS := $(JOP_PRESET) --write buildtree$(if $(JOP_INSTANCE), --instance $(JOP_INSTANCE))

# A legacy Const.java left in runtime/src from an earlier in-tree build would be
# a DUPLICATE definition of the same class, not a harmless leftover. Drop it
# from the source list so the generated one is unambiguously the only copy.
#
# The pattern must name the SOURCE tree specifically: '*/com/jopdesign/sys/
# Const.java' also matches the generated copy under gen/, which excluded both
# and left every class referencing Const uncompilable.
CONST_EXCLUDE := ! -path '*/src/jop/com/jopdesign/sys/Const.java'

# WHERE THE TOOLS JARS GO, and why it is two places rather than one.
#
# CONFIG-DEPENDENCE decides the location, not convenience:
#
#   jopizer.jar  compiles against the generated Const.java. JopMethodInfo reads
#                Const.METHOD_MAX_SIZE, derived from the preset's method cache,
#                and javac INLINES a `static final int` -- so the jar carries
#                one configuration's limit. PER CONFIG.
#   jopsim.jar   references Const too (verified by compiling it alone: its
#                classes contain Const.class; Jopa's do not). PER CONFIG.
#   jopa.jar     the microcode assembler, compiled with -sourcepath $(SRC_DIR)
#                only. It never sees Const. COMMON.
#
# jopa LOOKED config-dependent before this split because all three jars packed
# a SHARED classes directory with `-C $(CLASSES_DIR) .`, so each jar shipped
# whatever the previous one had compiled. Each jar now has its own classes
# directory, so what a jar contains is what it actually needs.
#
# WHY IT MATTERS. Built into one shared java/tools/dist, jopizer.jar went stale
# exactly the way the shared Const.java did, and for the same reason: make
# compares the jar against the CURRENT config's Const.java, which is OLDER than
# the jar the PREVIOUS config left behind. Reproduced 2026-09-04 -- build A ran
# 2 compile steps, building B ran 0, and B linked with A's Const.class. That is
# status item 140's stale-JOPizer defect one level up, and making the jar
# depend on Const.java (174d67f) does not reach it: the dependency was right,
# the location was not.
#
# ABSOLUTE, via $(abspath ...). These are read from java/, java/tools/ and
# java/apps/<X>/, which sit at three different depths; a relative path resolves
# one level short somewhere, and javac does not warn about a sourcepath entry
# that does not exist -- it fails later with "cannot find symbol", pointing at
# the symbol rather than the path.
TOOLS_OUT        := $(abspath $(JAVA_OUT)/tools)
COMMON_TOOLS_OUT := $(abspath $(PROJECT_ROOT)/build/java/tools)

# Exported HERE, not only in java/Makefile: `make -C java/apps/<X>` includes
# this file directly and never goes through java/Makefile, so its sub-make of
# java/tools would otherwise see none of these.
# GEN_SRC AND CONST_EXCLUDE BELONG HERE TOO. java/Makefile exports them, but an
# app Makefile invoked DIRECTLY (`make -C java/apps/JvmTests`) includes this
# file and never goes through java/Makefile -- so its sub-make of java/tools saw
# GEN_SRC empty, put no gen/ directory on the sourcepath, and could not compile
# anything referencing Const. That is precisely the incantation item 140 exists
# to protect.
export TOOLS_OUT COMMON_TOOLS_OUT JOPIZER_JAR JOPSIM_JAR JOPA_JAR LINKER_PROPS LINKER_FLAG
export GEN_SRC CONST_EXCLUDE

# JOPizer IS NOW COMMON -- status item 140 closed. It read four values from the
# generated Const.java (three method limits and the RTTM magic), and javac
# inlines `static final int`, so the jar carried one configuration's limits.
# Those four are emitted as DATA next to Const.java and read at runtime, so the
# linker is built once and TOLD which machine it is linking for.
JOPIZER_JAR := $(COMMON_TOOLS_OUT)/jopizer.jar

# Passed to every JOPizer/PreLinker invocation. No default in the tool: linking
# with another machine's limits produces an image whose methods cannot be
# invoked, discovered on hardware rather than at link time.
LINKER_PROPS := $(abspath $(GEN_SRC)/jop-linker.properties)

# LINK-TIME INLINING (status item 179): ON by default since 2026-12-24.
# INLINE=general, the default (owner's decision, 2026-12-24): PreLinker's port
# of jcopter's SimpleInliner, then its InlineOptimizer transformation, which
# also takes callees with branches, locals and several calls, and instance
# callees that need a null check (JOP's check, JVMHelp.nullPoint). On the
# EP4CGX150, over no inlining: Kfl +16.8 %, UdpIp +11.3 %, Lift +20.3 %, for
# an image 9.7 % larger than the simple inliner's. INLINE=simple runs the
# first alone (Kfl +5.5 %, UdpIp +1.8 %, Lift +17.2 %); INLINE= turns both off.
#   INLINE_SLACK    bytes a caller may grow by per site the simple inliner
#                   takes. With jcopter's 0 nothing hot is inlined; past 16
#                   nothing more is.
#   INLINE_MAXSIZE  the largest callee the general inliner copies, in bytes.
#                   48: Kfl +10.7 % over the simple inliner for a 9.7 % larger
#                   image. Measured before the null check: 32 gave Kfl +4.7 %
#                   for 3.5 %, 48 +10.4 % for 7 %, 64 +13 % for 17 %.
#   NO_INLINE       set by an app's Makefile BEFORE including this file: its
#                   classes or packages that measure calls, so are neither
#                   inlined into nor inlined from (Small: test.CallCost;
#                   JbeBench: jbe.micro). Space-separated.
#   INLINE_EXCLUDE  the same, for a one-off build from the command line; it
#                   adds to NO_INLINE rather than replacing it.
# .github/scripts/check-inline-exclusions.sh holds the measuring classes to
# an uninlined link.
INLINE         ?= general
INLINE_SLACK   ?= 16
INLINE_EXCLUDE ?=
inline_comma   := ,
inline_empty   :=
inline_space   := $(inline_empty) $(inline_empty)
inline_exclude := $(subst $(inline_space),$(inline_comma),$(strip $(NO_INLINE) $(INLINE_EXCLUDE)))
INLINE_MAXSIZE ?= 48
# UNUSED=remove, the default: JOPizer leaves out the methods and classes the program
# cannot reach (com.jopdesign.build.UnusedCode, status item 224), half of HelloWorld.
# UNUSED=keep keeps them. UNUSED=trap keeps them too, but each says so and stops if it
# is called, which proves the analysis wrong: check-unused.sh runs the suite that way.
UNUSED         ?= remove
LINKER_FLAG    := -Djop.linker.config=$(LINKER_PROPS)$(if $(filter-out remove,$(UNUSED)), -Djop.unused=$(UNUSED))$(if $(INLINE), -Djop.inline=$(INLINE) -Djop.inline.slack=$(INLINE_SLACK)$(if $(inline_exclude), -Djop.inline.exclude=$(inline_exclude))$(if $(filter general,$(INLINE)), -Djop.inline.maxsize=$(INLINE_MAXSIZE)))
JOPSIM_JAR  := $(TOOLS_OUT)/jopsim.jar
JOPA_JAR    := $(COMMON_TOOLS_OUT)/jopa.jar

# Every source directory javac must see, generated code included.
TARGET_SRCS := $(RUNTIME_SRCS) $(GEN_SRC)

# THE TARGET JAVAC (item 213, stage 4). The runtime and every app are compiled
# by the host's own javac, the JDK that also runs the tools, at Java 8:
#
#   -source 8 -target 8  class-file version 52, the newest the linker accepts.
#                        javac's --release 8 cannot be used: it refuses a boot
#                        class path, and the next flag needs one.
#   -bootclasspath ''    NO platform classes. JOP's runtime sources are the
#                        whole Java library the target code sees, so a class or
#                        method JOP lacks fails the compile. With JDK 8's rt.jar
#                        on this path (until 2026-12-23) javac could take the
#                        JDK's copy instead: java.lang.Override, Deprecated and
#                        SuppressWarnings came from there unnoticed.
#   -encoding UTF-8      the sources are UTF-8, and some string literals that
#                        reach the image are not ASCII; without it the host
#                        locale decides.
#   -Xlint:-options      JDK 21 calls source and target 8 obsolete.
#
# Until stage 4 a separate JDK 8 (TARGET_JDK_HOME) compiled the target code at
# -target 1.6, because the linker read only Java 6 class files. TARGET_JAVAC=
# still selects another javac, for a comparison.
TARGET_JAVAC ?= javac
TARGET_JAVAC_FLAGS := -source 8 -target 8 -bootclasspath '' -encoding UTF-8 -Xlint:-options

# ---------------------------------------------------------------------------
# THE APP BUILD RUNS JOPizer FROM A JAR IT NEVER BUILDS — status item 140.
#
# `make -C java/apps/<X>` links with whatever `tools/dist/jopizer.jar` happens
# to be on disk. A change under `java/tools/src` therefore compiles into
# nothing: every timestamp looks fresh, the build exits 0, and the emitted .jop
# is produced by the OLD linker. It cost two wrong conclusions during item 136,
# and was noticed only because a result was impossible — a test passing with the
# defect still present. The image disagreed with its own source:
#
#   command grep -c 'OFF_TYPE: IS_OBJ' DoAll.jop     -> 374   (stale jar)
#   command grep -n 'STR_OBJ_LEN ='   StringInfo.java -> 2+2+1 (the source)
#
# The known GOTCHA — `make -C java runtime && make -C java/apps/<X> clean &&
# make ...` — does NOT help: the staleness is one level up, in the tool that
# PRODUCES the .jop. `make -C java apps` was fine (it has `apps: tools runtime`);
# building an app directly, which is what the GOTCHA tells you to do, was not.
#
# ASK EVERY TIME. The sub-make is incremental — jopizer.jar is a real file
# target over `find $(SRC_DIR) -name '*.java'` — so this is a stat and "nothing
# to be done" when nothing changed, and JOPizer builds in seconds when it has.
# Cheap enough that correctness wins over cleverness.
#
# Declared here rather than in eight app Makefiles: all of them include this
# file, and a rule with no recipe only ADDS a prerequisite to the `jop` target
# each defines later.
.PHONY: tools-fresh
tools-fresh:
	@$(MAKE) -s -C $(TOOLS_DIR)

jop: tools-fresh

# AND DO NOT BECOME THE DEFAULT GOAL. A rule defined inside an include becomes
# the default if it is the first target make sees, and config.mk is included by
# java/runtime/ as well as by the eight apps -- so the first version of this
# made `make -C java runtime` try to build the tools, with TOOLS_DIR unset
# there. Clearing .DEFAULT_GOAL hands the choice back to the including file's
# own first target, which is what it was before this block existed.
.DEFAULT_GOAL :=
