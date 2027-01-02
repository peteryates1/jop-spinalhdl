# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
# (Martin Schoeberl et al.).
#
# THE HARDWARE AS A PROGRAM (status item 231): build/<config>/model/jop-model runs an
# image on the preset's own processor, which Verilator has made C++ of. Included by
# java/Makefile:
#
#   make -C java model JOP_PRESET=xc7k325tDdr3
#   build/xc7k325tDdr3/model/jop-model build/xc7k325tDdr3/java/apps/JvmTests/DoAll.jop
#   build/xc7k325tDdr3/model/jop-model --board --console /tmp/jop    # as a board, for jop run --port /tmp/jop
#   JOP_SIMULATOR=$PWD/build/xc7k325tDdr3/model/jop-model jop debug Hello.java
#
# Some two million cycles a second. What it leaves out: jop.generate.JopModel. It needs
# Verilator and a C++ compiler to make, and neither they nor sbt to run; its folder
# belongs to it, for the microcode is in files there.
#
# Two programs, for the microcode that finds its image in the memory and the one with a
# board's boot loader; jop-model is the one or the other. Made whole each time, half a
# minute: what goes into it is all of the hardware.

MODEL_DIR  = $(abspath $(PROJECT_ROOT)/$(JOP_CFG_DIR)/model)
MODEL_MAIN = $(abspath $(PROJECT_ROOT)/spinalhdl/src/main/cpp/jop-model.cpp)

.PHONY: model
model:
	mkdir -p $(MODEL_DIR)
	cd $(PROJECT_ROOT) && fpga/scripts/one_sbt -error "runMain jop.generate.ModelMain $(JOP_PRESET) --to $(MODEL_DIR)$(if $(JOP_SYSTEM), --system $(JOP_SYSTEM))"
	$(MAKE) --no-print-directory -j2 model-of-simulation model-of-serial
	@printf '%s\n' '#!/bin/sh' '# The one with a boot loader if it is to be a board.' 'kind=simulation' \
	  'for a in "$$@"; do [ "$$a" = --board ] && kind=serial; done' \
	  'exec "$$(dirname "$$(readlink -f "$$0")")/$$kind/jop-model" "$$@"' > $(MODEL_DIR)/jop-model
	@chmod +x $(MODEL_DIR)/jop-model
	@echo "$(MODEL_DIR)/jop-model"

.PHONY: model-of-simulation model-of-serial
model-of-simulation model-of-serial: model-of-%:
	cd $(MODEL_DIR)/$* && verilator --cc --exe --build -j 0 -Wno-fatal -Wno-lint -Wno-style \
	  --x-assign 0 --x-initial 0 -O3 -CFLAGS "-O3 -std=c++17 -I$(MODEL_DIR)/$*" --Mdir obj --top-module JopModel \
	  -o ../jop-model look.vlt JopModel.v $(MODEL_MAIN) > verilator.log 2>&1 || { tail -20 verilator.log; exit 1; }
