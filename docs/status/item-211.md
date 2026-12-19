# Item 211 — ~~The Ethernet and VGA drivers restate their RTL's register bits, and nothing ties the copies~~ — CLOSED 2026-12-19: one definition per map, the RTL decodes by it, Const carries it, the drivers and apps use it

Moved out of `docs/current-status.md` on 2026-12-19 when it closed ([item 155](../current-status.md#item-155)): its entry in the index is [item 211](../current-status.md#item-211).

> **CLOSED 2026-12-19.** `jop.io.DeviceRegisters` is the one definition of
> four register maps -- `MacRegs`, `MdioRegs`, `VgaTextRegs`, `VgaDmaRegs`,
> and `EthRegs` (the MAC/MDIO split, `IO_MDIO = IO_ETH + 8`): each
> register's address and its driver field, each flag's bit, each field's
> position and width, and VGA text's reset palette by colour name.
>
> - **The RTL decodes by it** (`Mac`, `Mdio`, `Eth`, `VgaText`, `VgaBmbDma`).
>   Verilog for `ep4cgx150DbFull`, `ep4cgx150DbV5Mii` (RX capture),
>   `ep4cgx150DbVgaDma` and `colorlightDbI9PlusEth1000` (UDP echo) is
>   identical apart from condition names that carry source line numbers and
>   MDIO's interrupt-pending word, now built bit by bit (same bits, same
>   places); memory images identical.
> - **Const.java carries it**: `<DEV>_REG_*` offsets, flag masks,
>   `_SHIFT`/`_MASK` per field, `VGA_COLOR_*`.
> - **The drivers and every app use it**: `EthMac`, `Mdio`, `VgaText`,
>   `VgaDma`, the TCP/IP stack's `EthDriver` (33 sites), and `EthTest`,
>   `EthRxDiag`, `EthCapDiag`, `PhyRegs`, `VgaTest`, `VgaDmaTest` -- about
>   110 offsets, bits and field packings by number. PHY register bits (IEEE
>   BMSR/PHYSR) and frame data stay literal: they are not this map. Images
>   built from the old and new Java against the same Const differ by 0-5
>   words, the `<< 0` a field at bit 0 now carries; NetBench and VgaDmaTest
>   are byte-identical. The host-side net tests compile EthDriver against
>   the same constants.
>
> **Found on the way:** `VgaText.java` declared two registers, `hTextStart`
> and `vTextStart` (10, 11), that the RTL never had -- added Java-side only
> on 2026-03-26 (02eea4f5); their setters wrote to nothing and nothing
> called them. Removed (owner, 2026-12-19); overlay positioning would be an
> RTL feature of its own. And the capture's mode bit is bit 0 written but
> bit 1 read -- the map names both (`CapArm.MODE`, `Cap.MODE`).
>
> **Cost, and its follow-up:** every Const constant takes a word of each
> image's static-field area, read by nothing (javac inlines them), so the
> 117 new constants add 117 words (468 bytes) per image. The linker should
> allocate none for a compile-time constant: [item 212](../current-status.md#item-212), which
> recovers these and the 122 Const already cost.
>
> Verified: `jop.io.*`, `jop.net.*`, `jop.config.*` 555/555;
> `make check-build`; a cold compile (a `case class Reg` in `jop.io`
> clashed with SpinalHDL's `Reg` in every file importing both -- the
> incremental build had hidden it; renamed `IoReg`).
>
> Guard: `jop.io.DeviceRegisterMapTest` -- Const carries every map; each
> driver's `volatile` fields are the map's registers in address order (red
> on VgaText's two extra); the drivers define no flag or field by number;
> no Java source addresses these devices by `IO_X + n` or tests a bit read
> from them by number (red on 108 sites in 7 files); the RTL's
> `switch(bus.addr)` blocks decode by name (red on all four).


**Filed 2026-12-19** from item 52's audit. `EthMac.java` (`STATUS_TX_FLUSH`,
`STATUS_TX_READY`, `STATUS_RX_FLUSH`, `STATUS_RX_VALID`, `CTRL_*`),
`VgaText.java` and `VgaDma.java` in `java/runtime/src/jop/com/jopdesign/hw/`
define their devices' register bits by hand, against `jop/io/Eth.scala`,
`VgaText.scala` and `VgaBmbDma.scala`. `SdNative.java`'s status bits are
already held to the RTL (`SdNativeTest`, "SdNative_java_status_bits_match_rtl");
the other three have no such check, so an RTL change to a bit compiles,
boots, and drives the device wrong.

The fix is item 192's pattern: one definition per register map, the RTL and
`ConstGenerator` (or a test) holding the Java side to it.
