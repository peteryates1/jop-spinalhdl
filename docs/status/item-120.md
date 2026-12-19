# Item 120 — ~~`Const.java`'s dependencies omit every file that decides an I/O address~~ — FIXED 2026-08-31

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 120](../current-status.md#item-120).


**Boundary review B2 (item 110), 2026-08-31.** `java/Makefile:47-52`:

```
$(CONST_JAVA): $(CONST_STAMP) \
               .../jop/generate/ConstGenerator.scala \
               .../jop/config/JopConfig.scala \
               .../jop/config/JopCoreConfig.scala
```

Missing: `jop/io/IoAddressAllocator.scala` (the packing rule),
`jop/io/DeviceTypes.scala` and `jop/config/DeviceInstance.scala` (every device's
`addrBits`), and `jop/memory/JopMemoryConfig.scala` (`JopIoSpace` — `SYS_BASE`,
`UART_BASE`, `CARD_BASE`, `ZERO_BASE`).

The RTL is regenerated from Scala on every build. `Const.java` is not. Change
`SdNative.addrBits`, or move `CARD_BASE`, and the hardware moves while
`Const.java` reports "Nothing to be done".

**Exactly the shape of item 60's `.sdc`**: a generated artefact whose
prerequisites omit an input that determines its content, so it is written once
and then silently stale. The observable failure is `TROUBLESHOOTING.md`'s first
entry — reads and writes land on the wrong device, the board looks dead, and
nothing goes red.

Confirmed by reading the Makefile. The stamp at `java/Makefile:29-33` already
exists to catch preset staleness; this is the same fix over a wider input set.
