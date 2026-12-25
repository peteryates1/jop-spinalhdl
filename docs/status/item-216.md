# Item 216 — Platform plan step 2: boards as their own concern

Journal split out of `docs/current-status.md` on 2026-12-25.
Summary and current state: [item 216](../current-status.md#item-216).

---

## The litex-boards cross-check is a test (2026-12-24)

**What it does.** `hw.LitexBoardsTest` compares the board layer with
litex-boards, as the hand check of 2026-12-22 did, and CI's simulation-tests
job runs it (`hardware/testOnly hw.*`).
- **LiteX's side** is a committed fixture,
  `hardware/src/test/resources/hw/litex-boards-pins.tsv`: 826 facts from the
  ten LiteX descriptions of our boards, from litex-boards `a32bc4da`.
- **The extraction script** is `hardware/scripts/litex_boards_pins.py`. It
  parses LiteX's Python as text and never imports or runs it. It leaves out
  76 named entries, each with its reason, and stops if one matches nothing.
- **The licence.** The fixture is BSD-2-Clause and carries the source files'
  notices and litex-boards' licence (`LICENSES/BSD-2-Clause.txt`,
  THIRD-PARTY.md).

**What it compares:** 817 pins and 9 clock frequencies on 11 boards.

| board | pins compared |
|---|---|
| EP4CGX150 core | 156 (both headers and 48 on-board pins) |
| XC7A100T core | 112 |
| DB_FPGA V4 | 85 |
| DB_FPGA V5 | 70 |
| Wukong | 57 |
| Colorlight i5 | 83, its ext board's console included |
| Colorlight i9+ | 186, 106 of them SODIMM pins |
| Alchitry Au V2 | 12 |
| MAX1000 | 49 |
| A-E115FB | 7 |

Every pin of ours is compared or listed with its reason. So is every board in
`object Board`; five have no LiteX counterpart.

**Five differences are known,** and each is stated exactly, so a change on
either side fails the test, the difference going away included.
1. LiteX's DB_FPGA VGA colour bits are reversed (V4 and V5).
2. LiteX's V5 names the PHY reset `int_n`.
3. The A-E115FB's A11 clock is 100 MHz here and 27 MHz in LiteX.
4. **New:** the i5's SDRAM data lines are numbered differently; they are
   compared as a set.
5. **New:** the EP4CGX150's SDRAM clock is on E22 here and on J23 in LiteX.
   QMTECH's reference names J23 `sdram_clk_sample`, and our SDRAM has run on
   E22 since 2026-02. This is not checked against the schematic.

**Proved red.**
- With no known differences listed, five boards failed on exactly those.
- Eight scratch edits, each alone, failed with their own messages:
  - a wrong header pin in Board.scala;
  - a wrong fixture pin;
  - a stated difference changed;
  - a renamed one gone;
  - an i5 data ball off the bus;
  - an uncompared new device;
  - an over-broad exemption;
  - an unlisted board.

**Also fixed:** two stale header numbers in `hw.ClockCapablePins`. RX_CLK
and TX_CLK are J3:37 and J3:22. That text reaches no generated constraint
file; every snapshot is unchanged.

**Not caught, by design:** the V5's `TXD1`/`RXD1` naming. LiteX gives the
RP2040's pins no direction, so the test pairs them by GPIO.

Guard: `hw.LitexBoardsTest`, in CI's simulation-tests job.
