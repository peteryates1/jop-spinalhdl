// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package com.jopdesign.net;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.Native;
/**
 * Ethernet link layer driver for BmbEth MAC hardware.
 *
 * Handles PHY initialization via MDIO, and provides send/receive of raw
 * Ethernet frames using the EthMac I/O registers.
 */
public class EthDriver {

	/** Ethernet header length in bytes. */
	public static final int ETH_HEADER = 14;

	/** EtherType: IPv4 */
	public static final int ETHERTYPE_IP = 0x0800;

	/** EtherType: ARP */
	public static final int ETHERTYPE_ARP = 0x0806;

	/** Broadcast MAC high 16 bits. */
	public static final int BCAST_MAC_HI = 0xFFFF;

	/** Broadcast MAC low 32 bits. */
	public static final int BCAST_MAC_LO = 0xFFFFFFFF;

	/** PHY address discovered by MDIO scan. */
	private static int phyAddr = -1;

	/** Watchdog toggle state. */
	private static int wd = 0;

	private static void toggleWd() {
		wd = ~wd;
		Native.wr(wd, Const.IO_WD);
	}

	// The PHY bring-up's waits, in microseconds of TIME (status item 214).
	// They were loop passes, so their length moved with the clock (40 to
	// 100 MHz across the boards) and with the code the linker emits. On the
	// Wukong a post-reset wait a fifth longer -- item 179's general inliner
	// -- left the link at 100M in most runs.

	/** The PHY reset, held: 20 ms brought up the RTL8211EG, 88E1111 and B50612D. */
	private static final int RESET_HOLD_US = 20000;
	/**
	 * From the reset's release to the PHY scan and the autonegotiation
	 * restart. Long enough for the PHY to answer MDIO, and early in the PHY's
	 * own first negotiation, begun at the release. Measured on the Wukong
	 * (RTL8211EG and its switch): a restart 2.6 s after the release left the
	 * link at 100M in 3 runs of 3; 0.15 to 2.5 s, and 2.7 s or later, gave
	 * 1000M.
	 */
	private static final int PHY_SETTLE_US = 200000;
	/** How long to wait for the link after the restart. */
	private static final int LINK_TIMEOUT_US = 10000000;
	/** After the link is up, before the MAC is flushed and released. */
	private static final int LINK_SETTLE_US = 700000;
	/** The MAC's flush, held, and the wait after its release. */
	private static final int FLUSH_US = 350000;
	private static final int RELEASE_US = 700000;

	/**
	 * Wait `us` microseconds by the microsecond counter, toggling the
	 * watchdog (the heartbeat LED) every 50 ms -- at the end too, so a
	 * loop of 50 ms waits keeps it going.
	 */
	private static void waitUs(int us) {
		int t0 = Native.rd(Const.IO_US_CNT);
		int wdAt = t0;
		for (;;) {
			int now = Native.rd(Const.IO_US_CNT);
			if (now - wdAt >= 50000) {
				toggleWd();
				wdAt = now;
			}
			if (now - t0 >= us) return;
		}
	}

	// --- MDIO ---

	private static int mdioRead(int phy, int reg) {
		Native.wr(((reg & Const.MDIO_ADDR_REG_MASK) << Const.MDIO_ADDR_REG_SHIFT) | ((phy & Const.MDIO_ADDR_PHY_MASK) << Const.MDIO_ADDR_PHY_SHIFT), Const.IO_MDIO + Const.MDIO_REG_ADDRESS);
		Native.wr(Const.MDIO_CMD_GO, Const.IO_MDIO + Const.MDIO_REG_COMMAND);
		for (int i = 0; i < 100000; i++) {
			if ((Native.rd(Const.IO_MDIO + Const.MDIO_REG_COMMAND) & Const.MDIO_STATUS_BUSY) == 0) {
				return (Native.rd(Const.IO_MDIO + Const.MDIO_REG_DATA) >>> Const.MDIO_DATA_SHIFT) & Const.MDIO_DATA_MASK;
			}
		}
		return -1;
	}

