package com.mikiya.shabu.game;

/**
 * End-of-shift star rating (DESIGN.md 13.2). Formula:
 * <pre>
 * base       = tipsPerTable(shift) * tables * (1 + 0.15 * (players - 1)) * shift.starThresholdMultiplier
 * thresholds = { 25%, 50%, 80%, 110% } of base   (1 star, 2 stars, 3 stars, hidden 4th star)
 * stars      = number of thresholds reached by totalTips (0..4)
 * </pre>
 * tipsPerTable is calibrated with the self-test bot (25 tables, full 20 minute shifts: Lunch 536,
 * Dinner Rush 738, Weekend Madness 860 tips per table, combo mostly x4, divided by 0.95) so a perfect bot lands on 3
 * stars; the shift multiplier is 1.0 (difficulty is already in tipsPerTable). Pure logic.
 */
public final class StarRating {
    public static final double[] FRACTIONS = {0.25, 0.50, 0.80, 1.10};

    private StarRating() {
    }

    public static double tipsPerTable(ShiftType shift) {
        return switch (shift) {
            case LUNCH -> 565;
            case DINNER_RUSH -> 780;
            case WEEKEND_MADNESS -> 900;
        };
    }

    public static double playersFactor(int players) {
        return 1.0 + 0.15 * (Math.max(1, players) - 1);
    }

    public static double base(int tables, int players, ShiftType shift) {
        return tipsPerTable(shift) * Math.max(1, tables) * playersFactor(players) * shift.starThresholdMultiplier;
    }

    /** Tip totals needed for 1, 2, 3 and (hidden) 4 stars. */
    public static int[] thresholds(int tables, int players, ShiftType shift) {
        double base = base(tables, players, shift);
        int[] t = new int[4];
        for (int i = 0; i < 4; i++) {
            t[i] = (int) Math.round(base * FRACTIONS[i]);
        }
        return t;
    }

    /** First three thresholds only (the visible stars). */
    public static int[] visibleThresholds(int tables, int players, ShiftType shift) {
        int[] t = thresholds(tables, players, shift);
        return new int[] {t[0], t[1], t[2]};
    }

    public static int stars(int totalTips, int tables, int players, ShiftType shift) {
        int[] t = thresholds(tables, players, shift);
        int s = 0;
        for (int i = 0; i < 4; i++) {
            if (totalTips >= t[i]) s = i + 1;
        }
        return s;
    }

    public static void main(String[] args) {
        ShiftType s = ShiftType.DINNER_RUSH;
        int[] t = thresholds(4, 2, s);
        if (stars(0, 4, 2, s) != 0) throw new AssertionError("0");
        if (stars(t[0], 4, 2, s) != 1) throw new AssertionError("1");
        if (stars(t[2], 4, 2, s) != 3) throw new AssertionError("3");
        if (stars(t[3] + 1, 4, 2, s) != 4) throw new AssertionError("4");
        System.out.println("StarRating OK " + java.util.Arrays.toString(t));
    }
}
