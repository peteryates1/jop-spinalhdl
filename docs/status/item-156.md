# Item 156 — ~~two attached boards could not be programmed, and nothing noticed~~ — FIXED 2026-09-11

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 156](../current-status.md#item-156).


Guard: `.github/scripts/check-probe-selection.sh`

**Found 2026-09-11** while running DoAll and the GC soak on every attached
board. Two of the six could not be programmed at all, for two different reasons
with one shape: **Board.scala's probe and tool fields are fallbacks, and a
fallback that is wrong for a given board cannot announce itself.**

| board | declaration | what happened |
|---|---|---|
| Alchitry Au V2 | `consoleAlias` but **no** `probeAlias` | `hw_verify` refused it: *"board 'alchitry-au-v2' has no PROBE_ALIAS in its config"* |
| CYC5000 | neither `loaderCable` nor `loaderBoard` | `HwVerifyDescriptor` fell back to `PROGRAM_TOOL=quartus`; Quartus never enumerates its Arrow blaster |

**The Alchitry is the more expensive of the two.** It was the ONE attached board
that could not be hardware-verified, so nothing ever ran it — which is precisely
why [item 153](../current-status.md#item-153)'s 197 unclocked register pins survived undetected. A
board that is never tested generates no evidence that anything is wrong with it.

**The CYC5000's failure read as dead hardware.** `openFPGALoader -b cyc5000`
returned *"Read ID failed"* and *"SPI flash write failed"*. It was in fact
programming the **Alchitry**: both probes are FTDI parts on vid:pid `0403:6010`,
so a bare `-b` takes whichever enumerated first. `--detect` settled it —
*"idcode 0x362d093 manufacturer xilinx family artix a7 35t"* — a Xilinx part
answering for a Cyclone V. Two more defects sat behind that one:

- `hw_verify.program()` selected the probe by `--busdev-num` only in the
  `LOADER_CABLE` branch, on the reasoning that *"two dirtyJtag probes are
  attached"*. Two **FTDI** probes are attached too. Selection now happens in
  both branches.
- `find_bitstream` ignored which tool would read the file. openFPGALoader
  refuses a `.sof` (*"please use rbf or svf file"*), and the resulting
  *"Failed to claim FPGA device: Error: wrong file"* reads like a probe problem
  and is a file-format one. It now prefers `.rbf` for openFPGALoader, which also
  stops the "more than one bitstream" guard firing on a directory that
  legitimately holds both.

**Why a guard and not four fixes.** `fpga/scripts/jtag_probe_map` already
records what is physically attached and what *kind* of probe each board has.
Nothing joined that to Board.scala, so a board could name a probe the registry
has never heard of, or sit on a tool that cannot drive its probe kind, and the
first symptom would arrive as a hardware fault months later. The guard asserts
the join: every board with a `consoleAlias` has a `probeAlias`; every
`probeAlias` resolves in the registry; and the kind the registry records matches
the tool `HwVerifyDescriptor` will compute (`usb-blaster` → Quartus, because the
openFPGALoader busdev patch covers dirtyJtag only; everything else →
openFPGALoader, because Quartus cannot see it).

Proved red against `Board.scala` at 39611af — it named both defects — and
against a typo'd alias and a no-parse tripwire. Running that red proof is what
found the guard's *own* bug: tab-separated records plus `read` (tab is IFS
whitespace, so a run of them collapses) slid the Alchitry's empty `probeAlias`
field left, and the guard reported the right board for the wrong reason. A green
run would never have shown it.

**All six attached boards now pass**, DoAll 68/68 and the GC soak, timing MET:
EP4CGX150, XC7A100T + DB V5, Wukong, Colorlight i5, CYC5000, Alchitry Au. The
A-E115FB stays out — its Pico blaster died and the board is powered off.
