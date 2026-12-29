# Item 240 — ~~A program load sticks when the computer is busy for a moment~~ — CLOSED 2026-12-29: the sender hurried to catch up, and the serial bridge dropped 4,096 bytes

Its entry in the index is [item 240](../current-status.md#item-240).

> **CLOSED 2026-12-29,** the day it was found, during [item 238](../current-status.md#item-238).
>
> **Guard:** `fpga/scripts/test_download.py`, and the case `paused` of
> `.github/scripts/check-platform-run.py`, for the two programs that load a board.

---

## What was wrong

On the XC7K325T board a load stuck now and then: the whole program sent, no checksum back, and
no ready signal at the second try. The loader in the FPGA counts words, so it waits for ever if
any are missing.

The console there is a Pico 2 W, whose bridge takes bytes at USB speed and drops what its
buffer cannot hold. `download.py` therefore kept to the speed of the line. But it counted the
time from the start of the load, so after any pause of the computer's it sent at USB speed until
it had caught up; it wrote 4,096 bytes at a time, and it had no margin. `jop run`, the
platform's own loader, did the same.

## How it was found

The first case came while a new bitstream was on test, and looked like its fault. Sixty loads,
the old bitstream and the new one in turn, stuck 4 times and 10 times. So it was not the new one
alone, and the numbers could not say more.

What did was to feed a stuck board single bytes until it answered. **Each time it answered after
exactly 4,096,** one write of the sender's, on either bitstream (4 cases in 60 loads). Nothing
else was wrong with the load.

## Now

Each write is 256 bytes and has its own time, 2 % more than the line takes, counted from the
write before it. A pause is lost time and no more. `jop run` the same, with 512 bytes.

| | Before | After |
|---|---|---|
| 60 loads with the FPGA programmed before each | 14 stuck | 0 |
| `test_download.py`: a bridge that drops, a computer that pauses | 3 of 4 tests red | green |
| `check-platform-run.py`: `jop run` stopped for 0.2 s | 29,889 bytes ahead of the line | under 2,048 |
