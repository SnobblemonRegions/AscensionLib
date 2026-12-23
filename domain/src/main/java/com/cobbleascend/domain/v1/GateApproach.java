package com.cobbleascend.domain.v1;

/**
 * Plans the steps from a laboratory's gate to the land in front of it. The entrance is set at the height of the ground under one of its corners, so on a
 * slope the gate can open over a drop or into a bank.
 *
 * <p>Heights are those of the block one stands on, counted from the floor of the gate (0).
 */
public final class GateApproach {
    /** The longest flight, and so the greatest difference in height, it will plan. */
    public static final int LENGTH = 32;
    /** The deepest cutting it will plan through a bank. */
    public static final int DEEPEST_CUT = 10;
    /** How much of the way must already be walkable for no steps to be needed. */
    private static final int LOOK = 6;

    private GateApproach() {}

    /**
     * @param ground the height of the land at each block out from the gate: {@code ground[1]} is the first block outside it, up to {@code ground[LENGTH + 1]}
     * @return the height of the steps at 1, 2, 3... blocks out (index 0 is the first); empty when none are needed or the land cannot be reached
     */
    public static int[] plan(int[] ground) {
        if (ground.length != LENGTH + 2) throw new IllegalArgumentException("need " + (LENGTH + 2) + " heights, got " + ground.length);
        if (walkable(ground)) return new int[0];
        int[] steps = new int[LENGTH];
        int height = 0;                                                             // the first block out is a landing, level with the gate
        for (int out = 1; out <= LENGTH; out++) {
            if (out > 1) height += Integer.signum(ground[out] - height);
            if (ground[out] - height > DEEPEST_CUT) return new int[0];
            steps[out - 1] = height;
            if (height == ground[out] && Math.abs(ground[out + 1] - height) <= 1) return java.util.Arrays.copyOf(steps, out);
        }
        return new int[0];
    }

    private static boolean walkable(int[] ground) {
        int from = 0;
        for (int out = 1; out <= LOOK; out++) {
            if (Math.abs(ground[out] - from) > 1) return false;
            from = ground[out];
        }
        return true;
    }
}
