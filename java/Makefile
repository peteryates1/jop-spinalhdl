# SPDX-License-Identifier: GPL-3.0-or-later
# This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
# Processor (Martin Schoeberl et al.). Authorship: see the git history.

# SpinalHDL project root (relative to java/) and the runtime source tree.
# Both must be set before config.mk is included -- it builds paths from them.
PROJECT_ROOT := ..
JAVA_DIR     := .
TARGET_DIR   := runtime

include config.mk

# Where the classes and .jop images go: build/<config>/java/, beside Const.java.
# BUILDTREE is still exported so a board Makefile passing BUILDTREE=1 keeps
# working; nothing reads it any more.
export JOP_PRESET BUILDTREE JOP_CFG_DIR JAVA_OUT GEN_SRC CONST_EXCLUDE
export TOOLS_OUT COMMON_TOOLS_OUT JOPIZER_JAR JOPSIM_JAR JOPA_JAR LINKER_PROPS LINKER_FLAG

# THE PRESET STAMP IS GONE, because the thing it worked around is gone.
#
# Const.java is per-configuration -- ep4cgx150Serial and wukongSmp differ in
# SUPPORT_FLOAT, for instance -- and it used to be generated into a SHARED
# source tree. Make cannot depend on the VALUE of a variable, only on files, so
# a stamp file recorded which preset the current Const.java came from and was
# made a prerequisite of it. Without it, changing JOP_PRESET did not rebuild
# (demonstrated 2026-08-24: `make generate-const JOP_PRESET="wukongSmp 4"`
# then `JOP_PRESET=ep4cgx150Serial` printed "Nothing to be done", and every
# .jop built afterwards for the EP4CGX150 carried the Wukong SUPPORT_FLOAT).
# It was labelled a stopgap: "the real fix is per-config generation under
# build/<config>/".
#
# That is now the only layout, so CONST_JAVA is a DIFFERENT PATH for every
# configuration and make invalidates on the filename alone. Keeping the stamp
# would be strictly worse than removing it: building A, then B, then A again
# leaves A's Const.java correct and up to date, and the stamp would force a
# needless regeneration of it.

.PHONY: all tools runtime apps test-apps clean sim-smallest sim-small jopsim-hello jopsim-doall jopsim-gc jopsim-timer jopsim-smp generate-const

all: tools runtime apps

# Generate Const.java from JopConfig if missing or stale
generate-const: $(CONST_JAVA)

