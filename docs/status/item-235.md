# Item 235 — ~~Three settings that nothing builds, and a display simulation that shows nothing~~ — CLOSED 2026-12-28: gone, checked, and a fault in the display itself found

Its entry in the index is [item 235](../current-status.md#item-235).

> **CLOSED 2026-12-28,** the day it was opened, out of the review of the documents
> ([item 234](../current-status.md#item-234)).
>
> **Guard:** `ConfigTomlTest` (every setting is read by something), `VgaTextTest` (what each
> of the 2,400 cells shows), and `JopVgaBramSim` in CI (a program's text, off the screen).

---

## The settings

`arbiterType = "Tdma"` in a system, and `interconnect` and `monitors` in a design, were read
from a preset and used by nothing. No preset set them. They are removed, with their types,
rather than refused: what is not built should not have a name in a design, and the arbiter
with time slots is in the [comparison with the original](../architecture/gap-analysis-vs-original-jop.md)
as missing.

`ConfigTomlTest` now looks for each setting's name in the hardware and the generators, apart
from where it is declared or given by name. A setting whose name many things share would
pass whatever became of it. The debugger's own settings had been left out of the classes that
test covers, and are in it now.

## The simulation, and four faults one behind another

1. **`VgaTopWiring` looked its device up by a fixed name**, so the design did not elaborate
   (fixed with item 234).
2. **The program was linked for a design without a display.** The simulation now runs a real
   preset, `ep4cgx150DbFull`, with its memory in block RAM, and the program linked for it.
   For that an Ethernet device in a simulated top gets clocks from outside, as the display's.
3. **The simulated monitor drew one frame**: its line counter ran on past the bottom and
   never came to the top again. So the window had shown at best a torn first picture.
4. **The display was wrong.** A cell's address is `row * 80 + col`. To close timing it became
   two shifts and an add on 2026-03-18 (`5f884f3a`), and the add dropped its carry: cell
   2,048 and on, row 25 from column 48 and rows 26 to 29, were the first cells again, for
   writing and for showing. What a program wrote there appeared at the top, over what was
   there. The photograph in the documents is of February, before it.

The fourth was found by reading the text back off the simulated screen. `VgaTextTest` had ten
tests, of registers and timing; none looked at what a pixel shows. The new one writes the
whole screen by cursor and by position, scrolls and clears it, and reads each back. Red on
the old address, on a monitor that does not start again, and on a setting nobody reads.

The address is formed with less logic than before the fault, eight bits added and the low
four passed through. `ep4cgx150DbFull` meets timing, +0.102 ns (+0.088 before). With a first
version, a plain wider add, its default placement missed a hold time by 0.027 ns, on the
Ethernet's receive buffer and not on the display; two other placements met. **No board with a monitor was at hand**: the fix is
proved in simulation, not seen on a screen.
