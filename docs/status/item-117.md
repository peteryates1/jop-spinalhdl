# Item 117 — ~~nothing prevents a preset that no flow selects~~ — CLOSED 2026-12-09: a test requires a flow or a listed row for every preset

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 117](../current-status.md#item-117).


Seven presets are reachable only by typing their names — recorded in
`docs/measurement-presets.md` on 2026-08-31, with the finding that all seven
carry real published results and none has EVER been referenced by a Makefile or
CI job.

Documenting them does not stop an eighth. A test could assert that every name
`resolveBase` accepts is either referenced by a flow or listed as a measurement
vehicle, which would make the choice explicit at the moment a preset is added
rather than discovered by an audit months later.

**Closed 2026-12-09** (agent, then merged).

- `jop.config.PresetSelectionTest` reads every name `resolveBase` accepts.
  Each must be named by a flow -- a Makefile, a `.mk`, `ci.yml`, a CI guard
  script, or a script under `fpga/scripts` or `tools/`; comment lines do not
  count -- or appear in a table row of `docs/measurement-presets.md`. A listed
  preset must still exist and must not be selected by a flow. Adding a preset
  is now an explicit choice: wire it in, or write its row.
- **The audit found 23 unselected presets, not 7.** Five were named only in
  Makefile comments (e.g. "CFG=colorlightDbI5Eth on each of the above"). They
  are in a second table, "Presets driven by hand" -- board variants built with
  `CFG=`, debug-isolation builds, `minimum`/`ep4ce6Sdram` (sizing),
  `wukongSdrSmpSim` (simulation) -- each saying how it is driven.
- **Proved red** on ce37f84b (23 named), and with the table in place by four
  scratch edits, each failing its own case: a new unselected preset, a removed
  flow reference, a listed preset written into a Makefile, and a row for a
  preset that does not exist.
- **First merged run, red in the lead's tree:** it read the A-E115FB's
  generated DDR2 IP Tcl (gitignored, present only where that IP was built),
  whose prose says "minimum", as a flow selecting the `minimum` preset. The
  test now scans only source -- `git ls-files --cached --others
  --exclude-standard` -- so a new, uncommitted Makefile still counts and build
  output never does (fde3424c).

Guard: `spinalhdl/src/test/scala/jop/config/PresetSelectionTest.scala`
