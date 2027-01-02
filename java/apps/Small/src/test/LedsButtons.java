// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2027 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package test;

import com.jopdesign.hw.Buttons;
import com.jopdesign.hw.Leds;
import com.jopdesign.hw.Timer;

/**
 * The board's lights and buttons, for a design with the switches `leds` and `buttons`: one
 * light walks along; while a button is held down its own light is on as well, and each press
 * is counted on the console and turns the walk round.
 *
 *   make -C java JOP_PRESET="ep4cgx150Serial leds buttons" tools runtime
 *   make -C java/apps/Small JOP_PRESET="ep4cgx150Serial leds buttons" APP_NAME=LedsButtons
 */
public class LedsButtons {

	public static void main(String[] args) {
		Leds leds = Leds.getInstance();				// null if the design has none
		Buttons buttons = Buttons.getInstance();
		int lights = leds == null ? 0 : leds.count;
		System.out.println("lights " + lights + ", buttons " + (buttons == null ? 0 : buttons.count));

		int at = 0, step = 1, presses = 0;
		int next = Timer.getTimeoutMs(200);
		while (true) {
			int pressed = 0;
			if (buttons != null) {
				pressed = buttons.pressed;
				int clicked = buttons.clicked;		// pressed since it was last cleared
				if (clicked != 0) {
					buttons.clicked = clicked;		// a one clears it
					step = -step;
					for (int i = 0; i < buttons.count; ++i)
						if ((clicked & 1 << i) != 0) System.out.println("button " + i + ", press " + ++presses);
				}
			}
			if (Timer.timeout(next)) {
				next = Timer.getTimeoutMs(200);
				at += step;
				if (at >= lights) at = 0;
				if (at < 0) at = lights - 1;
			}
			if (leds != null) leds.on = 1 << at | pressed;	// 1 is lit, on any board
		}
	}
}
