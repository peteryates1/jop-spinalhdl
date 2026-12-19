// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package com.jopdesign.hw;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.Native;

/**
 * Hardware object for the VGA text controller (BmbVgaText).
 *
 * 80x30 characters, 8x16 font, 640x480@60Hz, RGB565 output.
 *
 * Fields map directly to sequential I/O registers at Const.IO_VGA:
 *   +0  statusControl    R: status  W: control (bit0=enable)
 *   +1  cursorPos        R/W: col[6:0], row[12:8]
 *   +2  charAttr         W: char[7:0], attr[15:8] (auto-advance cursor)
 *   +3  defaultAttr      R/W: default attribute (fg[3:0], bg[7:4])
 *   +4  paletteWrite     W: index[19:16], rgb565[15:0]
 *   +5  columns          R: number of columns (80)
 *   +6  rows             R: number of rows (30)
 *   +7  directWrite      W: char[7:0], attr[15:8], col[22:16], row[28:24]
 *   +8  clearScreen      W: any write triggers clear
 *   +9  scrollUp         W: any write triggers scroll
 *
 * Attribute byte: (bg << 4) | fg
 * CGA palette: 0=black, 1=blue, 2=green, 3=cyan, 4=red, 5=magenta,
 *   6=brown, 7=ltgray, 8=dkgray, 9=ltblue, 10=ltgreen, 11=ltcyan,
 *   12=ltred, 13=ltmagenta, 14=yellow, 15=white
 */
public final class VgaText extends HardwareObject {

	// The handle make() builds: a whole handle, Const.HANDLE_SIZE words, as
	// this class's FIRST static ints (item 212; DeviceRegisterMapTest).
	private static int handle, handle1, handle2, handle3, handle4, handle5, handle6, handle7;

	// Color constants: palette indices, the reset palette's order. The map is
	// jop.io.VgaTextRegs, by way of Const (status item 211).
	public static final int BLACK       = Const.VGA_COLOR_BLACK;
	public static final int BLUE        = Const.VGA_COLOR_BLUE;
	public static final int GREEN       = Const.VGA_COLOR_GREEN;
	public static final int CYAN        = Const.VGA_COLOR_CYAN;
	public static final int RED         = Const.VGA_COLOR_RED;
	public static final int MAGENTA     = Const.VGA_COLOR_MAGENTA;
	public static final int BROWN       = Const.VGA_COLOR_BROWN;
	public static final int LIGHT_GRAY  = Const.VGA_COLOR_LIGHT_GRAY;
	public static final int DARK_GRAY   = Const.VGA_COLOR_DARK_GRAY;
	public static final int LIGHT_BLUE  = Const.VGA_COLOR_LIGHT_BLUE;
	public static final int LIGHT_GREEN = Const.VGA_COLOR_LIGHT_GREEN;
	public static final int LIGHT_CYAN  = Const.VGA_COLOR_LIGHT_CYAN;
	public static final int LIGHT_RED   = Const.VGA_COLOR_LIGHT_RED;
	public static final int LIGHT_MAGENTA = Const.VGA_COLOR_LIGHT_MAGENTA;
	public static final int YELLOW      = Const.VGA_COLOR_YELLOW;
	public static final int WHITE       = Const.VGA_COLOR_WHITE;

	// Status bits
	public static final int STATUS_ENABLED = Const.VGA_STATUS_ENABLED;
	public static final int STATUS_VBLANK  = Const.VGA_STATUS_VBLANK;
	public static final int STATUS_BUSY    = Const.VGA_STATUS_BUSY;

	// Singleton
	private static VgaText instance = null;

	/** null when this build has no VGA text controller (Const.HAS_VGA_TEXT): its address is
	 *  then IO_ABSENT, which nothing answers (status item 121). */
	public static VgaText getInstance() {
		if (!Const.HAS_VGA_TEXT) return null;
		if (instance == null)
			instance = (VgaText) make(new VgaText(), Const.IO_VGA, Native.rdIntMem(Const.RAM_CP));
		return instance;
	}

