# Item 245 — ~~A project is offered drivers for devices its design does not have~~ — CLOSED 2026-12-31: the library has what the design has

Its entry in the index is [item 245](../current-status.md#item-245).

> **CLOSED 2026-12-31,** the day it was opened (owner: "only include devices that exist in the design").
>
> **Guard:** `PlatformLibraryTest`, on every preset: a driver is there if its device is, and a new driver has to be
> for some device; `check-project.py`, what a program is told that uses one that is not there.

---

## What it was

`jop-runtime.jar` had every driver, `EthMac` too for a design with no network, and `jop-net.jar` and `jop-fat32.jar`
were always there. A program that used one compiled, and found nothing on the board.

## What it is

- **`jop.generate.PlatformLibrary`** lists what a design leaves out: drivers, the network's packages, the file system.
  `java/platform.mk` puts those aside, with their sources, before it packs the library. The list is in the
  platform, `absent.tsv`, and `jop` names the device when such a program does not compile. An editor marks it as
  it is typed.
- **`com.jopdesign.hw.Led`,** since the owner looked for a `LedSwitch` to see a program run on a board. It is the old
  watchdog bit, one for each core. What each light of a board shows is decided in one place, `BoardLights`: `JopTop`
  connects by it, `Const.LEDS` counts by it, and a design whose only light is its own heartbeat has no `Led`.
  The Verilog of all 60 presets is as it was before that.
- **Two of each** (owner: "do we need them in both?"): `SysDevice`, `SerialPort` and `HardwareObject` were in
  `com.jopdesign.io`, the original JOP's, and in `com.jopdesign.hw`. Only the runtime used those in `io`, by
  `IOFactory`; it uses `hw` now, and they are gone. The console's streams are still in `io`.

## Not made

The boards' other lights and their buttons, as a device to choose in the settings. `Gpio` can be one
([the guide](../programmers-guide.md)); no preset connects it to them but `ep4cgx150TwoGpio`.
