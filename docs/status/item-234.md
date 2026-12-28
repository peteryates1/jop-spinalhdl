# Item 234 — ~~The documents have fallen behind the code~~ — CLOSED 2026-12-28: corrected, marked as history, indexed and checked

Its entry in the index is [item 234](../current-status.md#item-234).

> **CLOSED 2026-12-28,** the day it was opened (owner: "I think we need a review").
>
> **Guard:** `.github/scripts/check-docs-facts.py` in `make check-build`, and `L2SetsTest`
> and `DeviceNameTest` for the two faults found in the code.

---

Pages that a change touched had been kept up. Reference pages that no change named had not,
and no check read them.

## Step 1: what users follow

The README's status, sizes and test counts; `system-configuration.md`, written anew from the
code (it had wrong defaults, a switch that is gone, and half of the presets missing);
commands on the build and board pages. `check-docs-facts.py` compares its tables, and the
presets, make targets and `DoAll` count that any current page names, with the tree. It found
186 faults in the old pages.

`make jop-sdram-build SDR_JOP_MHZ=80` on the Wukong had been refused since presets took named
switches; fixed.

## Step 2: the rest

- **37 pages are marked as history**, each saying at its top what replaced it. They are not
  rewritten.
- **`docs/README.md` lists every page** by what a reader may want it for. The check fails if
  a page is missing there, is listed twice, or is listed as history without saying so or the
  other way round. Proved red by 10 breaks.
- **Written anew:** the comparison with the original JOP, against both trees (it called the
  per-object lock new, which the original has in `ihlu.vhd`, and `java.util` missing); the
  numbers that several files share (it said "no check" of a dozen that have had one for
  months); and a page on what the garbage collector does now.
- **Read in full and corrected:** networking's first half, FAT32, the tuning guide, the
  stack and cache pages, the devices of the DB_FPGA, and the pages of the boards in use.
  Among what was wrong: "JOP does not zero new objects", "`StringBuilder` crashes", "both SD
  exercisers fail", a VGA design "missing timing", and I/O addresses given as fixed.

## Two faults in the code

- **`l2sets=` did nothing on DDR2**, and did not say so: `JopTop` gave the count to the DDR3
  path only. `JopMemoryConfig.l2SetCount` is now optional, and None is 32 KB on either
  memory, so every design is as it was: the Verilog of `ae115fbDdr2`, `wukongDdr3SmpMshr` and
  `auSerial` differs from before only in names that carry a source line. A design with no
  DRAM L2 refuses `l2sets=` and `mshrs=`. On the A-E115FB, `ScaleL2`, in thousands of
  accesses a second:

  | Working set | 32 KB (`ae115fbDdr2`) | 64 KB (`l2sets=512`) |
  |---|---|---|
  | 1 KB | 468 | 468 |
  | 4 KB | 459 | 459 |
  | 16 KB | 466 | 466 |
  | 64 KB | **348** | **467** |

  Both builds meet timing (+0.117 and +0.078 ns), the checksums are equal, and `DoAll` is
  75 of 75 with 64 KB. With 128 KB (`l2sets=1024`) the design fits and misses by 0.079 ns.
- **A VGA device was wired only if its name was `vgaText` or `vgaDma`**; under any other name
  its pins had no driver. The guard against such lookups (item 106) did not read that file.
  No preset was affected.

## What the check cannot see

Prose: a sentence that was true once. Not read in full in this review: the second half of
the networking page, the programmer's guide, and the pin tables of the board pages.
[Item 235](../current-status.md#item-235) has what was found and not done.
