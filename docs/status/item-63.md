# Item 63 — ~~One unexplained Wukong SDR startup crash in six runs~~ — CLOSED 2026-12-19: explained -- item 169's serial-boot stack fault, fixed 2026-10-28

Moved out of `docs/current-status.md` on 2026-12-19 when it closed ([item 155](../current-status.md#item-155)): its entry in the index is [item 63](../current-status.md#item-63).

> **CLOSED 2026-12-19: explained, by [item 169](../../current-status.md#item-169).**
> The August transcript is item 169's signature to the character. Item 169
> (2026-10-27) found that stray bytes during the serial-boot handshake shifted
> the microcode stack and the checksum send-back then overwrote the constant
> table, so every COMPUTED character came out ANDed with a constant while
> literal strings printed correctly -- `GC: generational, ` and then the card
> size with bits missing, then `Uncaught exception:` without end. Here the
> card size 32 printed as `#"`: `'3'` 0x33 & 0xEF = 0x23 `#`, `'2'` 0x32 &
> 0xEF = 0x22 `"`. Not console garbling (item 210): the literal text beside
> it was intact. And it explains why five reprograms of the same bitstream
> passed: the fault needs stray bytes at the right moment of the handshake.
> Item 169 reproduced it on the i5 with 10 stray bytes and fixed the loader,
> test first, on 2026-10-28; the microcode is shared by every serial-boot
> board.
>
> **Checked on the Wukong:** `wukongSdram baud=1000000` (built 2026-12-19,
> the fixed loader), programmed, the loader's first N `0xAA` each answered
> with a non-ACK byte, then a normal DoAll download: through 10 stray bytes
> (item 169's failing case) and through 20, `GC: generational, 32-word
> cards` and DoAll 68/68, no exception.
>
> Guard: `SerialBootStackTest` (item 169) -- the loader's stack stays
> balanced through stray bytes and a NACKed retry; in CI's simulation-tests.


**Observed 2026-08-24**, first hardware run of the rebuilt `wukongSdram`
bitstream. `DoAll` never reached its first test:

```
GC: generational, #"-word cards
Uncaught exception: Uncaught exception: Uncaught exception: ...
```

The `#"` where a digit belongs, and a later `Uncaught pxcetion`, are character
corruption on the CH340N — the crash loop floods it faster than it keeps up.
That is a CONSEQUENCE, not the cause: `HelloWorld` on the same bitstream at the
same 2 Mbaud printed a clean banner immediately afterwards.

**Not reproduced.** Five subsequent runs of the identical bitstream, each with a
fresh reprogram, gave 66/66.

**Why this is filed rather than dismissed.** It was one run away from being
reported as "this session's build-tree work broke the Wukong", which would have
been wrong. What refuted it:

- the **Aug 23 bitstream**, built before any of this session's work, passes
  66/66 with today's image — so the image and the shared chain are sound
- the same NEW bitstream then passed five times
- the generated XDC is byte-identical to the pre-session one, and the Verilog
  differs only in its git-hash comment

So there is no regression to bisect, and equally no explanation. Recorded so a
second sighting is recognised as the second, not the first. Note the design
meets timing comfortably (WNS +0.414 ns), which argues against a marginal path.
