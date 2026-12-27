# SPDX-License-Identifier: GPL-3.0-or-later
# This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
# Processor (Martin Schoeberl et al.). Authorship: see the git history.

JAVA ?= java

ROOT := ../..
TOOLS_DIR := $(ROOT)/tools
TARGET_DIR := $(ROOT)/runtime
LIB_DIR := $(ROOT)/lib

# Per-configuration build tree (Const.java, classes, .jop) under
# build/<config>/java/. Included AFTER TARGET_DIR is set -- config.mk builds
# paths from it.
PROJECT_ROOT := $(ROOT)/..

# CallCost measures what a call costs (status item 179); with its calls
# inlined it would measure their bodies. Before config.mk, which reads it.
NO_INLINE := test.CallCost

include $(ROOT)/config.mk

APP_PKG := test
APP_NAME := HelloWorld
APP_SRC := src

# NO IN-TREE FALLBACK. This was $(if $(JAVA_OUT),...,build): unreachable,
# because config.mk always sets JAVA_OUT -- but `make ... JAVA_OUT=` put the
# build straight back beside the source. An unreachable fallback to the old
# layout is still a way back into it.
#
# ONE WORK DIRECTORY PER APP (status item 13). This directory holds many apps
# -- HelloWorld by default, GcStressTest, NCoreHelloWorld, CardMarkTest and the
# rest by APP_NAME= -- and their images sit side by side in BUILD_DIR, where
# other flows read them (HelloWorld.jop is the BRAM GC presets' embedded
# image). The intermediates used to be shared too, and `clean` was
# `rm -rf $(BUILD_DIR)`: cleaning any one app deleted every app's image. Each
# app now compiles into its own APP_WORK_DIR, so `clean` can remove exactly
# what this app's build made; `clean-all` removes the lot.
BUILD_DIR := $(JAVA_OUT)/apps/$(APP_DIR_NAME)
APP_WORK_DIR := $(BUILD_DIR)/work/$(APP_NAME)
CLASSES_DIR := $(APP_WORK_DIR)/classes
PP_DIR := $(APP_WORK_DIR)/pp
PP_CLASSES_DIR := $(PP_DIR)/classes
JOP_OUT := $(JAVA_OUT)/apps/$(APP_DIR_NAME)/$(APP_NAME).jop
# JOPizer writes these beside the image.
JOP_SIDE := $(JOP_OUT).txt $(JOP_OUT).link.txt $(JOP_OUT).stats.txt $(JOP_OUT).debug

# Classpath for tools
include $(LIB_DIR)/jars.mk
LIB_CP := $(call linker_classpath,$(LIB_DIR))
TOOLS_CP := $(JOPIZER_JAR):$(LIB_CP)

# EXTRA_SRC can contain space-separated paths (e.g., EXTRA_SRC="../../net/src ../../fat32/src")
SRCPATH := $(subst $() $(),:,$(strip $(APP_SRC) $(COMPONENT_APPS) $(GEN_SRC) $(RUNTIME_SRCS) $(COMPONENT_JAVA) $(EXTRA_SRC)))

# The app's file: here, or in a component plugged in (status item 220, step 3.8).
APP_FILE := $(firstword $(wildcard $(addsuffix /$(APP_PKG)/$(APP_NAME).java,$(APP_SRC) $(COMPONENT_APPS))) \
              $(APP_SRC)/$(APP_PKG)/$(APP_NAME).java)

# Runtime and generated sources are compiled WHOLESALE; the app is named. See
# the comment on `classes` for why it is this way round.
BULK_SRCS := $(TARGET_SRCS) $(EXTRA_SRC)

.PHONY: all classes preprocess jop clean clean-all

all: jop

# THE RUNTIME IS COMPILED WHOLESALE; THE APP IS REACHED FROM ITS ENTRY POINT.
#
# This used to pass -sourcepath and name only $(APP_NAME).java. That makes javac
# emit just the classes reachable from that entry point, so classes the JVM
# needs but the application never mentions -- java.lang.Throwable among them --
# were never written, and PreLinker failed:
#
#   ClassInfoNotFoundException: Class 'java.lang.Throwable' could not be loaded
#
# It survived because a populated build/classes from an earlier, wider compile
# satisfies PreLinker. The failure only appears from clean -- and by then NONE of
# the .jop files in this directory could be regenerated. See item 61.
#
# The other seven apps just `find` everything, but that is wrong HERE: this
# directory holds apps with different dependencies (NetTest and HttpServer need
# EXTRA_SRC=../../net/src), so compiling all of src/test fails unless every
# optional source root happens to be supplied. Hence the split -- bulk-compile
# the runtime, name the app, and let -sourcepath pull in what it uses.
classes:
	mkdir -p $(CLASSES_DIR) $(APP_WORK_DIR)
	find $(BULK_SRCS) -name '*.java' $(CONST_EXCLUDE) > $(APP_WORK_DIR)/sources.txt
	$(TARGET_JAVAC) $(TARGET_JAVAC_FLAGS) \
		-sourcepath $(SRCPATH) \
		-d $(CLASSES_DIR) \
		@$(APP_WORK_DIR)/sources.txt $(APP_FILE)

preprocess: classes
	mkdir -p $(PP_DIR)
	$(JAVA) $(LINKER_FLAG) -classpath $(TOOLS_CP) \
		com.jopdesign.build.PreLinker \
		-c $(CLASSES_DIR) -o $(PP_DIR) $(APP_PKG)/$(APP_NAME)

jop: preprocess
	$(JAVA) -Dmgci=false $(LINKER_FLAG) -classpath $(TOOLS_CP) \
		com.jopdesign.build.JOPizer \
		-cp $(PP_CLASSES_DIR) -o $(JOP_OUT) $(APP_PKG).$(APP_NAME)

# This app's products only -- see APP_WORK_DIR. `make clean APP_NAME=X` cleans X.
clean:
	rm -rf $(APP_WORK_DIR) $(JOP_OUT) $(JOP_SIDE)

# Every app built here (java/Makefile's `clean` uses this).
clean-all:
	rm -rf $(BUILD_DIR)
