# Item 155 — ~~the status file grew back, and nothing guards size~~ — CLOSED 2026-12-19: only open items' detail lives in the status file, and a guard holds it there

Moved out of `docs/current-status.md` on 2026-12-19 (this item): its entry in the index is [item 155](../current-status.md#item-155).

> **CLOSED 2026-12-19.** The file had reached **17,920 lines**: 334 of index,
> 1,147 of the 26 open items' detail, 634 of history sections -- and **15,799**
> of the detail of 183 closed and record items. 42 sections broke item 116's
> 100-line rule; item 133 alone was 2,243 lines.
>
> Every closed and record item's section moved to `docs/status/item-N.md` (the
> 18 that already had a journal took their in-file summary in at the top), and
> its anchor moved onto its §2 line with a link to the journal, so all 93
> `current-status.md#item-N` links from 35 files still land on the item. Links
> inside moved text were rewritten for the new directory (`(#item-N)` ->
> `(../current-status.md#item-N)`, other relative paths prefixed `../`); the
> relative links that resolve are the same before and after. Every non-blank
> line of the old file and journals is present after the move, compared with
> link targets masked -- the only differences are the §2 lines, the moved
> anchors and the 18 journal titles that duplicated their in-file headings.
> Items 41 and 178, open and at 126 and 101 lines, keep a current-state summary
> and moved their story to journals. The file is now about 1,900 lines.
>
> The move also found **7 journals with `(#item-N)` links that pointed at the
> journal itself** (items 1, 51, 56, 57, 60, 66, 100 -- written when the text
> was still in the status file), and an anchor for item 61 a thousand lines
> from its heading.
>
> Guard: `.github/scripts/check-status-index.sh` (in `make check-build`) --
> 4c every §1 item has its section here; 4d no closed or record item does;
> 4e no section here is 100 lines or more; 3b no journal has a bare
> `(#item-N)` link; 6b every closed/record §2 entry opens with its anchor and
> journal link; checks 6 and 7 read a moved item's heading from its journal.
> Proved red before the move (183 items' detail in the file, 42 long sections,
> 7 journals' bare links) and after it, by edits each named: a journal's
> `Guard:` removed (208), a §2 entry pointing back at `#item-8`, a record's
> journal heading struck (44).

> **2026-10-13: 11,267 lines, and 16 sections over the 100-line threshold** —
> item 133 alone is 2,242 lines in-file, item 141 724. Measured after the docs
> review that rebuilt §2 to index every item (11,132 lines before it).

[Item 116](../current-status.md#item-116) split `current-status.md` from 9,671 lines to 4,828 and
established the rule that sections ≥100 lines move to `docs/status/item-N.md`.
It is **7,475 lines** now, and seven sections break the rule in-file:

| item | lines |
|---|---|
| 141 | **717** |
| 131 | 240 |
| 136 | 234 |
| 128 | 162 |
| 111 | 122 |
| 149 | 108 |
| 129 | 108 |

Item 141 alone is larger than any of the 18 journals that were split out.

**Why it decayed:** `check-status-index.sh` asserts anchors, links, the priority
list and journal presence — every *consistency* property — and nothing about
size. The rule lived only in the item that created it.

**Guard to write:** no `### Item N` section may exceed the threshold without a
`docs/status/item-N.md` link. That is mechanical and would have prevented all
seven. Note this session added to the file repeatedly while the rule was
already broken.
