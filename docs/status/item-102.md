# Item 102 — ~~the bitstream depends on a `.jop` it does not contain~~ — CLOSED 2026-12-08: the generator says which program a bitstream contains, and only that one is an input

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 102](../current-status.md#item-102).


> **Ranked 2026-10-13** (§1, after item 107) after a check against the tree: it
> still holds. `quartus.mk:101` and `vivado.mk:117` make every preset's generate
> stamp depend on `HelloWorld.jop`, now through a `FORCE` rule, so any rebuild
> of that app still means a full refit of serial-boot designs that never
> contain it.

**Filed 2026-08-31**, found by rebuilding the SmpGcTest apps after an 8-core
bitstream and watching `make smp-program` start a fresh Quartus fit.

The chain in `fpga/quartus.mk`:

```
$(SOF_FILE):  $(GEN_STAMP) $(QUARTUS_PRJ)/$(REV).qsf
$(GEN_STAMP): $(SCALA_SRC) $(UCODE) $(UCODE_SCALA) $(JOP_APP_FILE)
JOP_APP_FILE = $(CFG_DIR)/java/apps/Smallest/HelloWorld.jop
```

`JOP_APP_FILE` is gated on `GEN_MAIN` being `JopTopVerilog` — on "is this a
preset?", not on "does this design embed a program".

**For a serial-boot design it embeds nothing.** `ep4cgx150Smp` is
`BootMode.Serial` with SDR memory; its generated RTL loads no program image and
every `.bin` beside it is per-core microcode, jump table or JBC RAM. The program
arrives over UART at download time. Yet rebuilding `HelloWorld.jop` invalidates
the stamp, and a 30-60 minute refit follows for a file the bitstream never
contained.

Most presets are serial-boot, so this is the common case, not the corner.

**Why the dependency exists at all:** a **`BootMode.Simulation`** design boots
from a preloaded image, so the `.jop` IS baked into the bitstream, and there
`$(SCALA_SRC)` does not cover the change — the app must retrigger generation or
the bitstream keeps a stale program.

**The discriminator is the boot mode, not BRAM.** Two BRAM presets on the same
board differ: `ep4cgx150Bram` is Simulation and embeds, `ep4cgx150BramSerial` is
Serial and downloads. `ep4cgx150BramGc` inherits Simulation from
`ep4cgx150Bram` by deriving from it and overriding only `clkFreq`, which is easy
to miss by reading its own definition. `quartus.mk`'s comment says "a BRAM
design that does not serial-boot" — the operative clause is the second half, and
leading with BRAM invites exactly this error.

**The two obvious fixes are both wrong.**

- Gating on boot mode restates configuration in Make, which is exactly the
  duplication this file refuses elsewhere ("two copies of a naming rule agree
  until the day they do not").
- Making it order-only (`|`) fixes the serial case and silently breaks the
  embedded one: a changed program would no longer rebuild the bitstream that
  contains it. A correctness bug traded for a latency one.

**The shape that fits** is to ask the generator, as `CFG_NAME` already asks
`BuildLayoutMain` rather than reimplementing the sanitising rules. A preset
knows whether it embeds an app; Make should not have to guess.

**Workaround until then:** build the apps BEFORE the bitstream, not after.

**Closed 2026-12-08 — the generator records the image, and Make reads the
record.**

- **Worse than filed.**
  - `java all` relinks every app on every call, since each app's `jop`
    target is phony. Through the FORCE rule that re-dated the `.jop` each
    time, so every build of every preset regenerated its RTL. With the old
    `quartus.mk`, two plain re-runs of the `ep4cgx150Serial` stamp both
    regenerated.
  - `ep4cgx150BramGc` embeds `apps/Small`, which the stamp never named.
- **`JopTopVerilog.embedsImage`** (BRAM, not serial boot) gates the preload.
  `generate` writes `rtl/embedded-image.mk` naming the image it read, or
  none, the way a compiler writes a `.d` file.
- **`fpga/app.mk`**, shared by the Quartus and Vivado flows:
  - it builds the `.jop` before the RTL for every preset, order-only;
  - the `.jop` is a normal prerequisite only when the record names it, and
    then through `rtl/embedded-image.jop`, a copy replaced only when the
    bytes differ (relinks are byte-identical);
  - with no record, the old edge stays.
- **End to end:**
  - serial re-runs stay up to date;
  - BramGc reads Small, stays up to date across relinks, and regenerates once
    when the program differs.
- **The RTL is unchanged** for ep4cgx150Serial, ep4cgx150Bram and
  ep4cgx150BramGc (normalised Verilog against a9ee8c1a).
- **Left open:** asm rewrites the microcode on every call, so `make all`
  still regenerates through `microcode`, and a cold `make -j all` runs asm
  twice. `make build` and `make program` no longer regenerate.

Guard: `.github/scripts/check-bitstream-prereqs.sh` (in `make check-build`)
and `EmbeddedImageTest`.

- **The guard** reads every board's rule database, with `CFG_DIR` at real
  generator records: serial, embedded and none.
  - Red on the unfixed tree on all 11 boards.
  - Also red with an order-only edge for everyone, with the record ignored,
    and with a timestamp edge.
- **`EmbeddedImageTest`** holds the fixtures to the generator byte for byte,
  and the deciding cases: Bram/BramGc embed, BramSerial does not.
