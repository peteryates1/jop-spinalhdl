#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-12-19 against images linked by the JOPizer of HEAD 9e97ac1e:
#   PhyRegs for ep4cgx150DbFull held 239 words of com.jopdesign.sys.Const
#   statics (words 208-446), and GenBarrierTest for ep4cgx150Serial 125.
# If you change this guard, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
# ---------------------------------------------------------------------------
# REGRESSION TEST (status item 212): a linked image holds no word for a
# compile-time constant.
#
# javac copies a `static final` primitive or String with a constant
# initialiser into every use and never reads the field; JOP never loads its
# ConstantValue attribute either, so the word the linker used to give it held
# 0 and was read by nothing. Const.java is nothing but such constants, so its
# class must contribute no static words at all. The linker now skips them, and
# a read of one -- were javac ever to emit it -- fails the link ("field ...
# not found") instead of reading 0.
#
# Usage: check-image-constants.sh IMAGE.jop [IMAGE.jop ...]
set -uo pipefail
[ "$#" -ge 1 ] || { echo "usage: $0 IMAGE.jop ..."; exit 2; }
fail=0
for img in "$@"; do
  [ -s "$img" ] || { echo "  FAIL $img: no image"; fail=1; continue; }
  # The statics are listed per class: a "//<tab>N: <class> static fields"
  # header, then one "//<tab>N: <name><type>" comment per word.
  n=$(awk '
    /\/\/\t[0-9]+: com\.jopdesign\.sys\.Const static fields/ { on = 1; next }
    on && / static fields/ { on = 0 }
    on && /^\t\t[-0-9, \t]+\/\/\t[0-9]+: / { c++ }
    END { print c + 0 }' "$img")
  total=$(awk '
    / static fields$/ { on = 1; next }
    on && /^\t\t[-0-9, \t]+\/\/\t[0-9]+: / { c++; next }
    on && !/^\/\/|^\s*$/ { on = 0 }
    END { print c + 0 }' "$img")
  if [ "$n" -ne 0 ]; then
    echo "  FAIL $img: com.jopdesign.sys.Const holds $n static words -- compile-time constants the linker should skip (item 212)"
    fail=1
  else
    echo "  $img: no static word for Const's constants ($total static words in all)"
  fi
done
[ "$fail" -eq 0 ]
