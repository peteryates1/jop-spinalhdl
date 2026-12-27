# Java on JOP

What an ordinary Java 8 program finds on JOP: what is there, what is not, and what
behaves differently. JOP's own additions, its devices, are in
[the programmer's guide](programmers-guide.md).

## The language

All of Java 8's: generics, lambdas, method references, default and static interface
methods, `try` with resources, `switch` on strings, enums with bodies, assertions (which
are off). [The `jop` command](getting-started.md) compiles a program against JOP's library,
so what is not there is an error at once.

## The library

Java 8's own classes, from OpenJDK 8, or written for JOP to give the same answers:

| Package | What is there |
|---|---|
| `java.lang` | `String`, its builders, the number classes, `Math`, exceptions, `Class` (names and types) |
| `java.util` | every collection, `Arrays`, `Collections`, `Optional`, `Formatter`, `Base64`, `Properties`, `Random`, `BitSet` |
| `java.util.function`, `java.util.regex`, `java.math` | all but the methods that need a stream |
| `java.io` | the readers, writers and streams that work in memory or on a stream you have; no files |
| `java.nio.charset` | UTF-8, UTF-16, Latin-1 and ASCII |
| `java.text` | `DecimalFormat` |

**Not there:** streams (`java.util.stream`), `java.lang.Thread` and `java.util.concurrent`,
files, reflection on methods and fields, serialisation, dates and times. The full list,
method by method, is
[java8-gaps.txt](../java/runtime/java8-gaps.txt), and CI holds the library to it.

The network and FAT32 libraries are JOP's own; threads are
[`joprt.RtThread`](programmers-guide.md) and the cores themselves.

## What differs

- **Static initialisers all run before `main`,** in the order they depend on each other.
  In Java each runs when its class is first used.
- **`Character` knows Latin-1,** the first 256 characters. Any other is kept, compared and
  printed as it is, but is no letter and has no capital.
- **There is one `Locale` in effect:** numbers are written with a point, and with commas.
- **The clock starts with the board.** `System.currentTimeMillis()` counts from there. It
  must be asked at least once in 71 minutes, or it loses that much.
- **The console** takes UTF-8, and `println` ends a line on it with `\r\n`.
- **An exception has no stack trace** a program could read. One that nothing catches is
  named, with the addresses of its callers.

## The limits

- **A method can have 31 words of local variables** besides its arguments, where a `long`
  or `double` is two; the linker says when one has more. Its code can be 4 KB.
- **The stack is on the chip, and how deep it goes depends on the build.** Most have 512
  words. A build with the stack cache has 8,192 words for each core, in main memory behind
  a cache: the Wukong and the Colorlight i9+ with SDRAM, and one core on DDR3. Going over
  it is a `StackOverflowError`. Measured on the EP4CGX150 and the Wukong:

  | | 512 words | 8,192 words |
  |---|---|---|
  | calls deep, a method with one argument | 47 | 1,149 |
  | `(a\|b)*c`, times `ab` | 1 | 64 |
  | `(\w+,)*\w+`, items | 4 | 123 |
  | `(\S+)\s+(\S+)...`, groups in a row | 4 | 40 and more |
  | `(ab)*c`, `[ab]*c`, times `ab` | 1,000 and more | 1,000 and more |

  Regular expressions are the usual way to run out, for the matcher calls itself where a
  repetition holds a choice or another repetition. Dates, numbers, addresses and
  `(\w+)\s*=\s*(.*)` are fine on any build, and `split` with one plain character needs no
  regular expression.
- **A larger stack is a setting of the build:** `stackcache=131072` after the preset's name
  gives each core that many words, in any design with a stack cache, and gives one to the
  A-E115FB with one core. There `(a|b)*c` takes 1,055 times `ab`, and `(\w+,)*\w+` 2,012
  items. Each `RtThread` keeps room for a whole stack in the heap.
- **A deep stack makes the collector slow.** It looks at all of the stack in use each time,
  in the small collections too: on the A-E115FB at 75 MHz about 2.4 ms for every 1,000
  words, so 130 ms from 51,000 words down.
- **A character takes four bytes** in memory.

## What it costs in memory

Only what a program can reach is in its image. In KB, for a program that does no more
than the line says:

| A program with | KB |
|---|---|
| `println("x")` | 38 |
| a `double` printed | 40 |
| `new ArrayList` or `new HashMap`, printed | 43 to 44 |
| `Collections.sort` | 52 |
| `printf` or `String.format` | 79 |
| `split` or `replaceAll` | 109 to 113 |

And what takes time on a board without a divide unit, on the EP4CGX150 at 80 MHz: making an
object some 20 µs, `HashMap.get` 18 µs, `Integer.toString` 82 µs, `Long.toString` 0.7 ms,
a simple `String.format` 1.5 ms, a `double` as text 2.6 ms.
