# Item 129 — ~~`arraylength` has no null check, so `null.length` reads address 1~~ — FIXED

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 129](../current-status.md#item-129).


**Split out of [item 128](../current-status.md#item-128) on 2026-09-01**, where it was filed as a
second symptom of one defect. It is not: the array cache had nothing to do with
it, and fixing the cache did not fix this.

Hardware-confirmed on `wukongFull`, and still reproducing in
`JopJvmTestsBramSim` after the item 128 fix:

```
Array  MISS: arraylength-NPE     nulla.length does not throw
```

**Mechanism.** `asm/src/jvm.asm:1990`:

```
arraylength:
            ldi 1
            add             // arrayref+1 (in handle)
            stmraf          // read ext. mem
```

`stmraf` is `memIn.rdf` — the PLAIN field-read path. It goes nowhere near
`HANDLE_READ`, so `BmbMemoryController`'s null check (`addrReg === 0` →
`EXC_NP`) never runs. On a null reference the microcode computes `0 + 1` and
reads **word address 1**, returning whatever is there as the array's length.

**Why this is worse than it looks.** The value returned is then used as a bound.
`for (int i = 0; i < a.length; i++)` over a null `a` does not throw — it runs
for however many iterations word 1 happens to encode, and every one of those
iterations does an `iaload` on handle 0, which *does* fault. So the observable
failure is an NPE at an unrelated place, several statements later, or a very
long loop first.

**Resolved — see the FIXED note below.** The options considered were a null test in the microcode
before the `add`, but `arraylength` is on the hot path of every array loop and
the JOP idiom for a cheap null test here has not been checked. The alternative —
route `arraylength` through the handle path so the hardware check applies — costs
a state-machine trip on an operation that is currently three instructions.
**Measure before choosing**: the same reasoning that made the item 128 fix a
3-bit compare rather than a 24-bit one applies here.

**Test in place (was failing, now passes).** `jvm/Array.java`'s `nulla.length` assertion is
commented out with a comment naming this item, and its reporter prints
`MISS: arraylength-NPE` on every run of `DoAll` so the gap is visible rather
than silent.


> **FIXED 2026-09-05.** One condition in `BmbMemoryController`, no microcode
> change:
>
> ```scala
> val rdfNullRef = io.memIn.rdf && aoutAddr === 1
> ```
>
> **Why `== 1` and not `== 0`:** the microcode has already added the handle
> offset, so a null reference arrives as address 1. That is exact, not
> approximate — `arrayref+1 == 1` iff `arrayref == 0`, and a live handle can
> never sit at word address 0 because that is what null IS. It holds because
> **The "one producer" justification was WRONG, and is corrected in the code.**
> It came from grepping `asm/src/jvm.asm` alone, which `#include`s
> `jvm_call.inc` and `jvm_long.inc`; `stmraf` has TWELVE producers. The fix is
> still correct, for a wider reason: no `stmraf` may present word address 1
> except a null `arraylength`. `laload`/`lastore` have the identical
> `ldi 1 / add / stmraf` shape and would present 1 on a null array, but sit
> behind a `bz` whose delay slots are exactly those two instructions; the invoke
> paths sit behind `bnz` pointer checks; the rest read heap addresses that
> cannot be 1. That makes eleven microcode null checks load-bearing for this
> hardware check — deleting one as "redundant now the hardware checks nulls"
> would silently lose the NPE.
>
> **The cheaper fix does not work, and this is why.** `rdf` has one producer, so
> the `+1` can move into hardware and the microcode drop `ldi 1; add` — correct
> AND two cycles shorter on the hot path of every array loop. The machine then
> did not boot at all: empty UART after 60 M cycles. `rdf` is REGISTERED in
> `DecodeStage`, so it arrives a cycle after `STMRAF` decodes; with `ldi 1; add`
> ahead of it `io.aout` has settled, but with `stmraf` as the bytecode's first
> instruction it is no longer the arrayref. Isolated by three controlled runs
> (RTL+microcode → dead; microcode only → boots then throws; null check only →
> full boot). Recorded so it is not retried.
>
> **It costs frequency on the ECP5, measured against a control build.** The i5
> fell 53.93 → 46.18 MHz; hoisting the comparator out of the IDLE priority chain
> so synthesis evaluates it beside `aoutIsIo` recovered it to **48.29 MHz**. A
> control build at HEAD without the fix reproduced 53.93 exactly, so this is the
> change and not nextpnr variance — worth stating, because the same 7 MHz swing
> would have been dismissed as noise without the control.
>
> | board | before | after |
> |---|---|---|
> | EP4CGX150 | 85.65 MHz, 11,269 LE | **86.83 MHz**, 11,333 LE |
> | Wukong | WNS +0.315 ns | **WNS +0.407 ns** |
> | Colorlight i5 | 53.93 MHz | **48.29 MHz** (PASS at 40) |
>
> Accepted rather than made conditional: the i5 is the only board affected and
> keeps 8.29 MHz of margin, while the alternative — a microcode null test —
> costs ~6 cycles on EVERY array loop on EVERY board, and making the check
> per-config would give up the guarantee that `null.length` throws everywhere.
>
> **Validated:** `sbt test` 666/666; `JopJvmTestsBramSim`,
> `JopJvmTestsMcFallbackSim` and `JopDcuCacheSim` all 0 MISS; DoAll **68/68 on
> EP4CGX150, Wukong and Colorlight i5**, with `Array ok` and the
> `MISS: arraylength-NPE` line gone from every run. `jvm/Array.java`'s assertion
> is re-enabled and was proved red against the unfixed RTL first.
