# Item 37 — ~~The method cache dominates real memory traffic — 62 % of DoApp's BMB transactions~~ — CLOSED 2026-11-11: since item 51's 8 KB default, bytecode fill is 3-6 % of stall

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 37](../current-status.md#item-37).


**CLOSED 2026-11-11: the method cache stopped dominating when
[item 51](../current-status.md#item-51) made 8 KB/64 blocks the default (2026-08-20), and a
re-measurement at HEAD finds it still doesn't.** `DoAppPerf` on the Wukong's
dual build (`wukongDualIndependent`, de2dfe4), both halves at once:

| bytecode fill | Kfl | UdpIp | Lift |
|---|---|---|---|
| share of stall, SDR 100 MHz | 5.0 % | 3.0 % | 2.7 % |
| share of stall, DDR3 100 MHz | 5.6 % | 3.6 % | 3.0 % |
| share of all cycles, SDR / DDR3 | 1.5 / 1.6 % | 1.1 / 1.2 % | 0.9 / 0.9 % |
| cycles per iteration, both memories | 92 | 157 | 48 |

- **Before:** with the 2 KB cache, bytecode fill was 47-63 % of Kfl's and UdpIp's
  stall on three boards ([item 50](../current-status.md#item-50)).
- **Unchanged since August.** The fills cost the same cycles per iteration as on
  2026-08-20 to within 0.1 %, and so do Kfl and Lift in total, on both memories.
  UdpIp is 1.2 % slower on SDR (indirection +14 %, `idle/direct` −6 %) and 0.3 %
  slower on DDR3. Not investigated. One difference: the image is 63 KB against
  August's 65 KB, so code and data sit at different addresses.
- **Where stall goes now:**
  - `idle/direct`, 30-41 % of stall, which is mostly the calls' reads
    ([item 179](../current-status.md#item-179));
  - statics, 40-42 % of Kfl's ([item 54](../current-status.md#item-54));
  - handle and array indirection, 57-61 % of Lift's.

Captures: `docs/measurements/perfcnt/2026-11-11-wukong-{sdr,ddr3}-recheck.txt`.
Timing on that build fails by 0.364 ns on the SDR controller's `sdram_DQ` output
enables, the same 16 endpoints as the August builds; every core path meets.

**No guard.** This is a measurement, and the check is to re-run `DoAppPerf` on a
board.

**The method cache dominates real memory traffic.** `DoAppAcacheSweepSim`
attributes every BMB transaction to the memory-controller state that issued
it, over Kfl + UdpIp + Lift: **bytecode fill 62.3 %**, direct access 18.5 %,
statics 15.0 %, and ALL array traffic 4.2 %. If real-application memory cost
is worth attacking, it is here.

**MEASURED IN TIME 2026-08-19 (`DoAppMemTimeSim`), and the headline above is
wrong in two ways.** `memBusy` is what stalls the pipeline, so counting the
cycles it is high and attributing each to `debugMemState` converts transactions
into time. Every state is named, so nothing is unattributed.

**First correction: the 62 % was Kfl alone, not "Kfl + UdpIp + Lift".**
`DoAppAcacheSweepSim` samples a 12 M-cycle window at the default 100 MHz, and
DoApp calibrates each benchmark to one simulated second — so the window never
reaches UdpIp or Lift. Dropping the declared clock to 5 MHz shrinks the
calibration 20x and fits all three.

**Second correction: the mix is completely different per benchmark.**

| stall share | Kfl | UdpIp | Lift |
|---|---|---|---|
| **bytecode fill** | **65.9 %** | 45.1 % | **14.6 %** |
| handle deref + element + bounds | 8.6 % | 35.9 % | **78.1 %** |
| statics | 25.5 % | 13.5 % | 7.2 % |
| idle/direct | **0 %** | **0 %** | **0 %** |
| stalled cycles | 13.1 % | 11.2 % | 8.1 % |

Weighted over all three, bytecode fill is **47.7 %** of stall cycles, handle and
array indirection **33.0 %**, statics **17.7 %**.

**So the method cache is the right target for Kfl, half the story for UdpIp,
and the wrong target for Lift**, where handle dereference and array element
access dominate at 78 %. Optimising it would have looked like a 62 % win and
delivered nothing on a third of the suite.

**Three things worth keeping:**

1. *Direct access is free.* 18-38 % of transactions issue from `IDLE`, and
  `READ_WAIT`/`WRITE_WAIT` are explicitly not-busy states (matching VHDL
  rd1/wr1) — the core does not wait. **Zero** stall cycles on every benchmark.
  Strike it from the attack surface.
2. *Lift's few bytecode fills are enormous:* 2,595 transactions for 151,485
  stall cycles, **58.4 cycles each**, against 1.40 for Kfl. Rare misses on large
  methods, not a steady stream. A bigger cache and a faster fill are different
  fixes; Lift needs the former, Kfl the latter.
3. *Statics cost exactly 2 cycles every time* on all three — one in
  `GS_READ`/`PS_WRITE`, one in `LAST`. A predictable, uniform 17.7 % that no
  cache currently touches.

**MEASURED ON SDR 2026-08-19 (`DoAppMemTimeSdrSim`), and the BRAM caveat was
justified — one conclusion above does NOT survive.** Same instrumentation
(`MemProfile`), real W9825G6JH6 timings at a real 80 MHz, Kfl:

| Kfl | BRAM | **SDR 80 MHz** |
|---|---|---|
| stalled cycles | 13.1 % | **53.9 %** |
| bytecode fill | 65.9 % | 58.7 % |
| **idle/direct** | **0 %** | **18.4 %** |
| statics | 25.5 % | 17.7 % |
| handle + element + bounds | 8.6 % | 5.2 % |
| cyc/txn (bytecode fill) | 1.40 | 8.68 |

**The harness is validated:** 53.9 % independently reproduces item 38's 53.8 %
for Kfl, measured a completely different way (BRAM-vs-SDR throughput ratio
there, cycle attribution here).

**"Direct access is free" was a BRAM artefact.** It costs 0 % of stall on BRAM
because `READ_WAIT`/`WRITE_WAIT` complete next cycle, and 18.4 % on SDR where a
read is ~8.5 cycles. Striking it from the attack surface, as recorded above,
would have been wrong on every real board.

The clock cannot be scaled down for an SDR run the way it can for BRAM:
`clockFreqHz` feeds both the controller's ns-to-cycle conversion and DoApp's
one-second calibration, so lowering it makes memory artificially cheap. Kfl
alone therefore takes 272 M cycles; UdpIp and Lift need either a much longer
run or the hardware counters (item 50), which is the better route now they
exist.
