# SPDX-License-Identifier: GPL-3.0-or-later
# This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
# Processor (Martin Schoeberl et al.). Authorship: see the git history.

# WHICH JDK decides what the .jop image looks like (measured 2026-12-23 on
# DoAll, item 213 stage 4):
#
#   TARGET_JAVAC  compiles the target code (config.mk; the host's javac). JDK 17
#                 and JDK 21 give the same image. JDK 8's javac gives a
#                 different one, 23 words larger: newer javacs drop redundant
#                 checkcasts, build an enum's values() array in a helper, and
#                 no longer mark anonymous classes final.
#   JAVA          runs PreLinker and JOPizer. JDK 17 and JDK 21 give the same
#                 image words; only some of the comments in the .jop differ,
#                 because JDK 19 changed how Float and Double print.
#
# So a CI result (JDK 17) reproduces here with JDK 17 or 21.
JAVA ?= java

ROOT := ../..
TOOLS_DIR := $(ROOT)/tools
TARGET_DIR := $(ROOT)/runtime
LIB_DIR := $(ROOT)/lib

# Per-configuration build tree (Const.java, classes, .jop) under
# build/<config>/java/. Included AFTER TARGET_DIR is set -- config.mk builds
# paths from it.
PROJECT_ROOT := $(ROOT)/..
include $(ROOT)/config.mk

APP_PKG := jvm
APP_NAME := DoAll
APP_SRC := src

# NO IN-TREE FALLBACK. This was $(if $(JAVA_OUT),...,build): unreachable,
# because config.mk always sets JAVA_OUT -- but `make ... JAVA_OUT=` put the
# build straight back beside the source. An unreachable fallback to the old
# layout is still a way back into it.
BUILD_DIR := $(JAVA_OUT)/apps/$(APP_DIR_NAME)
CLASSES_DIR := $(BUILD_DIR)/classes
PP_DIR := $(BUILD_DIR)/pp
PP_CLASSES_DIR := $(PP_DIR)/classes
JOP_OUT := $(JAVA_OUT)/apps/$(APP_DIR_NAME)/$(APP_NAME).jop

# Classpath for tools
include $(LIB_DIR)/jars.mk
LIB_CP := $(call linker_classpath,$(LIB_DIR))
TOOLS_CP := $(JOPIZER_JAR):$(LIB_CP)

.PHONY: all classes preprocess jop clean

all: jop

classes:
	mkdir -p $(CLASSES_DIR) $(BUILD_DIR)
	find $(APP_SRC) $(TARGET_SRCS) -name '*.java' $(CONST_EXCLUDE) > $(BUILD_DIR)/sources.txt
	$(TARGET_JAVAC) $(TARGET_JAVAC_FLAGS) -d $(CLASSES_DIR) @$(BUILD_DIR)/sources.txt

preprocess: classes
	mkdir -p $(PP_DIR)
	$(JAVA) $(LINKER_FLAG) -classpath $(TOOLS_CP) \
		com.jopdesign.build.PreLinker \
		-c $(CLASSES_DIR) -o $(PP_DIR) $(APP_PKG)/$(APP_NAME)

jop: preprocess
	$(JAVA) -Dmgci=false $(LINKER_FLAG) -classpath $(TOOLS_CP) \
		com.jopdesign.build.JOPizer \
		-cp $(PP_CLASSES_DIR) -o $(JOP_OUT) $(APP_PKG).$(APP_NAME)

clean:
	rm -rf $(BUILD_DIR) $(JOP_OUT)
