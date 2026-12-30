# Item 238 — ~~JOP should read the FPGA's temperature and supply voltages~~ — CLOSED 2026-12-29: the device `xadc`; and the shutdown at 125 °C, which had been off, works

Its entry in the index is [item 238](../current-status.md#item-238).

> **CLOSED 2026-12-29,** the day it was opened (owner).
>
> **Guard:** `XadcTest` (the reader and the registers), `XadcDesignTest` (one sensor in a design,
> never reset, and the memory controller has its temperature), and
> `java/apps/Small/src/test/XadcTest.java`, in JopSim, on the RTL and on a board.

---

## What there is

Every Xilinx 7-series FPGA has one sensor, the XADC. `hw.periph.XadcSensor` has it and reads it
all the time; the device `xadc` shows what it has read: the temperature, VCCINT, VCCAUX and
VCCBRAM, the highest or lowest of each, and the sensor's alarms. `xc7k325tDdr3` has the device,
and the switch `xadc` gives it to any other one-system preset of a 7-series board. How to use it is in the
[programmer's guide](../programmers-guide.md#available-devices).

**The memory controller needs the temperature too.** In a DDR3 design the MIG moves its timing
with it, and until now had the sensor to itself. Now every board's `mig.prj` leaves the sensor to
the design (`XADC_En` off), and the design gives the MIG the temperature, with the device or
without. So:

- **Nothing resets the sensor's reader.** The MIG runs on while JOP is in reset, and would move
  its timing for a chip at -273 °C.
- **The temperature is the average of 16 samples,** as the MIG's guide (UG586) asks. It is new
  every 0.17 ms or so by the sensor's clock. The guide asks for 0.12 ms, and allows an average of
  64 samples, which takes longer than either.
- **A MIG made before this does not fit:** Vivado stops with "`device_temp_i` does not exist".
  Make it again (`create-ip`, or `ddr3-create-ip`); on the Wukong generate its profile first.

## The shutdown was off

The Kintex board's page said since that morning that the FPGA shuts down at 125 °C, because its
constraints ask for it. It would not have. The sensor's own setup can turn that signal off, in
bit 0 of its register 41h, and the MIG's does: it writes `2FFF`. Read on the running chip over
JTAG. **Every DDR3 bitstream built before this has it off.**

The design's setup keeps it on, and it was tried. With a program printing on the XC7K325T, the
limit was moved over JTAG to 40 °C, the chip being at 43:

| | Bitstream from before | Now |
|---|---|---|
| Register 41h | `2FFF` | `2EF0` |
| Limit at 40 °C | the program ran on | silent at once; DONE, GWE and the clocks' locks all 0 |
| Limit back, loaded again | — | runs as before |

The bitstream setting `OVERTEMPPOWERDOWN` is needed as well, and only the XC7K325T's
constraints have it.

## Checked

| Board | Slack | Temperature | Tests |
|---|---|---|---|
| XC7K325T | +0.961 ns, as before | 43 °C; JTAG says the same | `XadcTest`; DoAll 75 of 75, three times; DeepAll 5 of 5; `MemSoak` 0 wrong |
| XC7A100T, DB V5 | +0.362 ns | 56 °C | the same |
| Alchitry Au | +0.272 ns | **86 to 89 °C** | DoAll 75 of 75. `XadcTest` reads the sensor and reports it hot, as it should. With a heat sink, 2026-12-30, 64 to 75 °C and all the tests: [item 239](../current-status.md#item-239) |
| Colorlight i9+, `colorlightDbI9PlusSdram xadc`: no DDR3, so the sensor is there for the device alone | +3.836 ns | 49 °C | `XadcTest`; DoAll 75 of 75; DeepAll 5 of 5 |
| Wukong, `wukongDdr3 xadc` | +0.245 ns | 43 °C at the start, 60 °C after an hour of tests, at most 62 °C | the same as the XC7A100T (2026-12-30) |