	// --- Hardware registers (sequential, volatile) ---

	/** +0: R=status (enabled/vblank/busy), W=control (bit0=enable) */
	public volatile int statusControl;
	/** +1: R/W cursor position: col[6:0], row[12:8] */
	public volatile int cursorPos;
	/** +2: W char+attr at cursor, auto-advance: char[7:0], attr[15:8] */
	public volatile int charAttr;
	/** +3: R/W default attribute: fg[3:0], bg[7:4] */
	public volatile int defaultAttr;
	/** +4: W palette: index[19:16], rgb565[15:0] */
	public volatile int paletteWrite;
	/** +5: R columns (80) */
	public volatile int columns;
	/** +6: R rows (30) */
	public volatile int rows;
	/** +7: W direct write: char[7:0], attr[15:8], col[22:16], row[28:24] */
	public volatile int directWrite;
	/** +8: W clear screen (any write triggers) */
	public volatile int clearScreen;
	/** +9: W scroll up (any write triggers) */
	public volatile int scrollUp;

	// --- Convenience methods ---

	/** Build an attribute byte from foreground and background color. */
	public static int attr(int fg, int bg) {
		return ((bg & Const.VGA_ATTR_BG_MASK) << Const.VGA_ATTR_BG_SHIFT)
			| ((fg & Const.VGA_ATTR_FG_MASK) << Const.VGA_ATTR_FG_SHIFT);
	}

	/** Enable VGA output. */
	public void enable() {
		statusControl = Const.VGA_CTRL_ENABLE;
	}

	/** Disable VGA output. */
	public void disable() {
		statusControl = 0;
	}

	/** Return true if a scroll or clear operation is in progress. */
	public boolean isBusy() {
		return (statusControl & STATUS_BUSY) != 0;
	}

	/** Wait until scroll/clear completes. */
	public void waitReady() {
		for (int i = 0; i < 100000; i++) {
			if (!isBusy()) return;
		}
	}

	/** Set cursor position. */
	public void setCursor(int col, int row) {
		cursorPos = ((col & Const.VGA_CURSOR_COL_MASK) << Const.VGA_CURSOR_COL_SHIFT)
			| ((row & Const.VGA_CURSOR_ROW_MASK) << Const.VGA_CURSOR_ROW_SHIFT);
	}

	/** Write a character with attribute at cursor, auto-advance. */
	public void writeChar(int ch, int attribute) {
		charAttr = ((ch & Const.VGA_CHAR_MASK) << Const.VGA_CHAR_SHIFT)
			| ((attribute & Const.VGA_ATTR_MASK) << Const.VGA_ATTR_SHIFT);
	}

	/** Write a string with given attribute at cursor, auto-advancing. */
	public void writeString(String s, int attribute) {
		for (int i = 0; i < s.length(); i++) {
			writeChar(s.charAt(i), attribute);
		}
	}

	/** Write a character at a specific position without moving cursor. */
	public void writeAt(int ch, int attribute, int col, int row) {
		directWrite = ((ch & Const.VGA_CHAR_MASK) << Const.VGA_CHAR_SHIFT)
			| ((attribute & Const.VGA_ATTR_MASK) << Const.VGA_ATTR_SHIFT)
			| ((col & Const.VGA_DIRECT_COL_MASK) << Const.VGA_DIRECT_COL_SHIFT)
			| ((row & Const.VGA_DIRECT_ROW_MASK) << Const.VGA_DIRECT_ROW_SHIFT);
	}

	/** Clear screen with default attribute. */
	public void clear() {
		clearScreen = 0;
		waitReady();
	}

	/** Set default attribute (used by clear). */
	public void setDefaultAttr(int attribute) {
		defaultAttr = attribute;
	}

	/** Clear screen with a specific attribute. */
	public void clear(int attribute) {
		defaultAttr = attribute;
		clearScreen = 0;
		waitReady();
	}

	/** Scroll up one row. Bottom row is cleared with default attribute. */
	public void scroll() {
		scrollUp = 0;
		waitReady();
	}
}
