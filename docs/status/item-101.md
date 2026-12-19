# Item 101 — ~~every hardware record before 2026-08-26 was taken when the declared clock could differ from the silicon~~ — LARGELY RESOLVED 2026-08-31

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 101](../current-status.md#item-101).


> **The suspicion came from a decoy file, and the decoy is gone.** The sentence
> that raised this — "confirming whether the 2026-08-15 baseline row was also
> really 60 MHz, **which its own PLL file suggests**" — was reading
> `fpga/qmtech-ep4cgx150-sdram/dram_pll.vhd`, a TRACKED but unbuilt file dated
> 2026-08-15 carrying `clk1 = x6/5` = 60 MHz. Nothing generated from it; the
> Makefile merely listed it as a prerequisite, so it looked live. It was deleted
> in `30496e9` when the template moved in with its generator.
>
> **12 cores was already settled on 2026-08-23**, by the STA clock table rather
> than by any file on disk:
>
> ```
> clk_in       Base       20.000 ns  50.0 MHz
> pll1|clk[1]  Generated  27.777 ns  36.0 MHz   Divide by 25, Multiply by 18
> ```
>
> — with `SMPGC OK`, `cores 12, publishers 11`, `minors 10 verified 192 errors
> 0` on the `14/5` bitstream. That investigation is recorded in item 34 and
> explicitly names the decoy as having "produced a confident and wrong
> conclusion".
>
> **8 cores re-validated 2026-08-31** under the generated flow: PLL `x1/÷1` from
> the 50 MHz input = 50 MHz as declared, timing MET at **+0.532 ns** (Slow
> 1200mV 100C — the binding corner; the -40C models read +2.755 and +7.735 and
> reporting those would flatter it fivefold), 94,847/149,760 LE (63 %), and on
> hardware `cores 8, publishers 7`, `minors 10 verified 192 errors 0`,
> **`SMPGC OK`**.
>
> **What is genuinely unknowable:** what the August bitstreams' hand-maintained
> PLL actually ran at. Those files are gone. It no longer matters, because both
> rows have been re-established under a flow where the PLL is generated from the
> preset.
>
> **Left open only as a habit:** any record still citing a pre-2026-08-26 build
> that has NOT been re-run should say "unverified since", rather than being
> re-dated.

#### The original filing, kept for the reasoning

**Filed 2026-08-31**, from the build-port review. Split out of the note in item
34's 12-core section, where it had been sitting since 2026-08-15 as a sentence
that suspected itself and was never acted on.

Until `DramPllGen` (`99112f3`, 2026-08-26), `dram_pll.vhd` was a hand-maintained
file. A preset could declare one frequency while the PLL ran the silicon at
another, and nothing in the flow compared them — the old note in
`TROUBLESHOOTING.md` even told you to change `clkFreq` to match the PLL, which
is backwards. That is how three BRAM presets sat 2.5-3.7 ns over timing for five
months.

**The specific exposure** is the EP4CGX150 SMP rows validated 2026-08-15: 8
cores recorded at 50 MHz and 12 cores at 36 MHz. If the PLL was actually at 60,
STA signed off against a period the parts never ran at, and both records are
worth nothing. Their own PLL file is what raises the suspicion.

**Not affected:** anything built after 2026-08-26, because the PLL is generated
from the preset. The i5, A-E115FB and Wukong were all re-validated on
2026-08-30 under the fixed flow and are sound.

**Next action is a control build, not reasoning.** Re-run 8 and 12 cores and
read the PLL the build actually generated. This is blocked in practice on the
EP4CGX150's cable ([item 100](../current-status.md#item-100)) being dependable, or the board moving
to the Terasic blaster.

**Do not simply re-date the old rows.** If they are not re-run, mark them
"unverified since 2026-08-26" — an honest gap beats a record nobody trusts.
