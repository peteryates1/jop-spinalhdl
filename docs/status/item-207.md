# Item 207 — ~~CI runs no test in `jop.net` or `jop.setup`~~ — CLOSED 2026-12-10: both are in the unit job's filter, and a guard names any package that is not

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 207](../current-status.md#item-207).


**Found and closed 2026-12-10**, from [item 204](../current-status.md#item-204)'s full local
`sbt test` (1,202 passed, 16 failed).

- **What failed.** `EthDriverTest`, `NetStackTest` and `TcpHostTest` compile
  `java/net/src` against a stub `Const` (`JavaNetStack.scala`). Since
  e79caf5d (2026-12-08, items 121/122) `EthDriver` reads
  `Const.HAS_ETHERNET`, which the stub did not define, so all three suites
  failed at javac: 16 tests.
- **Why nothing saw it.** CI runs ScalaTest only through `testOnly <pkg>.*`
  filters, and `jop.net` and `jop.setup` were in none. The unit job's floor
  (`MIN_TESTS`) cannot notice a missing package: the others keep the count
  above it. `jop.system` and `jop.utils` stay out on purpose (they load
  gitignored Java images; the system sims run as `runMain` steps).
- **Fix.** The stub defines `HAS_ETHERNET = true`; `jop.net.*` and
  `jop.setup.*` join the unit job's filter (31 tests, all passing, reading
  only tracked files).

Guard: `.github/scripts/check-test-packages.sh`, in `make check-build`: every
package under `spinalhdl/src/test/scala/jop/` with a suite must be in a CI
`testOnly` filter or excluded by name with a reason. Red against HEAD's
`ci.yml` (named `jop.net` and `jop.setup`) and with `jop.io.*` removed.
