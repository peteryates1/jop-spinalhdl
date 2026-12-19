# Item 114 — ~~hardware evidence is discarded after every run~~ — WITHDRAWN 2026-08-31, it never was

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 114](../current-status.md#item-114).


> **This item was wrong, and filing it was a failure of the same kind it
> described.** `hw_verify.py` writes the full console text for EVERY run, pass
> or fail, to `<config>/hw_verify.run<N>.txt`, under a comment reading *"Keep
> the console text for EVERY run, pass or fail. A bare PASS with nothing behind
> it is not evidence, and this is the only record that the board actually said
> what the verdict claims."*
>
> The 8-core run of 2026-08-31 has `hw_verify.run1.txt`, 3,350 bytes, containing
> `SmpGcTest: cores 8, publishers 7`, `minors 10 verified 192 errors 0` and
> `SMPGC OK` — the exact lines this item claimed were thrown away.
>
> **How it was got wrong:** I looked at `hw_verify.log`, which is deliberately a
> one-line-per-run INDEX, saw 131 bytes, and concluded the evidence was gone
> without checking whether anything else had been written beside it. Then I
> reprogrammed the board and re-downloaded by hand to "recover" a transcript
> that was already on disk.
>
> The lesson is the one this whole review keeps producing: an absence observed
> in one file is not an absence. It is the same shape as reading a decoy
> `dram_pll.vhd` ([item 101](../current-status.md#item-101)) and as the two documents deferring to
> each other about a voltage neither had measured ([item 103](../current-status.md#item-103)).
>
> **What survives** is a much smaller point: `hw_verify.log` does not say that
> the transcripts exist or where they are, so a reader lands where I landed. One
> line in the summary naming the transcript file would close that.

`hw_verify.py` writes a 131-byte summary line and throws the board transcript
away:

```
2026-08-31T09:05:29 ep4cgx150Smp SmpGcTest run=1/1 expect='SMPGC OK'
ok=0 fail=0 exit=True crash=0 timing=MET PASS
```

The `SMPGC OK`, `cores 8, publishers 7`, `minors 10 verified 192 errors 0` that
constitute the actual evidence are gone. Re-establishing the 8-core record on
2026-08-31 meant programming and downloading by hand to recover them.

**This is how validation decay starts.** A verdict cannot be re-examined; a
transcript can. Every historical hardware claim in these documents is therefore
unauditable, which is exactly the position [item 101](../current-status.md#item-101) found itself
in — and it was resolved by a transcript that happened to be pasted into an item
by hand.
