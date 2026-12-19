# Item 154 — ~~JopSim cannot run any image: it answers 0 for `IO_MEM_SIZE`, and the runtime's fallback heap overruns its 1 MB — item 137 was closed over this blocker~~ — CLOSED 2026-11-11: two faults in `IOSimMin` fixed, and CI runs JopSim

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 154](../current-status.md#item-154).


**CLOSED 2026-11-11. Two faults, both in `IOSimMin`, and CI now runs JopSim.**

- **`IO_MEM_SIZE` is answered** with `MAX_MEM`, the end of JopSim's memory in
  words, as `Sys` register 14 answers it on a board. `Startup` sizes the heap
  to it and never takes the `appEnd + 262144` fallback, so `MAX_MEM` stays at
  1 MB.
- **The microsecond counter counts from the simulation's start**, as `Sys`
  counts from reset. It was `((int) System.currentTimeMillis()) * 1000`, the
  wall clock cut to 32 bits, which is negative for 36 minutes in every 72.
  HelloWorld starts with `n = 0` and prints when `n <= c`, so for those 36
  minutes it printed nothing, and JopSim ran on and exited 0. Writing the guard
  found it: with the first fix alone, the run reached `M0` and printed nothing,
  the counter reading −1,064,622,024.
- **Proved red twice on the guard below.** At HEAD it failed with
  `writeMem: wrong address: 274667`, JopSim exiting 1. With only the
  `IO_MEM_SIZE` fix, JopSim ran out its 3M bytecodes and exited 0 with no line
  printed. With both fixes it passes, and the first `Hello World!` comes about
  540,000 bytecodes in. That pass came while the old counter still read
  negative, so the counter fix made it, not the clock wrapping round.
- **Stock JopSim now reproduces the performance counts.** `LoopKfl` on the i9+
  SDRAM image runs to `JVM exit!` in 12,051,089 instructions, the count the
  8 MB scratch copy gave for items [179](../current-status.md#item-179), [54](../current-status.md#item-54) and
  [55](../current-status.md#item-55). Small's HelloWorld boots and prints too.

**Guard:** `make -C java jopsim-hello` (`java/Makefile`) runs Smallest's
HelloWorld for 3M bytecodes and needs its `Hello World!` line; an exit status
alone never passes it. README step 3b runs it on every push through
`.github/scripts/run-readme-walkthrough.sh`, which now needs a `PASS:` line from
it, as it does from the HDL simulations. Proved with a masked exit status
(`|| true` on a starved budget): the runner failed it with that change and
passed it without.

*The rest of this item is the record as it stood while open.*

**Reproduced 2026-11-11, and it is every image, not two targets.**
`make -C java sim-smallest` at HEAD stops at the collector's first allocation:

    writeMem: wrong address: 274667

The same recipes, run on the i9+ SDRAM preset's images, stop at 274665
(Smallest) and 274775 (Small). Each is the last word of a heap that reaches
262,144 words past the image's end.

- **Why.**
  - `IOSimMin.read` has no case for `IO_MEM_SIZE` (`IO_BASE + 126`, address −2).
    It prints `Default read -2` and returns 0.
  - `Startup.java:92-96` then falls back to `appEnd + 262144`. That fallback was
    `appEnd + 16384` until ffa1982 (2026-03-01) raised it to 1 MB for the
    network stack.
  - JopSim's whole memory is 1 MB (`MAX_MEM`, unchanged since 9e10839), so every
    image since then asks for more than JopSim has.
- **What it cost.** The bytecode counts behind items [179](../current-status.md#item-179),
  [54](../current-status.md#item-54) and [55](../current-status.md#item-55) came from a scratch copy of JopSim with
  `MAX_MEM` raised to 8 MB ([performance outlook](../analysis/performance-outlook.md),
  "Reproducing the numbers"). The tree cannot reproduce them as it stands.
  Ranked above those items for that reason: re-counting after any change to the
  call path needs JopSim.
- **The fix, tried in a scratch copy.**
  - Answer `IO_MEM_SIZE` in `IOSimMin` with JopSim's memory end. That is what
    the hardware does: `Sys.scala` register 14 returns the usable memory end in
    words.
  - The runtime then sizes its heap to the simulator, as it does to a board, and
    `MAX_MEM` can stay at 1 MB.
  - With that one `case`, both HelloWorlds boot and print, and `LoopKfl` runs to
    `JVM exit!` with the same 12,051,089 instructions as the 8 MB copy.
- **Guard to write.** Nothing runs JopSim: `java/Makefile` notes that no CI job
  runs either target. A JopSim run of `Smallest` that expects `Hello World!`
  would be red today.

[Item 137](../current-status.md#item-137) lists, in its own text, *"**Also blocking:**
`make -C java sim-smallest` and `sim-small` cannot run at all"* — and both cited
lines are unchanged:

```
java/tools/src/com/jopdesign/tools/JopSim.java:65   static final int MAX_MEM = 1024*1024/4;
java/runtime/src/jop/com/jopdesign/sys/Startup.java:95   mem_size = appEnd + 262144;
```

The 2026-09-04 fix addressed the `<clinit>` interpreter only, and the DONE
heading then covered a blocker nobody closed. Found by the 2026-09-10 audit,
which corrected the record — and then **left the work untracked until
2026-09-11**, which is the same defect one level up.

**No guard when filed.** The honest first step was to run
`make -C java sim-smallest` and see what it did then, rather than trusting
either the item or this one. *(Done 2026-11-11; the reproduction is above.)*
