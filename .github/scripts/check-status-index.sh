#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
#
# DISCIPLINE: docs/testing-discipline.md — "assert the invariant, not the tally".
# PROVED RED 2026-09-04 by a "1. 1. **[#140]" renumbering — the entry COUNT could not catch it, because 1 is a legitimate value.
# PROVED RED 2026-10-13 (check 7) against the status file as it stood before
#   that day's review (fcdaafd): 53 items unindexed in §2, 25 under its Open
#   that §1 does not list, 22 in §1 not under Open. And by three edits to the
#   current file, each named: an Open entry deleted (167), an entry duplicated
#   into Closed (165), item 139's heading struck while it stayed under Records.
# PROVED RED 2026-09-10 (check 6) by closing item 150 with no `Guard:` line:
#   FAIL closed item(s) that name neither a guard nor its absence: 150
# Green again with either a `Guard:` line or `**No guard.**`. Note two other
# checks fired first on the way there -- closing an item leaves it in the
# priority list, and deleting that entry breaks 1..N contiguity -- so the red
# proof had to close the LAST item to isolate check 6. A guard set that
# interlocks is good; it also means proving one check red takes care.
# FLAKY until 2026-11-03 (check 6): it piped each closed item's body into
#   grep -q under pipefail, and a long body lost the race to SIGPIPE -- item
#   173 was reported ungoverned in 2 of 30 runs, first in a cold clone. Now
#   a here-string: 0 failures in 200 runs, and still red on item 173 with
#   its Guard: lines removed.
# REWORKED 2026-12-19 (item 155): closed and record items' detail lives in
#   docs/status/item-N.md, and the status file keeps §1, the §2 index, the
#   OPEN items' detail and the history sections. Their anchors moved onto
#   their §2 lines, so every `current-status.md#item-N` link still lands on
#   the item. Checks 4c-4e and 6b are new; 1, 4, 6 and 7 read a moved item's
#   heading from its journal. PROVED RED on the file before the move:
#   183 closed/record items' detail in the file and 42 sections over 100 lines.
# If you change this guard, re-prove it: a guard that cannot fail is worse
# than none, because it gets quoted as evidence.
#
# REGRESSION TEST: docs/current-status.md's cross-references must resolve.
#
# That file is the project's backlog and the first thing read each session. It
# carries three indexes -- a priority list, a summary, and the item sections
# themselves -- and on 2026-08-30 all three disagreed with each other and with
# the tree:
#
#   * anchors existed for items 1-59 only, so 36 numbers were LINKED BUT
#     UNANCHORED, from docs/ and README.md alike. GitHub's fallback slug is the
#     full heading text, so none of those links resolved.
#   * a pasted block defined <a id="item-46"> and <a id="item-47"> a SECOND
#     time. Renderers bind the first, so the duplicate Item 46 -- which
#     contradicted the bound one -- was unreachable.
#   * `see [item 60a](#item-60)` named an item that does not exist.
#
# None of that is visible while writing: a broken anchor renders as ordinary
# text and a duplicate renders as a heading. Only a reader following the link
# finds out.
#
# Usage: .github/scripts/check-status-index.sh
set -uo pipefail

cd "$(dirname "$0")/../.." || exit 2
f=docs/current-status.md
[ -f "$f" ] || { echo "  SKIP ($f not present)"; exit 0; }
fail=0

# §2's entries, per sub-heading. An entry's OWN item is the link that opens it:
# `- **[N](#item-N)**` for an open item, `- <a id="item-N"></a>**[N](status/item-N.md)**`
# for a closed or record one (struck forms `- ~~**[N](...)**~~` too). Links
# further along the line are references. Used by checks 1 and 7.
s2_ids() {   # $1 = the §2 sub-heading that starts the list
  sed -n '/^## 2\. All items/,/^## 3\. Item detail/p' "$f" \
    | awk -v h="$1" 'index($0, "### ") == 1 { on = (index($0, h) == 1); next } on' \
    | grep -oE '^- (~~)?(<a id="item-[0-9]+[a-z]?"></a>)?(~~)?\*\*\[[0-9]+[a-z]?\]\((#item-|status/item-)' \
    | grep -oE '\[[0-9]+[a-z]?\]' | tr -d '[]' || true
}
# A moved item's heading is its journal's first line; an open item's is its
# `### Item N` heading here. Checks 4, 6 and 7 read it through this.
heading_of() {
  local h
  h=$(grep -m1 -E "^### (~~)?Item $1(~~)? " "$f")
  if [ -z "$h" ] && [ -f "docs/status/item-$1.md" ]; then h=$(head -n 1 "docs/status/item-$1.md"); fi
  printf '%s' "$h"
}

