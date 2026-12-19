# Item 109 — ~~`wukongFull` has never been rebuilt since the frem fix~~ — CLOSED 2026-08-31, DoAll 66/66

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 109](../current-status.md#item-109).


> **The closure test was run and it passes.** `wukongFull`, all four compute
> units, `bytecodes "*" -> "hw"`, DDR3 at 100 MHz: timing **MET (WNS +0.349 ns,
> WHS +0.048 ns)**, `Download OK (checksum 0xe3b17aaa)`, and DoAll
> **66/66 with zero failures**, ending `JVM exit!`. `FloatTest ok`,
> `FloatField ok`, `FloatArray ok` — the three that died before.
>
> This is the first time this preset has ever passed DoAll.
>
> **A false start worth recording.** The first attempt streamed all 288 KB, then
> `Checksum timeout: got 0 bytes` and the board went unresponsive. It was not
> the fix and not the baud: `wukongFull` deliberately declares 1 Mbaud rather
> than the 2 Mbaud default (a measured CH340N limit, documented in the preset),
> and the ready handshake had already succeeded at that rate. Downloading
> HelloWorld to the same bitstream gave 889 clean lines, which isolated the
> board as healthy; a reprogram and retry then passed. Transient, cause not
> established — if it recurs on a 288 KB image, that is the thread to pull.

[Items 69/74](../current-status.md#item-69) were closed on 2026-08-31 having proven the MECHANISM:
generating `Const.java` for `wukongFull` gives `SUPPORT_FLOAT = false` before the
registry change and `true` after.

**The closure test was not run.** `wukongFull` has not been built, programmed or
put through `DoAll` since. The claim that it now passes is an inference from the
flag, not an observation of the board — and this project's own record is that a
mechanism proven in isolation is not the same as a design that runs.

Cheap to close: `make -C fpga/qmtech-xc7a100t-wukong ddr3-build DDR3_CFG=wukongFull`,
then program and run DoAll. Until then item 69 should be read as "cause found and
fixed", not "preset works".
