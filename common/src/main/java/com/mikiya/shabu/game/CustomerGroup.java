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
    private int tableNumber;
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

    /** 0 while the group is still waiting at the host stand. */
    public int tableNumber() {
        return tableNumber;
    }

    public void setTableNumber(int tableNumber) {
        this.tableNumber = tableNumber;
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

    // ---------------------------------------------------------------- v2: queue / ordering pipeline

    private float messPenalty;
    private long queuedAtTick;
    private int queuePatienceTicks = GameTuning.QUEUE_PATIENCE_TICKS;
    private boolean vip;
    @Nullable
    private UUID host;
    private long readyToOrderAtTick = -1;
    private long orderTakenAtTick = -1;
    private boolean rungIn;
    private boolean orderLatePenalized;
    private boolean ringInLatePenalized;

    /** Satisfaction already lost to messes (negative, bounded by GameTuning.MESS_PENALTY_CAP). */
    public float messPenalty() {
        return messPenalty;
    }

    public void addMessPenalty(float delta) {
        messPenalty += delta;
    }

    /** Tick the group joined the host queue. */
    public long queuedAtTick() {
        return queuedAtTick;
    }

    public void setQueuedAtTick(long tick) {
        this.queuedAtTick = tick;
    }

    public int queuePatienceTicks() {
        return queuePatienceTicks;
    }

    public void setQueuePatienceTicks(int ticks) {
        this.queuePatienceTicks = ticks;
    }

    /** VIP groups (set by the event system) get a gold name tag, short patience and a 2x tip. */
    public boolean isVip() {
        return vip;
    }

    public void setVip(boolean vip) {
        this.vip = vip;
    }

    /** The player that seated this group at the host stand (null for self-test / unseated). */
    @Nullable
    public UUID host() {
        return host;
    }

    public void setHost(@Nullable UUID host) {
        this.host = host;
    }

    /** Tick the first member sat down (the "take the order" ticket starts then); -1 before. */
    public long readyToOrderAtTick() {
        return readyToOrderAtTick;
    }

    public void setReadyToOrderAtTick(long tick) {
        this.readyToOrderAtTick = tick;
    }

    /** Tick the tier/soup order was confirmed (the "ring it in" ticket starts then); -1 before. */
    public long orderTakenAtTick() {
        return orderTakenAtTick;
    }

    public void setOrderTakenAtTick(long tick) {
        this.orderTakenAtTick = tick;
    }

    /** True once the order slip was used on a POS terminal: only then does the group request food. */
    public boolean isRungIn() {
        return rungIn;
    }

    public void setRungIn(boolean rungIn) {
        this.rungIn = rungIn;
    }

    public boolean orderLatePenalized() {
        return orderLatePenalized;
    }

    public void setOrderLatePenalized(boolean value) {
        this.orderLatePenalized = value;
    }

    public boolean ringInLatePenalized() {
        return ringInLatePenalized;
    }

    public void setRingInLatePenalized(boolean value) {
        this.ringInLatePenalized = value;
    }

    public int outstandingUnits() {
        int n = 0;
        for (Order o : orders) {
            n += o.remaining();
        }
        return n;
    }
}
