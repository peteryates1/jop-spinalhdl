# Item 73 — ~~`ep4cgx150DbVgaDma` misses by −1.011 ns~~ — CLOSED 2026-12-09: the Altera SDR bridge registers its command; every seed meets

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 73](../current-status.md#item-73).


Not the BRAM path of item 71 -- a different subsystem. The four worst paths all
END at the same node:

```
BmbSdramCtrl32|AlteraSdramAdapter|altera_sdram_tri_controller|efifo_module|entry_1[40]
```

and start from `BmbMemoryController` (`bcFillCount`, `addrReg`) and from
`VgaBmbDma`'s clock-crossing FIFO. That is two masters arbitrating into the
SDRAM controller's command FIFO, with the arbitration mux on the critical path.
Lowering the clock would close it, but that is a workaround for a real
arbitration path rather than a fix, so it is left open and the preset is
**unverified**. It is the board's only remaining violated flow.

**Closed 2026-12-09** (agent, then merged; 0b631514, 5096eb46).

- **The path, as described:** one cycle from the masters (BmbMemoryController
  `addrReg`/`bcFillCount`, the stack's `a`, VgaBmbDma's clock-crossing FIFO)
  through the BMB arbiter, `BmbSdramCtrl32`'s 32→16 split and its `+1`
  address adder, and AlteraSdramAdapter into `efifo_module|entry_*` (the
  address field).
- **The fix:** `BmbSdramCtrl32` registers its BMB command
  (`io.bmb.cmd.m2sPipe()`, in front of the split) whenever `useAlteraCtrl` --
  **every Altera SDR preset**, the scope chosen by the user: every EP4CGX150
  preset including SMP, `minimum`, CYC5000, MAX1000 SDR and EP4CE6.
  SdramCtrlNoCke (every sim, non-Altera 16-bit SDR), `BmbSdramCtrlWide`
  (Colorlight), DDR2/DDR3 and BRAM builds are unchanged. `registerCmd =
  Some(true|false)` forces it for measurement. Throughput is unchanged (m2sPipe
  ready is `!valid || ready`); latency is one cycle per BMB command.
- **Timing**, final STA, worst corner Slow 1200 mV 100 C, Unconstrained Clocks 0:

  | `ep4cgx150DbVgaDma` | seed 1 | 2 | 3 | 4 | 5 |
  |---|---|---|---|---|---|
  | before, WNS (ns) | −0.289 | +0.035 | −0.950 | −0.867 | −0.816 |
  | after, WNS (ns) | **+0.170** | **+0.499** | **+0.190** | **+0.545** | **+0.333** |

  Into the efifo: −0.95 → +4.7..+5.1 ns; the arbiter path now ends at the new
  register with ~+0.93 ns. `ep4cgx150Serial` over seeds 1-4: +0.463..+0.790
  off, +0.462..+1.180 on -- not worse (worst path there is fetch RAM →
  microcode ROM, unrelated).
- **Cost:** DoApp on SDR at 80 MHz, Kfl 12,941 → 12,545/s (−3.1 %); every
  transaction category exactly +1.00 cycle. 2-core SMP SDRAM boot +4.8 %.
- **Hardware:** the EP4CGX150 has no blaster attached. The CYC5000 (Cyclone V,
  Altera SDR controller, so it carries the register) ran **DoAll 68/68,
  timing MET** at d26c4e43. Its 2-core preset does not fit the device, with or
  without the register -- filed as [item 204](../current-status.md#item-204).
- **Watch:** VgaDma's new worst path is unrelated to the SDRAM -- StackStage
  `a` → the Ethernet `MacRxBuffer` read address, +0.170 ns at seed 1 (−0.289
  there before the fix too).
- `DoAppMemTimeSdrSim`'s 400M-cycle cap stops it inside UdpIp, so it gives no
  UdpIp or Lift score (its comment's ~260M estimate is wrong).

Guard: `spinalhdl/src/test/scala/jop/memory/SdramCommandRegisterTest.scala`. It
walks the generated `BmbSdramCtrl32` backwards from the adapter's
`io_bus_cmd_*` inputs through `assign`s and `always @(*)`, stopping at
flip-flops, and fails if it reaches an `io_bmb_cmd_*` input port. Red on the
parent (address, data, mask, valid, opcode, length and context all reached); a
`registerCmd = Some(false)` control shows the walk reaches the address.
`BmbSdramCtrl32Test` runs its five tests with the register off and on.
