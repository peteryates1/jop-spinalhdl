# Item 199 — ~~The project stated no licence and carried vendor files~~ — CLOSED 2026-12-07: GPL-3.0-or-later, hardware designs CERN-OHL-S-2.0, vendor files out of the tree

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 199](../current-status.md#item-199).


**Raised and closed 2026-12-07** at the user's request. The README said
"License: TBD - Following original JOP licensing"; there was no LICENSE file;
746 source files stated no licence at all; and the tree carried files under
vendor licences.

**Decided by the user:** follow the original JOP's intention, GPL-3.0-or-later
for everything; CERN-OHL-S-2.0 for the hardware designs; no vendor files in
the repository -- create them from the tooling.

**What was done.**
- `LICENSE` (GPL-3.0), `LICENSES/` (every licence used, by SPDX id),
  `THIRD-PARTY.md`, the README's licence section.
- **The HDL stays GPL**, not CERN-OHL-S: it is derived from JOP's GPL-3.0 VHDL
  and the two cannot be combined. CERN-OHL-S-2.0 covers the physical design
  sources: today the cluster carrier's plan
  (`fpga/cluster-carrier-mesh/plan/LICENSE.md`, with its Source Location); its
  `xdc/` are build inputs and stay GPL.
- **SPDX headers on the 746 files** with no statement, plus three
  extensionless scripts and a `.qpf`. In `java/` and `asm/`, where JOP ports
  and new code are mixed, the header names no copyright holder ("derived from
  JOP ... Authorship: see the git history"); `spinalhdl/` credits Martin
  Schoeberl's JOP as well. Files with their own header -- JOP's GPL,
  OpenJDK's GPL-2.0-only + Classpath exception, GNU Classpath's, the soft-float
  and fdlibm code -- were left as they are and listed in `THIRD-PARTY.md`.
- **Intel's SDRAM tri-state controller** (`fpga/ip/altera_sdram_tri_controller/`,
  Intel FPGA IP License) removed. Quartus 25.1 no longer ships it, so
  `fpga/scripts/fetch-altera-sdram-ip.sh` copies it from 18.1 into
  `build/vendor-ip/` and applies the one-line DQ patch the repo copy carried,
  refusing unless the original line is there exactly once; `quartus.mk` runs it
  before compiling any project that names it. The fetched code equals the old
  copy apart from the patch comment. **EP4CGX150 SDR rebuilt with it: timing
  MET, setup +0.886 ns** (`ep4cgx150Serial`). Not run on hardware (no blaster
  for that board).
- **The A-E115FB DDR2 variation file** (`ip-src/ddr2_64bit.v`, Altera's licence)
  replaced by `ip-src/ddr2_64bit.params.tsv` -- the wizard's 205 parameter
  choices -- and `make_variation.py`, which writes the "Retrieval info" block
  qmegawiz reads. That block round-trips byte for byte, and qmegawiz 18.1
  generated the same 68 files from both, identical apart from the working
  directory named in one simulation path; so the IP is unchanged and a board
  run tests nothing new. `BoardClockTest` reads the PLL reference from the
  `.tsv` now (red with 50 MHz in it, green at 25). First used by the real
  build 2026-12-08 (`make all`, item 198's board run): the IP regenerated from
  the `.tsv`, timing MET, DoAll 3/3 on the A-E115FB.
- **`fpga/bringup/ep4cgx150-eth-ref/` removed**: a port of QMTECH's GMII
  Ethernet example, which carries no licence, with a wizard-generated Altera
  RAM. It stays in git history.
- **`java/lib/jakarta-regexp-1.3.jar` removed**: nothing used it, BCEL 5.2
  included; it predates Apache-2.0.

**Checked unchanged:** the microcode assembles byte-identical (all six ROM/RAM
images against HEAD's); Scala main and test compile; DoAll 68/68 in Verilator
at 44,477,039 cycles, as before; `jopsim-doall`, `-gc`, `-timer`, `-smp`
pass; `make check-build` green.

**Guard:** `.github/scripts/check-licence-headers.sh`, in `make check-build`:
every tracked source file states its licence (an SPDX line or its original
header), no tracked file carries a vendor copyright header, and the licence
texts exist. Proved red on each: a header removed from `StackStage.scala`,
Intel's controller restored under `fpga/ip/`, `LICENSES/CERN-OHL-S-2.0.txt`
removed. Adding `.qpf` to its file types found one more unlabelled file.
