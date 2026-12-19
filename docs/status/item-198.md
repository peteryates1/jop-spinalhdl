# Item 198 — ~~Without the stack cache a StackOverflowError cannot be caught; at the 512-word default there may be room to catch it~~ — CLOSED 2026-12-08: a 96-word margin, and the error is caught

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 198](../current-status.md#item-198).


**Raised 2026-12-07**, while closing [item 189](../current-status.md#item-189): JopSim and the RTL
both end `StackLimitTest` with "Uncaught exception: StackOverflowError", and
that is the design, not a fault.

**What happens today.** On a design without the stack cache, an overflow
raises EXC_SPOV and `JVMHelp.except()` does
`if (Const.STACK_CACHE == 0 && ... == EXC_SPOV) Native.setSP(Const.STACK_OFF)`
before `handleException()`. Moving SP down to `STACK_OFF` makes room for the
report, but the handler's frames then overwrite the oldest frames (main's), so
`f_athrow`'s unwind -- which must only descend -- cannot reach any handler. The
error is reported uncaught and the program ends (item 185's analysis;
`SpOvWrap` and `StackLimitTest` end this way on the board and in JopSim). With
the stack cache, the hardware leaves `overflowHeadroom` above its limit, the
handler runs on top of the overflowed stack, and a StackOverflowError is
caught like any other exception (`SpOvAll`'s `StackOverflowTwice`).

**Why it may now be possible.** The comment in `except()` says "there are 192
words in all and no room to spare" -- true of the 256-word stack with a
16-word margin. Since item 197 the default is 512 words with a **64-word
margin** above `STACK_LIMIT` (447). The handler might fit in those 64 words
and run on top of the overflowed stack, as on the cached design.

**What has to be established first (no code yet):**
- **The handler's depth.** The path is `sys_exc` -> `except()` ->
  `handleException()` -> `f_athrow` (with its own locals and its calls:
  `f_instanceof`, `Native.lock`/`unlock`) and, while unwinding, possibly a
  synchronized method's `monitorexit`. Measure the deepest SP it reaches above
  the faulting SP -- `StackLimitTest`'s method in JopSim, then on the RTL. If
  it exceeds 64 words with margin to spare, this is not possible at 512.
- **The worst-case entry.** The invoke microcode moves SP up by `varcnt` (up
  to 31) in one `stsp` before the frame push (item 197); an overflow there
  starts the handler that much higher.
- **The level must re-arm** after recovery (item 185) -- `StackOverflowTwice`
  already tests that on the cached design and would run on the plain one too.
- **Presets still at 256** (`stack=256`, a 16-word margin) keep today's
  behaviour; the choice would key on the margin, not on `STACK_CACHE`.

**Test first:** `SpOvAll` (`StackOverflowTwice`) run on a non-cache design --
red today ("Uncaught exception") -- and green after, on the RTL
(`JopJvmTestsBramSim`) and in JopSim; `SpOvWrap`'s expectation changes with it.

**Measured 2026-12-07** (JopSim, `ep4cgx150Serial` image, `except()`'s SP drop
disabled in a scratch build so the handler runs on top of the overflowed
stack; Java SPs, which JopSim and the RTL now agree on to the word, item 189):

| case | overflow taken at | handler's peak | handler depth |
|---|---|---|---|
| `StackOverflowTwice` (small frames; caught, three times) | 449 | 496 | 47 words |
| `SpOvWrap` (a 31-local frame: the invoke raises SP before the check) | 473 | 520 and more | >= 47 |

The stack RAM ends at Java SP 513 (SP register 511). So the 64-word margin
holds the handler for small frames (449 + 47 = 496) but NOT after a large
frame: the overflow can be taken as high as ~485 (limit + 2 + 31 locals + 5
frame words), and 473 + 47 is already past the top -- the handler would run
into the microcode scratch at the bottom of the RAM. (JopSim also faulted in
that case, in `f_instanceof` on a garbage class pointer, though its stack does
not wrap; not run down.)

**So the choice is:** a margin of ~96 words at 512 (limit 415: worst entry
~453 + 47 = 500 fits; 32 usable words fewer), or a shallower handler, or
leave it uncaught by design and close this as measured.

**Decided 2026-12-07 by the user: margin 96, make it catchable.**

**FIXED 2026-12-08.**
- `JopCoreConfig.stackOverflowMargin`: 96 for 512 words and up (was 64), so
  `STACK_LIMIT` is 415 at the default. `StackDepthTest` requires every default
  margin to hold one invoke's jump + the handler's 47 words + the 2 TOS words
  (85); red at 64.
- `JVMHelp.except()` drops SP to STACK_OFF only where the margin does NOT hold
  that (stack=256, a stated stack=512/16); otherwise the handler runs on top of
  the overflowed stack, as on the stack-cache design.
- **A frame-walk bug found on the way.** `f_athrow` and `JVMHelp.trace` stopped
  at `fp > STACK_OFF + 5`, which assumed the Java stack starts at STACK_OFF.
  It starts at STACK_OFF + 2 (item 189), so the boot frame sat at 70, above
  the bound: an exception unwound to the bottom read the microcode's boot
  context as a method and its exception table -- in JopSim it "found" a
  handler there and jumped wild. `Startup.boot()` now records its frame base
  (`JVMHelp.stackBottomFp`, 70) and both walks stop above it.
- **The uncaught report** (printing and the frame trace) is deeper than the
  handler; from an overflowed stack it ran into the microcode scratch and hung
  after "saved sp=" -- on the RTL, `SpOvWrap` ran its full 60M cycles and its
  verdict still passed. Without a stack cache, `f_athrow` now keeps the
  exception and SP in statics, moves SP to the bottom, and reports from there
  (`JVMHelp.reportUncaught`); the trace still reads the frames where they
  are, and now shows the real overflow point. `SimVerdict.fatalStackOverflow`
  requires "JVM exit!" after the report (red on the hang, `SimVerdictTest`).
- Two traps hit and recorded in the code: `JVM`'s methods are the bytecode
  dispatch table and `JVMHelp`'s are invoked by position (`interrupt()` at
  jjhp+0, `except()` at +8), so new methods go at the END of `JVMHelp` and never
  into `JVM`.

**Tests, red first:** new `jvm.SpOvTwice` (StackOverflowTwice alone, three
overflows caught) on `JopJvmTestsBramSim`, the default no-cache design: red
("Uncaught exception: StackOverflowError"), green after (836,139 cycles); in
CI beside SpOvWrap. JopSim: SpOvTwice ok, SpOvWrap a clean report with the
real frames.

**JopSim, a limit found:** inside one bytecode SP can dip below the limit and
rise past it again; the RTL sees every cycle and can take a second, nested
overflow exception (an extra `except()` frame at pc 0), JopSim samples SP at
each fetch and does not. Harmless -- f_athrow unwinds past it -- but the
uncaught traces then differ, so `StackLimitTest` now catches the error and its
differential compares the SP lines, still to the word (38 lines identical).

**Regressions:** DoAll 68/68 (44,477,246 cycles), SpOvWrap (3,468,008 cycles,
was a 60M hang), JopExcIntSim, SpOvAll and DeepAll on the stack cache,
JopIhluGcBramSim pass; ExcIntTest, TimerIntTest, StackLimitTest differentials
match; jopsim-* pass; unit 12 + 773; formal 152.

**Hardware, 2026-12-08: the A-E115FB, `ae115fbDdr2`** (no stack cache; timing
MET, setup +0.655 ns): **SpOvTwice 3/3** -- three overflows caught each run;
SpOvWrap reports `Uncaught exception: StackOverflowError`, its trace from
`saved sp=000478` (the real overflow point), and ends at `JVM exit!` (hw_verify
scores the uncaught report as a crash, as before); **DoAll 3/3**.

**Guard:** `StackDepthTest`; `SpOvTwice` and `SpOvWrap` (now requiring the
report to finish) in CI.
