# Item 116 — ~~`current-status.md` is 491 KB and cannot be read~~ — DONE 2026-08-31

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 116](../current-status.md#item-116).


> **CORRECTED 2026-09-10 (audit of closed items).** The consistency guards hold;
> **nothing guards size**, and the split has decayed. The file is back to
> **7,078 lines / 376 KB** from the 4,828 recorded here. The operating rule was
> that sections ≥100 lines move to `docs/status/item-N.md`; six now violate it
> in-file — item 141 (**717 lines**), 131 (232), 136 (226), 128 (155), 129
> (108), 111 (103). Item 141 alone is larger than any of the 18 journals that
> were split out.

9,200 lines. It is the file every session is told to read first.

As of 2026-08-31 `make check-build` keeps it CONSISTENT — every item anchored,
no duplicate anchors, every `#item-N` link resolving, no closed item in the
priority list. None of that makes it usable. The 2026-08-30 review had to be
told not to open it whole, and its own agent worked by `grep` and line ranges.

**Done 2026-08-31: split, plus navigation.** The 18 items whose sections ran to
100 lines or more — 5,046 lines, 58 % of all item text — moved to
`docs/status/item-<N>.md`. Each keeps its heading, its anchor, its opening
summary and its gotchas here, and gains a `Full journal →` link. 9,671 lines to
4,828.

**The anchors deliberately did NOT move.** Every `#item-N` reference in the repo
and in commit messages still resolves against this file, so the split is
invisible to everything that cites it.

**Verified byte-identical**, not eyeballed: each journal was diffed against the
original span, 18 of 18 exact. That mattered — the first attempt bounded each
item from its heading to the NEXT heading, which swallowed the following item's
`<a id=>` line and silently unanchored 18 items. `check-status-index.sh` caught
it immediately, which is why the restructuring was safe to attempt at all: the
guards landed first, on 2026-08-31, and this was the first real use of them.

A navigation header now says which of the three sections answers which question,
and the guard was extended to assert every journal is present and linked.
