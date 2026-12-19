# Item 35 — ~~`AlteraSdramAdapter` has NO simulation coverage — DONE~~

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 35](../current-status.md#item-35).


~~**`AlteraSdramAdapter` has NO simulation coverage**~~ — **DONE
2026-08-15**, `spinalhdl/src/test/scala/jop/memory/AlteraSdramAdapterTest.scala`
+ `src/test/resources/altera_sdram_tri_controller_stub.v`. Picked up by the
existing `simulation-tests` CI job, which already runs `jop.memory.*`.

The blocker was that `altera_sdram_tri_controller` is a BlackBox with no
Verilog body, so Verilator cannot build any design containing it. Solved with
a behavioural Avalon stub attached via `addRTLPath` **in test scope only** —
the production adapter is untouched. The stub models the Avalon contract, not
SDRAM: `readdatavalid` as a one-cycle pulse with no back-pressure,
`waitrequest` stalling commands unpredictably, in-order variable read
latency. It drives `avs_readdata` to X between pulses on purpose, so a
consumer that samples a cycle late fails loudly instead of reading a stale
value that happens to be right.

Four tests, and the three that matter were **confirmed to fail against the
pre-`ef36d99` adapter** before being kept:

| test | on the broken adapter |
|---|---|
| read data survives a stalling consumer | `WRONG READ DATA ctx=0 @0x0: expected 0xa5a5, got 0xa5f1` |
| a write response never answers a read | `MISPAIRED: expected ctx=2 (read), got ctx=3` (the write) |
| a read returns the last value written | `MISPAIRED: expected ctx=15, got ctx=16` |
| back-to-back, never-stalling (control) | **passes** — kept deliberately |

The control passing on the broken adapter is the point: it is the shape the
adapter was developed against, and it is why this went unnoticed.

**Two things worth carrying to the next test of this kind.** First, bug 1
presents as wrong DATA with a correct response COUNT and correct context
order — the old adapter popped its context FIFO on `rsp.ready` while taking
data from a pulse already gone, so contexts marched in order while data slid.
Any check built on counting responses, or on outstanding-transaction
arithmetic, sails straight past it; only content-and-pairing catches it.

Second, the first version of this file **passed against the broken adapter**,
because the producer loop ended with `if (failure.isDefined) return` — a
non-local return that left the method before `failure.foreach(fail)`, so a
detected fault was swallowed. It looked like four healthy green tests. That is
exactly the failure mode this item was written to prevent, and it was caught
only by running against the old file first. **Do that step; it is not
ceremony.**
