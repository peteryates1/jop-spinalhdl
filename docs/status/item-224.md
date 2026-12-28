# Item 224 — ~~Platform plan step 5: Java 8's language and library, debugging, Eclipse~~ — CLOSED 2026-12-28: Java 8 programs run as on a desktop, and are debugged there, from Eclipse too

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
| a character printed by itself | `Object 138424`: `Character` has no `toString`, nor has `Long` |
| a string constant with a character above 127 | the character is negative, or a question mark |
| boxed numbers from -128 to 127 | not the same object, as the language requires |
| any method of a class literal, `Foo.class`, and so `assert` | a wild address, unless the inliner removes the call |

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
   matters on a small board.
   The linker leaves out what nothing calls; see the end of 5.2.
5. **5.5, debugging in JopSim:** `jop debug`, a program that speaks Java's own debugger
   protocol (JDWP) on one side and JOP's debug protocol on the other. `jdb`, which every
   JDK has, is then the test, in CI, with no board and no Eclipse.
6. **5.6, debugging a board:** the same program over a UART.
7. **5.7, Eclipse without a plugin:** `jop eclipse` writes the project files: the
   platform's library in place of the JRE, launches for build, simulate, load and run,
   and its own "Remote Java Application" for debugging.
8. **5.8, jop-eclipse,** its own repository (now item 231): the wizard, the platform picker, microcode.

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

