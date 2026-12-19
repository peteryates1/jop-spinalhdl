# Item 150 — ~~Four test apps and `JopIhluGcBramSim` are executed by nothing~~ — CLOSED 2026-12-09: each runs somewhere CI runs, and each verdict carries its count

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 150](../current-status.md#item-150).


`MultiDimTest`, `ArrayCastTest`, `MultiArrayGcTest` and `GcObjSizeTest` live in
`java/apps/Small/src/test/` and are named by **no** Makefile, workflow or sim —
verified 0 hits across `.github/`, `Makefile`, `java/Makefile`, `fpga/` and
`spinalhdl/src`. `JopIhluGcBramSim` is the same: `command grep -rn "IhluGc"`
over the build and CI trees returns nothing.

Four closed items rest on them:

| item | rests on |
|---|---|
| [2](../current-status.md#item-2) | `JopIhluGcBramSim` — its `verified == 0` anti-vacuity check |
| [23](../current-status.md#item-23) | `MultiDimTest` — 3-D/4-D/ref/zero-length after 30k rounds |
| [24](../current-status.md#item-24) | `GcObjSizeTest` |
| [26](../current-status.md#item-26) | `ArrayCastTest` — "now **36 checks**" |

`DoAll` does not substitute: item 23 says so explicitly — *"DoAll's
`MultiArray` passed throughout that defect."*

**The specific decay path.** `ArrayCastTest` prints `fails 0 / ARRAYCAST OK` and
**no count**, so deleting a check leaves it green and silently falsifies item
26's "36 checks". That is exactly the vacuity [item 2](../current-status.md#item-2) fixed in a
different sim by asserting `verified != 0`, and exactly what
[item 111](../current-status.md#item-111) is about.

**Open.** Either run them (a CI entry, or fold their assertions into `DoAll`) or
say in each item that its evidence is not executed. The cheap first step is a
count assertion in each app, so a silently shrinking test cannot pass.

**Closed 2026-12-09.** Each subject now runs where CI runs, and each verdict
carries its count, so a test that loses a case cannot print it.

- **`JopIhluGcBramSim` was already in CI**, since 1896cd2b (item 197), in the
  `jvm-suite-sims` DeepAll entry. That step greps `PASS: 2 cores`, a line the
  sim prints only with `verified != 0`.
- **`ArrayCastTest` counts its checks.** CI's card-table job runs it on both
  JopSim and the RTL and needs `ARRAYCAST OK 36 checks` from the RTL, with all
  46 lines equal (1.9M cycles).
- **`MultiDimTest` and `GcObjSizeTest` are too long for the RTL in CI:**
  MultiDimTest is 10 checks in about 71M cycles, GcObjSizeTest 5 rows at
  32 MB in 213M bytecodes. They run in JopSim through `jopsim-gc`, README step
  3d, whose entries now take `app:VERDICT[:memwords[:budget]]`.
- **`MultiArrayGcTest` was already in `jopsim-gc`.**
- **Items 2, 23, 24 and 26** now say where their evidence runs, and which
  numbers are hardware records rather than re-executed.
- **Found on the way:** at JopSim's 1 MB, GcObjSizeTest's out-of-memory rows
  leave a handle pointing past the heap. Filed as [item 202](../current-status.md#item-202).

Guard: CI step "JopSim against the RTL (array casts)" (`ARRAYCAST OK 36
checks`) and `make -C java jopsim-gc` (`MULTIDIM OK 10 checks`, `OBJSIZE OK 5
rows`).

- Red before the change: neither count was printed.
- Red with one check deleted: `ARRAYCAST OK 35 checks` and `MULTIDIM OK 9
  checks` each failed their step.
