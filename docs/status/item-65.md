# Item 65 — ~~Both SD exercisers fail on hardware, and it is not the conversion~~ — CLOSED 2026-11-01: both pass on a cold card; five defects, two in the controllers, three in the exercisers

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 65](../current-status.md#item-65).


**Found 2026-08-25**, first hardware run of the converted SD exercisers on the
EP4CGX150 + DB v4 with a card in the slot.

| | T1:DETECT | INIT | T2:WRITE | T3:READ |
|---|---|---|---|---|
| SD native (4-bit) | PASS | **FAIL** `0x41` | PASS | PASS |
| SD over SPI | PASS | **FAIL** | FAIL | FAIL |

`dbgStep 0x41` is **ACMD41 timeout — no response**, after 0xac8 (2760) retries.
`docs/peripherals/db-fpga-sd-card.md` records all four passing, so this is a
change from a state that once worked.

**It is NOT the build-tree conversion.** The only functional difference that
conversion introduced was the clock: the hand-written project built against the
60 MHz `dram_pll.vhd` while the top declared 80 MHz, and the converted flow
generates a PLL that matches its declared 80. Rebuilt at **60 MHz** — the
historical frequency — and the failure is IDENTICAL, same code and same retry
counts (0x588 then 0xac8). Pins were already proven identical to the
hand-written `.qsf`, and the SDRAM exerciser on the same board, same generated
PLL and same generated project passes all three of its tests.

**The odd part, and where to start.** Native reports INIT failed yet WRITE and
READ then pass — so the card is demonstrably working. Either the ACMD41 check is
reporting a false failure (the same shape as bug 27, where T2:WRITE reported
FAIL on a write that had succeeded), or INIT recovers through a later path and
the verdict is stale. The SPI exerciser failing everything after DETECT is a
different symptom and may not share a cause.

**Confound worth eliminating first**: an SD card latches SPI mode until it is
power-cycled, and the SPI exerciser was run before the native one. The native
result was reproduced on a second run, so it is not order-dependent within
native, but neither exerciser has been run from a cold card.

Not chased further here -- this session's task was the build port, and the
conversion is cleared.

**Closed 2026-11-01** on the EP4CGX150 + DB V4, every run from a power-cycled
card (an SD card left in SPI mode stays there until power-off, which is what
the August "confound" was).

*Native.* On a cold card the native exerciser passed INIT and failed WRITE and
READ on every loop -- the inverse of August. August's INIT FAIL was the card
still in SPI mode from the SPI run; its WRITE/READ PASSes were false: T2
checked only the data CRC flag, and T3 compared the FIFO memory, which T2 had
just filled with the expected pattern and a read that receives nothing leaves
alone. The real defect was **SdNative's write start bit inside NWR**: driven one
SD clock after the CMD24 response, where the spec asks for two. The Java
driver never hit it (software is slow); the exerciser always did. Fixed in
`SEND_START`; the exerciser now fails on timeouts and short reads and prints
the status. 3122 loops, all PASS.

*SPI.* CMD0 got no answer at all. Two defects in turn: **SdSpi moved MOSI on
the edge that raised SCLK** (zero hold time at the card; `SdSpiTest` was
written around it), and **the exerciser sent each command straight after the
last response byte** -- on a cold card CMD8 came back 0x05 (illegal), later
responses arrived 2-3 bits off the byte boundary, and the card answered nothing
more until power-off. One idle 0xFF byte before every command fixes both the
alignment and the wedge. Then two waits shorter than the spec: ACMD41 (1000
rounds, ~0.7 s; this card took up to >1000) and the read token (~5 ms; SDHC
allows 100 ms). 3028 loops, all PASS. The first-read-after-power-up case is
not re-run under the new token limit.

*Found on the way.* The Java `SdNative` driver read card presence from bit 8
(the RTL's fifoEmpty) -- fixed and held to the RTL by a test. And the
`ep4cgx150DbFull` rebuild missed timing by 0.259 ns on the VGA reset
synchronizer's input: the .sdc grouped the VGA pixel clock (PLL c3) with the
80 MHz system clock. c3 now has its own asynchronous group; the rebuild met
timing (+0.109 ns) and HttpServer still mounts the card's FAT32 and serves it
(the exercisers' block-1000 writes left the filesystem intact).

Guard: `spinalhdl/src/test/scala/jop/io/SdNativeTest.scala`
(`SdNative_write_waits_nwr`, `SdNative_java_status_bits_match_rtl`),
`spinalhdl/src/test/scala/jop/io/SdSpiTest.scala`
(`SdSpi_mosi_holds_across_sclk_rise`),
`spinalhdl/src/test/scala/jop/config/GeneratedConstraintsTest.scala` (VGA
pixel clock asynchronous); the exercisers' protocol fixes have no simulation
-- they are checked on hardware only.
