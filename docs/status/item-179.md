# Item 179 — A method call and its return cost ~130 cycles, about half of Kfl's; `idle/direct` is mostly their memory reads

Journal split out of `docs/current-status.md` on 2026-12-20.
Summary and current state: [item 179](../current-status.md#item-179).

---

## A null check that is correct on JOP (2026-12-25)

**What was refused.** The general inliner refused every instance callee that
does not dereference `this` before its first side effect, because such a
callee needs a null check and jcopter's is `dup; ifnonnull S; athrow`. On JOP
`athrow` of null is not a NullPointerException: f_athrow matches each handler
by f_instanceof, which is 0 for null, so only a catch-all handler catches it.
DoAll had 748 such sites, DoApp 45.

**How JOP raises its own.** A null invoke (the microcode's `null_pointer`,
`jvm_call.inc`) and a null field or array access (`BmbMemoryController`)
both write EXC_NP to IO_EXCPT. Sys then calls `JVMHelp.except()`, whose
`handleException()` throws `NPExc`, the NullPointerException
`JVMHelp.init()` allocates. `JVMHelp.nullPoint()` is `throw NPExc`; it was
linked into every image and called by nothing.

**The check** (`GeneralInliner`, marked `port:`). In place of the call,
after the arguments are stored, with the receiver on top of the stack:

    dup; ifnonnull S; invokestatic JVMHelp.nullPoint()V; S: astore <this>

A callee that never reads local 0 gets `ifnonnull B; invokestatic
JVMHelp.nullPoint()V; B:` and no store. A non-null receiver costs 5
microinstructions (dup 1, ifnonnull 4), against ~150 cycles for the call.

**Why it is right on JOP:**
- **The same exception:** `NPExc`, the object the microcode's path throws,
  caught by type like it (NullPointerException, RuntimeException, Throwable).
- **The same point:** the arguments were evaluated before the call, and
  nothing of the callee has run. Their stores go to fresh locals that nothing
  reads: the inliner copies no handler, so every handler in the method is the
  caller's own.
- **The same handlers:** nullPoint throws from its own frame, so f_athrow
  looks the caller up at the invokestatic's pc, inside what replaced the call.
  The ranges that covered the call cover it; a range that ended at the call
  is re-ended at the last instruction that replaced it.
- **Interrupts:** f_athrow sets and releases the hold as for any throw (on
  the microcode's path Sys has set it already).
- **Before `JVMHelp.init()`** (class initializers) `NPExc` is still null, so a
  null receiver throws null there -- as on the microcode's path.
- `JVM.java`, `JVMHelp.java` and the microcode are unchanged. Without
  `JVMHelp.nullPoint` in the image, such callees are refused, as before.

**Tests: NullCheckInlineTest, DoAll's 71st.** Each callee but one is taken
with the check:
- virtual, calling a static before touching `this` (UdpIpNet.loop's shape);
  empty (UdpIpUdpHandler.loop's); a receiver under a long and a reference
  argument; a value whose assignment must not happen;
- private (invokespecial) and interface callees; a static callee whose
  virtual call on its argument needs the check; one that calls on `this`
  first (no check of its own; its inner calls' checks throw);
- nested: the inner receiver null after the outer's first side effect, with
  the outer callee whole when copied, and already holding its inner check;
- an empty callee as a try range's last instruction; the exception caught as
  each supertype, and passing out through a handler that does not match and
  out of a synchronized method; a loop that meets a null on its third pass.

Each probe returns OK, LATE, NO_THROW or ESCAPED. Its catch-all `finally`
returns ESCAPED for a thrown null, which on JOP only a catch-all catches, so
one failure does not end the suite. The test passes with the inliners off,
with the simple one alone, and with the general one before the change, which
refused all of it.

**Proved red** by nine defects planted in GeneralInliner, the test run alone
(OneTest) in JopSim:

| planted defect | NullCheckInlineTest |
|---|---|
| jcopter's `athrow` check | A-P failed, each ESCAPED; DoAll stops at NullPointer, 35 of 71 |
| no check | A-L and N-Q failed |
| `nullPoint` replaced by `arrayBound` | A-P failed |
| `ifnull` for `ifnonnull` | uncaught exception |
| the top argument checked, before the stores | uncaught exception |
| the check after the callee's body | A-K and N-Q failed |
| ranges ending at the call not re-ended | L and M failed |
| `this` never stored | JopSim stopped |
| the branch past the callee's first instruction | JopSim stopped |

**Guard: `check-inline-nullcheck.sh`** (CI: the jvm-suite-sims baseline
entry, 22 s). The test passes with the inliners off, so it proves the check
only while the inliner takes those callees. The guard links DoAll and reads
PreLinker's classes: each of 16 probe methods must call `JVMHelp.nullPoint`
and make no instance call. Proved red against cd5079b9 (the refusal) and with
`arrayBound` in place of `nullPoint`.

**Found writing the test, not a fault of the check:** in JOP's class library
`RuntimeException` extends `Throwable`, not `Exception`, so `catch (Exception
e)` misses every NullPointerException, the microcode's too.

**Measured on the EP4CGX150** (`ep4cgx150DbFull`, SDR, 80 MHz, one
bitstream; `jbe.DoApp` through `run_bench`, the two images alternated, three
rounds each; 1/s):

| | general, before | with the check | gain | over simple | over off |
|---|---|---|---|---|---|
| Kfl | 12,850, 12,840, 12,840 | 12,870, 12,870, 12,860 | +0.2 % | +10.7 % | +16.8 % |
| UdpIp | 4,810, 4,810, 4,813 | 5,178, 5,178, 5,181 | **+7.6 %** | +9.3 % | +11.3 % |
| Lift | 14,800 (3x) | 14,881 (3x) | +0.5 % | +2.7 % | +20.3 % |
| image (words) | 16,710 | 17,103 (+393, +2.4 %) | | +9.7 % | |
| general sites | 273 | 347, 57 with a check | | | |

- The before figures repeat step 4's (12,840 / 4,810-4,813 / 14,800), so its
  simple and off figures compare. A first series, stopped after five of its
  six runs, agreed to within 0.1 %.
- **UdpIp:** 6.0 fewer calls per iteration (JopSim `-Dcallstat`, LoopUdpIp:
  350,636 -> 290,631 in 10,000): `UdpIpNet.loop`, `UdpIpLoopback.loop` and
  `UdpIpLoopback.getIpAddress`, two each, all virtual. (`UdpIpUdpHandler.loop`,
  named in step 4, is not called in that loop.) The board saves 1,182 cycles
  per iteration, 197 per call removed, where stage 3 measured 156-167: about
  200 cycles per iteration more than the calls alone. Not investigated.
- **Kfl and Lift** lose 6 calls in a whole run (LoopKfl 160,911, LoopLift
  50,600), none in their loops, so their +0.2 and +0.5 % are not fewer calls.
  Lift's 14,881 is step 4's figure at 64 bytes. Not investigated.

**Image growth, every A/B input** (the same classes, e847990d's linker and
this one): 34 of 34 differ, as they must -- the runtime library has callees
that need a check. DoAll 85,028 -> 90,725 words (+6.7 %); NetTest and
DhcpTest +3,161 (+14.8 %, +14.6 %), HttpServer +4,277 (+15.5 %); JbeBench's
DoApp +393 and LoopKfl +371 (+2.4 %, +2.5 %); the other 28 apps +340-362
(+2.1-2.7 %).

**Checks:**
- **The A/B with the check forced off** (`nullPoint = null`): all 34 inputs
  (2,633 files) identical to e847990d's linker, each repeatable under
  `-XX:hashCode=2`. So the change alters nothing but the sites that get a
  check.
- **`HASH_ONLY=1`, all 34 inputs** with the check: each repeats under
  `-XX:hashCode=2` (2,633 files).
- **`check-inline-exclusions.sh`:** CallCost and jbe.micro link as with the
  inliners off.
- **Every `ci.yml` job that links or runs an image, run locally**, all
  passing:
  - build-microcode and the build-graph guards;
  - the four jvm-suite-sims entries: DoAll on the RTL three ways, DeepAll,
    SpOvAll, SpOvWrap, SmpGcTest's STACKROOT, the relink under another hash
    mode, DoAll in JopSim with the inliners off and with the simple one
    alone, the exclusions check and the new guard;
  - the three card-table groups, the six JopSim/RTL differentials among them;
  - the README walk-through, the unit suites (12 + 1,117) and
    compile-and-generate.

  Not run: the formal jobs (RTL) and check-recent-commits (GitHub's
  scheduling gate).
- **On the EP4CGX150**, timing met (worst slack +0.063 ns, hold, `e_rxc`, fast
  -40C; the CPU clock's worst setup slack +0.607 ns; no unconstrained clocks):
  - DoAll 71 of 71 twice (hw_verify): 2,367 general sites, 784 with a check;
  - NetTest twice: link 100M, DHCP lease 192.168.0.228; 874 general sites, 247
    with a check, the image 21,290 -> 24,451 words (+14.8 %).

### On every primary board, with item 217's link watch (2026-12-25)

Main at 3a3d8cf1: the null check and item 217 merged, every image relinked.
Bitstreams as built since the RTL last changed (2026-12-20); timing met on
every run.

| board / build | DoAll (twice) | NetTest |
|---|---|---|
| EP4CGX150 (`ep4cgx150DbFull`) | 71 of 71 | lease at 100M, 26 ms after `Link UP` |
| Wukong DDR3 (`wukongFull`) | 71 of 71 | lease at 1000M, 17 ms |
| Wukong SDR (`wukongSdram`) | 71 of 71 | -- (no Ethernet) |
| A-E115FB (`ae115fbDdr2Eth`) | 71 of 71 | lease at 1000M, 25 ms |
| Colorlight i9+ (`colorlightDbI9PlusEth`) | 71 of 71 | lease at 100M, 28 ms |
| Colorlight i9+ (`colorlightDbI9PlusEth1000`) | -- | lease at 1000M, 29 ms |
| Colorlight i5 (`colorlightDbI5Eth`) | 71 of 71 | lease at 100M, 38 ms |
| Wukong DDR3, 8 cores (`wukongDdr3Smp 8`) | 71 of 71; SmpGcTest `SMPGC OK` twice | -- |

Every image-linking `ci.yml` job also passed locally, in a fresh worktree of
3a3d8cf1.

## The general inliner on by default (2026-12-24)

**The owner's decision, 2026-12-24:** the general inliner becomes the
default at 48 bytes, after an SMP check. That followed DoAll on every primary
board and the item 214 fix.

**The SMP check.** The build is `wukongDdr3Smp 8`: the bitstream item 41
closed on (2026-12-20), and the RTL has not changed since. SmpGcTest and
DoAll were linked with `INLINE=general`; SmpGcTest had 201 simple and 140
general sites.
- **SmpGcTest:** `SMPGC OK` twice. `cores 8, publishers 7`; every round
  `lost 0 haltLeak 0`; `minors 10 verified 192 errors 0`; `STACKROOT ... OK
  (other core's stack IS scanned)`; `JVM exit!`. That is item 41's verdict.
- **DoAll:** 70 of 70, twice, on core 0. Timing met.

**The switch.** `java/config.mk` now has `INLINE ?= general` and
`INLINE_MAXSIZE ?= 48`. `INLINE=simple` links with the simple inliner alone,
`INLINE=` with neither. CI's step that ran DoAll with `INLINE=general` now
runs it with `INLINE=simple`, the one mode nothing else covers.

**The exclusions hold for both inliners.** The general inliner refuses
through `InlineHelper.canInline`, whose `checkPreliminaries` consults the
exclusion list for the invoker and for the invokee. Before the switch,
`check-inline-exclusions.sh` with `INLINE=general` found CallCost and
`jbe.micro` linked as with the inliners off, and changed without the
exclusion.

**Checks after the switch:**
- **Determinism:** `check-linker-ab.sh` with `HASH_ONLY=1`. All 34 inputs
  (2,620 files) repeat under `-XX:hashCode=2`.
- **Every `ci.yml` job that links or runs an image, run locally**, all
  passing:
  - the guards, the unit suites and the microcode build;
  - the three card-table entries, the six JopSim/RTL differentials among
    them;
  - the four jvm-suite-sims entries. The baseline's steps include DoAll
    with the simple inliner alone and with none, and the exclusions check.
  - the README walk-through.

  Two jobs were not run locally. The formal jobs check RTL. The
  check-recent-commits job is CI's scheduling gate, which needs GitHub's
  environment.

## The general inliner on the other primary boards (2026-12-24)

**The owner's decision, 2026-12-24:** `INLINE=general` stays opt-in. First
run DoAll and the network apps with it on the other primary boards, then
decide.

The other boards' bitstreams were rebuilt at 766f6682, because the RTL
changed on 2026-12-20 (item 41). The EP4CGX150's is the one built at
130b2bcf; the RTL has not changed since. Each met timing (hw_verify's
gate). Apps were linked with `INLINE=general`: DoAll had 1,888 simple and
1,505 general sites, NetTest 267 and 608.

| Board | Preset | DoAll | NetTest (DHCP lease) |
|---|---|---|---|
| EP4CGX150 | `ep4cgx150DbFull` | 70 of 70, twice | 192.168.0.228, MII 100M |
| Wukong, DDR3 | `wukongFull` | 70 of 70, twice | 100M and no lease in 5 of 7 runs: [item 214](../current-status.md#item-214) |
| Wukong, SDR | `wukongSdram` | 70 of 70, twice | (no Ethernet) |
| A-E115FB | `ae115fbDdr2Eth` | 70 of 70, twice | 192.168.0.231, GMII 1000M |
| Colorlight i9+ | `colorlightDbI9PlusEth` | 70 of 70, twice | 192.168.0.227, RGMII 100M |
| Colorlight i5 | `colorlightDbI5Eth` | 70 of 70, twice | 192.168.0.232, RGMII 100M |

The i5's JTAG probe first failed every transfer (`usb bulk write failed
-9`, a stalled endpoint). `usb_serial_map --reset colorlight-db-i5-0`
cleared it, as it did for the XC7A100T's probe on 2026-10-31.

**The Wukong's 100M link is a driver fault that the inliner's timing
exposed, not an inliner fault.** All runs used one bitstream and alternated
the images:

| NetTest image | 100M, no lease | 1000M, lease |
|---|---|---|
| general | 5 of 7 | 2 of 7 |
| simple (the default) | 0 of 5 | 5 of 5 |
| off | 0 of 7 | 7 of 7 |

- **What the inliner changed in `EthDriver.init`:** it copied only
  `delay()` and `toggleWd()`, faithfully. The MDIO calls, which set what the
  PHY advertises, were refused for size and run unchanged.
- **Why the waits got longer:** the copied delay loop keeps its counter in
  slot 4. `iload`/`istore` of a slot above 3 costs 2 cycles, where
  `iload_N`/`istore_N` costs 1, so a pass costs 17 cycles where it cost 14
  (`jvm.asm`). Every wait in `init()` is about a fifth longer.
- **Timing alone reproduces it,** four interleaved runs each:

  | image | post-reset wait | 100M, no lease |
  |---|---|---|
  | **inliner off** | 36 passes of `delay(500000)` in place of 30 | **3 of 4** |
  | general | 25 in place of 30 | 0 of 4 |
  | general, `EthDriver` excluded (`INLINE_EXCLUDE`) | 30 | 0 of 4 |

- **The driver,** item 214, has two parts:
  - its waits are counted loop passes, so the time from the PHY reset to the
    autonegotiation restart moves with the code and the clock;
  - it offers 10/100 to MACs that run only at 1000M, and on those a 100M link
    carries nothing.

**What this means for the general inliner's default:** every DoAll passed on
every primary board, and every NetTest failure traces to item 214.

**Item 214 fixed, the same day.** The driver now times its waits and
restarts autonegotiation 200 ms after the PHY reset. The Wukong's window,
measured, is about 2.5-2.65 s after it. With the fixed driver, the Wukong's
NetTest linked at 1000M with a lease in every run with the general inliner,
and with simple and with no inlining as well. The A-E115FB and the i9+'s
gigabit preset did the same with both inliners
([item 214](../current-status.md#item-214)).

## Step 4: the general inliner, off by default (2026-12-24)

**What it is.** `GeneralInliner` (`java/tools/src/com/jopdesign/jcopter/inline/`)
ports jcopter's `InlineOptimizer` code transformation, with
`StacksizeAnalysis` unchanged. In place of jcopter's greedy, WCET-driven
selection, the selection is static. It runs after SimpleInliner, with
`INLINE=general` (`-Djop.inline=general`), and `INLINE_MAXSIZE` (default 48
bytes) is the largest callee it copies. A callee is refused if it has an
exception handler or jsr, fails any InlineHelper check, needs an empty stack,
or needs a null check (JOP's `athrow` of null is not an NPE). The caller must
stay within `method.max.size` and `method.max.locals` from
`jop-linker.properties`. Inlined code is searched again, so a callee's own
calls are inlined in turn.

**Differences from jcopter's version, each marked `port:`:**
- **The call string of a copied invoke ends with the callee's ORIGINAL
  invoke,** as SimpleInliner's does. `CallString.contains` matches invokers,
  and a copy's invoker is always the caller, so with copies B and C calling
  each other would be inlined until the method was full. GeneralInlineTest's
  `isEven`/`isOdd` stop after one round each.
- **Locals:** a top-level site's callee takes slots from the caller's original
  `max_locals`. Sequential inlines share them: a callee's locals are dead once
  it returns, and javac writes every local before reading it. A site inside
  inlined code takes slots past its enclosing callee's.
- **Exception ranges** ending at the call are re-ended at the last
  instruction that replaced it (`MethodCode.endRangesAt`).

**Tests: GeneralInlineTest, DoAll's 70th.** Its callees are all ones
SimpleInliner refuses:
- branches, several returns, a loop, a tableswitch and a lookupswitch;
- `long` and `double` arguments and locals, and a value on the stack under
  the arguments;
- nested inlining with the outer callee's local live across the inner one;
- mutual recursion;
- an exception from inlined code, also at a try range's end;
- null receivers.

It passes with the inliner off, simple and general. **Proved red** by five
planted defects in GeneralInliner:
- **locals from slot 0:** nothing runs;
- **every copied branch to the end:** the run breaks;
- **ranges not re-ended:** GeneralInlineTest, an uncaught NPE;
- **the null-check refusal removed:** InlineTest, GeneralInlineTest and
  NullPointer T1, T3 and T9 fail;
- **nested locals overlapping:** GeneralInlineTest and Object Type Mix fail.

Writing these tests found the two null-check faults above, both in the
default build; the CI run found the third, also in the default build.

**Guard: a CI step.** The general inliner is off by default, so nothing
else in CI links with it. A new step in the baseline entry runs DoAll with
`INLINE=general` in JopSim.

**Checks.**
- **With it off:** the A/B check finds all 34 inputs (2,619 files) identical
  to 200193fa's linker and repeatable.
- **With `INLINE=general`, every `ci.yml` job run locally:** the guards, the
  unit suites, the card-table jobs (the six differentials among them), the
  four jvm-suite-sims entries and the README walk-through.
  - **The walk-through found a fault on the first run:** HelloWorld stopped
    at boot, because `SysDevice.getInstance` had been inlined into `main`.
  - **That was fixed separately in 9f41abab,** for both inliners (see the
    section on code that reads the running method's state). Every job then
    passed.
- **DoAll on the EP4CGX150:** 70 of 70, twice, timing met; 1,888 simple and
  1,505 general sites.

**Measured on the EP4CGX150** (SDR, 80 MHz, `jbe.DoApp`, 1/s; repeats agree
to 0.1 %; with 9f41abab's linker):

| | off | simple (default) | general 32 B | general 48 B | general 64 B |
|---|---|---|---|---|---|
| Kfl | 11,018 | 11,628 (+5.5 %) | 12,172 (+10.5 %) | 12,840 (+16.5 %) | 13,149 (+19.3 %) |
| UdpIp | 4,654 | 4,740 (+1.8 %) | 4,810 (+3.4 %) | 4,810-4,813 (+3.4 %) | 4,813 (+3.4 %) |
| Lift | 12,365 | 14,486 (+17.2 %) | 14,867 (+20.2 %) | 14,800 (+19.7 %) | 14,881 (+20.3 %) |
| image (words) | 15,745 | 15,597 | 16,138 | 16,710 (+7 % on simple) | 18,291 (+17 %) |
| general sites | -- | -- | 200 | 273 | 391 |

- **Kfl** gains most: +10.5 % over simple at 48 bytes. That is more than
  stage 1's estimate for small callees, because the general inliner also
  takes larger ones.
- **UdpIp** gains 1.5 % over simple. Its hot callees are refused:
  - for size (`chkSum`, `build`, `getPacket`);
  - for an exception handler (`setStatus` is synchronized);
  - for the null check (`UdpIpNet.loop`, `UdpIpUdpHandler.loop`, virtual,
    calling statics before touching `this`).

  A null check that is correct on JOP would take the last group; jcopter's
  is not.
- **Lift** at 48 bytes is 0.5 % below 32 and 64, repeated, not
  investigated. A layout or method-cache effect is likeliest.

## Code that reads the running method's state must not move (2026-12-24)

**The fault.** `Native.rdIntMem(Const.RAM_CP)` returns the constant pool of
the class whose code is executing. Hardware-object factories find their own
statics through it: `SysDevice.getInstance`, `IOFactory`. The stack RAM, SP
and VP (`rdIntMem`, `wrIntMem`, `getSP`/`setSP`, `getVP`/`setVP`,
`int2extMem`, `ext2intMem`) likewise belong to the running frame. Neither
inliner knew it.
- **Found by the general inliner:** `SysDevice.getInstance` was inlined into
  `HelloWorld.main`, and SysDevice built its handle in HelloWorld's statics.
  The result was an uncaught exception at boot: README step 4,
  `JopCoreBramSim`, and JopSim alike.
- **SimpleInliner too:** InlineTest's new `Probe.cp()` returns
  `Native.rdIntMem(Const.RAM_CP)` from another class, and must differ from
  the caller's own. It failed in the default build and passed with the
  inliner off.

**The fix.** `InlineHelper` refuses any callee that calls one of those
natives (`readsMethodState`), for both inliners.

**Exposure.** Of 34 A/B inputs, 33 are identical to 200193fa's linker; DoAll
differs only in InlineTest, the new case. No image main builds had such code
moved: the default build met it only in the test. The general inliner hit it
in HelloWorld.

**Checks, on main plus the fix alone, in a clone:**
- every `ci.yml` job run locally;
- DoAll 69 of 69 twice on the EP4CGX150, timing met.

## Two null-receiver faults, in jcopter's null checks (2026-12-24)

Both were on main, in the default build, from 2026-12-24 (e1e112d1 turned
the inliner on). Both are from upstream jcopter, and both are fixed with a
test. They change behaviour only when an instance method is called on a null
reference: a program that should get a NullPointerException ran on instead.

**1. SimpleInliner took any instance call for the null check.** If an
inlined method dereferences `this`, a null receiver throws there, as the call
would have. jcopter set that flag for any non-static call in the body,
whatever its receiver, and for a `this` access anywhere in the body, after a
call or a store too.
- **InlineTest `relayNullThrows`:** `int viaArg(Holder h) { return h.five(); }`
  never touches `this`. Inlined, a null `Relay` ran `h.five()` and threw
  nothing.
- **InlineTest `setterNullThrowsFirst`:** `void setVia(Box b) { x =
  bumpCalls(b.x); }`. javac loads `this` first, then calls `bumpCalls`, then
  stores. Inlined, `bumpCalls` ran for a null `Setter` before the store
  threw.
- **Red on main's linker** (InlineTest failed, DoAll 68 of 69); green with
  the inliner off.
- **The fix:** a `this` dereference counts only before anything with a side
  effect or another exception (a call, a store, a static store, integer
  division, a cast), and a call counts only if its receiver is `this`.

**2. The helper's own check read the wrong stack slot.**
`InlineHelper.needsNullpointerCheck(..., true)` scans the start of the
callee, and the general inliner will use it.
- **The bug:** it took the receiver of a field access or call as
  `top(consumed)`, but `top()` counts from 0. So it read the slot under the
  receiver, and refused every `this.x` getter.
- **Unsound too:** with `this` under an argument (`this.x = f(b.x)`), it took
  b's dereference for `this`'s.
- **The fix:** `top(consumed - 1)`, the deepest slot consumed.

**Checks, on main plus the fix alone, in a clone:**
- **A/B:** 33 of 34 inputs identical and repeatable. DoAll differs in three
  classes: InlineTest's new cases, and one site each in `jvm.obj.Basic`
  and `jvm.obj.Static`, now left as a call. `Basic.invokeOther(A val) {
  val.setOtherVals(); }` is the `viaArg` shape exactly. It was harmless
  there, because `this` is the test object.
- **CI:** every `ci.yml` job run locally.
- **Board:** DoAll 69 of 69 twice on the EP4CGX150, timing met.

## Two more inliner faults, found before step 4 (2026-12-24)

Both are in the default build since e1e112d1, which was not pushed; both
are fixed, and each now has a test.

**1. An exception range ending at an inlined call stopped at its first
instruction.**
- **The fault.** A range is inclusive of its end handle. `MethodCode.replace`
  reuses the call's handle for the first inlined instruction and inserts
  the rest after it. So a range that ended at the call kept covering only
  that first instruction. A void call as a try block's last statement is
  exactly that case: javac puts the jump past the handler outside the
  range.
- **Found by thinking about it, then tested first.** jcopter's general
  inliner has the same hazard: it retargets everything to the first new
  instruction. A new InlineTest case, `npeCaughtAtRangeEnd`, calls
  `touch(null)`, `static void touch(Box b) { b.x = 1; }`. SimpleInliner
  replaces the call with `iconst_1; putfield`, and the exception table read
  `from 2 to 4`, leaving out the putfield at 4. Red: DoAll 59 of 69, an
  uncaught NullPointerException.
- **The fix.** `MethodCode.getRangesEndingAt` is taken before the call is
  replaced, and `endRangesAt` ends those ranges at the last instruction
  that replaced it, removing a range left empty. Now `from 2 to 7`; DoAll 69
  of 69 in JopSim, and twice on the EP4CGX150 (1,882 sites inlined).
- **Exposure.** Against e1e112d1's linker, of 31 inputs only DoAll
  changed, in that one range. No image CI builds had an inlined call ending
  a try range with more than one instruction in its place.

**2. A removed line entry stayed on its instruction (BCEL 6).**
- **The fault.** The README walk-through failed at step 3: PreLinker threw
  "Line number entry not in the method's list" linking JbeBench's DoApp.
  The tie-break added in e1e112d1 assumed every line entry on a handle was
  in the method's list. It was not:
  - BCEL 6.14's `MethodGen.removeLineNumber` and `removeLineNumbers` only
    drop entries from the list. The removed entry stays a targeter of its
    instruction (disassembled: a `List.remove`, nothing else).
  - `MethodCode.retarget` removed a duplicate entry, then moved it on with
    the code anyway.
  - Such an orphan is never written, but `getLineNumberEntry` could return
    it, by HashSet order. That is the likelier cause of the hashing
    dependence e1e112d1 addressed.
- **The fix.** A removed entry is detached from its instruction too
  (`detachLineNumber`); `retarget` leaves a removed entry removed; and
  `getLineNumberEntry` counts only entries in the method's list, the last
  added of several.
- **Why the A/B check missed it.** Its table lacked three apps the
  walk-through links, DoApp among them. Added: GcStressTest,
  NCoreHelloWorld and JbeBench's default (DoApp). Against e1e112d1 the
  check now fails at DoApp ("the e1e112d1 linker failed").
- **Result.** All 34 inputs repeat under `-XX:hashCode=2`. Against
  e1e112d1 every difference is in line tables (138 class files, 32
  listings), apart from DoAll's exception range above; no other `.jop`
  differs.

## Step 4 plan: a general inliner (2026-12-24)

**Owner's choice (2026-12-24):** step 4 next. SimpleInliner took all of Lift's
estimated potential, about half of Kfl's and an eighth of UdpIp's (stage 3).
The hot callees it leaves branch or call more than once.

**What to port.** jcopter's `InlineOptimizer` (`/srv/git/jop.original`) does
the general transformation, and that part is self-contained:
- it stores the arguments in fresh locals past the caller's;
- it copies the callee with its locals renumbered;
- it turns each return into a jump to the end, clearing any stack left over
  (`StacksizeAnalysis`, 104 lines);
- it retargets the copied branches.

Its selection is a greedy optimizer driven by jcopter's WCET, method-cache and
execution-frequency analyses (`greedy/`, `analysis/`, about 2,000 lines), and
there is no WCET analysis here. So the selection is new and static:
- a callee no larger than a size limit;
- not recursive, no exception handlers (jcopter cannot copy them), and every
  `InlineHelper` refusal already in force;
- the caller staying within the linker's limits from `jop-linker.properties`:
  `method.max.size`, and `method.max.locals` (31). `JOPModel.getMaxLocals()`
  returns a placeholder 32, marked TODO.

It runs after SimpleInliner, as `INLINE=general`, and is off until it passes
the same three stages: the A/B check with it off; every CI image job with it
on, plus new JVM tests; then the board.

**A JOP-specific trap in jcopter's version: its null check.** For a virtual
callee it emits `dup; ifnonnull; athrow`, relying on `athrow` of null raising
a NullPointerException. On JOP it does not. `f_athrow` matches each handler by
`f_instanceof`, which is 0 for null, so only a catch-all (`finally`) handler
catches it; a `catch (NullPointerException e)` does not. The first version
refuses every site that needs a null check, as SimpleInliner does.
- **Also a JVM non-conformance of its own:** `throw null` must raise
  NullPointerException. Not yet filed.

**What to test beyond stage 2's InlineTest:**
- callees with branches, several returns, a loop, `long`/`double` locals, and
  calls of their own;
- an exception thrown from inlined code, caught by the caller's handler and
  passing out of it;
- deep and overflowing stacks (DeepAll, SpOv*).

A caller that grows holds more of the method cache, so the board decides.

## The inliner on by default (2026-12-24)

**Owner's decision (2026-12-24):** on by default, then step 4, the general
inliner.

**The switch.** `java/config.mk` now has `INLINE ?= simple`, slack 16;
`INLINE=` turns the inliner off.
- **Exclusions.** An app's Makefile names the classes that measure calls in
  `NO_INLINE`, before it includes config.mk: Small sets `test.CallCost`,
  JbeBench `jbe.micro`. config.mk passes them as `-Djop.inline.exclude`, with
  any `INLINE_EXCLUDE` from the command line added. Excluded classes are
  neither inlined into nor inlined from. Without the exclusion all 15
  `jbe.micro` classes would change, not only the Invoke* ones.
- **CI.** The step that ran DoAll with the inliner on now runs it off
  (`INLINE=`). That is now the build nothing else links.

**Guard: `check-inline-exclusions.sh`** (CI, the baseline DoAll entry). For
each app it links three ways: with the defaults, with `INLINE=`, and with
`NO_INLINE=`. It requires three things:
- the default link inlines elsewhere (184 sites for CallCost, 194 for
  DoMicro);
- the measuring classes are byte-identical to the uninlined link;
- they differ without the exclusion, so the comparison is not vacuous.

Proved red three ways: against 35d027c0 (the inliner still off by default),
with Small's `NO_INLINE` emptied, and with config.mk no longer passing the
exclusion.

**A nondeterminism, found by the A/B check.** `check-linker-ab.sh` had never
linked with the inliner on: stage 2 ran it with the inliner off. With it on,
28 of its 31 inputs were NONDETERMINISTIC under `-XX:hashCode=2`. Only
line-number entries differed, in a few `java.lang` classes and the `.jop.txt`
listings. No `.jop` differed.
- **Cause.** Removing a call to an empty super constructor (`aload_0;
  invokespecial Object.<init>`) moves its line entry onto the next
  instruction, which has its own. `MethodCode.getLineNumberEntry` took the
  first `LineNumberGen` among the handle's targeters, and BCEL keeps those in
  a `HashSet`. So when that constructor was itself inlined (`new
  HelloWorld()` into `main`), its first instruction got line 15 or 16
  depending on identity hashes.
- **Fix.** Of several entries on one handle, take the one added last to the
  method's ordered list. Entries are read in pc order, and a moved one comes
  from earlier code. Marked `port:`.
- **Result.** All 31 inputs repeat under `-XX:hashCode=2`. Against
  35d027c0's linker, 105 files differ in 30 inputs, every one only in line
  numbers: the line tables of 75 class files and the `LineNumber(` lines of
  30 listings. No `.jop` differs, so every image already run (the CI jobs, the
  board) is the one the fixed linker writes.

**Guard: a CI step.** `check-clinit-order.sh` links DoAll under three hash
modes, but with JOPizer only; the inliner runs in PreLinker, so it was out of
reach. `check-linker-ab.sh` gains `ONLY=` and `HASH_ONLY=1`. CI runs it with
`HASH_ONLY=1` on DoAll (21 s): PreLinker and JOPizer twice, and every file
they write compared. Proved red on 35d027c0's `MethodCode`.

**Verified with the new default** (no `INLINE` in the environment), every
`ci.yml` job run locally:
- `check-build-guards`;
- `simulation-tests` (12 + 1,109);
- the card-table jobs, the six JopSim/RTL differentials among them;
- the four `jvm-suite-sims` entries, with the three new or changed steps;
- the README walk-through.

The board runs of stage 3 used the same images.

## The inliner, stage 3: measured on the board (2026-12-24)

**On the EP4CGX150.** `ep4cgx150DbFull` (SDR, 80 MHz, one core), rebuilt at
130b2bcf in a clone. Timing met: worst slack +0.063 ns (hold, `e_rxc`, fast
-40C); the CPU clock's worst setup slack +0.607 ns; no unconstrained clocks.
`jbe.DoApp` through `run_bench`, run in the order off, on, off, on, at slack
16:

| | off | slack 16 | gain | cycles per iteration |
|---|---|---|---|---|
| Kfl (1/s) | 11,018, 11,018 | 11,628, 11,628 | **+5.5 %** | -5.2 % |
| UdpIp (1/s) | 4,654, 4,654 | 4,740, 4,740 | **+1.8 %** | -1.8 % |
| Lift (1/s) | 12,365, 12,355 | 14,486, 14,486 | **+17.2 %** | -14.7 % |
| image (words) | 15,745 | 15,597 (272 sites inlined) | -148 | |

**DoAll on the board.** 69 of 69 through `hw_verify.py`, timing met: twice
with the inliner on (1,880 sites) and once with it off. These were
InlineTest's first hardware runs. `cmp` confirmed the image that ran was the
one built with or without the inliner.

**JopSim counts a call at about a quarter of its board cost.**
- **Per call removed, the board saves 156-167 cycles:** Kfl 167, UdpIp 156,
  Lift 158, with the call counts from JopSim's `-Dcallstat`. That matches
  the costs measured on SDR (static 118.7, virtual 153.5); most removed calls
  are virtual getters.
- **JopSim's count saves 42 in each benchmark.** Its cycle figure is bytecode
  counts times `JopInstr`'s fixed costs, inherited from the original JOP.
  There `invokevirtual` and `invokestatic` cost 30, while the microcode now
  takes ~94 cycles for a static call and return on BRAM.
- **So stage 1's JopSim percentages understate the gain about three times.**
  The board's numbers above replace them. JopSim's cycles are still fine for
  same-JopSim comparisons ("did anything change"), not for how much a call
  costs.

**Slack.** A JopSim sweep at slack 0, 8, 16, 24, 32 and 48:
- `colorlightDbI9PlusSdram` and `ep4cgx150DbFull` give identical cycles.
- 16, 24, 32 and 48 give the same sites, cycles and images; Kfl and Lift
  are already there at 8.
- Off and slack 0-16 match stage 1, so stage 2's refusals cost nothing here.

Slack 16 (`INLINE_SLACK`'s default) is where SimpleInliner runs out of
candidates.

**What it leaves.** Calls per LoopX run (JopSim): Kfl 229,767 to 206,949;
UdpIp 390,698 to 370,640; Lift 120,647 to 60,600. Each hot small callee left
branches or makes more than one call, and each is called 10,000-20,000 times
per run:
- `Msg.loop` (4 words), `Triac.loop` (7) and `JopSys.wr` (9);
- `BenchLift.loop` (6);
- `UdpIpLoopback.loop` (5) and `UdpIpNet.loop` (6).

Against the plan's estimate (monomorphic callees of 8 words or less: ~10 % of
Kfl's cycles, ~15 % of UdpIp's and Lift's), Lift gets all of it, Kfl about
half and UdpIp about an eighth. The rest is the general inliner of step 4.

**Measurement apps.** With the inliner on, they would measure an inlined
body instead of a call:
- `test.CallCost` (Small; empty callees `s0`, `s2`, `v0`, `p0`, `i0`);
- JBE's `jbe.micro` Invoke* benchmarks.

So a default of on needs both excluded (`jop.inline.exclude`). Nothing in CI
runs them.

## The inliner, stage 2: correctness with it on (done 2026-12-24)

**The switch.** `INLINE=simple` (`java/config.mk`, default off) adds
`-Djop.inline=simple -Djop.inline.slack=$(INLINE_SLACK)` (default 16) to
`LINKER_FLAG`, so every app build, and CI's, can inline.

**A new JVM test, `jvm.InlineTest`**, DoAll's 69th. Every check passes with
the inliner off. Built with it on, each callee is one it inlines or one it
must refuse:
- Inlined (confirmed in PreLinker's output for `test()`): static getters and
  setters, a constant argument, arguments in order and reversed, a long, a
  wrapper whose own call is inlined in turn, two constructors, and a getter
  of a private field read from another class.
- Kept: a virtual call with two implementations, and a method that never
  touches `this`, whose null receiver must still throw.

Proved red: with the inliner's null check planted out, "InlineTest failed!"
(DoAll 66 of 69).

**What DoAll found, with the inliner on (JopSim).** There were three faults,
all specific to JOP; jcopter was written for a standard JVM. Each fix is
marked `port:`:

1. **Unknown line numbers.** The inliner gives a callee's first inlined
   instruction that callee's line, and -1 when it has none. BCEL 5.2 wrote it
   as 65535. BCEL 6 refuses it, so PreLinker stopped: "lineNumber [Value out
   of range (0 - 65,535) for type u2: -1]". `MethodCode.setLineNumber` now
   records nothing for an unknown line.
2. **A super call moved to another class.** DoAll stopped at `Invokesuper`
   (33 of 69, uncaught). `D.exec1` and `C.exec1` (`return 100 +
   super.exec1()`) were inlined into `InvokeSuper.test()`, whose class extends
   `TestCase`.
   - JOPizer makes an `invokespecial` JOP's `invokesuper` only when the named
     class is a superclass of the code's class. There it stayed a plain
     `invokespecial` of `B.exec1`.
   - JOP resolves that only for a method the named class declares, and B
     merely inherits `exec1`. A JVM would resolve it, which is why jcopter
     allowed the move.
   - Now a callee's super call (an `invokespecial` of a non-private,
     non-constructor method) never moves to another class.
3. **A private instance method made public.** CollectionTest crashed JopSim,
   "readMem: wrong address: 135858146", and BigMathTest threw. `HashMap.entrySet()`
   (`invokespecial entrySet0; areturn`) was inlined into other classes, so
   jcopter made the private `entrySet0()` public. JOPizer links a call to a
   static, private or constructor method as a direct pointer to its method
   struct, and any other as a vtable index (`JopClassInfo`). JOP runs
   `invokespecial` through the direct pointer, so every `invokespecial
   entrySet0` jumped through a vtable index. Now a private instance method is
   never widened. Static methods, constructors and fields still may be: they
   link the same way whatever their access.

Found the way round: crash, `-Dtrace=1 -link` to name the method, then
PreLinker's own `-d` log of what it inlined. (`javap -cp ... java.util.X`
shows the JDK's class, not JOP's: disassemble JOP's by file path.)

**Checks, all passing:**
- DoAll 69 of 69 in JopSim with the inliner on, 1,880 sites inlined.
- The A/B check with it off: 31 inputs and 2,389 files identical to 54ae0db4.
- Every `ci.yml` job that runs an image, built with `INLINE=simple`. Every
  build inlined, 185 to 1,880 sites per image.
  - The six JopSim/RTL differentials.
  - DoAll 69 of 69 on the RTL: baseline, microcode fallbacks, all compute
    units.
  - DeepAll 4 of 4, SpOvAll, SpOvWrap, SpOvTwice, SmpGcTest on two cores, and
    DeepAll at 2048 words.
  - The card-table, GC and component sims, and the README walk-through.
- `simulation-tests`, run from `ci.yml`: 12 + 1,109 tests. `make check-build`.

**The guard: a CI step.** `jvm-suite-sims`' baseline entry now also runs
`INLINE=simple make -C java jopsim-doall`. The inliner is off by default, so
nothing else in CI links with it, and it would break unseen.

Next, stage 3: measure Kfl, UdpIp and Lift in JopSim and on a board, then
decide the default.

## The inliner, stage 1: jcopter's SimpleInliner ported, off by default (2026-12-23)

**Owner's choice (2026-12-23):** the link-time inliner first, then platform
step 2. The plan is in [item 179's summary](../current-status.md#item-179).

**What was ported.** The original JOP's jcopter (Stefan Hepp, 2011,
GPL-3.0), from `/srv/git/jop.original/java/tools/src/com/jopdesign/jcopter`:
`inline/SimpleInliner`, `InlineHelper`, `InlineConfig`,
`optimizer/AbstractOptimizer` and `analysis/ValueMapAnalysis`, about 2,200
lines, into `java/tools/src/com/jopdesign/jcopter/`.
- **The model matches.** The common model it uses is the same as here:
  `ValueInfo`, `TypeHelper`, `StackHelper`, `CallString`, `InvokeSite`,
  `CallGraph` and `MethodInfo` are identical; `MethodCode`, `AppInfo` and
  `JOPModel` differ only by item 213's BCEL 6 edits.
- **Every change is marked `port:`.** The JCopter driver is gone. Its
  settings become plain values from system properties (`InlineConfig`).
  There is no WCA or DFA here, and the application is closed, so
  devirtualisation by class hierarchy is sound. BCEL 6 names replace BCEL 5's
  (`-Werror` found them).
- **Where it runs.** PreLinker's last pass, after `InsertSynchronized` (a
  synchronized method then has a handler, which the inliner refuses) and
  after `InjectSwap` (its placeholder must keep its SWAP).
- **What it inlines.** Getters, wrappers and stubs: at most five
  instructions, one call and a return; no branches, no local stores, no
  handlers; only when no explicit null check is needed. It refuses:
  - `@atomic` methods (RTTM: their body would leave the transaction);
  - `com.jopdesign.sys` (JVM, JVMHelp, GC, the scheduler, Startup, Native),
    both as callee and as caller;
  - hardware objects;
  - JVM calls, meaning bytecodes implemented in Java.
- **The settings:**
  - `-Djop.inline=simple` turns it on;
  - `-Djop.inline.exclude=` adds exclusions;
  - `-Djop.inline.slack=<bytes>` lets a caller grow per site. The default is
    0, jcopter's own rule. jcopter's TODO read "allow for some slack". Any
    growth must keep the caller within JOP's largest method.

**An upstream bug, found by the slack.** `SimpleInliner` called `cs.push(...)`
and dropped the result; `CallString.push` returns a new callstring. After a
callee that itself calls was inlined, the loop devirtualised through the old
call site. Once that handle held another instruction, PreLinker stopped with
"InvokeSite handle does not refer to an invoke instruction" (LoopKfl at
slack 8: `Timer.init`'s `putstatic` had taken the call's handle). It also
meant the recursion check never saw what had been inlined. Now
`cs = cs.push(...)`.

**Check, inliner off.** `check-linker-ab.sh HEAD`: 31 inputs and 2385 files
identical, each repeatable under `-XX:hashCode=2`.

**Inliner on, the loop benchmarks.** `colorlightDbI9PlusSdram`, JopSim,
cycles for the whole run; each runs to `JVM exit!`:

| | off | slack 0 | slack 8 | slack 16 |
|---|---|---|---|---|
| LoopKfl | 41,132,688 | -330 | **-2.3 %** | -2.3 % |
| LoopUdpIp | 87,870,454 | -648 | -935 | **-1.0 %** |
| LoopLift | 50,188,506 | -246 | **-5.1 %** | -5.1 % |
| sites inlined (Kfl, UdpIp, Lift) | -- | 182, 186, 161 | 226, 224, 204 | 227, 226, 204 |
| image words (Kfl, UdpIp, Lift) | 13916, 13886, 13274 | -101, -124, -79 | -96, -115, -71 | -95, -111, -71 |

*(Stage 3: these are JopSim's estimated cycles, which count a call at about a
quarter of its board cost. On the board the same images gain about three
times as much: Kfl -5.2 %, UdpIp -1.8 %, Lift -14.7 % cycles.)*

- **At slack 0 it inlines nothing hot.** Nearly every hot small callee makes
  the caller a few bytes larger: `jbe.kfl.Native.rd` +1, `masterPoll` +2,
  `Timer.usedTime` +5 and `Msg.readCmd` +7, each saving a ~119-cycle call.
- **What stays out is mostly branches.** `Msg.loop`, `Triac.loop` and
  `JopSys.wr` all branch, and so do most of the "unhandled instruction"
  refusals. They make up most of the gap to the measured ~10 % (Kfl) and
  ~15 % (UdpIp, Lift). UdpIp's small virtual callees are still to be
  examined.
- **Not yet a correctness result:** JopSim reaching the end proves only that
  nothing crashed. Stage 2 runs the JVM suite and the differentials with it
  on.

## Where a call's cycles go, and which calls could be inlined (2026-12-20)

**The microcode, counted** (`build/microcode/simulation/jvm.asm`, the static
path `invokestatic` -> `invoke_main` -> `invoke` -> `invoke_vpsave`, then
`return`): 73 + 21 = 94 microinstructions, which is the 95 cycles measured on
BRAM, where reads do not stall. The 73 of the invoke:

| block | microinstructions | |
|---|---|---|
| fetch the method pointer (cp + index, read) | 8 | 1 read, 2 waits |
| save vp | 3 | |
| read method-struct word 1, save mp | 10 | 1 read, 2 waits |
| save the return pc | 4 | |
| read method-struct word 0, save cp, start the method-cache load | 8 | 1 read, 2 waits |
| **decode args, locals, cp from word 1** (`ldi 31; and`, `ldi 5; ushr` x2) | **13** | bit fields |
| **new sp and vp, set sp** | **17** | |
| push the frame (old sp, jpc, vp, cp, mp), set jpc | 7 | |
| final waits, `nxt` | 3 | |

`return` is 21: one read, four waits, the restore. So of ~94, about 57 are
bookkeeping a sequencer could do in a few cycles (the decode and sp/vp
arithmetic alone are 30), and about 28 are the four reads and their waits.
The frame push stays ~5 cycles while the stack RAM has one write port.

**Which calls an inliner could remove** (JopSim `-Dcallstat=true`, which counts
calls by site and target; the 10,000-iteration loops, per iteration, each call
priced at its measured cost):

| | calls/iter | call cycles/iter | monomorphic callees <= 8 words (32 B) | <= 16 words |
|---|---|---|---|---|
| Kfl | 20.1, all static | ~2,380 | 5.0 calls, ~600 cyc (~10 % of 6,128) | 7.7 calls, ~920 (~15 %) |
| UdpIp | 39 (25 static, 13 virtual, 1 sys) | ~5,080 | 15 calls, ~2,160 (~15 %); 11 virtual, need devirtualising | -- |
| Lift | 12 (7 static, 4 virtual, 1 special) | ~1,600 | 7 calls, ~830 (~15 %) | -- |

Only 2 of UdpIp's calls per iteration come from a site that reaches more than
one target. The hottest small callees: `Native.rd` (2 words),
`SimLiftIo.rd/wr` (2-3), `UdpIpLoopback.getIpAddress` (1),
`UdpIpPacket.setStatus` (6). Kfl's largest share is `JopSys.rd` (41 words,
~4.8 calls/iter), too big to inline.

To reproduce: build `LoopKfl`/`LoopUdpIp`/`LoopLift` (see the performance
outlook) and run JopSim with `-Dcallstat=true -link <image>.link.txt`; each
`CALL <kind> <count> <caller>@<pc> -> <callee> len=<words> args= locals=` line
is one site and target.

---

## Raised 2026-11-11, and the measurement (2026-12-20)


**Raised 2026-11-11**, from the cycle accounting in the
[performance outlook](analysis/performance-outlook.md), section 2. This is the
largest performance lever found so far, and it can be fixed without giving up
predictability.

**What a call costs (from the microcode, `asm/src/jvm_call.inc`).**

- `invokestatic` runs about 73 microinstructions (`invokestatic`,
  `invoke_main`, `invoke`, `invoke_vpsave`). `return` runs about 21.
- Between them they make four simple memory reads and two method-cache lookups.
  The reads are the constant-pool entry, two words of the method structure, and
  on return the caller's structure.
- At the ~8 stall cycles a read measured below, that is about 130 cycles.
  NetBench measured 129 for an empty static call on the i9+ (2026-11-10).
- Other invokes cost more: `invokevirtual` and `invokespecial` make four reads,
  `invokesuper` five and `invokeinterface` six.

**How much it costs (JopSim counts, 10,000 iterations of each loop).**

| Per iteration | Calls | Cycles in calls (estimated) | Measured cycles |
|---|---|---|---|
| Kfl | 22.9 | ~2,980 (~49 %) | 6,128 |
| UdpIp | 38.0 | ~4,940 (~35 %) | 14,296 |
| Lift | 12.0 | ~1,560 (~28 %) | 5,545 |

Measured cycles are from the Wukong SDR at 100 MHz, the 2026-08-20 perf-counter
capture. For Kfl, the same per-operation accounting sums to within 1 % of the
measured total: statics 18 %, branches 13 %, stack-only bytecodes 11 %.

**`idle/direct` is the calls' reads.** Every simple read lands in `READ_WAIT`,
which the counter files under `idle/direct`. Dividing the category by the reads
the microcode issues gives the same cost on all three workloads:

| Per iteration | Simple reads | Share from calls | `idle/direct` cycles | Cycles per read |
|---|---|---|---|---|
| Kfl | 93.2 | 98 % | 758 | 8.1 |
| UdpIp | 240.1 | 69 % | 2,060 | 8.6 |
| Lift | 68.1 | 78 % | 578 | 8.5 |

This corrects [item 55](../current-status.md#item-55), which took the category for write waits.

**What would fix it, keeping predictability.**

- **Method structures and the constant pool in on-chip memory.** They are
  read-only and fixed at link time, so they are as analysable as the method
  cache. This removes the four reads, which are all of `idle/direct` that calls
  account for, and speeds `ldc` too.
- **A hardware call/return sequencer.** The microcode saves and restores sp, pc,
  vp, cp and mp one register per microinstruction; hardware can do it in
  parallel.
- **Inlining small static, private and final methods in JOPizer.** The Kfl
  image's median method is 9 bytes of bytecode, so the call costs more than the
  callee. The method cache's block count has to absorb the larger code.

If a call and return came down from ~130 cycles to ~30, Kfl would run about
1.6x faster, UdpIp 1.36x and Lift 1.28x (estimated).

**Measured 2026-12-20** (`java/apps/Small` CallCost: each call kind against a
loop without it, split by IO_PERFCNT; warm method cache; cycles per call).
`CallCostSim sdr` (W9825G6JH6 model, 100 MHz) and the Wukong SDR board
(`wukongSdram perf`) agree to 0.1 cycle on every line:

| call + return | cycles | exec | simple reads | method cache |
|---|---|---|---|---|
| `invokestatic` | 118.7 | 86.0 (72 %) | 28.7 (24 %) | 3.9 |
| `invokestatic` (II)I | 122.6 | 90.0 | 28.6 | 4.0 |
| `invokevirtual` | 153.5 | 113.0 | 36.5 | 3.9 |
| `invokespecial` (private) | 153.5 | 114.0 | 35.5 | 3.9 |
| `invokeinterface` | 182.1 | 128.0 | 50.2 | 3.9 |

On BRAM (`CallCostSim bram`) `invokestatic` is 95.0. So the ~130 estimate holds
(119 on SDR), but **the larger part is the microcode, not memory**: on SDR the
on-chip method tables would remove ~24-28 % of a call, a hardware call/return
sequencer targets the ~72 % that is execution, and inlining removes all of it
where it applies. On slower memory (DDR2/DDR3) the reads' share grows; not yet
measured there.


