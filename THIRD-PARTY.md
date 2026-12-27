# Licences and third-party components

## This project

**Code: GPL-3.0-or-later** ([`LICENSE`](LICENSE)). jop-spinalhdl is derived
from JOP, the Java Optimized Processor, Copyright (C) 2001-2008 Martin
Schoeberl and the JOP contributors, which is GPL-3.0-or-later. That covers the
SpinalHDL hardware (much of it derived from JOP's VHDL), the microcode, the
Java runtime, tools and applications, the board layer, the FPGA flows, scripts
and documentation. Files carry an `SPDX-License-Identifier` line or JOP's own
GPL header; a file without either (data such as `.csv`, `.hex`, `.dat`) is
under this licence too, unless listed below.

**Hardware designs: CERN-OHL-S-2.0**
([`LICENSES/CERN-OHL-S-2.0.txt`](LICENSES/CERN-OHL-S-2.0.txt)) -- the
physical-hardware design sources: schematics, PCB layouts, pin plans, net
lists, BOMs. Today that is the JOP cluster carrier's plan,
[`fpga/cluster-carrier-mesh/plan/`](fpga/cluster-carrier-mesh/plan/LICENSE.md),
except its `xdc/` constraint files, which are build inputs compiled with the
GPL HDL and so stay GPL-3.0-or-later. The HDL is NOT under CERN-OHL-S: it is
derived from JOP's GPL-3.0 VHDL, and the two licences cannot be combined in
one work.

The texts of every licence used here are in [`LICENSES/`](LICENSES/), named by
SPDX identifier.

## Third-party code in this repository

These keep their own licences and headers; do not add an SPDX line that
contradicts them.

| Files | Origin | Licence |
|---|---|---|
| `java/runtime/src/jdk/java/{io,lang,lang/annotation,util,util/function,text,math}` with a Sun or Oracle header (124 files), and `java/runtime/src/jvm/java/lang/UnsupportedOperationException.java` | OpenJDK class library | GPL-2.0-only WITH Classpath-exception-2.0 |
| `java/runtime/src/jdk/java/lang/{Boolean,Byte,Double,Enum,Float,Runtime,Short,StringBuffer}.java`, `java/runtime/src/jdk/java/util/Random.java`, `java/runtime/src/jvm/java/lang/{ArithmeticException,IllegalMonitorStateException,StackOverflowError,VirtualMachineError}.java` | GNU Classpath | GPL-2.0-or-later WITH Classpath-exception-2.0 |
| `java/runtime/src/jop/com/jopdesign/sys/{SoftFloat32,SoftFloat64,BitUtils}.java` | David Clausen (soft float) | GPL-2.0-or-later |
| the fdlibm routines inside `SoftFloat64.java` | Sun Microsystems fdlibm (1993) | fdlibm's notice: free use, copy, modification and distribution, the notice preserved |
| `java/tools/src/com/jopdesign/common/graphutils/DirectedCycleDetector.java` | JGraphT-derived | LGPL-2.1-or-later |
| `hardware/src/test/resources/hw/litex-boards-pins.tsv` | pin facts from [litex-boards](https://github.com/litex-hub/litex-boards) | BSD-2-Clause |

The OpenJDK and GNU Classpath classes are linked into every JOP application
image with the JOP runtime, as upstream JOP has always done; the Classpath
exception is what permits linking them with independently licensed modules.

The litex-boards file is data, not code: the pins of the boards this
repository has, for `hw.LitexBoardsTest`, which compares our board layer with
them ([status item 216](docs/current-status.md#item-216)). CI has no litex-boards checkout, so
`hardware/scripts/litex_boards_pins.py` (GPL-3.0-or-later) extracts the facts
into the file. Its header records the litex-boards commit, the notices of the
files the facts come from and litex-boards' licence text, as that licence's
condition 1 requires.

## Bundled libraries (`java/lib/`)

Used by the build tools on the host (JOPizer, PreLinker); not part of any
FPGA image or application. [`java/lib/jars.mk`](java/lib/jars.mk) is the one
list the Makefiles take them from.

| Jar | Licence |
|---|---|
| `bcel-6.14.1.jar` (Apache Commons BCEL) | Apache-2.0 |
| `commons-lang3-3.22.0.jar` (Apache Commons Lang, which BCEL 6 needs) | Apache-2.0 |
| `commons-io-2.22.0.jar` (Apache Commons IO, which BCEL 6 needs) | Apache-2.0 |
| `log4j-1.2.15.jar` (Apache log4j 1.x, end of life) | Apache-2.0 |
| `jgrapht-jdk1.5.jar` (JGraphT 0.7.3) | LGPL-2.1-or-later |

The three Apache Commons jars came from Maven Central on 2026-12-23. Each
matched its published SHA-1 and carries a good signature from key
F4DD59C90148BDC52BEB90A4530AA5F25C25011F (Gary Gregory), which is listed in
https://downloads.apache.org/commons/KEYS. Each ships its own `LICENSE.txt` and
`NOTICE.txt` in `META-INF/`, unmodified. SHA-256:

```
0c543fa27e791ae1dbf93fddcb9e7c0d388e97cb8e7df09957170b1ad0907bec  bcel-6.14.1.jar
2ea88052c8662bf51874f4159467ba24b040b22dfd54d2596e11936896c76192  commons-lang3-3.22.0.jar
2b9a7b1f726fb86216dbd2c8321eabe0221dbd5b1be81c18e1cb53811b104758  commons-io-2.22.0.jar
```

`jakarta-regexp-1.3.jar` was removed on 2026-12-07: nothing used it.
`bcel-5.2.jar` was replaced by BCEL 6.14.1 on 2026-12-23
([item 213](docs/current-status.md#item-213)). With it went JOP's modified
copies of BCEL's `ClassPath` and `InstructionFinder`, which were Apache-2.0
code by M. Dahm under a GPL header; JOP's `ClassPath` fix is now
`com.jopdesign.common.bcel.JopClassPath`, a subclass.

## Removed

- `fpga/bringup/ep4cgx150-eth-ref/` (2026-12-07): a bring-up jig ported from
  QMTECH's EP4CE15 GMII Ethernet example, with a wizard-generated Altera RAM.
  QMTECH's code carries no licence, so it cannot be distributed under the
  GPL. It remains in git history before that date.

## Dependencies fetched at build time

Not in this repository; listed so their terms are known.

- **SpinalHDL** 1.12.2 (`spinalhdl-core`, `-lib`, `-idsl-plugin`), fetched by
  sbt: LGPL-3.0 per its Maven metadata.
- **Intel's SDRAM tri-state controller** (`altera_sdram_tri_controller.v`,
  `efifo_module.v`), used by the Altera SDR builds: Intel FPGA IP License,
  not GPL. Copied from a Quartus install (18.1; 25.1 no longer ships it) into
  `build/vendor-ip/` by `fpga/scripts/fetch-altera-sdram-ip.sh`, which applies
  JOP's one-line DQ patch. It was in this repository until 2026-12-07.
- **Altera's DDR2 controller (ALTMEMPHY)** for the A-E115FB: generated by
  Quartus 18.1's qmegawiz into `fpga/a-e115fb-ddr2/ip/` (untracked) from a
  variation file that `ip-src/make_variation.py` writes from
  `ip-src/ddr2_64bit.params.tsv` -- the wizard's 205 parameter choices, this
  project's own data. The wizard's variation file, under Altera's licence, was
  tracked until 2026-12-07; regenerating from the parameters gives the same IP.
- **Xilinx MIG and clock IP**, generated by Vivado from the `.prj`/Tcl in
  `fpga/*/vivado/` into `build/`.
- **Vendor toolchains** (Quartus, Vivado, Yosys/nextpnr) and their device
  libraries.

A bitstream built from this project contains the vendor IP it was built with;
distributing one means meeting those vendors' terms as well as the GPL's.
