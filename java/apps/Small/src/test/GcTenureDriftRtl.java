// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
package test;

/**
 * GcTenureDrift on the RTL (status item 205): a leak check that does not rest
 * on JopSim.
 *
 * The JopSim/RTL GC differential masks the retention fields (free memory,
 * promoted words, handles copied and reclaimed), because a conservative stack
 * scan keeps whatever dead objects stale stack words happen to name, and
 * JopSim's stack holds different stale words from the board's. So a
 * hardware or microcode change that made the RTL keep dead objects would pass
 * the differential. This runs the leak check on the RTL itself: after a full
 * collection, free memory must return to its first reading within
 * NOISE_BYTES.
 *
 * 4,000 rounds, not 20,000: about 90 M cycles, a few minutes of simulation.
 * A leak shows once it passes NOISE_BYTES (1 KB): 0.26 B a round or more.
 */
public class GcTenureDriftRtl {
	static final int ROUNDS = 4000;

	public static void main(String[] args) {
		GcTenureDrift.run(ROUNDS);
	}
}
