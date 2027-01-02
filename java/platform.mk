# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
# (Martin Schoeberl et al.).
#
# A PLATFORM (status item 223): build/<config>/platform.tar.gz, which unpacks to the
# folder an application developer needs with a JDK and nothing else -- no sbt, no
# FPGA tools, no copy of this repository. Included by java/Makefile:
#
#   make -C java platform JOP_PRESET=ep4cgx150Serial
#
# Its Java is generated and compiled apart from the build's own tree, because a
# platform is given to others: it has the shared MAC address, not this lab's unit's
# (jop.generate.PlatformMain). JOP_INSTANCE=<unit> makes one for that unit,
# platform-<unit>.tar.gz.
#
# A design of two systems has programs for the one or the other: JOP_SYSTEM=<name> says for which,
# and makes platform-<name>.tar.gz (status item 247).
#
# Assembled whole each time, about 20 s, in a new directory from mktemp: what is
# handed over must not hold something left from an earlier build. That directory
# stays in the system's temporary folder, some 12 MB, for the system to clear.
# Nothing here removes a directory.
#
# The bitstream goes in if there is one, but only if its RTL is what the design
# generates now and it meets timing: else this stops, saying which. DESIGN=no leaves
# it out. Without one, `jop load` says the platform has none.
#
# MODEL=yes puts the design in as a program too, for `jop model`: half a minute more, and
# only for Linux on this kind of processor.

PLATFORM_NAME := $(notdir $(JOP_CFG_DIR))
PLATFORM_TAR  := $(abspath $(PROJECT_ROOT)/$(JOP_CFG_DIR)/platform$(if $(JOP_INSTANCE),-$(JOP_INSTANCE))$(if $(JOP_SYSTEM),-$(JOP_SYSTEM)).tar.gz)
# The oldest Java that can run the tools, whatever JDK built them.
PLATFORM_JAVA := 17
# The linker's flags as every build here has them, its settings where they land.
PLATFORM_FLAGS = $(subst $(LINKER_PROPS),@tools@/jop-linker.properties,$(LINKER_FLAG))

.PHONY: platform
platform:
	@mkdir -p $(dir $(PLATFORM_TAR))
# The folder goes again, whatever becomes of it (check-platform.sh): 3,500 files each time.
	@work=$$(mktemp -d) && trap 'rm -rf "$$work"' EXIT && trap 'exit 1' HUP INT TERM && $(MAKE) --no-print-directory platform-in PLATFORM_WORK="$$work"

# In PLATFORM_WORK, a new and empty directory: gen/ and gen-sim/ from the design,
# the classes, and jop-<config>/, which is the platform.
PLATFORM_DIR = $(PLATFORM_WORK)/jop-$(PLATFORM_NAME)
comma := ,
PLATFORM_DESIGN := $(PROJECT_ROOT)/fpga/scripts/platform_design.py
PLATFORM_BITS = $(if $(filter no,$(DESIGN)),,$(shell python3 $(PLATFORM_DESIGN) find $(PROJECT_ROOT)/$(JOP_CFG_DIR)))
PLATFORM_SRC = find $(1) -name '*.java' $(CONST_EXCLUDE)

.PHONY: platform-in
platform-in:
	@test -n "$(PLATFORM_WORK)" && test -d "$(PLATFORM_WORK)" || { echo "make platform, not platform-in"; exit 1; }
	mkdir -p $(PLATFORM_DIR)/lib $(PLATFORM_DIR)/tools/linker $(PLATFORM_WORK)/src $(addprefix $(PLATFORM_WORK)/classes/,runtime fat32 net junit linker sim jop)
	cd $(PROJECT_ROOT) && fpga/scripts/one_sbt -error "runMain jop.generate.PlatformMain $(JOP_PRESET) --to $(PLATFORM_WORK) \
	  --commit $$(git describe --always --dirty --abbrev=12 2>/dev/null || echo unknown)$(if $(JOP_INSTANCE), --instance $(JOP_INSTANCE))$(if $(JOP_SYSTEM), --system $(JOP_SYSTEM))$(if $(PLATFORM_BITS), --design $(JOP_CFG_DIR)/rtl)"
	@test -s $(PLATFORM_WORK)/platform.toml || { echo "PlatformMain wrote no platform.toml"; exit 1; }
# The runtime with this design's constants and drivers, then each library.
	$(call PLATFORM_SRC,$(RUNTIME_SRCS) $(PLATFORM_WORK)/gen) > $(PLATFORM_WORK)/runtime.txt
	$(TARGET_JAVAC) $(TARGET_JAVAC_FLAGS) -d $(PLATFORM_WORK)/classes/runtime @$(PLATFORM_WORK)/runtime.txt
	for l in fat32 net junit; do $(call PLATFORM_SRC,$$l/src) > $(PLATFORM_WORK)/$$l.txt && \
	  $(TARGET_JAVAC) $(TARGET_JAVAC_FLAGS) -classpath $(PLATFORM_WORK)/classes/runtime:$(PLATFORM_WORK)/classes/fat32 \
	    -d $(PLATFORM_WORK)/classes/$$l @$(PLATFORM_WORK)/$$l.txt || exit 1; done
