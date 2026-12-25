# Item 219 — ~~`throw null` raises no NullPointerException~~ — CLOSED 2026-12-25: athrow of null throws the microcode's own NullPointerException

Moved out of `docs/current-status.md` on 2026-12-25 when it closed ([item 155](../current-status.md#item-155)): its entry in the index is [item 219](../current-status.md#item-219).

> **CLOSED 2026-12-25.**
> - **The fix.** `JVM.f_athrow` replaces a null reference with
>   `JVMHelp.NPExc`, the microcode's own NullPointerException, before it
>   walks the handlers (JVMS 6.5, athrow). It is one statement, and no
>   method was added to JVM.java, whose methods are the bytecode dispatch
>   table. Before `JVMHelp.init`, `NPExc` is null too, as it is for the
>   microcode's own path.
> - **The test,** `ThrowNullTest` (DoAll's 73rd), written first. It throws a
>   null field and the `throw null` literal, and catches them as
>   NullPointerException and as Throwable, in the method and in its caller.
>   - **Red on the old runtime:** probes A-D failed.
>   - **Green:** DoAll 73 of 73.
> - **Checked:** as item 218 (same commit), on four boards and the 8-core
>   Wukong, and in every image-linking CI job.
>
> **Guard:** `ThrowNullTest`, in DoAll (CI's jvm-suite-sims).

## Raised 2026-12-25

**Raised 2026-12-25,** found with item 218. The JVM specification has
`athrow` of a null reference throw NullPointerException. On JOP, `f_athrow`
matches handlers with `f_instanceof`, which is 0 for null, so only a
catch-all handler catches it, and the "exception" is null. Item 179's
general inliner had relied on that path for its null check; it now calls
`JVMHelp.nullPoint()` instead.
- **A fix:** test the reference in `f_athrow` (microcode or `JVMHelp`) and
  throw `JVMHelp.NPExc` for null, with a JVM test first. It is a runtime or
  microcode change, so all six differentials run.