**Decided 2026-12-27:** the first, [below](#56-jop-debug-on-a-board-2026-12-27).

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

## 5.2, what is wrong today (2026-12-26)

**The test came first:** `java/apps/Java8` holds programs that use nothing of JOP's.
`.github/scripts/check-java8.sh` runs each on the desktop's Java and on JOP, in JopSim,
and compares what they print. Three so far, 226 lines: `Language`, `ArrayObjects` and
`Printing`. CI's job `java8` runs them with the inliner general, simple and off, for it
hides faults.

**Four more faults came out of writing them:** the last rows of the table above.

- **Arrays as objects.** The linker sends the calls that can meet an array
  (`ArrayReceiver`) to `java.lang.ArrayCalls`, which looks at the handle's type word.
  They are the calls that name `Object` itself, and `clone` on an array type; javac names
  another class in every other call. **What it costs,** on the EP4CGX150 at 80 MHz:

  | | Before | As a call | Inlined |
  |---|---|---|---|
  | `HashMap.get`, 20,000 times | 307 ms | 393 ms | 321 ms |
  | the same with string keys, 5,000 times | 327 ms | 349 ms | 331 ms |
  | `ArrayList.indexOf`, 10,000 compared | 113 ms | 156 ms | 118 ms |

  To be inlined they had to be outside `com.jopdesign.sys`, public, and within 48 bytes.
- **Numbers.** `java.lang.Decimal` writes the shortest decimal that reads back as the same
  number, exactly, with whole numbers only. Its code agrees with desktop Java 21 on 28.8
  million doubles and floats and every power of two and ten. It takes half the time of
  what it replaces (200 numbers in 458 ms, before 1,007), and adds most of the 5 KB that
  `HelloWorld` has grown by, 51 to 56 KB.
- **`static synchronized`** locks the class, by the address of its structure. An
  exception that leaves the method must unlock the same, which `f_athrow` did not. With
  one lock for everything nobody would have noticed; with a lock per object the class
  would stay locked for ever.
- **`BigInteger.modPow`** clones an array, so it stopped the machine; two powers now match
  Java's.

**Guard:** `check-java8.sh`; `StaticSyncTest` in DoAll, which reads the lock count; and
`SmpLockTest` on two and four cores, where every fourth call of a static synchronized
method throws. **Proved red** with each of twelve parts undone by itself. One of them,
unlocking the wrong object, only `SmpLockTest` sees: it waits for ever.

**Checked:** the three programs and DoAll, 75 of 75, on the EP4CGX150 with the inliner on
and off; `SmpLockTest` on the RTL with two and four cores.

### `java.math` and `Arrays.copyOf` (2026-12-26)

- **Constants are constants.** `BigInteger.ZERO` and `ONE`, `BigDecimal`'s, the rounding
  modes, the `MathContext`s and the tables behind them were null until a call that Java
  does not have, `ensureConstants()`. A program without it died on `new
  BigInteger("77")`. It was written so when the class initialisers ran before the
  collector was up; they have not for a long time. The calls are gone.
- **A `BigInteger` of more than 64 bits could not be printed,** unless some group of its
  digits began with a zero: a pair of braces was missing.
- **`BigDecimal.toString` had one buffer for the whole machine,** where Java keeps one for
  each thread, so two cores printing decimals would have mixed them. It makes one for
  each call now. Found by reading; no test has two cores print at once.
- **`Arrays.copyOf` gave an `Object[]` for any array of references,** so `String[] b =
  Arrays.copyOf(a, 3)` threw. The runtime can make an array like another one since the
  cast check needed it (`JVMHelp.newArrayLike`); `copyOfRange` works by it too.
  `toArray(T[])`, which the library leaves out, is left to 5.4.

**Guard:** `check-java8.sh`: `BigNumbers`, 26 lines, and four more in `ArrayObjects`.
**Proved red** with `copyOf` as it was, the braces left out, and a wrong digit table.

### Class objects (2026-12-26)

`Foo.class` was the address of the class's structure, so a call on it went wild, and an
`assert` makes one in the class's initialiser. There was no `getClass()`.

- **The object lies just before the structure,** at a fixed distance
  (`ClassLayout.CLASS_OBJECT`), so a literal is a constant and `getClass()` two reads. The
  header itself could not grow: the microcode knows its size, and every bitstream would
  have had to be made again.
- **Only where it can be asked for:** the classes that literals name, with their
  superclasses; every class, some 30 words each, if the program calls `getClass()`.
- **The same constant cannot serve `new Foo` and `Foo.class`,** so a literal gets one of its
  own. An array type has no structure: its object is made when first asked for.
- **What `Class` has:** names, `isInstance`, `isAssignableFrom`, `cast`, superclass,
  component type, an enum's constants. That is enough for `Enum.valueOf`, which had thrown;
  and `RoundingMode` is the enum it is in Java.
- **A static synchronized method's lock** is that object now, in `f_athrow` too.

**Two faults it brought to light:**

- **The inliner turned a class literal into `new`.** jcopter's own comment called it
  "debatable". It hit any small method with a literal, an enum's `valueOf` for one, and
  the caller then used an object nobody had initialised.
- **`Const.java` did not depend on the layouts it copies,** `ClassLayout` and
  `HandleLayout`: a change of one left the runtime and the linker with the old one.
  `check-generated-deps.sh` reads the names off the generator's imports now.

**Guard:** `ClassObjects`, 24 lines, and three in `Language`, which never calls
`getClass()`. **Proved red** with each of eight parts undone.

**Checked, all of 5.2:** the five programs, 281 lines, and DoAll, 75 of 75, on the
EP4CGX150 with the inliner on and off.

**What it costs:** `HelloWorld` was 51 KB on the morning of 2026-12-26 and is 63 KB. The
number printer is 5 KB of that, `Class` and its strings 6. The linker leaves out a class
that nothing uses, but keeps every method of one that something does. (Not any more:
see below.)

### `Math` (2026-12-26)

Repeating the survey, 36 of the 56 programs printed the same, from 23. What was left was
library that is not there, the order of static initialisers, which is by design, and one
more wrong answer, which printing in seven digits had hidden:

| | Java | JOP |
|---|---|---|
| `Math.sqrt(1e300)` | 1.0E150 | 9.5367431640625E293 |
| `Math.sin(100.0)` | -0.5063656411097588 | 4.166508141574159 |
| `Math.sin(1.0)` | 0.8414709848078965 | 0.8414710097001764 |
| `Math.floor(-1.5)` | -2.0 | -1 |

`sqrt` took twenty steps of Newton's method from the number itself, too few for a large
one; `sin` and `cos` were five terms of a series; `floor` was a cast. `exp`, `log`, `tan`
and the rest were missing. There were versions for `float` that Java does not have, so
`Math.sqrt(2)` picked the `float` one.

- **`Math` and `StrictMath` are JDK 8's now,** with all of Java 8's methods, over
  `FdLibm`: Java in JDK 17 for four functions, and 16 more ported here from its C. The
  licence is that of the library's other OpenJDK files.
- **The same as Java's to the last bit,** on the desktop: 33 functions on 19 million
  random arguments, every power of two, and the special values.
- **JOP's methods have 31 local slots.** The JDK's `pow` has 52, many of them constants
  that javac stores in a variable at each call. They are class constants now, and `pow`
  is in three methods.
- **A seventh old fault in the linker:** the inliner turned a constant `-0.0` into `0.0`,
  for the two are equal; `ceil(-0.5)` showed it.

**Guard:** `MathFunctions`, 332 lines: 25 arguments through every function, 49 pairs, and
the rest. **Proved red** with `sqrt`'s last rounding left out, a large argument of `sin`
reduced as a small one, and `-0.0` lost, as a `double` and as a `float`.

### What nothing calls is left out (2026-12-26)

**It could not wait:** CI's own jobs failed on a program for a 16,384-word memory that had
grown to 16,450. A board that runs from its block RAM has the same limit.

`UnusedCode` in JOPizer starts from boot, `main` and what the microcode calls, and follows
the calls. A virtual call reaches a class's method only if code reached so far makes an
object of that class or one below it. The rest goes: methods, classes, and the strings
only they use.

| Image, in KB | 26 December, morning | With 5.2 | Without the unused |
|---|---|---|---|
| `HelloWorld` | 51 | 63 | 31 |
| `DoAll` | | 400 | 216 |

- **The danger is a wrong answer, not a crash:** with an override gone, the superclass's
  method answers in its place. So `UNUSED=trap` links everything, and gives what would
  have gone a body that says so and stops. `check-unused.sh` runs DoAll and the Java 8
  programs that way at each level of the inliner; ten programs with threads, interrupts
  and two and four cores were run so by hand. No trap has sprung.
- **It differs from jcopter's own** (`UsedCodeFinder`), which takes a virtual call to reach
  every subclass there is, made or not.
- **`UNUSED=keep`** keeps everything, for a comparison.

**Six older faults came out of it,** all in the linker, each now a line in `Language` or
`InterfaceMethodTest`:

- An abstract class could not call an abstract method declared two interfaces up.
- `x.equals(y)` on an interface, as javac writes it since JDK 18, linked only if some
  other interface in the image declared `equals` too.
- Two methods that call each other, used by an initialiser, ran the linker out of stack.
- A class could not use a constant array of its interface by its plain name.
- An initialiser that needs such an array, or an inherited static method, could run before
  the class it needs.
- A call of a class that is not in the image was linked as a call to address 0. It is an
  error now.

**Guard:** `check-unused.sh`, in CI's job `java8`. **Proved red** five ways; three first
proofs were void, for they ran a program that failed anyway, and were done again.

**Checked:** the five programs, 284 lines, and DoAll, 75 of 75, on the EP4CGX150 with the
inliner on and off. Speed is unchanged.

## 5.3, lambdas and method references (2026-12-27)

javac puts a lambda's body in an ordinary method, and leaves making the object that calls
it to the machine: an `invokedynamic`, whose bootstrap is `LambdaMetafactory`. JOP has
none, so the linker writes the class that `LambdaMetafactory` would make.

- **It is done as a class file is read** (`LambdaClasses`), so nothing after it knows of
  lambdas: the inliner, the tables and the initialiser order see one small class more.
- **A lambda that captures nothing is one object,** made by its class's initialiser; one
  that captures is a new object each time, with a field for each value.
- **Conversions are `LambdaMetafactory`'s:** a cast, boxing, unboxing, and widening, so
  `Function<Integer, Long> f = X::ofIntToLong` works. Bridges and marker interfaces too.
- **The library** has JDK 8's `java.util.function`, all 43, its `Objects` and
  `Comparator`, and the six classes of `java.lang.invoke` that javac names, only declared.
- **No change of RTL or microcode,** and no other tool.

**Not there:** a serialisable lambda is an ordinary one, for JOP reads no objects from a
stream. Another language's `invokedynamic` is refused, by name.

**The limit a Java programmer meets:** a method on JOP can have 31 words of local
variables, and the test's own `main` had 48. The linker says that in words now.

**Guard:** `Lambdas`, 29 lines: each kind of reference, every type captured and passed,
`super::m`, a lambda in a lambda, in an interface, in an enum and in an initialiser,
composed functions, null and wrong types. **Proved red** with each of eight parts of the
translation undone. Seven were red at once; the bridges needed a case of their own, an
interface that inherits two forms of its method.

**Checked:** the seven programs, 645 lines, and DoAll, 75 of 75, in JopSim at each level of
the inliner, and on the EP4CGX150 with it on and off. On the Wukong with every math unit in
hardware: DoAll, `MathFunctions`, `BigNumbers` and `Lambdas`, the last before its 29th line.

**A simulation kept its length:** `JopSmpBramSim` runs until the heap is full, so a program
of half the size took it past its budget. It now starts the heap at a fixed place, by the
image's first word, whatever the program's size ([item 147](../current-status.md#item-147)).

## 5.4, the library (2026-12-27)

What a program finds, what differs and what it costs is in
[java-on-jop.md](../java-on-jop.md). This is how it was made.

**It is Java 8's own library now.** The collections were JDK 6's with parts commented out:
no `toArray(T[])`, no `clone`, and a hash table read in Java 6's order, not Java 8's. They
could not be repaired into giving Java's answers.

- **From OpenJDK 8,** each file with a note of what was changed: every collection and
  `Arrays`, the number classes, `Character`, the exceptions, `java.util.regex`,
  `java.util.function`, the readers, writers and streams of `java.io`, `Optional`,
  `Base64`, `Properties` and the like. Left out are the methods that return a stream, and
  what serves reflection and serialisation.
- **Written for JOP,** where the JDK's would be slow or needs what JOP has not: `String` and
  its builders, `Throwable`, `Formatter`, reading a number (`DecimalInput`), charsets,
  `PrintStream`, `System`, `ThreadLocal`.
- **Compared with desktop Java** by the millions before JOP ran them: 4 million strings read
  as `double` and `float`, 24 million codings of bytes and characters, all the same; 6
  million random formats, the same but for three things where Java 8 differs from today's
  Java, or from its own documentation: `%.12e` of a ten-digit `BigDecimal` prints `e+9`.

**How Java 8 is held to:** `.github/scripts/check-java-api.sh` compares every public and
protected member with the JDK's own record of Java 8. The difference is written down in
`java/runtime/java8-gaps.txt`, and must stay as it is.

### Six old faults it brought to light

- **`super.method(0)` threw a `NullPointerException` on every board.** JOP's own
  instruction for a super call looks for null one word too high, at the first argument
  and not at the object. So `0`, `false` or `null` there was taken for a missing object.
  JopSim looks at the right word, and no test had such a call; the board stopped in
  `LineNumberReader`. The linker knows the method, so it makes a direct call of it now,
  which works with the bitstreams there are. The instruction itself is
  [item 225](../current-status.md#item-225).
- **A cast to an interface failed three classes below it,** if the linker wrote that class
  before the ones between. It took the table of the class above, which had none yet.
- **An array of arrays was no `Object[]`:** `(Object[]) new int[2][2]` threw, and an array
  of an interface was not one either.
- **`System.arraycopy` did not look at types,** so a `String` could be copied into an
  `Integer[]`.
- **`ThreadLocal` had one value for all threads and cores,** and `StringBuffer` one
  buffer to write numbers in.
- **A lambda declared `Serializable` as well** did not say so, and the cast that javac adds
  failed: `Comparator.comparing` is one.

**And one new one, which CI caught before it was pushed.** The exceptions that the machine
throws are one object each, so a throw forgets the cause that the last one was given. That
stored a reference, a store takes the collector's lock, and with every lock slot taken it
threw again, without end. It clears two numbers now. `LockTableFull` holds it to that.

### Speed

On the EP4CGX150 at 80 MHz, in µs, against the commit before:

| | Before | Now |
|---|---|---|
| `HashMap.get` | 16.0 | 18.4 |
| `HashMap.get` with a string | 66 | 69 |
| `HashMap.put` | 125 | 98 |
| `ArrayList.add` | 46 | 29 |
| sorting 500 `Integer`s | 102,900 | 78,700 |
| `Integer.toString` | 145 | 82 |
| `Long.toString` | 9,070 | 657 |
| an `Integer` and an `int` appended | 230 | 109 |

The numbers are written by subtracting powers of ten: this build has no unit to divide
with. `StringBuilder.append(int)` makes no object at all.

**The survey again: 53 of the 56 programs print what Java prints,** from 39 the day before
and 23 at the start. The three others are the order of static initialisers, a stack trace
that a program can read, and `Thread`.

**Guard:** `check-java8.sh`, with seven programs more: `Exceptions`, `Strings`, `Collected`,
`Formats`, `Streams`, `Utilities` and `Uncaught`, 873 lines in all; `InvokeSuper` and
`InterfaceMethodTest` in DoAll; `SmpLockTest`; `check-java-api.sh`. **Proved red** with each
of 41 parts undone. Four went unnoticed at first and have a line of their own now.

**Checked:** all fourteen programs and DoAll, 75 of 75, in JopSim at each level of the
inliner, and on the EP4CGX150 and the Wukong, which has every math unit in hardware, with
it on and off; `SmpLockTest` on the RTL with two and four cores.

## 5.5, `jop debug` with the simulator (2026-12-27)

`jop debug Main.java` runs a program in JopSim and lets a Java debugger attach to it.
[How it is made](../architecture/serial-remote-debug.md) and
[how it is used](../getting-started.md) have pages of their own.

- **The linker** writes `image.jop.debug` beside every image: fields, methods, lines and
  variables with their addresses. javac's line numbers and names come through all of its
  passes. A method is known by its code's address, because every class that inherits it has
  a descriptor of its own for it.
- **JopSim** answers the debug protocol of `jop.debug`, the hardware's, over a socket. The
  protocol has what a debugger lacked: a bytecode's address in memory to break at, which
  settles [what 5.6 found](#found-for-step-56-a-breakpoint-does-not-know-its-method), and
  "go on until back in this frame", which one comparison of VP does. A step over a call,
  out of a recursion or across an exception is that one message.
- **`jop debug`** is a Java virtual machine to the debugger. It is 1,750 lines of Java in the
  platform's own `jop.jar`, and `Target` is the only class that knows there is a simulator.

**The test is a comparison,** as in 5.2 to 5.4: `check-debug.py` holds one `jdb` session with a
program on desktop Java and on JOP, 112 commands, and what `jdb` answers has to be the
same, 450 lines. Allowed to differ are objects' numbers, positions in the bytecode other
than a method's start, when a class is loaded, and the nameless class behind a lambda.
Beside it: two cores, which a desktop has no counterpart for; `AsAnIde.java`, for what an
IDE asks and `jdb` cannot; a debugger that leaves and one that comes after it; and the
session printed in the guide.

**What it found in the debugger itself:** a step asked for with a count of 2 ended after the
first; a parked core was taken for a running one; an empty line table was sent as an error;
and a program that ended in the instant it was let go gave an internal error in `jdb`.

**Guard:** `check-debug.py` and `check-debug-info.py`, in CI's `platform` job. **Proved red** with
each of 39 parts undone. Four went unnoticed at first and the session was extended for
them. A fortieth, the last fault above, needs the debugger to be slow: with a wait of
0.3 s put between letting go of two cores the old code fails and the new passes.

**Checked** on the platforms of `ep4cgx150Serial` and of `wukongDdr3`, which has the stack
cache.

**Not done:** running a method for the debugger, so `print` of an object shows no
`toString`; `RtThread`s as threads of their own; Eclipse itself, which is 5.7.

## 5.6, `jop debug` on a board (2026-12-27)

`jop debug Main.java --port /dev/ttyUSB0` does on a board what it does with the simulator.
[How it is made](../architecture/serial-remote-debug.md) has the hardware and the protocol.

**Decided on the way:**
- **The debugger shares the console's line.** Of the boards here only the Wukong has a
  second one wired, and who gets a board should need one cable. A break and a letter ask for
  the line, as they ask for the reset. The owner's decision of 2026-12-23 was all three,
  the console's UART, a second one and Ethernet, with the UARTs first; a second UART is
  not done, and nothing needs it.
- **Any preset can have it:** the switch `debug`. It is not in any by itself. It costs one
  core on the EP4CGX150 1,729 logic elements on top of 11,319, two on the Wukong 1,441 LUTs
  on 17,338, and one on the i5 1,376 cells on 13,902.
- **A breakpoint is an address in memory,** eight to a core. Where it lies in the method
  cache is worked out anew at every call and return.
- **A core stops as the collector stops it,** between two bytecodes, which needed no new
  microcode. The first version had halted at whatever `wait` came next, in the middle of a
  call as well.
- **A step into the library** may come into the program's own code again, a lambda's or a
  `compareTo`. JopSim was given a breakpoint on every method of the program for that, up to
  64. The hardware has eight, so message `07` can now name a range of memory instead, and
  JopSim does it the same way.

**What was thrown out:** the first version of `jop.debug`, 1,641 lines that no preset had. The
new one has 1,030, and no 64-byte answer in registers, twice. jop-eclipse speaks its
protocol; what of it was for the microcode is still there for step 5.8, as
`DebugConfig(microcode = true)`, but reading the stack takes other numbers now.

**The test is that of 5.5, with the hardware in JopSim's place.** `JopDebugSim` lets `jop debug`
start the simulated RTL instead, and `--port` a board.

| | |
|---|---|
| RTL, simulated, with the classic stack and with the stack cache | the 112 commands and 450 lines are desktop Java's; two cores; 100 halts by hand of two cores that make garbage and want one lock, each time between two calls; frames that are off the chip, read and changed; an IDE's questions; a debugger that leaves |
| JopSim and the RTL side by side | 20,000 bytecodes from `main`, through 54 methods: the same bytecode, stack pointer and frame after each |
| EP4CGX150, `ep4cgx150Serial debug` | the same sessions; `DoAll` 75 of 75 |
| Wukong, `wukongSdrSmp cores=2 mhz=75 debug`: two cores, stack cache | all of it, the two cores and the frames off the chip as well; `DeepAll`, `SmpGcTest` |
| Colorlight i5, `colorlightDbI5Sdram debug`, made with free tools | the same sessions; `DoAll` 75 of 75 |

Timing is met on all three: 0.082 ns to spare on the EP4CGX150 at 80 MHz, with fitter seed 2 (seed 1
missed by 0.158, on the path from the adder to the memory controller that this does not
touch); 0.439 on the Wukong; 49.6 MHz for 40 on the i5.

**What it found:**
- **[Item 230](../current-status.md#item-230)**, interrupts lost for good on every design with the
  stack cache, by reading the fetch stage for a place to stop.
- **In the new hardware,** a word of the stack from off the chip was fetched a second time, and
  the next one read took the old word if it came soon enough. Over a serial line it never
  does. `StackCacheArAccessTest` found it.
- **A deadlock on paper:** a core may not be kept from halting because it wants to collect,
  since the lock it waits for may be with one that is halted. Only a collection under way,
  with all the others stopped, is let finish.

**Guard:** `check-debug-rtl.sh`, a job of its own in CI; `DebugStopTest`, 60,000 random steps
against the protocol's rules; `DebugProtocolTest`, `DebugLinkTest`; `StackCacheArAccessTest` and
two properties of `BytecodeFetchStageFormal` for the pipeline's part. **Proved red** with each of
56 breaks. Thirteen went past the unit tests at first: three showed lines that did nothing,
which are gone, and the others have a test now or are seen by the sessions on the RTL.

**And in the build:** the i5's Makefiles could not take a switch after the preset's name. One
called itself 6,239 times and used up the machine's memory. They take switches now, and
`fpga/unit.mk` stops any flow that is ten makes deep.

**Not done:** more than eight breakpoints; a program's input while it is debugged; a design
whose platform has `debug` without being asked.

## 5.7, Eclipse without a plugin (2026-12-28)

`jop eclipse Main.java` writes an ordinary Eclipse project around a program:
[the guide](../getting-started.md#in-eclipse) says how it is used. Nothing is installed in
Eclipse.

- **The library stands where a JRE would.** Eclipse's builder takes that. The editor marks
  what JOP does not have, `java.io.File` for one, and shows the library's source.
- **`jop` still builds the image,** with javac. What Eclipse compiles is for its editor only.
- **One launch to debug.** It is a launch group: `jop debug`, and Eclipse's debugger as soon as
  that says it listens. A group finds its parts by name alone, in the whole workspace, so
  every launch has the project's name in its own.
- **Launches are started from their files,** in the guide. Eclipse puts them in the menu of its
  Debug button only if that was opened once before they came.
- **The board's launches** are written with `--port`, since only the user knows the port.

**The test is Eclipse itself.** `check-eclipse.py` starts it on a screen nobody sees, with a
driver inside, which imports, builds, launches and debugs, and reads what Eclipse then has.

| | |
|---|---|
| Eclipse 4.39 and 4.32, with the simulator | 51 acts, 111 lines: variables of every type, steps, the library's source, a changed variable, a condition, an exception, a program stopped by hand, one that does not compile |
| Eclipse 4.39 with the EP4CGX150, `ep4cgx150Serial debug` | run, breakpoint, steps, a changed variable, a condition: 19 acts |

**What it found:** the characters of a constant string have a handle of two words, with no
type. `jop debug` read the first letter as the type and ended. jdb had never looked there; an
IDE does whenever it shows a string. A fault while answering costs the debugger that one
answer now, and not its session.

**Guard:** `check-eclipse.py`, the job `eclipse` in CI, with an Eclipse 4.32 SDK from Eclipse's
archive; a constant string's characters in `check-debug.py`. **Proved red** with 17 breaks. Five
lines of the project files turned out to do nothing and are gone.

**Not done:** it was not tried on Windows or macOS; running a method for the debugger, so
Eclipse shows an object's fields but not its `toString`.

## Closed (2026-12-28)

Both conditions are met: the library profile's tests print the same on a desktop JDK and on
JopSim, and a debugging session runs in Eclipse against a board. GitHub's CI ran all of it
green on `404e3002`, Eclipse too. Step 5.8, jop-eclipse, is
[item 231](../current-status.md#item-231) now (owner).

**After closing, 2026-12-28:** with two cores, jdb's `where all` could leave the second one
out if it was asked in the instant of the halt. A core that had been started was announced
after the breakpoint that came with it, and jdb keeps its own list of threads. It is
announced first now; `check-debug.py` holds the order (`Announced.java`), red before.
