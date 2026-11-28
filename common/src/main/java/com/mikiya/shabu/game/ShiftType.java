package com.mikiya.shabu.game;

/** Difficulty presets chosen at the Time Clock (DESIGN.md 13.3). All values are plain data. */
public enum ShiftType {
    LUNCH("Lunch", 0x7EC850, 160, 280, 1.5, false, false, 0, 0, 0.75),
    DINNER_RUSH("Dinner Rush", 0xFFB030, 100, 200, 1.0, true, false, 1, 2, 1.0),
    WEEKEND_MADNESS("Weekend Madness", 0xE04040, 60, 120, 0.7, true, true, 2, 4, 1.3);

    public static final ShiftType DEFAULT = DINNER_RUSH;

    public final String displayName;
    public final int color;
    /** Ticks between group arrivals at the host stand (random in [min, max]). */
    public final int arrivalMinTicks;
    public final int arrivalMaxTicks;
    /** Multiplies every ticket / queue patience. */
    public final double patienceMultiplier;
    /** Whether rush waves happen. */
    public final boolean rushWaves;
    /** Whether VIP, birthday, inspector and spill storm events can happen. */
    public final boolean specialEvents;
    public final int rushWaveMin;
    public final int rushWaveMax;
    /** Multiplies the star tip thresholds. */
    public final double starThresholdMultiplier;

    ShiftType(String displayName, int color, int arrivalMinTicks, int arrivalMaxTicks, double patienceMultiplier,
              boolean rushWaves, boolean specialEvents, int rushWaveMin, int rushWaveMax, double starThresholdMultiplier) {
        this.displayName = displayName;
        this.color = color;
        this.arrivalMinTicks = arrivalMinTicks;
        this.arrivalMaxTicks = arrivalMaxTicks;
        this.patienceMultiplier = patienceMultiplier;
        this.rushWaves = rushWaves;
        this.specialEvents = specialEvents;
        this.rushWaveMin = rushWaveMin;
        this.rushWaveMax = rushWaveMax;
        this.starThresholdMultiplier = starThresholdMultiplier;
    }

    public static ShiftType byOrdinal(int ordinal) {
        ShiftType[] v = values();
        return ordinal >= 0 && ordinal < v.length ? v[ordinal] : DEFAULT;
    }

    public ShiftType next() {
        return values()[(ordinal() + 1) % values().length];
    }
}
