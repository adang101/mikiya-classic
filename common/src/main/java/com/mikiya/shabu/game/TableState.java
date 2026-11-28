package com.mikiya.shabu.game;

public enum TableState {
    /** Clean and empty, waiting for the next group. */
    CLEAN,
    /** A group is on its way / seated. */
    OCCUPIED,
    /** Group left; dirty dishes must be cleared. */
    DIRTY
}
