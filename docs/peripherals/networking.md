# JOP Networking — TCP/IP Stack

Comprehensive documentation for the JOP networking module: a poll-based TCP/IP
stack, first run on the QMTECH EP4CGX150 + DB_FPGA daughter board with RTL8211EG
Gigabit Ethernet PHY, and since 2026-10-11 on the Colorlight i9+ (RGMII at
100 Mb/s; see [Colorlight i9+](#colorlight-i9-rgmii-at-100-mbs)), at
1000 Mb/s since 2026-11-10 ([below](#colorlight-i9-rgmii-at-1000-mbs)).

| Board | PHY / interface | Preset | Hardware |
|-------|-----------------|--------|----------|
| EP4CGX150 + DB_FPGA V4 | RTL8211EG, MII 100 Mb/s | `ep4cgx150DbFull` | ping, UDP and TCP echo, DHCP, DNS at 100M, no receive errors on any content, DoAll 68/68 (2026-10-12, below); at 1 Gb/s, GMII, 3-5 % of received frames failed CRC, a hardware limit of this module (status item 166); 2026-11-10 with the 16 KB receive buffer: TCP echo 96 kB/s each way, DoAll 68/68 ([receive buffer](#receive-buffer)) |
| EP4CGX150 + DB_FPGA V5 | RTL8211EG, MII 100 Mb/s | `ep4cgx150DbV5Mii` | ping, UDP and TCP echo, DHCP, DNS at 100M, no receive errors on any content (2026-10-12, below) |
| XC7A100T + DB_FPGA V5 | RTL8211EG, MII 100 Mb/s | `xc7a100tDbMii` | ping, UDP and TCP echo at 100M, no receive errors on any content, DoAll 68/68 (2026-10-28); at 1 Gb/s (`xc7a100tDbEth`) frames whose data toggles are lost and TCP fails (status item 170); 2026-11-10 with the 16 KB receive buffer: TCP echo 114 kB/s each way, DoAll 68/68 ([receive buffer](#receive-buffer)) |
| Colorlight i9+ on fpga-db-colorlight-i5 | B50612D U9, RGMII 100 Mb/s | `colorlightDbI9PlusEth` | ping, UDP and TCP echo, DHCP, DNS (2026-10-11); again 2026-10-12 after the controller fix, DoAll 68/68; on a v6.0 module 2026-11-10 (no DNS run); the same day with the 16 KB receive buffer: TCP echo 63 kB/s each way, DoAll 68/68 ([receive buffer](#receive-buffer)) |
| Colorlight i5 on the second fpga-db-colorlight-i5 | B50612D U28, RGMII 100 Mb/s | `colorlightDbI5Eth` | ping, UDP and TCP echo, DHCP, DoAll 68/68 (2026-10-27, [below](#colorlight-i5-rgmii-at-100-mbs)); 2026-11-10 with the 16 KB receive buffer: TCP echo 50 kB/s each way, DoAll 68/68 ([receive buffer](#receive-buffer)) |
| Colorlight i9+ on fpga-db-colorlight-i5 | B50612D U9, RGMII 1000 Mb/s | `colorlightDbI9PlusEth1000` | ping, UDP and TCP echo, DHCP at 1000M, no receive errors, DoAll 68/68 (2026-11-10, v6.0 module, below); TCP echo 63 kB/s each way; the link at line rate through the hardware UDP echo, 989.9 Mb/s, about 2.9 GB each way with no FCS error; JOP itself stays at 100 Mb/s ([below](#colorlight-i9-rgmii-at-1000-mbs)) |
| A-E115FB (EP4CE115 + DDR2) | 88E1111, GMII 1 Gb/s | `ae115fbDdr2Eth` | ping, UDP and TCP echo, DHCP, DNS at 1000M, no receive errors on any content, DoAll 68/68 (2026-10-12, below); 2026-11-10 with the 16 KB receive buffer: TCP echo 87 kB/s each way, DoAll 68/68 ([receive buffer](#receive-buffer)) |
| QMTECH Wukong V3 | RTL8211EG, GMII 1 Gb/s | `wukongFull` | ping, UDP and TCP echo, DHCP, DNS at 1000M (2026-10-12), DoAll 68/68; the same build with the re-latch restored: `Link UP 1000M` and nothing received (below); 2026-11-10 with the 16 KB receive buffer: TCP echo 134 kB/s each way, DoAll 68/68 ([receive buffer](#receive-buffer)) |

## Status

| Feature | Status | Notes |
|---------|--------|-------|
| Link layer (EthDriver) | Working | GMII and RGMII 1 Gb/s; MII and RGMII 100 Mb/s; MDIO PHY management |
| Link watch (NetLoop) | Working | The PHY read every 500 ms after init; a link that comes up later, or drops and returns, is reported and (re)starts DHCP ([status item 217](#the-link-after-init)) |
| ARP | Working | 8-entry cache, snooping, gratuitous ARP |
| IPv4 | Working | No fragmentation (MTU 1500 sufficient) |
| ICMP echo (ping) | Working | No loss; the EP4CGX150's 3-5 % at 1 Gb/s was its RX clock (status item 166) |
| UDP | Working | Echo tested on port 7; a hardware echo at line rate on the i9+'s gigabit build (port 7007) |
| TCP | Working | Echo verified on port 7; large payload (10KB+) with backpressure; 50 to 134 kB/s each way on six boards, the CPU the limit ([receive buffer](#receive-buffer)) |
| DHCP | Working | Client state machine, lease renewal, optional (NetConfig.useDhcp) |
| DNS | Working | Blocking A record resolver, 4-entry cache, 5-min TTL cap |
| java.net API | Written | Socket, ServerSocket, DatagramSocket stubs |

## Architecture Overview

```
┌──────────────────────────────────────────────────────────────────┐
│  Application (NetTest.java / DhcpTest.java)                      │
│    ├── UDP echo server (port 7)                                  │
│    ├── TCP echo server (port 7)                                  │
│    └── Main loop: toggleWd() → NetLoop.poll() → process I/O     │
├──────────────────────────────────────────────────────────────────┤
│  java.net API                                                    │
│    Socket, ServerSocket, DatagramSocket, DatagramPacket,         │
│    InetAddress, SocketException                                  │
├──────────────────────────────────────────────────────────────────┤
│  Transport Layer                                                 │
│    ├── TCP  (772 lines, RFC 793 state machine, all 11 states)   │
│    ├── UDP  (190 lines, send/receive + broadcast/direct)        │
│    ├── ICMP (140 lines, echo reply)                             │
│    ├── DHCP (350 lines, client state machine, lease renewal)    │
│    └── DNS  (260 lines, blocking A resolver, 4-entry cache)    │
├──────────────────────────────────────────────────────────────────┤
│  Network Layer                                                   │
│    ├── IP   (182 lines, header/checksum/dispatch)               │
│    └── Arp  (265 lines, cache + snooping + request/reply)       │
├──────────────────────────────────────────────────────────────────┤
│  Link Layer                                                      │
│    ├── EthDriver (288 lines, MAC + PHY MDIO)                   │
│    ├── Packet    (135 lines, int[] buffer with byte accessors)  │
│    └── EthMac HW object (volatile I/O registers)                │
├──────────────────────────────────────────────────────────────────┤
│  SpinalHDL RTL                                                   │
│    ├── Eth       (I/O device: Mac + Mdio)                       │
│    ├── Mac       (registers around MacEth; optional RX capture) │
│    ├── MacEth    (preamble → CRC → aligner → buffer CDC)        │
│    ├── Rgmii100  (RGMII at 100 Mb/s, Colorlight i9+ only)       │
│    └── Rgmii1000 (RGMII at 1000 Mb/s, Colorlight i9+)           │
├──────────────────────────────────────────────────────────────────┤
│  FPGA Hardware                                                   │
│    ├── pll_125      (125 MHz GMII TX clock, Altera; generated)  │
│    ├── RX capture in I/O registers (generated constraints)      │
│    └── PHY: RTL8211EG, 88E1111 or B50612D (GMII/MII/RGMII)      │
└──────────────────────────────────────────────────────────────────┘
```

## Source Files

### Protocol Stack (`java/net/src/com/jopdesign/net/`)

| File | Lines | Purpose |
|------|-------|---------|
| `NetConfig.java` | 80 | Static IP/MAC/gateway config, pool sizes, timeouts |
| `EthDriver.java` | 396 | Link layer: PHY init (MDIO), frame send/receive, MAC address handling |
| `Packet.java` | 135 | Frame buffer pool: `int[384]` with little-endian byte accessors |
| `Arp.java` | 265 | ARP cache (8 entries), request/reply, snooping, gratuitous ARP |
| `IP.java` | 182 | IPv4 send/receive, header checksum, protocol dispatch |
| `ICMP.java` | 140 | Echo reply (ping), destination unreachable, diagnostic counters |
| `UDP.java` | 190 | UDP send/receive/broadcast/direct with pseudo-header checksum |
| `UDPConnection.java` | 167 | UDP connection pool (4 slots), single-datagram receive buffer |
| `DHCP.java` | 553 | DHCP client: DISCOVER/OFFER/REQUEST/ACK, lease renewal; started and stopped with the link |
| `DNS.java` | 260 | DNS resolver: blocking A record lookup, 4-entry cache |
| `TCP.java` | 772 | TCP state machine (all 11 RFC 793 states), segment send/receive |
| `TCPConnection.java` | 374 | TCP connection pool (4 slots), retransmit tracking, state management |
| `TCPInputStream.java` | 105 | Circular byte buffer for TCP receive (4 KB) |
| `TCPOutputStream.java` | 134 | Circular byte buffer for TCP send with 3-pointer retransmit (4 KB) |
| `NetLoop.java` | 206 | Main poll loop: the link watch, receive dispatch, round-robin TCP polling |
| `NumFunctions.java` | 87 | TCP sequence arithmetic with 32-bit wraparound |

### java.net API (`java/net/src/java/net/`)

| File | Lines | Purpose |
|------|-------|---------|
| `InetAddress.java` | 80 | IP address wrapper, dotted-decimal parser (no DNS) |
| `DatagramSocket.java` | 88 | UDP socket (non-blocking send/receive) |
| `DatagramPacket.java` | 58 | UDP datagram buffer holder |
| `Socket.java` | 117 | TCP client socket (non-blocking) |
| `ServerSocket.java` | 83 | TCP server socket (non-blocking accept, auto-relisten) |
| `SocketException.java` | 11 | Exception class |

### Hardware (`spinalhdl/src/main/scala/jop/io/`)

| File | Purpose |
|------|---------|
| `Eth.scala` | The Ethernet I/O device: `Mac` and `Mdio` behind one address range |
| `Mac.scala` | The MAC registers around SpinalHDL's `MacEth` (TX/RX buffers, control, stats); optional receive-stream capture (`rxCapture`) or hardware UDP echo (`udpEcho`) |
| `UdpEcho.scala` | The hardware UDP echo: one port's datagrams sent back at line rate without the CPU ([below](#hardware-udp-echo)) |
| `Rgmii100.scala` | RGMII at 100 Mb/s in front of the MAC's 4-bit mode (Colorlight i9+) |
| `Rgmii1000.scala` | RGMII at 1000 Mb/s in front of the MAC's 8-bit mode (Colorlight i9+) |
| `Mdio.scala` | MDIO master for PHY register access |

### FPGA

| File | Purpose |
|------|---------|
| `build/<config>/ip/pll_125.v` | Altera altpll, 125 MHz GMII TX clock: a GMII design's second PLL (`JopConfig.gmii125Pll`), 50 MHz × 5/2 on the EP4CGX150, 25 MHz × 5 on the A-E115FB, written by the ALTPLL builder (status item 173). The hand-written board files it replaced are gone |
| `build/<config>/quartus/*.sdc` and `*.qsf`; `build/<config>/vivado/*.xdc` | Pins, clocks, clock groups and RX capture, generated from the preset (`TimingConstraints`, `QsfGenerator`, `XdcGenerator`); no hand-written Ethernet constraints remain |

### Test Applications

| File | Purpose |
|------|---------|
| `java/apps/Small/src/test/NetTest.java` | UDP+TCP echo on port 7, ICMP ping, diagnostics; turns on the hardware UDP echo (port 7007) where the MAC has one; waits for a link, and prints each lease with its time since `Link UP` (status item 217) |
| `java/apps/Small/src/test/NetBench.java` | Cycles per byte of the stack's per-byte primitives and the bulk paths that replaced them |
| `fpga/scripts/udp_echo_flood.c` | Host tool: floods a UDP echo with numbered, patterned datagrams, checks every echo, reports rates and losses |
| `spinalhdl/src/test/scala/jop/net/` | Host tests of the stack: `JavaNetStack` compiles `com.jopdesign.net` with javac on a shim of `Native`, `Const` and `JVMHelp`; `TcpHostTest` drives its TCP through a fake MAC; `NetStackTest` holds the bulk paths to the per-byte ones; `EthDriverTest` the register writes; `EthDriverPhyTest` the PHY bring-up against a fake PHY on a simulated microsecond clock (status item 214); `LinkWatchTest` the link watch and NetTest against `FakeEthernet`, a PHY, MAC and DHCP server on a cable schedule (status item 217) |
| `java/apps/Small/src/test/DhcpTest.java` | DHCP+DNS test, then UDP+TCP echo on port 7 |
| `java/apps/Small/src/test/HttpServer.java` | HTTP/1.0 file server on port 80, serves files from FAT32 SD card |

## Default Configuration

```
IP address:    192.168.0.123   static default; NetTest, DhcpTest and HttpServer
               wait for a link and take a DHCP lease instead (no fallback),
               reached as <unit>.lan
Subnet mask:   255.255.255.0
Gateway:       192.168.0.1
MAC address:   the unit's, from its board instance (02:4a:4f:50:00:nn);
               02:00:00:00:00:01 for a board with no unit on the LAN
Hostname:      the unit's name (DHCP option 12), e.g. jop-xc7a100t-1
```

Configured in `NetConfig.java`. All addresses stored in network byte order
(big-endian) as 32-bit ints.

## Memory Layout

### Static Allocation (no GC during operation)

| Pool | Count | Size Each | Total |
|------|-------|-----------|-------|
| Packet buffers | 8 | 1536 B (384 words) | 12 KB |
| TCP RX streams | 4 | 4 KB | 16 KB |
| TCP TX streams | 4 | 4 KB | 16 KB |
| UDP RX buffers | 4 | 1472 B | ~6 KB |
| **Total** | | | **~50 KB** |

**JOP memory note**: JOP byte arrays use 1 word (4 bytes) per byte element.
`new byte[1472]` actually allocates ~5.9 KB. The heap fallback in
`Startup.java` was increased to 1 MB (`appEnd + 262144` words) to accommodate
the networking stack.

## Hardware Interface

### Eth Register Map

The EthMac hardware object (`com.jopdesign.hw.EthMac`) maps to I/O address
`Const.IO_ETH`. Five 32-bit registers, and three more with `udpEcho` or
`rxCapture`:

| Offset | Read | Write |
|--------|------|-------|
| +0 | Status: bit 0=TX flush, 1=TX ready, 4=RX flush, 5=RX valid | Control: bit 0=TX flush, 4=RX flush |
| +1 | TX availability (free words in TX FIFO) | — |
| +2 | — | TX data push |
| +3 | RX data pop (auto-pop) | — |
| +4 | RX stats: errors[7:0], drops[15:8] (auto-clear) | — |
| +5 | `udpEcho`: frames taken for echo | `udpEcho`: the board's MAC, bytes 2..5 |
| +6 | `udpEcho`: frames echoed | `udpEcho`: the board's MAC, bytes 0..1 in [15:0] |
| +7 | `udpEcho`: lost to an FCS error [15:0], for want of room [31:16] | `udpEcho`: the port [15:0], on [16] |

`rxCapture`, a diagnostic, uses +5..+7 too; a MAC has one or the other.

### TX Protocol

1. Wait for TX ready (status bit 1)
2. Write frame length in **bits** to offset +2
3. Write `ceil(length/32)` data words to offset +2
4. MacTxBuffer auto-commits after the correct word count

### RX Protocol

1. Check RX valid (status bit 5)
2. Read offset +3 → frame length in bits
3. Read offset +3 repeatedly → data words (auto-pop each read)

**Reads with a side effect are answered once.** +3 pops and +4 clears on the
read strobe, and the CPU gets what the MAC presented in that cycle:
`BmbMemoryController` latches an I/O read in its read cycle and keeps the value
until the next memory operation. Until 2026-10-11 it went on re-latching the same
address, without the strobe, while the pipeline waited (`ioRdPending`, added on
2026-03-01 for an I/O FPU that was removed on 2026-03-10). That handed the CPU
the word AFTER the one it popped: the length read returned the first data word,
so every frame reached the stack one word late and was dropped, and the stats
always read zero. The symptom was status item 68's: link up, frames on the wire
both ways, `Rx=0 Er=0 Dr=0`. The UART's RX data register has the same shape and
read a queued burst one byte late. `BmbMemoryControllerTest` and
`JopUartBacklogTest` pin the fix. `EthRxDiag` (`java/apps/Small`) prints what
the MAC hands the CPU, raw, below the stack.

### Frame Format

Data is **little-endian** within 32-bit words:

```
Word 0: byte[0] in bits [7:0], byte[1] in [15:8], byte[2] in [23:16], byte[3] in [31:24]
Word 1: byte[4] in bits [7:0], ...
```

The `Packet` class provides `getByte(offset)`, `getShort(offset)`,
`getInt(offset)` that handle the byte-to-word mapping and convert to
network byte order (big-endian) for protocol fields.

## SpinalHDL MAC Pipeline

### RX Pipeline (PHY clock domain → system clock domain)

```
PHY pins → [I/O block registers] → rxArea single-stage pipeline
    → MacRxPreamble (detect SFD 0xD5)
    → MacRxChecker  (CRC-32, residue = 0x2144DF1C)
    → MacRxAligner  (pad to 16-bit boundary)
    → MacRxBuffer   (dual-clock FIFO, CDC to system clock)
    → CPU reads via Eth
```

- CRC-32: IEEE 802.3, polynomial 0x04C11DB7, reflected I/O, init 0xFFFFFFFF
- Frames with CRC errors are flagged; MacRxBuffer discards them
- Stats counters (errors, drops) crossed to system clock via PulseCCByToggle

### Receive buffer

MacRxBuffer holds 16 KB of received frames, ten of full size
(`Mac.RxBufferBytes`; a preset can set the Ethernet device's `rxBufferBytes`).
Until 2026-11-10 it held 2 KB, one frame. The CPU takes milliseconds to read
a frame out, and the next one arrives 123 us later at 100 Mb/s, 12 us at 1000,
so the second of two frames that came back to back was dropped. A host's TCP
sends segments in pairs, and it sent each lost one again only after a
retransmit timeout of 200 ms or more.

Each board ran one NetTest image twice: on its last bitstream with 2 KB (built
2026-10-28 to 11-10) and on one built with 16 KB (6a8f141). Three 200 KB TCP
echoes from the lab's VM each time; `Dr` is NetTest's count of frames the MAC
dropped during the run.

| Board | Link | Clock | 2 KB: TCP echo, each way | `Dr` | 16 KB: TCP echo, each way | `Dr` |
|-------|------|-------|--------------------------|------|---------------------------|------|
| Colorlight i5 | RGMII 100M | 40 MHz | 22.0 kB/s | 68 | 50.3 kB/s | 0 |
| Colorlight i9+ | RGMII 100M | 50 MHz | 24.1 kB/s | 66 | 62.9 kB/s | 0 |
| EP4CGX150 + DB_FPGA V4 | MII 100M | 80 MHz | 28.3 kB/s | 71 | 96.1 kB/s | 0 |
| XC7A100T + DB_FPGA V5 | MII 100M | 100 MHz | 29.5 kB/s | 66 | 114.1 kB/s | 0 |
| A-E115FB | GMII 1000M | 75 MHz | 27.3 kB/s | 67 | 87.4 kB/s | 0 |
| Wukong | GMII 1000M | 100 MHz | 31.0 kB/s | 66 | 134.0 kB/s | 0 |

With one frame of buffer every board ran at 22 to 31 kB/s, whatever its
clock: the timeouts set the pace. With 16 KB nothing is dropped, and the rate
follows the CPU. Ping times did not change. Every new bitstream met timing and
passed DoAll 68/68 -- the Wukong on its second run: on the first its 1 Mbaud
console lost a line break and the start of a test's name, merging two `ok`
lines into one. `net_echo_check.py` (echo, reset, idle) and UDP echo at 22 and
1400 bytes passed on each. The i9+ at 1000 Mb/s went from 20.8 to 63 kB/s the
same way ([Throughput](#throughput)).

The buffer costs block RAM: 3.5 of the i9+'s 75 tiles (12 to 15.5, measured
on its gigabit build), and the i5's build now uses 28 of its 56 DP16KD.

### TX Pipeline (system clock domain → PHY clock domain)

```
CPU writes via Eth
    → MacTxBuffer  (dual-clock FIFO, CDC to PHY clock)
    → MacTxAligner (absorb padding)
    → MacTxPadder  (enforce 60-byte minimum)
    → MacTxCrc     (append 4-byte FCS)
    → MacTxHeader  (prepend 8-byte preamble + SFD)
    → MacTxInterFrame (inter-frame gap)
    → txArea registered outputs → PHY pins
```

## GMII Clocking

Three asynchronous clock domains (the EP4CGX150 + DB_FPGA figures; the other
GMII boards differ only in where the 125 MHz comes from):

| Clock | Source | Frequency | Use |
|-------|--------|-----------|-----|
| System (pll clk[1]) | DRAM PLL | 80 MHz | CPU, memory, I/O |
| TX (ethPll clk[0]) | pll_125.v | 125 MHz | MacTxBuffer pop, PHY TX, drives e_gtxc |
| RX (e_rxc) | PHY pin B10 | 125 MHz | MacRxBuffer push, source-synchronous capture |

### RX Clocking Solution

The PHY's `e_rxc` is a CDR-recovered clock — it is **not** phase-locked to
the FPGA oscillator. Source-synchronous capture with I/O block registers is
the correct approach.

**Key constraint**, generated into the project's `.qsf` (`QsfGenerator`; on
Vivado, `IOB TRUE` from `XdcGenerator`):
```
set_instance_assignment -name FAST_INPUT_REGISTER ON -to e_rxd[0]
... (all 8 data bits, e_rxdv, e_rxer)
```

This places the first register stage in the I/O block, providing ~6ns setup
margin at 125 MHz (8ns period minus ~2ns PHY output delay).

**Tested approaches** (200-packet ICMP ping at 1Gbps, February 2026):

| Approach | ICMP Loss | Notes |
|----------|-----------|-------|
| PLL mesochronous 0° | 24% | Random phase vs CDR clock |
| PLL mesochronous 90° | 14% | Best mesochronous result |
| PLL mesochronous 180° | 34% | Worst mesochronous result |
| CRC disabled (mesochronous) | 30% | Proved data genuinely corrupted |
| **Source-sync rising + FAST_INPUT_REGISTER** | **2.5%** | **The GMII configuration since** |
| Source-sync falling + FAST_INPUT_REGISTER | 16% | Wrong edge for data eye |

**The residual 2.5 % was not timing margin.** `e_rxc` is on PIN_B10 (Column
I/O), which cannot reach the FPGA's global clock network, and the loss was put
down to that routing at the time. It was the board: B10 picks up extra edges
when six or more RXD lines rise together, so the loss depends on frame content
and the router's DHCP offer was among the worst cases (status item 166, below).
The EP4CGX150 now runs MII at 100 Mb/s. The A-E115FB runs this GMII capture at
1 Gb/s with 0 CRC errors in a ping flood, and the Wukong answered every ping
and echo it was sent.

### MacEthNoCrc

`MacEthNoCrc.scala` was a copy of MacEth with the `MacRxChecker` stage removed,
created during debugging to test whether CRC errors were from real data
corruption or a checker bug. Result: disabling CRC gave 30% loss (same as
mesochronous), proving the data was genuinely corrupted. Upper-layer checksums
(IP/ICMP) caught the same errors. The file was deleted on 2026-03-08
(`7de7055`).

## Protocol Details

### Packet Buffer

`Packet.java` provides a pool of 8 statically allocated `int[384]` buffers
(1536 bytes each, max Ethernet frame). Byte accessors handle the little-endian
word mapping:

```java
// byte offset → word index and bit position
int wordIndex = off >>> 2;
int byteInWord = off & 3;
int shift = byteInWord << 3;
// getByte: (buf[wordIndex] >>> shift) & 0xFF
// setByte: clear bits, OR in new value
```

Network byte order (big-endian) conversion for multi-byte fields:
```java
// getShort(off): getByte(off) << 8 | getByte(off+1)
// getInt(off):   getByte(off) << 24 | getByte(off+1) << 16 | ...
```

### ARP

- 8-entry cache: `ip[]`, `macHi[]`, `macLo[]`, `age[]`
- `resolve(pkt, ip)`: lookup cache → hit: set dst MAC, return true;
  miss: send ARP request, return false (caller retries next poll)
- **Snooping**: `IP.receive()` calls `Arp.learnFrom()` for every IP frame,
  populating cache entries from observed traffic without explicit requests
- **Gratuitous ARP**: Broadcast at startup and periodically to announce
  presence and pre-populate peer caches
- Gateway routing: `NetConfig.nextHop(ip)` returns gateway IP for off-subnet
  destinations; ARP resolves gateway MAC

### IP

- Header: version=4, IHL=5 (no options), don't-fragment flag always set
- TTL: 64 (NetConfig.IP_TTL)
- Checksum: one's complement sum of 16-bit header words, carry folding
- Protocol dispatch: 1=ICMP, 6=TCP, 17=UDP
- Pseudo-header checksum helper for TCP/UDP (src IP + dst IP + protocol + length)

### ICMP

- Echo reply: receives type 8 (echo request), responds with type 0 (echo reply)
- Swaps source/destination addresses, recalculates checksum
- Sends ICMP destination unreachable (type 3, code 3 = port unreachable) when
  UDP receives a datagram for an unbound port
- Diagnostic counters: `pingRxCount`, `pingSentCount`, `pingFailCount`

### UDP

- Checksum includes pseudo-header (IP src, dst, protocol, length)
- Checksum value of 0 means "no checksum" (allowed by RFC 768)
- Delivery: find `UDPConnection` by destination port; if no match, send ICMP
  port unreachable
- `UDPConnection`: single-datagram receive buffer (latest-wins, no queuing)
- `sendBroadcast()`: send from caller-specified source IP to broadcast
  (used by DHCP)
- `sendDirect()`: send from pre-loaded packet buffer to unicast destination
  (used by DNS, DHCP renewal)
- Receive intercepts: port 68 → DHCP, DNS.pendingPort → DNS (before
  UDPConnection lookup, zero connection slots used)

### DHCP

DHCP client (RFC 2131). Optional — `NetConfig.useDhcp = false` (default).

**States**: `INIT → SELECTING → REQUESTING → BOUND → RENEWING → REBINDING`

**4-message exchange**:
1. Client broadcasts DISCOVER (from 0.0.0.0:68 to 255.255.255.255:67)
2. Server responds with OFFER (unicast or broadcast to client)
3. Client broadcasts REQUEST (includes server ID + requested IP)
4. Server responds with ACK → client applies IP/mask/gateway/DNS

**Lease renewal**:
- T1 (default 50% of lease) → unicast REQUEST to server (RENEWING)
- T2 (default 87.5%) → broadcast REQUEST (REBINDING)
- Lease expiry → restart from INIT

**Options parsed**: subnet mask (1), router (3), DNS (6), lease time (51),
message type (53), server ID (54), T1 (58), T2 (59)

**Retry**: 4-second timeout, max 4 retries per state, then restart from INIT.

**The link** (status item 217): NetLoop calls `DHCP.start()` whenever the
link comes up -- at init, or a look after the watch sees it later -- and
`DHCP.stop()` when it goes down: nothing is sent while the link is down,
and `NetConfig.ip` is 0 until the next lease ([below](#the-link-after-init)).

**IP receive filter**: When `dhcpActive`, `IP.receive()` accepts packets
to `dhcpOfferedIp` or any destination when `NetConfig.ip == 0`.

### DNS

DNS resolver (RFC 1035). Blocking A record lookup via UDP.

- `DNS.resolve(char[] hostname, int len)` → returns IPv4 address or 0
- Sends query to `NetConfig.dnsServer` (set by DHCP option 6 or manually)
- Polls `NetLoop.poll()` until response or 5-second timeout, up to 3 retries
- 4-entry cache with TTL from response (capped at 5 minutes)
- QNAME encoding: `"example.com"` → `\x07example\x03com\x00`
- Handles DNS name compression pointers in responses
- Port matching via `DNS.pendingPort` (ephemeral port per query)

### TCP

Ported from jtcpip (original JOP project) with bug fixes:

| Bug | Fix |
|-----|-----|
| `getChecksum()` returned length not checksum | Use `& 0xFFFF` on correct half-word |
| `newLocalPort()` recursive | Iterative loop (100 attempts) |
| Passive open dangling semicolon | Rewritten in ServerSocket |
| `wait()`/`notify()` usage | Replaced with polling |

**State machine**: All 11 RFC 793 states:
```
CLOSED → LISTEN → SYN_RCVD → ESTABLISHED → CLOSE_WAIT → LAST_ACK → CLOSED
CLOSED → SYN_SENT → ESTABLISHED → FIN_WAIT_1 → FIN_WAIT_2 → TIME_WAIT → CLOSED
                                  FIN_WAIT_1 → CLOSING → TIME_WAIT → CLOSED
```

**Receiving** (2026-11-10, `TcpHostTest`):
- Data is taken in order only. A segment past a missing one is dropped but
  answered at once with a duplicate ACK of what is expected (RFC 5681 4.2).
- A retransmission that starts before `rcvNext` gives up the part already
  taken and keeps the rest.
- Room the application makes is advertised with a bare ACK once the window's
  right edge can move a full segment or half the buffer (RFC 1122 4.2.3.3),
  unless a data segment would carry it anyway.

**Key parameters**:
- MSS: 1460 bytes (default), negotiated via SYN option
- Window: 4096 bytes (TCPConnection.RCV_BUF_SIZE)
- Retransmit timeout: 1000ms (×3 for SYN_SENT)
- Max retransmissions: 8 (or 60 seconds total)
- TIME_WAIT: 2 seconds
- ISS: incrementing counter for initial sequence number

**TCPOutputStream 3-pointer design**:
```
ackWaitPtr ──────── readPtr ──────── writePtr
  │                    │                  │
  │  Unacked data      │  Unsent data    │  Free space
  │  (retransmit)      │  (next segment) │  (user writes)
```
- `ackWaitPtr`: oldest unacknowledged byte
- `readPtr`: next byte to include in outgoing segment
- `writePtr`: next free position for user writes
- Retransmit: reset `readPtr = ackWaitPtr` to re-send unacknowledged data

### NetLoop

Single entry point for all network processing:

```java
NetLoop.poll()
  ├── Every 500 ms: watchLink() -- BMSR; a change is reported, and with
  │   useDhcp starts DHCP (link up) or stops it (link down)
  ├── Try receive frame from EthDriver
  │   ├── If ARP: Arp.process()
  │   └── If IP:  IP.receive()
  │               ├── ICMP: echo reply
  │               ├── UDP:  port 68 → DHCP.receive()
  │               │         DNS.pendingPort → DNS.receive()
  │               │         else → UDPConnection dispatch
  │               └── TCP:  state machine
  ├── Poll one TCP connection (round-robin)
  │   └── Check retransmit, send data, handle timeouts
  ├── DHCP.poll() (if useDhcp — retransmit, lease renewal)
  └── Arp.tick() (pending request timeout)
```

Called from the application main loop. **Must be called frequently** — TCP
retransmit timers and ARP timeouts depend on it.

### The link after init

Status item 217. `EthDriver.init` waits up to 10 s for a link, and until
2026-12-25 nothing looked again: NetLoop started DHCP only if `init()` had
found a link, and NetTest, DhcpTest and HttpServer stopped at `Link DOWN`.
A link that came up later went unused. On the Wukong that happened after
failed gigabit attempts, when the switch port stayed downshifted for a
minute or two ([item 214](../status/item-214.md)).

- **The watch.** `NetLoop.poll()` reads `IO_US_CNT`, and every 500 ms calls
  `watchLink()`, out of line, which reads BMSR (register 1) through
  `EthDriver.phyRead`. Its link bit latches low (IEEE 802.3 22.2.4.2.13):
  after the link has been down at any time since the last read, it reads 0
  once, even if the link is back. So BMSR is read once while the link is up,
  and a drop since the last look shows, even one the stack did not see
  happen because the application was busy elsewhere; twice while it is
  down, and the link that comes back is seen within one look. A read of -1
  (the controller's timeout) or 0xFFFF (no PHY answering) is no link.
- **What a change does.** The stack prints `Link UP 1000M` or `Link DOWN`.
  `NetLoop.init()` reports what `EthDriver.init` found the same way. With
  `NetConfig.useDhcp`, a link that goes down calls `DHCP.stop()`: nothing
  more is sent into it, and the address goes with it (`NetConfig.ip` is 0)
  until a new lease. One that comes up starts discovery at the next look, if
  it is still up: 0.5 to 1 s after the link came up (below). With DHCP and no
  link at init there is no address either, where the static default used to
  stand. A static address is left alone. TCP connections are left to their
  own timers.
- **A new link carries nothing at first.** Started at the look that saw the
  link, DHCP's first DISCOVER went unanswered whenever that look came soon
  after the PHY's own (real-time, not latched) link bit rose, and the lease
  waited out the 4 s retransmission. The MAC counted no receive error or
  drop. Measured 2026-12-25, eight link drops and returns on each board:

  | board | exchange begun after the PHY's link bit | answered |
  |---|---|---|
  | Wukong, RTL8211EG, 1000M | 88, 112, 162 ms | no: lease 4,015-4,024 ms after `Link UP` |
  | Wukong | 309-384 ms (5 cycles) | yes: 18-20 ms |
  | i9+, B50612D, 100M | 29 ms | no: 4,048 ms |
  | i9+ | 94-498 ms (7 cycles) | yes: 39-40 ms |

  `EthDriver.init` never met it: it waits 1.75 s after the link comes up.
- **On the boards** (2026-12-25; the Wukong, `wukongFull`, RTL8211EG at
  1000M; the Colorlight i9+, `colorlightDbI9PlusEth`, B50612D at 100M; both
  bitstreams built for the change, timing met). Nobody can replug a cable,
  so measurement builds hold the link down from software: they power the
  PHY down through MDIO (BMCR bit 11) and release it (BMCR 0x1200). Each
  lease is timed from the stack's `Link UP`.

  | case | the link held down by | Wukong, 1000M | i9+, 100M |
  |---|---|---|---|
  | normal: production NetTest | -- | 4 of 4: 11, 17, 18, 19 ms | 4 of 4: 29, 29, 31, 33 ms |
  | late: `init()` reports `Link DOWN`, NetTest waits | a stack copy whose `init()` powers the PHY down in place of its restart, and releases it as it returns | 3 of 3: 518-519 ms | 3 of 3: 538 ms |
  | drop and return | a NetTest copy, 10 s after `Ready`, for 15 s | 2 of 2: 514, 520 ms | 2 of 2: 534, 538 ms |
  | eight drops and returns in one boot | the same, 12 s each, with the PHY's own link bit read beside the watch | 8 of 8: 513-522 ms | 8 of 8: 532-539 ms |

  The late and returning leases include the one look DHCP waits: they came
  527-890 ms (Wukong) and 562-1,037 ms (i9+) after the PHY's own link bit
  rose. Without that wait, the same eight-cycle runs had 3 of 8 and 1 of 8
  leases at 4.0 s.
- **The field case, tried on the Wukong.** Item 214's state was reproduced
  with its measurement build, which restarts autonegotiation 2.6 s after
  the PHY reset: two such runs, then the production NetTest, each reported
  `Link DOWN` and saw no link in 120, 120 and 240 s. The link stayed down
  for at least 8.5 minutes while the PHY kept offering 1000BASE-T, with
  only the few seconds of each reprogramming between runs. Then the
  board was programmed with no application, which holds the PHY in reset,
  for 3.4 minutes; the next production run linked at 1000M at init, the
  lease 17 ms after `Link UP`. So the watch never had a late link to catch
  in this case: the link came back after a quiet wire, not while the stack
  watched. Item 214 had seen it come back within a minute or two, across
  reprogramming gaps. One trial; what clears the switch port's state is not
  established.
- **The applications.** NetTest, DhcpTest and HttpServer print `Waiting for
  the link` and wait for one, however long. NetTest's 30 s lease limit
  counts from the link, and it prints each lease with the time since the
  stack's `Link UP`: `IP=192.168.0.230 (23 ms after Link UP)`. `NetLoop.linkUp`
  says where the stack is.
- **The cost.** A clock read and a compare in each `poll()`; a BMSR read,
  50-100 us of MDIO, every 500 ms. `poll()` is 216 bytes, from 198; the
  170-byte watch stays out of line, beyond the general inliner's 48-byte
  limit, so it does not take room in the hot method.
- **The tests.** `LinkWatchTest` runs `NetLoop` and NetTest against
  `FakeEthernet`: a PHY whose link follows a cable schedule, with BMSR's
  link bit latching low, a link that carries nothing for its first 0.25 s,
  the MAC, a DHCP server behind the cable and a simulated microsecond clock.
  A link that comes up after init's 10 s, at five phases of the watch; one
  that drops and returns; one that drops while nothing polls; a PHY that
  stops answering; a static address; NetTest's wait. On the stack and
  NetTest before the change 12 of its 13 tests are red.

## Colorlight i9+ (RGMII at 100 Mb/s)

The module's B50612D U9 (MDIO address 1; RJ1 on the fpga-db-colorlight-i5 base
board), preset `colorlightDbI9PlusEth`, 50 MHz:

- **RGMII:** `jop.io.Rgmii100` in front of the MAC in its 4-bit (MII) mode. TX
  runs on the clock IP's third output at 50 MHz, enabled every other cycle.
  TXC comes from an ODDR with both edges 10 ns from any TXD/TX_CTL change,
  because RGMII samples TX_CTL on both edges. RX is sampled on RXC's falling
  edge. `Rgmii100Test` checks this at the pins, through the MAC's registers.
- **PHY reset:** H2 is shared and not driven.
- **PHY clock delays:** both B50612Ds (ID 0362:5E62, Broadcom's BCM54612E)
  come up in RGMII-ID mode: the PHY delays RXC and TXC itself. Read
  2026-11-10 with `java/apps/Small/src/test/PhyRegs.java`: misc control
  (0x18 shadow 7) 0x71E7, RX skew bit 8 on; clock alignment (0x1C shadow 3)
  0x0E00, GTXCLK delay bit 9 on. Gigabit RGMII therefore sends TXC aligned
  with its data, and RXC arrives centred in the receive data. U9's link
  partner, a gigabit switch, offers 1000BASE-T full duplex.
- **Driver:** `EthDriver` takes the PHY at `Const.ETH_PHY_ADDR` (1). A scan
  would find U5 first, the PHY with no jack. With `Const.ETH_GIGABIT` false it
  does not advertise 1000BASE-T. It reads the speed from the standard registers.
- **Clock IP:** the design's PLL makes the RGMII clock, 50 MHz, beside the
  system clock (`JopConfig.xilinxSdrPll`); the build creates the clk_wiz from
  that definition, which refuses an IP that makes anything else (status item
  173). The build summary says `Eth clock: 50 MHz`.

```bash
make -C fpga/colorlight-db-i9plus CFG=colorlightDbI9PlusEth build
make -C java/apps/Small JOP_PRESET=colorlightDbI9PlusEth APP_NAME=NetTest EXTRA_SRC=../../net/src
make -C fpga/colorlight-db-i9plus CFG=colorlightDbI9PlusEth program
python3 fpga/scripts/download.py -e build/colorlightDbI9PlusEth/java/apps/Small/NetTest.jop \
    "$(fpga/scripts/usb_serial_map --by-id colorlight-db-0)" 1000000
```

Hardware, 2026-10-11, timing met (WNS +0.767 ns), RJ1 to a gigabit switch,
tested from a VM on the same LAN:

| Test | Result |
|------|--------|
| Link | `Link UP 100M` |
| ping, 64 bytes | 50/50, about 8 ms |
| ping, 1400 bytes | 5/5, about 112 ms |
| UDP echo, port 7 | 22 and 1400 bytes back identical |
| TCP echo, port 7 | 10 KB and 50 KB of random data back identical |
| DHCP (`DhcpTest`) | OFFER and BOUND 192.168.0.215 from the router; the leased address answers ping |
| DNS (`DhcpTest`) | resolved through the leased DNS server |

Re-run 2026-10-12 with the memory controller fix and the MAC's read hold
removed (WNS +0.597 ns): ping 50/50 at 64 bytes and 5/5 at 1400, UDP and TCP
echo identical (22 and 1400 bytes; 10 KB and 50 KB), DHCP BOUND, DNS resolved,
DoAll 68/68.

Re-run 2026-11-10 on a **v6.0** module, built at the current head (WNS +0.370 ns).
The modules above are v6.1, and both versions carry the same factory bitstreams
(`fpga/bringup/colorlight-i9plus-idle/README.md`). Results: `Link UP 100M`, DHCP
BOUND, ping 50/50 at 64 bytes (8.1 ms) and 5/5 at 1400 (112.5 ms), UDP and TCP
echo identical (22 and 1400 bytes; 10 KB and 50 KB), `net_echo_check.py` echo,
reset and idle PASS, DoAll 68/68. DNS was not run.

## Colorlight i9+ (RGMII at 1000 Mb/s)

The same B50612D U9 (MDIO address 1, RJ1), preset `colorlightDbI9PlusEth1000`,
50 MHz, with the MAC in its 8-bit mode. It shows that the module and the base
board carry 1000 Mb/s. JOP itself stays on the 100 Mb/s preset above (decided
2026-11-10): at 50 MHz its TCP echo runs at 63 kB/s each way at either speed,
about 0.5 Mb/s, and only the [hardware UDP echo](#hardware-udp-echo), which
bypasses the CPU, uses the faster link. Using it from JOP would take hardware
of its own, a network processor or DMA to memory: a later step.

- **RGMII:** `jop.io.Rgmii1000`. A byte a clock on four wires: bits 3:0 on
  the rising edge, 7:4 on the falling one. CTL carries the enable on the
  rising edge, and the enable XOR the error on the falling one.
  `Rgmii1000Test` checks both directions at the pins.
- **PHY clock delays:** the PHYs run RGMII-ID (above), so the FPGA shifts
  neither clock.
- **TX:** every pin, TXC too, leaves an ODDR on the PLL's 125 MHz output.
  TXC's ODDR is (1, 0), so its edges come with the data's, and the PHY adds
  its own delay. Routed, the six pins leave within 12 ps of each other
  (`report_datasheet`).
- **RX:** RXC's pin, L3, is clock-capable. It drives a BUFR, which clocks the
  IDDRs and the receive logic; every RX pin is in its clock region. Each RX
  pin goes through an IDELAYE2 (9 taps) into an IDDR. The XDC times these
  pins against the PHY's window, data valid 1.2 ns either side of each RXC
  edge, rather than false-pathing them. A sweep of the routed design over the
  tap count met setup and hold from 4 to 14 taps, and 9 gives +0.438 ns setup
  and +0.400 ns hold. Through a BUFG instead, no tap count met both: RXC
  reached the IDDRs about 2 ns after the data, and the 28 taps that made that
  up brought 0.5 ns of uncertainty of their own. A BUFIO did worse than the
  BUFR: Vivado puts its own delay at 1.53 ns against the BUFR's 0.51, and
  only 9 to 16 taps passed, 0.56 ns of setup and hold at the best count
  against the BUFR's 0.84.
- **Correction, 2026-11-10:** this page first said the IDDRs ran on a BUFIO.
  The top made one, but JopTop dropped its clock domain when it merged the
  devices', so the BUFIO drove nothing and Vivado removed it. Every result
  here before the correction was the BUFR's. Rebuilt without the BUFIO the
  same day: DoAll 68/68, 200,000 of 200,000 datagrams back from the hardware
  echo at 900 and at 990 Mb/s, TCP echo 63 kB/s, `net_echo_check.py` echo,
  reset and idle PASS, `Er=0 Dr=0`.
- **Clocks:** the design's PLL makes the 50 MHz system clock, its SDRAM copy,
  125 MHz for TX and IDELAYCTRL's 200 MHz, all from one 1000 MHz VCO.
  IDELAYCTRL is reset for 32 reference cycles after the PLL locks.
- **Driver:** `Const.ETH_GIGABIT` is true, so EthDriver advertises
  1000BASE-T and, since status item 214, nothing else. A partner without
  gigabit gives no link, where it used to give a 100M link that this build
  cannot carry.

```bash
make -C fpga/colorlight-db-i9plus CFG=colorlightDbI9PlusEth1000 build
make -C java all JOP_PRESET=colorlightDbI9PlusEth1000 JOP_INSTANCE=jop-i9plus-1
make -C java/apps/Small JOP_PRESET=colorlightDbI9PlusEth1000 JOP_INSTANCE=jop-i9plus-1 \
    APP_NAME=NetTest EXTRA_SRC=../../net/src
python3 fpga/scripts/hw_verify.py colorlightDbI9PlusEth1000 --instance jop-i9plus-1 \
    --app Small/NetTest --expect-text IP= --timeout 60
```

Hardware, 2026-11-10, a v6.0 module, timing met (WNS +0.438 ns), RJ1 to a
gigabit switch, tested from a VM on the same LAN:

| Test | Result |
|------|--------|
| Link | `Link UP 1000M` |
| DHCP | OFFER and BOUND 192.168.0.227 |
| ping, 64 bytes | 50/50, 8.0 ms |
| ping, 1400 bytes | 5/5, 112.2 ms |
| UDP echo, port 7 | 22 and 1400 bytes back identical |
| TCP echo, port 7 | 10 KB and 50 KB back identical; `net_echo_check.py` echo, reset and idle PASS |
| Receive errors | none (NetTest's `Er=0`) |
| DoAll | 68/68 |

The round trips equal the 100 Mb/s build's: the 50 MHz CPU sets them, not the
wire. Those are the first results; the stack and the MAC have changed since.

### Throughput

TCP echo ran at about 7 kB/s each way at either speed: 200 KB took about 30 s.
It looked like a delayed ACK and was not one. The host's socket state
(`ss -tin` during a 30 KB echo) showed two causes:

- **CPU time.** A full segment took about 100 ms to be acknowledged. NetBench
  timed the stack's byte accessors at about 1000 cycles a byte. Each call
  invalidates JOP's object and array caches, so a small accessor pays a
  main-memory access for every field and element. A segment went through them
  about six times on its way in and out. Each pass is now one call with the
  accessors written inline. The checksum went from 983 to 18.5 cycles a byte;
  the receive, echo and send copies from 1331, 876 and 1402 to 223, 169
  and 128.
- **Lost frames.** A third of the bytes were retransmitted, each after a
  timeout of 200 ms or more. The MAC's 2 KB receive buffer held one full
  frame, so the second of two that arrived back to back was dropped, and the
  stack sent no duplicate ACK for the segment after the gap. The MAC now
  buffers 16 KB, this preset first and every preset since
  ([Receive buffer](#receive-buffer)). The stack now:
  - ACKs a segment past a gap at once;
  - keeps the new part of an overlapping retransmission;
  - advertises room the application makes ([TCP](#tcp)).

| | First results | 2026-11-10 |
|---|---|---|
| TCP echo, each way | 6.8 kB/s | 63 kB/s, 2 x 500 KB identical |
| Bytes retransmitted (100 KB echo) | 34 % | 0 |
| ping, 64 bytes | 8.0 ms | 2.5 ms |
| ping, 1400 bytes | 112.2 ms | 7.4 ms |
| UDP echo, 1472 bytes (port 7) | | 17 ms |
| NetTest's `Er` / `Dr` | 0 / 30 | 0 / 0 |

98 % of the time the host now waits on JOP's 4 KB receive window. Behind that
is the CPU: an echoed segment costs about 16 ms of it.

### Hardware UDP echo

JOP cannot drive the link at line rate, 81,274 full-size frames a second, but
`jop.io.UdpEcho` can. It sits between Rgmii1000 and MacEth. A UDP datagram to
the board's MAC address on port 7007 goes straight back out with the MAC
addresses, IP addresses and ports exchanged and a new FCS. The exchange
leaves the IP and UDP checksums valid: each is a sum, and the UDP
pseudo-header holds both addresses. Everything else, port 7 included, reaches
JOP as before.

- **RX:** every frame is delayed 64 clocks. A classifier reads the undelayed
  bytes and checks the destination MAC, IPv4 with a 20-byte header, no
  fragment, UDP, and the port. It decides before the frame's first byte
  leaves the delay, and the whole frame goes either to the echo or to MacEth.
  The echo checks the FCS and stores the frame in a 16 KB buffer that crosses
  to the TX clock and drops a bad or unfitting frame whole.
- **TX:** the first 40 bytes go out from registers with the fields exchanged,
  and the rest is streamed without the old FCS. MacTxCrc and MacTxHeader add
  the new FCS and the preamble. An arbiter takes whole frames from the echo
  and from MacEth in turn.
- **Software:** NetTest turns the echo on (`EthDriver.udpEcho`, with the
  board's MAC and the port) when `Const.ETH_UDP_ECHO` says the MAC has it. It
  prints the counts while they change: `HW r=` taken, `s=` sent, and `crc=`
  and `full=` lost.
- **Tests:** `UdpEchoTest` covers:
  - the swap and the new FCS;
  - everything else passing to JOP unchanged;
  - frames back to back at the minimum gap;
  - a bad FCS;
  - JOP's own frames going out between echoes;
  - a stalled line filling the buffer.

`fpga/scripts/udp_echo_flood.c` sends numbered, patterned datagrams and checks
every echo byte for byte:

```bash
cc -O2 -pthread -o udp_echo_flood fpga/scripts/udp_echo_flood.c
./udp_echo_flood 192.168.0.227 7007 1472 200000 990   # 200,000 at 990 Mb/s on the wire
```

Hardware, 2026-11-10, timing met (WNS +0.438 ns), 7795 LUTs and 19.5 block
RAM tiles. Sent from the VM as 1472-byte datagrams, 1538 bytes on the wire:

| Rate | Datagrams | Echoed, all identical | Echo rate on the wire |
|---|---|---|---|
| unpaced | 1,000 | 1,000 | 993.5 Mb/s |
| 990 Mb/s | 200,000, twice | 199,819 and 199,955 | 989.2 and 989.9 Mb/s |
| 950 Mb/s | 1,000,000 | 999,967 | 950.0 Mb/s |
| 900 Mb/s | 200,000 | 200,000 | 900.1 Mb/s |
| 500 Mb/s | 200,000 | 200,000 | 500.0 Mb/s |

The board's counts over all of it: 1,867,345 frames taken and 1,867,345 sent,
none lost to an FCS error and none for want of room, about 2.9 GB each way.
Every frame the host missed was lost outside the board:

- At 990 Mb/s, the board took and sent every frame, and those lost never
  reached the VM's NIC. That is congestion on the way back, and it is gone at
  900.
- At 950 Mb/s, the host's own socket buffer dropped the 33
  (`RcvbufErrors`).
- Unpaced, the VM queues 3 Gb/s, and two thirds are lost before the board.

With the echo in place: TCP echo 63 kB/s, `net_echo_check.py` PASS,
DoAll 68/68.

## Colorlight i5 (RGMII at 100 Mb/s)

The i5 module's B50612D U28 (MDIO address 1; RJ1 on the SECOND
fpga-db-colorlight-i5 base board), preset `colorlightDbI5Eth`, 40 MHz, ECP5
through yosys and nextpnr:

- **RGMII:** `jop.io.Rgmii100` with `vendor` Lattice. The ECP5 has no IOB
  flops, and its ODDRX1F's latency is not in anything we have, so every TX
  pin (TXC, TX_CTL, TXD[3:0]) leaves an ODDRX1F on the same 50 MHz clock and
  shares whatever that latency is. TXC's pattern is the Xilinx one inverted,
  because the data cells take the registers one raw cycle late. Rgmii100Test
  runs its TX check on both vendors' cells.
- **Clocks:** TX on the i5 PLL's third output, 50 MHz
  (`JopConfig.colorlightI5Pll`, built by the ECP5 family -- the board's
  `PllType.LatticeEcp5I5` until 2026-11-02; ecppll keeps the validated 40 MHz dividers and
  adds CLKOS2 = 600/12). RXC is constrained at 25 MHz, not 125: the PHY runs
  it at 125 MHz only while still at 1000BASE-T, before `EthDriver.init`
  drops it to 100 Mb/s, and all that time MacEth holds its receive domain in
  reset (`rx.flush`). The ECP5's MAC receive path reaches ~100 MHz.
- **Pins:** wuxx's README and LiteX's colorlight_i5.py agree ball for ball;
  RJ1 = U28 was measured by the bring-up (`fpga/bringup/colorlight-db-i5-eth`).
  P4, the PHYs' shared reset, is not driven (`noPhyReset`).
- **Constraints:** `LpfGenerator` places the device pins and applies
  `Board.portPulls` since 2026-10-27 (`e_mdio`, and the base board's reset
  `reset_n`); before that an ECP5 build had no `e_*` pins at all.

```bash
make -C fpga/colorlight-db-i5 CFG=colorlightDbI5Eth           # generate + yosys + nextpnr
make -C java/apps/Small JOP_PRESET=colorlightDbI5Eth APP_NAME=DhcpTest EXTRA_SRC=../../net/src
make -C fpga/colorlight-db-i5 CFG=colorlightDbI5Eth program   # --assert-device, then the stamp
python3 fpga/scripts/download.py -e build/colorlightDbI5Eth/java/apps/Small/DhcpTest.jop \
    "$(fpga/scripts/usb_serial_map --by-id colorlight-db-i5-0)" 1000000
```

Hardware, 2026-10-27, timing met post-route (system 46.99 MHz at 40, TX 81.57
at 50, RXC 100.15 at 25), RJ1 to a gigabit switch, tested from a VM on the LAN:

| Test | Result |
|------|--------|
| Link | `Link UP 100M` |
| DHCP (`DhcpTest`) | OFFER and BOUND 192.168.0.215, gateway and DNS from the router |
| ping, 64 bytes | 20/20, about 9.9 ms (the i9+'s 8 ms at 50 MHz, scaled by 50/40) |
| ping, 1400 bytes | 5/5, about 140 ms |
| UDP echo, port 7 | 22 and 1400 bytes back identical |
| TCP echo, port 7 | 10 KB and 50 KB back identical |
| `EthRxDiag` | 13 frames, 0 errors, 0 drops, byte-exact; its broadcasts reach the LAN |
| DoAll | 68/68 on the same bitstream |

`NetTest` crashed at start on the first try here and on `xc7a100tDbEth`; that
was status item 169, stray bytes in the serial-boot handshake corrupting the
microcode's constants, not the network or the board. Fixed 2026-10-28: a
bitstream built since then ignores them -- this one, rebuilt, passes the ping,
UDP and TCP checks above after 20 stray bytes -- while one built before needs a
clean download.

## QMTECH EP4CGX150 + DB_FPGA (MII at 100 Mb/s; GMII at 1 Gb/s loses frames)

`ep4cgx150DbFull` (SDR, console 2 Mbaud on the CP2102N), MII at 100 Mb/s to the
DB_FPGA V4's RTL8211EG since 2026-10-12, GMII at 1 Gb/s before that (below).
Program the `.sof` with `quartus_pgm` directly after building an app: building
one can leave the generate stamp stale, and `dbfpga-program` then rebuilds the
bitstream first.

```bash
make -C fpga/qmtech-ep4cgx150-sdram dbfpga
make -C java/apps/Small JOP_PRESET=ep4cgx150DbFull APP_NAME=NetTest EXTRA_SRC=../../net/src
make -C fpga/qmtech-ep4cgx150-sdram dbfpga-program
python3 fpga/scripts/download.py -e build/ep4cgx150DbFull/java/apps/Small/NetTest.jop \
    "$(fpga/scripts/usb_serial_map --by-id ep4cgx150)" 2000000
```

At 1 Gb/s, GMII, 2026-10-12. Removing the read re-latch was not enough here: the
generated SDC named the PHY's receive clock in a clock group without creating
it, so Quartus never timed the 125 MHz receive domain and the receive buffer's
placement failed hold by 1.763 ns (status item 68). Each row adds one change:

| Build | ping 64 B | TCP 50 KB | CRC errors, 98 / 1442 B frames |
|-------|-----------|-----------|--------------------------------|
| re-latch removed | 0/50 | nothing back | every frame scrambled |
| + `e_rxc` created at 8 ns | 47/50 | 44,976 B back | 4.6 % / 6.0 % |
| + receive capture in the I/O element | 48/50 | identical | 3.1-3.2 % / 2.8-5.8 % |
| + one register per receive pin (current) | 48/50 | identical | 3.8 % / 7.8 % |

The last GMII build also passed DHCP (BOUND, DNS, the lease answers 10/10) and
UDP echo, at setup +0.306 ns with no unconstrained clocks. The remaining loss
is older than any of this -- "~2.5 %" when GMII receive first worked here in
March -- and not on the wire: the PHY's error counters stay at zero through a
flood.

**Why, and the way round (status item 166).** At 1 Gb/s this module's RX_CLK
(ball B10, an ordinary pin surrounded by the RXD balls) gets an extra edge
whenever six or more RXD lines rise together, and that byte arrives twice. The
loss followed the module onto the DB_FPGA V5, where the XC7A100T looked clean under
ping floods -- with toggling data it fails at 1 Gb/s too, and runs MII as well
(`xc7a100tDbMii`, status item 170) -- and it
depends on content: the router's DHCP offer failed every time. No PLL can take
B10, so the FPGA cannot clean the clock. At 100 Mb/s MII never switches more
than four data lines, and both EP4CGX150 presets now use it: `ep4cgx150DbFull`
above, and `ep4cgx150DbV5Mii` (EP4CGX150 on the V5, console 2 Mbaud on the
RP2040):

```bash
make -C fpga/qmtech-ep4cgx150-sdram generate build CFG=ep4cgx150DbV5Mii REV=jop_dbv5mii
make -C java/apps/Small JOP_PRESET=ep4cgx150DbV5Mii APP_NAME=NetTest EXTRA_SRC=../../net/src
fpga/scripts/jtag_probe_map --assert-device ep4cgx150 &&   # quartus_pgm exits 0 on a broken chain
quartus_pgm -c "$(fpga/scripts/jtag_probe_map --cable ep4cgx150)" -m JTAG \
    -o "p;build/ep4cgx150DbV5Mii/quartus/output_files/jop_dbv5mii.sof"
python3 fpga/scripts/download.py -e build/ep4cgx150DbV5Mii/java/apps/Small/NetTest.jop \
    "$(fpga/scripts/usb_serial_map --by-id xc7a100t-pico-0)" 2000000
```

| Test, 2026-10-12, link 100M | V4, `ep4cgx150DbFull` | V5, `ep4cgx150DbV5Mii` |
|------|--------|--------|
| 400 raw frames each of nine payloads, incl. the offer, 00/ff and random | 0 errors, every frame received | the same (eight payloads) |
| ping flood, ~2,000 x 98 B + ~500 x 1442 B | 0 CRC errors | 0 CRC errors |
| NetTest | 50/50 + 5/5 pings, UDP and TCP 10/50 KB echo identical, `Er=0` | the same |
| DhcpTest | BOUND on the first offer, DNS, the lease answers 10/10 | the same |

On the V4 at 1 Gb/s the same payloads failed CRC at 2.5-72 %, and random and
alternating ones mostly vanished (status item 166). `ep4cgx150DbV5Mii` carries
the MAC's RX capture (`rxCapture`, read with `EthCapDiag`), the logic analyser
that found the extra edges; `ep4cgx150DbV5Eth` keeps GMII and the capture to
reproduce the fault.

## QMTECH Wukong V3 (GMII at 1 Gb/s)

`wukongFull` (DDR3, 100 MHz, console 1 Mbaud on the CH340). The same MAC as the
EP4CGX150, GMII to an on-board RTL8211EG.

```bash
make -C fpga/qmtech-xc7a100t-wukong ddr3-build DDR3_CFG=wukongFull
make -C java/apps/Small JOP_PRESET=wukongFull APP_NAME=NetTest EXTRA_SRC=../../net/src
make -C fpga/qmtech-xc7a100t-wukong ddr3-program DDR3_CFG=wukongFull
python3 fpga/scripts/download.py -e build/wukongFull/java/apps/Small/NetTest.jop \
    "$(fpga/scripts/usb_serial_map --by-id wukong)" 1000000
```

Hardware, 2026-10-12, timing met (WNS +0.093 ns), the first network test on
this board:

| Test | Fixed controller | Same tree, re-latch restored (WNS +0.208 ns) |
|------|------------------|----------------------------------------------|
| Link | `Link UP 1000M` | `Link UP 1000M` |
| ping, 64 bytes | 50/50, about 1.4 ms | 0/50 |
| ping, 1400 bytes | 5/5, about 15.8 ms | 0/5 |
| UDP echo | 22 and 1400 bytes identical | nothing back |
| TCP echo | 10 KB and 50 KB identical | nothing back |
| DHCP / DNS | BOUND 192.168.0.215, DNS resolved | -- |
| DoAll | 68/68 | -- |

With the re-latch the board's gratuitous ARPs reached the LAN and the host's
63 frames to it went unanswered: status item 68's symptom, on this board, with
nothing else different.

## A-E115FB (GMII at 1 Gb/s)

`ae115fbDdr2Eth` (DDR2, 75 MHz, console 2 Mbaud on the CH340). The bottom
board's Marvell 88E1111, GMII on the core board's JTAG-side connector, pins from
`docs/boards/ep4ce115-ddr2-board.md`. The connector carries no RX_ER or TX_ER,
so the preset sets `noErPins`; GTX_CLK comes from the design's `pll_125`
(`JopConfig.gmii125Pll`), 25 MHz to 125 MHz. Quartus 18.1, for the DDR2 PHY.

```bash
make -C fpga/a-e115fb-ddr2 eth
make -C java/apps/Small JOP_PRESET=ae115fbDdr2Eth APP_NAME=NetTest EXTRA_SRC=../../net/src
fpga/scripts/jtag_probe_map --assert-device ae115fb &&   # quartus_pgm exits 0 on a broken chain
quartus_pgm -c "$(fpga/scripts/jtag_probe_map --cable ae115fb)" -m JTAG \
    -o "p;build/ae115fbDdr2Eth/quartus/output_files/jop_ddr2_eth.sof"
python3 fpga/scripts/download.py -e build/ae115fbDdr2Eth/java/apps/Small/NetTest.jop \
    "$(fpga/scripts/usb_serial_map --by-id ae115fb)" 2000000
```

Hardware, 2026-10-12, link UP 1000M, timing met (setup +0.742 ns, hold
+0.082 ns, no unconstrained clocks):

| Test | Result |
|------|--------|
| 400 raw frames each of nine payloads, incl. the DHCP offer, 00/ff and random | 0 errors, every frame received |
| 4,000 each of random, the offer and 00/ff | 0 errors, every frame received |
| ping flood, 2,010 x 98 B + 505 x 1442 B | 0 CRC errors |
| NetTest | 50/50 + 5/5 pings, UDP 22/1400 B and TCP 10/50 KB identical, `Er=0 Dr=0` |
| DhcpTest | BOUND on the first offer, DNS resolved, the lease answers 10/10 |
| DoAll | 68/68 |

RX_CLK is on an ordinary pin here too (P5, which no PLL can take), like the
EP4CGX150's B10 (status item 166), and this board receives cleanly. One known
difference: every connector signal here passes a 22 ohm series pack on the core
board, where the DB_FPGA's RXD lines have none; whether that is what matters is
not established. Round trips are about 5.5 ms for 64 bytes and 76 ms for 1400:
between the Wukong's 1.4 and 15.8 (`wukongFull`: 100 MHz, DDR3, every compute
unit in hardware) and the i9+'s 8 and 112 (50 MHz, SDRAM, 100 Mb/s). The presets
differ in clock, memory and compute units at once, so this compares
configurations, not links, and where the time goes has not been measured. The
preset carries the MAC's RX capture (`EthCapDiag`) from the bring-up.

## Build and Test

### Build

The per-board sections above carry the exact commands for each preset. On the
EP4CGX150 + DB_FPGA V4:

```bash
# Build the networking test app for the preset the bitstream is built from;
# Const.java, and with it the Ethernet I/O address, is generated per preset
cd java/apps/Small
make clean all JOP_PRESET=ep4cgx150DbFull APP_NAME=NetTest EXTRA_SRC=../../net/src

# Build and program the FPGA (generates the Verilog and constraints first)
cd ../../fpga/qmtech-ep4cgx150-sdram
make dbfpga dbfpga-program

# Download (the console port and baud come from the build)
make download CFG=ep4cgx150DbFull JOP_FILE=../../build/ep4cgx150DbFull/java/apps/Small/NetTest.jop
```

### Build DHCP Test App

```bash
cd java/apps/Small
make clean all JOP_PRESET=ep4cgx150DbFull APP_NAME=DhcpTest EXTRA_SRC=../../net/src
cd ../../fpga/qmtech-ep4cgx150-sdram
make download CFG=ep4cgx150DbFull JOP_FILE=../../build/ep4cgx150DbFull/java/apps/Small/DhcpTest.jop
```

### Build HTTP Server

```bash
cd java/apps/Small
make clean all JOP_PRESET=ep4cgx150DbFull APP_NAME=HttpServer "EXTRA_SRC=../../net/src ../../fat32/src"
cd ../../fpga/qmtech-ep4cgx150-sdram
make download CFG=ep4cgx150DbFull JOP_FILE=../../build/ep4cgx150DbFull/java/apps/Small/HttpServer.jop
```

### DHCP Server Setup (on test host)

```bash
sudo dnsmasq --no-daemon --no-resolv \
  --dhcp-range=192.168.0.200,192.168.0.210,60s \
  --interface=enp2s0 --bind-interfaces \
  --server=8.8.8.8
```

### Test from Host

```bash
# By the unit's name where the DHCP server registers it (Pi-hole here), else
# by the IP= the console printed
ping jop-ep4cgx150-1.lan

# UDP echo (port 7)
echo "hello" | nc -u -w1 jop-ep4cgx150-1.lan 7

# TCP echo (port 7)
echo "hello" | nc -w1 jop-ep4cgx150-1.lan 7

# HTTP server (serves files from SD card)
curl http://jop-ep4cgx150-1.lan/
curl http://jop-ep4cgx150-1.lan/index.htm

# The servers keep serving after RSTs, silent and dead clients (item 171)
fpga/scripts/net_echo_check.py jop-ep4cgx150-1.lan                 # echo
fpga/scripts/net_echo_check.py jop-ep4cgx150-1.lan --checks http,http-reset,http-idle

# Monitor DHCP traffic
tcpdump -i enp2s0 -n port 67 or port 68
```

### UART Diagnostics

NetTest prints periodic status lines:
```
Rx=195 Tx=195 Fl=0 Er=12 Dr=7
```

| Field | Meaning |
|-------|---------|
| Rx | ICMP echo requests received (passed CRC + IP + ICMP checksum) |
| Tx | ICMP echo replies sent |
| Fl | ICMP send failures (packet alloc fail) |
| Er | MAC RX CRC errors (accumulated, 8-bit counter wraps) |
| Dr | MAC RX drops (buffer overflow, 8-bit counter wraps) |

## JOP-Specific Workarounds

These apply to all Java code in the networking module:

1. **No StringBuilder** — `System.arraycopy` is broken on JOP, crashes
   StringBuilder resize. Use `char[]` with two-pass construction or
   manual character output.

2. **No string + int** — `"text" + n` compiles to `StringBuilder.append(int)`
   which calls `Integer.toString()` and crashes. Use `wrInt()` helper.

3. **Poll-based only** — JOP has no `wait()`/`notify()`. All socket operations
   return immediately (-1 if no data). Application must call `NetLoop.poll()`
   in its main loop.

4. **Static allocation** — All pools (Packet, UDPConnection, TCPConnection)
   pre-allocated at init. No GC pressure during operation.

5. **int[] for packet buffers** — JOP byte arrays use 1 word per byte.
   `int[]` with manual packing is 4× more memory-efficient.

6. **Heap size** — `Startup.java` heap fallback increased to 1 MB (262144
   words) to accommodate the networking stack's buffers.

## Provenance

The TCP/IP stack was ported from **jtcpip**, the TCP/IP implementation from
the original JOP project (`/srv/git/jop.original/java/target/src/common/ejip/jtcpip/`).
jtcpip was a ~31-file stack using the J2ME `javax.microedition.io` API,
tightly coupled to the CS8900 ISA bus NIC via the **ejip** embedded IP library.

The port:
- Replaced ejip/CS8900 link layer with our Eth MAC driver
- Replaced J2ME API with standard `java.net` wrappers
- Fixed bugs (UDP checksum, recursive port allocation, dangling semicolons)
- Removed `wait()`/`notify()` (unsupported on JOP)
- Adapted to JOP workarounds (no StringBuilder, static allocation)
- Reduced from ~31 files to 20 files (merged some, removed unused)

## HTTP Server

`HttpServer.java` is a single-connection HTTP/1.0 file server that serves static
files from the FAT32 SD card over TCP port 80. It combines the networking stack
with the FAT32 filesystem module.

### Features

- **GET** requests only (returns 400 for other methods)
- Path-based file lookup with subdirectory traversal
- Content-Type detection by file extension (`.htm`, `.css`, `.js`, `.png`, `.jpg`, `.gif`, `.ico`)
- Default document: `GET /` serves `index.htm`
- **Auto-creates `index.htm`** on SD card if missing (default "Hello from JOP!" page)
- Pre-built error responses (400, 404, 500)
- State machine: IDLE → READING_REQUEST → SENDING_HEADER → SENDING_BODY → CLOSING
- Backpressure-aware: pending byte retry on TCP window full

### Architecture

```
curl GET /index.htm
    → TCP accept (port 80)
    → Read HTTP headers (detect \r\n\r\n)
    → Parse "GET /path HTTP/1.x"
    → fs.findFile() on FAT32
    → Build "HTTP/1.0 200 OK" header
    → Stream file bytes to TCP
    → Close connection
    → Re-listen on port 80
```

### Auto-created Default Page

On startup, `ensureIndexFile()` checks for `INDEX.HTM` in the SD card root
directory. If missing, it creates the file with a default HTML page. This makes
the server self-contained for testing without needing to pre-populate the SD card.

UART output shows either "index.htm exists" (file found) or "Creating index.htm..."
followed by "index.htm created" (file created).

## Progress Log

### 2026-03-01: HTTP server — auto-create index.htm

Added `ensureIndexFile()` to HttpServer.java. On startup after FAT32 mount,
checks if `INDEX.HTM` exists on the SD card root. If missing, creates it with
a default HTML page using `Fat32OutputStream.write()`. Uses string literal
(no StringBuilder) and char-by-char write pattern matching Fat32Test.java.

Verified on hardware: first boot creates the file, second boot detects it exists.
`curl http://192.168.0.123/` returns the default page.

### 2026-03-01: DHCP client + DNS resolver

Added DHCP and DNS to complete the networking stack. Both protocols are UDP-based,
intercept packets by port number in `UDP.receive()`, and use zero UDP connection
slots.

**DHCP** (`DHCP.java`, ~495 lines): Full RFC 2131 client state machine
(INIT → SELECTING → REQUESTING → BOUND → RENEWING → REBINDING). Parses options:
subnet mask, router, DNS, lease time, T1, T2, server ID. Lease renewal at T1
(unicast) → T2 (broadcast) → expiry (restart). Optional — `NetConfig.useDhcp = false`
by default.

**DNS** (`DNS.java`, ~320 lines): Blocking A record resolver via
`DNS.resolve(char[] hostname, int len)`. QNAME encoding, name compression pointer
handling, 4-entry cache with TTL (capped at 5 minutes). 5-second timeout, 3 retries.

**Infrastructure changes**:
- `NetConfig.java` — 4 new fields: `useDhcp`, `dhcpActive`, `dnsServer`, `dhcpOfferedIp`
- `IP.java` — `sendBroadcast()` for DHCP (src IP 0.0.0.0, broadcast MAC);
  `receive()` filter accepts packets during DHCP discovery
- `UDP.java` — `sendBroadcast()`, `sendDirect()` for pre-loaded packets;
  port 68/DNS intercepts before UDPConnection lookup; `checksum()` package-private
- `NetLoop.java` — `DHCP.start()` in init, `DHCP.poll()` in poll loop

**Hardware verified**: DHCP obtained IP 192.168.0.215 from router (DISCOVER → OFFER
→ REQUEST → ACK). DNS resolved `example.com` → `104.18.26.120`. ICMP ping, UDP
echo, TCP echo all working with DHCP-assigned IP.

**Files changed**: `NetConfig.java`, `IP.java`, `UDP.java`, `NetLoop.java`
**Files created**: `DHCP.java`, `DNS.java`, `DhcpTest.java`

### 2026-02-28: Ethernet RX clocking fix

**Problem**: GMII RX at 1Gbps had 14-34% packet loss depending on PLL phase.

**Root cause**: The initial implementation used mesochronous clocking — an FPGA
PLL generated a 125 MHz clock (same frequency as the PHY's `e_rxc`) to capture
RX data. But `e_rxc` is a CDR-recovered clock with no phase relationship to
the FPGA oscillator. The random phase offset caused intermittent setup/hold
violations, corrupting data and failing CRC-32 checks.

**Investigation steps**:
1. Verified pin assignments match reference design (identical)
2. Verified I/O standard (3.3V LVCMOS, same as reference)
3. Studied SpinalHDL MacEth RX pipeline (preamble → CRC → aligner → buffer)
4. Checked Quartus fitter report: `e_rxc` (PIN_B10) is Column I/O, NOT a
   dedicated clock input — cannot reach global clock network
5. Tested PLL phase shifts: 0° (24% loss), 90° (14%), 180° (34%)
6. Created MacEthNoCrc (disabled CRC checking): 30% loss — proved data was
   genuinely corrupted, not a CRC checker bug
7. Switched to source-synchronous `e_rxc` with `FAST_INPUT_REGISTER ON`
   constraints for I/O block register placement

**Result**: 2.5% ICMP loss (down from 14-34%). Rising edge best; falling edge
gave 16% loss. The residual 2.5% is from Column I/O clock routing limitations —
acceptable for TCP retransmission.

**Files changed**:
- `JopSdramTop.scala` — EthPll simplified (removed unused c1), RX clock uses
  source-synchronous `e_rxc`
- `pll_125.v` — Simplified to single c0 output
- `jop_sdram.sdc` — Updated comments and clock groups
- `jop_dbfpga.qsf` — Added FAST_INPUT_REGISTER for all 10 Ethernet RX pins
- `MacEthNoCrc.scala` — Created for debugging (not used in production)

### 2026-03-01: TCP hardening — Phase 2

Four reliability fixes to prevent failures under stress (rapid connection cycling,
lost FIN packets, zero-window stalls):

**Fix 1 — FIN re-send guard** (critical): Same class of bug as the SYN re-send fix.
`sendSegment()` set `FLAG_FIN` unconditionally when `flushAndClose` is true, and
advanced `sndNext` on every `poll()` call. Added guard in `poll()`: in FIN_WAIT_1,
CLOSING, or LAST_ACK, return early if `sndNext != sndUnack` (FIN already sent,
waiting for ACK). Only re-send when retransmission resets `sndNext`.

**Fix 2 — LAST_ACK retransmission**: `poll()` returned early for LAST_ACK before
reaching the retransmission check. If the final FIN was lost, it was never
retransmitted — the connection just waited 60s then deleted. Moved LAST_ACK
timeout to after `checkAndPrepareRetransmission()` so FIN can be retransmitted.

**Fix 3 — TIME_WAIT recycling**: With 4 TCP connection slots and 2-second TIME_WAIT,
rapid connection cycling (>4 connections in 2s) exhausted the pool. Added recycling
of oldest TIME_WAIT connection in `newConnection()` when no free slots. Also added
listener recovery in `NetTest.java` — if `TCP.listen()` fails, retry on next loop.

**Fix 4 — Zero-window probe**: When remote advertises window=0, `sendSegment()`
set `maxData=0`, stalling forever. Now sends a 1-byte probe when window is 0 and
there's data to send, allowing the remote to respond with an updated window.

**Files changed**:
- `TCPConnection.java` — FIN guard, LAST_ACK restructure, TIME_WAIT recycling
- `TCP.java` — Zero-window probe
- `NetTest.java` — Listener recovery

### 2026-03-01: TCP multi-window data loss fix — Phase 3

**Problem**: 10000-byte TCP echo returned only ~9700 bytes. 4000-byte payloads
(within a single window) worked perfectly.

**Root cause**: The echo app wrote bytes to `oStream` without checking the return
value. When `oStream` was full (`bufferFull` or `bufferBlocked`), `write()`
returned -1 and the byte was silently lost. Contributing factors: stale receive
window slowed the remote sender, and strict stop-and-wait window reopening
(entire 4KB buffer must drain) prevented pipelining.

**Fix 1 — Echo app backpressure** (critical): Track a `pendingByte`. If
`oStream.write()` fails, save the byte and retry on next loop iteration before
reading more from `iStream`. Defer `close()` until all data is echoed.

**Fix 2 — Continuous rcvWindow update**: Update `rcvWindow` from
`iStream.getFreeBufferSpace()` at start of every `poll()` cycle. Previously only
updated on data receive or zero-window check — ACKs carried stale window values.

**Fix 3 — Lower window reopening threshold**: Changed from `TCP_WINDOW` (4096)
to `TCP_MSS` (1460). Standard SWS avoidance per RFC 813: reopen when free space
>= min(MSS, buffer/2). Allows pipelining instead of stop-and-wait.

**Fix 4 — FIN guard against partial data**: Only process FIN when all data in the
segment was consumed (`rcvNext == seqNr + dataLength`). Prevents premature
CLOSE_WAIT transition when iStream is nearly full. Applied in handleEstablished,
handleFinWait1, and handleFinWait2.

**Files changed**:
- `NetTest.java` — pendingByte backpressure
- `TCPConnection.java` — rcvWindow update, window threshold
- `TCP.java` — FIN guard in three state handlers

### 2026-03-01: TCP echo verified — two bugs fixed

**Problem**: TCP connections established (3-way handshake OK) but data was never
echoed back. ICMP ping and UDP echo both worked fine.

**Bug 1 — Duplicate SYN-ACK with wrong sequence number**: `TCPConnection.poll()`
called `TCP.sendSegment()` on every round-robin poll while in SYN_RCVD state
with `synToSend=true`. Each call re-sent a SYN-ACK and **advanced `sndNext`**,
corrupting all subsequent sequence numbers. The remote host received the echo
data at an unexpected sequence number and refused to ACK it.

*Diagnosis*: tcpdump showed two SYN-ACKs — the second with seq=ISN+1 instead of
ISN. Then the data packet had seq=ISN+1 but the client ACKed with `ack 0`
(relative), indicating it didn't accept the data.

*Fix*: Added guard in `poll()`: in SYN_RCVD/SYN_SENT states, return early if
`sndNext != sndUnack` (SYN already sent, waiting for ACK). Only proceed to
`sendSegment()` when retransmission resets `sndNext` to `sndUnack`.

**Bug 2 — No data sent in CLOSE_WAIT**: `TCP.sendSegment()` only attached data
when `state == STATE_ESTABLISHED`. After receiving the remote's FIN (transition
to CLOSE_WAIT), echo data written to `oStream` was never read into outgoing
segments. The condition now includes `STATE_CLOSE_WAIT` (RFC 793 permits
sending in CLOSE_WAIT).

**Verification**: 5/5 sequential TCP echo connections succeeded. 1001-byte
payload echoed correctly. tcpdump confirms clean sequence numbers — no duplicate
SYN-ACKs, proper ACKs, correct data+FIN teardown.

**Files changed**:
- `TCP.java` — Line 577: data attachment includes CLOSE_WAIT
- `TCPConnection.java` — `poll()`: guard against re-sending in SYN_RCVD/SYN_SENT

### 2026-02-27: Networking module written

Wrote 20 Java source files implementing the full TCP/IP stack:
- Link layer: EthDriver with PHY init, MDIO, frame send/receive
- Network layer: ARP with snooping, IP with checksum
- Transport layer: ICMP echo, UDP with connections, TCP state machine
- API layer: java.net Socket, ServerSocket, DatagramSocket
- Test app: NetTest with UDP+TCP echo on port 7

Ported from jtcpip with bug fixes (UDP checksum, recursive newLocalPort,
wait/notify removal).
