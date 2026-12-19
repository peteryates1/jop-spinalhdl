# Item 122 — ~~`JopCore` and `ConstGenerator` run the I/O allocator over different device sets~~ — CLOSED 2026-12-08: one allocation per build, which every core and Const.java take

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 122](../current-status.md#item-122).


**Boundary review B2 (item 110), 2026-08-31.** Two independent allocation runs
that must agree:

- `JopCore.scala:315-316` allocates from `config.effectiveDeviceDescriptors(ctx)`
  — **one core's** devices.
- `ConstGenerator.scala:41-44` allocates from
  `config.systems.flatMap(_.effectiveDevices).toMap` — the **superset across all
  systems**.

Identical only while every system carries the same device set. A dual-system
preset with different devices per system — the shape `wukongDualSystem` already
uses at `JopConfig.scala:1033-1042` — would give `Const.java` the superset map
while each system's RTL used its own. No `require` compares them.

Not currently reachable: cores 1+ get an empty device map
(`JopConfig.scala:102-107`) and have no auto devices, and the boot-device gap is
covered by the null-UART mux at `JopCore.scala:380-382`.

**SUSPECTED**, not observed. Filed because the divergence would be silent and
the preset shape that triggers it already exists.

**Closed 2026-12-08 — one I/O allocation per build, which every core places
its devices by and Const.java is written from.** Done together with
[item 121](../current-status.md#item-121).

- **`JopConfig.ioAddressMap`** is the build's one allocation, made by
  `IoAddressAllocator.addressMap` over every system's devices.
  - Each system's boot device keeps the fixed boot slot.
  - A name used for two device types is refused.
- **`JopConfig.builtCoreConfig` hands it to every core** as
  `JopCoreConfig.ioBases`. `JopCore` places its devices by
  `IoAddressAllocator.placement`. A core built alone, as the test harnesses
  build one, still allocates over its own devices.
- **ConstGenerator writes from the same map** instead of a second run.
- **The suspicion was right, and not only for different device sets.** On a
  two-system build with Ethernet on one system and an SD controller on the
  other, the second system's RTL put the SD controller at 0xD0 while
  Const.java said 0x80, by name and by allocation.
- **The allocation order is deterministic.** It was the device Map's, hash
  order past four entries, so two same-size devices could swap places
  between two runs. It is now size, then name. No fixed order reproduces
  every preset's old map: this one moves **only `xc7a100tDbFull`'s SD Native
  and VGA text controllers (0xC0 ↔ 0xB0)**, in its RTL and its Const.java
  together. A program built with the new Const.java on a bitstream built
  before this change has those two swapped, so that board needs both
  rebuilt.
- **Evidence:**
  - Const.java's device addresses are identical for every other preset (all
    41 diffed against HEAD).
  - Normalised Verilog is identical for `ep4cgx150Serial` and `wukongFull`.
    For `xc7a100tDbFull` it differs only in those two decodes.

**Left open:** a multi-system build shares one Const.java, so its `HAS_*`
flags say "some system has it". A system without the device reads its address
as `IO_ABSENT`-like dead space, safely. A per-system answer would need the
in-band probe item 121 describes.

Guard: `IoAllocationTest` ("every system's cores place their devices where
Const.java says", with a two-system build that has different devices).
