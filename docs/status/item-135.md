# Item 135 — the shell's `grep` is a ugrep wrapper that SILENTLY returns nothing for a common invocation

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 135](../current-status.md#item-135).


**Found 2026-09-02** by boundary review B6, which caught it only because a
differently-shaped follow-up search contradicted its own earlier result.

`grep` in this environment is a shell function wrapping **ugrep** with `-G` and
`--ignore-files`. With `--include=<glob>` and a recursive root of `.` it returns
**zero hits for files plain grep finds**. Demonstrated here:

```
$ grep -rn --include=*.java "METHOD_MAX_SIZE" . | wc -l
0
$ command grep -rn --include=*.java "METHOD_MAX_SIZE" . | wc -l
5
```

It behaves when the root is a subdirectory (`java/` rather than `.`).

**Why this is a project-level problem and not a shell annoyance.** The whole
boundary-review method rests on one rule — *an absence in one file is not an
absence* — and its enforcement is an exhaustive search. A search tool that
answers "nothing, anywhere" when the truth is "five hits" turns that rule
inside out: it manufactures exactly the false negative the method exists to
prevent, and it does so silently, with an exit status that looks like a clean
result. B6 recorded two intermediate conclusions it had to withdraw.

**Already re-verified.** Every absence claim this session was re-run under
`command grep`, and all three survived: `clrBusy` read by nothing before
[item 131](../current-status.md#item-131)'s fix; the five `ArrayCache` references behind
[item 128](../current-status.md#item-128); `spOv` read only by `JopPipelineTestRom` and `StackTest`
([item 133](../current-status.md#item-133)). The wrapper did not cost a wrong conclusion here, but
that is luck rather than method.

**How to apply:** use `command grep` for any claim of the form "X appears
nowhere" or "nothing reads Y". A `--include` glob with a `.` root is the shape
to distrust. Where the claim is load-bearing, prefer evidence from a generated
artefact over any search at all — B6's ground truth came from
`HelloWorld.jop` and the `.link.txt` dump, and [item 130](../current-status.md#item-130)'s came from
elaborated Verilog; neither can be defeated by a search tool.
