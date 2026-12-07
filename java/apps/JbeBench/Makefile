# SPDX-License-Identifier: GPL-3.0-or-later
# This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
# Processor (Martin Schoeberl et al.). Authorship: see the git history.

# JavaBenchEmbedded (JBE) — the classic JOP application benchmark suite.
#
# Ported from /srv/git/jop.original/java/target/src/bench/jbe. Only LowLevel.java
# was changed (System.currentTimeMillis -> IO_US_CNT); the workloads are
# upstream so results stay comparable with the published JOP numbers.
#
# Entry point is jbe.DoApp — Kfl, UdpIp and Lift, the three APPLICATION
# benchmarks. Upstream's DoAll additionally pulls in a `Jitter` class that lives
# outside this package, so it is not carried over.
#
# JDK 6 for target compilation, system Java for running tools
# JDK 8's javac compiles the target code; where this host keeps it is the
# setup's (setup/host.toml, through host.mk). TARGET_JDK_HOME= still wins.
include ../../../host.mk
TARGET_JDK_HOME ?= $(call host_tool,jdk,8,TARGET_JDK_HOME)
TARGET_JAVAC = $(TARGET_JDK_HOME)/bin/javac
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

APP_PKG := jbe
APP_NAME ?= DoApp
APP_SRC := src

# NO IN-TREE FALLBACK. This was $(if $(JAVA_OUT),...,build): unreachable,
# because config.mk always sets JAVA_OUT -- but `make ... JAVA_OUT=` put the
# build straight back beside the source. An unreachable fallback to the old
# layout is still a way back into it.
BUILD_DIR := $(JAVA_OUT)/apps/$(APP_DIR_NAME)
CLASSES_DIR := $(BUILD_DIR)/classes
PP_DIR := $(BUILD_DIR)/pp
PP_CLASSES_DIR := $(PP_DIR)/classes
# The image name differs from the main class here (DoApp -> JbeBench.jop), and
# the variants are built by overriding both, e.g.
#   make APP_NAME=ScaleL2 JOP_NAME=ScaleL2.jop
# Override JOP_NAME, not JOP_OUT: JOP_OUT carries the build-tree location.
JOP_NAME ?= JbeBench.jop
JOP_OUT  := $(if $(JAVA_OUT),$(JAVA_OUT)/apps/$(APP_DIR_NAME)/$(JOP_NAME),$(JOP_NAME))

# Classpath for tools
LIB_CP := $(LIB_DIR)/bcel-5.2.jar:$(LIB_DIR)/log4j-1.2.15.jar:$(LIB_DIR)/jgrapht-jdk1.5.jar
TOOLS_CP := $(JOPIZER_JAR):$(LIB_CP)

.PHONY: all classes preprocess jop clean

all: jop

classes:
	mkdir -p $(CLASSES_DIR) $(BUILD_DIR)
	find $(APP_SRC) $(TARGET_SRCS) -name '*.java' $(CONST_EXCLUDE) > $(BUILD_DIR)/sources.txt
	$(TARGET_JAVAC) -source 1.6 -target 1.6 -d $(CLASSES_DIR) @$(BUILD_DIR)/sources.txt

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
