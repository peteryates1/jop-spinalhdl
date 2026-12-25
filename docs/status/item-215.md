# Item 215 — ~~Concurrent Java app builds in one tree race on `build/.buildlayout.dir`, `java/config.mk`'s answer file for the build directory~~ — CLOSED 2026-12-24: each build-directory query has an answer file and a log of its own

Moved out of `docs/current-status.md` on 2026-12-24 when it closed ([item 155](../current-status.md#item-155)): its entry in the index is [item 215](../current-status.md#item-215).

> **CLOSED 2026-12-24.**
> - **The fix.** `java/config.mk` asks `BuildLayoutMain` for a Java build's
>   directory through a directory of its own, `build/.buildlayout.XXXXXX/`,
>   from `mktemp -d`: the answer goes to `dir` there and sbt's output to
>   `log`. The directory is removed once the answer is read. A failed query
>   keeps it, and the error names the log by its absolute path. A file per
>   preset would not have done, since two builds of one preset race the same
>   way.
> - **The board flows' query too.** `fpga/scripts/build_layout_dir` answers
>   for a multi-word `CFG` (quartus.mk, vivado.mk, the Wukong's
>   `SDRAM_CFG`). Its answer had been its own since item 204, but every call
>   truncated one shared `build/.buildlayout-dir.log`. It now uses the same
>   per-call directory, and on a failure it names its log on stderr, above
>   make's error.
> - **The guard.** `check-layout-query-race.sh` replaces sbt with a stub and
>   uses barrier files to fix the order of two queries' steps, so the race
>   happens on every run. It runs three orders, each for two presets and for
>   one preset asked twice, against both queries: 12 races, 1.7 s, with no
>   sbt or JDK.
>   - The orders: A reads after B's query has written; A reads after B's
>     query has started and before it writes; A fails while B runs.
>   - On e847990d, 19 checks failed, the same 19 in each of 10 runs. In
>     config.mk, A read B's directory, or read nothing with the 2026-12-24
>     message; a failed A named a log that held B's run alone.
>   - Five scratch edits of the fix each failed it: a file per preset (the
>     three one-preset races fail), no cleanup in config.mk, its error naming
>     the shared log, the directory set in Make so that no query ran, and no
>     cleanup in `build_layout_dir`. On the fix, all 12 races passed in each
>     of 20 runs.
> - **Checked.**
>   - **A fresh clone of the branch:** after `make -C asm all` (README step
>     1), `make -C java JOP_PRESET=wukongFull tools runtime` and a HelloWorld
>     build passed. The successful queries left nothing in `build/`.
>   - **Concurrent builds:** wukongFull and ae115fbDdr2Eth built tools,
>     runtime and NetTest together, then NetTest four more times, the second
>     build starting 0-7.5 s after the first. All 10 builds exited 0, each in
>     its own tree.
>   - **Locally:** CI's build-microcode, check-build-guards and
>     simulation-tests, and `make cold-check` (13 flows), pass.
>   - **Merged onto main:** the guard passes, an app build leaves no query
>     directory, and `make check-build` passes.
> - **Left as it was.** A failed query's directory stays until `make clean`
>   or `make mostlyclean`. `check-generated-deps.sh` runs a plain `make -n -p`
>   on every board, and for the two ECP5 boards that reaches the Java
>   sub-make, so `make check-build` asks sbt twice; in a tree without
>   microcode both queries fail and each keeps its directory.
>
> **Guard:** `.github/scripts/check-layout-query-race.sh`, in `make
> check-build` (CI's check-build-guards job). It fails a query that reads
> another's answer, reads none while another runs, names a log holding
> another's run or none, or leaves anything in `build/` after it succeeds.
> It covers both `java/config.mk` and `fpga/scripts/build_layout_dir`.

## Raised 2026-12-24 while verifying item 214

**Raised 2026-12-24** while verifying [item 214](../current-status.md#item-214). Every Java app
build gets its build directory from `jop.generate.BuildLayoutMain`.
`java/config.mk` runs it as `rm -f build/.buildlayout.dir`, then sbt writes
the answer there, then `cat` reads it back. The file is one per tree, not
one per preset. Two builds for different presets ran at once: a Wukong
NetTest and an A-E115FB NetTest. The A-E115FB's query rewrote the file
between the Wukong's `rm` and its `cat`. The Wukong build stopped with
`BuildLayoutMain wrote no directory for preset "wukongFull"`, and
`build/.buildlayout.log` held the A-E115FB's run.

- **What can go wrong:** an empty answer, a safe stop, is what happened. A
  build can also read the other preset's directory, if the other query
  writes between its sbt and its `cat`. It would then compile against that
  preset's `Const.java` and write into that preset's tree.
- **The sbt lock does not cover it.** The flock wrapper (2026-11-10)
  serialises sbt calls, and the `rm` and the `cat` sit outside it.
- **Workaround:** pass `JOP_CFG_DIR=build/<preset>` (relative to the root);
  `config.mk` then skips the query. Item 214's later concurrent builds did
  that.
- **A fix:** one answer file per query (per preset, or a `mktemp` name),
  with the log alongside. It changes the build system, so it needs a cold
  clone's build and a guard proved red: two queries for different presets
  at once must each read their own directory.
