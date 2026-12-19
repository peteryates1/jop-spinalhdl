# ~~Item 118~~ — a CANCELLED nightly is silent; a failed one is not — **CLOSED 2026-09-04**

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 118](../current-status.md#item-118).


Run `33377819507`, 2026-08-31T09:28Z, `schedule` on `main`: **cancelled** after
1h4m13s.

That is [item 47](../current-status.md#item-47)'s failure mode, which is marked FIXED — the
`concurrency.group` gained `github.event_name` precisely so a push could not
kill a scheduled run. No push of mine landed at 10:32.

**Do not assume the fix regressed.** The cancellation coincides with a 12-core
Quartus fit being killed on this host, so runner contention or a self-hosted
resource limit are at least as likely.

**RESCOPED 2026-09-04. The incident is closed; the silence is the item.**

The cancellation has not recurred — four consecutive successful nightlies since
(09-01, 09-02, 09-03, 09-04), and `readme-walkthrough-long`, the only
schedule-gated job, reached `success` in each of the last five scheduled runs.
So the schedule-only coverage is real and is running, which was the thing worth
establishing.

**Superseded 2026-09-09.** `readme-walkthrough-long` no longer exists — item 147
made step 8 fast enough to run on every push, and it was merged into
`readme-walkthrough`. Worth recording *why* that is an improvement and not just
a tidy-up: being schedule-gated is exactly how item 147 hid. Three days of
pushes gave no signal because the only job that ran step 8 ran at 03:00, so a
failure introduced on 09-06 was invisible to every push until someone read a
nightly. "The schedule-only coverage is real and is running" was true, and still
left a three-day detection gap.

**CORRECTED 2026-09-04.** This item claimed "its failure mode is silence" and
that was too broad: GitHub emails the workflow's owner when a scheduled run
FAILS, so a genuine failure does reach a person. That half of the concern was
wrong.

**But the run this item was filed for did not fail — it was `cancelled`**
(verified: run `33377819507`, `event=schedule`, `conclusion=cancelled`), and a
cancellation produces no failure notification. So the one event that prompted
this item is precisely the case that stays silent, and it sat unnoticed until
someone went looking. In 60 runs the only non-success on the schedule is that
one cancellation; there has never been a scheduled `failure` to test the email
path against.

**Incidental, and worth knowing:** the cron is `0 3 * * *`, but that is when the
run is QUEUED — it then waits for a runner, and the runs land between **07:43
and 09:49**. Nothing depends on the hour today, but do not build anything that
assumes 03:00.

**CLOSED 2026-09-04, as a recorded fact rather than an open task.** Failure is
covered by email; the residue is that a CANCELLED scheduled run notifies nobody.
That has happened once in 60 runs, and [item 47](../current-status.md#item-47) already removed the
mechanism — a push killing a scheduled run — that would have made it systematic.

Nothing here needs attention, and a backlog carrying "we could add a notifier"
stops being a list of things needing attention. The fact is written down; if a
second cancellation ever goes unnoticed, this item is the precedent and reopening
it is the right move.
