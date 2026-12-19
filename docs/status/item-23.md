# Item 23 — ~~`f_multianewarray` handles exactly 2 dimensions — FIXED~~

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 23](../current-status.md#item-23).


~~**`f_multianewarray` handles exactly 2 dimensions**~~ — **FIXED
2026-08-06.** It was hardcoded to `dim == 2` and printed "dimensions not
supported" for anything else, so `new int[a][b][c]` was an unimplemented
trap. `JVMHelp.multiNew` now builds any nest up to `MAX_ARRAY_DIM = 8` by
recursing one level at a time. The spec allows 255, but a runaway nest would
overflow the stack part-way through allocating and leave a half-built
structure, which is worse than a clean refusal.

The part that mattered was never the loop, it was the **GC metadata**: only
the innermost level carries the element type and every level above it is a
reference array. Getting that wrong at two levels was `78cc968` — inner
arrays typed `IS_OBJ`, collector unable to size them or scan their elements,
premature collection with no visible fault. `MultiDimTest` checks 3-D and
4-D primitive, 3-D reference and the degenerate zero-length shapes **after**
30k rounds of churn and two full mark-compacts, because DoAll's `MultiArray`
passed throughout that defect and reading values back proves nothing.
10/10 on EP4CGX150 and XC7A100T, `MultiArrayGcTest` OK, DoAll 66/66.

What it did **not** close is the missing element class — now **item 26**,
so it is not buried inside a finished item.

**Executed in CI since 2026-12-09 ([item 150](../current-status.md#item-150)):** `make -C java jopsim-gc` (README step 3d) runs `MultiDimTest` in JopSim and needs `MULTIDIM OK 10 checks`. The 10/10 hardware results above are records from 2026-08-06, not re-executed.
