# Item 214 — ~~The Ethernet driver's PHY bring-up depends on how fast its own code runs; a gigabit-only MAC is offered 10/100~~ — CLOSED 2026-12-24: the waits are timed by the microsecond counter, autonegotiation restarts 200 ms after the PHY reset, clear of the Wukong's window at about 2.5-2.65 s, and a gigabit-only MAC is offered 1000BASE-T only

Moved out of `docs/current-status.md` on 2026-12-24 when it closed ([item 155](../current-status.md#item-155)): its entry in the index is [item 214](../current-status.md#item-214).

> **CLOSED 2026-12-24.**
> - **The fault.** `EthDriver.init` restarted autonegotiation after a
>   post-reset wait made of 30 passes of an empty loop. That is 2.100 s on
>   the Wukong's 100 MHz, measured. Item 179's general inliner copied the
>   loop into `init()`, where it costs 17 cycles a pass instead of 14, and
>   the wait grew to 2.550 s. Restarted in a window about 2.5-2.65 s after
>   the reset's release, the Wukong's link came up at 100M. Its GMII MAC
>   carries nothing at 100M, and the driver offered 10/100 to every
>   gigabit-only MAC, so the failure was silent.
> - **The fix.**
>   - Every wait in `init()` is timed by `IO_US_CNT`.
>   - Autonegotiation restarts 200 ms after the release. Restarts from
>     0.15 s to 2.5 s were all clean.
>   - A gigabit-only MAC (GMII, RGMII-1000) is offered 1000BASE-T and no
>     10/100.
>   - A failed MDIO read (-1, every bit set) is no longer taken as link up.
> - **The tests.** `EthDriverPhyTest` runs `init()` against a fake PHY on a
>   simulated microsecond clock, where a counted wait takes no time. On the
>   old driver, 6 of its 8 tests are red: the offer, both links, the
>   10/100-partner case, the reset timing and the failed read. The watchdog
>   test was red on the fix's first version, which went 10 s without
>   toggling it. The tests run in CI's simulation-tests job (`jop.net.*`).
> - **The boards.**
>   - The fixed driver linked and got a lease in every run: the Wukong at
>     1000M (9 runs of 9, with the inliner off, simple and general); the
>     A-E115FB and the i9+ gigabit preset at 1000M (4 of 4 each); the i9+,
>     the i5 and the EP4CGX150 at 100M (2 of 2 each).
>   - Forced to restart inside the window, at 2.6 s, the fixed driver
>     reported `Link DOWN` twice in 3 runs, and no dead 100M link.
>   - After such failures, the switch port stayed downshifted for a minute
>     or two, and a normal bring-up then reported `Link DOWN`. Undisturbed,
>     the final code linked at 1000M every time.
>   - The stack does not watch the link after `init()`. That is a gap, not
>     part of this item.
>
> **Guard:** `EthDriverPhyTest` (`spinalhdl/src/test/scala/jop/net/`), in
> CI's simulation-tests job. It fails a driver whose waits are not timed,
> that restarts autonegotiation outside 100 ms to 1 s after the release, that
> offers 10/100 to a gigabit-only MAC, that reports a link from a failed
> read, or whose heartbeat stops for more than 100 ms.

## Raised 2026-12-24 by item 179's board campaign

The Wukong preset `wukongFull` (GMII, RTL8211EG, 100 MHz) ran NetTest linked
with item 179's general inliner. It came up at 100M with no DHCP lease in 5
of 7 runs. On the same bitstream, the default build (simple inliner) linked
at 1000M in 5 of 5 runs, and the inliner-off build in 7 of 7
([item 179's journal](item-179.md)).

**The inliner was correct.** In `EthDriver.init` it copied only `delay()`
and `toggleWd()`; the MDIO calls were refused for size. The copied loop keeps
its counter in slot 4. `iload`/`istore` of a slot above 3 costs 2 cycles,
where `iload_N`/`istore_N` costs 1 (`asm/src/jvm.asm`), so a pass costs 17
cycles where it cost 14.

The first controls changed only the post-reset wait (four interleaved runs
each):

| image | post-reset wait, in passes of `delay(500000)` | 100M, no lease |
|---|---|---|
| inliner off | 36 in place of 30 | 3 of 4 |
| general | 25 in place of 30 | 0 of 4 |
| general, `EthDriver` not inlined (`INLINE_EXCLUDE`) | 30 | 0 of 4 |

## The window, measured (2026-12-24)

**Times computed from cycle counts were not enough.** A first sweep with the
post-reset wait timed by `IO_US_CNT` linked at 1000M in all 24 runs: 0.15,
0.5, 1, 1.5, 2.1, 2.5, 3 and 4 s, three runs each. That included 2.5 s,
close to the counted waits that had failed. So a copy of the old driver
timestamped `init()` from `IO_US_CNT`: the release, the restart and the
link, measured from the release.

| post-reset wait | restart after release | runs | result | link after restart |
|---|---|---|---|---|
| 30 passes, inliner off | 2.100 s | 3 | 1000M | 2.87-2.94 s |
| timed | 2.500 s | 3 | 1000M | 2.87-2.94 s |
| timed | 2.520 s | 3 | 1000M | 2.87-2.94 s |
| 36 passes, inliner off | 2.520 s | 3 | 100M in 2 | 3.78 s at 100M |
| 30 passes, general | 2.550 s | 3 | 100M in 1 | 3.74 s at 100M |
| timed | **2.600 s** | 3 | **100M in 3** | 3.64-3.85 s |
| timed | 2.700 s | 3 | 1000M | 3.57 s |
| timed | 2.800 s | 3 | 1000M | 3.50-3.64 s |

- **The cycle counts were right.** 30 passes took 2.100 s, and with the
  general inliner 2.550 s; the 5 passes of the reset hold took 350 ms and
  425 ms.
- **The window lies at about 2.5-2.65 s after the release.** At 2.520 s,
  the counted wait failed in 5 of 7 runs over both batches, and the timed
  wait in none of 3. The window's edge is close to 2.52 s; where exactly is
  not settled.
- **The 100M links came up 0.7-1.0 s later than the 1000M ones.** That fits
  a gigabit attempt that failed and fell back. Which end falls back is not
  established.

## The fix (2026-12-24)

`java/net/src/com/jopdesign/net/EthDriver.java`:
- **`waitUs(us)` times every wait by `IO_US_CNT`.** The waits are: the reset
  held 20 ms, then 200 ms to the scan and the restart, a 10 s link timeout,
  then the link settle, the MAC's flush and its release. The last three keep
  their old 100 MHz lengths: 700, 350 and 700 ms. `waitUs` toggles the
  heartbeat every 50 ms. `delay(n)` is gone.
- **Only what the MAC carries is offered.** A gigabit-only MAC gets
  `CTL1000 = 0x0200` and `ANAR = 0x0001`. A 10/100 MAC gets `CTL1000 = 0`
  and `ANAR = 0x01E1`, as before.
- **The link test needs a read that succeeded.** `status != -1` is checked
  before the link bit. A failed read had every bit set, and was taken as
  link up.

`spinalhdl/src/test/scala/jop/net/`:
- **`JavaNetStack` compiles the stack once for each kind of MAC.**
  `load(gigabit)` sets `Const.ETH_GIGABIT`.
- **`EthDriverPhyTest` has eight tests.** It runs `init()` against a fake PHY
  behind the MDIO controller, on a simulated clock: 100 us for a read of
  `IO_US_CNT`, 1 us for any other access. The fake answers MDIO 100 ms after
  the release. Its link comes up 1.5 s after autonegotiation starts, at the
  best speed both ends offer.

| test | old driver | fix |
|---|---|---|
| a gigabit-only MAC is offered 1000BASE-T and no 10/100 | red (`0x01e1`) | green |
| a 10/100 MAC is offered 10/100 and no 1000BASE-T | green | green |
| a gigabit-only MAC links at 1000 with a gigabit partner | red (no PHY found: the wait took no time) | green |
| a 10/100 MAC links at 100 with a gigabit partner | red (as above) | green |
| a gigabit-only MAC with a 10/100 partner reports no link, after a timed wait | red (never restarted) | green |
| the heartbeat toggles at least every 100 ms | green | red on the first version (stopped 10,097 ms), then green |
| a PHY that stops answering is no link | red (`a link reported from reads that failed`) | green |
| the reset is held 10 ms or more, and the restart comes 100 ms to 1 s after the release | red (held 6 us) | green |

**On the boards** (NetTest; one bitstream per preset, rebuilt at 766f6682
where the RTL had changed; each with a DHCP lease):

| board | preset | MAC | inliner | result |
|---|---|---|---|---|
| Wukong | `wukongFull` | GMII | off, simple, general (3 each) | 1000M, 9 of 9 |
| Wukong | `wukongFull` | GMII | simple, restart forced to 2.6 s | 1000M once; `Link DOWN` twice |
| A-E115FB | `ae115fbDdr2Eth` | GMII | simple, general (2 each) | 1000M, 4 of 4 |
| Colorlight i9+ | `colorlightDbI9PlusEth1000` | RGMII-1000 | simple, general (2 each) | 1000M, 4 of 4 |
| Colorlight i9+ | `colorlightDbI9PlusEth` | RGMII-100 | simple (2) | 100M, 2 of 2 |
| Colorlight i5 | `colorlightDbI5Eth` | RGMII-100 | simple (2) | 100M, 2 of 2 |
| EP4CGX150 | `ep4cgx150DbFull` | MII | simple (2) | 100M, 2 of 2 |

**The final code**, with the heartbeat fix added: on the Wukong, 1000M with
a lease in 3 runs of 3 in a row. The A-E115FB got 1000M and the i9+ 100M,
each with a lease.

**After failed gigabit attempts, the Wukong's switch port stays downshifted
for a minute or two.** Run in order:

| time | image | result |
|---|---|---|
| 20:44-20:47 | final, three runs | 1000M, lease, 3 of 3 |
| 20:48-20:49 | forced into the window (2.6 s), two runs | `Link DOWN` both |
| 20:50 | final | `Link DOWN` |
| 20:51-20:53 | final, two runs | 1000M, lease, 2 of 2 |

The same happened to the first two final runs, right after the third
forced-window run. With only 1000BASE-T offered, a partner that has
downshifted gives no link until it recovers. Offered 10/100 as well, the PHY
would link at 100M, as the old driver did when it fell back, and that link
moves nothing. The fixed driver therefore reports the failure, where the old
one hid it.

The stack does not watch the link after `init()`. NetLoop starts DHCP only
if `init()` found a link, and NetTest stops at `Link DOWN`, so a link that
comes up later goes unused. Watching the link is not part of this item.

**Not changed:** the MDIO transactions still poll the busy bit at most
100,000 times. They end as soon as the PHY answers. The bound is about
20 ms at 100 MHz, longer at the slower clocks, against about 30 us for a
transaction.

## EthTest, the same day

`java/apps/Small/src/test/EthTest.java`, a GMII diagnostic from an earlier
corruption hunt, carried its own copy of the bring-up with the same counted
waits. It got timed waits too (the owner's decision): `EthDriver`'s values,
the `-1` link check, and `waitRx` as a 2 s timed wait in place of 30,000
passes (2.1 s at 100 MHz). It still offers 10/100 as well as 1000BASE-T and
prints the speed it got, which suits a diagnostic.

**On the A-E115FB,** in one run: `PHY=16 0141 0CC2` (the 88E1111), `UP`,
`1G FD`, tests A-D, `err=0 drop=0`, `Done`.
