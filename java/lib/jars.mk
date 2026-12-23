# SPDX-License-Identifier: GPL-3.0-or-later
# This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
# Processor (Martin Schoeberl et al.). Authorship: see the git history.

# THE JARS THE LINKER NEEDS, in java/lib/: JOPizer and PreLinker are compiled
# against them and run with them. Every Makefile that builds or runs the
# linker takes its class path from here, so an upgrade changes one line; the
# BCEL 6 upgrade (status item 213) found the old jar named in ten places.
# THIRD-PARTY.md records each jar's licence, source and checksum.
LINKER_JARS := bcel-6.14.1.jar commons-lang3-3.22.0.jar commons-io-2.22.0.jar \
               log4j-1.2.15.jar jgrapht-jdk1.5.jar

# $(call linker_classpath,<java/lib as the including Makefile reaches it>)
linker_jars_empty :=
linker_jars_space := $(linker_jars_empty) $(linker_jars_empty)
linker_classpath = $(subst $(linker_jars_space),:,$(strip $(addprefix $(1)/,$(LINKER_JARS))))
