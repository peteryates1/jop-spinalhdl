# The garbage collector

What the collector does today, from `java/runtime/src/jop/com/jopdesign/sys/GC.java`. The
other pages in this folder say how it came to be this way: designs, measurements, and
faults found. Pause times per board are in [the status file](../current-status.md).

## Handles

Every object is reached through a **handle** of 8 words, which never moves. Its first word
points to the object's data, so moving an object changes one word and no reference to it.
There are at most 65,536 handles, and running out of them starts a collection as running
out of memory does.

## The heap

| Region | What is in it |
|--------|---------------|
| Handles | A free list; the handles of young objects; the handles of all others |
| Tenure | Objects that lived through a collection, and those too big for the nursery |
| Nursery | New objects. An eighth of the heap, at most 1 M words (4 MB) |

## A minor collection

It runs when the nursery is full, when no handle is free, or after 6,400 new objects. The
last bounds the pause, which grows with the number of young objects and not with their size:
the aim is 20 ms (`MINOR_TARGET_US`).

1. The other cores are stopped, and the collector waits until they are.
2. It looks for references to young objects in every core's stack and top two registers, in
   the static fields, and in the tenure's **dirty cards**.
3. It follows them, copies each live young object into tenure and frees the others' handles.
4. It clears the cards and lets the other cores go on.

If tenure might not hold what survives, a full collection runs instead.

**The card table is hardware** (`hasCardTable`, `cardTableBudgetBytes` in
[JopMemoryConfig](../architecture/system-configuration.md)). It notes which parts of tenure
were written to, so a minor collection need not search all of it. Without one a minor
collection would miss references, so a design that has none runs the older collector: one
heap, collected a step at a time as memory runs low, and all at once if that is too late.
The board says which it runs when it starts: `GC: generational` or `GC: classic`.

## A full collection

It runs when tenure is full, and on `System.gc()`. All cores stop. It marks every live
object, copies the live ones together, frees the rest, and makes an empty nursery. Its pause
grows with what is alive, not with the size of the heap.

## What to know when changing it

- **Stacks are scanned conservatively**: any word that looks like a handle keeps its object.
  Something may be kept too long, never freed too soon.
- **Another core's stack** is read through a port into its stack RAM, or from main memory if
  it has a [stack cache](../architecture/stack-cache.md), which a stopped core has written
  back.
- **The lock is taken once**, at the outermost entry, and the other cores are stopped only
  while it is held: the global lock is not reentrant.
- `GcStressTest`, `GcPauseTest`, `GcMajorPauseTest`, `GcOomTest` and `SmpGcTest` exercise it
  on a board; [`DoAll` does not run several cores](../testing-discipline.md).

## The other pages

| Page | What it is |
|------|------------|
| [copy-phase-redesign.md](copy-phase-redesign.md) | **Proposal, not built:** a faster copy step, the largest part of a minor pause ([item 4](../current-status.md#item-4)) |
| [gc-optimization-options.md](gc-optimization-options.md), [gc-generational-implementation-plan.md](gc-generational-implementation-plan.md) | Why generational, and the plan |
| [stage1-card-table-design.md](stage1-card-table-design.md), [stage2-generational-design.md](stage2-generational-design.md), [stage3-followups.md](stage3-followups.md) | The three stages |
| [gc-mark-compact-design.md](gc-mark-compact-design.md), [incremental-gc-analysis.md](incremental-gc-analysis.md), [major-gc-evacuation.md](major-gc-evacuation.md) | The full collection |
| [ddr3-gc-hang.md](ddr3-gc-hang.md), [sdr-sdram-gc-hang.md](sdr-sdram-gc-hang.md) | Two faults of early 2026, fixed |
