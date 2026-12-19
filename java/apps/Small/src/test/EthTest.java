// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package test;

import com.jopdesign.sys.*;

/**
 * Ethernet diagnostic test v5 — zero-pattern isolation.
 *
 * Tests whether the "every odd word has lower 16 = 0x0000" corruption
 * follows the READ INDEX (I/O read path issue) or the BUFFER ADDRESS
 * (RAM or push-side issue).
 *
 * Method: dump the same frame data twice with different alignments.
 *   Dump A: normal sequential reads (word 0 = buffer addr 0)
 *   Dump B: skip 1 word first, then read (word 0 = buffer addr 1)
 * If zeros follow read index → both show zeros at W1,W3,W5...
 * If zeros follow buffer address → B shows zeros at W0,W2,W4...
 */
public class EthTest {

	static int wd;

	static char[] hexChars = {'0','1','2','3','4','5','6','7',
	                          '8','9','A','B','C','D','E','F'};

	static void wrHex(int val) {
		for (int i = 28; i >= 0; i -= 4) {
			JVMHelp.wr(hexChars[(val >>> i) & 0xF]);
		}
	}

	static void wrHexShort(int val) {
		for (int i = 12; i >= 0; i -= 4) {
			JVMHelp.wr(hexChars[(val >>> i) & 0xF]);
		}
	}

	static void wrInt(int val) {
		if (val < 0) {
			JVMHelp.wr('-');
			val = -val;
		}
		boolean started = false;
		for (int d = 1000000000; d >= 1; d /= 10) {
			int digit = (val / d) % 10;
			if (digit != 0 || started || d == 1) {
				JVMHelp.wr((char)('0' + digit));
				started = true;
			}
		}
	}

	static int le(int b0, int b1, int b2, int b3) {
		return (b0 & 0xFF) | ((b1 & 0xFF) << 8) |
		       ((b2 & 0xFF) << 16) | ((b3 & 0xFF) << 24);
	}

	static void toggleWd() {
		wd = ~wd;
		Native.wr(wd, Const.IO_WD);
	}

	static void delay(int n) {
		for (int i = 0; i < n; i++) {
			// busy wait
		}
	}

	static int mdioRead(int phyAddr, int regAddr) {
		Native.wr(((regAddr & Const.MDIO_ADDR_REG_MASK) << Const.MDIO_ADDR_REG_SHIFT) | ((phyAddr & Const.MDIO_ADDR_PHY_MASK) << Const.MDIO_ADDR_PHY_SHIFT), Const.IO_MDIO + Const.MDIO_REG_ADDRESS);
		Native.wr(Const.MDIO_CMD_GO, Const.IO_MDIO + Const.MDIO_REG_COMMAND);
		for (int i = 0; i < 100000; i++) {
			if ((Native.rd(Const.IO_MDIO + Const.MDIO_REG_COMMAND) & Const.MDIO_STATUS_BUSY) == 0) {
				return (Native.rd(Const.IO_MDIO + Const.MDIO_REG_DATA) >>> Const.MDIO_DATA_SHIFT) & Const.MDIO_DATA_MASK;
			}
		}
		return -1;
	}

	static boolean mdioWrite(int phyAddr, int regAddr, int data) {
		Native.wr(((regAddr & Const.MDIO_ADDR_REG_MASK) << Const.MDIO_ADDR_REG_SHIFT) | ((phyAddr & Const.MDIO_ADDR_PHY_MASK) << Const.MDIO_ADDR_PHY_SHIFT), Const.IO_MDIO + Const.MDIO_REG_ADDRESS);
		Native.wr((data & Const.MDIO_DATA_MASK) << Const.MDIO_DATA_SHIFT, Const.IO_MDIO + Const.MDIO_REG_DATA);
		Native.wr(Const.MDIO_CMD_GO | Const.MDIO_CMD_WRITE, Const.IO_MDIO + Const.MDIO_REG_COMMAND);
		for (int i = 0; i < 100000; i++) {
			if ((Native.rd(Const.IO_MDIO + Const.MDIO_REG_COMMAND) & Const.MDIO_STATUS_BUSY) == 0) {
				return true;
			}
		}
		return false;
	}

