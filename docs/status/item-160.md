# Item 160 — ~~RT threads could not be constructed, and the scheduler had never run~~ — CLOSED 2026-10-02, ThreadAll 3/3 on hardware

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 160](../current-status.md#item-160).


**2026-10-02 — FIXED IN SIMULATION. Three defects, each red first.**

**1. `STACK_SIZE` is the stack SP can reach.** `ConstGenerator` emits `1 << ramWidth`
without a stack cache and `64 + spillWords` with one, and refuses a cache with no
spill region. Guard: `StackSpillGeometryTest` — red as *"wukongSdram:
Const.STACK_SIZE = 65536, but SP can reach at most 8255 ... 261,888 bytes instead
of 32,768"*.

**2. THE SCHEDULER RUNS.** `jvm.ThreadAll` (rewritten: both threads are created
BEFORE `startMission`, which sizes the scheduler's arrays; waits are bounded by the
microsecond counter; the threads print their own progress):

| build | before | after |
|---|---|---|
| `JopJvmTestsBramSim` (no cache) | `free=234536 need=523776 (2 x 261888)`, CONSTRUCT-THREW | `need=1536 (2 x 768)`, **`phase1 tickA=4 ok`**, phase 2 skipped (no cache), `ThreadAll OK` |
| `JopJvmTestsStackCacheBramSim` (cache), image linked for `wukongDdr3` | — | `aDd` then `Uncaught exception` and a flood of `ni` (not-implemented bytecode) |

The second row is the first time a thread deeper than the window was switched
out. The image is `wukongDdr3`'s because the stack-cache BRAM sim's default image is
linked for `ep4cgx150Serial`, whose `Const` has no cache; the two `Const.java`
files differ ONLY in the stack constants (diffed), so the sim now takes the preset as
its fourth argument.

**3. A stall re-issued the previous instruction's COMMANDS.** DecodeStage registers
each instruction's controls and applies them the next cycle, and during a
stack-cache stall it HELD them ("hold previous values"). The stack stage protects
its own registers from that with `rotBusyDly`; nothing protected the other
consumers, and they act in EVERY cycle a command is high:

- the memory controller re-latched `addrReg := A` for a held `stmwa`, after
  `stmwa`'s own pop had changed A. `int2extMem` is `stmwa; ldmi; stmwd` and the
  `ldmi` stalls (a word served from the spill region), so every word of the saved
  deep stack was written to address ~= the loop counter: the bottom of memory,
  where the program image is. That is the `ni` flood. A held `stmra`, `stmwd`,
  `putfield` or `iastore` re-issues the access.
- the compute unit re-pushed / re-started / re-popped.
- the bytecode fetch did the OPPOSITE with `stjpc`: it gated `jpc_wr` with its
  freeze, so the write was dropped in its own cycle and re-applied after the stall
  with A changed. `sys_int` is `stjpc; ldm jjhp` and `ldm` pushes: an interrupt
  arriving with SP one word below a non-resident bank returned to a garbage
  bytecode address.

Not only the new spill-region path: ANY rotation stall straight after a command
did this, e.g. `stmwa; stmwd` where `stmwd`'s pop crosses into a non-resident
bank. The original VHDL pipeline never stalled, so every consumer was written for
one-shot commands. Commands now clear during a stall (fire once), and `jpc_wr` is
applied whether or not its cycle is frozen. Guard: `DecodeStrobeStallTest` — red
as *"asserted for 11 cycles, not 1"* for all ten commands across a 10-cycle
stall; its no-stall control passes either way.

**And a thrash, found the same way.** On every switch away from a deep thread
`Scheduler.run()` sets VP to the next thread's stack (~800 words below its own
SP). `rotNeedVp` rotated for it, but its target is one bank below the active bank,
so it never arrived: a 192-word fill per instruction until `setSP` followed.
Correct, and an unbounded cost in a context switch. VP now rotates only within one
bank of SP (`StackCacheArAccessTest`: one far local cost **769 DMA reads**, now 1).

**After all three:** `ThreadAll` on the stack-cache sim:

```
aDdarRaaphase1 tickA=4 ok
phase2 deepRan=1 sp=896 localsOk=1 ok
ThreadAll OK
```

— a periodic thread ticking while a second one, 896 words deep, is switched out
from its deepest frame and back, locals intact. That is also item 133's last arm.

