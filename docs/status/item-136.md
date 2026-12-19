# ~~Item 136~~ — a String LITERAL had no valid `OFF_TYPE`, so `instanceof String`, `(String)` and `String[]` stores all failed — **FIXED 2026-09-03**

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 136](../current-status.md#item-136).


> **CORRECTED 2026-09-10 (audit of closed items).** *"The only MISS remaining in
> the suite is `arraylength-NPE`"* was closed by [item 129](../current-status.md#item-129) on
> 2026-09-04. There is no MISS remaining; `DoAll` is 68/68.
>
> Still unguarded: the write barrier's conservative handle bound now holds at
> **all six** grey-list push sites, but nothing prevents a seventh unscreened
> copy — which is exactly how [item 141](../current-status.md#item-141) recurred.

**Found 2026-09-02** by boundary review B8, **empirically reproduced with a
control**, and **verified independently against the shipped image**. This is a
regression, not an ancient wart.

**The two halves.** `StringInfo.java:113-121` emits a link-time literal as a
String handle and a `char[]` handle packed together, so word `+3` of the String
is the ARRAY LENGTH:

```
+0  addr+4          String handle -> first field
+1  strcli.methodsAddress    String mtab
+2  addr+5          char[] handle -> first element
+3  string.length()          "array length in the handle"
+4  addr+2          the `value` field
```

`JVM.java:808` (and `:852`) reads `Native.rdMem(objref + GC.OFF_TYPE)` with
`OFF_TYPE = 3` and `IS_OBJ = 0`. For any non-empty literal that word is the
length, so `type != IS_OBJ` and the reference is diverted to
`JVMHelp.arrayCastOk`, which returns false for a non-array target class whose
`CLASS_SUPER > 0` — and `java.lang.String`'s super is `Object`, non-zero.

**Confirmed in `DoAll.jop:44319-44324`**, the shipped image, read directly
rather than inferred:

```
        //      39122   "Format.parseObject(S..."
        39126,  //      String handle points to the first field
        64657,  //       pointer to String mtab
        39127,  //      char[] handle points to the first element
        33,     // array length in the handle          <-- word 39125 = OFF_TYPE
        39124,  //      char ref. points to char[] handle
```

**Reproduced on `JopSim`**, with the control alongside:

```
A instanceof-literal:no     <- "abcd" instanceof String == FALSE
B instanceof-heap:yes       <- the control: a heap String works
C lit.equals(heap):yes
D heap.equals(lit):no       <- built.equals("abcd") FALSE for equal strings
E (String)literal:CCE
F String[]<-literal:THROW   <- sa[0] = "abcd" throws ArrayStoreException
G Object[]<-literal:ok
H String[]<-heap:ok
```

**Consequences in ordinary code.** `String[] a; a[0] = "x";` throws
ArrayStoreException. `(String) map.get(k)` throws ClassCastException. Worst,
`String.equals(Object)` returns **false** whenever the argument is a literal and
the receiver was built at run time — which is the comparison every
`Hashtable`/`HashMap` lookup and every `Vector.contains` performs. Silent wrong
answer, not an exception.

**The regression, and the irony.** `f064a8b` (2026-08-06) — *"jvm: stop
checkcast and instanceof walking garbage when given an array"* — fixed a real
bug by adding this `OFF_TYPE` check. Before it, `f_checkcast` went straight to
`rdMem(objref + OFF_MTAB_ALEN) - CLASS_HEADR`, which is correct for a literal.
The fix for arrays broke literals, because a literal is the one object whose
`OFF_TYPE` word belongs to something else.

**Why nothing caught it, exactly.** `f064a8b` was validated with "ArrayCastTest
15/15 and DoAll 66/66". Every `String.equals` in `java/apps/JvmTests/src/` is
literal-vs-literal — `"a".equals(v.elementAt(0))`, `exc.getMessage()
.equals("ok")` — and JOPizer INTERNS literals, so `this == anObject`
short-circuits before the `instanceof` ever runs. The suite has **zero**
coverage of the path. This is [item 111](../current-status.md#item-111)'s "nothing measures whether
a test CAN fail" in its purest form: 15/15 and 66/66 were both true and both
uninformative.

**A GC hazard after all — this claim was WRONG.** Literal String addresses lie
below `mem_start`, and the write barriers did NOT all apply the conservative
handle bound: two were fixed by [item 141](../current-status.md#item-141) and a third, in
`f_aastore`, was missed by that fix and corrected 2026-09-05. This sentence is
what licensed the gap — it asserted the screen existed everywhere rather than
checking each push site.

**ATTEMPTED 2026-09-03. The fix is identified and validated; it is NOT landed,
because it breaks `TextFormatTest` for a reason five hypotheses failed to
find.**

The fix itself is one constant in `StringInfo.java`: `STR_OBJ_LEN` from
`2+2+1` to `4+2+1`, unpacking the String handle so word +3 is a real
`OFF_TYPE = IS_OBJ` instead of the char[]'s length. `ldc` still pushes `addr+0`
and `JopClassInfo.java:534` needs no change. **Every variant tried makes
`StringLiteral` pass**, and the String half alone is sufficient — widening the
char[] handle too is not needed.

| variant | image words | `StringLiteral` | `TextFormatTest` |
|---|---|---|---|
| baseline, defect present | 74061 | MISS x4 | **ok** |
| **padding control** — old layout, 4 words of trailing pad | 76195 | MISS x4 | **ok** |
| fix `4+4+1` | 76195 | **ok** | `noim` |
| fix `4+2+1`, String handle only | ~75k | **ok** | silent stop |
| fix `4+4+1` + non-zero `OFF_SPACE` | 76195 | **ok** | `noim` |

**The padding control is the load-bearing row.** Identical image size and
identical addresses to the fix, with literal semantics byte-for-byte unchanged —
and `TextFormatTest` passes. That eliminates image size, address shift, cycle
budget and heap pressure in a single run, all four of which had been plausible
and two of which had already been guessed wrong.

**What survives:** `TextFormatTest` breaks in exactly the variants where the
char[] handle leaves `literal+2` and the characters leave `literal+5`. `noim`
dies before printing its own mp/pc/bytecode diagnostic, so the stack is already
corrupt by then — it is a symptom, not the cause. Ruled out along the way:
heap pressure (doubling BRAM changes nothing), cycle budget (50 % more cycles
gives byte-identical output), image size and addresses (the control),
`OFF_SPACE` going from an accidental non-zero to 0 (restoring non-zero changes
nothing), `String` needing more than one field word (it has exactly one),
and `Startup`'s `<clinit>` interpreter (its "not implemented" message is a
different string).

**THE REPRODUCER EXISTS AND HAS LOCALISED IT (2026-09-03).**
`StrLitRepro.java` + `jop.system.StrLitReproSim` (investigation vehicles, REMOVED 2026-09-05 once `jvm/StringLiteral` carried the coverage permanently)
iterate in ~2 minutes against 13 for `JopJvmTestsBramSim`. The app prints a
marker per step, so the last marker names the operation that dies. Baseline
(fix off) runs clean to `Z DONE` while showing the item 136 defect, so the
vehicle is known-good.

**The symptom, reduced as far as it goes:**

```
E1 empty.length=0            <- the app's own ""   -> 0, correct
E2 append(empty) ok
J DecimalFormat constructed
[f1][f2][f3][g1][g2 len=-1 same-as-lit=true]
                             <- DecimalFormat's "" -> -1, and it IS the same
                                interned object (pfx == "" is true)
Uncaught exception:
```

**The same interned literal reports length 0 at one call site and -1 at
another.** `String.length()` is `value.length` — a `getfield` then
`arraylength`, no branches. The first statement of
`DecimalFormat.formatDigitList` is `result.append(positivePrefix)` with
`positivePrefix = ""`, so the bogus length is used as a copy count and the
`append` walks off a zero-length array.

**The image is not at fault — verified word by word.** The empty literal at
24976 emits `OFF_PTR=24982, mtab, 0, 0, char[]ptr=24983, len=0, value=24980`,
and the next literal begins at 24983 = 24976+7+0. A whole-image check found
**196 literals, 0 spacing mismatches**.

**Also ruled out: the caches.** Rebuilding with `useOcache = false,
useAcache = false` gives a byte-identical `len=-1`. So the read path is not
returning a stale value; the memory genuinely differs between the two reads,
which means something WRITES to the literal in between.

**ROOT CAUSE FOUND 2026-09-03, and it is a PRE-EXISTING defect that this fix
merely unmasks.**

The reproducer pinned the write to one statement. Dumping the literal's words
around each step of `new DecimalFormat("0")`:

```
W1 lit@25090 w=25096,31297,0,0,25097, 0,25094
   [c0 +5=0][c1 +5=0][a0 +5=0][a1 +5=0][a2 +5=-1][c2 +5=-1]
W2 lit@25090 w=25096,31297,0,0,25097,-1,25094
W3 "".length()=-1
```

`a1` → `a2` is exactly `positivePrefix = "";` in `applyPattern` — a `putfield`
of a reference, which fires the GC write barrier. The barrier pushes the stored
value onto the grey list, and `-1` is `GC.GREY_END`.

**The push should have rejected the literal and does not.** The gate is

```java
if (ref == 0) return;
if (ref < memStart || ref >= hEnd) return;      // 25090 < 35144 -- should return
if ((ref & 0x7) != 0) return;
...
if (Native.rdMem(ref+OFF_GREY) == 0) {          // "not already on the worklist"
    Native.wrMem(grayList, ref+OFF_GREY);
}
```

Measured on this build: `mem_start = 35144`, `handleEnd = 83104`, and the
literal sits at 25090 — **below `mem_start`, so the range check should have
returned**. It did not. Literals are being pushed onto the grey list today.

**Why nobody has ever seen it.** The push is gated on
`rdMem(ref+OFF_GREY) == 0`, and `OFF_GREY` is offset **+5**. Under the OLD
literal layout, +5 is a character word or the next literal's first word —
non-zero garbage, so the gate stays shut and the barrier silently does nothing.
Verified directly: with the old layout the same probe shows `+5 = 24853`,
unchanged across the whole constructor, and `"".length()` stays 0.

Item 136's fix puts the char[]'s **length** at +5. For every non-empty literal
that is non-zero and nothing changes — but for `""` it is a legitimate **0**,
the gate reads "not on the worklist", and the barrier writes `-1` over the
length. `"".length()` becomes -1, `StringBuffer.append` uses it as a copy count,
and the JVM dies. That is why only `DecimalFormat` broke: `positivePrefix` and
`positiveSuffix` are `""`.

**BOTH FIXED 2026-09-03, in this order:**

1. **[Item 141](../current-status.md#item-141)** — `JVM.f_putfield_ref`/`f_putstatic_ref`
   open-coded the grey-list push without the handle-range screen. Fixed first,
   because item 136 cannot land on top of it.
2. **This item** — `STR_OBJ_LEN` `2+2+1` → `4+2+1`, unpacking the String handle
   so word +3 is a real `OFF_TYPE = IS_OBJ`. The char[] handle stays 2 words;
   widening it as well was tried and is not needed.

**Acceptance:** `StringLiteral` runs with `strict = true` — all eight cases hard
failures — and `DoAll` is **68/68, 136 ok lines over two passes, zero
failures** (corrected 2026-10-13: ONE pass; `JopJvmTestsBramSim` prints the
console again as `Full output:` when it ends, so every line appears twice), with `TextFormatTest ok`. The only MISS remaining in the suite is
`arraylength-NPE`, which is [item 129](../current-status.md#item-129) and unrelated.

**What this cost, and what it bought.** Six wrong hypotheses at 13 minutes each
before the reproducer existed; four sharp 2-minute experiments after. The
reproducer, the word dump and the old-layout control are what turned "a test
fails" into a one-statement root cause. Build it first next time.

**Fix shape — undecided, and the choice matters.** Either give the literal a
real `OFF_TYPE` (costs a word per literal in the image, and moves the `value`
field, which the microcode and `StringInfo` both encode), or make
`f_checkcast`/`f_instanceof` recognise a literal without reading `OFF_TYPE`.
**Write the failing test first** — a `jvm/StringLiteral.java` covering the eight
cases above, with the heap-String control, added to `DoAll`.
