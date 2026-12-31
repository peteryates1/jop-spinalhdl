# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates

# THE CLOSURE DIRECTIVES, once: what holds the JOP core at 100 MHz on an
# Artix-7. Both build scripts apply them -- the non-project one as arguments,
# the project one as run properties (status item 203, which found the Au's
# project flow on Vivado's defaults while the Wukong's passed these). The
# Wukong and the i9+ each carried a copy of this line until then.
# .github/scripts/check-vivado-directives.sh holds every flow that must close
# to exactly this set, and every script to reading what it is passed.
CLOSURE_DIRECTIVES := JOP_SYNTH_DIRECTIVE=PerformanceOptimized JOP_SYNTH_RETIMING=yes \
                      JOP_OPT_DIRECTIVE=Explore JOP_PLACE_DIRECTIVE=ExtraTimingOpt \
                      JOP_PHYS_OPT_DIRECTIVE=AggressiveExplore JOP_ROUTE_DIRECTIVE=AggressiveExplore
