# Item 239 — ~~The Alchitry Au's FPGA runs at 86 to 89 °C, past the 85 °C its grade is made for~~ — CLOSED 2026-12-30: it has a heat sink

Its entry in the index is [item 239](../current-status.md#item-239).

> **CLOSED 2026-12-30.** The owner put a heat sink of 20 x 20 x 10 mm on it, as on the QMTECH boards.
>
> **Guard:** `Small/XadcTest` fails if the chip is past 85 °C, as it did on this board.

---

**Opened 2026-12-29,** found by the first program that could read the temperature
([item 238](../current-status.md#item-238)). It had no heat sink: under the IO board that sat on
top there is no room for one. The owner took that board off the same day.

| `auSerial xadc`, one core at 100 MHz | Temperature |
|---|---|
| Under the IO board | 86 to 88 °C, at most 89.5 |
| In the open | 86 °C, at most 86.4 |
| **With the heat sink, in the open** | 64 °C at the start, 73 °C after an hour and 40 minutes of tests, at most 75 |

**Tested with it, 2026-12-30:** `XadcTest`, all its checks; DoAll 75 of 75, three times; DeepAll
5 of 5; `MemSoak` wrote and read back all 234 MB three times, 0 wrong
([item 236](../current-status.md#item-236)).

The heat sink does not fit under the IO board.
