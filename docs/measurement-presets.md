# Measurement presets

Seven presets exist that **no board Makefile builds**. They are not dead code
and should not be deleted: each is a measurement vehicle — half of an A/B pair,
or a probe — and each produced a recorded result that is cited elsewhere in the
documentation.

They were driven by hand, so the invocation lived only in the commit message
that reported the result. This page is that invocation, written down.

## Why they have no Makefile target

A board flow builds the configuration the board is *for*. A measurement vehicle
exists to be built once, compared against its partner, and set aside — wiring
each into a board Makefile would add seven targets that are wrong to run by
default and confusing to find.

What was actually missing is the record of how to reproduce a published number.
Checked 2026-08-30: none of the seven has ever been referenced by a Makefile or
CI job, at any point in the history.

## The presets

| preset | signature | what it measured |
|---|---|---|
| `wukongDdr3Smp` | `(n, mig = Ddr3_400)` | DDR3 generational GC at 4 cores — `SMPGC OK`, 5 of 6 runs, post-route WNS +0.081 / WHS +0.065 |
| `wukongDdr3SmpMshr` | `(n, mshr = 4, mig = Ddr3_400)` | the DDR3 MSHR A/B. Differs from the row above in `l2MshrCount` and nothing else |
| `ae115fbDdr2SmpMshr` | `(n, mshr = 4)` | the DDR2 MSHR A/B — 682 → 1613 kacc/s at eight cores |
| `ep4cgx150NoCache` | — | the cache A/B: whether the caches earn their area. They do |
| `ep4cgx150BramSmp` | `(n, clkMhz = 50)` | 4-core BRAM build, isolating a stall to the SDRAM path |
| `wukongAuMatch` | — | the `ScaleL2` probe — L2 **size** is worth up to 33 % |
| `wukongDualSmp` | `(n = 2, mhz = 100)` | dual-cluster SMP. Resolved by an inline `case` arm in `JopTopVerilog`, not a `def` in `JopConfig` |

## Presets driven by hand

The seven above are not the only presets no flow names. The rest are listed
here (status item 117). Each is a board variant, a debug-isolation build, a
sizing reference or a simulation vehicle. None has a target of its own. A board
flow builds one when `CFG=` names it, or a sim links against it.

| preset | kind | how it is driven |
|---|---|---|
| `ep4cgx150HwMath` | variant | `ep4cgx150Serial` with every `int` bytecode in hardware; `CFG=` on the EP4CGX150 SDRAM flow |
| `ep4cgx150HwFloat` | variant | the FCU on the EP4CGX150; `CFG=` on the EP4CGX150 SDRAM flow, then `hw_verify.py` |
| `ep4cgx150DbV5Eth` | variant | DB_FPGA V5 with GMII, the module-swap half of item 166; `CFG=` on the EP4CGX150 SDRAM flow |
| `ep4cgx150DbV5Mii` | variant | `ep4cgx150DbV5Eth` at 100 Mb/s (MII), item 166's workaround; `CFG=` as above |
| `xc7a100tDbFull` | variant | XC7A100T + DB_FPGA V5, full I/O; `CFG=` on `fpga/qmtech-xc7a100t-dbfpga-v5` |
| `xc7a100tDbEth` | variant | `xc7a100tDbSerial` plus GMII, the board-swap half of item 166; `CFG=` as above |
| `xc7a100tDbMii` | variant | `xc7a100tDbEth` at 100 Mb/s (MII), item 170; `CFG=` as above |
| `xc7a100tDbSmp` | variant | `xc7a100tDbSerial` with `n` cores; `CFG="xc7a100tDbSmp <n>"` as above |
| `wukongSdrFull` | variant | Wukong SDR with every compute unit, Ethernet and SD; `SDRAM_CFG=` on the Wukong flow |
| `wukongSdrAllCu` | variant | Wukong SDR with every compute unit, UART only; `SDRAM_CFG=` on the Wukong flow |
| `wukongDdr3AllCu` | variant | Wukong DDR3 with every compute unit, UART only; `DDR3_CFG=` on the Wukong flow |
| `wukongFullSmp` | variant | `wukongFull` with `n` cores; `CFG="wukongFullSmp <n>"` on the Wukong flow |
| `colorlightDbI9PlusEth` | variant | RGMII at 100 Mb/s on the i9+ base board; `CFG=` on `fpga/colorlight-db-i9plus`, as its header says |
| `colorlightDbI9PlusEth1000` | variant | RGMII at 1000 Mb/s on the i9+; `CFG=` as above. `fpga/scripts/rx_window.tcl` reads its checkpoint |
| `colorlightDbI5Eth` | variant | RGMII at 100 Mb/s on the i5 base board; `CFG=` on `fpga/colorlight-db-i5`, as its header says |
| `wukongSmpMinimal` | debug | SMP on DDR3 with no compute units, for SMP+DDR3 debug; `CFG=` on the Wukong flow |
| `wukongNoDcu` | debug | every compute unit but the DCU, to isolate the DoubleField hang (item 28); `DDR3_CFG=` |
| `wukongDdr3DspMul` | debug | ICU + DSP multiply only, the same isolation; `DDR3_CFG=` |
| `wukongDdr3Fcu` | debug | ICU + FCU only, the same isolation; `DDR3_CFG=` |
| `wukongDdr3Lcu` | debug | ICU + LCU only, the same isolation; `DDR3_CFG=` |
| `minimum` | sizing | no compute units, every default: the floor in the utilization tables |
| `ep4ce6Sdram` | sizing | generic EP4CE6, SDR with no caches: the small-FPGA fit study, no board of ours |
| `wukongSdrSmpSim` | simulation | `wukongSdrSmp` with a 256 KB heap, for the `JopSmpStack*Sim` sims; `make -C java JOP_PRESET="wukongSdrSmpSim 2"` links their image |

**Adding a preset is a choice.** `jop.config.PresetSelectionTest` reads both
tables on this page. It fails when `resolveBase` accepts a name that no flow
selects and no row lists. A flow is a Makefile, a `.mk`, the CI workflow, a CI
guard script, or a script under `fpga/scripts` or `tools/`, and a comment in one
does not count. So a new preset gets a flow, or a row here saying why it has
none. The test also fails on a row whose preset a flow has since adopted, and on
a row for a preset that no longer exists.

## Driving one

Generate the RTL, then hand the result to whichever board flow matches the
target device:

```bash
# RTL + constraints for a measurement config
sbt "runMain jop.system.JopTopVerilog wukongDdr3SmpMshr 8 4 buildtree"

# then build it with the board's own flow, pointing CFG at the same invocation
make -C fpga/qmtech-xc7a100t-wukong ddr3-smp-bitstream CFG="wukongDdr3SmpMshr 8 4"
```

Output lands in `build/<config>/`, where `<config>` is the sanitised invocation
— `build/wukongDdr3SmpMshr-8-4/` for the example above. `make print-cfg-dir
CFG="..."` prints it, and is the only thing that should be used to compute it;
reconstructing the name by hand is how two copies of a naming rule come to
disagree.

## The pairing rule

An A/B result means nothing unless the two arms differ in exactly one field.
This has already gone wrong once: a comparison preset carried its own confound
because the two halves had different core counts. Diff both arms field by field
before trusting any number that comes out of them.

`wukongDdr3SmpMshr` is derived from `wukongDdr3Smp`, **not** from `wukongSmp` —
which is a different preset with a different memory profile, and getting that
wrong cost a detour when the pair was first built.
