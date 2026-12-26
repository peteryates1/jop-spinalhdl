# Item 223 — Platform plan step 4: a platform on its own, and the newcomer path

Journal split out of `docs/current-status.md` on 2026-12-26.
Summary and current state: [item 223](../current-status.md#item-223).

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
