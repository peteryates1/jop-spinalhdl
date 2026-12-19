# ~~Item 127~~ — the boundary review — **COMPLETE 2026-09-02: nine boundaries, nine with findings**

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 127](../current-status.md#item-127).


> **CORRECTED 2026-09-10 (audit of closed items).** The *"Named and not
> reviewed"* list survives verbatim under a heading that says COMPLETE. All four
> have since been reviewed and have items: class-struct layout →
> [item 138](../current-status.md#item-138); GC ↔ card-table → [131](../current-status.md#item-131)/[132](../current-status.md#item-132);
> JOPizer ↔ runtime → [136](../current-status.md#item-136)/[137](../current-status.md#item-137); stack cache ↔
> microcode → [133](../current-status.md#item-133). A reader working the backlog would re-run four
> reviews already done.

**Filed 2026-08-31** so the scoping survives the session. [Item 110](../current-status.md#item-110)
reviewed five boundaries and every one produced findings — items 119 to 126.
The approach works and is not exhausted.

**Reviewed:** the object handle layout; the I/O address space; boot mode ->
microcode variant; elaboration -> host tooling; bytecode implementation across
JopInstr / BytecodeConfig / jvm.asm / JVM.java.

**COMPLETE 2026-09-02.** All four ran. **Nine boundaries, nine with findings** —
the method has still not produced a clean one.

The last two returned the most serious defect of the whole series:
[item 136](../current-status.md#item-136), where a String literal has no valid `OFF_TYPE`, so
`instanceof String` is false, `String[]` stores throw, and
`heapString.equals(literal)` is silently wrong. It was reproduced with a
control, confirmed against the shipped image, and traced to a fix from
2026-08-06 that was validated with "ArrayCastTest 15/15 and DoAll 66/66" —
both true, both uninformative, because JOPizer interns literals and every
`String.equals` in the suite is literal-vs-literal and short-circuits on
`this == anObject`. Also [item 137](../current-status.md#item-137) and [item 138](../current-status.md#item-138).

B6 additionally found [item 135](../current-status.md#item-135) — the shell's `grep` silently
returns nothing for a common invocation — which is a hazard aimed squarely at
this method's central rule.

**PROGRESS 2026-09-01.** Two of the four ran and both produced verified
findings — **GC ↔ card-table hardware** returned [items 131](../current-status.md#item-131)
and [132](../current-status.md#item-132), and **stack cache ↔ microcode** returned
[item 133](../current-status.md#item-133), plus the shared root [item 130](../current-status.md#item-130). The other
two — **class-struct layout** and **JOPizer ↔ runtime** — were killed by an API
session limit partway through and returned nothing; they are still open and the
prompts are reusable as written.

Seven boundaries, seven with findings. The method has still not produced a clean
one.

**Named and not reviewed:**

- **The class-struct layout.** `java/tools/.../ClassStructConstants.java:37` vs
  `ConstGenerator.scala:102` — two definitions of `CLASS_HEADR`, and it is
  COUPLED to the handle layout, since `JVMHelp.java:671,677` and
  `JVM.java:816,857` compute `rdMem(ref + OFF_MTAB_ALEN) - CLASS_HEADR`. The B1
  review found it while looking at something else and did not follow it.
- **GC software <-> the card-table and zero-fill hardware.** `GC.java` reads
  `IO_CARD_SHIFT` at run time to decide `genActive`; that is the only in-band
  device probe in the tree, and the rest of the GC's hardware assumptions are
  not checked at all.
- **JOPizer's link-time layout <-> the runtime's expectations** — the static
  field area, the constant pool, `Startup`'s `<clinit>` interpreter.
- **The stack cache <-> the microcode's spill/fill sequences**, which item 14
  touches from the hardware side only.

**How to run it:** one agent per boundary, each given the crossing already found
so it does not re-derive, and each told the traps — an absence in one file is
not an absence; read whole definitions, because a grep bounded by the next
keyword runs past an inheriting preset; verify rather than assert. That prompt
shape produced findings on five boundaries out of five.

**What it cost and returned:** five agents, roughly 100k tokens each, one
session. Returned a second and third `frem` (`l2f`, `f2l`), a generated file
whose dependencies omitted every input that decides its content, a bounds check
with no test, a benchmark script that can drive the wrong board, and a defect in
a guard written the previous day.