# Their sources, for an editor to show. gen/ last: its Const.java is the design's.
	for d in $(RUNTIME_SRCS) fat32/src net/src junit/src $(PLATFORM_WORK)/gen; do cp -r $$d/. $(PLATFORM_WORK)/src/ || exit 1; done
# Without the drivers of devices that this design has not (jop.generate.PlatformLibrary,
# status item 245): put aside, with the sources. A library with nothing left is none.
	python3 $(PROJECT_ROOT)/fpga/scripts/platform_library.py $(PLATFORM_WORK)/absent.tsv $(PLATFORM_WORK)/left-out \
	  $(addprefix $(PLATFORM_WORK)/classes/,runtime fat32 net) $(PLATFORM_WORK)/src
	cp $(PLATFORM_WORK)/absent.tsv $(PLATFORM_DIR)/
	for l in runtime fat32 net junit; do [ -z "$$(find $(PLATFORM_WORK)/classes/$$l -name '*.class' | head -1)" ] || \
	  jar cf $(PLATFORM_DIR)/lib/jop-$$l.jar -C $(PLATFORM_WORK)/classes/$$l . || exit 1; done
	jar cfM $(PLATFORM_DIR)/src.zip -C $(PLATFORM_WORK)/src .
# The linker; the simulator, with this design's models; the command.
# The linker is compiled here too: the one builds share holds the Const.class of
# whichever made it, and a fresh clone has none.
	cp $(addprefix lib/,$(LINKER_JARS)) $(PLATFORM_DIR)/tools/linker/
	javac --release $(PLATFORM_JAVA) -encoding Latin1 -d $(PLATFORM_WORK)/classes/linker -classpath "$(call linker_classpath,lib)" \
	  -sourcepath tools/src:$(PLATFORM_WORK)/gen:runtime/src/jop \
	  tools/src/com/jopdesign/build/JOPizer.java tools/src/com/jopdesign/build/PreLinker.java
	jar cf $(PLATFORM_DIR)/tools/linker/jopizer.jar -C $(PLATFORM_WORK)/classes/linker .
	javac --release $(PLATFORM_JAVA) -encoding Latin1 -d $(PLATFORM_WORK)/classes/sim \
	  -sourcepath tools/src:$(PLATFORM_WORK)/gen-sim:$(PLATFORM_WORK)/gen:runtime/src/jop tools/src/com/jopdesign/tools/JopSim.java
	jar cf $(PLATFORM_DIR)/tools/jopsim.jar -C $(PLATFORM_WORK)/classes/sim .
	javac --release $(PLATFORM_JAVA) -encoding UTF-8 -Xlint:all -Werror -d $(PLATFORM_WORK)/classes/jop \
	  platform/src/com/jopdesign/platform/*.java
	jar cf $(PLATFORM_DIR)/tools/jop.jar -C $(PLATFORM_WORK)/classes/jop .
	cp $(PLATFORM_WORK)/gen/jop-linker.properties $(PLATFORM_WORK)/simulator.flags $(PLATFORM_DIR)/tools/
	printf '%s\n' $(PLATFORM_FLAGS) > $(PLATFORM_DIR)/tools/linker.flags
	cp platform/jop platform/jop.bat $(PLATFORM_WORK)/platform.toml $(PLATFORM_WORK)/settings.tsv $(PROJECT_ROOT)/LICENSE $(PLATFORM_DIR)/
	if [ -f $(PLATFORM_WORK)/gen/jop.svd ]; then cp $(PLATFORM_WORK)/gen/jop.svd $(PLATFORM_DIR)/; fi
# The FPGA design, if it has been built.
	$(if $(PLATFORM_BITS),python3 $(PLATFORM_DESIGN) add $(PROJECT_ROOT)/$(JOP_CFG_DIR) $(PLATFORM_DIR),@echo "=== without an FPGA design$(if $(filter no,$(DESIGN)),$(comma) as DESIGN=no asks,: it has not been built)")
# The design as a program (model.mk), if MODEL=yes asks for it.
	$(if $(filter yes,$(MODEL)),$(MAKE) --no-print-directory model && for k in simulation serial; do \
	  mkdir -p $(PLATFORM_DIR)/model/$$k && cp $(MODEL_DIR)/$$k/jop-model $(MODEL_DIR)/$$k/*.bin $(PROJECT_ROOT)/build/microcode/$$k/jvm.map $(PLATFORM_DIR)/model/$$k/ || exit 1; done \
	  && mkdir -p $(PLATFORM_DIR)/model/microcode && cp $(PROJECT_ROOT)/asm/src/jvm*.asm $(PROJECT_ROOT)/asm/src/*.inc $(PLATFORM_DIR)/model/microcode/ \
	  && cp $(MODEL_DIR)/jop-model $(PLATFORM_DIR)/model/,@:)
# Whole or not at all: written beside its place, then moved onto it.
	tar -C $(PLATFORM_WORK) -czf $(PLATFORM_TAR).new jop-$(PLATFORM_NAME)
	mv $(PLATFORM_TAR).new $(PLATFORM_TAR)
	@echo "=== $(PLATFORM_TAR): $$(du -h $(PLATFORM_TAR) | cut -f1), unpacks to jop-$(PLATFORM_NAME)/"
