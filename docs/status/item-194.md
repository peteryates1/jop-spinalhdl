# Item 194 — ~~`System.arraycopy` treats a `long[]`/`double[]` element as one word~~ — CLOSED 2026-12-06: fixed, red then green in simulation

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 194](../current-status.md#item-194).


**Found 2026-12-05** while fixing [item 182](../current-status.md#item-182).
**Inferred from the code; not run.**

`GC.newArray` (`GC.java:2633-2641`) gives a `long[]` (type 11) or `double[]`
(type 7) two words per element (`size <<= 1`), and stores the length in the
handle in ELEMENTS. `System.arraycopy` checks bounds against that element
length, then copies `length` WORDS starting at word offsets `srcOffset` and
`dstOffset`. For `arraycopy(a, i, b, j, n)` on longs it therefore copies the
first half of the words it should, starting at element `i/2` (and, for an odd
`i`, at the low word of one element), into the wrong slots of `b`. No bounds
error is raised, and nothing in the result says the copy is wrong.

The runtime itself does not call it on longs: `Arrays.copyOf(long[])` and
`copyOfRange` loop element by element (`Arrays.java:2890`, `:3202`). Any
application that `arraycopy`s a `long[]` or `double[]` gets the wrong data.
DoAll and JvmTests have no such case.

**Failing test first:** a JvmTests case that copies a `long[]` and a `double[]`
(an odd offset, an overlapping move within one array, and a whole-array copy)
and compares every element. The fix: read the type from the handle
(`GC.OFF_TYPE`) and double the offsets and the length for types 7 and 11, inside
the same per-chunk locking item 182 added.

**FIXED 2026-12-06** — the analysis above was right, and the red run shows it.

**The type code, checked first.** `newarray` passes the bytecode's atype operand
unchanged (`jvm.asm` → `JVM.f_newarray(count, type)` → `JVMHelp.newArrayDesc`
→ `GC.newArray(size, type)`), and all three allocation paths (scopes,
generational `newArrayGen`, classic) write that `type` to `OFF_TYPE`. So a
`long[]` handle holds 11 and a `double[]` 7; `multianewarray`'s inner primitive
arrays get the same codes (`JVM.java` ~933). Reference arrays are 1, objects 0.

**The test.** `jvm.SystemCopy` (already in DoAll, so the count stays 68) gained
`testLong` and `testDouble`. Every value has different high and low words
(`long`: `(0x1100+i) << 32 | (0x7700+i)`; `double`: `i*7 + 0.1`). Each type
runs four cases on 100-element arrays (over the 64-word chunk), and every case
runs whatever the others say, printing its first wrong index: a whole-array
copy; `arraycopy(a, 3, b, 1, 5)` into a fresh `b[10]`, checking the untouched
elements stay 0; an overlapping move down, `arraycopy(a, 3, a, 0, 97)` (copied
ascending); and an overlapping move up, `arraycopy(a, 0, a, 3, 97)` (copied
descending, chunks from the top).

**Red** (HEAD's `System.java`, `JopJvmTestsBramSim`, `ep4cgx150Serial`):

```
SystemCopy: long whole wrong at 50
SystemCopy: long odd wrong at 0
SystemCopy: long fwd wrong at 0
SystemCopy: long bwd wrong at 1
SystemCopy: double whole wrong at 50
SystemCopy: double odd wrong at 0
SystemCopy: double fwd wrong at 0
SystemCopy: double bwd wrong at 1
FAIL: 67 ok of 68 tests, 1 fail, 0 uncaught
```

As predicted: 100 words is 50 elements, and the odd copy writes element 0's
second word.

**Green** (the fix): `SystemCopy ok`, `PASS: 68 ok of 68 tests`.

**The fix** (`System.java`). After the bounds check, which stays in elements
against the handle's element length, `arraycopy` reads `OFF_TYPE` from both
handles; when they are equal and 7 or 11 it doubles `srcOffset`, `dstOffset` and
`length`, and everything after counts words: the chunk loop, the backward
choice (`srcOffset < dstOffset` is unchanged by doubling) and `copyChunk`.
`COPY_CHUNK` (64) is now words. Since it and the doubled length are even, every
chunk boundary, forward or backward, falls between two elements, so no element
is split across a lock release. (A split would only let another core see a
torn long between chunks, which Java allows for a non-volatile long anyway; the
data pointers are re-read per chunk, so it would not misplace data.)

Both handles must agree because a string constant's `char[]` handle, as
JOPizer's `StringInfo` lays it out, has the string's first character where
`OFF_TYPE` would be (it has no type word): a constant starting with `\u0007` or
`\u000b` would read as a wide array on its own. A legal wide copy has the same
type at both ends; a mismatched one is an `ArrayStoreException` in Java, which
this `arraycopy` still does not raise (unchanged).

**Regressions, fixed runtime:** `JopJvmTestsBramSim` 68/68 (above);
`JopSmpArrayCopySim` PASS (`n 32 minors 24 rounds 8 copies 56 overlapped 0 bad 0`, `SMPARRAYCOPY OK.`).

**Not covered:** no hardware run (the change is pure Java and the sim runs the
same image a board would); a long/double `arraycopy` across a collection, which
takes item 182's per-chunk lock like any other.

**Guard:** `jvm.SystemCopy` in DoAll, which CI's `JopJvmTestsBramSim` baseline
and every other DoAll sim run.
