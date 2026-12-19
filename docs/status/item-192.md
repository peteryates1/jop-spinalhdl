# Item 192 — ~~Facts restated across languages with nothing tying the copies, and the coverage the round found missing~~ — CLOSED 2026-12-08: one definition for each, every side held to it; the coverage written found a full IHLU lock table silently ignored, and three defects behind it

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 192](../current-status.md#item-192).


**Found 2026-12-03** by every review of the round B10-B16
([item 110](../current-status.md#item-110)). Each copy agrees TODAY — verified against generated
`Const.java` files and elaborated Verilog — so nothing is broken; each is a
divergence nobody would see.

**Restated constants**
- GC sub-addresses: `Sys.scala` decodes `is(3)`, `is(8)`, `is(13)`, `is(14)`
  (`:452-453, 477, 523, 525`); `ConstGenerator.scala:368, 394, 404, 426-427`
  restates them as `SYS_BASE + n`; `JopIoSpace` names only 0-7 and 15;
  `jvm.asm:186-188` restates `io_lock`, `io_cpu_id`, `io_signal`.
- Card sub-addresses: `JopCluster.scala:654-668` and `JopCore.scala:401-403`
  use literals instead of `JopIoSpace.CARD_*`; `CardTableTestWiring.scala:49-63`
  is a hand copy of the cluster's wiring, so single-core sims test the copy.
- Exception codes and register: `ConstGenerator.scala:313-323`,
  `jvm.asm:176,181-183`, `BmbMemoryController.scala:645/1106/1111/1348`,
  `Sys.scala:533`; JopSim hardcodes `SYS_EXC = 0xf1`.
- `sthw` operation numbers: `jvm.asm` writes `sthw 32/37/34…` with the meaning
  only in comments; the compute units match `io.op === n` literals.
- `IO_DEADLINE` (SYS+10) has no RTL behind it.
- `EXC_DIVZ` (8) and `EXC_ROLLBACK` (4) have no producer; `EXC_MON` (5) means
  "Ihlu lock table full"; any other code reaches a silent `for(;;)` at
  `JVMHelp.java:192`.

**Coverage gaps**
- `IhluFormal` lacks the three halt properties `CmpSyncFormal` proves
  (`:162, 199, 234`) though Ihlu is the copy the boards run; `haltViolated`
  and `gcHaltActive` appear in no Ihlu test.
- `IO_GC_MUTATOR` is blind to a halted core that still executes
  (`someoneRunning` ignores `stopped` and `stackFlushed`).
- `SysFormal` does not check "write 13 → `gcHalt`" or "read 8 →
  `othersHalted`".
- No test of `aastore`, `arraycopy` or `putstatic` storing a young reference
  into tenured memory across a minor GC (`putfield` only). `arraycopy` is covered since 2026-12-05 by `SmpArrayCopy` ([item 182](../current-status.md#item-182)): young references copied into a promoted `Object[]` survive the next minors.
- Nothing asserts an interrupt raised during a GC stop is taken after release
  (`BytecodeFetchStageFormal.scala:268-270` checks only that it is not taken
  during it); `JopInterruptSim`, `ThreadAll`, `IntHandlerGcTest` are not in CI.
- `EXC_MON` from the microcode path, and `ldiv`/`lrem` by zero, are untested.

**What to build:** a test that parses `jvm.asm`'s `io_*`/`exc_*` constants
and requires them equal to what `ConstGenerator` emits; named `JopIoSpace`
constants used by `Sys`, `JopCluster`, `JopCore` and `ConstGenerator` alike;
the three Ihlu properties, each proved red; and the missing cases above, each
seen to fail first where the code it guards can be broken.

**Closed 2026-12-08 — each restated fact has one definition that every side
is held to, and the missing coverage is written. Writing it found three
defects on the lock-table-full path and one blind spot in the halt counter.**

**Restated constants** (part 1, commit 2ce49426)

- **Sys's register map is `JopIoSpace.SysRd`/`SysWr`**, both directions.
  - Sys decodes those names.
  - ConstGenerator writes them.
  - `asm/src/io.inc`, generated from `JopIoSpace.asmInclude`, is the
    microcode's copy. It replaces `jvm.asm`'s negative numbers, the boot
    device's aliases among them.

  The old named addresses had `SYS_TIMER` on `IO_SWINT`'s sub-address.
  `monitorexit` wrote the unlock register through a symbol named
  `io_cpu_id` (the same address, read side); it now writes `io_unlock`.
- **The exception codes are `ExcCode`.** Sys, the memory controller,
  Const.java and `io.inc` take them from it.
  - `EXC_DIVZ` and `EXC_ROLLBACK` had no producer and are gone.
  - `IO_DEADLINE` had no register behind it and is gone too.
  - `JVMHelp.handleException` names an unknown code where it parked in
    silence.
  - JopSim takes `sys_int`/`sys_exc` from JopInstr.
- **The card registers are `JopIoSpace.CardReg`.** `CardTable.snoop` and
  `CardTable.control` are the one copy of the table's wiring. `JopCluster`
  and `CardTableTestWiring` both call them; the single-core harness had a
  hand copy, so the single-core sims tested the copy.
- **The `sthw` operations are `jop.core.CuOp`.** The four units decode its
  names, and `jvm.asm` writes `sthw CU_LMUL` from `asm/src/cu.inc` where it
  wrote `sthw 34` with the meaning in a comment.
- Evidence for part 1:
  - The microcode's ROM, RAM and jump-table data are identical in all three
    variants.
  - The `ep4cgx150Serial` and `wukongDdr3AllCu` Verilog is identical once
    line-number names are normalised.
  - DoAll, DeepAll and IHLU GC ran at item 191's cycle counts exactly.

**Coverage, and what it found** (part 2)

- **Ihlu never reported a full lock table.** The table-full branch set
  `statusReg`, and the end of `EXECUTE` cleared it in the same cycle, so the
  clear won.
  - A 33rd lock was silently not granted.
  - The core ran on as if it held the lock, so mutual exclusion was gone.
  - Its `monitorexit` found no slot and was ignored.
  - `EXC_MON` was never raised.

  The clear now comes first.
- **The `IllegalMonitorStateException` for a full table could not be
  thrown.** `f_athrow` began with `Native.lock(0)`, which under Ihlu needs a
  slot of its own, so the throw raised `EXC_MON` again and recursed. Under
  CmpSync the same lock stopped every other core for the length of an
  unwind. `f_athrow` now holds interrupts through `IO_INT_HOLD` and releases
  the hold where it ends when `RAM_LOCKCNT` is 0. That is the effect the
  lock pair had on the hold (item 186), without the lock.
  `JopExcIntSim` and the ExcIntTest differential still pass.
- **A failed `monitorenter` kept its lock count.** The exception is located
  at the `monitorenter`, before the `synchronized` block's handler range, so
  no `monitorexit` undoes it. The microcode now uncounts it before raising
  `EXC_MON`; each failure had left the count, and the interrupt hold it
  gates, one high. `Const.RAM_LOCKCNT` is new; `ClassLayoutTest` holds it to
  Jopa's variable order.
- **The halt-violation counter (`IO_GC_MUTATOR`) missed a halted core that
  had not yet stopped.** `halted` means only that the core will freeze at its
  next microcode wait (item 165). `someoneRunning` now counts a core unless
  it is halted AND stopped, in Ihlu and CmpSync. `GC.haltDeltaMax` is
  unaffected: it is read after `othersHalted`, when every core has stopped.
- **Ihlu's "lock owner exempt from gcHalt" property was vacuous.** It assumed
  no lock request was ever made, so no core ever owned a lock. It is replaced
  by a scenario in which core 1 takes a lock, the property asserts that it
  owns it, and core 0 then halts.
- **Already covered or already written:**
  - `aastore` into tenure was covered by `GenBarrierTest` (item 189).
  - `arraycopy` was covered by `SmpArrayCopy` (item 182).

**Guards.**

- `IoSpaceTest` (9) and `ComputeUnitOpTest` (3). All 12 were red against the
  unconverted consumers.
- `IhluFormal`, with the vacuous property removed and 8 new:
  - a lock owner runs through a halt;
  - `haltViolated` while it does, and LOW when the halt is honoured;
  - `othersHalted` FALSE while it does;
  - `haltViolated` while a halted core has not stopped;
  - `gcHaltActive`;
  - a full table is reported, and not while a slot is free.
- `CmpSyncFormal` +1 (halted but not stopped).
- `SysFormal` +2: a write to `IO_GC_HALT` drives the request; a read of
  `IO_GC_HALTED` returns `othersHalted`.
- `BytecodeFetchStageFormal` +1: an interrupt raised during a GC stop is
  taken at the first fetch after it.
- `LockTableFull` (`java/apps/Small`, RTL, 2 cores, in CI).
- `GenBarrierTest` + `putfield` and `putstatic`.
- `DivZero` + `ldiv` and `lrem`.
- New in CI:
  - `LockTableFull`;
  - `JopInterruptSim` (~5.4M cycles);
  - ThreadAll through `JopGenGcAppSim` (~5.8M cycles);
  - `IntHandlerGcTest` in JopSim. It needs ~175M cycles, about half an hour
    of RTL, and JopSim's collector and interrupts are held to the RTL by the
    differentials.

**Red first.**

- The defect properties were red on the unfixed code:
  - Ihlu's full table;
  - halted-but-not-stopped, in Ihlu and CmpSync.
- `LockTableFull` failed at each stage:
  - With HEAD's Ihlu: forty nested locks, no exception (`locks taken: -1`).
  - With only Ihlu fixed: it hung, recursing in `f_athrow`.
  - With `f_athrow` fixed as well: the lock count was left at 2.
  - With all three: OK.
- Every property that passed on first run was shown red by a scratch break
  of the code it guards:
  - the owner exemption removed (2 properties);
  - `violated` tied low;
  - `violated` tied to the request;
  - `gcHaltActive` including the core's own request;
  - `IO_GC_HALT` writing the wrong bit;
  - `IO_GC_HALTED` reading `halted`;
  - the stop dropping the interrupt latch;
  - status raised on an allocation.
- The Java cases were broken in JopSim:
  - `putfield` failed with no card scan (`field 16`);
  - `putstatic` failed with the static roots skipped after the first two
    minor GCs (`static 15`). Both stores moved into a helper method for this:
    from `main`'s frame a stale operand-stack slot kept the new `Cell` alive
    through the conservative stack scan;
  - `ldiv` and `lrem` without their zero check took DoAll to 67/68 each.

**Evidence.**

- The microcode's ROM changed only in `monitorenter`'s failure path.
- Simulations:
  - DoAll 68/68 at 44,477,651 cycles. That is 499 more than before, from
    `f_athrow`'s I/O write and RAM read in place of the monitor microcode.
  - DeepAll 4/4 at 4,247,474.
  - `JopIhluGcBramSim` 2 cores, verified=192, at 23,007,867.
  - JopCardMarkSim, JopExcIntSim, LockTableFull.
  - SmpLockTest on 2 and 4 cores.
- JopSim:
  - the GenBarrierTest, ExcIntTest and TimerIntTest differentials;
  - JopSim HelloWorld and DoAll 68/68.
- Suites: unit 804, formal 163, `make check-build`, and the microcode guard.
- Ihlu's and CmpSync's halt counter now takes `stopped` into a registered
  path. No board timing was rerun for it.

Guard: `IoSpaceTest`, `ComputeUnitOpTest`, the new `IhluFormal`,
`CmpSyncFormal`, `SysFormal` and `BytecodeFetchStageFormal` properties,
`LockTableFull` in CI.

**On hardware, 2026-12-08, at bd3ea8c2.** This covers this item and the
items closed after it: 121, 122, 124-126, 75, 102 and 104-107. Each board was
cold-built in its own clone, then programmed and judged by `hw_verify` one
board at a time.

| board | build | DoAll | `SmpGcTest` (all cores) |
|---|---|---|---|
| Colorlight i5, `colorlightDbI5Sdram` | MET, 51.04 MHz post-route against 40 | 68/68 | -- |
| A-E115FB, `ae115fbDdr2Smp 2` | MET at seed 4: setup +0.158, hold +0.101 ns, all corners | 68/68 | `SMPGC OK`, 192 verified, `haltLeak 0` every round |
| Wukong DDR3, `wukongSmp 4` | MET, WNS +0.000, WHS +0.043 ns | 68/68 | `SMPGC OK`, 192 verified, `haltLeak 0` every round |

- **The A-E115FB 2-core still needs a fitter seed.** On the same path as item
  197's sweep, core 1's `BmbMemoryController.addrReg` into
  `LruCacheCore.cmdFifo`, the slack was:
  - default seed: -0.159 ns;
  - seed 5, which was +0.140 on 2026-12-06: -0.611 ns;
  - seed 3: -0.291 ns;
  - seed 4: +0.158 ns.

  No node from this item's Ihlu or halt-counter changes is among the worst
  paths.
- **The Wukong 4-core met timing with no margin:** WNS +0.000 ns, against
  +0.016 on 2026-12-06.
- **Item 124 held on a real fit.** The A-E115FB's map report shows Quartus
  loading this clone's own `build/microcode/serial/rom.mif` and `ram.mif`,
  with no SEARCH_PATH in the project.
- **`haltLeak` stayed 0 on both SMP boards.** The halt counter now counts a
  halted core that has not yet stopped, and does not fire across a
  collection.
