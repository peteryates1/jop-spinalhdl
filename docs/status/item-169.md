# Item 169 — ~~Stray bytes in the serial-boot handshake shift the microcode stack, and the checksum send-back then overwrites the constant table~~ — CLOSED 2026-10-28: the loader's stack is balanced; the i5 boots cleanly through 10 and 20 stray bytes

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 169](../current-status.md#item-169).


**Found 2026-10-27**, checking every stack board's Ethernet: NetTest on
`xc7a100tDbEth` and on `colorlightDbI5Eth` printed `GC: generational, ` and
then the card size with bits missing, then `Uncaught exception:` without end.
Each computed character came out ANDed with a constant -- `04 00 00` for `512`
(mask 0xc4), `21 20` for `32` (mask 0x61) -- while the literal strings around it
printed correctly.

**The first diagnosis was wrong, and was pushed; kept here so it can be read
against the right one.** It said two never-executed bytes of the image decide
it: the XC7A100T's NetTest differs from the Wukong's working one only in
`NUM_INTERRUPTS` (`iconst_4` against `iconst_5` in `JVMHelp.init`), and crossed
images and bitstreams seemed to show that only that pairing failed. Every arm
was ONE run. The same "failing" i5 image then booted cleanly twice with nothing
sent to the board first. What varied was the serial line, not the image.

**The mechanism** (`asm/src/jvm.asm`; `bz`/`bnz` pop their operand -- the
download loop's `dup` before `bnz` depends on it):
- **The ready handshake loses a word per byte received.** `rdy_got_byte`
  pops the deadline, XORs the byte with 0x55, and `bz rdy_done` pops the
  result; then BOTH exits pop again (`rdy_done: pop`, and `pop` before
  `jmp rdy_send` on a non-ACK byte), from an empty stack. Each stray byte
  before the host's 0x55, and the 0x55 itself, drops SP one word below
  `stack_init` (64).
- **The checksum send-back leaks three words.** Bytes 3, 2 and 1 each compute
  `(b >> n) & 255` before the TX-ready loop and again after it; the first copy
  is never popped. Byte 0 does not, which marks the others as leftovers.
- **The ACK wait pops one word too many** (`pop` after `bnz ser_retry`, and in
  `ser_retry`).

With enough stray bytes, the three leaked checksum bytes land on the stack
RAM's constant table (RAM[32..59] in the serial build). With ten, the top byte
lands on RAM[56] -- `ldi 65535`, i2c's mask -- and every computed char is ANDed
with it: 0xc4 is the top byte of the XC7A100T image's checksum `0xc40b142d`,
0x61 of the i5 image's `0x614857ae`. The neighbouring constants go with it and
the program dies.

**Reproduced on demand on the i5** (`colorlightDbI5Eth`, the same NetTest
image every time; N non-ACK bytes sent one per 0xAA, then a normal download):

| stray bytes | result |
|---|---|
| 0, 4, 6 | clean boot, `main()` runs |
| 8, 9 | banner correct, then the exception loop |
| 10 | the original failure exactly: `GC: generational, ! -word cards` |
| 11, 12 | banner garbled differently, exception loop |

Every serial-boot board is exposed: the microcode is shared. The stray bytes in
the two original runs came from the line; both boards' console and JTAG share
one dirtyJtag Pico, but the source was not pinned down -- and once the
microcode is balanced it should not matter.

**Fixed 2026-10-28, test first.** `SerialBootStackTest` (`jop.pipeline`, so
CI's simulation-tests job runs it) boots the real SERIAL microcode in the BRAM
harness through the protocol `download.py` speaks, with stray bytes injected
one after each 0xAA as above. It requires SP never to drop below `stack_init`
from the first 0xAA to `cpux_boot`, and to be exactly `stack_init` there. It
names no ROM addresses: the labels come from `rom.mif`'s listing and
`stack_init` from the preprocessed source. Red on the old microcode, and to the
word what the mechanism predicts, `stack_init + 1 - N` at `cpux_boot`:

| case | lowest SP | SP at `cpux_boot` |
|---|---|---|
| clean download | 63 | 65 |
| 10 stray bytes | 53 | 55 |
| 2 stray, NACK, retry with 3 stray | 59 | 61 |

So even a CLEAN serial boot started Java's stack one word up, at 65, on every
serial-boot board -- harmless, but not the 64 every BRAM sim boots with -- and
each NACKed retry moved it again. The fix removes the four extra pops and the
three leaked checksum copies (19 ROM words); the test is green and CI's
simulation-test filter passes 597/597 locally. The simulation and flash
microcode are unchanged (identical preprocessed code) and the stack RAM image
is byte-identical, so no Java image needs rebuilding.

On the i5, `colorlightDbI5Eth` rebuilt with it (post-route 50.72 MHz against
40, every clock PASS), the same NetTest image (checksum `0x614857ae`):
- 10 stray bytes, the original failure: `GC: generational, 32-word cards`, and
  NetTest runs;
- 20 stray bytes: boots, and passes the ping, UDP and TCP checks of the
  network table in `docs/peripherals/networking.md` (ping 20/20 and 5/5, UDP
  22/1400 B and TCP 10/50 KB identical), with 192.168.0.123 confirmed silent
  while the i5 sat in its handshake, so no other board answered for it;
- no stray bytes: DoAll 68/68 through `hw_verify.py`.

Guard: `spinalhdl/src/test/scala/jop/pipeline/SerialBootStackTest.scala`, in
CI's simulation-tests (`jop.pipeline.*`); red on the old loader as tabled above.

**Bitstreams built before this still carry the old loader**, on every
serial-boot board, until they are rebuilt. Where the original runs' stray bytes
came from is still not pinned down; the loader no longer cares.
