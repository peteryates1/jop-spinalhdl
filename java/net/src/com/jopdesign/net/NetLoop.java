// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package com.jopdesign.net;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;

/**
 * Main network processing loop.
 *
 * Must be called periodically from the application main loop.
 * Handles: the link, receiving frames, dispatching to protocol handlers,
 * polling TCP connections for sends/retransmits, ARP ticks.
 *
 * The link is watched from init() on (status item 217). init() reports what
 * EthDriver.init found, "Link UP 1000M" or "Link DOWN", and poll() asks the
 * PHY every LINK_POLL_US and reports each change the same way. With
 * NetConfig.useDhcp, a link that comes up starts DHCP -- a look later, once
 * it carries frames -- and one that goes down stops it: the lease goes with
 * the link, NetConfig.ip is 0 until a new one. The link can come up at any
 * time, so an application waits for it as for a lease, by polling; linkUp
 * says where the stack is.
 *
 * Usage:
 *   NetLoop.init();
 *   while (true) {
 *       NetLoop.poll();
 *       // application work...
 *       toggleWd();
 *   }
 */
public class NetLoop {

	/**
	 * The link as the stack last saw it: set by init(), kept by poll()
	 * (status item 217). For applications to read.
	 */
	public static boolean linkUp = false;

	/** How often poll() asks the PHY about the link: a BMSR read is 50-100 us of MDIO. */
	static final int LINK_POLL_US = 500000;

	/** When poll() next asks, by IO_US_CNT. */
	private static int linkDue = 0;

	/**
	 * The link was seen up at the last look, and DHCP waits for the next. A
	 * link that has just come up carries nothing for a while: a DHCP exchange
	 * begun up to 162 ms after the PHY's own link bit rose went unanswered on
	 * the Wukong, and 29 ms after on the Colorlight i9+; from 309 and 94 ms
	 * on, it was answered (2026-12-25). DISCOVER then waited out its 4 s
	 * retransmission. One look puts it 0.5 to 1 s after the link came up.
	 */
	private static boolean linkSettling = false;

	/** Hex chars for debug output. */
	private static char[] hex = {'0','1','2','3','4','5','6','7',
	                              '8','9','A','B','C','D','E','F'};

	/** Print a byte as 2 hex digits. */
	static void wrHex8(int v) {
		JVMHelp.wr(hex[(v >>> 4) & 0xF]);
		JVMHelp.wr(hex[v & 0xF]);
	}

	/** Print a word as 8 hex digits. */
	static void wrHex32(int v) {
		for (int i = 28; i >= 0; i -= 4) {
			JVMHelp.wr(hex[(v >>> i) & 0xF]);
		}
	}

	/** Shared receive packet. */
	private static Packet rxPkt = null;

	/** Round-robin index for TCP connection polling. */
	private static int tcpPollIdx = 0;

	/**
	 * Initialize the networking stack.
	 * Must be called before poll(). Returns true if PHY link is up; a link
	 * that comes up later is picked up by poll().
	 */
	public static boolean init() {
		// Initialize packet pool
		Packet.initPool();

		// Allocate permanent RX packet
		rxPkt = Packet.alloc();

		// Initialize sub-modules
		Arp.init();
		UDPConnection.init();
		TCPConnection.init();

		// Initialize PHY and MAC: up to 10 s for the link (EthDriver.init)
		boolean up = EthDriver.init();
		linkUp = up;
		linkDue = Native.rd(Const.IO_US_CNT) + LINK_POLL_US;

		// Report it; with DHCP, discover at once -- EthDriver.init waits 1.75 s
		// after the link comes up -- or, with no link, wait for one with no
		// address (DHCP.stop), not the static default
		reportLink(up);
		if (NetConfig.useDhcp) {
			if (up) DHCP.start();
			else DHCP.stop();
		}

		return up;
	}

