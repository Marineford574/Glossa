package com.batchmine.pocket.core;

/** Tells a shake of the phone from turning over in bed (25 Dec 2026): two jolts or more within a second, each well over the pull of the earth. */
public final class Shaking {
    private static final double EARTH = 9.81, JOLT = 1.6 * EARTH;
    private static final long APART = 120, WITHIN = 1000;
    private long first = -1, last = -1;
    private boolean above;

    /** One reading of the sensor (m/s²) at MS: true when it completes a shake. */
    public boolean feed(double x, double y, double z, long ms) {
        boolean now = Math.sqrt(x * x + y * y + z * z) > JOLT, jolt = now && !above;
        above = now;
        if (!jolt || last >= 0 && ms - last < APART) return false;
        if (first < 0 || ms - first > WITHIN) { first = last = ms; return false; }
        first = last = -1;
        return true;
    }
}
