package com.mikiya.shabu.game;

public enum MenuTier {
    SILVER("Silver", 10),
    GOLD("Gold", 15),
    DIAMOND("Diamond", 25);

    private final String displayName;
    private final int baseTip;

    MenuTier(String displayName, int baseTip) {
        this.displayName = displayName;
        this.baseTip = baseTip;
    }

    public String displayName() {
        return displayName;
    }

    public int baseTip() {
        return baseTip;
    }
}
