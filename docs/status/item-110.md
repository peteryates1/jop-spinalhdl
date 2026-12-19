# Item 110 — ~~three corpora have never been reviewed~~ — CLOSED 2026-12-03: reviewed by boundary in sixteen rounds; the last seven (B10-B16) filed items 181-192

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 110](../current-status.md#item-110).


The 2026-08-30 review scoped to the generator layer, the Makefiles and the
docs — roughly 2,000 lines of new code. It never looked at:

| corpus | lines |
|---|---:|
| `java/runtime/src` — GC, `JVM.java`, SoftFloat | 50,895 |
| `java/tools/src` — jopa, jopizer, jopsim | 46,412 |
| `jop/core` + `jop/pipeline` — the RTL | 5,923 |
| `asm/src` — microcode | 2,982 |

**This is the gap that matters most, and the evidence is in the review itself.**
The `frem` defect lived exactly at the boundary between `JopConfig` and
`JVM.java`: a Scala registry decided a flag, the flag decided whether a Java
library was compiled in, and neither side was wrong on its own. A review scoped
to one corpus is structurally incapable of seeing that, and this project keeps
producing it — `Const.java` per-config (item 47's GOTCHA), the microcode boot
mode handed to the wrong preset (`ep4cgx150BramGc`), the baud that lives in
elaboration and is consumed by a Python downloader.

**Next review should be scoped by BOUNDARY, not by directory.**

---

**SCOPING EVIDENCE, 2026-08-31.** Two crossings found in about twenty minutes of
looking, both of the predicted shape — one fact, several languages, nothing
connecting them.

**B1. The object handle layout.** `GC.java:90` defines `OFF_PTR = 0`,
`OFF_MTAB_ALEN = 1`, `OFF_SPACE = 2`, `OFF_TYPE = 3`, `OFF_NEXT = 4`,
`OFF_GREY = 5`. The array-length offset is then restated twice more as a bare
literal:

```
asm/src/jvm.asm:1992      ldi 1 / add        // arrayref+1 (in handle)
BmbMemoryController:1259  ((addrReg + 1) << 2)   // handle[1]
```

Three languages, three copies of `1`, joined only by comments. Nothing would
notice a divergence, and changing the layout means finding all three by hand.
`OFF_PTR = 0` is implicit in the hardware as "read the handle with no offset",
which is the same dependency wearing no name at all.

**B2. The I/O address space** — historically the first entry in
`TROUBLESHOOTING.md`, "I/O Address Mismatch". `Const.java` is GENERATED
(`IO_BASE = -128`) from a Scala allocator that assigns addresses dynamically in
`0x80-0xFF`. `jvm.asm` carries **12 hand-written** `io_*` constants
(`io_cnt = -16`, `io_wd = -13`, `io_exc = -12`, ...) that must agree with it and
are maintained by hand. A mismatch sends reads and writes to the wrong device,
which is exactly the failure that troubleshooting entry describes.

**Candidate boundaries still unexamined:** boot mode -> microcode variant
(`ep4cgx150BramGc` was handed the serial ROM once); elaboration -> `summary.txt`
-> host tooling (`download.py`, `monitor.py`, `console.mk` all consume the baud
the RTL baked in); and `JopInstr.java`'s IMP_ASM/IMP_JAVA table against
`BytecodeConfig` in Scala, which is the boundary `frem` fell through.

---

**CLOSED 2026-12-03 — round B10-B16.** The first nine boundaries (B1-B9,
2026-08-31 to 09-02) filed their findings as their own items. The last seven
were reviewed in parallel, read-only, each told to search every language for
both sides of its boundary, to check claims against GENERATED artefacts
(`Const.java`, elaborated Verilog, the assembled ROMs) rather than sources, to
mark each finding verified or inferred, and to name the test that would fail.
Where a reviewer could run something, it did: B13 ran DoAll under JopSim, B14
ran the software arithmetic against Java on a desktop JVM and the compute
units in Verilator against Java, B12 assembled broken microcode in scratch.
The key claims were re-checked against the source before filing.

| round | boundary | filed |
|---|---|---|
| B10 | GC stop-the-world: `GC.java` ↔ `CmpSync`/`Ihlu` ↔ `Sys` | [181](../current-status.md#item-181), [192](../current-status.md#item-192) |
| B11 | hardware exceptions: RTL ↔ microcode ↔ `JVMHelp` | [185](../current-status.md#item-185), [186](../current-status.md#item-186), [189](../current-status.md#item-189), [192](../current-status.md#item-192) |
| B12 | microcode encoding and the jump table: Jopa ↔ decode ↔ `JumpTable` | [191](../current-status.md#item-191) — no live defect |
| B13 | JopSim ↔ the RTL | [189](../current-status.md#item-189) |
| B14 | compute units ↔ the software arithmetic ↔ Java | [183](../current-status.md#item-183), [184](../current-status.md#item-184), [190](../current-status.md#item-190) |
| B15 | interrupts and the RT scheduler: `Sys` ↔ fetch ↔ `Scheduler` | [187](../current-status.md#item-187), [188](../current-status.md#item-188), [189](../current-status.md#item-189) |
| B16 | the generational write barrier: card snoop ↔ every heap store | [181](../current-status.md#item-181), [182](../current-status.md#item-182), [192](../current-status.md#item-192) |

Two reviews found [181](../current-status.md#item-181) independently. The round confirms the
scoping's claim: of the twelve items, every defect sat on a crossing — a
collector that trusts a spin only one of its paths performs, a simulator still
calling the handler the microcode moved away from in February, a hardware unit
and a software routine both called `idiv` that disagree. Each half passed its
own tests.

**No guard.** A review is not a mechanism; what it found is guarded, or will
be, in the items it filed.
