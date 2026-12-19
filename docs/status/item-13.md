# Item 13 — ~~`java/apps/Small` `make clean` deletes `HelloWorld.jop`~~ — CLOSED 2026-12-09: clean removes only APP_NAME's products

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 13](../current-status.md#item-13).


**`java/apps/Small` `make clean` deletes `HelloWorld.jop`** — `JOP_OUT`
derives from `APP_NAME`, which defaults to HelloWorld. Cost a sim failure
and nearly a wrong SMP result. Build HelloWorld last, or `rm -rf build`.

**Closed 2026-12-09.**

- **It was every image, not just HelloWorld's.** All Small apps compiled
  into one shared classes/pp tree, in the directory that holds the images,
  and `clean` was `rm -rf $(BUILD_DIR)`. Cleaning any app deleted every app's
  `.jop`.
- **Each app now builds in `BUILD_DIR/work/$(APP_NAME)`.** Image paths are
  unchanged.
- **`clean` removes only that app's files:** its work directory, its `.jop`,
  and the `.txt`, `.link.txt` and `.stats.txt` JOPizer writes beside it.
- **`clean-all` removes everything,** and `java/Makefile`'s `clean` uses it.
- **Plain `make clean` still cleans HelloWorld,** because that is what plain
  `make` builds.
- **Left open:** `java/apps/JvmTests` and `JbeBench` have the same
  shared-directory `clean`.

Guard: `.github/scripts/check-app-clean.sh`, in `make check-build`. It runs
the real Makefile against a scratch build tree with two apps planted. It
requires that cleaning one leaves the other, and that `clean-all` empties the
directory. Proved red on HEAD: either `clean` deleted all 12 planted files,
and there was no `clean-all`.