**HARDWARE, 2026-10-02 — Wukong DDR3 (stack cache), with all of the above:**
`ThreadAll` **3/3** (the same `aDdarRaa` interleaving, deep thread at SP 896),
`DeepAll` **2/2**, `DoAll` **68/68**. Timing MET — but by **+0.006 ns** WNS, down
from +0.131 ns. The worst path is item 133's spill-region detection chain (the
decoded `selRda` → `rdaddr` → bank compare → `rotBusy` → the fetch stage's ROM
address, 14 levels); it was the worst JOP path in the +0.131 ns build too, ending
one register earlier. How much of the 0.125 ns is the command-clearing logic's
extra `rotBusy` fanout and how much is placement is not separated. Computing each
address source's residency from registers, ahead of the `selRda` select, would
take the address MUX and the compare off that chain; not done.

**The bytecode fetch's freeze proof was refined, not just relaxed.**
`BytecodeFetchStageFormal`'s "stall freezes jpc, jinstr and the dispatch address"
failed on the `jpc_wr` change, correctly: a `stjpc` landing during a freeze moves
`jpc` and so `jpaddr`. It now asserts that jpc moves during a freeze ONLY by
`jpc_wr`, to exactly the written value, and keeps the dispatch-address invariant
for every freeze without one. That exception is safe only because the
instruction waiting after `stjpc` is never a dispatch or an operand fetch, so
that is now a guard of its own: `StjpcFollowerTest` checks it over every
assembled ROM (true today: `nop` or `ldm jjhp`).

**CLOSED 2026-10-02.** `RtThread` still has no user in the tree but this test,
which is now the coverage that was missing. Guard: `jvm.ThreadAll` (phase 1 on
every build, phase 2 where there is a stack cache), `StackSpillGeometryTest`,
`DecodeStrobeStallTest`, `StjpcFollowerTest`.

---

**2026-10-01 — the item as found:**

**Found 2026-10-01** while trying to test item 133's context-switch path. MEASURED,
not inferred — the test prints both numbers before allocating:

```
phase1 shallow free=234188 need=261888 CONSTRUCT-THREW
ThreadAll INCONCLUSIVE (thread construction failed)
```

**A single `RtThread` cannot be constructed.** `RtThreadImpl.java:170` is

```java
stack = new int[Const.STACK_SIZE-Const.STACK_OFF];
```

and `STACK_SIZE` is a **hardcoded literal 65536** in `ConstGenerator.scala:216`,
emitted identically for every configuration, cache or no cache:

```scala
|	/** Size of the on-chip stack cache including microcode scratch area */
|	public static final int STACK_SIZE = 65536;
```

65536 is the **16-bit virtual SP range**, not any physical stack — the comment
describes something else entirely. So every thread reserves the maximum addressable
stack, 65,472 ints = **261,888 bytes**, however little it uses. The vehicle here had
234,188 free.

**SCOPE: every BRAM configuration in the tree.** Anything with under ~262 KB of free
heap after its image cannot create one thread. DRAM boards with megabytes would not
notice, which is why nothing has ever tripped over it.

**AND NOTHING HAS EVER RUN IT.** `startMission` appears nowhere outside the runtime
(`command grep` over the whole tree), and the only app use of `RtThread` is
**commented out** (`java/apps/JbeBench/src/jbe/lift/Control.java:36,55`). So
`Scheduler.run()`, the whole-stack save/restore and `RtThreadImpl`'s swap have never
executed. Same shape as the `lmul_sw` finding: an implementation nothing selects
gets no coverage. Note the save/restore ALSO carries item 133's AR defect
(`int2extMem`/`ext2intMem` address through `star` -> AR), so there are two
independent problems stacked in that path and this one hides the other.

**Fix shape:** size the save area from the configuration rather than from a
hardcoded virtual range — the physical stack for a non-cache build, and for a cached
one the actual spill extent, not 2^16. Until then `java/apps/JvmTests/src/jvm/ThreadAll.java`
reports INCONCLUSIVE rather than passing, which is the honest state.

**This blocks item 133's context-switch arm.** Not the mechanism — that is
established in RTL and confirmed empirically for the same AR path by
`jvm.DeepThrow` — but the test, which cannot run until a thread can exist.