	static void sendArp(int targetIp3, int targetIp4) {
		int frameLen = 42;
		int frameBits = frameLen * 8;
		Native.wr(frameBits, Const.IO_ETH + Const.ETH_REG_TX_DATA);
		Native.wr(le(0xFF,0xFF,0xFF,0xFF), Const.IO_ETH + Const.ETH_REG_TX_DATA);  // dst[0:3]
		Native.wr(le(0xFF,0xFF,0x02,0x00), Const.IO_ETH + Const.ETH_REG_TX_DATA);  // dst[4:5]+src[0:1]
		Native.wr(le(0x00,0x00,0x00,0x01), Const.IO_ETH + Const.ETH_REG_TX_DATA);  // src[2:5]
		Native.wr(le(0x08,0x06,0x00,0x01), Const.IO_ETH + Const.ETH_REG_TX_DATA);  // EtherType+HTYPE
		Native.wr(le(0x08,0x00,0x06,0x04), Const.IO_ETH + Const.ETH_REG_TX_DATA);  // PTYPE+HLEN+PLEN
		Native.wr(le(0x00,0x01,0x02,0x00), Const.IO_ETH + Const.ETH_REG_TX_DATA);  // OPER+SHA[0:1]
		Native.wr(le(0x00,0x00,0x00,0x01), Const.IO_ETH + Const.ETH_REG_TX_DATA);  // SHA[2:5]
		Native.wr(le(192,168,targetIp3,targetIp4), Const.IO_ETH + Const.ETH_REG_TX_DATA);  // SPA
		Native.wr(le(0x00,0x00,0x00,0x00), Const.IO_ETH + Const.ETH_REG_TX_DATA);  // THA[0:3]
		Native.wr(le(0x00,0x00,192,168), Const.IO_ETH + Const.ETH_REG_TX_DATA);    // THA[4:5]+TPA[0:1]
		Native.wr(le(targetIp3,1,0,0), Const.IO_ETH + Const.ETH_REG_TX_DATA);      // TPA[2:3]+pad
	}

	/**
	 * Read up to 'max' words from RX stream with status check.
	 * Optionally skip 'skip' words first (to shift alignment).
	 */
	static int rawDump(int max, int skip) {
		// Skip words
		for (int s = 0; s < skip; s++) {
			int st = Native.rd(Const.IO_ETH + Const.ETH_REG_STATUS);
			if ((st & Const.ETH_STATUS_RX_VALID) == 0) return 0;
			int w = Native.rd(Const.IO_ETH + Const.ETH_REG_RX_DATA);
			JVMHelp.wr(" skip=");
			wrHex(w);
			JVMHelp.wr("\n");
		}
		// Dump
		int count = 0;
		for (int i = 0; i < max; i++) {
			int st = Native.rd(Const.IO_ETH + Const.ETH_REG_STATUS);
			if ((st & Const.ETH_STATUS_RX_VALID) == 0) break;

			int word = Native.rd(Const.IO_ETH + Const.ETH_REG_RX_DATA);
			JVMHelp.wr(" W");
			wrInt(i);
			JVMHelp.wr("=");
			wrHex(word);
			// Mark lower-16 status
			if ((word & 0xFFFF) == 0 && word != 0) {
				JVMHelp.wr(" *LO=0");
			}
			JVMHelp.wr("\n");
			count++;
		}
		return count;
	}

	/**
	 * Drain all pending RX data. Returns number of words drained.
	 */
	static int drainAll() {
		int count = 0;
		for (int i = 0; i < 2048; i++) {
			int st = Native.rd(Const.IO_ETH + Const.ETH_REG_STATUS);
			if ((st & Const.ETH_STATUS_RX_VALID) == 0) break;
			Native.rd(Const.IO_ETH + Const.ETH_REG_RX_DATA);
			count++;
		}
		return count;
	}

	static boolean waitRx(int timeout) {
		for (int t = 0; t < timeout; t++) {
			delay(5000);
			if ((t & 0x1FFF) == 0) toggleWd();
			int st = Native.rd(Const.IO_ETH + Const.ETH_REG_STATUS);
			if ((st & Const.ETH_STATUS_RX_VALID) != 0) return true;
		}
		return false;
	}

