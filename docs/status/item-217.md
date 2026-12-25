# Item 217 — ~~The network stack does not watch the link after `init()`: a link that comes up later, or drops and returns, goes unused~~ — CLOSED 2026-12-25: `NetLoop.poll` reads the PHY every 500 ms; a link that comes up after `init()`, or returns, gets a DHCP lease about 0.5 s after the stack sees it, and NetTest, DhcpTest and HttpServer wait for a link

Moved out of `docs/current-status.md` on 2026-12-25 when it closed ([item 155](../current-status.md#item-155)): its entry in the index is [item 217](../current-status.md#item-217).

> **CLOSED 2026-12-25.**
> - **The gap.** `EthDriver.init` waits 10 s for a link, and nothing looked
>   again: NetLoop started DHCP only if `init()` found a link, and NetTest,
>   DhcpTest and HttpServer stopped at `Link DOWN`. On the Wukong, after
>   failed gigabit attempts, the switch port stayed downshifted for a minute
>   or two, and the link that came back went unused
>   ([item 214](../current-status.md#item-214)).
> - **The fix.** `NetLoop.poll()` reads `IO_US_CNT` and, every 500 ms,
>   reads BMSR in `watchLink()`, out of line: once while the link is up, so
>   the latched-low link bit shows a drop since the last look; twice while
>   it is down, so the link is seen within one look. -1 and 0xFFFF are no
>   link. A change is printed (`Link UP 1000M`, `Link DOWN`). A drop stops
>   DHCP and gives up the address (`NetConfig.ip` = 0). A link that comes
>   up starts DHCP one look later. NetTest (v4), DhcpTest and HttpServer
>   print `Waiting for the link` and wait. `EthDriver.init` is unchanged.
> - **A new link carries nothing at first.** With DHCP started at the look
>   that saw the link, its first DISCOVER went unanswered when that look
>   came 88-162 ms after the PHY's own link bit rose on the Wukong, 29 ms
>   on the i9+, and the lease waited 4 s; from 309 and 94 ms on, it was
>   answered. Hence the one-look wait.
> - **The tests.** `LinkWatchTest`, 13 tests: `NetLoop` and NetTest against
>   `FakeEthernet` (a latched-low BMSR, a link that carries nothing for its
>   first 0.25 s, a DHCP server, a simulated clock). Before the change 12
>   are red; each of seven mutations of the fix is caught.
> - **The boards** (final code, the link held down from software by
>   measurement builds that power the PHY down through MDIO): late links
>   and returns leased in 26 of 26 runs and cycles, 513-539 ms after
>   `Link UP`; the normal case 4 of 4 on each board, 11-33 ms.
> - **Not shown:** the field case itself. Reproduced on the Wukong, the
>   link stayed down 8.5 minutes while the PHY kept offering 1000BASE-T,
>   and came back only after 3.4 minutes with the PHY held in reset.
>
> **Guard:** `LinkWatchTest` (`spinalhdl/src/test/scala/jop/net/`), in CI's
> simulation-tests job (`jop.net.*`). It fails a stack that does not start
> DHCP for a link that comes up after `init()` or returns, sends DHCP into
> a link that is down or one under 0.4 s old, keeps the address while the
> link is down, misses a drop between two looks, needs more than half a
> second to see a link, reads the PHY more often than every 250 ms or less
> often than every second, takes 0xFFFF for a link, touches a static
> address, or a NetTest that stops at `Link DOWN`.

## Raised 2026-12-24 by item 214

Item 214 fixed `EthDriver.init`'s PHY bring-up and recorded the gap:
NetLoop started DHCP only if `init()` found a link, and NetTest stopped at
`Link DOWN`. After failed gigabit attempts the Wukong's switch port stayed
downshifted for a minute or two; `init()` reported `Link DOWN`, NetTest
stopped, and the link recovered unused.

## The fix (2026-12-25)

`java/net/src/com/jopdesign/net/`:
- **`NetLoop.poll()`** reads `IO_US_CNT` and compares it with the next
  look's time; every 500 ms (`LINK_POLL_US`) it calls `watchLink()`. That
  is the whole cost in a poll: `poll()` is 216 bytes, from 198. The
  170-byte `watchLink()` stays out of line, past the general inliner's
  48-byte limit; a first version called a 46-byte `EthDriver.readLink`,
  which the inliner copied into `poll()` (298 bytes).
- **`watchLink()`** reads BMSR through `EthDriver.phyRead(1)`. The link bit
  latches low (IEEE 802.3 22.2.4.2.13): after the link has been down at any
  time since the last read, it reads 0 once. So BMSR is read once while
  the link is up, and a drop since the last look shows, even one the
  stack did not see happen; twice while it is down, for the link as it is
  now. A read of -1 (the controller's timeout) or 0xFFFF (no PHY
  answering) is no link.
- **A change** is printed, `Link UP 1000M` or `Link DOWN`, and
  `NetLoop.linkUp` follows it. With `NetConfig.useDhcp`, a drop calls the
  new `DHCP.stop()`: no transmissions, `NetConfig.ip` = 0. A link that comes
  up starts `DHCP.start()` at the next look, if it is still up.
- **`NetLoop.init()`** prints what `EthDriver.init` found. With a link it
  starts DHCP at once, as before (`EthDriver.init` waits 1.75 s after the
  link comes up); without one it calls `DHCP.stop()`, so there is no
  address, where the static default 192.168.0.123 used to stand.
- **TCP** connections are left to their own timers; ARP is unchanged; a
  static address is left alone.

`java/apps/Small/src/test/`: NetTest (now v4), DhcpTest and HttpServer
print `Waiting for the link` and wait for one, however long. NetTest's 30 s
lease limit counts from the link, and it prints each lease, also a new one
after a drop, with the time since the stack's `Link UP`:
`IP=192.168.0.230 (17 ms after Link UP)`. NetTest's image on `wukongFull`:
21,503 words, 221 more than before.

## A new link carries nothing at first (2026-12-25)

The first version started DHCP at the look that saw the link. On the
Wukong, two drop-and-return runs of four leased 4,020 ms after `Link UP`:
the first DISCOVER got no answer and its 4 s retransmission did. A
diagnostic build -- DHCP and link events timestamped, eight PHY
power-down and release cycles per boot, the PHY's own real-time link bit
(RTL8211 register 17 bit 10, BCM5461x 0x19 bit 2) polled beside the
watch -- measured it:

| board | the watch saw the link, after the PHY's bit | lease after `Link UP` |
|---|---|---|
| Wukong, RTL8211EG, 1000M | 88, 112, 162 ms | 4,015-4,024 ms (DISCOVER resent) |
| Wukong | 309, 320, 345, 348, 384 ms | 18-20 ms |
| i9+, B50612D, 100M | 29 ms | 4,048 ms |
| i9+ | 94, 134, 288, 347, 349, 485, 498 ms | 39-40 ms |

The MAC counted no receive error or drop in any cycle, so the frames were
lost outside it, on the wire or in the switch; which direction was not
established. `EthDriver.init` never met this: it waits 1.75 s after the
link comes up. The fix waits one look: DHCP starts 0.5-1 s after the link
came up. With it, the same runs: 8 of 8 on each board, 513-522 ms (Wukong)
and 532-539 ms (i9+) after `Link UP`, 527-1,037 ms after the PHY's bit --
including looks 14 and 30 ms after it.

## The tests

`spinalhdl/src/test/scala/jop/net/`:
- **`FakeEthernet`**: the far side of `JavaNetStack`'s shim -- a
  microsecond clock (50 us a clock read, 1 us another access), the MDIO
  controller and a PHY whose link follows a cable schedule and comes up
  1.5 s after autonegotiation starts or the cable returns, BMSR's link bit
  latching low, a link that carries nothing for its first 250 ms, the MAC,
  and a DHCP server that offers 192.168.0.77.
- **`JavaNetStack`** can compile an application with the stack
  (`apps`, `appSource`): NetTest runs on the host.
- **`LinkWatchTest`**, 13 tests:

| test | before item 217 | first version (no one-look wait) | fix |
|---|---|---|---|
| a link up after init's 10 s: a lease within 1.5 s, five phases | red (no DHCP) | red (4,201 ms) | green |
| no DISCOVER in a new link's first 0.4 s, five phases | red (no DISCOVER) | red (98 ms) | green |
| `Link UP` within half a second, five phases | red | green | green |
| with DHCP and no link at init, no address | red (192.168.0.123) | green | green |
| a drop and return: a lease within 1.5 s; no address while down | red | red (4,032 ms) | green |
| DHCP sends nothing while the link is down | red (5 DISCOVERs) | green | green |
| a drop while nothing polls is seen (latched low) | red | green | green |
| the PHY read at least every second, at most every 250 ms | red (0 reads) | green | green |
| a PHY that stops answering (0xFFFF) is no link | red | green | green |
| a static address: changes reported, address kept, no DHCP | red (no report) | green | green |
| NetTest waits for a late link and gets its address | red (stops at `Link DOWN`) | green | green |
| NetTest with a link at init, as before | green | green | green |
| NetTest prints the new address after a drop | red | green | green |

Mutations of the fix, each caught by at least one test: no 0xFFFF check;
BMSR always read twice (the drop while nothing polls); read once while
down (half a second, late-link lease); `DHCP.stop()` keeping the address
(5 tests); DHCP started at the first look (3 tests); a 2 s or a 100 ms
look. `EthDriverPhyTest`'s 8 tests, item 214's guard, stay green.

## On the boards (2026-12-25)

The Wukong (`wukongFull`, RTL8211EG, GMII 1000M, WNS +0.098 ns) and the
Colorlight i9+ (`colorlightDbI9PlusEth`, B50612D, RGMII 100M, WNS
+0.335 ns), bitstreams built in the branch. Nobody can replug a cable, so
measurement builds hold the link down from software: they power the PHY
down through MDIO (BMCR 0x1800) and release it (BMCR 0x1200). The final
code (1faa9eb2's stack), each lease timed from the stack's `Link UP`:

| case | held down by | Wukong, 1000M | i9+, 100M |
|---|---|---|---|
| normal, production NetTest | -- | 4 of 4: 11, 17, 18, 19 ms | 4 of 4: 29, 29, 31, 33 ms |
| late: `init()` reports `Link DOWN` | a stack copy: `init()` powers the PHY down in place of its restart, releases it as it returns | 3 of 3: 518, 519, 519 ms | 3 of 3: 538 ms each |
| drop and return | a NetTest copy: 10 s after `Ready`, 15 s | 2 of 2: 514, 520 ms | 2 of 2: 534, 538 ms |
| eight in one boot | the same, 12 s each | 8 of 8: 513-522 ms | 8 of 8: 532-539 ms |

Every late run printed `Link DOWN`, `Waiting for the link`, then the
watch's `Link UP`. The PHY's own link bit rose 2.6-4.7 s after a release.

## The field case, tried on the Wukong

Item 214's state was reproduced with its measurement build, which restarts
autonegotiation 2.6 s after the PHY reset. Two such runs, then the
production NetTest, each reported `Link DOWN` and saw no link in 120, 120
and 240 s: the link stayed down at least 8.5 minutes while the PHY kept
offering 1000BASE-T, with a few seconds of reprogramming between runs.
The board was then programmed with no application, which holds the PHY in
reset, for 3.4 minutes, and the next production run linked at 1000M at
init (lease 17 ms after `Link UP`). So in this trial the watch had no late
link to catch: the link came back after a quiet wire. Item 214 had seen it
come back within a minute or two, across reprogramming gaps. One trial;
what clears the switch port's state is not established.

## Not changed, and not shown

- **DHCP after a link returns is a fresh DISCOVER**, not RFC 2131's
  INIT-REBOOT for the old address. This server gave the same address every
  time.
- **No PHY found at init** (`phyAddr` -1): the watch reads -1 and the
  applications wait for a link for good. There is no rescan.
- **Only the Wukong and the i9+ were run** (the others were in use). The
  i5, the EP4CGX150 (MII), the A-E115FB and the i9+'s gigabit preset run
  the same stack and were not tried. On MII the PHY drives TX_CLK, so a
  PHY powered down, as the measurement builds do, could stall a send; a
  pulled cable leaves it running.
- **A TCP connection across a drop** was not tried on a board. Its
  address goes and comes back with the lease; its own retransmissions
  carry it or abort it.

## On every Ethernet preset, with item 179's null check (2026-12-25)

Main at 3a3d8cf1, the link watch and the general inliner's null check both
merged. The production NetTest got a lease on every Ethernet preset, the
time counted from the stack's `Link UP`:
- EP4CGX150: 100M, 26 ms;
- Wukong: 1000M, 17 ms;
- A-E115FB: 1000M, 25 ms;
- i9+: 100M, 28 ms; its gigabit preset 1000M, 29 ms;
- i5: 100M, 38 ms.
