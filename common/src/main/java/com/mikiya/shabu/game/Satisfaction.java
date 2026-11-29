package com.mikiya.shabu.game;

import net.minecraft.util.Mth;

/** Satisfaction accumulator (starts at 1.0). */
public class Satisfaction {
    private float value = 1.0F;

    public void add(float delta) {
        value += delta;
    }

    public float get() {
        return value;
    }

    /** Tip multiplier, clamped to [0, 1.5]. */
    public float tipMultiplier() {
        return Mth.clamp(value, 0.0F, 1.5F);
    }
}
