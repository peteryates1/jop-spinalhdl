# Item 195 — ~~A stack access past the spill region raises spOv, then the program hangs instead of throwing~~ — CLOSED 2026-12-07: the exception was taken one bytecode late

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 195](../current-status.md#item-195).


**Found 2026-12-06** while closing [item 185](../current-status.md#item-185). **Seen in
simulation; cause not looked into.**

On a stack-cache core an AR-addressed stack access (`Native.rdIntMem`,
`Native.wrIntMem`: `star` then `ldmi`/`stmi`) past the core's spill region
raises `arFault`, ORed into `spOv` (item 133), which `Sys` turns into
EXC_SPOV. `StackCacheArAccessTest` shows the fault is raised and that the
access reaches no memory. But in the whole machine the exception never arrives
as a StackOverflowError: `jvm.StackOverflowTwice` with only
`try { Native.rdIntMem(60000); } catch (StackOverflowError e) {...}`, and no
stack overflow before it, prints its name and then nothing on
`JopJvmTestsStackCacheBramSim` (`wukongDdr3` image, item 185's fixed RTL and
runtime): 20M cycles, max SP 169, no verdict. With an overflow caught first,
the same access instead ran SP up to 65,091.

**Who is hit:** only code that reads or writes the stack by address past its
region -- `Native.*IntMem` with a bad address, or a corrupted frame walked by
`f_athrow` or the GC's stack scan. Ordinary Java cannot address the stack.

**Failing test first:** the access above, caught as StackOverflowError, in
`SpOvAll`; the trace of where the core goes after the fault (the exception
dispatch at a bytecode boundary vs. the AR access still in flight).

**CLOSED 2026-12-07 -- not a hang: an exception taken one bytecode late.**

`jvm.StackArFault` (new, first in `SpOvAll`): `Native.rdIntMem(60000)` and
`Native.wrIntMem(0x5A5A, 60000)`, each in its own `try`, each must be caught,
and a local must survive. On HEAD it printed `StackArFaultni 008102 000010 000
255` -- `JVMHelp.noim` walking a garbage frame -- and never finished.

**Traced** (`JopStackCacheSim` now takes `JOP_TRACE_AFTER=<text>`
`JOP_TRACE_CYCLES=n` and prints pc/jpc/sp/vp/A/B/exc and stack writes per
cycle): the READ faulted and WAS caught. The WRITE faulted, but the unwind then
called `setSP(74)` with VP at 104 and SP fell to 19, inside the microcode
scratch. The cause is in where the exception is taken:

- The fault reaches bcfetch 3 cycles after `ldmi`/`stmi` is FETCHED (decode;
  `arFault`'s register; `Sys.excPend`'s register), but `nxt` dispatches the next
  bytecode when IT is fetched, and both were `ldmi nxt`/`stmi nxt`. So the next
  bytecode was already dispatched -- possibly executed -- and the exception was
  taken after it, its pc past the access. JOPizer makes a `Native` call one
  byte, so the next bytecode is right there: after the read it was a
  `putstatic` still inside the `try` (caught, by luck); after the write it was
  the `goto` that leaves the `try` (missed, and the unwind went on through the
  callers into a wrong frame).
- The write's fault was a further cycle late: raised from the write itself, a
  cycle after decode.

**The fix.**
- `StackStage`: the write's `arFault` is raised from its decode cycle
  (`io.wrEna`, `selWra < 6`, `outsideRegion(wraddr)`), as the read's is. New
  unit test in `StackCacheArAccessTest`: spOv must rise the same number of
  edges after an `stmi`'s decode as after an `ldmi`'s -- **red 3 vs 2** on
  HEAD, green after.
- `asm/src/jvm.asm`: `jopsys_rdint`/`jopsys_wrint` end `ldmi; nop; nop; nop nxt`
  (and `stmi`), so `nxt` is fetched when the fault arrives and bcfetch takes
  the exception ON the access, its jpc increment suppressed. Measured: one
  `nop` and two `nop`s still failed (the trace shows the next bytecode's
  microcode already running when `exc` arrives); three pass. A pipeline stall
  cannot replace them: the stall would come at decode, after `nxt` had
  dispatched.

| `SpOvAll` on `JopJvmTestsStackCacheBramSim` (`wukongDdr3`) | result |
|---|---|
| HEAD | `ni ...`, no verdict |
| decode-time write fault only | same |
| + 1 nop, + 2 nops | same |
| + 3 nops (the fix) | `StackArFault ok`, `StackOverflowTwice ok`, PASS 2/2 |

**Cost:** 3 cycles per `Native.rdIntMem`/`wrIntMem` on every design (the GC's
own-stack scans, `f_athrow`, `JVMHelp.trace`). DoAll on the uncached default:
44,477,039 cycles against 44,474,872, **+0.005 %**.

**Regressions:** DoAll 68/68, cached DeepAll 4/4, `JopIhluGcBramSim` (2
cores, STACKROOT) PASS, `SpOvWrap` PASS, unit tests 12 + 764, formal 150/150.

**Hardware (2026-12-07):** Wukong `wukongDdr3` (stack cache on, 512-word
default, this fix; Vivado timing MET, WNS +0.013 ns):

| App | runs | result |
|---|---|---|
| `SpOvAll` | 3 | 3/3 -- `StackArFault ok`, `StackOverflowTwice ok` each run |
| `DeepAll` | 3 | 3/3 (4 ok) |
| `DoAll` | 3 | 3/3 (68 ok) |
| `SpOvWrap` | 1 | `Uncaught exception: StackOverflowError`, `JVM exit!` (correct; hw_verify scores any uncaught exception as a crash) |

**Guard:** `StackArFault` in `SpOvAll` (CI's deep-stack entry, now `PASS: 2 ok
of 2 tests`) and the timing test in `StackCacheArAccessTest`.
