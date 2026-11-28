package com.mikiya.shabu.game;

/** Tunable constants of the Shabu Rush game loop (all durations in ticks unless noted). */
public final class GameTuning {
    public static final int DURATION_TICKS = 24000;
    public static final int COUNTDOWN_TICKS = 60;

    /** Chance a customer arrives lost. */
    public static final double LOST_CHANCE = 0.25;
    public static final int MIN_GROUP_SIZE = 4;

    /** Delay between two group arrivals (global stagger). */
    public static final int GROUP_STAGGER_MIN = 60;
    public static final int GROUP_STAGGER_MAX = 120;
    /** Delay after a table became clean before the next group may be queued for it. */
    public static final int REARRIVAL_MIN = 100;
    public static final int REARRIVAL_MAX = 300;

    public static final int STAY_TICKS = 4800;
    /** If someone of the group is still not seated this long after spawning, the stay timer starts anyway. */
    public static final int SEAT_FALLBACK_TICKS = 1200;
    public static final float NEVER_SEATED_PENALTY = 0.5F;
    public static final int FAST_SEATING_TICKS = 600;

    public static final int FIRST_ORDER_MIN = 100;
    public static final int FIRST_ORDER_MAX = 300;
    public static final int ORDER_INTERVAL_MIN = 500;
    public static final int ORDER_INTERVAL_MAX = 1000;
    public static final int ORDER_MAX_ITEMS = 3;
    public static final int MAX_OUTSTANDING_UNITS = 6;
    public static final int ON_TIME_TICKS = 1200;

    public static final int ERRAND_INTERVAL_MIN = 400;
    public static final int ERRAND_INTERVAL_MAX = 800;
    public static final double ERRAND_CHANCE = 0.30;
    public static final int BAR_CONSUME = 10;
    public static final int BAR_LOW_WARNING = 20;
    public static final int BAR_WARNING_COOLDOWN = 600;

    public static final float MENU_CORRECT = 0.1F;
    public static final float MENU_WRONG = -0.2F;
    public static final float DELIVERY_ON_TIME = 0.05F;
    public static final float DELIVERY_LATE = -0.1F;
    public static final float UPSET_HIT = -0.15F;
    public static final float EMPTY_BAR = -0.1F;
    public static final float FAST_SEATING = 0.05F;
    public static final float MESS_PER_SECOND = -0.01F;
    public static final double MESS_RADIUS = 10.0;

    public static final int DIRTY_DISHES_MIN = 2;
    public static final int DIRTY_DISHES_MAX = 4;
    public static final int FORCE_DISCARD_AFTER_LEAVE = 1800;
    /** Seconds a group member's entity may be missing (in a loaded area) before it is dropped from its group. */
    public static final int MEMBER_MISSING_SECONDS = 15;

    private GameTuning() {
    }
}
