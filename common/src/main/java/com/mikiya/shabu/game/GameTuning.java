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
    /**
     * Satisfaction lost per second per uncleaned mess within {@link #MESS_RADIUS} of a seated table. It was -0.01 in
     * v1, which makes a full 4 minute stay worth nothing as soon as a few spills stand around (v2 calibration, see
     * DESIGN 14); it is capped per group by {@link #MESS_PENALTY_CAP}.
     */
    public static final float MESS_PER_SECOND = -0.0025F;
    /** A group never loses more than this much satisfaction to messes (negative). */
    public static final float MESS_PENALTY_CAP = -0.6F;
    public static final double MESS_RADIUS = 10.0;

    public static final int DIRTY_DISHES_MIN = 2;
    public static final int DIRTY_DISHES_MAX = 4;
    public static final int FORCE_DISCARD_AFTER_LEAVE = 1800;
    /** Seconds a group member's entity may be missing (in a loaded area) before it is dropped from its group. */
    public static final int MEMBER_MISSING_SECONDS = 15;

    // ---------------------------------------------------------------- v2 front of house

    /** Max groups waiting at the host stand (also capped by the number of queue slots of the layout). */
    public static final int QUEUE_MAX_GROUPS = 6;
    /** How long a queued group waits for a table before it walks out. */
    public static final int QUEUE_PATIENCE_TICKS = 2400;
    /** Arrival spacing while there are more free tables than queued groups / otherwise. */
    public static final int ARRIVAL_FAST_MIN = 60;
    public static final int ARRIVAL_FAST_MAX = 120;
    public static final int ARRIVAL_SLOW_MIN = 300;
    public static final int ARRIVAL_SLOW_MAX = 500;
    /** Seated within this long after arriving at the queue: satisfaction bonus. */
    public static final int HOST_FAST_TICKS = 600;
    public static final float HOST_FAST_BONUS = 0.05F;
    /** Waited longer than this fraction of the queue patience: satisfaction penalty. */
    public static final float HOST_SLOW_FRACTION = 0.75F;
    public static final float HOST_SLOW_PENALTY = -0.1F;

    /** Patience of the "take the order" / "ring it in" / "clean the table" tickets. */
    public static final int ORDER_PATIENCE_TICKS = 1500;
    public static final int RING_IN_PATIENCE_TICKS = 900;
    public static final int CLEAN_PATIENCE_TICKS = 1800;
    public static final float ORDER_LATE_PENALTY = -0.1F;
    public static final float RING_IN_LATE_PENALTY = -0.1F;

    /** Kitchen: clean plates at start = PLATES_PER_TABLE x tables. */
    public static final int PLATES_PER_TABLE = 6;
    /** Dishes the NPC kitchen can cook at the same time. */
    public static final int KITCHEN_PARALLEL = 4;
    public static final int COOK_TICKS_PORK = 70;
    public static final int COOK_TICKS_CHICKEN = 70;
    public static final int COOK_TICKS_BUNS = 90;
    public static final int COOK_TICKS_BEEF = 100;
    public static final int COOK_TICKS_SEAFOOD = 120;
    public static final int COOK_TICKS_SUSHI = 140;
    public static final int COOK_TICKS_CAKE = 400;
    /** Washing a returned dirty plate stack. */
    public static final int WASH_TICKS = 300;
    /** Minimum plates a dirty plate stack returns (the table's used plates are shared out over its stacks). */
    public static final int MIN_PLATES_PER_STACK = 1;
    public static final int NO_PLATES_MESSAGE_INTERVAL = 200;

    /** Carry limits: service items (plated dishes + dirty plate stacks) per player. */
    public static final int CARRY_LIMIT = 2;
    public static final int CARRY_LIMIT_TRAY = 4;
    /** Movement speed modifier (multiply total) while a serving tray is in the offhand. */
    public static final double TRAY_SPEED_MODIFIER = -0.10;
    /** A service item lying on the floor this long breaks (becomes a spill, the dish is lost). */
    public static final int DROPPED_DISH_BREAK_TICKS = 200;

    private GameTuning() {
    }
}
