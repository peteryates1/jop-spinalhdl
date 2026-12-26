# Item 224 — Platform plan step 5: Java 8's language and library, debugging, Eclipse

The journal of [item 224](../current-status.md#item-224). The plan it belongs to is
[platform-roles-and-generic-layer.md](../architecture/platform-roles-and-generic-layer.md#the-plan).

---

## The design, for the owner's review (2026-12-26)

**The goal** is the plan's step 5. **Done when** the library profile's tests print the same
on a desktop JDK and on JopSim, and a debugging session runs in Eclipse against a board.

**Decided already (owner, 2026-12-23):** collections and functional interfaces first,
streams later; debugging over the UARTs first; Eclipse without a plugin first, then
jop-eclipse; Eclipse is never required.

### What works today

Measured, not assumed: 56 small programs, each one feature, run by desktop Java and by
JopSim from the unpacked platform. **23 print the same.** Among them: generics, varargs,
inner and local classes, `switch` on strings and enums, multi-catch, labelled loops,
`HashMap`, `Collections.sort`. The other 33 are of four kinds.

**1. Wrong today**, which comes first by the owner's rule:

| What | What happens |
|---|---|
| any method of `Object` on an array: `clone`, `hashCode`, `equals`, `toString` | the call goes through a method table that an array does not have, to a wild address: the machine stops, or worse |
| `println` of a null string | an uncaught exception ends the program; Java prints `null` |
| printing a large `double` or `float` (`1e10`) | `2147483647.///////` |
| printing any `double` | seven digits, those of a `float`: `3.1415927` |
| `main`'s argument | null, where Java has an empty array |
| `1 / 0` | the exception has no message |

**2. Refused by the linker:**

| What | What it says |
|---|---|
| a lambda or a method reference | `invokedynamic` is not supported; and before that javac stops, for the library lacks what it needs |
| a `static synchronized` method | "not yet supported" |
| a class whose initialiser makes one of its own subclasses, as an enum constant with a body does | "cyclic indirect `<clinit>` dependency", unless the inliner happens to remove the call |

**3. Missing from the library:** `AutoCloseable` (so no `try` with resources), `Objects`
(which javac itself calls for an inner class), `getClass()` and class names,
`Character.valueOf` and `Byte.valueOf` (so no boxing of them), `Enum.valueOf`,
`Throwable`'s cause and suppressed exceptions, `String.format`, `join`, `split`,
`replace(String, String)`, `Optional`, `TreeMap`, `ArrayDeque`, `EnumMap`, `BitSet`,
`java.util.function`, and every default method Java 8 gave the collections.

**4. Different by design:** all static initialisers run before `main`, in the order of
their dependencies, and not at a class's first use. To be written down, not changed.
Threads are JOP's own (`RtThread`), not `java.lang.Thread`; not in this item.

### The steps

1. **5.1, methods with a body in an interface.** Done; below. It was broken, and lambdas
   and the library stand on it.
2. **5.2, what is wrong today:** the table's first two parts, except lambdas.
3. **5.3, lambdas and method references,** by the linker. Tried: with five small
   declarations in `java.lang.invoke`, javac compiles them, and it has already put each
   body in an ordinary method. The linker makes one small class per lambda, which
   implements the interface, holds what is captured, and calls that method. No RTL, no
   microcode, no other tool.
4. **5.4, the library:** what part 3 lists and Java 8's functional interfaces, from
   OpenJDK 8 as the collections here already are. Streams stay for later. Its size
   matters on a small board; the linker leaves out a class nothing uses, not a method.
5. **5.5, debugging in JopSim:** `jop debug`, a program that speaks Java's own debugger
   protocol (JDWP) on one side and JOP's debug protocol on the other. `jdb`, which every
   JDK has, is then the test, in CI, with no board and no Eclipse.
6. **5.6, debugging a board:** the same program over a UART.
7. **5.7, Eclipse without a plugin:** `jop eclipse` writes the project files: the
   platform's library in place of the JRE, launches for build, simulate, load and run,
   and its own "Remote Java Application" for debugging.
8. **5.8, jop-eclipse,** its own repository: the wizard, the platform picker, microcode.

**The test for 5.2 to 5.4** is the survey, kept: each program is run by desktop Java and
by JopSim and the output compared, and it is compiled against Java 8's API, so a method
that Java 8 does not have cannot slip in.

### Found for step 5.6: a breakpoint does not know its method

`jop.debug` halts, steps, reads memory, stack and registers, and has breakpoints. It is
tested in simulation, and no preset has it. But a breakpoint is compared with the
position in the **method cache** (`DebugBreakpoints`, type JPC). Methods come and go
there, so it stops in any method that is at that position. That does for a test that is
one loop, not for a program. Two ways out:

- **The method's address beside the position.** The hardware keeps which method runs; up
  to eight breakpoints.
- **A breakpoint in the code,** as most debuggers do: the byte is replaced in memory, and
  the core halts when it fetches it. Any number, but the caches of all cores must let go
  of the method first, and each resume puts the byte back for a moment.

The first is less to get wrong. To be decided at 5.6, with its cost measured.

---

## 5.1, methods with a body in an interface (2026-12-26)

**Found while gathering the facts above,** and two of the faults were in every build:

- **The linker crashed on any default or static interface method** since 2026-12-24, when
  the general inliner became the default ([item 179](../current-status.md#item-179)). It
  took every call on an interface for an `invokeinterface`; a static one is an
  `invokestatic`, and `X.super.m()` an `invokespecial`.
- **`X.super.m()` never worked.** The special call needs the method's address, and got its
  number in the interface table.
- **The wrong default, or none.** A class got the first one its interfaces named, not the
  most specific; one two interfaces away was not found. The inliner had the same rule
  wrong in its own way.
- **An interface that no class implements** could not run a static method, nor fill an
  array constant (`int[] T = { 4, 5 };`): its methods had no descriptor of their own.
- **Two classes with one default at different places in their tables** called by the place
  in whichever was linked last. This one was in none of the first 26 programs; it was
  found by reading the fix.

**The rule** is the Java VM specification's (5.4.3.3), now in both the linker's tables
(`BuildVT`) and the inliner's model (`ClassInfo`): a class's own or inherited method,
else the most specific interface's.

**Guard:** `InterfaceMethodTest`, 24 checks, in DoAll, which CI runs with the inliner off,
simple and general. **Proved red** eight times, each part of the fix undone by itself: the
build fails, the machine stops, or a check says what it got. Two lines of the first fix
survived that, did nothing, and are gone.

**Checked:** DoAll 74 of 74 on the EP4CGX150, with the default inliner and with none, so
that the hardware makes the calls the inliner folds away. `check-linker-ab.sh` against
`5c1fd2a3`: 31 of its 32 programs are linked byte for byte as before; the other is DoAll,
whose new test the old linker crashes on. The programs of the survey that are about
interfaces, 34 with those added for the faults above, print what desktop Java prints at
each of the inliner's three levels.
