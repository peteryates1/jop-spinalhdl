# Item 26 — ~~Reference arrays carry no element class — FIXED~~

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 26](../current-status.md#item-26).


~~**Reference arrays carry no element class**~~ — **FIXED
2026-08-07.** Arrays now carry a descriptor `(dim << 24) | elem` in handle
word **`GC.OFF_ELEM = 6`**, and JOPizer emits the same encoding for array
constant-pool entries. `elem` is a primitive code 4..11 or the element
class's struct address (always >= 16, so they never collide). This is the
information HotSpot keeps in an `ObjArrayKlass` — `_element_klass` plus
`_dimension` — so `checkcast`/`instanceof` are now the ordinary check:
equal dimensions, then an element subtype walk, with covariance falling out.

**Costs no memory.** `HANDLE_SIZE` is 8 and only 0-5 were used, so word 6
was already allocated. `OFF_TYPE` stays a small code, so the GC's tracing
paths are untouched — that was the constraint that mattered.

`anewarray` turned out to already *receive* the component type and discard
it (`// ignore cons ... should be different for the GC!!!`). Because a plain
class address has a zero dim field, `desc = cons + (1 << 24)` promotes
either a class or an existing descriptor by exactly one dimension, which
makes `new Foo[n]` and `new int[n][]` the same line of code.

Now exact, all previously wrong: `(Derived[]) x` where x is `Base[]`
**rejected** (was accepted), `(Base[]) derivedArray` accepted (covariance),
`int[][]` distinguished from `int[]` in both directions. `ArrayCastTest`
23/23 on **EP4CGX150, XC7A100T and Colorlight i5**; `MultiDimTest` 10/10 on
all three; DoAll 66/66, `MultiArrayGcTest` OK, `GcStressTest` 240k+ rounds
clean.

**The three follow-ups are done too (2026-08-07).**
- `f_aastore` now performs the covariant store check and throws
  `ArrayStoreException` (a class JOP's JDK subset did not have — likely part
  of why this was never implemented). The common case is inlined: a 1-D
  reference array whose element class is exactly the value's class, three
  reads and no call, because a helper call is ~142 cycles on a hot path.
- `(Cloneable) arr` and `(Serializable) arr` now succeed. Arrays have no
  interface table, so JOPizer emits the two class-info addresses into the
  special-pointer block and `JVMHelp.init` reads them — the equivalent of
  HotSpot's `ArrayKlass` declaring those interfaces.
- The **WCET bound is unchanged at `@WCA loop <= 5`**, and the earlier
  concern was wrong: the array path and the object path in `f_checkcast`
  are mutually exclusive, so it is still one walk. The new element walk in
  `classAssignable` is annotated accordingly.

`ArrayCastTest` is now **36 checks**, passing on EP4CGX150, XC7A100T and
Colorlight i5. DoAll 66/66, `MultiDimTest` OK, `GcStressTest` 240k+ clean.

**Pinned since 2026-12-09 ([item 150](../current-status.md#item-150)):** the verdict line carries the count, and CI's ArrayCastTest differential needs `ARRAYCAST OK 36 checks` from the RTL, with every line equal to JopSim's.
