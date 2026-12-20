package com.sinmai.touch;

/** The 34 maimai touch zones, in protocol bit order: A1-8, B1-8, C1, C2, D1-8, E1-8. */
final class Zones {
    static final int COUNT = 34;
    static final String[] NAMES = new String[COUNT];
    static final float[] X = new float[COUNT];
    static final float[] Y = new float[COUNT];

    // Zone centres in ring-radius units (ring edge = 1.0). Tune these if zones don't match the game.
    static final float R_A = 0.84f, R_B = 0.45f, R_D = 0.84f, R_E = 0.64f, MAX_R = 1.15f;

    static {
        for (int k = 0; k < 8; k++) {
            put(k, "A" + (k + 1), 22.5 + 45 * k, R_A);
            put(8 + k, "B" + (k + 1), 22.5 + 45 * k, R_B);
            put(18 + k, "D" + (k + 1), 45 * k, R_D);
            put(26 + k, "E" + (k + 1), 45 * k, R_E);
        }
        put(16, "C1", 0, 0);
        put(17, "C2", 0, 0);
    }

    // deg is clockwise from 12 o'clock; screen Y points down.
    private static void put(int i, String name, double deg, double r) {
        NAMES[i] = name;
        X[i] = (float) (r * Math.sin(Math.toRadians(deg)));
        Y[i] = (float) (-r * Math.cos(Math.toRadians(deg)));
    }

    private static final float[] D = new float[COUNT]; // scratch, touch thread only

    /**
     * Bit mask of the zones under a fingertip at (nx, ny), in ring radii from the ring centre.
     * The nearest zone always counts; any zone whose centre is at most `spread` farther than the
     * nearest also counts, so a finger on a boundary triggers both neighbours.
     */
    static long hit(float nx, float ny, float spread) {
        if (nx * nx + ny * ny > MAX_R * MAX_R) return 0L;
        float min = Float.MAX_VALUE;
        for (int i = 0; i < COUNT; i++) {
            if (i == 17) continue; // C2 shares C1's position
            float dx = nx - X[i], dy = ny - Y[i];
            D[i] = (float) Math.sqrt(dx * dx + dy * dy);
            if (D[i] < min) min = D[i];
        }
        long m = 0;
        for (int i = 0; i < COUNT; i++) {
            if (i != 17 && D[i] <= min + spread) m |= 1L << i;
        }
        if (((m >> 16) & 1L) != 0) m |= 1L << 17;
        return m;
    }
}
