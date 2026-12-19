#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-12-19 in a scratch tree: `prune` with no start mark exits 1
# ("no start mark -- run 'start' first") rather than pruning against nothing;
# after `start`, with entries old1/old2 untouched, kept touched and new1
# created, it dropped exactly old1 and old2 ("2 used, 2 unused dropped") and
# keyed on the two survivors. Not a guard of the tree -- a CI helper -- but it
# decides what CI keeps, so it is held to the same rule.
#
# The CI half of the Verilator model cache (JopSimDefaults.cachedModels,
# build/simWorkspace/.cache): which earlier run's models a job starts from, and
# which of its own it keeps for the next run.
#
#   sim-model-cache.sh prefix   before the restore: prefix=<key prefix> to
#                               $GITHUB_OUTPUT
#   sim-model-cache.sh start    after the restore: marks the job's start
#   sim-model-cache.sh prune    after the sims: deletes every entry this job did
#                               not use, key=<prefix><fingerprint> to $GITHUB_OUTPUT
#
# WHAT DECIDES REUSE IS SPINALSIM, NOT THIS KEY. Each entry is a directory named
# by the SHA-1 of a model's Verilog, `$readmem` images, Verilator flags and
# version; a sim uses an entry only when its own files hash to that name. A
# restored entry for a design that has since changed is simply never looked up.
# The key only chooses which run's directory to restore: the latest one for the
# same job, matrix entry and runner image (the image because the C++ compiler
# is NOT in SpinalSim's hash).
#
# WHY PRUNE. A hit or a compile touches its entry, so after the sims every entry
# not newer than the start mark went unused this run. The mark is made AFTER
# the restore, so this holds whether tar kept the entries' old times or not.
# Saving only the used ones keeps each job's cache to one run's models (the
# unit tests' ~80 are the largest set) instead of growing without bound -- the repo's 10 GB of Actions
# cache also holds the yosys build, which costs ~25 min to remake when evicted.
# The key is a fingerprint of the entry names, so a run that compiled nothing
# new saves nothing: ci.yml skips the save when it equals the restored key.
set -euo pipefail
cd "$(dirname "$0")/../.." || exit 2

dir=build/simWorkspace/.cache
mark=build/simWorkspace/.cache-job-start
prefix="simmodels-${GITHUB_JOB:-local}-${JOB_INDEX:-0}-${ImageOS:-unknown}-${ImageVersion:-unknown}-"
out="${GITHUB_OUTPUT:-/dev/stdout}"

case "${1:-}" in
  prefix)
    echo "prefix=$prefix" >> "$out"
    ;;
  start)
    mkdir -p "$dir"
    n=$(find "$dir" -mindepth 1 -maxdepth 1 -type d | wc -l)
    echo "sim-model-cache: $n models restored"
    # Newer than every restored entry, older than anything the sims touch. The
    # sleeps: file times come from a coarse clock, so two touches a few ms
    # apart can carry the same time, and `find -newer` is strict.
    sleep 1; touch "$mark"; sleep 1
    ;;
  prune)
    [ -f "$mark" ] || { echo "sim-model-cache: no start mark -- run 'start' first"; exit 1; }
    mkdir -p "$dir"
    before=$(find "$dir" -mindepth 1 -maxdepth 1 -type d | wc -l)
    find "$dir" -mindepth 1 -maxdepth 1 -type d ! -newer "$mark" -exec rm -rf {} +
    after=$(find "$dir" -mindepth 1 -maxdepth 1 -type d | wc -l)
    fp=$(find "$dir" -mindepth 1 -maxdepth 1 -type d -printf '%f\n' | sort | sha1sum | cut -c1-16)
    echo "sim-model-cache: $after models used this run ($((before - after)) unused dropped), $(du -sh "$dir" | cut -f1)"
    echo "key=$prefix$fp" >> "$out"
    ;;
  *)
    echo "usage: $0 prefix|start|prune"; exit 2 ;;
esac
