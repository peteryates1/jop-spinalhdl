# Item 164 — ~~the single-core Wukong SDR does not run at 80 MHz, although every timing constraint is met~~ — CLOSED 2026-10-10: the clock IP gave the SDRAM a different frequency from the logic

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 164](../current-status.md#item-164).


> **CLOSED 2026-10-10 — confirmed on the Wukong itself.** `wukongSdram 80`
> (`make jop-sdram-build SDR_JOP_MHZ=80`) on an IP regenerated with
> `-eth_mhz 80` (`make sdram-create-ip-mhz SDR_MHZ=80`): 50 MHz x 16 = 800 MHz,
> /10 on BOTH outputs, SDRAM clock -85.5 deg. Timing MET (+0.483 ns, closure
> directives). **DoAll 68/68, 2/2 runs** via `hw_verify.py wukongSdram 80`. The
> build that never printed a line now passes the whole suite, with nothing else
> changed. Red first on this board too: `check_clk_ip.py` refuses the original
> 2026-09-22 `-sdr80` IP ("SDRAM clock 80.5147 MHz, system clock 79.9270 MHz").
>
> Guard: `fpga/scripts/check_clk_ip.py`, run by both boards' SDR JOP build before
> Vivado. It computes the ACTUAL CLKOUT0/CLKOUT1 frequencies and refuses an IP
> where they differ or where the system clock is >0.2 % off the build. It was
> proved red on both boards' broken `-sdr80` IPs. Second line:
> `create_sdram_clk_wiz.tcl` refuses to generate such an IP. Not run in CI:
> CI has no Vivado and no IP, so this is a build-time guard.

> **ROOT CAUSE FOUND 2026-10-10 — the clock IP gives the SDRAM a different
> FREQUENCY from the logic.** Not the SDRAM interface, not 80 MHz as a speed.
> `create_sdram_clk_wiz.tcl` always asks for three outputs on one VCO: system,
> SDRAM (system, shifted), and `clk_125` for the GMII. 80 and 125 MHz have no
> common VCO in range (LCM 2000 MHz, against 1200/1600), so clk_wiz
> compromises: a FRACTIONAL divide on CLKOUT0, the only MMCM output that has
> one, and an INTEGER divide on CLKOUT1.
>
> | IP | VCO | CLKOUT0 (logic) | CLKOUT1 (SDRAM) |
> |---|---|---|---|
> | Wukong `-sdr80` (50 MHz in) | 1368.75 MHz | /17.125 = **79.93** | /17 = **80.51** |
> | i9+ `-sdr80` (25 MHz in), first IP | 1131.25 MHz | /14.125 = **80.09** | /14 = **80.80** |
> | 50, 75, 100 MHz (both boards) | multiples of 125 too | integer | same integer |
>
> Two clocks 0.6-0.9 % apart slip a whole cycle every ~1.4 us, so every SDRAM
> access lands at a drifting phase. Each is timed as an ideal clock, so STA is
> MET; the download checksum is computed over the received stream, so it passes;
> the program then reads its own image back corrupt and never prints. The
> achieved CLKOUT1 phase (-84.706 / -83.571 deg, not the -86.4 asked) was the
> visible trace.
>
> **Reproduced on a second board**: the Colorlight i9+ (XC7A50T, 25 MHz input,
> M12L64322A) failed the same way at 80 MHz while 50 and 75 MHz ran. That was the
> discriminating test: the same failure on different silicon, PLL input and
> SDRAM chip had to be in something DERIVED from the frequency. The RTL diff
> between the 75 and 80 MHz builds is six constants, all correct; the MMCM
> settings were the difference.
>
> **Fixed** for that board, red then green:
> - `check_clk_ip.py` now computes what CLKOUT0 and CLKOUT1 ACTUALLY produce and
>   refuses an IP where they differ, or where the system clock is off by >0.2 %.
>   Before the change it passed both broken IPs ("80 MHz ... ok"); after it
>   refuses them and still accepts 50/75/100. It reads the `MMCM_*` fields even
>   for a PLL: clk_wiz leaves `PLL_*` at defaults (x4, /1).
> - `create_sdram_clk_wiz.tcl` refuses to generate such an IP, and gains
>   `-eth_mhz` (default 125, so the Wukong's IPs are unchanged) and `-primitive`.
>   The i9+ passes `-eth_mhz <its MHz>`: the port stays, its frequency no longer
>   constrains the VCO, and 80 MHz comes out 800 MHz / 10 on both outputs.
> - i9+ at 80 MHz on that IP: DoAll 68/68 2/2, timing MET (+0.208 ns, -1 part).
>
> ~~**Still open, for the Wukong only:** regenerate its 80 MHz IP with
> `-eth_mhz 80` (no GMII in `wukongSdram`) and run DoAll. The prediction is that
> it runs.~~ Done -- it runs; see CLOSED above.

> **CORRECTED 2026-10-06.** Two statements below were wrong when written, and the
> record to refute them was already in this file. The 2-core SMP flow
> (`jop-sdram-smp-build`) has linked its OWN clock IP at its own frequency since
> `dbb8d34` (2026-09-23) -- `build/ip/qmtech-xc7a100t-wukong-sdr75` is a 75.0 MHz
> clk_wiz with the same -3.0 ns SDRAM lead -- and `wukongSdrSmp 2 75` ran on this
> board: `SmpCacheTest` PASS, `SmpDeepFlush` (two banks, three banks, rotation),
> `SmpGcTest` 3/3, and item 161's 75 MHz and 70 MHz arms
> ([item 133](../current-status.md#item-133)'s journal). So the -3.0 ns lead is validated at 75 and
> 70 MHz, and the failure is specific to THIS build at 80 MHz: single-core
> `wukongSdram` (`burstLen = 0`, its own top) or 80 MHz itself. Only the
> single-core flow's per-frequency IP is new in item 162.

**Found 2026-10-03** trying [item 162](../current-status.md#item-162)'s cheap option. `wukongSdram`
at 80 MHz: the clock IP is right (80 MHz, SDRAM clock -86.4 deg = -3.0 ns, the
shift held in nanoseconds), the build MEETS every constraint (+0.282 ns, with
`wukong_sdr_cdc.xdc`), the console answers at 2 Mbaud (the ready byte arrives),
and the download checksums (`Download OK (checksum 0xbe053157)`). Then the
program never prints a line — not the first `Small boot` — in 60 s, on both
clean attempts (a third captured nothing either way). The identical images run at 100 MHz (DoAll 68/68).

**So static timing says the SDRAM interface works at 80 MHz and the board says
it does not.** ~~The -3.0 ns SDRAM clock lead has only ever been validated at
100 MHz.~~ (Wrong -- see the correction above.) Unestablished: whether reads, writes or both fail (the download
checksum is computed over the received stream, so it cannot tell), and what the
constraints are missing. Suspects, none tested: the read-capture relationship
at a 12.5 ns period, the generated XDC's SDRAM I/O delays, the controller's
CAS-latency choice at that frequency.

~~**WHY IT MATTERS BEYOND THIS PRESET.** The 2-core SDR flow runs at 75 MHz
([item 31](../current-status.md#item-31): MET +0.315 ns) and nothing records it ever running on
hardware. If the SDRAM interface needs 100 MHz, that flow has a timing result
and no working board. One `SmpGcTest` run on the 75 MHz bitstream settles it.~~
(Wrong -- that flow has run on this board at 75 and 70 MHz; see the correction
above.)
