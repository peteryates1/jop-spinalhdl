# Item 244 — ~~A program for JOP cannot have unit tests~~ — CLOSED 2027-01-02: JUnit 5's, in all three places, from Eclipse

Its entry in the index is [item 244](../current-status.md#item-244).

> **CLOSED 2027-01-02.** From Eclipse's *Run As*, a test that passes and one that fails are told apart in the simulator, in
> hardware simulation and on a board, the Colorlight i5, whose design was built and loaded on the way.
>
> **Guard:** `check-tests.py`, which holds 56 results to the real JUnit; in jop-eclipse `JopProjectTest`: `db_unitTests`, and
> `ia_unitTestsOnTheBoard` with a board in `JOP_BOARD`.

---

**Opened 2026-12-31** (owner: "develop, test and run junits against our code too"). JUnit itself cannot run on JOP:
it finds and calls the tests by reflection, which JOP does not have
([Java on JOP](../java-on-jop.md#the-library)).

- **JUnit 5** (owner, 2026-12-31). A test is written as for JUnit, in the project's folder `test`, and the editor knows its names.
  1. ~~`jop test`~~: 2026-12-31 ([the guide](../programmers-guide.md#a-project-for-a-design-of-this-repository)). `Tests.java` finds
     the tests on the computer, in the compiled classes, and writes the program that calls them; JOP's own
     `org.junit.jupiter.api` (`java/junit`) is with every platform. A failure has its line: `JVM.f_athrow` notes who threw, if a
     test run asks (`Trace`), and the linker's table for the debugger names the place. One that hangs, or ends JOP, is given up
     and the others run without it.
     **Held to the real JUnit:** 56 results of `fixtures/junit`, each with its message and line, are the same in the simulator, in
     hardware simulation and on the Wukong as JUnit 5.14 says they are (`check-tests.py`; CI has it asked again).
  2. ~~**Run As > JOP Unit Tests** in Eclipse~~: 2027-01-01, its results in Eclipse's JUnit view, by `jop test --xml`; a new project has the
     folder.
- **Not there:** tests with parameters, extensions, `assertTimeout`, `assertLinesMatch`.
- **Seen on the way:** the linker refused every annotation with an `int` in it (`T` for `I` in `AnnotationElementValue`).
