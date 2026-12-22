package com.sinmai.touch;

/**
 * The 34 maimai touch zones, in protocol bit order: A1-8, B1-8, C1, C2, D1-8, E1-8.
 * Layout follows the real sensor map (ring edge = 1.0): outer ring alternates A / D (D is the narrow
 * one, at 12 o'clock, 1:30 ...), then E (diamonds / squares), then B (octagons), C split left / right.
 */
final class Zones {
    static final int COUNT = 34;
    static final String[] NAMES = new String[COUNT];
    static final float[] X = new float[COUNT];
    static final float[] Y = new float[COUNT];
    static final float[] W = new float[COUNT]; // additive weight: larger claims more area

    // Zone centres in ring-radius units. Tune these if zones don't match the game.
    static final float R_A = 0.80f, R_B = 0.405f, R_D = 0.88f, R_E = 0.60f, C_OFF = 0.10f;
    static final float W_A = 0.065f, W_D = -0.065f; // makes A wide and D a narrow wedge
    static final float MAX_R = 1.15f;

    static {
        for (int k = 0; k < 8; k++) {
            put(k, "A" + (k + 1), 22.5 + 45 * k, R_A, W_A);
            put(8 + k, "B" + (k + 1), 22.5 + 45 * k, R_B, 0);
            put(18 + k, "D" + (k + 1), 45 * k, R_D, W_D);
            put(26 + k, "E" + (k + 1), 45 * k, R_E, 0);
        }
        NAMES[16] = "C1"; // right half of the centre
        X[16] = C_OFF;
        NAMES[17] = "C2"; // left half
        X[17] = -C_OFF;
    }

    // deg is clockwise from 12 o'clock; screen Y points down.
    private static void put(int i, String name, double deg, double r, double w) {
        NAMES[i] = name;
        X[i] = (float) (r * Math.sin(Math.toRadians(deg)));
        Y[i] = (float) (-r * Math.cos(Math.toRadians(deg)));
        W[i] = (float) w;
    }

    private static final float[] V = new float[COUNT]; // scratch, touch thread only

    /**
     * Bit mask of the zones under a fingertip at (nx, ny), in ring radii from the ring centre.
     * The nearest zone always counts; any zone within `spread` of the nearest also counts, so a
     * finger on a boundary triggers both neighbours.
     */
    static long hit(float nx, float ny, float spread) {
        if (nx * nx + ny * ny > MAX_R * MAX_R) return 0L;
        float min = Float.MAX_VALUE;
        for (int i = 0; i < COUNT; i++) {
            float dx = nx - X[i], dy = ny - Y[i];
            V[i] = (float) Math.sqrt(dx * dx + dy * dy) - W[i];
            if (V[i] < min) min = V[i];
        }
        long m = 0;
        for (int i = 0; i < COUNT; i++) {
            if (V[i] <= min + spread) m |= 1L << i;
        }
        return m;
    }
}
