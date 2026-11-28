package com.mikiya.shabu.game;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** A group of 4-6 customers assigned to one table. */
public class CustomerGroup {
    public static final int STAY_TICKS = GameTuning.STAY_TICKS;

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
    private final Set<UUID> seated = new HashSet<>();
    private final Set<UUID> servers = new LinkedHashSet<>();
    private final Map<UUID, Long> nextErrandAt = new HashMap<>();
    private long spawnedAtTick;
    private long nextOrderAt = Long.MAX_VALUE;
    private long leftAtTick = -1;
    private boolean seatingBonusGiven;
    private boolean neverSeatedPenalty;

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

    /** Members currently (or previously, for this visit) seated at least once. */
    public Set<UUID> seated() {
        return seated;
    }

    /** Players that took the order, delivered food or ushered a member; they split the tip. */
    public Set<UUID> servers() {
        return servers;
    }

    public Map<UUID, Long> nextErrandAt() {
        return nextErrandAt;
    }

    public long spawnedAtTick() {
        return spawnedAtTick;
    }

    public void setSpawnedAtTick(long tick) {
        this.spawnedAtTick = tick;
    }

    public long nextOrderAt() {
        return nextOrderAt;
    }

    public void setNextOrderAt(long tick) {
        this.nextOrderAt = tick;
    }

    public long leftAtTick() {
        return leftAtTick;
    }

    public void setLeftAtTick(long tick) {
        this.leftAtTick = tick;
    }

    public boolean seatingBonusGiven() {
        return seatingBonusGiven;
    }

    public void setSeatingBonusGiven(boolean given) {
        this.seatingBonusGiven = given;
    }

    public boolean neverSeatedPenalty() {
        return neverSeatedPenalty;
    }

    public void setNeverSeatedPenalty(boolean applied) {
        this.neverSeatedPenalty = applied;
    }

    public int outstandingUnits() {
        int n = 0;
        for (Order o : orders) {
            n += o.remaining();
        }
        return n;
    }
}
