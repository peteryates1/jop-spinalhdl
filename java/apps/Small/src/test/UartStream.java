// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
package test;

import com.jopdesign.sys.*;

/**
 * Streams a known pattern out of the console at full line rate, for
 * measuring what the serial path does to it (status item 210).
 *
 * Prints "US ready", waits for a 'G' from the host, then sends LINES lines
 *
 *     U<seq, 6 digits> <64 printable chars, rotating by seq> <checksum, 4 hex>\n
 *
 * and "US DONE n=<LINES>". Every byte goes out by polling the UART inline --
 * a call per byte costs ~1000 cycles on JOP, which would not keep 2 Mbaud
 * busy. fpga/scripts/uart_stream_check.py regenerates each line from its
 * sequence number and counts dropped, inserted and changed bytes.
 *
 * Build: make -C java/apps/Small APP_NAME=UartStream APP_PKG=test JOP_PRESET=<preset>
 */
public class UartStream {

	static final int LINES = 20000;
	static final int PATTERN = 64;
	static int wd;

	public static void main(String[] args) {
		int[] line = new int[PATTERN + 16];
		JVMHelp.wr("US ready\n");
		for (;;) {
			while ((Native.rd(Const.IO_STATUS) & Const.MSK_UA_RDRF) == 0)
				;
			if (Native.rd(Const.IO_UART) == 'G') break;
		}
		for (int seq = 0; seq < LINES; seq++) {
			int n = 0;
			line[n++] = 'U';
			int d = 100000;
			for (int k = 0; k < 6; k++) {
				line[n++] = '0' + (seq / d) % 10;
				d /= 10;
			}
			line[n++] = ' ';
			int off = seq % 95;
			for (int k = 0; k < PATTERN; k++) {
				line[n++] = 32 + (off + k) % 95;
			}
			line[n++] = ' ';
			int sum = 0;
			for (int k = 0; k < n; k++) sum += line[k];
			for (int s = 12; s >= 0; s -= 4) {
				int h = (sum >>> s) & 0xF;
				line[n++] = h < 10 ? '0' + h : 'a' + h - 10;
			}
			line[n++] = '\n';
			// The whole line goes out with no call per byte.
			for (int k = 0; k < n; k++) {
				int c = line[k];
				while ((Native.rd(Const.IO_UART_STATUS) & 1) == 0)
					;
				Native.wr(c, Const.IO_UART_DATA);
			}
			wd = ~wd;
			Native.wr(wd, Const.IO_WD);
		}
		JVMHelp.wr("US DONE n=");
		JVMHelp.wr(Integer.toString(LINES));
		JVMHelp.wr("\n");
		for (;;) {
			wd = ~wd;
			Native.wr(wd, Const.IO_WD);
		}
	}
}