# 1. Every item section must have an anchor.
# Sorted as STRINGS, because comm compares lexicographically and a numeric
# sort makes it emit "input is not in sorted order" and give wrong answers.
# [0-9]+[a-z]? because item 78b exists -- and went unanchored and unlinked for
# days precisely because a plain-integer pattern could not see it.
# BOTH HEADING FORMS. A closed item is written `### ~~Item 140~~ — ...`, and a
# pattern anchored on "^### Item" cannot see it. Eight items already use the
# struck form, so every check below was blind to them -- which is how a NEW
# item took the number 140 while the old item 140 sat five thousand lines away
# in struck form, and how the scan for "the highest item number" under-reported
# and produced the collision.
section_nums() {
  grep -oE '^### (~~)?Item [0-9]+[a-z]?' "$1" | grep -oE '[0-9]+[a-z]?$'
}
sections=$(section_nums "$f" | sort -u)
anchors=$(grep -oE '<a id="item-[0-9]+[a-z]?"' "$f" | grep -oE '[0-9]+[a-z]?' | sort -u)
# Every item §2 indexes, too: a moved item's anchor is on its §2 line.
s2_every=$( { s2_ids "### Open"; s2_ids "### Closed"; s2_ids "### Records"; } | sort -u)
missing=$(comm -23 <(printf '%s\n%s\n' "$sections" "$s2_every" | grep -v '^$' | sort -u) <(echo "$anchors") | sort -n | tr '\n' ' ')
if [ -n "${missing// /}" ]; then
  echo "  FAIL item sections with no anchor: $missing"
  fail=1
fi

# 2. No anchor may be defined twice -- renderers bind the first and the second
#    becomes unreachable, which is how a contradiction hid in plain sight.
# [0-9]+[a-z]? here too: check 1 handles 78b deliberately and this did not, so
# a duplicated `item-78b` anchor would have passed.
dupes=$(grep -oE '<a id="item-[0-9]+[a-z]?"' "$f" | sort | uniq -d | grep -oE '[0-9]+[a-z]?' | tr '\n' ' ')
# A DUPLICATE SECTION HEADING IS THE OTHER HALF, and it is the one that bit.
# `sections` above is `sort -u`, so two `### Item 142` headings collapse to one
# and compare equal to a single anchor -- invisible. Count them unsorted.
dupe_sections=$(section_nums "$f" | sort | uniq -d | tr '\n' ' ')
if [ -n "${dupe_sections// /}" ]; then
  echo "  FAIL item numbers used by more than one section: $dupe_sections"
  echo "       links bind to the first; the second is unreachable"
  fail=1
fi
if [ -n "${dupes// /}" ]; then
  echo "  FAIL anchors defined more than once: $dupes"
  fail=1
fi

# 3. Every #item-N link in the repo must resolve to an anchor that exists.
linked=$(grep -rhoE '#item-[0-9]+' --include='*.md' . | grep -oE '[0-9]+' | sort -u)
dangling=$(comm -23 <(echo "$linked") <(echo "$anchors") | sort -n | tr '\n' ' ')
if [ -n "${dangling// /}" ]; then
  echo "  FAIL links to items with no anchor: $dangling"
  fail=1
