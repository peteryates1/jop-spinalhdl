# Item 61 — ~~`make -C java all` fails at HEAD~~ — FIXED 2026-08-24. It was worse: NO app in `apps/Small` could be built

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 61](../current-status.md#item-61).


**Found 2026-08-24** while establishing a baseline for the build-tree move, and
**confirmed pre-existing** by stashing that work and reproducing it at HEAD.

```
com.jopdesign.common.misc.ClassInfoNotFoundException:
  Class 'java.lang.Throwable' could not be loaded: Couldn't find: java/lang/Throwable.class
    at com.jopdesign.build.PreLinker.main(PreLinker.java:53)
```

`apps/Small` is the ONE app that compiles with `-sourcepath` from a single entry
point:

```make
$(TARGET_JAVAC) -sourcepath $(SRCPATH) -d $(CLASSES_DIR) $(APP_SRC)/$(APP_PKG)/$(APP_NAME).java
```

The other seven `find` every source and compile the lot. With `-sourcepath`,
javac emits only what is reachable from the entry point, so classes the JVM
needs but the application never names — `java.lang.Throwable` among them — are
never written, and PreLinker cannot resolve them.

It builds when `build/classes` already holds the output of some earlier, wider
compile, which is why this survived: the failure only shows from clean. Note
`make -C java all` builds `Smallest`, `Small` and `InterruptTest`, so the
aggregate target fails even though six of the eight apps are fine.

**FIXED (`4e1c669`), and the first attempt was wrong.** Using the `find` form
like the other seven fails here with 89 errors: this directory holds apps with
different dependencies — `NetTest` and `HttpServer` need
`EXTRA_SRC=../../net/src` — so compiling all of `src/test` needs every optional
source root supplied. The fix bulk-compiles the runtime and *names* the app,
letting `-sourcepath` pull in what it uses.

Regenerated images are ~1.8 KB larger than the stale ones, the runtime now being
fully compiled rather than reachability-pruned. `JopCoreBramSim` runs the
rebuilt `Small/HelloWorld.jop` to completion and prints `Hello World!`.

**The scope was wider than first filed**: not just `HelloWorld` but every app in
the directory — `GcStressTest`, `CardMarkTest`, `NCoreHelloWorld`,
`MultiArrayGcTest`, `ZeroBench` and the rest. Their `.jop` files on disk were
artifacts of an older working state that no longer regenerated, so any test
using one was running an image that could not be reproduced from source.
