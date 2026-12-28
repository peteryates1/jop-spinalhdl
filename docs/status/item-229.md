# Item 229 — ~~A real-time mission cannot start on several cores~~ — CLOSED 2026-12-28: it starts, and the collector finds what the threads of every core hold

Its entry in the index is [item 229](../current-status.md#item-229).

> **CLOSED 2026-12-28.** A mission with two threads on each core runs in JopSim on 1, 2 and 4
> cores, on the simulated RTL on 2 and 4, and on the Wukong on 2.
>
> **Guard:** `SmpMission`, in `make -C java jopsim-smp` and on the RTL in CI.

---

## What went wrong

**The start.** `Startup.setRunnable` gives another core its work by writing to `cpuStart`, and
nothing made that array. It was taken out of the start-up in early 2026, because it was made
before the collector was ready, and every core has entered `main` since. `jop debug`'s first
program for two cores found it on 2026-12-27.

**Behind it, the collector.** It looked through the saved stacks of the threads that are
switched out, but only of its own core (`TODO: make it CMP aware`). What a waiting thread of
another core held on its stack alone was freed. No mission had ever run on two cores, so nothing
had met it.

## The change

- `setRunnable` makes the array when it is first called. A core that has been given something
  runs it, and any other enters `main` as before.
- `startMission` sets the common start once every core is there, and the other cores wait for
  it: a thread that ran before would have taken itself for its core's first.
- It refuses with an `IllegalStateException` if the other cores run already, as in a second
  mission. It used to wait for them for ever.
- `GC.scanSavedStacks` goes over the threads of all cores. Of its own core it leaves out the
  one that runs, of the others none: such a core may be halted in the middle of a switch.
- **JopSim** keeps each core's stack in an array, and a design with the stack cache has them in
  main memory, above the heap. The collector's reads there find the array now, and the heap
  ends below.

## Checked

The test: a thread keeps a list only its stack knows of and waits, while others collect. There
is a collection before the mission, one in the middle of its start, one by a thread while main
waits, six full and six young ones, and many quick ones.

| Left out | What the test says |
|---|---|
| all of it | `NullPointerException` at the start |
| the scan, in full collections | every list of the other cores' threads lost |
| the scan, in young ones | main's own list lost |
| the check for a thread not yet listed, and for no list at all | `NullPointerException` in the collector |
| waiting for the mission to begin | the other cores' threads stand still |
| the refusal | `NullPointerException`; the program waits for ever otherwise |
| the other cores' running thread | nothing: the moment is some 20 bytecodes long. With it made longer on purpose, a list lost on every other core, and none with the line |
| JopSim's reads of the stacks | a list lost that a board keeps |

One line shows no difference and stays: this core's running thread is left out of the scan
because what is saved of it is old, which costs time and keeps garbage, and loses nothing.

**On the Wukong the test failed at first, and the runtime was at fault twice more:**
[item 232](item-232.md) and [item 233](item-233.md).
