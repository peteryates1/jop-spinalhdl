# Item 130 — ~~`JopTop` silently overrides four `memConfig` fields the preset declares~~ — CLOSED 2026-12-03: what a preset declares is what is built, and the summary says what is built

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 130](../current-status.md#item-130).


**Found 2026-09-01**, as the shared root of two separate boundary-review
findings and of a wrong conclusion I reached earlier the same day.

`JopTop.scala:494` and `:504-515` (and again at `:761-771` for the dual-cluster
path) rewrite the per-core config after the preset has been resolved:

```scala
val burstLen = if (sys.cpuCnt > 1 && isSdr) 4 else 0
...
  burstLen = burstLen,
  stackRegionWordsPerCore = 8192,          // or: if (board.useStackCache) 8192 else 0
  useStackCache = (isDdr3 && sys.cpuCnt == 1) || (isSdr && board.useStackCache)
```

**So the preset is not what gets built.** `ep4cgx150DbFull` declares
`burstLen = 4` and `stackRegionWordsPerCore = 1024`; both are discarded. Every
preset's own `useStackCache` is discarded unconditionally.

**Verified against ELABORATED RTL, not by reading** — the BMB length port width
is `burstLengthWidth`, so it reports `burstLen` directly:

| build | `io_bmb_cmd_payload_fragment_length` | effective `burstLen` |
|---|---|---|
| `ep4cgx150Serial` | `[1:0]` | 0 |
| `wukongFull` | `[1:0]` | 0 |
| `colorlightI5Sdram` | `[1:0]` | 0 |
| `ep4cgx150Smp-8-50` | `[3:0]` | **4** |
| `ep4cgx150Smp-12-36` | `[3:0]` | **4** |

**This corrected a wrong conclusion of mine.** I had grepped `JopConfig.scala`,
found `burstLen` set on exactly one preset, and stated that the burst path was
dead on every buildable board. It is not: it is live on every SDR SMP build,
including the hardware-validated 8- and 12-core EP4CGX150s. Concluding from an
absence in one file is the exact trap the boundary-review prompts warn about,
and I walked into it while running them.

**It also breaks a harness that was fixed for precisely this.**
`JopSmpSdramSim.scala:47-58` carries a long comment explaining that the harness
used to hardcode `burstLen = 4` while "the board runs burstLen = 0", and was
corrected to derive from the preset — "TAKEN FROM THE BOARD PRESET, not
hand-rolled … cannot drift again". But `JopConfig.ep4cgx150Smp(n).system
.coreConfig` yields `burstLen = 0`, and the board builds `4`. The fix moved the
divergence rather than removing it, and the comment now asserts the opposite of
what the RTL does. **`ep4cgx150Smp` has `board.useStackCache = false`**
(`Board.scala:718` is `WukongXC7A100T`, the only board that sets it), so the
harness matches the board on that field — by luck, not by derivation.

**Consequence.** Anything reading the preset — a simulation harness, the build
summary, a test, a person — describes a different machine than the one on the
bench. `JopTopVerilog.scala:221` prints "Stack cache: on" from
`sys.coreConfig.useStackCache`, i.e. the PRESET, so the builds that actually
have it say nothing.

**Fix shape:** the override belongs in config resolution, where the preset can
see and record it, not in the top level after the fact. Until then, every one of
these four fields is a place where the preset lies.

**2026-11-05.** The block has lived in `JopConfig.builtCoreConfig` since
`04a32f5`, and the move drifted on its own: the BRAM branch was unreachable, so
every BRAM system was built by the SDR branch -- the preset's size whatever
BRAM `JopTop` was given, and on the Wukong a spill region for a stack cache it
does not have. [Item 176](../current-status.md#item-176) has it; `BramBuildTest` now holds every
BRAM preset to the BRAM branch.

**Closed 2026-12-03.** What was left after the move to `builtCoreConfig`:

- **A preset still declared values the build discarded.** `PresetIsBuiltTest`
  checks every preset's every system: a field it leaves at its default is the
  build's to derive, one it sets must be what is built. Red on four presets,
  all from one declaration: `ep4cgx150DbFull` (and `DbV5Eth`, `DbV5Mii`,
  `DbVgaDma`, built from it) set `burstLen = 4` and
  `stackRegionWordsPerCore = 1024`, carried over from `JopDbFpgaTopVerilog`,
  and one SDR core on a board with no stack cache is built with 0 and 0.
  The declaration is gone. RTL for `ep4cgx150DbFull` and `ep4cgx150DbV5Eth`,
  generated before and after, is identical but for the summary's timestamp.
  No preset sets `addressWidth`, `mainMemSize` or `useStackCache` against
  the build.
- **The summary said "Stack cache: on" from the preset.** It now asks
  `builtCoreConfig`. Red on 22 builds that have the stack cache and said
  nothing -- every Wukong, XC7A100T and Alchitry Au build and the i9+'s two
  Ethernet builds; green after.
- **`JopSmpSdramSim`'s comment** that this record called wrong now describes
  the as-built config, which it reads.
- `jop.config.*`: 229 of 229.

**Guard: `PresetIsBuiltTest`** (both checks), in `jop.config`, which CI runs.
