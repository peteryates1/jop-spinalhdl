# SPDX-License-Identifier: GPL-3.0-or-later
# This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
# Processor (Martin Schoeberl et al.). Authorship: see the git history.

PROJECT_ROOT := ../..
TARGET_DIR   := .
include ../config.mk

SRC_JOP := src/jop
SRC_JVM := src/jvm
SRC_JDK := src/jdk

# Compiled classes are a per-configuration artefact because Const.java is: they
# embed its constants, so they go with it under build/<config>/java/. The
# `$(if $(JAVA_OUT),...,classes)` fallback to an in-tree `classes/` is gone --
# JAVA_OUT is always set now, so the fallback was unreachable, and an
# unreachable fallback to the old layout is exactly what let the old layout
# survive everywhere else.
CLASSES_DIR := $(JAVA_OUT)/runtime/classes

# GEN_SRC is where the generated Const.java lives, rather than under src/.
# It goes FIRST: javac takes the first match on the
# sourcepath, and a legacy Const.java left in src/jop from an earlier in-tree
# build would otherwise win silently -- the generated file would be written,
# ignored, and the wrong constants compiled in with nothing to show for it.
SRCPATH := $(subst $() $(),:,$(strip $(GEN_SRC) $(SRC_JOP) $(SRC_JVM) $(SRC_JDK)))

.PHONY: all clean

all: $(CLASSES_DIR)/.built

# The javac flags live in config.mk, so a change there recompiles too.
$(CLASSES_DIR)/.built: $(shell find src $(GEN_SRC) -name '*.java' 2>/dev/null) ../config.mk Makefile
	mkdir -p $(CLASSES_DIR)
	$(TARGET_JAVAC) $(TARGET_JAVAC_FLAGS) -d $(CLASSES_DIR) \
		-sourcepath $(SRCPATH) \
		$(SRC_JOP)/com/jopdesign/sys/Startup.java
	touch $@

clean:
	rm -rf $(CLASSES_DIR)
