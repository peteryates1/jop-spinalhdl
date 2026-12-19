# Item 38 — ~~Measure DoApp's memory-stall fraction~~ — **ANSWERED 2026-08-18: 34-55 %**

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 38](../current-status.md#item-38).


`DoAppBramSim` runs the same binary against BRAM and compares per MHz with the
EP4CGX150 SDR hardware figures:

| benchmark | BRAM /MHz | SDR @80 /MHz | **stall share** |
|---|---|---|---|
| Kfl | 209.6 | 96.8 | **53.8 %** |
| UdpIp | 97.4 | 44.0 | **54.8 %** |
| Lift | 240.2 | 158.6 | **34.0 %** |

**Real applications lose a third to a half of their throughput to memory
latency.** So memory-system work IS worth doing on real code — which was the
open question — and this is the ceiling on all of it: roughly **2x on Kfl and
UdpIp, 1.5x on Lift**, if memory latency were eliminated entirely.

Internally consistent with what was already known: Lift has the LOWEST stall
share, matching the cache A/B where Lift gained most from the object/array
caches (its working set fits them), while Kfl and UdpIp stay partly
memory-bound even with caches and showed the per-MHz gain at 36 MHz.

**Method note worth reusing.** DoApp calibrates each benchmark to one *simulated*
second, which at a declared 100 MHz is 100 M cycles apiece — the first attempt
ran out at 400 M cycles without finishing Kfl. The harness now takes a declared
`clkMhz`, and lowering it to 5 shrinks the calibration target proportionally
**with no effect on the per-MHz result**: reported rate is `N x clkFreq /
cycles`, so `rate / (clkFreq/1e6)` is `N x 1e6 / cycles` — iterations per
million cycles, with `clkFreq` cancelled.

**Caveats.** BRAM is not zero-latency (single-cycle accept, next-cycle
response), so the true stall share is slightly higher. The figures are for the
EP4CGX150 SDR path; a DRAM board with an L2 will differ.