# EVERYTHING THAT DECIDES AN I/O ADDRESS, not just the generator. The four
# io/ and memory/ files below were missing (status item 120): the RTL
# regenerates from Scala on every build, so moving a device or changing an
# addrBits moved the hardware while Const.java reported "Nothing to be done",
# and the .jop then addressed the wrong peripheral -- TROUBLESHOOTING.md's
# first entry, and a board that looks dead.
#
# The board instances too (status items 173 and 174): a unit's MAC and
# hostname are in Const.java, so a changed MAC must regenerate it. They are
# setup/units.toml (or $JOP_SETUP/units.toml), read by jop/setup/*.scala. A lab
# with no setup has no units, and its images keep the shared MAC.
#
# The presets that are data files too (status item 220, step 3.2.3):
# presets/<assembly>/<name>.toml decides Const.java as JopConfig.scala does, through
# ConfigToml and PresetFiles, and PresetSwitches varies it. So does the board it
# is on (step 3.7): its memory chip's type decides whether there is a stack
# cache, and so the stack's size here. boards/, read by hw/BoardFiles.scala.
#
# A RegIf device's own RTL source too (status item 220, step 3.3.3): its
# registers are described there, and its constants, its Java driver
# (gen/com/jopdesign/hw/) and the SVD are written from that description.
# check-generated-deps.sh finds every such device and holds this list to it.
#
# Same defect as fpga/quartus.mk's .sdc, one directory over: a generated
# artefact whose prerequisites omit an input that determines its content.
$(CONST_JAVA): \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/generate/ConstGenerator.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/config/JopConfig.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/config/JopCoreConfig.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/io/IoAddressAllocator.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/io/DeviceTypes.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/config/DeviceInstance.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/memory/JopMemoryConfig.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/memory/ClassLayout.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/memory/HandleLayout.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/config/UnitFacts.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/config/ConfigToml.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/config/PresetFiles.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/config/PresetSwitches.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/config/DeviceRegistry.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/io/DeviceRegisters.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/io/JopIoBusInterface.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/io/RegIfMap.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/io/Gpio.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/io/Xadc.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/io/Leds.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/io/Buttons.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/config/BoardLights.scala \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/config/LedsButtons.scala \
               $(wildcard $(PROJECT_ROOT)/hardware/src/main/scala/hw/periph/*.scala) \
               $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/generate/JavaDriver.scala \
               $(wildcard $(PROJECT_ROOT)/presets/*/*.toml $(JOP_COMPONENTS)/*/presets/*/*.toml $(JOP_DESIGN)) \
               $(if $(wildcard $(JOP_COMPONENTS)/*/src/main/scala),$(shell find $(wildcard $(JOP_COMPONENTS)/*/src/main/scala) -name '*.scala')) \
               $(wildcard $(PROJECT_ROOT)/boards/*.toml $(PROJECT_ROOT)/boards/assemblies/*.toml) \
               $(PROJECT_ROOT)/hardware/src/main/scala/hw/BoardFiles.scala \
               $(wildcard $(PROJECT_ROOT)/spinalhdl/src/main/scala/jop/setup/*.scala) \
               $(wildcard $(or $(JOP_SETUP),$(PROJECT_ROOT)/setup)/units.toml)
	cd $(PROJECT_ROOT) && fpga/scripts/one_sbt -error "runMain jop.generate.ConstGeneratorMain $(CONST_ARGS)"

tools: $(CONST_JAVA)
	$(MAKE) -C tools

runtime: $(CONST_JAVA)
	$(MAKE) -C runtime

apps: tools runtime
	$(MAKE) -C apps/Smallest
	$(MAKE) -C apps/Small
	$(MAKE) -C apps/InterruptTest

# EVERY app any documented simulation loads.
#
# `apps` above builds three HelloWorlds, which covers the first few README
# steps and nothing else. The rest of the documented sims -- the SMP ones, the
# JVM suite, the GC stress test, the performance counters -- each load a
# different .jop that NO build step produced, so they failed on a missing file
# for anyone following the README. A cold-newcomer walkthrough on 2026-08-29
# hit that seven times over; it was one root cause wearing seven hats.
#
# Keep this in step with the simulations the README lists. A sim whose .jop is
# not built here is a sim that a reader cannot run. CardMarkTest is for
# JopCardMarkSim and JopCardClearStallSim; it was missing until 2026-10-13
# (status item 139), and CI's card-table job builds it for itself.
.PHONY: test-apps
test-apps: apps
	$(MAKE) -C apps/Small APP_NAME=GcStressTest
	$(MAKE) -C apps/Small APP_NAME=NCoreHelloWorld
	$(MAKE) -C apps/Small APP_NAME=CardMarkTest
	$(MAKE) -C apps/JvmTests
	$(MAKE) -C apps/SmpGcTest
	$(MAKE) -C apps/JbeBench

# The image and its link map are build products, so they come from JAVA_OUT --
# these two recipes still named apps/<X>/HelloWorld.jop in the source tree
# after everything else had moved, and nothing noticed because no CI job runs
# either target. Both print a method trace (-Dtrace=2) and run until
# interrupted; `jopsim-hello` below runs the same Smallest image to a verdict,
# and CI runs that.
sim-smallest: all
	java -cp $(JOPSIM_JAR) -Dtrace=2 com.jopdesign.tools.JopSim \
		-link $(JAVA_OUT)/apps/Smallest/HelloWorld.jop.link.txt \
		$(JAVA_OUT)/apps/Smallest/HelloWorld.jop

sim-small: all
	java -cp $(JOPSIM_JAR) -Dtrace=2 com.jopdesign.tools.JopSim \
		-link $(JAVA_OUT)/apps/Small/HelloWorld.jop.link.txt \
		$(JAVA_OUT)/apps/Small/HelloWorld.jop

# JOPSIM RUNS AN IMAGE, AND CI WATCHES IT DO SO (status item 154). The README
# walk-through runs this as step 3b on every push.
#
# JopSim stopped in GC.init on every image from 2026-03-01 to 2026-11-11, and
# nothing ran it, so nobody saw. It answered 0 for
# IO_MEM_SIZE, so Startup put the heap 1 MB past the image, beyond JopSim's own
# 1 MB. And its microsecond counter was the wall clock cut to 32 bits, negative
# for 36 minutes in every 72, so HelloWorld (`n = 0; if (n <= c)`) could still
# print nothing.
#
# HelloWorld never exits, so JopSim stops it after JOPSIM_BUDGET bytecodes.
# Its first line comes about 540,000 bytecodes in (2026-11-11); 3M is 5.5x
# that and runs in under a second.
# The verdict is HelloWorld's own line in JopSim's output, never JopSim's exit
# status alone: the counter fault let JopSim run to its budget and exit 0
# having printed nothing.
JOPSIM_BUDGET ?= 3000000
JOPSIM_LOG    := $(JAVA_OUT)/apps/Smallest/HelloWorld.jopsim.log

jopsim-hello: all
	@java -cp $(JOPSIM_JAR) com.jopdesign.tools.JopSim \
		$(JAVA_OUT)/apps/Smallest/HelloWorld.jop $(JOPSIM_BUDGET) \
		> $(JOPSIM_LOG) 2>&1; \
	rc=$$?; n=$$(grep -cx 'Hello World!' $(JOPSIM_LOG)); \
	if [ $$rc -eq 0 ] && [ $$n -gt 0 ]; then \
		sed -n '1,/^Hello World!$$/p' $(JOPSIM_LOG); \
		echo "PASS: JopSim ran Smallest/HelloWorld to its first line"; \
	else \
		head -n 30 $(JOPSIM_LOG); \
		echo "FAIL: JopSim exited $$rc, and Smallest/HelloWorld printed $$n lines in $(JOPSIM_BUDGET) bytecodes; see $(JOPSIM_LOG)"; \
		exit 1; \
	fi

# JOPSIM RUNS THE JVM SUITE TO ITS COUNT (status item 189). DoAll announces
# "DoAll: N tests" and prints one "<name> ok" per pass; the verdict needs N of
# them and no "Uncaught exception" (console lines end in CR LF). JopSim's exit status says nothing: it
# exits 0 after an uncaught exception (DoAll stopped at its 5th test, Array,
# from 2026-02-24 until item 189, and exited 0).
JOPSIM_DOALL_BUDGET ?= 2000000000
JOPSIM_DOALL_LOG    := $(JAVA_OUT)/apps/JvmTests/DoAll.jopsim.log

jopsim-doall: tools runtime
	@$(MAKE) -s -C apps/JvmTests APP_NAME=DoAll >/dev/null
	@java -cp $(JOPSIM_JAR) com.jopdesign.tools.JopSim \
		$(JAVA_OUT)/apps/JvmTests/DoAll.jop $(JOPSIM_DOALL_BUDGET) \
		> $(JOPSIM_DOALL_LOG) 2>&1; \
	rc=$$?; \
	want=$$(tr -d '\r' < $(JOPSIM_DOALL_LOG) | sed -n 's/^DoAll: \([0-9]*\) tests$$/\1/p' | head -1); \
	ok=$$(tr -d '\r' < $(JOPSIM_DOALL_LOG) | grep -c ' ok$$'); \
	unc=$$(grep -c 'Uncaught exception' $(JOPSIM_DOALL_LOG)); \
	if [ $$rc -eq 0 ] && [ -n "$$want" ] && [ $$ok -eq $$want ] && [ $$unc -eq 0 ]; then \
		echo "PASS: JopSim ran DoAll, $$ok ok of $$want tests"; \
	else \
		sed -n '/^DoAll:/,/^JVM exit!/p' $(JOPSIM_DOALL_LOG) | tail -n 25; \
		echo "FAIL: JopSim exited $$rc; DoAll $$ok ok of $${want:-?} tests, $$unc uncaught; see $(JOPSIM_DOALL_LOG)"; \
		exit 1; \
	fi

# JOPSIM RUNS THE GENERATIONAL COLLECTOR (status item 189). Until JopSim modelled
# the card table it answered IO_CARD_SHIFT with 0, GC.init chose the classic
# collector, and every JopSim count measured a GC no board runs. Each app must
# print "GC: generational" at boot and its own verdict line; neither exits, so
# JopSim stops each after JOPSIM_GC_BUDGET bytecodes. The model is checked
# against the RTL by the differential in status item 189, not by these alone.
#   CardMarkTest      the barrier: three written cards dirty, an unwritten clean
#   MultiArrayGcTest  typed and reference arrays intact across minor GCs
#   GenBarrierTest    young objects reachable ONLY from tenure survive -- the
#                     one that needs the barrier inside a collection (red
#                     with marking off; MultiArrayGcTest stays green then)
#   MultiDimTest      3-D/4-D/reference/zero-length multianewarray nests intact
#                     after 30k rounds of churn and two mark-compacts (item 23;
#                     ~71M cycles, too long for the RTL in CI -- status item 150)
#   GcObjSizeTest     12,024 live arrays of 2 to 200 words, every one intact
#                     after each major collection (item 24). 32 MB, so all five
#                     sizes fit. ~213M bytecodes, ~45 s. (At JopSim's default
#                     1 MB only the first fits; that run found item 202.)
#   GcOomTest         the heap survives OutOfMemoryError: filled to it at six
#                     sizes from 2 to 3000 words, at the default 1 MB, every
#                     array intact, no bad handle, no survivor too big to
#                     promote, and the next allocation works. RED before item
#                     202's fix (allocGen chose the nursery before a collection
#                     shrank it). ~88M bytecodes, ~25 s.
# Each entry is app:VERDICT[:memwords[:budget]] (VERDICT's _ are spaces). A
# verdict carries its own COUNT where the app has one -- checks, or rows
# measured -- so a test that silently loses a case cannot print it (status
# item 150: ArrayCastTest's "36 checks" was a claim no output could falsify).
JOPSIM_GC_BUDGET ?= 200000000
JOPSIM_GC_APPS   := CardMarkTest:CARD_OK MultiArrayGcTest:MULTIARRAY_GC_OK GenBarrierTest:GENBARRIER_OK \
	MultiDimTest:MULTIDIM_OK_10_checks GcObjSizeTest:OBJSIZE_OK_5_rows:8388608:400000000 \
	GcOomTest:GCOOM_OK_6_sizes CardEdgeTest:CARDEDGE_OK:262144:2000000000

jopsim-gc: tools runtime
	@fail=0; for t in $(JOPSIM_GC_APPS); do \
		set -- $$(echo "$$t" | tr : ' '); \
		app=$$1; want=$$(echo "$$2" | tr _ ' '); \
		mw=$${3:+-Dmemwords=$$3}; budget=$${4:-$(JOPSIM_GC_BUDGET)}; \
		log=$(JAVA_OUT)/apps/Small/$$app.jopsim.log; \
		$(MAKE) -s -C apps/Small APP_NAME=$$app APP_PKG=test >/dev/null || exit 1; \
		java $$mw -cp $(JOPSIM_JAR) com.jopdesign.tools.JopSim \
			$(JAVA_OUT)/apps/Small/$$app.jop $$budget > $$log 2>&1; \
		rc=$$?; \
		gen=$$(grep -c '^GC: generational' $$log); \
		got=$$(tr -d '\r' < $$log | grep -cx "$$want"); \
		unc=$$(grep -c 'Uncaught exception' $$log); \
		if [ $$rc -eq 0 ] && [ $$gen -gt 0 ] && [ $$got -gt 0 ] && [ $$unc -eq 0 ]; then \
			echo "  $$app: $$want"; \
		else \
			grep -a -E '^GC: |corrupt|bad|CARD|Uncaught' $$log | head -n 8; \
			echo "  $$app: exit $$rc, generational=$$gen, '$$want'=$$got, uncaught=$$unc; see $$log"; \
			fail=1; \
		fi; \
	done; \
	if [ $$fail -eq 0 ]; then echo "PASS: JopSim ran the generational collector: $(words $(JOPSIM_GC_APPS)) apps"; \
	else echo "FAIL: JopSim and the generational collector"; exit 1; fi

# JOPSIM'S CLOCKS AND INTERRUPTS ARE THE BOARD'S (status item 189). TimerIntTest
# prints what Sys decides -- the cycles per microsecond, which of two software
# interrupts goes first, where an out-of-range IO_SWINT lands, whether a timer
# in the past fires -- and the lines below are what the RTL printed
# (JopGenGcAppSim, 2026-12-07; past and swint5 changed with item 188). Run TWICE: IO_US_CNT was the host's wall
# clock, so no run that read time repeated.
JOPSIM_TIMER_WANT := ints 3|rate 100|prio 2 1|swint5 none|swint3 none|past 1|future 1 not-early|TIMERINT DONE

jopsim-timer: tools runtime
	@$(MAKE) -s -C apps/Small APP_NAME=TimerIntTest APP_PKG=test >/dev/null
	@log=$(JAVA_OUT)/apps/Small/TimerIntTest.jopsim; \
	for i in 1 2; do \
		java -cp $(JOPSIM_JAR) com.jopdesign.tools.JopSim \
			$(JAVA_OUT)/apps/Small/TimerIntTest.jop 100000000 2>&1 \
			| tr -d '\r' | sed -n '/^TimerIntTest start/,/^TIMERINT DONE/p' | sed 1d > $$log.$$i.txt; \
	done; \
	echo '$(JOPSIM_TIMER_WANT)' | tr '|' '\n' > $$log.want.txt; \
	if ! cmp -s $$log.1.txt $$log.2.txt; then \
		diff $$log.1.txt $$log.2.txt; echo "FAIL: two JopSim runs of TimerIntTest differ"; exit 1; \
	elif ! cmp -s $$log.want.txt $$log.1.txt; then \
		diff $$log.want.txt $$log.1.txt; echo "FAIL: JopSim's TimerIntTest differs from the RTL's lines"; exit 1; \
	else \
		echo "PASS: JopSim's timer and interrupts decide as the RTL does, the same on two runs"; \
	fi

# JOPSIM RUNS MORE THAN ONE CORE AS THE BOARD DOES (status item 189): per-object
# locks that refuse, the GC halt and its acknowledgement, the cross-core root
# port. SmpGcTest needs its STACKROOT line as well as SMPGC OK -- its verdict
# passes with the root port unanswered (the probe says LOST, the summary OK).
# SmpLockTest's counter is exact only under mutual exclusion; JopSim ignored a
# refused monitorenter and lost 181 of 400 increments. SmpMission starts a real-time
# mission on every core, with collections while its threads are switched out (item 229).
JOPSIM_SMP_RUNS := SmpGcTest/SmpGcTest:2 SmpGcTest/SmpGcTest:4 Small/SmpLockTest:2 Small/SmpLockTest:4 \
	Small/SmpMission:1 Small/SmpMission:2 Small/SmpMission:4

jopsim-smp: tools runtime
	@$(MAKE) -s -C apps/SmpGcTest >/dev/null
	@$(MAKE) -s -C apps/Small APP_NAME=SmpLockTest APP_PKG=test >/dev/null
	@$(MAKE) -s -C apps/Small APP_NAME=SmpMission APP_PKG=test >/dev/null
	@fail=0; for r in $(JOPSIM_SMP_RUNS); do \
		img=$${r%%:*}; n=$${r#*:}; app=$${img#*/}; \
		log=$(JAVA_OUT)/apps/$$img.jopsim$$n.log; \
		java -Dcpucnt=$$n "-Djopsim.stopat=SMPMISSION OK" \
			-cp $(JOPSIM_JAR) com.jopdesign.tools.JopSim $(JAVA_OUT)/apps/$$img.jop 1500000000 2>&1 | tr -d '\r' > $$log; \
		if [ $$app = SmpGcTest ]; then \
			ok=$$(grep -c '^SMPGC OK' $$log); \
			ok2=$$(grep -c "^STACKROOT .* OK (other core's stack IS scanned)" $$log); \
		else \
			ok=$$(grep -cE '^(SMPLOCK|SMPMISSION) OK' $$log); ok2=1; \
		fi; \
		if [ $$ok -gt 0 ] && [ $$ok2 -gt 0 ]; then echo "  $$app on $$n cores: ok"; \
		else grep -a -E 'STACKROOT minors|^count|SMPGC|SMPLOCK|SMPMISSION|wrong [1-9]|stood|Uncaught' $$log | head -n 5; \
			echo "  $$app on $$n cores: FAILED; see $$log"; fail=1; fi; \
	done; \
	if [ $$fail -eq 0 ]; then echo "PASS: JopSim ran $(words $(JOPSIM_SMP_RUNS)) multi-core runs: locks, GC halt, root port and missions"; \
	else echo "FAIL: JopSim on more than one core"; exit 1; fi

clean:
	$(MAKE) -C tools clean
	$(MAKE) -C runtime clean
	$(MAKE) -C apps/Smallest clean
	$(MAKE) -C apps/Small clean-all
	$(MAKE) -C apps/InterruptTest clean

# The folder an application developer needs, with a JDK and nothing else.
include lib/jars.mk
include platform.mk
include model.mk
