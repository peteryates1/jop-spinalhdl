// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.math;

/**
 * Specifies a rounding behavior for numerical operations.
 * JOP version: a plain class and not an enum, for Enum.valueOf needs a Class
 * object to look in (status item 224).
 */
public final class RoundingMode {

    // Ordinal value (matches original enum ordinal)
    private final int ordinal;
    // Corresponding BigDecimal rounding constant
    final int oldMode;

    private RoundingMode(int ordinal, int oldMode) {
        this.ordinal = ordinal;
        this.oldMode = oldMode;
    }

    public int ordinal() { return ordinal; }

    public String toString() {
        switch (ordinal) {
        case 0: return "UP";
        case 1: return "DOWN";
        case 2: return "CEILING";
        case 3: return "FLOOR";
        case 4: return "HALF_UP";
        case 5: return "HALF_DOWN";
        case 6: return "HALF_EVEN";
        case 7: return "UNNECESSARY";
        default: return "UNKNOWN";
        }
    }

    public static final RoundingMode UP          = new RoundingMode(0, 0);
    public static final RoundingMode DOWN        = new RoundingMode(1, 1);
    public static final RoundingMode CEILING     = new RoundingMode(2, 2);
    public static final RoundingMode FLOOR       = new RoundingMode(3, 3);
    public static final RoundingMode HALF_UP     = new RoundingMode(4, 4);
    public static final RoundingMode HALF_DOWN   = new RoundingMode(5, 5);
    public static final RoundingMode HALF_EVEN   = new RoundingMode(6, 6);
    public static final RoundingMode UNNECESSARY = new RoundingMode(7, 7);

    /**
     * Returns the RoundingMode with the given name.
     */
    public static RoundingMode valueOf(String name) {
        if ("UP".equals(name)) return UP;
        if ("DOWN".equals(name)) return DOWN;
        if ("CEILING".equals(name)) return CEILING;
        if ("FLOOR".equals(name)) return FLOOR;
        if ("HALF_UP".equals(name)) return HALF_UP;
        if ("HALF_DOWN".equals(name)) return HALF_DOWN;
        if ("HALF_EVEN".equals(name)) return HALF_EVEN;
        if ("UNNECESSARY".equals(name)) return UNNECESSARY;
        throw new IllegalArgumentException("No enum const RoundingMode." + name);
    }

    /**
     * Returns the RoundingMode corresponding to a legacy integer constant.
     */
    public static RoundingMode valueOf(int rm) {
        switch(rm) {
        case 0: return UP;
        case 1: return DOWN;
        case 2: return CEILING;
        case 3: return FLOOR;
        case 4: return HALF_UP;
        case 5: return HALF_DOWN;
        case 6: return HALF_EVEN;
        case 7: return UNNECESSARY;
        default:
            throw new IllegalArgumentException("argument out of range");
        }
    }
}
