# Item 103 — ~~the A-E115FB's JTAG bank is not 3.3 V~~ — CORRECTED 2026-10-13: VTREF is 3.3 V, the JTAG pins run at 2.5 V, and a bare Pico is fine either way

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 103](../current-status.md#item-103).


> **CORRECTED 2026-10-13.** The measurement below is right and its conclusion is
> not. VTREF on header pin 4 is tied to 3.3 V, while the FPGA's JTAG pins run
> from bank 1, which jumper J2 sets: 2.5 V on this board (checked 2026-10-12;
> [board doc](../boards/ep4ce115-ddr2-board.md#io-bank-voltages-jumpers-j1-j2)).
> So the README's old 2.5 V was the right number for the pins. What survives is
> the practical answer: Cyclone IV JTAG inputs take up to 4.1 V AC at VCCIO
> 2.5-3.3 V, so a bare 3.3 V Pico needs no shifter here. The LEDs are not in the
> DDR2's 1.8 V banks either: they, the console and the Ethernet pins sit in the
> jumpered banks, declared 2.5 V since 2026-10-12. This item's own lesson
> applies to it: VTREF was measured, the bank was not.

**VTREF on header pin 4 = 3.25 V** (2026-08-31). The bank is 3.3 V nominal. A
bare Pico clone should have worked on this board all along, with no level
shifting.

**What the record said instead**, in four places: "its own Pico drove 3.3 V into
a JTAG bank that is not 3.3 V"; "the A-E115FB's 1.8 V-banked JTAG"; a README row
saying 2.5 V; and a note in `pico-dirtyjtag-setup.md` saying 1.8 V. The last two
deferred to EACH OTHER about a number neither had measured — and by 2026-08-30
one of them no longer contained the figure it was being cited for.

**Where the wrong number came from.** This board genuinely has 1.8 V banks:
3 to 6 carry the DDR2 interface at SSTL-18, and `clk`, `rst_n` and the LEDs sit
in banks shared with them, which is why they take a 1.8 V I/O standard. All of
that is true and is still documented. It was attributed to the JTAG bank, which
is in neither group.

**What it cost.** The bare Pico's failure on this board was explained by
over-voltage; `fpga/a-e115fb-bram` was retired partly citing it; and a level
shifter was designed and built on that premise. The board-side JTAG plug was
later found loose (see [item 100](../current-status.md#item-100)), which is the leading candidate
for the original failure.

**The shifter was worth building anyway, for the other board.** The EP4CGX150's
bank measures 2.53 V, so a fixed-3.3 V Pico really does overdrive it — that
claim was checked and holds. The two boards' requirements were exactly inverted
in the documentation: the shifter was built for the board that did not need it
and turned out to be necessary on the one that did.

**The lesson is the deferral, not the number.** Two documents pointed at each
other for weeks and neither owned the fact. A measurement nobody had taken read
as a disagreement between sources, which is the shape that makes it survive
review.
