# Item 201 — ~~a board's `make all` regenerates and refits every time, and an edit to the microcode is not rebuilt by `make build`~~ — CLOSED 2026-12-08: the microcode build is incremental and the flows depend on its sources

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 201](../current-status.md#item-201).


**Filed and closed 2026-12-08**, left open by item 102, whose guard declared
`microcode` an exception.

**The defects.**

1. **Every asm target was phony and rewrote every output on every call.** A
   board's `make all` lists `microcode`, so it re-dated the jump tables, and
   the RTL stamp, which depends on them, regenerated and the board refitted
   every time.
2. **`serial` and `flash-altera` each re-ran `simulation`**, so one `all`
   assembled the simulation variant three times, concurrently under `-j`.
3. **The other way round: the tables' rule in `fpga/scala.mk` had NO
   prerequisites.** It ran only when a table was missing. An edit to
   `jvm.asm` left `make build` compiling the old microcode; only the phony
   `microcode` target, via `make all`, rebuilt it.
4. **A cold `make -j all` ran asm twice at once:** once through `microcode`,
   once through the tables' rule.
5. **`asm`'s rule for `jopa.jar` made it only when missing**, so an edit to
   `Jopa.java` never reached the microcode.

**The fix.**

- **`asm/assemble.sh` assembles one variant** into a temporary directory and
  installs each output only if its content changed. On an error it removes
  the variant's outputs, as Jopa does (item 191).
- **`asm/Makefile`:**
  - each variant is a stamp depending on the sources (`src/*`,
    `assemble.sh`, `make_ram_mif.py`, the Makefile, `jopa.jar`);
  - `jopa.jar` is always asked of `java/tools`, which rebuilds it only when
    its sources change;
  - `flash-alchitry`, which writes the same directory with other flags,
    always runs and drops `flash-altera`'s stamp;
  - the simulation variant's two `sed` patches were no-ops, since Jopa emits
    both lines, and are gone.
- **`fpga/scala.mk`:** the tables depend on `asm/src`, the asm scripts and
  Jopa's sources.
- **`quartus.mk`/`vivado.mk`:** `microcode: $(UCODE_SCALA)`, the rule the RTL
  stamp depends on, instead of a second call of the assembler.
  `check-bitstream-prereqs.sh` then reported its `microcode` exception stale,
  and it is removed.

**Evidence.**

- All 18 microcode files are byte-identical to the old build's in all three
  variants.
- On `qmtech-ep4cgx150-sdram`, `make microcode` leaves an up-to-date RTL
  stamp up to date. A touched `jvm.asm` runs the tables' rule, which
  regenerates nothing when the content is the same.

Guard: `.github/scripts/check-microcode-incremental.sh` (CI's microcode job).
Against a scratch `OUT`, it checks that:

- a second `asm all` is up to date (`make -q`) and re-dates nothing;
- a touched but unchanged source re-dates nothing;
- one `all` assembles each variant once;
- both board flow files' tables depend on `asm/src/jvm.asm`, and their
  `microcode` reaches asm only through them.

Red on HEAD ae8ffd13 on all four (18 outputs re-dated; simulation assembled
three times).