	public static void main(String[] args) {

		JVMHelp.wr("Ethernet Test v6 (GMII 1Gbps)\n");

		// --- 1. PHY reset cycle ---
		Native.wr(Const.MDIO_PHY_RESET_ASSERT, Const.IO_MDIO + Const.MDIO_REG_PHY_RESET);
		for (int i = 0; i < 5; i++) { delay(500000); toggleWd(); }
		Native.wr(0, Const.IO_MDIO + Const.MDIO_REG_PHY_RESET);
		for (int i = 0; i < 30; i++) { delay(500000); toggleWd(); }

		// --- 2. Scan MDIO bus for PHY ---
		int phyAddr = -1;
		for (int a = 0; a < 32; a++) {
			toggleWd();
			int id1 = mdioRead(a, 2);
			int id2 = mdioRead(a, 3);
			if (id1 == -1 || id2 == -1) continue;
			if (id1 == 0xFFFF || id1 == 0x0000) continue;
			phyAddr = a;
			JVMHelp.wr("PHY=");
			wrInt(a);
			JVMHelp.wr(" ");
			wrHexShort(id1);
			JVMHelp.wr(" ");
			wrHexShort(id2);
			JVMHelp.wr('\n');
			break;
		}
		if (phyAddr == -1) {
			JVMHelp.wr("No PHY!\n");
			for (;;) { toggleWd(); delay(500000); }
		}

		// --- 3. Enable 1 Gbps (GMII) ---
		mdioWrite(phyAddr, 9, 0x0200);    // Advertise 1000BASE-T FD
		mdioWrite(phyAddr, 4, 0x01E1);    // Advertise 10/100M all modes
		mdioWrite(phyAddr, 0, 0x1200);    // Auto-negotiate restart

		int status = 0;
		for (int i = 0; i < 200; i++) {
			delay(500000);
			if ((i & 0xF) == 0) toggleWd();
			status = mdioRead(phyAddr, 1);
			if (status == -1) continue;
			if ((status & (1 << 2)) != 0 && (status & (1 << 5)) != 0) break;
		}
		JVMHelp.wr((status & (1 << 2)) != 0 ? "UP\n" : "DOWN\n");
		if ((status & (1 << 2)) == 0) {
			for (;;) { toggleWd(); delay(500000); }
		}
		// Read PHY-Specific Status Register (0x11) for resolved speed
		int phySsr = mdioRead(phyAddr, 0x11);
		JVMHelp.wr("SSR=");
		wrHex(phySsr);
		int speed = (phySsr >>> 14) & 3;
		JVMHelp.wr(speed == 2 ? " 1G" : speed == 1 ? " 100M" : speed == 0 ? " 10M" : " ??");
		JVMHelp.wr((phySsr & (1 << 13)) != 0 ? " FD" : " HD");
		JVMHelp.wr('\n');
		for (int i = 0; i < 10; i++) { delay(500000); toggleWd(); }

		// --- 4. Flush + unflushed ---
		Native.wr(Const.ETH_CTRL_TX_FLUSH | Const.ETH_CTRL_RX_FLUSH, Const.IO_ETH + Const.ETH_REG_STATUS);
		for (int i = 0; i < 5; i++) { delay(500000); toggleWd(); }
		Native.wr(0, Const.IO_ETH + Const.ETH_REG_STATUS);
		for (int i = 0; i < 10; i++) { delay(500000); toggleWd(); }
		int drained = drainAll();
		Native.rd(Const.IO_ETH + Const.ETH_REG_RX_STATS);  // clear stats

		// =====================================================
		// TEST A: Normal dump (skip=0) — frame 1
		// =====================================================
		JVMHelp.wr("=== TEST A: skip=0 ===\n");
		sendArp(0, 1);
		if (waitRx(30000)) {
			rawDump(20, 0);
		} else {
			JVMHelp.wr("no rx\n");
		}
		drainAll();  // drain rest

		// =====================================================
		// TEST B: Shifted dump (skip=1) — frame 2
		// =====================================================
		JVMHelp.wr("=== TEST B: skip=1 ===\n");
		sendArp(0, 1);
		if (waitRx(30000)) {
			rawDump(20, 1);
		} else {
			JVMHelp.wr("no rx\n");
		}
		drainAll();

		// =====================================================
		// TEST C: Shifted dump (skip=2) — frame 3
		// =====================================================
		JVMHelp.wr("=== TEST C: skip=2 ===\n");
		sendArp(0, 1);
		if (waitRx(30000)) {
			rawDump(20, 2);
		} else {
			JVMHelp.wr("no rx\n");
		}
		drainAll();

		// =====================================================
		// TEST D: Burst read (no status checks) — frame 4
		// =====================================================
		JVMHelp.wr("=== TEST D: burst ===\n");
		sendArp(0, 1);
		if (waitRx(30000)) {
			// Read 20 words WITHOUT checking status between reads
			for (int i = 0; i < 20; i++) {
				int word = Native.rd(Const.IO_ETH + Const.ETH_REG_RX_DATA);
				JVMHelp.wr(" D");
				wrInt(i);
				JVMHelp.wr("=");
				wrHex(word);
				if ((word & 0xFFFF) == 0 && word != 0) {
					JVMHelp.wr(" *LO=0");
				}
				JVMHelp.wr("\n");
			}
		} else {
			JVMHelp.wr("no rx\n");
		}
		drainAll();

		// --- Final stats ---
		int stats = Native.rd(Const.IO_ETH + Const.ETH_REG_RX_STATS);
		JVMHelp.wr("err=");
		wrInt((stats >>> Const.ETH_STATS_ERRORS_SHIFT) & Const.ETH_STATS_ERRORS_MASK);
		JVMHelp.wr(" drop=");
		wrInt((stats >>> Const.ETH_STATS_DROPS_SHIFT) & Const.ETH_STATS_DROPS_MASK);
		JVMHelp.wr('\n');

		// err/drop stats summary already printed above

		JVMHelp.wr("Done\n");
		for (;;) { toggleWd(); delay(500000); }
	}
}
