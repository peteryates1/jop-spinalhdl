# ~~Item 111~~ — checks that cannot fail, and checks that never ran — **CLOSED 2026-09-04**

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 111](../current-status.md#item-111).


> **CORRECTED 2026-09-10 (audit of closed items) — and the failure was this
> item's own subject.** The closing paragraph asserts that *every* guard in
> `.github/scripts/` carries a `DISCIPLINE:` header and a `PROVED RED` line.
> **Four of ten carried neither**: `check-no-legacy-rtl-path.sh`,
> `check-no-intree-jop-path.sh`, `check-sim-xstate.sh` and
> `run-readme-walkthrough.sh` — all written *after* this item closed, so the
> practice decayed on its first use, including on the guard added for the
> [item 146](../current-status.md#item-146) X-state class failure.
>
> Because the six original guards *are* stamped, spot-checking any one of them
> confirmed the class while the newest guards were unproved.
>
> All ten now carry both, every `PROVED RED` line describes a proof actually
> run, and `check-guard-discipline.sh` asserts the class. Proving them red found
> a real defect: `check-no-intree-jop-path.sh` could not see
> `java/apps/X/Y.jop`, the exact path it exists to reject.
>
> Also: this item's *"all six guards in `make check-build`"* is now **nine**.

**NOT a proposal to test the tests.** That was the first reading of this item and
it is wrong — a guard for every guard never bottoms out, and the regress costs
more than the defects it would catch. Tests are proved capable of failing **when
they are written**, by running them red against the unfixed code, and re-proved
when something makes them suspect. That is a judgement, and automating it would
be the nightmare it sounds like.

What this item is about is narrower: **a check whose output cannot distinguish
"I looked and found nothing wrong" from "I did not look".**

**Three things went wrong, and only the first is about the test itself.**

**(a) Guards that could not fail** — 2026-08-30/31, all three caught by hand:

- `check-status-index.sh` reported *"priority list: 0 entries, none closed"* —
  passing because the extraction regex matched nothing.
- `check-console-baud.sh` first asserted a non-zero exit, which the unfixed tree
  also produced (`No rule to make target 'require-baud'`), then a `grep -i baud`
  which matched that very message.
- `GeneratedConstraintsTest` asserted an invariant that was simply wrong.

**(b) Checks that reported success without EXECUTING** — 2026-09-03, four in a
day, and the worse shape because nothing about the output looks wrong:

- The pre-push simulation gate, twice: `sbt -J-Xmx4g` and `sbt --no-colors` are
  CI-only flags this sbt rejects, and the first version read `tail`'s exit
  status through a pipe rather than sbt's. It announced *"rc=0, zero NO DRIVER"*
  for three simulations that never started — `NO DRIVER` was zero because
  nothing had elaborated.
- `quartus_pgm` is not on the interactive PATH, so five retries against a dead
  JTAG chain printed five blanks that read as five clean detections.
- CR line endings: `grep -cE ' ok$'` returned 0 where the answer was 67, i.e.
  "the board failed every test".
- The `grep` wrapper ([item 135](../current-status.md#item-135)).

**(c) A stale artefact, so the check ran against the wrong thing** —
[item 140](../current-status.md#item-140): a linker change that never reached the image, caught only
because the result was *impossible*.

**What actually works, and none of it is recursive.**

1. **Assert a structural invariant, not a tally.** A count is only evidence to
   a reader who already knows what to expect — and `priority list: 1 entries` is
   a perfectly legitimate value, so the count could never have flagged the
   2026-09-03 renumbering on its own. `1..N contiguous with no gaps or repeats`
   needs no expectation: it is true or it is not. That check is now in
   `check-status-index.sh` and catches the exact corruption that prompted it.
2. **Never accept an exit status as evidence.** Assert on content — a test
   tally, a distinctive phrase, a line count. Every one of (b) is this.
3. **Verify against the ARTEFACT, not the build.** `command grep` the emitted
   `.jop`, read the elaborated Verilog, diff the generated constraint file. A
   build that exits 0 has not said the change took effect ([item 140](../current-status.md#item-140)).
4. **Record red-before-green where it is done.** The discipline is human and
   should stay human; what is missing is durability. "Verified red against the
   unfixed code" in a commit message survives; doing it silently does not, and
   six months on nobody can tell which guards were ever seen failing.

**THE FINITE WORK IS DONE, 2026-09-04. The item stays open for the half that
cannot be finished.**

- **All six guards in `make check-build` proved red**, each by injecting the
  defect it exists to catch and confirming it fails AND names the problem:
  `check-status-index` (a `1. 1. **[#140]` renumbering), `check-workflow-sbt-setup`
  (a removed `setup-sbt` step), `check-docs-structure` (an unclosed fence),
  `check-generator-fallbacks` (a `getOrElse("ep4cgx150Serial")`),
  `check-generated-deps` (a dropped `.sdc: $(GEN_STAMP)`), `check-console-baud`
  (a changed guard message). Two of the *test* steps failed first — a `tail`
  swallowed an exit status, and an injection patched a string that did not
  exist, so the guard "passed" against an unmodified file. Both found by reading
  content.
- **The structural invariant** is in `check-status-index.sh`: the priority list
  must be numbered 1..N, contiguous, no repeats. It catches the exact 2026-09-03
  corruption, which the entry count could not — `1 entries` is a legitimate
  value.
- **`sbt testOnly` with a filter matching nothing exits 0** (`No tests to run`),
  measured on 2026-09-04. `formal-verification` and `simulation-tests` now tee
  their output and assert both that the phrase is absent and that a floor of
  tests ran (50 of 134 actual; 200 of ~500). They use `${PIPESTATUS[0]}`, since
  piping through `tee` otherwise reports tee's status and hides an sbt failure.
- **The practices are written down** in
  [docs/testing-discipline.md](../testing-discipline.md), where the next person
  writing a guard will meet them.

**CLOSED 2026-09-04, with the residue moved rather than carried.** What remains
— proving a test red when it is written, re-proving one that becomes suspect —
is a standing practice, and a backlog that carries standing practices stops
being a list of things needing attention and becomes a list of things one ought
to be doing. Those are different documents. The practice now lives in
[docs/testing-discipline.md](../testing-discipline.md), and is echoed at the point
of use: every guard in `.github/scripts/` carries a `DISCIPLINE:` header naming
which practice it follows and a `PROVED RED` line recording the defect it was
demonstrated against, and the four tests written to this pattern
(`ArrayCacheBoundsTest`, `CardTableTest`, `JopCardClearStallSim`,
`jvm/StringLiteral`) say the same in their own headers.

That echo is the durable half of practice 4: a guard whose header states how it
was proved red can be re-proved by the next person without archaeology, and one
that carries no such line is visibly untrusted.
