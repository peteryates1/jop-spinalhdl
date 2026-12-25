# Item 218 — ~~JOP's `RuntimeException` extends `Throwable`, not `Exception`: `catch (Exception)` misses runtime exceptions~~ — CLOSED 2026-12-25: `RuntimeException` extends `Exception`; `catch (Exception)` catches runtime exceptions

Moved out of `docs/current-status.md` on 2026-12-25 when it closed ([item 155](../current-status.md#item-155)): its entry in the index is [item 218](../current-status.md#item-218).

> **CLOSED 2026-12-25.**
> - **The fix.** `java/runtime/src/jvm/java/lang/RuntimeException.java`:
>   `extends Exception`, as the original JOP's library and JLS 11.1.1 have
>   it. `catch (Exception e)` now catches NullPointerException,
>   ArithmeticException and every other runtime exception.
> - **The test,** `ExceptionHierarchyTest` (DoAll's 72nd), written first. It
>   checks that `catch (Exception)` takes a null field access, an integer
>   division by zero and a thrown IllegalStateException, that NPE,
>   RuntimeException and IllegalArgumentException are Exceptions, and that
>   an Error still passes by. Each probe sits in a catch-all `finally` that
>   returns, so a missed exception ends the probe, not the suite.
>   - **Red on the old runtime:** probes A-F failed and G passed (JopSim
>     DoAll 71 of 73, nothing uncaught).
>   - **Green:** 73 of 73.
>   - The test reads each caught exception through a Throwable alias: on
>     the old library Exception and NullPointerException were unrelated
>     classes, and javac refuses an `instanceof` between them.
> - **NullCheckInlineTest's `catchKinds`** also catches as an Exception now
>   (7 -> 15). Its comment had recorded this very gap.
> - **Checked.**
>   - DoAll 73 of 73, twice each, on the EP4CGX150, Wukong DDR3, A-E115FB
>     and i5.
>   - On `wukongDdr3Smp 8`, SmpGcTest `SMPGC OK` and DoAll 73 of 73.
>   - Every image-linking `ci.yml` job, the six JopSim/RTL differentials
>     among them, passed in a fresh worktree.
>
> **Guard:** `ExceptionHierarchyTest`, in DoAll (CI's jvm-suite-sims).

## Raised 2026-12-25

**Raised 2026-12-25,** found while item 179's null check was tested.
`java/runtime/src/jvm/java/lang/RuntimeException.java` declares
`RuntimeException extends Throwable`. So `catch (Exception e)` does not catch
NullPointerException, ArithmeticException, ClassCastException,
ArrayIndexOutOfBoundsException or any other runtime exception, where Java
does.
- **Where it came from:** the original JOP's library had it right
  (`jop.original/java/target/src/jdk_base/java/lang/RuntimeException.java`:
  `extends Exception`). The JDK class-library port (309f4518) changed it, and
  no reason is recorded.
- **What it affects:** eight `catch (Exception ...)` sites in the repository's
  Java code, and any program that relies on Java's hierarchy.
- **A fix:** `extends Exception`, with a JVM test of the hierarchy (red
  first). It is a runtime change, so all six JopSim/RTL differentials run,
  and DoAll on a board. Check what `f_instanceof` costs with the deeper
  chain.
