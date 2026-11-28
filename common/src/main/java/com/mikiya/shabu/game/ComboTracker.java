package com.mikiya.shabu.game;

/**
 * Overcooked-style tip combo: every {@link #STEP} consecutive on-time deliveries raise the multiplier
 * by one (x1..x4). A late/expired ticket, walk-out or upset hit calls {@link #reset()}.
 * Pure logic, no Minecraft dependencies.
 */
public final class ComboTracker {
    public static final int STEP = 3;
    public static final int MAX_MULTIPLIER = 4;

    private int streak;

    /** Registers an on-time delivery; returns the multiplier after it. */
    public int onTime() {
        streak++;
        return multiplier();
    }

    public void reset() {
        streak = 0;
    }

    /** Consecutive on-time deliveries. */
    public int streak() {
        return streak;
    }

    public int multiplier() {
        return Math.min(MAX_MULTIPLIER, 1 + streak / STEP);
    }

    /** Progress inside the current multiplier step, 0..STEP (full at max). */
    public int pips() {
        return multiplier() >= MAX_MULTIPLIER ? STEP : streak % STEP;
    }

    public static void main(String[] args) {
        ComboTracker c = new ComboTracker();
        check(c.multiplier() == 1, "start x1");
        c.onTime();
        c.onTime();
        check(c.multiplier() == 1, "2 -> x1");
        c.onTime();
        check(c.multiplier() == 2, "3 -> x2");
        for (int i = 0; i < 6; i++) c.onTime();
        check(c.multiplier() == 4, "9 -> x4");
        for (int i = 0; i < 20; i++) c.onTime();
        check(c.multiplier() == 4, "capped");
        c.reset();
        check(c.multiplier() == 1 && c.streak() == 0, "reset");
        System.out.println("ComboTracker OK");
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
