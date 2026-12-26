# Components

A component is a device kept in a repository of its own. Clone or link it here, and
the ordinary commands build it, simulate it and run it. The first is
[jop-sha256](https://github.com/peteryates1/jop-sha256), a SHA-256 accelerator:

```bash
git clone https://github.com/peteryates1/jop-sha256 ../jop-sha256
ln -s ../../jop-sha256 components/sha256
make -C asm all                     # the microcode, once in a checkout
make -C java JOP_PRESET=ep4cgx150Sha256 tools runtime
make -C java/apps/Small JOP_PRESET=ep4cgx150Sha256 APP_PKG=sha256 APP_NAME=Sha256Test
make -C fpga/qmtech-ep4cgx150-sdram generate build program CFG=ep4cgx150Sha256
```

Git ignores what is here. With nothing here, every design is as it was. A component
that does not compile stops every build, so take it out if you are not using it.

## What a component holds

`examples/component` is a complete one, of four short files: copy it.

| Path | Contents |
|---|---|
| `src/main/scala/` | the device, and its device type |
| `java/sim/` | its model in JopSim, which implements `SimDevice` |
| `java/src/` | a Java library for it, if it has one |
| `java/apps/<package>/` | applications, built from `java/apps/Small` by `APP_PKG` and `APP_NAME` |
| `presets/<assembly>/` | designs with it |

A preset names the device type by its Scala object, where one of JOP's own has a key:

```toml
[systems.devices.sha256]
type = "sha256.Sha256Type"
```

The build writes the rest from the type: the Java driver, the constants, the
interrupt's number, the SVD, and the simulator's list of models.
[Writing a device with RegIf](../docs/programmers-guide.md#writing-a-device-with-regif)
says how to write one.

A component's own tests belong to its own build, which takes this repository as source:

```scala
lazy val jop = ProjectRef(file("../jop-spinalhdl"), "root")
```

Not yet: a component cannot bring a board, and its device cannot write memory
([item 221](../docs/current-status.md#item-221)).
