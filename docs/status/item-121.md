# Item 121 — ~~absent devices collapse to one address, and the HAS_* flags guarding them are never read~~ — CLOSED 2026-12-08: an absent device has an address nothing answers, Const.java finds devices by type, and every driver checks its flag

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 121](../current-status.md#item-121).


**Boundary review B2 (item 110), 2026-08-31.** `ConstGenerator.scala:47-50`
resolves an absent device to `"0"`, so on a uart-only preset
(`build/wukongDdr3/.../Const.java:229-244`):

```
IO_ETH = IO_BASE + 0;  IO_SD = IO_BASE + 0;  IO_VGA = IO_BASE + 0;
IO_SD_SPI = IO_BASE + 0;  IO_VGA_DMA = IO_BASE + 0;  IO_CFG_FLASH = IO_BASE + 0;
```

— all aliasing 0x80, with `IO_MDIO = IO_ETH + 8` and `IO_USB = IO_MDIO`.

The generator's own comment says to use the `HAS_*` flags for runtime checks.
**Nothing does:** `grep -rn "HAS_ETHERNET\|HAS_SD_CARD\|HAS_VGA" java/ --include=*.java`
matches only the definitions in `Const.java` itself.
`java/net/src/com/jopdesign/net/EthDriver.java:116-202` drives `IO_ETH + 0..4`
unconditionally.

Harmless today because 0x80 decodes to nothing (`ioRdData := 0`,
`JopCore.scala:377`), so a driver for an absent device reads zeros. It stops
being harmless if I/O space fills enough for the downward packer to reach 0x80,
at which point an absent-device driver writes to a real peripheral.

**The pattern that gets this right is already in the tree**: `GC.java:595,638`
reads `IO_CARD_SHIFT` at run time and derives `genActive = USE_GENERATIONAL &&
cardShift0 != 0`, with the RTL driving `cardRdData := 0` when the preset has no
card table. A device that answers proves itself present. It is the only in-band
probe anywhere, and it is the model the other drivers lack.

**Closed 2026-12-08 — an absent device has an address nothing can ever
answer, Const.java finds each device by its type, and every driver checks that
its device is there.** Done together with [item 122](../current-status.md#item-122).

- **`IO_ABSENT`, 0x80-0x8F, is a block the allocator never hands out**
  (`JopIoSpace.ABSENT_BASE`, reserved in `IoAddressAllocator.allocate`). Every
  device a build lacks is there. It used to be `IO_BASE + 0`, safe only
  because 0x80 is the LAST address the downward allocator reaches. Six
  16-address SD controllers filled the space to 0x80, and the absent
  Ethernet controller's `IO_ETH` was then the sixth SD controller. Such a
  configuration is now refused ("I/O space full"). 16 addresses because that
  is the largest device, so `IO_MDIO` (`IO_ETH + 8`) stays inside the block.
- **Const.java finds a device by TYPE.** It looked up the NAMES `"eth"`,
  `"sdSpi"`, `"vgaDma"`, `"sdNative"`, `"vgaText"`, `"cfgFlash"`, while the
  `HAS_*` flags went by type. So a VGA DMA device named `"vga"` (as
  `QsfGenerator` and `AlteraUtilSweep` name theirs) was present, with
  `HAS_VGA` true, and `IO_VGA_DMA` was 0x80. A build may have one device of
  each such type; a second is refused by name.
- **Per-type flags** `HAS_SD_SPI`, `HAS_SD_NATIVE`, `HAS_VGA_DMA` and
  `HAS_VGA_TEXT` are new. `getInstance()` of `EthMac`, `Mdio`, `SdSpi`,
  `SdNative`, `VgaDma` and `VgaText` returns null without its device.
  `EthDriver.init()` returns false, and `send`/`receive` do nothing. The
  flags are compile-time constants, so a build with the device pays nothing.
  Before, nothing read any `HAS_*` flag. The in-band probe the item pointed
  at (`GC`'s read of `IO_CARD_SHIFT`) was not needed: Const.java is per
  build, so the flag is exact for a single-system build. A multi-system build
  shares one Const.java, and there a flag is true if ANY system has the
  device; that system-level gap is noted under item 122.
- **Removed:**
  - `IO_STATUS2`/`IO_UART2`, fixed at 0xB0/0xB1 inside the allocator's
    range;
  - `IO_USB`/`IO_USB_STATUS`/`IO_USB_DATA`, an alias of the MDIO slot.

  Only JopSim read them, and its `IO_USB_STATUS` case answered an MDIO
  status read with "UART ready" on any preset with Ethernet.
- **Every preset's present devices are where they were** (Const.java diffed
  for all 41), apart from item 122's one move.

**Guard.** `IoAllocationTest` (`jop.config`), red first on all five:

- an absent device's address is never a present device's, even with the
  space full (red: `IO_ETH` was `sd5`);
- every preset's absent devices are at `IO_ABSENT`, where no device is (red:
  no `IO_ABSENT`);
- Const.java finds a device by type (red: `IO_VGA_DMA` 0x80, device at
  0xE8);
- every driver checks its flag (red: none did);
- with item 122, every system's cores place their devices where Const.java
  says.

Guard: `IoAllocationTest`.
