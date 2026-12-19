# Item 106 — ~~the device map is keyed by raw strings in three places~~ — CLOSED 2026-12-08: every device is found by its type; there were 23 sites

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 106](../current-status.md#item-106).


`BoardDesign.scala:175` is `Map[String, DeviceInstance]`. Two consumers still
match literals rather than `DeviceType.key`:

- `JopConfig.scala:1425` — `filter { case (k, _) => k == "uart" }`. A preset
  naming its UART entry anything else yields an EMPTY device map, which is
  valid: the design elaborates with no UART and no UART constraints.
- `JopConfig.scala:596` — `sys.devices - "vgaText"`, a silent no-op if the key
  differs, which would leave `ep4cgx150DbVgaDma` instantiating both VGA drivers.
- `HwVerifyDescriptor.scala:129` uses the key but as a literal.

Every producer currently writes `"uart"`, so nothing is broken. This is the
surviving family of the `"eth"` / `"ethernet"` bug (item 66), which emitted no
error and simply left the Ethernet clock group out.

**Closed 2026-12-08 — a device is found by its TYPE, never by the name a
preset gave it.** The family of item 66's `"eth"`/`"ethernet"` and item 121's
Const.java lookup.

- **There were 23 sites, not three.**
  - The item's three: `uartOnly`'s `k == "uart"`, `ep4cgx150DbVgaDma`'s
    `devices - "vgaText"`, and `HwVerifyDescriptor`'s
    `deviceType.key == "uart"`.
  - The UART pin wiring itself: `devicePin[Bool]("uart", …)` and
    `devicePins.contains("uart")`, in JopCore's BRAM wrapper,
    JopCoreWithSdram, JopCluster (cores 1+ and the per-core TX), and eight
    places in JopTop.
  - Two `deviceType.key == "uart"` comparisons in JopTopVerilog.
- **A UART named otherwise broke the build.** A core named `"console"`
  failed elaboration with `NO DRIVER ON io_console_rxd`, because the wrapper
  looked for `"uart"`. In a top that did not drive the pin, its TX would
  have been tied idle.
- **`DeviceTypes.nameOf(devices, type)`** is the one lookup, and refuses
  two of a type. On top of it:
  - `devicePinOf`/`hasDeviceOf` on JopCore and JopCluster (the cluster's
    pins are core 0's);
  - `uartOnly` filters by type;
  - `JopConfig.replaceDevice(sys, type, by)` builds `ep4cgx150DbVgaDma`.
- **No preset was affected:** every one names its UART `"uart"`. The
  normalised Verilog of `ep4cgx150DbVgaDma`, `wukongDualIndependent` and
  `ep4cgx150Smp 2` is identical to HEAD's.

Guard: `DeviceNameTest` (`jop.config`), 4 tests, all red first:

- no device lookup in the RTL, the generators or JopConfig uses a literal
  name (red: 23 sites);
- a core whose UART is named `console` elaborates with its TX driven by the
  UART (red: `NO DRIVER ON io_console_rxd`);
- `uartOnly` keeps a UART whatever it is named (red: an empty map);
- `replaceDevice` replaces by type (red: both VGA drivers left).
