# Item 138 — ~~the class-struct layout is restated in four languages and one field has no name at all~~ — CLOSED 2026-12-08: one definition, `ClassLayout`, and every side held to it

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 138](../current-status.md#item-138).


> **Ranked 2026-10-13** (§1, after [item 119](../current-status.md#item-119), the same problem for
> object handles) after a check against the tree: it still holds. `Const.java`
> still names header words 0, 3 and 4 only, `JVMHelp.java:313` and `:322` still
> read word 1 as `Native.rdMem(p+1)`, and `ClassStructConstants.CLS_HEAD` is
> still not what JOPizer's emitter is tied to.

**Found 2026-09-02** by boundary review B6. Ground truth taken from a GENERATED
artefact first (`HelloWorld.jop:10471-10479`): header is 5 words —
`0 instSize, 1 staticValueVarAddr, 2 instGCinfo, 3 super, 4 iftab`.

The findings, worst first:

- **Word 1 has no named constant anywhere.** `JVMHelp.java:312-313` and
  `:321-322` read it as `Native.rdMem(p+1)` to find a class's static-field
  block. `Const.java` names words 0, 3 and 4 (`CLASS_SIZE`, `CLASS_SUPER`,
  `CLASS_IFTAB`) and `ClassStructConstants.java` names none of them — **word 1
  is absent from both.** A header reorder driven by the named constants leaves
  `rdMem(p+1)` reading `instGCinfo`, and `makeHWObject` then writes the UART I/O
  address into the class-info table. Symptom: a dead board with no output at
  all, because the corruption happens before the first character.
- **`ClassStructConstants.CLS_HEAD` is not the source of what JOPizer emits.**
  `JopClassInfo.java:350` reserves `CLS_HEAD` words; `:796-841` emits exactly
  five with five hardcoded `println`s and no reference to it. Set `CLS_HEAD = 6`
  and every later address drifts one word per class. `JopWriter.java:88-92`
  guards the special-pointer block's size in exactly this way — the guard
  pattern the project already uses is simply absent here.
- **`CLASS_HEADR` (Scala) and `CLS_HEAD` (Java tools) have no link.** An
  exhaustive `command grep` over `*.java *.scala *.asm *.inc *.v *.vhd` finds
  definitions and uses only: no test, no assertion, no Makefile rule mentions
  both.
- **`JopSim` restates `CLASS_SUPER` and `CLASS_HEADR` as literals** at
  `JopSim.java:327-329` while importing the file that defines them, and nothing
  executes those lines — the only entry points run `HelloWorld`, which has no
  non-`<init>` super call. JopSim is what people reach for when hardware and
  simulation disagree, so its wrong answer would be about *where the bug is*.
- **The special-pointer block's SIZE is guarded, its ORDER is not.** Five
  consumers hold raw indices (`jvm.asm:1110-1128`, `Startup.java:117,125`,
  `:92-93`, `JVMHelp.java:224-225`). Swapping slots 4 and 6 passes
  `JopWriter`'s guard and makes `GC.init` treat a class-info address as the
  static-reference root base.
- **`JOPizer.java:61-66` is six stale constants**, one already self-inconsistent
  (`CLASSINFO_REFARRY` = 7, the same as `CLASSINFO_NONREFARRY`, where the
  pattern of the neighbouring lines gives 9), and the single apparent use passes
  a value into a parameter `StringInfo.dump` never references.
- **`docs/architecture/constant-dependencies.md:302-305` points at the wrong
  file** — it attributes `MTAB2CLINFO`, `MTAB2GC_INFO`, `IMPORTANT_PTRS` and
  `CLINITS_OFFSET` to `ClassStructConstants.java`, which defines exactly two
  constants and none of those. Following the doc leads you to edit the half with
  no effect on the runtime.
- **`Const.RAM_CP = 1` restates the declaration ORDER of `?` variables in
  `jvm.asm`**, where a comment (*"keep order! these vars are accessed from Java
  progs"*) is the only defence. `Jopa.java:237,299` assigns addresses purely by
  source order. `Const.java` has no Make dependency on `asm/src/*`.

**Genuinely clean, and worth recording as such:** the interface bit-table
indexing agrees end to end across four independent restatements; the instance
GC-info bit order agrees and `instSize > 31` is a hard error; the RTL knows
nothing of the class struct at all (so `constant-dependencies.md:296`'s claim
that `METH_STR` is "also in Pipeline method dispatch" is wrong); and
`jvm_call.inc:238/246`'s super-dispatch literals ARE exercised by `DoAll` via
`InvokeSuper`/`SuperTest` — the one place in this boundary a divergence would be
caught.

**Closed 2026-12-08 — one definition, and every side held to it.** The same
mechanism as [item 119](../current-status.md#item-119).

- **The definition.** `spinalhdl/src/main/scala/jop/memory/ClassLayout.scala`
  names the image header (`IMAGE_LEN` 0, `IMAGE_SPECIAL` 1), the class header
  (`CLASS_SIZE` 0, `CLASS_STATICS` 1, `CLASS_GCINFO` 2, `CLASS_SUPER` 3,
  `CLASS_IFTAB` 4, `CLASS_HEADR` 5), `METH_STR`, `CP_CLASS` (-1), the special
  block (`SPECIAL_BOOT` 0 … `SPECIAL_SERIALIZABLE` 7, `SPECIAL_PTRS` 8) and the
  derived `MTAB2*` offsets. It `require`s at elaboration that the header and
  the block are each contiguous with every word named once, and that
  `IMAGE_LEN` and `SPECIAL_BOOT` are 0 — the loader takes the first word as the
  length and `invoke_main` is handed the block's address itself, so those two
  are requirements, not parameters.
- **Header word 1 has a name**, `CLASS_STATICS`. `JVMHelp.makeHWObject` and
  `makeHWArray` read `rdMem(cp + Const.CP_CLASS)` then
  `rdMem(p + Const.CLASS_STATICS)`.
- **JOPizer lays the structures out by name.** `JopClassInfo.dump()` fills a
  `CLASS_HEADR`-word array through `putHeader(…, Const.CLASS_*, …)` and throws
  on a collision or an unfilled word, so a reorder in `ClassLayout` reorders
  what is emitted. `JopWriter` does the same for the image header and the
  special block (`putSpecial`), which guards the block's ORDER as well as its
  size. `ClassStructConstants.CLS_HEAD`/`METH_STR` and `JOPizer.PTRS` are now
  `Const.*`. The six stale constants (`IMPORTANT_PTRS`, `CLINITS_OFFSET`,
  `CLASSINFO_*`, `GCINFO_*`) are gone, with `StringInfo.dump`'s unused
  parameter.
- **The runtime and JopSim.** `Startup`, `GC` and `JVMHelp` read the image
  header and the special slots by name; `GC.init` now takes the block's
  address (`addrSpecial`) rather than a pointer to slot 4. JopSim's boot,
  `invokesuper` and `invokeinterface` use the names.
- **The microcode** includes `asm/src/class.inc` (boot: `IMAGE_SPECIAL`,
  `SPECIAL_JVM`, `SPECIAL_JVM_TO_JVMHELP`; `invokesuper`:
  `CLASS_PTR_BELOW_CP`, `CLASS_SUPER`, `CLASS_HEADR`; `invokeinterface`:
  `IFTAB_BELOW_MTAB`). The microcode subtracts where Java adds a negative
  offset, so the include carries positive distances, each derived in
  `ClassLayout` rather than restated.
- **`RAM_CP`** stays in Const.java, but a test now parses `jvm.asm`'s `?`
  declarations in source order (as Jopa assigns them) and requires `cp`'s
  index to equal it, with nothing before `cp` under a conditional.
- **The documentation.** `constant-dependencies.md` §7 is rewritten around
  `ClassLayout` and no longer attributes `MTAB2*` and `IMPORTANT_PTRS` to
  `ClassStructConstants.java`; `METH_STR` is recorded as absent from the RTL.

**Found on the way: JOPizer DOES lay out handles.** `StringInfo.dump` packs
every string literal into the image as a 4-word `String` handle, then a 2-word
`char[]` handle, then the `value` field and the characters. That is a second
statement of the handle layout, and [item 119](../current-status.md#item-119) recorded that
"JOPizer has no stake" — wrong. `StringInfo` now refuses to link unless
`HANDLE_PTR`, `HANDLE_MTAB_ALEN`, `HANDLE_SPACE` and `HANDLE_TYPE` are 0-3, and
`constant-dependencies.md` §2 names it as a side.

**Guard.** `ClassLayoutTest` (in `jop.memory`, runs with the unit tests) has 7
tests; the first six were red before the change:

- class.inc equals `asmInclude`;
- the microcode includes it, uses each name, and has no bare `ldi N` beside a
  class-structure comment;
- Const.java carries every field, public;
- JOPizer: `CLS_HEAD`, `METH_STR` and `PTRS` come from Const, the dead
  constants are gone, every header word and special slot is placed through
  `putHeader`/`putSpecial` by name, and `StringInfo` checks the handle layout;
- the runtime has no numeric image-header, special-slot or `p+1` reads;
- JopSim has no numeric class-structure reads;
- `RAM_CP` equals `cp`'s declaration index. It passed before the change, as it
  should; swapping `mp` and `cp` in `jvm.asm` turns it red ("declares cp as
  variable 0").

**Evidence.**

- **The microcode is byte-identical**: `mem_rom.dat`, `mem_ram.dat` and the
  jump tables match in all three variants; `rom.mif` differs only in source
  comments.
- **The RTL does not use `ClassLayout`**, so the Verilog was not regenerated.
- **The Java images shift** by Const's new static fields. DoAll 68/68 in the
  RTL sim at 44,477,152 cycles (44,477,246 at item 119).
- **Other simulations:** SpOvTwice 1/1, DeepAll 4/4 (wukongDdr3),
  `JopIhluGcBramSim` 2 cores verified=192, `MultiArrayGcTest` "MULTIARRAY GC
  OK" at 168.6M cycles (600M cap).
- **JopSim against the RTL** on GenBarrierTest matched 26 lines; all five JopSim
  targets passed (HelloWorld, DoAll 68/68, gen GC, timer, SMP).
- **Suites:** `ClassLayoutTest` 7/7 and `HandleLayoutTest` 7/7, unit 787,
  formal 152, `make check-build`.
