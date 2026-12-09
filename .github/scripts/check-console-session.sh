#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-12-09 against HEAD ce37f84b (status item 143), on a dummy
#   downloader: no session tool existed, and the item's own line, `setsid make
#   download & ... kill -TERM -$!` under job control, left the dummy and its
#   helper running (kill: No such process). Also red against a scratch
#   run_session.py whose stop signalled only the recorded PID and not the
#   session: the helper survived and stop still said "stopped". And red with
#   `setsid make download &` added to fpga/console.mk: check 3 named the line.
# If you change this guard, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
# ---------------------------------------------------------------------------
# REGRESSION TEST: stopping a background console run stops ALL of it (status
# item 143).
#
# Board tests started the downloader as `setsid make download ... &` and later
# ran `kill -TERM -$!`. Under job control `$!` is a setsid that forked and
# exited, so the kill named a process group that no longer existed. Three
# download.py processes were still holding serial ports 7h54m later, and the
# next download failed in a way that looks like a dead board.
# fpga/scripts/run_session.py replaces the line.
#
# THE CHECK runs everything against a dummy downloader. It records its PID,
# holds a file open as download.py holds the port, starts a helper, and
# sleeps. It is reached through a real `make`, as `make download` reaches
# download.py, so it is a grandchild of what the flow starts. No hardware.
#   0. CONTROL: the item's line, under `set -m`, must leave the dummy running.
#      Otherwise this dummy cannot show a leak, and the checks below prove
#      nothing.
#   1. run_session.py start/stop, with and without job control: nothing
#      survives, and stop says so.
#   2. run_session.py for: returns near its limit, and nothing survives.
#   3. No script in the flows hand-rolls `setsid` again.
# hw_verify.py's own console run is tested in fpga/scripts/test_hw_verify.py
# (test_a_timed_out_download_leaves_nothing_running).
# ---------------------------------------------------------------------------
set -uo pipefail
cd "$(dirname "$0")/../.." || exit 2
ROOT=$PWD

mkdir -p build
scratch=$(mktemp -d -p build .check-console-session.XXXXXX)
scratch="$ROOT/$scratch"
pids=()
cleanup() {
  for p in "${pids[@]}"; do kill -9 "$p" 2>/dev/null; done
  rm -rf "$scratch"
}
trap cleanup EXIT
fail=0
bad() { echo "  FAIL $*"; fail=1; }

cat > "$scratch/dl.py" <<'EOF'
import os, subprocess, sys, time
d = sys.argv[1]
held = open(os.path.join(d, "port"), "a")          # held, as download.py holds the tty
h = subprocess.Popen([sys.executable, "-c", "import time; time.sleep(600)"])
open(os.path.join(d, "pids.tmp"), "w").write(f"{os.getpid()} {h.pid}\n")
os.rename(os.path.join(d, "pids.tmp"), os.path.join(d, "pids"))
time.sleep(600)
EOF
printf 'download:\n\tpython3 %s/dl.py $(RUN)\n' "$scratch" > "$scratch/dl.mk"

# A fresh directory per run; waits for the dummy to record itself.
newrun() {
  run="$scratch/run$1"; mkdir -p "$run"
}
await_pids() {
  for _ in $(seq 1 100); do [ -s "$run/pids" ] && break; sleep 0.05; done
  [ -s "$run/pids" ] || { echo "  FAIL $1: the dummy downloader never started"; fail=1; return 1; }
  read -r -a got < "$run/pids"
  pids+=("${got[@]}")
}
alive() {  # alive PID: running, not a zombie
  [ -r "/proc/$1/stat" ] || return 1
  local st; st=$(sed 's/.*) //' "/proc/$1/stat" | cut -d' ' -f1)
  [ "$st" != Z ]
}
survivors() {  # the recorded PIDs still alive, after a moment to exit
  sleep 0.3
  local s=""; for p in "${got[@]}"; do alive "$p" && s="$s $p"; done
  echo "$s"
}

DL=(make -s -f "$scratch/dl.mk")

# 0. CONTROL: the line item 143 found leaking, under job control.
newrun 0
bash -c "set -m; setsid ${DL[*]} RUN=$run download >/dev/null 2>&1 & p=\$!; \
  for _ in \$(seq 1 100); do [ -s $run/pids ] && break; sleep 0.05; done; \
  kill -TERM -\$p 2>/dev/null; exit 0"
if await_pids "control"; then
  s=$(survivors)
  [ -n "$s" ] || bad "CONTROL: 'setsid make download & kill -TERM -\$!' under set -m left nothing" \
    "running -- this dummy cannot show item 143's leak, so the checks below prove nothing"
fi

# 1. start / stop, without and with job control.
for jc in "set +m" "set -m"; do
  newrun "1${jc// /}"
  bash -c "$jc; python3 fpga/scripts/run_session.py start --pidfile $run/sid \
    --log $run/log -- ${DL[*]} RUN=$run download" 2>/dev/null
  await_pids "start ($jc)" || continue
  msg=$(bash -c "$jc; python3 fpga/scripts/run_session.py stop --pidfile $run/sid" 2>&1)
  rc=$?
  s=$(survivors)
  [ -z "$s" ] || bad "start/stop ($jc): still running:$s"
  [ "$rc" -eq 0 ] && [[ "$msg" == *"stopped"* ]] || bad "start/stop ($jc): stop said '$msg' (exit $rc)"
done

# 2. for: bounded, in the foreground.
newrun 2
t0=$(date +%s)
# To a file, not $(...): a survivor holding the pipe would hang the guard
# instead of failing it.
python3 fpga/scripts/run_session.py for 1 -- "${DL[@]}" RUN="$run" download >"$run/for.out" 2>&1
rc=$?
t1=$(date +%s)
msg=$(cat "$run/for.out")
if await_pids "for"; then
  s=$(survivors)
  [ -z "$s" ] || bad "for: still running:$s"
fi
[ $(( t1 - t0 )) -le 10 ] || bad "for 1: took $(( t1 - t0 )) s to return"
[ "$rc" -eq 0 ] && [[ "$msg" == *"stopped after 1 s"* ]] || bad "for: said '$msg' (exit $rc)"

# 3. nothing in the flows hand-rolls setsid again.
hand=$(command grep -rIn --exclude=run_session.py --exclude="$(basename "$0")" \
  -E '(^|[^[:alnum:]_.])setsid([^[:alnum:]_]|$)' \
  fpga .github/scripts .github/workflows tools Makefile ./*.mk java/Makefile 2>/dev/null \
  | command grep -vE '^[^:]+:[0-9]+:[[:space:]]*#')
[ -z "$hand" ] || bad "setsid outside fpga/scripts/run_session.py:"$'\n'"$hand"

if [ "$fail" -ne 0 ]; then
  echo "       Stop a background console run with fpga/scripts/run_session.py, which"
  echo "       stops its whole session. 'kill -TERM -\$!' after 'setsid ... &' misses"
  echo "       it under job control (status item 143)."
  exit 1
fi
echo "  a stopped console run leaves nothing running (start/stop with and without job control, for)"
