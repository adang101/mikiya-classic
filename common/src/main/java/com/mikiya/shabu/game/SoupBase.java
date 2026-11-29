package com.mikiya.shabu.game;

public enum SoupBase {
    SUKIYAKI("Sukiyaki"),
    HOUSE("House"),
    SPICY_MISO("Spicy Miso"),
    TOM_YUM("Tom Yum"),
    TOMATO("Tomato");

    private final String displayName;

    SoupBase(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
