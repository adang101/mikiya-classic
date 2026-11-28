package com.mikiya.shabu.game;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** A group of 4-6 customers assigned to one table. */
public class CustomerGroup {
    public static final int STAY_TICKS = 4800;

    private final UUID id = UUID.randomUUID();
    private final int tableNumber;
    private final List<UUID> members = new ArrayList<>();
    private final MenuTier desiredTier;
    private final SoupBase desiredSoup;
    @Nullable
    private MenuTier chosenTier;
    @Nullable
    private SoupBase chosenSoup;
    private long seatedAtTick = -1;
    private final Satisfaction satisfaction = new Satisfaction();
    private final List<Order> orders = new ArrayList<>();

    public CustomerGroup(int tableNumber, MenuTier desiredTier, SoupBase desiredSoup) {
        this.tableNumber = tableNumber;
        this.desiredTier = desiredTier;
        this.desiredSoup = desiredSoup;
    }

    public UUID id() {
        return id;
    }

    public int tableNumber() {
        return tableNumber;
    }

    public List<UUID> members() {
        return members;
    }

    public MenuTier desiredTier() {
        return desiredTier;
    }

    public SoupBase desiredSoup() {
        return desiredSoup;
    }

    @Nullable
    public MenuTier chosenTier() {
        return chosenTier;
    }

    @Nullable
    public SoupBase chosenSoup() {
        return chosenSoup;
    }

    public void choose(MenuTier tier, SoupBase soup) {
        this.chosenTier = tier;
        this.chosenSoup = soup;
    }

    public boolean hasOrdered() {
        return chosenTier != null && chosenSoup != null;
    }

    public long seatedAtTick() {
        return seatedAtTick;
    }

    public void setSeatedAtTick(long tick) {
        this.seatedAtTick = tick;
    }

    public Satisfaction satisfaction() {
        return satisfaction;
    }

    public List<Order> orders() {
        return orders;
    }
}
