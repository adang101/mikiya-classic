package com.mikiya.shabu.entity;

/** Tunable constants of customer behaviour. */
public final class CustomerTuning {
    /** Chance a customer drops a mess during an errand walk (times messChanceMultiplier). */
    public static final double SPILL_CHANCE = 0.35;
    /** Multiplier applied to mess chances for upset customers. */
    public static final double UPSET_MULTIPLIER = 2.0;
    /** Probability that a dropped mess is a slippery spill (otherwise an obstacle). */
    public static final double SPILL_FRACTION = 0.70;
    /** Extra one-time chance (per spill per villager) of making a new spill when walking over one. */
    public static final double SPILL_STEP_CHANCE = 0.25;
    /** Distance (blocks) from the entrance within which no mess is dropped. */
    public static final double ENTRANCE_CLEAR_RADIUS = 3.0;
    public static final int ERRAND_WAIT_MIN_TICKS = 60;
    public static final int ERRAND_WAIT_MAX_TICKS = 120;
    public static final int LEAVE_TIMEOUT_TICKS = 1200;
    public static final int STUCK_TELEPORT_TICKS = 200;
    public static final double SEAT_ARRIVE_DISTANCE = 1.5;
    public static final double ESCORT_FOLLOW_DISTANCE = 2.0;
    public static final double ESCORT_TELEPORT_DISTANCE = 16.0;
    public static final int ESCORT_STUCK_TELEPORT_TICKS = 100;
    public static final double USHER_SEARCH_RADIUS = 24.0;

    private CustomerTuning() {
    }
}
