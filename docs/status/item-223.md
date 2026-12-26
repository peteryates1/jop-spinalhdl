# Item 223 — ~~Platform plan step 4: a platform on its own, and the newcomer path~~ — CLOSED 2026-12-26: a JDK and one archive build, simulate, load and run a program

Moved out of `docs/current-status.md` on 2026-12-26 when it closed ([item 155](../current-status.md#item-155)): its entry in the index is [item 223](../current-status.md#item-223).

> **CLOSED 2026-12-26.** Its "done when" is met: an app was built and run on JopSim and on
> the Colorlight i5 from the folder alone, and `docs/getting-started.md` goes from a clone
> to a running program.
>
> **Not done:** `jop run` on Windows, which has no `stty`; a plugged-in component's own
> Java library in the archive; and `jop load` and `jop run` on the i5's own extension
> board, which is not on the bench (the runs were on an i5 on another base board).
>
> **Guard:** `check-platform.sh`, `check-platform-run.py`, `PlatformManifestTest`,
> `FpgaPartTest`, and CI's `platform`, `platform-alone` and guide steps.

---

## The design, for the owner's review (2026-12-26)

**The goal** is the plan's step 4: someone writes Java for JOP with a JDK and one
folder. They have no FPGA tools, no sbt and no copy of this repository.

**What stands in the way.** Building an app starts with `make -C java/apps/Small`, which
asks sbt where the build is, generates `Const.java`, and compiles the runtime. All of it
belongs to whoever builds the hardware.

**Tried by hand first, for `ep4cgx150Serial`:** the runtime as one jar, the linker and its
libraries, JopSim, and the linker's settings are **3.6 MB**. In an empty folder with those
and a JDK, a program compiled, linked and ran in JopSim in about a second and a half.

### The folder

`make platform CFG=<preset>` writes `build/<config>/platform/`:

| Path | What |
|---|---|
| `platform.toml` | what the system is: preset, board, clock, cores, memory, console rate; each device with its address and interrupt; the tested core it has; the commit it came from; whether timing was met |
| `lib/` | the runtime for this build, its drivers and constants among it; the network and file system libraries |
| `src.zip` | their source, for an editor and a debugger |
| `tools/` | the linker with its libraries and settings, and JopSim |
| `jop.svd` | the registers, where the build has any described with RegIf |
| `fpga/` | the bitstream, if it was built, and what openFPGALoader needs to load it |
| `jop` | one command: `jop build`, `jop sim`, `jop run` |

- **It is per design,** as the runtime is: javac copies `Const.java`'s values into the
  classes.
- **No bitstream is published,** as decided 2026-12-22. The folder is made from the
  repository and handed over.

### The steps

1. **4.1, the folder.** Guard: an app built from it is byte for byte the image the
   repository's own build makes, for several apps and presets.
2. **4.2, `jop build` and `jop sim`.** Guard: a CI job that has the folder and a JDK, and
   no sbt and no checkout, runs an app in JopSim.
3. **4.3, `jop run`:** load the bitstream, send the app, show its console.
4. **4.4, on the Colorlight i5,** with no FPGA tools but openFPGALoader. This is the
   "done when".
5. **4.5, the newcomer's guide,** from a clone to a running program: JopSim first, then
   the i5. CI runs its commands, as it does the README's.

### For the owner

- **What a person types.** A `jop` command, written in Java so that it needs only the JDK
  and works on any system; or a Makefile in the folder, which needs make and a shell.
- **Sending an app to a board.** Today that is `download.py`, which needs Python and
  pyserial. The command could do it itself in Java, setting the port through `stty`.

**The owner chose** (2026-12-26) the `jop` command, and sending an app to the board in
Java, with no Python.

## Steps 4.1 and 4.2 — the folder, and `jop build` and `jop sim` (2026-12-26)

`make -C java platform JOP_PRESET=<preset>` writes `build/<config>/platform.tar.gz`, 3.3 MB
in 17 seconds. It unpacks to the folder, `jop-<config>/`.

```
$ ./jop build src/demo/Hello.java
Hello.jop  708 KB
$ ./jop sim Hello.jop
Hello from a platform, squares 385
```

- **An archive, and not a folder in `build/`:** it is what gets handed over, it is written
  whole each time, and nothing has to be cleared before the next one.
- **The command** (`java/platform/`) is one Java file, with a small script for Unix and
  one for Windows. It compiles with the JDK it runs on, and refuses a mistake in one line.
- **JopSim simulates the design:** its clock, its cores, its device models, and its memory
  up to 16 MB. It prints the program's output alone.
- **`platform.toml`** is read off the configuration, `jop info` prints it, and a test
  holds it to every preset.

**It builds what this repository builds.** `check-platform.sh` compares three images made
both ways, DoAll's 3.4 MB among them: the same, byte for byte.

**It names none of this lab's units.** An ordinary build's `Const.java` has the MAC
address and the name of the one unit it finds for its board, and the first export would
have carried them. A platform has the shared address unless a unit is asked for
(`JOP_INSTANCE=`), and the check looks for every unit's name in it.

**CI:** one job makes the platform and runs that check; the other has only the archive and
a JDK, on Linux and Windows, and at night on macOS too. (On every push it was red once
with nothing wrong: GitHub had no macOS machine to give it.)

**Proved red:** the platform's linker given another inlining size, "HelloWorld is another
image on the platform"; and the exporter choosing the unit by itself, "names this lab's
jop-ep4cgx150-1".

## Steps 4.3 and 4.4 — a board, and the Colorlight i5 (2026-12-26)

```
$ ./jop load -c dirtyJtag
$ ./jop run Hi.java --port /dev/ttyACM2
jop: 50 KB in 0.7 s
Hi from the board, 5050
```

**The "done when" for an app is met:** on the i5, with a path that held a JDK, `stty` and
openFPGALoader and nothing else, a program was built, simulated, loaded and run from the
folder alone.

| Board | Its serial adapter | Result |
|---|---|---|
| Colorlight i5, 1 Mbaud | RP2040 | loaded in 0.9 s; DoAll 73 of 73, twice; a small program three times |
| QMTECH EP4CGX150, 2 Mbaud | CP2102N | loaded in 15.5 s; DoAll 73 of 73; `TwoGpioTest` three times |
| A-E115FB, 1 Mbaud | CH340 | DoAll 73 of 73, three times |

- **`jop run` resets the board first,** over the serial line, so it runs again without
  reloading the FPGA. From source to output is 2.3 s on the EP4CGX150.
- **It says what is wrong:** no JOP there, a damaged transfer after three tries, a port
  another program has open and which, one that is unplugged, or one that has stalled.
- **The design goes into the archive if it has been built,** converted to what
  openFPGALoader reads. It is refused if it misses timing, or if its Verilog is not what
  the design generates now: the Java is made now, and would address something else. The
  EP4CGX150's bitstream of 7 December was refused so, and the A-E115FB's and the i5's.
- **The sources** are in `src.zip`.

**A design went to the wrong board on the way, and that is now refused.** With two
USB-Blaster cables attached, the installed openFPGALoader opens the first and ignores
`--busdev-num`, so the EP4CGX150's design went to the A-E115FB's FPGA, and it said "Done".
`TwoGpioTest` failed on the EP4CGX150, which still held the design before. Nothing lasting:
the A-E115FB passed DoAll once its own design was back. Now each part has its JTAG ID
(`FpgaDevice.idcode`), the platform carries it, and `jop load` reads the ID on the cable
first and sends nothing to another part. It cannot tell two boards with the same FPGA
apart.

**In CI, a stand-in for a board** (`check-platform-run.py`): the boot loader's side of the
protocol on a pseudo-terminal, checking every word, and damaging, stalling or keeping
silent on purpose. It found that a stalled port made `jop run` wait for ever.

**Proved red:** each word sent low byte first; and the resend left out.

**Not in it yet:** a plugged-in component's own Java library; Windows has no `stty`, so
there `jop run` says so.

## Step 4.5 — the newcomer's guide (2026-12-26)

`docs/getting-started.md`: the platform from a clone, a program built and simulated in it,
then the Colorlight i5. The README points a newcomer there first.

**CI runs its commands as they stand,** steps 2 to 6, with the README's own runner. A
command that the page says prints something must print it.

**Followed from a fresh clone, steps 2 to 8,** it took three minutes here, bitstream
included. The first try failed, and found two faults:
- **The export needed an earlier build:** the linker is compiled against `Const.java`,
  which a fresh clone has not generated.
- **The linker's jar had this lab's `Const` class in it,** with a unit's name and MAC
  address, from whichever build had made it. The check for that had opened the jars of two
  folders and not the third. It opens every archive now, went red on this one, and the
  export compiles its own linker.

**Proved red:** the page's 5050 changed to 5051.
