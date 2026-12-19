# Item 119 — ~~the object handle layout has no single definition and no coverage~~ — CLOSED 2026-12-08: one definition, `HandleLayout`, and every side held to it

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 119](../current-status.md#item-119).


**Boundary review B1 (item 110), 2026-08-31.** `GC.java:90` defines the handle
field offsets. Roughly **25 sites outside it re-express the same layout** across
four languages, joined only by comments.

**Offset 1 (`OFF_MTAB_ALEN`) is written as a bare literal in:**
`BmbMemoryController.scala:1259` (`(addrReg + 1) << 2  // handle[1]`),
`asm/src/jvm.asm:1993`, `jvm_long.inc:333` and `:412` (array length), and
`jvm_call.inc:168` and `:312` — where the SAME word is read as the **method
table pointer** for every virtual and interface call. Word 1 has two meanings
and nothing but the code path discriminates them.

**Offset 0 (`OFF_PTR`) is worse: it is expressed as the ABSENCE of arithmetic**
in at least 14 places — `BmbMemoryController.scala:1055`, four `stmraf`s in
`jvm_long.inc`, two in `jvm.asm`, `System.arraycopy`, `Startup.xastore`. There
is no literal to grep for. Moving it would require an insertion at each, and
the failure lands in the GC's own handle table.

**A second, deliberately decoupled definition exists.**
`java/runtime/src/jvm/java/lang/System.java:17` redeclares
`OFF_MTAB_ALEN = 1`, and line 56 reads `rdMem(srcHandle + /*GC.*/OFF_MTAB_ALEN)`
— the `GC.` qualifier commented out on purpose. Change GC.java and `arraycopy`
keeps the old word as its length, then copies that many words. Silent overrun.

**`OFF_MEM = 5` aliases `OFF_GREY = 5`**, both live: `Memory.java:304` reads the
word `JVM.java:122` writes the grey-list link into. Under the SATB barrier
`getMemoryArea()` can return a grey-list successor cast to a `Memory`.

**COVERAGE: none.** No elaboration `require` mentions a handle offset. The
formal suite drives `handle := 0` and proves only state-machine liveness;
`ArrayCache`/`ObjectCache` treat the handle as an opaque tag.
`BmbMemoryControllerSdramTest` writes only `handle[0]`. And the tests that would
exercise the RTL's bounds check —
`java/apps/JvmTests/src/jvm/Array.java:89,105,113,117` — are **commented out**,
under a live `println("\tupper bound exception comes too late")` at :78. Only
the NEGATIVE index case runs, and that exits at `BmbMemoryController.scala:1044`
without ever reading handle[1].

So the RTL's one and only use of a handle offset has no test, no formal
property and no elaboration check. In the permissive direction DoAll still
reports 66/66, `SmpGcTest` still prints `SMPGC OK`, and every out-of-bounds
array access becomes a silent adjacent-memory read or write.

**`docs/architecture/constant-dependencies.md` names the wrong two sides** —
it says the layout must agree between GC.java and JOPizer. JOPizer has no stake:
it never lays out handles (grep over `java/tools/src` finds only BCEL
`InstructionHandle` noise). The real other sides are the microcode and the RTL,
which that document omits, and it also omits `OFF_ELEM = 6`.

**The fix that fits** is the one the project already uses for the neighbouring
class-struct constants: `ConstGenerator` emits `CLASS_HEADR`, `CLASS_SUPER` and
friends into `Const.java`. The handle offsets are the one constant family it
does not carry, and the mechanism is already there.

**Closed 2026-12-08 — one definition, and every side held to it.**

- **The definition.** `spinalhdl/src/main/scala/jop/memory/HandleLayout.scala`
  names every handle word (PTR 0, MTAB_ALEN 1, SPACE 2, TYPE 3, NEXT 4,
  GREY 5, ELEM 6, MEM 7, SIZE 8) and `require`s at elaboration that they are
  distinct, inside the handle, and that PTR is 0.
- **Word 0 is a requirement, not a parameter.** The RTL and about fourteen
  microcode reads take the data pointer as the handle itself. There is no
  offset to substitute, so the definition states the constraint instead of
  pretending it can move.
- **The RTL.** `BmbMemoryController`'s bounds check reads
  `addrReg + HandleLayout.MTAB_ALEN`, not `addrReg + 1`.
- **Java and JopSim.** `ConstGenerator` writes every field into Const.java as
  `HANDLE_*`. GC.java's `OFF_*` and `HANDLE_SIZE` are now `Const.HANDLE_*`.
  System.java's deliberately disconnected `OFF_MTAB_ALEN = 1` reads
  `Const.HANDLE_MTAB_ALEN`, so `arraycopy` follows a layout change instead of
  overrunning. `JVMHelp.makeHWObject` and JopSim's seven reads of word 1 use
  the name too.
- **The microcode.** All five reads of word 1 are now `ldi HANDLE_MTAB_ALEN`:
  arraylength, laload, lastore, invokevirtual and invokeinterface. The name
  comes from `asm/src/handle.inc`, which `jvm.asm` includes. The microcode is
  assembled before sbt runs, so that file cannot be generated at build time;
  `HandleLayoutTest` requires it to equal `HandleLayout.asmInclude` exactly.
- **`OFF_MEM` has a word of its own: 7.** It was 5, the grey link's word, so
  `Memory.getMemoryArea()` could return a grey-list successor as a `Memory`.
  It is written and read only under `Config.USE_SCOPES`.
- **The documentation.** `docs/architecture/constant-dependencies.md` §2 now
  names the real sides (the RTL, the microcode, the runtime and JopSim, not
  JOPizer) and lists all eight words.
- **The coverage gap** the item also named, the RTL bounds check with no test,
  closed earlier: `Array.java`'s upper-bound cases were re-enabled for items
  119, 128 and 129 and run in DoAll.

**Guard.** `HandleLayoutTest` (in `jop.memory`, so it runs with the unit tests
in CI) has 7 tests, each red before the change:

- handle.inc equals `asmInclude`;
- the microcode has 5 named reads of word 1 and no bare literal beside a
  handle comment;
- Const.java carries every field;
- GC.java takes every offset from Const;
- System.java declares no number;
- JopSim and JVMHelp have no `ref+1`;
- the RTL names the length word.

**Evidence.**

- **The microcode is byte-identical** in all six images.
- **The generated `ep4cgx150Serial` Verilog is identical** to HEAD once
  SpinalHDL's line-number names are normalised. The control was regenerated
  at HEAD from a stash.
- **The Java images grew 10 words**, from Const's new static fields. DoAll ran
  68/68 in the RTL sim at the same 44,477,246 cycles.
- **Other simulations:** SpOvTwice passes, DeepAll 4/4, and
  `JopIhluGcBramSim` 2 cores, verified=192.
- **`JopGenGcAppSim` `MultiArrayGcTest`** printed "MULTIARRAY GC OK" at
  168.6M cycles. It needs a cap above the sim's 100M default, which it hit
  silently on the first try.
- **The JopSim comparison against the RTL** on GenBarrierTest matched line for
  line, and all five JopSim targets passed.
- **Suites:** unit 780, formal 152 and `make check-build` all pass.

Items [138](../current-status.md#item-138) (the class-struct layout) and [192](../current-status.md#item-192) (the
other restated constants) are the same problem for other constant families,
and this mechanism fits them.
