package com.mikiya.shabu.entity;

/** Lifecycle state of a {@link CustomerVillager}. */
public enum CustomerState {
    ARRIVING, WALKING_TO_TABLE, LOST_WANDERING, ESCORTED, SEATED, ON_ERRAND, RETURNING, LEAVING,
    /** Waiting in the host stand queue (v2); appended last so saved ordinals stay valid. */
    QUEUED
}
