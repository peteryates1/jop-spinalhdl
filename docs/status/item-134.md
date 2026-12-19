# Item 134 — the array-cache line fill is 0.0 % of Kfl's stall, and the benchmark that would show otherwise was never reached

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 134](../current-status.md#item-134).


**Measured 2026-09-01** on real SDR (`DoAppMemTimeSdrSim`, W9825G6JH6 at 80 MHz,
single core, `burstLen = 0` — the serial fill path):

| category | txns | stall cyc | stall % | cyc/txn |
|---|---|---|---|---|
| idle/direct | 3,166,392 | 26,269,610 | 41.9 % | 8.30 |
| statics | 2,545,277 | 25,764,278 | 41.1 % | 10.12 |
| element | 225,598 | 3,160,953 | 5.0 % | 14.01 |
| bytecode fill | 2,259 | 2,931,895 | 4.7 % | 1297.87 |
| handle deref | 225,662 | 2,512,581 | 4.0 % | 11.13 |
| bounds check | 225,608 | 2,048,757 | 3.3 % | 9.08 |
| **A$ line fill** | **244** | **2,344** | **0.0 %** | 9.61 |

**244 line fills in 203 million cycles.** Making the array fill infinitely fast
would save 0.0037 % of Kfl's stall. Neither bursting it nor pipelining it is
worth anything on this benchmark, and no design work should proceed on Kfl
evidence.

**The run did not reach Lift, which is the one that matters.** It hit the
400 M-cycle cap during UdpIp (UART tail: `Kfl 12992 1/s ..UdpIp`). Lift is
**78 % indirection** on BRAM ([item 50](../current-status.md#item-50)) — the only benchmark in the
suite where array and handle traffic dominates. So the honest state is: *refuted
for Kfl, unmeasured for the case that motivated the question.*

**What a fix would even be, for when that measurement exists.** Two different
things sit under "burst the array cache":

1. **Bursting** — already implemented (`AC_FILL_CMD` issues one command with
   `length = fieldCnt*4-1`) and already live on SDR SMP via
   [item 130](../current-status.md#item-130)'s override. Replaces 4 × latency with latency + 4:
   on this SDR roughly 34 cycles down to 12.
2. **Pipelining the non-burst fill** — `BC_FILL_LOOP` issues the next read in
   the SAME cycle its response fires; `AC_FILL_WAIT` returns to `AC_FILL_CMD`
   and issues a cycle later. The array fill therefore pays one dead cycle per
   element that the method-cache fill does not. Worth ~1 cycle in 9.6, i.e.
   ~10 % of the fill — **not** the 3x that bursting gives. The cheap fix is not
   the big one.

**And bursting is not a free performance knob** — `e252ecd` enabled it on SDR
SMP for CORRECTNESS: *"Burst reads prevent A$ interleaving corruption on SDR
SDRAM SMP. DDR3 doesn't need bursts: LruCacheCore serializes all access."* The
mechanism of that corruption is not recorded anywhere, and the DDR3 half of the
rationale is now conditional: `l2MshrCount` defaults to 1 (still serialising),
but `wukongDdr3SmpMshr`-style presets raise it, which voids the stated reason
for their own `burstLen = 0` — and those are the presets the DDR3 MSHR scaling
numbers were taken on. **Settle what the corruption actually was before turning
bursting on or off anywhere.**
