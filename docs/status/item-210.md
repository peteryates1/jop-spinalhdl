# Item 210 — ~~The Wukong's console drops or swaps bytes at 2 Mbaud~~ — CLOSED 2026-12-19: the CH340 bridges garble at 2 Mbaud; they run at 1 Mbaud, chosen by the part

Moved out of `docs/current-status.md` on 2026-12-19 when it closed ([item 155](../current-status.md#item-155)): its entry in the index is [item 210](../current-status.md#item-210).

> **CLOSED 2026-12-19.** Measured with a new instrument:
> `java/apps/Small/src/test/UartStream.java` sends 20,000 numbered lines of
> a rotating pattern (1.56 MB) at full line rate, polling the UART inline;
> `fpga/scripts/uart_stream_check.py` regenerates each line from its number
> and names every error -- dropped, inserted, changed -- and every lost
> line. Validated in JopSim (all exact; one planted drop found).
>
> | board | bridge | rate | errors per million bytes | kind |
> |---|---|---|---|---|
> | EP4CGX150 | CP2102N | 2 M | **0** | -- |
> | Wukong | CH340N | 2 M | **17,543** | bytes changed and moved a few places |
> | Wukong | CH340N | 1 M | 72 | whole chunks lost under saturation; none garbled |
> | Wukong | Pico 2 W bridge | 2 M | 30 | one ~16 KB chunk lost under saturation |
> | A-E115FB | CH340 | 2 M | 1,172 | mostly drops |
> | A-E115FB | CH340 | 1 M | 115 | chunks lost under saturation |
>
> The UART RTL and the app are the same on every board, and the CP2102N
> carries the stream exactly: JOP's transmit path is clean, the CH340
> bridges are not. `wukongFull` alone had been moved to 1 Mbaud for this
> (its GcPauseTest once printed `hSize=6696246` for 66562496); every other
> Wukong preset inherited 2 Mbaud, and `ae115fbDdr2` named it.
>
> **Fix:** `jop.config.ConsoleRate` is the one answer for a console's rate
> -- for the RTL, the build summary the hosts read, and hw_verify -- where a
> `2000000` fallback was written four times; a CH340-class part defaults to
> 1 Mbaud. **On the board:** `wukongSdrSmp 4 75` rebuilt at the new default
> (timing +0.039 ns), SmpGcTest 5/5 `SMPGC OK`, and every line shape of the
> five transcripts occurs in all five (no garbled line; at 2 Mbaud every
> transcript had some); `ae115fbDdr2` rebuilt at 1 Mbaud (+1.082 ns), DoAll
> 68/68 x2.
>
> **What is left, and why it is not an item:** at full line rate for
> seconds, the CH340s at 1 Mbaud and the Pico bridge lose whole chunks --
> host-side buffering, not corruption. A console never runs saturated for
> long; a test that streams through one should check what it receives, as
> `uart_stream_check.py` does.
>
> Guard: `jop.config.ConsoleRateTest` -- no preset runs a CH340-class
> console above 1 Mbaud (red on 17 presets: 14 Wukong, 3 A-E115FB).


**Filed 2026-12-14** from item 41's and item 3's board runs.

- `wukongDdr3SmpMshr 8 4 Ddr3_366` (91.68 MHz), SmpGcTest x5: every transcript
  has garbled words -- `AGRsE` / `AREE` for `AGREE`, `STACKROiT`, `virifed`,
  `oeittd`, `minor  10verified` (a space moved) -- and run 2's verdict arrived
  as `SMPKC O`, so `hw_verify` scored a FAIL on a run that finished
  `errors 0`, `lost 0` in all 8 rounds and `JVM exit!`.
- `wukongSdrAllCu` (SDR, 100 MHz), GcPauseTest: `cotrup 0` for `corrupt 0`.

Two builds, two memory systems, two clocks (100 MHz divides 2 Mbaud exactly;
91.68 MHz gives +1.85 %), one board -- so the board's serial path (the
Wukong's Pico 2 W UART bridge, its CDC to the host) is the first suspect, not
the design. Nothing is measured yet: the error rate per byte, whether bytes
are dropped, swapped or both (`cotrup` vs `corrupt` reads as both), whether it
follows the baud rate, and whether a JOP image's TX is clean on a scope.

Why it matters: the console is how every board run is judged. Garbling can
turn a pass into a FAIL (seen) or, in principle, a failure line into noise.
`hw_verify` already judges DoAll by its `ok` count, not one string; SmpGcTest
is judged by one string.
