# Item 74 — ~~item 69 is wider than `"*" -> "hw"`~~ — MERGED into [item 69](../current-status.md#item-69), FIXED 2026-08-31

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 74](../current-status.md#item-74).


> **CORRECTED 2026-09-10 (audit of closed items).** The body still states
> *"`frem` (0x72) has no `BytecodeEntry` at all … `frem` is simply absent"*.
> That was the defect; this item's own fix added it, and
> `JopCoreConfig.scala:230` now reads
> `BytecodeEntry("frem", 0x72, "float", Java, JavaOnly)`. The heading is struck
> through but the body reads as a current statement of the registry.
>
> Also unclosed: `ep4cgx150HwFloat` is recorded as built and MET but **not
> verified on hardware**, and no post-fix record exists.

`ep4cgx150HwFloat` was built and run on hardware for the first time on
2026-08-26 and dies exactly as `wukongFull` does:

```
FloatTest
JOP: bytecode 114 not implemented
```

**It does NOT use the wildcard.** It sets `bytecodes = Map("idiv" -> "hw",
"irem" -> "hw", "float" -> "hw")`. Item 69 says the defect "affects every `*=hw`
preset" and names three; the **`float` group key reaches it too**, so the list
was incomplete and the framing -- *the difference is the wildcard* -- was wrong.

**`frem` (0x72) has no `BytecodeEntry` at all.** Every other float bytecode is in
`BytecodeConfig.all` -- fadd, fsub, fmul, fdiv, fneg, i2f, f2i, fcmpl, fcmpg --
and `frem` is simply absent, so nothing in `resolveJumpTable` can reason about
it. That is the likelier root than either key: a bytecode outside the table
cannot be given an implementation by a config that only knows about the table.
The exact mechanism by which `float -> hw` drops it has NOT been traced; what is
established is the three facts above.

`ep4cgx150HwFloat` is therefore **built and MET (+0.684 ns, 13,714 LE) but
NOT verified** -- it fails for a real reason, on a defect it shares with
`wukongFull` and `xc7a100tDbFull`.