	private static boolean mdioWrite(int phy, int reg, int data) {
		Native.wr(((reg & Const.MDIO_ADDR_REG_MASK) << Const.MDIO_ADDR_REG_SHIFT) | ((phy & Const.MDIO_ADDR_PHY_MASK) << Const.MDIO_ADDR_PHY_SHIFT), Const.IO_MDIO + Const.MDIO_REG_ADDRESS);
		Native.wr((data & Const.MDIO_DATA_MASK) << Const.MDIO_DATA_SHIFT, Const.IO_MDIO + Const.MDIO_REG_DATA);
		Native.wr(Const.MDIO_CMD_GO | Const.MDIO_CMD_WRITE, Const.IO_MDIO + Const.MDIO_REG_COMMAND);
		for (int i = 0; i < 100000; i++) {
			if ((Native.rd(Const.IO_MDIO + Const.MDIO_REG_COMMAND) & Const.MDIO_STATUS_BUSY) == 0) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Initialize the Ethernet hardware: PHY reset, MDIO scan, autonegotiate,
	 * flush MAC buffers. Returns true if link is up.
	 */
	public static boolean init() {
		// No Ethernet in this build: IO_ETH is IO_ABSENT, which nothing
		// answers, so there is nothing to drive (status item 121).
		if (!Const.HAS_ETHERNET) return false;
		// PHY hardware reset via MDIO reset pin
		Native.wr(Const.MDIO_PHY_RESET_ASSERT, Const.IO_MDIO + Const.MDIO_REG_PHY_RESET);
		waitUs(RESET_HOLD_US);
		Native.wr(0, Const.IO_MDIO + Const.MDIO_REG_PHY_RESET);
		waitUs(PHY_SETTLE_US);

		// Find the PHY. A board that names its PHY's address
		// (Const.ETH_PHY_ADDR) gets that one: the Colorlight i9+ has two,
		// and the first to answer, at address 0, is the one with no jack.
		// Otherwise the first PHY on the bus.
		phyAddr = -1;
		for (int a = 0; a < 32; a++) {
			if (Const.ETH_PHY_ADDR >= 0 && a != Const.ETH_PHY_ADDR) continue;
			toggleWd();
			int id1 = mdioRead(a, 2);
			int id2 = mdioRead(a, 3);
			if (id1 == -1 || id2 == -1) continue;
			if (id1 == 0xFFFF || id1 == 0x0000) continue;
			phyAddr = a;
			break;
		}
		if (phyAddr == -1) {
			return false;
		}

		// Autonegotiate, offering only what the MAC carries: its data path is
		// fixed when the bitstream is built, so a link at any other speed is
		// up and moves nothing. A gigabit-only MAC (GMII, RGMII-1000;
		// Const.ETH_GIGABIT) gets 1000BASE-T FD and no 10/100 (status item
		// 214); a 10/100 MAC (MII, RGMII-100) gets 10/100 and no 1000BASE-T.
		mdioWrite(phyAddr, 9, Const.ETH_GIGABIT ? 0x0200 : 0x0000);  // 1000BASE-T FD, or none
		mdioWrite(phyAddr, 4, Const.ETH_GIGABIT ? 0x0001 : 0x01E1);  // 802.3, and 10/100 all modes or none
		mdioWrite(phyAddr, 0, 0x1200);    // Auto-negotiate restart

		// Wait for link up + autoneg complete
		int t0 = Native.rd(Const.IO_US_CNT);
		int status = -1;
		for (;;) {
			status = mdioRead(phyAddr, 1);
			if (status != -1 && (status & (1 << 2)) != 0 && (status & (1 << 5)) != 0) break;
			if (Native.rd(Const.IO_US_CNT) - t0 >= LINK_TIMEOUT_US) break;
			waitUs(50000);
		}
		// A failed read (-1) has every bit set: it is not a link.
		boolean linkUp = status != -1 && (status & (1 << 2)) != 0;

		// Post-link stabilization delay
		waitUs(LINK_SETTLE_US);

		// Flush and release MAC
		Native.wr(Const.ETH_CTRL_TX_FLUSH | Const.ETH_CTRL_RX_FLUSH, Const.IO_ETH + Const.ETH_REG_STATUS);
		waitUs(FLUSH_US);
		Native.wr(0, Const.IO_ETH + Const.ETH_REG_STATUS);
		waitUs(RELEASE_US);

		// Drain any stale RX data
		for (int i = 0; i < 2048; i++) {
			if ((Native.rd(Const.IO_ETH + Const.ETH_REG_STATUS) & Const.ETH_STATUS_RX_VALID) == 0) break;
			Native.rd(Const.IO_ETH + Const.ETH_REG_RX_DATA);
		}
		// Clear stats
		Native.rd(Const.IO_ETH + Const.ETH_REG_RX_STATS);

		return linkUp;
	}

	/**
	 * The negotiated speed: 1000, 100 or 10; -1 on error. Taken from the
	 * standard registers -- what both ends advertised (IEEE 802.3 clause 22,
	 * registers 4/5 and 9/10) -- so it holds for any PHY. Register 17, read
	 * here before, is the RTL8211EG's own; the Colorlight i9+'s B50612D keeps
	 * its speed in AUX status (0x19).
	 */
	public static int getLinkSpeed() {
		if (phyAddr == -1) return -1;
		int ctl1000 = mdioRead(phyAddr, 9);
		int stat1000 = mdioRead(phyAddr, 10);
		int anar = mdioRead(phyAddr, 4);
		int anlpar = mdioRead(phyAddr, 5);
		if (ctl1000 == -1 || stat1000 == -1 || anar == -1 || anlpar == -1) return -1;
		// 1000BASE-T FD/HD: ours in register 9 bits 9:8, the partner's in 10 bits 11:10
		if ((ctl1000 & (stat1000 >>> 2) & 0x0300) != 0) return 1000;
		// 100BASE-TX FD/HD, register 4 and 5 bits 8:7
		if ((anar & anlpar & 0x0180) != 0) return 100;
		return 10;
	}

	/**
	 * Send an Ethernet frame. The packet must have the full Ethernet header
	 * (dst MAC, src MAC, EtherType) already set at bytes 0-13.
	 *
	 * @param pkt the packet with frame data
	 */
	public static void send(Packet pkt) {
		if (!Const.HAS_ETHERNET) return;
		int byteLen = pkt.len;
		// Minimum Ethernet frame = 60 bytes (excl. FCS)
		if (byteLen < 60) byteLen = 60;
		int bitLen = byteLen * 8;
		int wordCount = (byteLen + 3) / 4;

		// Write bit length, then data words
		// Wait for TX ready (bit 1 of status) before each write -- polled
		// inline: a call per word cost more than the write (see Packet's
		// bulk paths)
		waitTxReady();
		Native.wr(bitLen, Const.IO_ETH + Const.ETH_REG_TX_DATA);
		int[] b = pkt.buf;
		for (int i = 0; i < wordCount; i++) {
			while ((Native.rd(Const.IO_ETH + Const.ETH_REG_STATUS) & Const.ETH_STATUS_TX_READY) == 0) {
				// busy wait
			}
			Native.wr(b[i], Const.IO_ETH + Const.ETH_REG_TX_DATA);
		}
	}

	/** Wait for TX holding register to be free before writing. */
	private static void waitTxReady() {
		while ((Native.rd(Const.IO_ETH + Const.ETH_REG_STATUS) & Const.ETH_STATUS_TX_READY) == 0) {
			// busy wait
		}
	}

	/**
	 * Try to receive an Ethernet frame. Returns true if a frame was received,
	 * false if no frame is available.
	 *
	 * @param pkt the packet to receive into (buf and len will be set)
	 * @return true if a frame was received
	 */
	public static boolean receive(Packet pkt) {
		if (!Const.HAS_ETHERNET) return false;
		// Check RX valid
		if ((Native.rd(Const.IO_ETH + Const.ETH_REG_STATUS) & Const.ETH_STATUS_RX_VALID) == 0) {
			return false;
		}
		// First read = bit length
		int bitLen = Native.rd(Const.IO_ETH + Const.ETH_REG_RX_DATA);
		int byteLen = (bitLen + 7) / 8;
		int origWordCount = (byteLen + 3) / 4;
		if (byteLen > Packet.MAX_BYTES) byteLen = Packet.MAX_BYTES;
		int wordCount = (byteLen + 3) / 4;

		pkt.len = byteLen;
		int[] b = pkt.buf;
		for (int i = 0; i < wordCount; i++) {
			b[i] = Native.rd(Const.IO_ETH + Const.ETH_REG_RX_DATA);
		}

		// Drain remaining words if frame was truncated
		for (int i = wordCount; i < origWordCount; i++) {
			Native.rd(Const.IO_ETH + Const.ETH_REG_RX_DATA);
		}

		return true;
	}

	/**
	 * Set the Ethernet source MAC in a packet's header from our config.
	 * Bytes 6-11 = our MAC.
	 */
	public static void setSrcMac(Packet pkt) {
		for (int i = 0; i < 6; i++) {
			pkt.setByte(6 + i, NetConfig.getMacByte(i));
		}
	}

	/**
	 * Set the Ethernet destination MAC in a packet's header.
	 * @param macHi high 16 bits of MAC (bytes 0-1)
	 * @param macLo low 32 bits of MAC (bytes 2-5)
	 */
	public static void setDstMac(Packet pkt, int macHi, int macLo) {
		pkt.setByte(0, (macHi >>> 8) & 0xFF);
		pkt.setByte(1, macHi & 0xFF);
		pkt.setByte(2, (macLo >>> 24) & 0xFF);
		pkt.setByte(3, (macLo >>> 16) & 0xFF);
		pkt.setByte(4, (macLo >>> 8) & 0xFF);
		pkt.setByte(5, macLo & 0xFF);
	}

	/**
	 * Set the EtherType field in a packet.
	 */
	public static void setEtherType(Packet pkt, int etherType) {
		pkt.setShort(12, etherType);
	}

	/**
	 * Get the EtherType from a received packet.
	 */
	public static int getEtherType(Packet pkt) {
		return pkt.getShort(12);
	}

	/**
	 * Get source MAC high 16 bits from a received packet.
	 */
	public static int getSrcMacHi(Packet pkt) {
		return (pkt.getByte(6) << 8) | pkt.getByte(7);
	}

	/**
	 * Read and clear MAC RX stats register.
	 * Returns: bits [7:0]=errors, [15:8]=drops since last read.
	 */
	public static int readRxStats() {
		return Native.rd(Const.IO_ETH + Const.ETH_REG_RX_STATS);
	}

	// --- The MAC's hardware UDP echo (Const.ETH_UDP_ECHO, jop.io.UdpEcho) ---

	/**
	 * Turn on the hardware UDP echo: datagrams to this unit's MAC on port
	 * go straight back out, addresses and ports exchanged, at line rate and
	 * without the CPU. They no longer reach the stack. Only where
	 * Const.ETH_UDP_ECHO says the MAC has one.
	 */
	public static void udpEcho(int port) {
		Native.wr(NetConfig.macLo, Const.IO_ETH + Const.ETH_REG_ECHO_MAC_LO);
		Native.wr((NetConfig.macHi & Const.ETH_ECHO_MAC_HI_MASK) << Const.ETH_ECHO_MAC_HI_SHIFT, Const.IO_ETH + Const.ETH_REG_ECHO_MAC_HI);
		Native.wr(Const.ETH_ECHO_ENABLE | ((port & Const.ETH_ECHO_PORT_MASK) << Const.ETH_ECHO_PORT_SHIFT), Const.IO_ETH + Const.ETH_REG_ECHO_PORT);
	}

	/** Frames the hardware echo has taken, each with a good FCS. */
	public static int udpEchoReceived() {
		return Native.rd(Const.IO_ETH + Const.ETH_REG_ECHO_RECEIVED);
	}

	/** Frames the hardware echo has sent back. */
	public static int udpEchoSent() {
		return Native.rd(Const.IO_ETH + Const.ETH_REG_ECHO_ECHOED);
	}

	/** Frames it lost: bits 15:0 to an FCS error, 31:16 for want of room. */
	public static int udpEchoLost() {
		return Native.rd(Const.IO_ETH + Const.ETH_REG_ECHO_LOST);
	}

	/**
	 * Get source MAC low 32 bits from a received packet.
	 */
	public static int getSrcMacLo(Packet pkt) {
		return (pkt.getByte(8) << 24) | (pkt.getByte(9) << 16)
			| (pkt.getByte(10) << 8) | pkt.getByte(11);
	}

	/**
	 * Check if a received packet's destination MAC matches ours or is broadcast.
	 */
	public static boolean isForUs(Packet pkt) {
		// Check broadcast
		if (pkt.getByte(0) == 0xFF && pkt.getByte(1) == 0xFF
			&& pkt.getByte(2) == 0xFF && pkt.getByte(3) == 0xFF
			&& pkt.getByte(4) == 0xFF && pkt.getByte(5) == 0xFF) {
			return true;
		}
		// Check our MAC
		for (int i = 0; i < 6; i++) {
			if (pkt.getByte(i) != NetConfig.getMacByte(i)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * One PHY register over MDIO, from the PHY the scan found (-1 before
	 * init, or with none found; -1 too for a read that failed). NetLoop's
	 * watch reads the link here (status item 217); EthRxDiag reads the link
	 * and the PHY's own receive-error counter in every status line (status
	 * item 170).
	 */
	public static int phyRead(int reg) {
		if (phyAddr < 0) return -1;
		return mdioRead(phyAddr, reg);
	}
}
