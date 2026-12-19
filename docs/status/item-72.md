# Item 72 — every FPGA build got the SERIAL microcode, whatever its boot mode

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 72](../current-status.md#item-72).


**Found 2026-08-26**, chasing item 71's leftover symptom. `JopTopVerilog`
resolved the microcode tree with the CONSTANT `MicrocodePaths.serialDir`:

```scala
val withMif = MifPathOverride(config, layout.relativeTo(prjDir, MicrocodePaths.serialDir))
```

`MicrocodePaths` is keyed by `BootMode` precisely so this cannot happen, and its
own doc comment describes `serialDir` as *"the serial directory, which the FPGA
flows load their microcode from"* -- true of every FPGA preset except the
`BootMode.Simulation` ones, which is the assumption that made a constant look
safe. Fixed to `MicrocodePaths.dir(config.system.bootMode)`.

**The symptom was `ep4cgx150BramGc` emitting ~180 identical non-ASCII bytes.**
It boots from preloaded BRAM, was handed the serial boot ROM, and sat in the
download handshake emitting its sync byte forever. It now prints `Hello World!`
from BRAM on hardware.

**Worth noting how nearly this was mis-attributed.** The same preset ALSO missed
timing by 2.870 ns (item 71), which is a complete and plausible explanation for
garbage on a UART. Reclocking it to 60 MHz made timing MET and the garbage
continued unchanged -- only then did the boot ROM come into view. Two independent
defects on one preset, the louder one fully capable of masking the quieter.

Scope: `ep4cgx150Bram`, `wukongBram`, `wukongBramFull` are the other
`BootMode.Simulation` presets. None embeds an application, so none could show
the symptom.
