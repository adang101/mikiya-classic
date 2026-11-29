package com.mikiya.shabu.game;

public enum TableState {
    /** Clean and empty, waiting for the next group. */
    CLEAN,
    /** A group was assigned and is about to spawn. */
    WAITING_FOR_GROUP,
    /** The group has spawned and is walking in / being ushered; nobody is seated yet. */
    SEATING,
    /** At least one member is seated, waiting for a player to take the order. */
    READY_TO_ORDER,
    /** Order taken, the group is eating. */
    DINING,
    /** Group left; dirty dishes must be cleared. */
    DIRTY
}
