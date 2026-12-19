# Item 44 — The compute floor C is per-configuration, so single-core latency decompositions are unsafe

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 44](../current-status.md#item-44).


> **Moved to Records 2026-12-13 (triage).** Not a defect but a method rule:
> measure C for the configuration being decomposed (`JbeScaleBramSim` does);
> it stands as written below.

**Found 2026-08-18** by trying to falsify the transaction-cost model on the
Colorlight i5 — the only board with a **32-bit SDRAM** (`BmbSdramCtrlWide`, one
op per BMB beat against the 16-bit boards' two), and therefore the only
available discriminator.

The test: subtract the compute floor C from measured cycles/access, divide by
transactions and ops-per-beat, and check the implied **ns per SDRAM operation**
is roughly a device property. It is not.

| board | SDRAM | MHz | kacc/s | cyc/acc | implied ns/SDRAM op |
|---|---|---|---|---|---|
| Colorlight i5 | 32-bit, 1 op/beat | 40 | 287 | 139.4 | **135.0** |
| Wukong SDR | 16-bit, 2 ops/beat | 100 | 621 | 161.0 | **38.9** |
| EP4CGX150 SDR | 16-bit, 2 ops/beat | 36 | 188 | 191.5 | **154.6** |

**The two boards that share a memory width AND a controller disagree by 4x**, so
the premise collapses before the i5 is considered — the test cannot
discriminate. What it does establish is that **C = 90.3 cycles/access is not
portable.** C was measured on one core configuration (the default BRAM harness);
`ep4cgx150Serial` and the Wukong SDR preset have different bytecode maps and
compute units. Subtracting the wrong C throws the entire remainder off.

**Consequence: do not derive per-operation costs from a single C.** Any
decomposition of the form `(cycles/access − C) / transactions` needs C measured
for *that* configuration. `JbeScaleBramSim` already does it; it just has to be
run per core config instead of once.

**What this does NOT invalidate:** the eight-core aggregate figure in
[the MSHR plan](../architecture/nonblocking-cache-mshr-plan.md) —
`36.2 cyc/access / 9.09 txns / 2 halves = 1.99 cyc per 16-bit op` — uses no C at
all. It is a service RATE, not a latency decomposition, and stands.

**The i5 is healthy and is now a genuine third data point**: different fabric
(ECP5), different toolchain (yosys/nextpnr/ecppack), different memory width. Per
MHz on `jbe.DoApp` it beats every other board measured — figures in
[`../java/apps/JbeBench/README.md`](../../java/apps/JbeBench/README.md), not
repeated here.

Two effects are confounded and separating them is the open work: a lower clock
makes fixed-ns memory latency cost fewer cycles (already documented for 36 vs
80 MHz on one board), and the 1:1 SDRAM halves operations per beat. The i5 at
40 MHz beats the EP4CGX150 at 36 MHz by 14-18 %, which is the right order for
the ops-per-beat effect but is not proof of it.