	/**
	 * One iteration of the network loop.
	 * Call this frequently from the main application loop.
	 */
	public static void poll() {
		// --- The link (status item 217): a clock read here, and every
		// LINK_POLL_US a look at the PHY, out of line ---
		if (Const.HAS_ETHERNET) {
			int now = Native.rd(Const.IO_US_CNT);
			if (now - linkDue >= 0) watchLink(now);
		}

		// --- Receive ---
		if (rxPkt != null && EthDriver.receive(rxPkt)) {
			// Check if frame is for us
			if (EthDriver.isForUs(rxPkt)) {
				int etherType = EthDriver.getEtherType(rxPkt);
				if (etherType == EthDriver.ETHERTYPE_ARP) {
					Arp.process(rxPkt);
				} else if (etherType == EthDriver.ETHERTYPE_IP) {
					IP.receive(rxPkt);
				}
			}
		}

		// --- Poll one TCP connection per iteration (round-robin) ---
		if (NetConfig.MAX_TCP_CONN > 0) {
			TCPConnection conn = getPoolEntry(tcpPollIdx);
			if (conn != null && conn.inUse) {
				conn.poll();
			}
			tcpPollIdx = (tcpPollIdx + 1) % NetConfig.MAX_TCP_CONN;
		}

		// --- DHCP poll ---
		if (NetConfig.useDhcp) {
			DHCP.poll();
		}

		// --- ARP tick ---
		Arp.tick();
	}

	/**
	 * poll()'s look at the link, every LINK_POLL_US (status item 217). BMSR's
	 * link bit (register 1, bit 2) latches low, IEEE 802.3 22.2.4.2.13: after
	 * the link has been down at any time since the last read, it reads 0
	 * once, even if the link is back. So BMSR is read once while the link is
	 * up, and a drop since the last look shows; twice while it is down, and
	 * the second read gives the link as it is. A read that fails is no link:
	 * -1, the controller's timeout, as in EthDriver.init, and 0xFFFF, a PHY
	 * no longer answering (the MDIO line pulled high). So is no PHY.
	 *
	 * A change is reported. With DHCP, a link that goes down stops it, and
	 * one that comes up starts it at the next look, if it is still up
	 * (linkSettling).
	 */
	private static void watchLink(int now) {
		linkDue = now + LINK_POLL_US;
		int bmsr = EthDriver.phyRead(1);
		if (!linkUp) bmsr = EthDriver.phyRead(1);
		boolean up = bmsr != -1 && bmsr != 0xFFFF && (bmsr & (1 << 2)) != 0;
		if (up != linkUp) {
			linkUp = up;
			linkSettling = up;
			reportLink(up);
			if (!up && NetConfig.useDhcp) DHCP.stop();
		} else if (linkSettling) {
			linkSettling = false;
			if (NetConfig.useDhcp) DHCP.start();
		}
	}

	/** Print the link: "Link UP 1000M" or "Link DOWN". */
	private static void reportLink(boolean up) {
		if (up) {
			JVMHelp.wr("Link UP ");
			wrDec(EthDriver.getLinkSpeed());
			JVMHelp.wr("M\n");
		} else {
			JVMHelp.wr("Link DOWN\n");
		}
	}

	/** Print a number in decimal: the link speed, -1 if unknown. */
	private static void wrDec(int v) {
		if (v < 0) {
			JVMHelp.wr('-');
			v = -v;
		}
		int d = 1;
		while (v / d >= 10) d *= 10;
		for (; d > 0; d /= 10) {
			JVMHelp.wr((char) ('0' + (v / d) % 10));
		}
	}

	/**
	 * Access TCP connection pool entry by index.
	 * Package-private to avoid exposing pool directly.
	 */
	private static TCPConnection getPoolEntry(int idx) {
		// Access via TCPConnection's getConnection would require different API.
		// Instead, we use a simple approach: TCPConnection.init() creates the pool,
		// and we poll by attempting to match.
		// For simplicity, we add a pool accessor to TCPConnection.
		return TCPConnection.getByIndex(idx);
	}
}