fi
# 3b. In a journal under docs/status/, `(#item-N)` points at the JOURNAL, where
#     no such anchor exists -- it must be `(../current-status.md#item-N)`.
#     Check 3 cannot see this: it matches the fragment, not the file.
bare=$(grep -lE '\]\(#item-[0-9]' docs/status/*.md 2>/dev/null | tr '\n' ' ')
if [ -n "${bare// /}" ]; then
  echo "  FAIL journals with a bare (#item-N) link (write ../current-status.md#item-N): $bare"
  fail=1
fi

if [ "$fail" -ne 0 ]; then
  cat <<'EOF'

A cross-reference in the backlog does not resolve. Anchors are <a id="item-N">
immediately before the corresponding `### Item N` heading; a link that has no
anchor silently renders as plain text on GitHub.
EOF
  exit 1
fi

# 4. Section 1 declares itself the ground truth for what is open, so nothing it
#    lists may have a struck (closed) heading.
#
#    THE CONVERSE IS NOT CHECKED, deliberately. This comment used to promise
#    "and nothing open may be missing from it", which was never implemented and
#    cannot be: an un-struck heading is not the same as an open task. The
#    document holds three kinds of item -- open defects, closed defects
#    (struck), and RECORDS of completed work written up as items ("the last
#    in-tree board", "701 lines to 195"). 27 un-struck sections are records, so
#    a mechanical "un-struck implies listed" rule would fail on all of them.
#    Completeness of the list is a human judgement; what is mechanised here is
#    the half that is decidable. Original wording continued: nothing open may be missing
#    from it. The first half is what actually rotted: items 9, 10, 50, 57, 59,
#    60 and 61 sat in the priority list for days after closing.
# 4b. THE LIST'S OWN NUMBERING MUST BE 1..N, CONTIGUOUS AND UNIQUE.
#
#    Because a COUNT is not evidence. On 2026-09-03 a botched renumbering turned
#    68 entries into "1. 1. **[#136]..." -- the doubled prefix failed the
#    extraction regex, so the guard reported `priority list: 1 entries` and
#    exited 0. That was caught only because a human knew it should be ~68.
#
#    But 1 IS a legitimate value: one open item would be excellent news, not a
#    defect. A count only means something to a reader who already has an
#    expectation, which is exactly the guarantee a check should not depend on.
#    The numbering, by contrast, is checkable with no expectation at all --
#    1..N with no gaps and no repeats is either true or it is not. That is what
#    would have caught the botched edit on its own. Status item 111.
seq_raw=$(sed -n '/^## 1\. Outstanding now/,/^## 2\./p' "$f" \
          | grep -oE '^[0-9]+\. \*\*\[#' | grep -oE '^[0-9]+')
#    Only the FIRST mismatch is reported: one bad entry makes every later one
#    disagree too, and 67 cascade lines bury the one that matters.
expected=1
first_bad=""
for n in $seq_raw; do
  if [ "$n" -ne "$expected" ]; then first_bad="$n (expected $expected)"; break; fi
  expected=$((expected + 1))
done
if [ -n "$first_bad" ]; then
  echo "  FAIL priority list numbering is not 1..N contiguous: first bad entry $first_bad"
  echo "       a renumbering went wrong; the entry COUNT alone would not show this"
  exit 1
fi

listed=$(sed -n '/^## 1\. Outstanding now/,/^## 2\./p' "$f" \
         | grep -oE '^[0-9]+\. \*\*\[#[0-9]+\]' \
         | grep -oE '#[0-9]+' | tr -d '#' | sort -u)
stale=""
for n in $listed; do
  # BOTH HEADING FORMS, for the same reason section_nums() takes both. This
  # check is the ONE that looks for `~~`, and it was anchored on "^### Item",
  # which a struck heading never matches -- so `h` came back EMPTY for every
  # closed item and the case below could not fire. The check existed to catch
  # closed items left in the priority list and was blind to all of them.
  # Found 2026-09-11 when item 132 closed: struck, still listed, still "none
  # closed". The header above already names this trap; the fix had been applied
  # to section_nums() and not here.
  h=$(heading_of "$n")
  case "$h" in *'~~'*) stale="$stale $n";; esac
done
if [ -n "${stale// /}" ]; then
  echo "  FAIL closed items still in the priority list:$stale"
  echo "       section 1 says it is the ground truth for what is OPEN"
  exit 1
fi

# 4c-4e. ONLY OPEN ITEMS' DETAIL LIVES HERE, AND NO SECTION OUTGROWS 100 LINES.
#
# Item 155. Item 116 split the file from 9,671 lines to 4,828 and made a rule --
# a section of 100 lines or more moves to docs/status/item-N.md -- that lived
# only in item 116's text. By 2026-12-19 the file was 17,920 lines: 183 closed
# and record items held 15,799 of them, and 42 sections broke the rule. Every
# check here was about CONSISTENCY; nothing was about size, so nothing fired.
#
#   c. every item listed in §1 has its section here;
#   d. every item section here is listed in §1 -- closing an item moves its
#      section to docs/status/item-N.md and its anchor onto its §2 line;
#   e. no section here (anchor to the next item, category or ## heading) is
#      100 lines or more -- the rest goes to the item's journal.
SECTION_MAX=100
no_detail=$(comm -23 <(echo "$listed" | sort) <(echo "$sections") | sort -n | tr '\n' ' ')
not_open=$(comm -13 <(echo "$listed" | sort) <(echo "$sections") | sort -n | tr '\n' ' ')
long=$(awk -v max="$SECTION_MAX" '
  function done_() { if (n != "" && NR - start >= max) printf "%s(%d) ", n, NR - start; n = "" }
  /^<a id="item-[0-9]+[a-z]?"><\/a>$/ { done_(); match($0, /item-[0-9]+[a-z]?/); n = substr($0, RSTART + 5, RLENGTH - 5); start = NR; next }
  /^## / || (/^### / && !/^### (~~)?Item / && !/^### Gotcha/) { done_() }
  END { NR++; done_() }
' "$f")
if [ -n "${no_detail// /}" ] || [ -n "${not_open// /}" ] || [ -n "${long// /}" ]; then
  [ -n "${no_detail// /}" ] && echo "  FAIL §1 lists items with no section here: $no_detail"
  [ -n "${not_open// /}" ] && echo "  FAIL closed or record items whose detail is still here (move it to docs/status/item-N.md): $not_open"
  [ -n "${long// /}" ] && echo "  FAIL sections of $SECTION_MAX lines or more (keep a summary, move the rest to docs/status/item-N.md): $long"
  exit 1
fi

# 5. INERT BY DESIGN. The navigation table used to say "57 entries" against an
#    actual 65, having been correct when written. The fix was not to check the
#    number harder -- it was to DELETE it: the entries are listed immediately
#    below, so restating how many can only ever be redundant or wrong.
#
#    This check remains for the case where someone reinstates a count, because
#    that is a likely and easy thing to do. It does nothing while none is
#    present. Prefer no number. See docs/testing-discipline.md.
nav_n=$(grep -oE '\[§1 Outstanding now\][^|]*— [0-9]+ entries' "$f" | grep -oE '[0-9]+ entries' | grep -oE '[0-9]+')
real_n=$(echo "$listed" | wc -w)
if [ -n "$nav_n" ] && [ "$nav_n" != "$real_n" ]; then
  echo "  FAIL the 'how to read' table says $nav_n entries; section 1 has $real_n"
  exit 1
fi

echo "  status index: $(echo "$sections" | wc -w) items, all anchored, no duplicates, all links resolve"
echo "  priority list: $(echo "$listed" | wc -w) entries, none closed"

# ---------------------------------------------------------------------------
# Journals split out under docs/status/ must stay reachable and complete.
#
# Item 116: current-status.md was 491 KB / 9,671 lines and could not be read --
# the 2026-08-30 review had to be told not to open it whole. The 18 largest
# journals moved to docs/status/item-<N>.md, leaving a summary and a link.
#
# The anchors stay in current-status.md, so every existing `#item-N` reference
# in the repo still resolves; that is checked above. What is checked here is
# that the split did not strand anything: a journal nothing links to is lost,
# and a link with no journal is worse.
# ---------------------------------------------------------------------------
if [ -d docs/status ]; then
  jfail=0
  for j in docs/status/item-*.md; do
    [ -e "$j" ] || continue
    b=$(basename "$j")
    grep -qF "status/$b" "$f" || { echo "  FAIL $j is not linked from $f"; jfail=1; }
  done
  while IFS= read -r target; do
    [ -f "docs/$target" ] || { echo "  FAIL $f links to docs/$target, which does not exist"; jfail=1; }
  done < <(grep -oE 'status/item-[0-9a-z]+\.md' "$f" | sort -u)
  # 6b. A closed or record entry in §2 opens with its journal: that is where
  #     its detail lives now (item 155).
  # Read once; a here-string, not `sed | grep -q` -- see check 6 for the
  # SIGPIPE race that pipe loses under pipefail (it did, here, at first).
  s2_text=$(sed -n '/^## 2\. All items/,/^## 3\. Item detail/p' "$f")
  for n in $( { s2_ids "### Closed"; s2_ids "### Records"; } ); do
    grep -qE "^- (~~)?<a id=\"item-$n\"></a>(~~)?\*\*\[$n\]\(status/item-$n\.md\)" <<<"$s2_text" \
      || { echo "  FAIL §2's entry for item $n does not open with its anchor and status/item-$n.md"; jfail=1; }
  done
  [ "$jfail" -ne 0 ] && exit 1
  echo "  journals: $(ls docs/status/item-*.md 2>/dev/null | wc -l) split out, all linked, all present"
fi

# ---------------------------------------------------------------------------
# 6. A CLOSED ITEM MUST NAME WHAT KEEPS IT TRUE.
#
# On 2026-09-10 six agents audited all 59 closed items. Eleven carried claims
# that had become false, and the pattern was always the same: a class-level
# statement -- "every sim now does X", "all boards Y", "Z is now the default" --
# that was true when written, with nothing keeping it true.
#
#   item 57  "every board build now reads generated constraints"
#            -> nine Vivado targets read tracked .xdc, two of those lines
#               predating the item by five days. FALSE WHEN WRITTEN.
#   item 111 "every guard carries DISCIPLINE: and PROVED RED"
#            -> four of ten carried neither, all written after it closed.
#   item 146 "--x-initial 0 is now the default via JopSimDefaults"
#            -> false for 64 of ~100 sims; three earlier items had each fixed
#               ONE sim and the summary read as a class closure.
#
# Closing every instance is not closing the class. Only a guard closes a class.
#
# So: a closed item numbered >= 149 must either name a guard -- any path under
# .github/scripts/, spinalhdl/src/test/ or java/apps/ -- on a `Guard:` line, or
# say `**No guard.**` outright. Saying it has none is a fine answer; not
# saying is what produced the eleven.
#
# THE THRESHOLD IS DELIBERATE. Retrofitting 59 closed items would mean writing
# 59 lines in one sitting, which is how a practice becomes a formality. 149 is
# where the rule started.
#
# BOTH HEADING FORMS, for the reason in check 1 -- and note the audit's own
# screen missed the eight `### ~~Item N~~` items on the first pass, which is
# the same blind spot that produced a duplicate item 140.
# ---------------------------------------------------------------------------
FIRST_GUARDED_ITEM=149
ungoverned=""
while IFS= read -r n; do
  [ "$n" -ge "$FIRST_GUARDED_ITEM" ] 2>/dev/null || continue
  body=$(awk -v want="$n" '
    /^### (~~Item [0-9]+[a-z]?~~|Item [0-9]+[a-z]? )/ {
      if (seen) exit
      hn = $0; gsub(/[^0-9]/, " ", hn); split(hn, a, " ")
      for (i in a) if (a[i] == want) { seen = 1 }
      if (seen) { print; next }
    }
    seen { print }
  ' "$f")
  [ -n "$body" ] || body=$(cat "docs/status/item-$n.md" 2>/dev/null)
  # A here-string, NOT `printf | grep -q`: under pipefail, grep -q exits at its
  # first match and printf, still writing a long body, dies of SIGPIPE -- so
  # the pipeline failed and a governed item was reported ungoverned. Item
  # 173's 40 KB body did that in 2 of 30 runs on 2026-11-03.
  grep -qE '(^|[^A-Za-z])Guard:|\*\*No guard\.\*\*' <<<"$body" && continue
  ungoverned="$ungoverned $n"
done < <( { grep -hoE '^### (~~Item [0-9]+~~|Item [0-9]+ ).*~~.*(DONE|FIXED|CLOSED|COMPLETE|RESOLVED|WITHDRAWN|MERGED)' "$f"
            for j in docs/status/item-*.md; do head -n 1 "$j"; done \
              | grep -oE '^# (~~Item [0-9]+~~|Item [0-9]+ ).*~~.*(DONE|FIXED|CLOSED|COMPLETE|RESOLVED|WITHDRAWN|MERGED)'; } \
         | grep -oE 'Item [0-9]+' | grep -oE '[0-9]+' | sort -un)

if [ -n "$ungoverned" ]; then
  echo "  FAIL closed item(s) that name neither a guard nor its absence:$ungoverned"
  echo "       A class-level claim with nothing asserting it decays silently --"
  echo "       eleven did, found 2026-09-10. Add a line to each item:"
  echo "           Guard: .github/scripts/check-something.sh"
  echo "       or, if there genuinely is none, say so: **No guard.**"
  exit 1
fi
echo "  closed items from $FIRST_GUARDED_ITEM up all name a guard or its absence"

# ---------------------------------------------------------------------------
# 7. SECTION 2 INDEXES EVERY ITEM ONCE, AND ITS OPEN LIST IS SECTION 1.
#
# §2 calls itself the scannable index, and nothing above reads it. On
# 2026-10-13 it listed 112 of 164 items, filed closed items under "Open" (68,
# 146-148, 151, 157, 158, 166) and open ones under "Closed" (52, 53, 159), and
# three struck entries still said "(OPEN)". Every item filed or closed without
# touching §2 had made it a little less true.
#
#   a. every item section has exactly one §2 entry, and no entry names an item
#      that does not exist;
#   b. the Open list is exactly the §1 set -- §1 is the ground truth for open;
#   c. an item whose heading is struck is not filed under "Records".
#
# An entry's OWN item is the link that opens it, `- **[N](#item-N)**` or
# `- ~~**[N](#item-N)**~~`; links further along the line are references.
# ---------------------------------------------------------------------------
s2_open=$(s2_ids "### Open" | sort)
s2_closed=$(s2_ids "### Closed" | sort)
s2_records=$(s2_ids "### Records" | sort)
s2_all=$(printf '%s\n%s\n%s\n' "$s2_open" "$s2_closed" "$s2_records" | grep -v '^$' | sort)
s2fail=0
twice=$(echo "$s2_all" | uniq -d | sort -n | tr '\n' ' ')
# An item exists if it has a section here or a journal under docs/status/.
journals=$(ls docs/status/item-*.md 2>/dev/null | grep -oE 'item-[0-9]+[a-z]?\.md' | grep -oE '[0-9]+[a-z]?' | sort -u)
items=$(printf '%s\n%s\n' "$sections" "$journals" | grep -v '^$' | sort -u)
unindexed=$(comm -23 <(echo "$items") <(echo "$s2_all" | sort -u) | sort -n | tr '\n' ' ')
phantom=$(comm -13 <(echo "$items") <(echo "$s2_all" | sort -u) | sort -n | tr '\n' ' ')
open_not_s1=$(comm -23 <(echo "$s2_open") <(echo "$listed" | sort) | sort -n | tr '\n' ' ')
s1_not_open=$(comm -13 <(echo "$s2_open") <(echo "$listed" | sort) | sort -n | tr '\n' ' ')
struck_records=""
for n in $s2_records; do
  h=$(heading_of "$n")
  case "$h" in *'~~'*) struck_records="$struck_records $n";; esac
done
[ -n "${twice// /}" ]       && { echo "  FAIL §2 lists these items more than once: $twice"; s2fail=1; }
[ -n "${unindexed// /}" ]   && { echo "  FAIL §2 does not list these items: $unindexed"; s2fail=1; }
[ -n "${phantom// /}" ]     && { echo "  FAIL §2 lists items that have no section: $phantom"; s2fail=1; }
[ -n "${open_not_s1// /}" ] && { echo "  FAIL §2 Open lists items §1 does not: $open_not_s1"; s2fail=1; }
[ -n "${s1_not_open// /}" ] && { echo "  FAIL §1 lists items §2 does not file under Open: $s1_not_open"; s2fail=1; }
[ -n "${struck_records// /}" ] && { echo "  FAIL closed (struck) items filed under Records:$struck_records"; s2fail=1; }
if [ "$s2fail" -ne 0 ]; then
  echo "       Filing an item: a §1 line and a §2 Open entry. Closing one: strike"
  echo "       the heading, drop the §1 line, move the §2 entry to Closed with the"
  echo "       anchor on it, and move the section to docs/status/item-N.md."
  exit 1
fi
echo "  §2: $(echo "$s2_all" | wc -l) items indexed once each; Open matches §1 ($(echo "$s2_open" | grep -c .))"
