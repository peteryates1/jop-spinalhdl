# Item 108 — ~~README's 16-core claim rests on figures README itself withdrew~~ — CLOSED 2026-10-13: the claim is gone

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 108](../current-status.md#item-108).


> **CLOSED 2026-10-13, in the docs review.** `README.md` now states the
> validated ceiling — 1, 4, 8 and 12 cores at 60, 60, 50 and 36 MHz — and that 16
> does not fit (182,501 of 149,760 LE). `qmtech-ep4cgx150-board.md` had the same
> claim as a "16 cores, Working" table and a "16 (verified)" comparison row; both
> are replaced. `implementation-notes.md`'s line is corrected, and
> `ihlu-design-analysis.md` and `smp-performance-analysis.md` carry a dated note
> that their 16-core figures are unsupported. **No guard**: nothing stops a doc
> claiming a core count again.

`README.md` advertises SMP "up to 16-core" on the EP4CGX150 in four places.
The supporting figure — 86 % LE, +1.8 ns slack at 80 MHz — appears undated in
`implementation-notes.md:155`, `ihlu-design-analysis.md` and
`smp-performance-analysis.md`.

Two things undercut it. `README.md:463` explicitly drops SMP resource figures as
undated — *"they have been dropped rather than left undated"* — while keeping
the headline that depends on them. And `JopCluster.scala:59`'s
`require(cpuCnt <= 16)` is an ARCHITECTURAL ceiling from a 4-bit `rootSel`
field, not a fit result; the docs read it as a fit guarantee.

Note the validated ceiling is 12 (and 12 needs `mcache=14/5` to route at all —
see item 34). 16 has never been built successfully: it was measured at 182,501
of 149,760 LE.
