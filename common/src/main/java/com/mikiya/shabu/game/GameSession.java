package com.mikiya.shabu.game;

import com.mikiya.shabu.block.BarBlock;
import com.mikiya.shabu.block.DirtyDishesBlock;
import com.mikiya.shabu.block.MessBlock;
import com.mikiya.shabu.block.entity.BarBlockEntity;
import com.mikiya.shabu.block.entity.CounterBlockEntity;
import com.mikiya.shabu.block.entity.HotPotBlockEntity;
import com.mikiya.shabu.item.ServiceItems;
import com.mikiya.shabu.menu.HostStandMenu;
import com.mikiya.shabu.entity.ChefVillager;
import com.mikiya.shabu.entity.CustomerVillager;
import com.mikiya.shabu.entity.ErrandType;
import com.mikiya.shabu.menu.MenuSelectMenu;
import com.mikiya.shabu.net.ShabuNetwork;
import com.mikiya.shabu.net.ShiftStatusData;
import com.mikiya.shabu.registry.ModBlocks;
import com.mikiya.shabu.structure.RestaurantLabels;
import com.mikiya.shabu.structure.RestaurantLayout;
import com.mikiya.shabu.structure.TableInfo;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** One 20-minute Shabu Rush game: owns the tables, groups, stats and scoreboard. */
public class GameSession {
    public static final int DURATION_TICKS = GameTuning.DURATION_TICKS;
    public static final String OBJECTIVE = "mikiya_tips";
    private static final Logger LOGGER = LoggerFactory.getLogger("mikiya/game");

    private final MinecraftServer server;
    private final RestaurantLayout layout;
    private final Set<UUID> participants = new LinkedHashSet<>();
    private final Leaderboard leaderboard = new Leaderboard();
    private final RandomSource random = RandomSource.create();
    private final List<TableRuntime> tables = new ArrayList<>();
    private final Map<UUID, CustomerGroup> groupsById = new HashMap<>();
    private final List<CustomerGroup> groups = new ArrayList<>();
    private final Map<UUID, Long> villagerSpawnTick = new HashMap<>();
    private final Map<BlockPos, Long> messes = new LinkedHashMap<>();
    private final Map<BlockPos, Long> barWarnings = new HashMap<>();
    private final ShiftType shift;
    private final ComboTracker combo = new ComboTracker();
    private final ShiftEvents events;
    private final List<UUID> chefs = new ArrayList<>();
    private int maxComboMultiplier = 1;
    private int maxComboStreak;
    private int combosLost;
    /** Tips earned before the combo multiplier / VIP bonus (calibration data for the star rating). */
    private int baseTips;
    private int bonusTips;
    private int stars = -1;
    private final Map<Integer, Ticket> urgentByTable = new HashMap<>();
    private final Set<Integer> passTables = new HashSet<>();
    private int hudSignature;

    private final HostQueue hostQueue;
    private final KitchenRuntime kitchen;
    /** Arrival rate multiplier (shifts scale this: above 1 groups arrive faster). */
    private double arrivalRateScale = 1.0;
    private int groupsQueued;
    private int groupsSeatedByHost;
    private int groupsWalkedOut;
    private int slipsRungIn;
    private int deliveries;
    private int platesBussed;
    private int platesLost;
    private int dishesLost;

    private final int durationTicks;
    private final int stayTicks;
    /** Non-null only in the developer self-test mode (see {@link SelfTest}); all hooks are guarded by it. */
    @Nullable
    private SelfTest debug;
    private final List<PendingBreak> pendingBreaks = new ArrayList<>();
    private final Map<UUID, Integer> missingSeconds = new HashMap<>();
    private final Set<UUID> vanished = new HashSet<>();
    private int errorCount;

    private record PendingBreak(BlockPos pos, @Nullable UUID player, boolean tracked, boolean credit,
                                int dishTable, int dishPlates) {
    }

    private int countdown = GameTuning.COUNTDOWN_TICKS;
    private int ticksElapsed;
    private long nextGlobalSpawn;
    private boolean finished;
    private boolean endedEarly;
    private int totalTips;
    private int tablesServedCount;
    private int missedTables;
    @Nullable
    private Objective objective;
    @Nullable
    private Objective previousSidebar;
    private final List<Component> lastResults = new ArrayList<>();

    public GameSession(MinecraftServer server, RestaurantLayout layout, List<ServerPlayer> players) {
        this(server, layout, players, GameTuning.DURATION_TICKS, ShiftType.DEFAULT);
    }

    /** @param durationTicks game length; stay time is scaled proportionally when it differs from the default */
    public GameSession(MinecraftServer server, RestaurantLayout layout, List<ServerPlayer> players,
                       int durationTicks, ShiftType shift) {
        this.server = server;
        this.shift = shift;
        this.arrivalRateScale = shift.arrivalScale();
        this.layout = layout;
        this.durationTicks = durationTicks;
        this.stayTicks = durationTicks == GameTuning.DURATION_TICKS ? GameTuning.STAY_TICKS
                : Math.max(400, (int) ((long) GameTuning.STAY_TICKS * durationTicks / GameTuning.DURATION_TICKS));
        for (ServerPlayer p : players) {
            participants.add(p.getUUID());
            leaderboard.setName(p.getUUID(), p.getGameProfile().getName());
        }
        for (TableInfo info : layout.tables()) {
            tables.add(new TableRuntime(info));
        }
        this.hostQueue = new HostQueue(layout);
        this.kitchen = new KitchenRuntime(this, layout, tables.size());
        this.events = new ShiftEvents(this, shift, durationTicks);
        setupScoreboard();
        syncPlayers();
        spawnChefs();
    }

    // ------------------------------------------------------------------ simple accessors

    /** Attaches the developer self-test driver (selftest command only). */
    void enableDebug(SelfTest selfTest) {
        this.debug = selfTest;
        for (TableRuntime t : tables) {
            t.setStateListener(selfTest::onTableState);
        }
    }

    @Nullable
    SelfTest debug() {
        return debug;
    }

    public RestaurantLayout layout() {
        return layout;
    }

    public ShiftType shift() {
        return shift;
    }

    public ComboTracker combo() {
        return combo;
    }

    public ShiftEvents events() {
        return events;
    }

    public RandomSource random() {
        return random;
    }

    /** A base patience scaled by the shift (Lunch is relaxed, Weekend Madness is short). */
    public int patience(int baseTicks) {
        return Math.max(20, (int) Math.round(baseTicks * shift.patienceMultiplier));
    }

    public int maxComboMultiplier() {
        return maxComboMultiplier;
    }

    public int maxComboStreak() {
        return maxComboStreak;
    }

    public int combosLost() {
        return combosLost;
    }

    public int baseTips() {
        return baseTips;
    }

    public int bonusTips() {
        return bonusTips;
    }

    /** Star rating computed at the end of the game, -1 before. */
    public int stars() {
        return stars;
    }

    public int participantCount() {
        return Math.max(1, participants.size());
    }

    public List<UUID> chefIds() {
        return chefs;
    }

    public int stayTicks() {
        return stayTicks;
    }

    /** Called by the manager when an exception escaped the session tick. */
    void noteException(RuntimeException e) {
        errorCount++;
        if (debug != null) {
            debug.noteException(e);
        }
        if (errorCount <= 5 || errorCount % 200 == 0) {
            LOGGER.error("Exception in Shabu Rush session tick (#{})", errorCount, e);
        }
    }

    public ServerLevel level() {
        return server.overworld();
    }

    public int ticksElapsed() {
        return ticksElapsed;
    }

    public int ticksRemaining() {
        return Math.max(0, durationTicks - ticksElapsed);
    }

    public boolean isCountdown() {
        return countdown > 0;
    }

    public boolean isFinished() {
        return finished;
    }

    public boolean endedEarly() {
        return endedEarly;
    }

    public Set<UUID> participants() {
        return participants;
    }

    public boolean isParticipant(UUID id) {
        return participants.contains(id);
    }

    public Leaderboard leaderboard() {
        return leaderboard;
    }

    public List<CustomerGroup> groups() {
        return groups;
    }

    public List<TableRuntime> tables() {
        return tables;
    }

    /** Tracked mess blocks (spills, obstacles) with their creation tick. */
    Map<BlockPos, Long> messes() {
        return messes;
    }

    public int totalTips() {
        return totalTips;
    }

    public int tablesServedCount() {
        return tablesServedCount;
    }

    public int missedTables() {
        return missedTables;
    }

    public List<Component> lastResults() {
        return lastResults;
    }

    public boolean knowsGroup(UUID groupId) {
        return groupsById.containsKey(groupId);
    }

    @Nullable
    public CustomerGroup group(UUID groupId) {
        return groupsById.get(groupId);
    }

    @Nullable
    public TableRuntime table(int number) {
        for (TableRuntime t : tables) {
            if (t.number() == number) {
                return t;
            }
        }
        return null;
    }

    @Nullable
    public TableRuntime tableAt(BlockPos pos) {
        for (TableRuntime t : tables) {
            if (t.info().tablePositions().contains(pos) || pos.equals(t.info().potPos())) {
                return t;
            }
        }
        return null;
    }

    @Nullable
    public TableRuntime tableOfGroup(UUID groupId) {
        CustomerGroup g = groupsById.get(groupId);
        return g == null ? null : table(g.tableNumber());
    }

    public List<ServerPlayer> onlineParticipants() {
        List<ServerPlayer> list = new ArrayList<>();
        for (UUID id : participants) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) {
                list.add(p);
            }
        }
        return list;
    }

    public void broadcastActionbar(Component msg) {
        for (ServerPlayer p : onlineParticipants()) {
            p.displayClientMessage(msg, true);
        }
    }

    // ------------------------------------------------------------------ main tick

    public void tick() {
        if (finished) {
            return;
        }
        processPendingBreaks();
        if (countdown > 0) {
            tickCountdown();
            return;
        }
        ticksElapsed++;
        long now = ticksElapsed;
        spawnGroups(now);
        kitchen.tick(now);
        events.tick(now);
        for (TableRuntime t : tables) {
            try {
                tickTable(t, now);
            } catch (RuntimeException e) {
                noteException(e);
            }
        }
        if (debug != null) {
            debug.tick(this, now);
        }
        if (ticksElapsed % 5 == 0) {
            refreshTicketCache(now);
            sendHud(now, false);
        }
        if (ticksElapsed % 20 == 0) {
            perSecond(now);
        }
        if (ticksElapsed % 100 == 0) {
            GameManager.discardStrayCustomers(level(),
                    v -> groupsById.containsKey(v.groupId()) && !vanished.contains(v.getUUID()));
            GameManager.discardStrayChefs(level(), chefs, events.inspectorId());
        }
        if (ticksElapsed >= durationTicks) {
            finish(false);
        }
    }

    private void tickCountdown() {
        if (countdown % 20 == 0) {
            int n = countdown / 20;
            title(Component.literal(String.valueOf(n)).withStyle(ChatFormatting.GOLD),
                    Component.literal("Shabu Rush starts soon..."), 0, 25, 5);
        }
        countdown--;
        if (countdown == 0) {
            title(Component.literal("GO!").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD),
                    Component.literal(shift.displayName + " - seat guests, take orders, serve food!"), 0, 30, 10);
            ShabuNetwork.sendTableMap(this);
        }
        if (countdown % 20 == 0) {
            syncPlayers();
        }
    }

    // ------------------------------------------------------------------ arrivals / host queue

    private void spawnGroups(long now) {
        if (now < nextGlobalSpawn || hostQueue.isFull()) {
            return;
        }
        if (spawnQueuedGroup(now)) {
            int clean = 0;
            for (TableRuntime t : tables) {
                if (t.state() == TableState.CLEAN) {
                    clean++;
                }
            }
            // plenty of free tables: groups pour in; the restaurant is full: they trickle in
            boolean fast = clean > hostQueue.size();
            int min = fast ? GameTuning.ARRIVAL_FAST_MIN : GameTuning.ARRIVAL_SLOW_MIN;
            int max = fast ? GameTuning.ARRIVAL_FAST_MAX : GameTuning.ARRIVAL_SLOW_MAX;
            nextGlobalSpawn = now + Math.max(1, (long) (between(min, max) / Math.max(0.1, arrivalRateScale)));
        }
    }

    /** Spawns a party at the entrance that walks to its queue slot at the host stand. */
    private boolean spawnQueuedGroup(long now) {
        return spawnQueuedGroup(now, false) != null;
    }

    /** @param vip a Diamond VIP party with short patience; @return the group or null if it could not be queued */
    @Nullable
    CustomerGroup spawnQueuedGroup(long now, boolean vip) {
        BlockPos entrance = layout.entrance();
        ServerLevel level = level();
        if (entrance == null || !level.hasChunkAt(entrance)) {
            return null;
        }
        int maxSeats = 4;
        for (TableRuntime t : tables) {
            maxSeats = Math.max(maxSeats, t.info().activeSeats());
        }
        int minSize = Math.min(GameTuning.MIN_GROUP_SIZE, maxSeats);
        int size = minSize + random.nextInt(maxSeats - minSize + 1);
        MenuTier tier = vip ? MenuTier.DIAMOND : pickTier();
        SoupBase soup = SoupBase.values()[random.nextInt(SoupBase.values().length)];
        CustomerGroup group = new CustomerGroup(0, tier, soup);
        group.setSpawnedAtTick(now);
        group.setVip(vip);
        group.setQueuePatienceTicks(patience(vip ? GameTuning.QUEUE_PATIENCE_TICKS / 2
                : GameTuning.QUEUE_PATIENCE_TICKS));
        HostQueue.Entry entry = hostQueue.add(group, now);
        if (entry == null) {
            return null;
        }
        groupsById.put(group.id(), group);
        groups.add(group);
        try {
            for (int i = 0; i < size; i++) {
                CustomerVillager v = CustomerVillager.spawn(level, spawnSpot(level, entrance), 0, group.id(), false);
                v.sendToQueue(hostQueue.memberSpot(entry, i));
                if (vip) {
                    v.setVip(true);
                }
                group.members().add(v.getUUID());
                villagerSpawnTick.put(v.getUUID(), now);
            }
        } catch (RuntimeException e) {
            noteException(e);
            for (UUID id : group.members()) {
                Entity m = level.getEntity(id);
                if (m != null) {
                    m.discard();
                }
                villagerSpawnTick.remove(id);
            }
            hostQueue.remove(group);
            groupsById.remove(group.id());
            groups.remove(group);
            return null;
        }
        groupsQueued++;
        if (debug != null) {
            debug.onGroupQueued(group, size);
        }
        return group;
    }

    /** The host queue (groups waiting for a table). */
    public HostQueue hostQueue() {
        return hostQueue;
    }

    /** The NPC kitchen (cook queue, clean plate pool, pass). */
    public KitchenRuntime kitchen() {
        return kitchen;
    }

    /** Arrival rate multiplier for shifts: 1.0 = normal, above 1 = groups arrive faster. */
    public void setArrivalRateScale(double scale) {
        this.arrivalRateScale = Math.max(0.1, scale);
    }

    public double arrivalRateScale() {
        return arrivalRateScale;
    }

    /** Spawns a party right now (rush hour); respects the queue capacity. @return the group or null */
    @Nullable
    public CustomerGroup spawnGroupNow() {
        if (hostQueue.isFull()) {
            return null;
        }
        return spawnQueuedGroup(ticksElapsed, false);
    }

    /** Spawns a VIP party (Diamond, gold name tag, half patience, 2x tip) right now. @return the group or null */
    @Nullable
    public CustomerGroup spawnVipGroupNow() {
        if (hostQueue.isFull()) {
            return null;
        }
        return spawnQueuedGroup(ticksElapsed, true);
    }

    /** Free (CLEAN) tables with at least {@code seats} seats, by table number. */
    List<TableRuntime> freeTablesFor(int seats) {
        List<TableRuntime> list = new ArrayList<>();
        for (TableRuntime t : tables) {
            if (t.state() == TableState.CLEAN && t.group() == null && t.info().activeSeats() >= seats) {
                list.add(t);
            }
        }
        list.sort(java.util.Comparator.comparingInt(TableRuntime::number));
        return list;
    }

    /** The data source of the host stand menu. */
    private final HostStandMenu.Host hostMenuSource = new HostStandMenu.Host() {
        @Override
        public List<HostStandMenu.GroupView> groups() {
            long now = ticksElapsed;
            List<HostStandMenu.GroupView> list = new ArrayList<>();
            for (HostQueue.Entry e : hostQueue.entries()) {
                CustomerGroup g = e.group();
                list.add(new HostStandMenu.GroupView(g.id(), g.members().size(), e.waited(now),
                        g.queuePatienceTicks(), g.isVip()));
            }
            return list;
        }

        @Override
        public List<HostStandMenu.TableView> tables(@Nullable UUID groupId) {
            HostQueue.Entry e = groupId == null ? null : hostQueue.find(groupId);
            int need = e == null ? 0 : e.group().members().size();
            List<HostStandMenu.TableView> list = new ArrayList<>();
            for (TableRuntime t : freeTablesFor(need)) {
                list.add(new HostStandMenu.TableView(t.number(), t.info().activeSeats()));
            }
            return list;
        }

        @Override
        @Nullable
        public String seat(ServerPlayer player, UUID groupId, int tableNumber) {
            return hostSeat(player, groupId, tableNumber);
        }
    };

    /** A player used / hit the host stand: opens the queue + table menu. */
    public void openHostMenu(ServerPlayer player) {
        if (finished) {
            return;
        }
        if (!participants.contains(player.getUUID())) {
            player.displayClientMessage(Component.literal("You are not part of this game.")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        if (countdown > 0) {
            return;
        }
        if (player.containerMenu == player.inventoryMenu) {
            HostStandMenu.open(player, hostMenuSource);
        }
    }

    /**
     * Seats a queued group at a clean table: its members leave the queue and walk to the table (each has the usual
     * chance to arrive lost). {@code player} is null only for the developer self-test.
     *
     * @return null on success, otherwise the reason
     */
    @Nullable
    String hostSeat(@Nullable ServerPlayer player, UUID groupId, int tableNumber) {
        if (finished || countdown > 0) {
            return "The game is not running.";
        }
        if (player != null && !participants.contains(player.getUUID())) {
            return "You are not part of this game.";
        }
        HostQueue.Entry entry = hostQueue.find(groupId);
        if (entry == null) {
            return "That group is no longer waiting.";
        }
        TableRuntime t = table(tableNumber);
        CustomerGroup g = entry.group();
        int size = g.members().size();
        if (t == null || t.state() != TableState.CLEAN || t.group() != null) {
            return "Table " + tableNumber + " is not free.";
        }
        if (t.info().activeSeats() < size || t.info().seatPositions().size() < size) {
            return "Table " + tableNumber + " is too small for " + size + " guests.";
        }
        long now = ticksElapsed;
        long waited = entry.waited(now);
        hostQueue.remove(g);
        g.setTableNumber(t.number());
        g.setSpawnedAtTick(now);
        t.setGroup(g);
        t.setPlatesUsed(0);
        t.setDirtyAtTick(-1);
        t.setState(TableState.SEATING);
        if (waited < GameTuning.HOST_FAST_TICKS) {
            g.satisfaction().add(GameTuning.HOST_FAST_BONUS);
        } else if (waited > g.queuePatienceTicks() * GameTuning.HOST_SLOW_FRACTION) {
            g.satisfaction().add(GameTuning.HOST_SLOW_PENALTY);
        }
        if (player != null) {
            g.setHost(player.getUUID());
            g.servers().add(player.getUUID());
            leaderboard.addTableSeated(player.getUUID(), waited / 20.0);
            player.displayClientMessage(Component.literal("Seating party of " + size + " at table " + t.number()
                    + " (waited " + String.format("%.0f", waited / 20.0) + "s)").withStyle(ChatFormatting.GREEN), true);
        }
        groupsSeatedByHost++;
        ServerLevel level = level();
        List<BlockPos> seats = new ArrayList<>(t.info().seatPositions());
        Collections.shuffle(seats, new java.util.Random(random.nextLong()));
        int lostCount = 0;
        int i = 0;
        for (UUID id : g.members()) {
            if (level.getEntity(id) instanceof CustomerVillager v && i < seats.size()) {
                boolean lost = random.nextDouble() < GameTuning.LOST_CHANCE;
                v.walkToTable(t.number(), seats.get(i++), lost);
                villagerSpawnTick.put(id, now);
                if (lost) {
                    lostCount++;
                }
            }
        }
        if (debug != null) {
            debug.onGroupSeatedByHost(t, g, size, lostCount, waited);
        }
        refreshLabel(t, now);
        return null;
    }

    /** Per-second queue upkeep: patience (walk-outs) and vanished members. */
    private void tickQueue(long now) {
        ServerLevel level = level();
        for (HostQueue.Entry e : new ArrayList<>(hostQueue.entries())) {
            CustomerGroup g = e.group();
            boolean unloaded = !g.members().isEmpty() && !level.hasChunkAt(hostQueue.memberSpot(e, 0));
            if (!unloaded) {
                for (UUID id : new ArrayList<>(g.members())) {
                    Entity ent = level.getEntity(id);
                    if (ent instanceof CustomerVillager && !ent.isRemoved()) {
                        missingSeconds.remove(id);
                    } else if (missingSeconds.merge(id, 1, Integer::sum) >= GameTuning.MEMBER_MISSING_SECONDS) {
                        missingSeconds.remove(id);
                        g.members().remove(id);
                        villagerSpawnTick.remove(id);
                        vanished.add(id);
                    }
                }
            }
            if (g.members().isEmpty()) {
                hostQueue.remove(g);
                groupsById.remove(g.id());
                groups.remove(g);
                continue;
            }
            if (e.waited(now) >= g.queuePatienceTicks()) {
                walkOut(e, now);
            }
        }
    }

    /** The group lost patience: it leaves without a table (a missed table, combo breaker). */
    private void walkOut(HostQueue.Entry e, long now) {
        CustomerGroup g = e.group();
        hostQueue.remove(g);
        ServerLevel level = level();
        for (UUID id : g.members()) {
            if (level.getEntity(id) instanceof CustomerVillager v) {
                v.leave();
                level.sendParticles(ParticleTypes.ANGRY_VILLAGER, v.getX(), v.getY() + 2.0, v.getZ(), 2, 0.3, 0.2,
                        0.3, 0.0);
            }
        }
        g.setLeftAtTick(now);
        leaving.add(g);
        groupsWalkedOut++;
        missedTables++;
        broadcastActionbar(Component.literal("A party of " + g.members().size() + " walked out of the queue!")
                .withStyle(ChatFormatting.RED));
        if (debug != null) {
            debug.onWalkOut(g);
        }
        onGroupWalkedOut(g);
    }

    /** Extension point for the shift system (combo reset...). Called after a queued group walked out. */
    void onGroupWalkedOut(CustomerGroup g) {
        breakCombo("A party walked out");
    }

    /** A late / expired ticket, walk-out or upset hit: the team combo is lost. */
    void breakCombo(String why) {
        int streak = combo.streak();
        combo.reset();
        if (streak > 0) {
            combosLost++;
            broadcastActionbar(Component.literal("Combo lost! (" + why + ")").withStyle(ChatFormatting.RED,
                    ChatFormatting.BOLD));
            for (ServerPlayer p : onlineParticipants()) {
                p.playNotifySound(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(),
                        net.minecraft.sounds.SoundSource.MASTER, 1.0F, 0.6F);
            }
            if (debug != null) {
                debug.onComboLost(why, streak);
            }
            sendHud(ticksElapsed, true);
        }
    }

    private void comboOnTime() {
        int before = combo.multiplier();
        int after = combo.onTime();
        maxComboStreak = Math.max(maxComboStreak, combo.streak());
        maxComboMultiplier = Math.max(maxComboMultiplier, after);
        if (after > before) {
            broadcastActionbar(Component.literal("Combo x" + after + "!").withStyle(ChatFormatting.GOLD,
                    ChatFormatting.BOLD));
            for (ServerPlayer p : onlineParticipants()) {
                p.playNotifySound(net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP,
                        net.minecraft.sounds.SoundSource.MASTER, 0.7F, 0.8F + 0.2F * after);
            }
        }
    }

    private BlockPos spawnSpot(ServerLevel level, BlockPos entrance) {
        for (int i = 0; i < 6; i++) {
            BlockPos p = entrance.offset(random.nextInt(3) - 1, 0, random.nextInt(3) - 1);
            if (level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                    && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) {
                return p;
            }
        }
        return entrance;
    }

    private MenuTier pickTier() {
        double r = random.nextDouble();
        return r < 0.4 ? MenuTier.SILVER : r < 0.8 ? MenuTier.GOLD : MenuTier.DIAMOND;
    }

    private int between(int min, int max) {
        return min + random.nextInt(max - min + 1);
    }

    // ------------------------------------------------------------------ per table

    private void tickTable(TableRuntime t, long now) {
        switch (t.state()) {
            case SEATING, READY_TO_ORDER, DINING -> tickGroup(t, now);
            case WAITING_FOR_GROUP -> {
                if (t.group() == null) {
                    t.setState(TableState.CLEAN);
                }
            }
            case DIRTY -> {
                if (t.checkDishes()) {
                    checkDishes(t, now);
                }
            }
            default -> {
            }
        }
    }

    private void tickGroup(TableRuntime t, long now) {
        CustomerGroup g = t.group();
        if (g == null) {
            t.setState(TableState.CLEAN);
            return;
        }
        if (g.seatedAtTick() < 0 && now - g.spawnedAtTick() >= GameTuning.SEAT_FALLBACK_TICKS) {
            g.setSeatedAtTick(now);
            g.satisfaction().add(-GameTuning.NEVER_SEATED_PENALTY);
            g.setNeverSeatedPenalty(true);
            if (debug != null) {
                debug.onSeatFallback(t, g, Math.max(0, g.members().size() - g.seated().size()));
            }
        }
        if (g.seatedAtTick() >= 0 && now >= g.seatedAtTick() + stayTicks) {
            leaveGroup(t, now);
            return;
        }
        if (t.state() == TableState.READY_TO_ORDER) {
            if (g.readyToOrderAtTick() < 0) {
                g.setReadyToOrderAtTick(now);
            }
            if (!g.orderLatePenalized() && now - g.readyToOrderAtTick() > patience(GameTuning.ORDER_PATIENCE_TICKS)) {
                g.setOrderLatePenalized(true);
                g.satisfaction().add(GameTuning.ORDER_LATE_PENALTY);
            }
        }
        if (t.state() == TableState.DINING) {
            tickDining(t, g, now);
        }
    }

    private void tickDining(TableRuntime t, CustomerGroup g, long now) {
        boolean changed = false;
        if (!g.isRungIn() && !g.ringInLatePenalized() && g.orderTakenAtTick() >= 0
                && now - g.orderTakenAtTick() > patience(GameTuning.RING_IN_PATIENCE_TICKS)) {
            g.setRingInLatePenalized(true);
            g.satisfaction().add(GameTuning.RING_IN_LATE_PENALTY);
        }
        if (g.isRungIn() && now >= g.nextOrderAt()) {
            if (g.outstandingUnits() < GameTuning.MAX_OUTSTANDING_UNITS) {
                createRequest(g, now);
                changed = true;
            }
            g.setNextOrderAt(now + between(GameTuning.ORDER_INTERVAL_MIN, GameTuning.ORDER_INTERVAL_MAX));
        }
        for (Order o : g.orders()) {
            if (!o.isFulfilled() && !o.lateApplied() && now - o.requestedAtTick() > patience(GameTuning.ON_TIME_TICKS)) {
                o.markLate();
                g.satisfaction().add(GameTuning.DELIVERY_LATE);
                breakCombo("Table " + t.number() + " waited too long");
                changed = true;
            }
        }
        tickErrands(g, now);
        if (now % 10 == 0) {
            steam(t);
        }
        if (changed) {
            refreshLabel(t, now);
        }
    }

    private void createRequest(CustomerGroup g, long now) {
        MenuTier tier = g.chosenTier() != null ? g.chosenTier() : g.desiredTier();
        List<Item> menu = FoodMenu.itemsFor(tier);
        int n = 1 + random.nextInt(GameTuning.ORDER_MAX_ITEMS);
        Map<Item, Integer> counts = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            counts.merge(menu.get(random.nextInt(menu.size())), 1, Integer::sum);
        }
        TableRuntime t = table(g.tableNumber());
        counts.forEach((item, c) -> addRequest(g, item, c, now));
        if (debug != null) {
            debug.onRequest(g, counts);
        }
        if (t != null) {
            refreshLabel(t, now);
        }
    }

    /** Adds a request; kitchen-made items go to the NPC kitchen's cook queue, self-serve ones are fetched by players. */
    private Order addRequest(CustomerGroup g, Item item, int count, long now) {
        Order order = new Order(item, count, now);
        g.orders().add(order);
        if (FoodMenu.isKitchenMade(item)) {
            for (int i = 0; i < count; i++) {
                kitchen.enqueue(g.id(), g.tableNumber(), item);
            }
        }
        return order;
    }

    /**
     * Event hook (birthday cake, special orders): the table requests {@code count} of {@code item} right now.
     * Kitchen-made items are cooked and appear on the pass; the request has the normal on-time patience.
     *
     * @return false if the table has no dining group
     */
    public boolean requestSpecial(int tableNumber, Item item, int count) {
        return requestSpecialOrder(tableNumber, item, count) != null;
    }

    /** Like {@link #requestSpecial} but returns the created request so an event can watch it. */
    @Nullable
    public Order requestSpecialOrder(int tableNumber, Item item, int count) {
        TableRuntime t = table(tableNumber);
        if (t == null || t.group() == null || t.state() != TableState.DINING) {
            return null;
        }
        Order order = addRequest(t.group(), item, count, ticksElapsed);
        refreshLabel(t, ticksElapsed);
        return order;
    }

    /** Team bonus / penalty on the total tips (events). The total never drops below zero. */
    public void addBonus(int amount) {
        int before = totalTips;
        totalTips = Math.max(0, totalTips + amount);
        bonusTips += totalTips - before;
    }

    /** Tables currently dining with a rung-in order (candidates for the birthday event), by number. */
    public List<TableRuntime> diningTables() {
        List<TableRuntime> list = new ArrayList<>();
        for (TableRuntime t : tables) {
            if (t.state() == TableState.DINING && t.group() != null && t.group().isRungIn()) {
                list.add(t);
            }
        }
        return list;
    }

    private void tickErrands(CustomerGroup g, long now) {
        ServerLevel level = level();
        for (UUID id : new ArrayList<>(g.members())) {
            long next = g.nextErrandAt().computeIfAbsent(id,
                    k -> now + between(GameTuning.ERRAND_INTERVAL_MIN, GameTuning.ERRAND_INTERVAL_MAX));
            if (now < next) {
                continue;
            }
            g.nextErrandAt().put(id, now + between(GameTuning.ERRAND_INTERVAL_MIN, GameTuning.ERRAND_INTERVAL_MAX));
            if (random.nextDouble() >= GameTuning.ERRAND_CHANCE) {
                continue;
            }
            Entity e = level.getEntity(id);
            if (!(e instanceof CustomerVillager v) || v.state() != com.mikiya.shabu.entity.CustomerState.SEATED) {
                continue;
            }
            ErrandType type = ErrandType.values()[random.nextInt(ErrandType.values().length)];
            List<BlockPos> targets = switch (type) {
                case RESTROOM -> layout.restrooms();
                case VEGGIE_BAR -> layout.veggieBars();
                case DRINK_BAR -> layout.drinkBars();
            };
            if (!targets.isEmpty()) {
                v.sendOnErrand(type, targets.get(random.nextInt(targets.size())));
                if (debug != null) {
                    debug.onErrandStarted(g, v, type);
                }
            }
        }
    }

    private void steam(TableRuntime t) {
        BlockPos pot = t.info().potPos();
        ServerLevel level = level();
        if (pot != null && level.hasChunkAt(pot)) {
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, pot.getX() + 0.5, pot.getY() + 0.9,
                    pot.getZ() + 0.5, 1, 0.1, 0.0, 0.1, 0.01);
            level.sendParticles(ParticleTypes.BUBBLE_POP, pot.getX() + 0.5, pot.getY() + 0.65, pot.getZ() + 0.5,
                    1, 0.15, 0.0, 0.15, 0.0);
        }
    }

    private void setSteaming(TableInfo info, boolean on) {
        BlockPos pot = info.potPos();
        if (pot != null && level().hasChunkAt(pot) && level().getBlockEntity(pot) instanceof HotPotBlockEntity be) {
            be.setSteaming(on);
        }
    }

    // ------------------------------------------------------------------ leaving / dirty / clean

    private final List<CustomerGroup> leaving = new ArrayList<>();

    private void leaveGroup(TableRuntime t, long now) {
        CustomerGroup g = t.group();
        ServerLevel level = level();
        MenuTier tier = g.chosenTier();
        int size = g.members().size();
        int rawTip = tier == null ? 0 : Math.round(tier.baseTip() * size * g.satisfaction().tipMultiplier());
        // VIP parties tip double, then the team combo multiplies whatever the group pays
        int comboMult = rawTip > 0 ? combo.multiplier() : 1;
        int tip = rawTip * (g.isVip() ? 2 : 1) * comboMult;
        g.orders().clear();
        kitchen.cancelGroup(g.id());
        for (UUID id : g.members()) {
            if (level.getEntity(id) instanceof CustomerVillager v) {
                v.leave();
            }
        }
        if (debug != null) {
            debug.onLeaving(t, g, tier, tip);
            debug.onTipMultipliers(rawTip, g.isVip(), comboMult);
        }
        g.setLeftAtTick(now);
        leaving.add(g);
        setSteaming(t.info(), false);
        distributeTip(t, g, tip, rawTip, comboMult);
        t.setGroup(null);
        t.dishes().clear();
        t.dishPlates().clear();
        placeDishes(t);
        if (t.dishes().isEmpty()) {
            kitchen.wash(t.platesUsed(), now); // nothing to bus: the plates go straight to the wash
            t.setPlatesUsed(0);
            markClean(t, now);
        } else {
            t.setDirtyAtTick(now);
            t.setState(TableState.DIRTY);
            refreshLabel(t, now);
        }
    }

    private void distributeTip(TableRuntime t, CustomerGroup g, int tip, int rawTip, int comboMult) {
        List<UUID> servers = new ArrayList<>(g.servers());
        if (debug != null) {
            debug.onTip(t, g, tip, servers.size());
            if (servers.isEmpty() && g.hasOrdered()) {
                // no participants in self-test mode: count the tip so the run exercises the whole cycle
                tablesServedCount++;
                totalTips += tip;
                baseTips += rawTip;
                return;
            }
        }
        if (servers.isEmpty()) {
            missedTables++;
            broadcastActionbar(Component.literal("Table " + t.number() + " left without being served!")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        tablesServedCount++;
        totalTips += tip;
        baseTips += rawTip;
        int share = tip / servers.size();
        int rem = tip % servers.size();
        for (int i = 0; i < servers.size(); i++) {
            int amount = share + (i < rem ? 1 : 0);
            UUID id = servers.get(i);
            leaderboard.addTip(id, amount);
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) {
                int pct = Math.max(0, Math.round(g.satisfaction().get() * 100));
                p.displayClientMessage(Component.literal(amount > 0
                        ? "Table " + t.number() + " tipped you " + amount + " coins (satisfaction " + pct + "%"
                        + (comboMult > 1 ? ", combo x" + comboMult : "") + (g.isVip() ? ", VIP x2" : "") + ")"
                        : "Table " + t.number() + " left no tip (satisfaction " + pct + "%)")
                        .withStyle(amount > 0 ? ChatFormatting.GOLD : ChatFormatting.GRAY), true);
            }
        }
    }

    private void placeDishes(TableRuntime t) {
        ServerLevel level = level();
        List<BlockPos> candidates = new ArrayList<>();
        for (BlockPos p : t.info().tablePositions()) {
            BlockPos above = p.above();
            if (level.hasChunkAt(above) && level.getBlockState(above).isAir()) {
                candidates.add(above);
            }
        }
        Collections.shuffle(candidates, new java.util.Random(random.nextLong()));
        int count = Math.min(candidates.size(), between(GameTuning.DIRTY_DISHES_MIN, GameTuning.DIRTY_DISHES_MAX));
        // the plates the kitchen used for this table are shared out over its dirty plate stacks
        int total = t.platesUsed();
        for (int i = 0; i < count; i++) {
            BlockPos p = candidates.get(i);
            level.setBlock(p, ModBlocks.DIRTY_DISHES.get().defaultBlockState(), 3);
            t.dishes().add(p);
            t.dishPlates().put(p, total / count + (i < total % count ? 1 : 0));
        }
        if (count > 0) {
            t.setPlatesUsed(0);
        }
    }

    private void checkDishes(TableRuntime t, long now) {
        t.setCheckDishes(false);
        ServerLevel level = level();
        for (BlockPos p : t.dishes()) {
            // an unloaded chunk cannot be inspected: keep the table dirty until it is checked again
            if (!level.hasChunkAt(p) || level.getBlockState(p).getBlock() instanceof DirtyDishesBlock) {
                return;
            }
        }
        markClean(t, now);
    }

    private void markClean(TableRuntime t, long now) {
        t.dishes().clear();
        t.dishPlates().clear();
        t.setDirtyAtTick(-1);
        t.setState(TableState.CLEAN);
        t.setReadyAtTick(now + between(GameTuning.REARRIVAL_MIN, GameTuning.REARRIVAL_MAX));
        refreshLabel(t, now);
    }

    // ------------------------------------------------------------------ per second housekeeping

    private void perSecond(long now) {
        syncPlayers();
        updateScoreboard();
        tickMesses();
        refreshPassTables();
        tickChefs();
        tickQueue(now);
        scanGround();
        purgeStalePass();
        checkLeavers();
        for (TableRuntime t : tables) {
            if (t.state() == TableState.DIRTY) {
                checkDishes(t, now);
            }
        }
        for (TableRuntime t : tables) {
            try {
                reapMembers(t, now);
            } catch (RuntimeException e) {
                noteException(e);
            }
        }
        pruneLeaving(now);
        for (TableRuntime t : tables) {
            if (t.state() != TableState.CLEAN) {
                refreshLabel(t, now); // patience bar / cooking status
            }
        }
        sendHud(now, true);
        if (ticksElapsed % 100 == 0) {
            // only touch labels whose entity vanished (unloaded/killed); rewriting all of them is needless churn
            ServerLevel level = level();
            for (TableRuntime t : tables) {
                java.util.UUID label = t.info().labelEntity();
                if (label == null || level.getEntity(label) == null) {
                    t.setLastLabel("");
                    refreshLabel(t, now);
                }
            }
        }
    }

    /**
     * Drops group members whose entity is gone (discarded, killed, lost to an unloaded chunk) for several seconds so
     * a table can never wait forever for customers that no longer exist.
     */
    private void reapMembers(TableRuntime t, long now) {
        CustomerGroup g = t.group();
        if (g == null || !t.hasActiveGroup() || t.info().seatPositions().isEmpty()) {
            return;
        }
        ServerLevel level = level();
        if (!level.hasChunkAt(t.info().seatPositions().get(0))) {
            return; // area not loaded: an absent entity proves nothing
        }
        boolean removedAny = false;
        for (UUID id : new ArrayList<>(g.members())) {
            Entity e = level.getEntity(id);
            if (e instanceof CustomerVillager && !e.isRemoved()) {
                missingSeconds.remove(id);
                continue;
            }
            if (missingSeconds.merge(id, 1, Integer::sum) >= GameTuning.MEMBER_MISSING_SECONDS) {
                missingSeconds.remove(id);
                g.members().remove(id);
                g.seated().remove(id);
                g.nextErrandAt().remove(id);
                villagerSpawnTick.remove(id);
                vanished.add(id);
                removedAny = true;
                LOGGER.warn("Customer {} of table {} vanished; removed from its group", id, t.number());
                if (debug != null) {
                    debug.onMemberVanished(t, g, id);
                }
            }
        }
        if (!removedAny) {
            return;
        }
        if (g.members().isEmpty()) {
            if (t.state() == TableState.DINING) {
                leaveGroup(t, now);
            } else {
                // nobody was ever served: abandon the group and free the table
                g.setLeftAtTick(now);
                groupsById.remove(g.id());
                groups.remove(g);
                t.setGroup(null);
                setSteaming(t.info(), false);
                markClean(t, now);
            }
            return;
        }
        if (g.seatedAtTick() < 0 && g.seated().size() >= g.members().size()) {
            g.setSeatedAtTick(now);
        }
        if (t.state() == TableState.SEATING && !g.seated().isEmpty()) {
            t.setState(TableState.READY_TO_ORDER);
        }
        refreshLabel(t, now);
    }

    private void tickMesses() {
        ServerLevel level = level();
        double r2 = GameTuning.MESS_RADIUS * GameTuning.MESS_RADIUS;
        Iterator<Map.Entry<BlockPos, Long>> it = messes.entrySet().iterator();
        while (it.hasNext()) {
            BlockPos pos = it.next().getKey();
            if (!level.hasChunkAt(pos)) {
                continue;
            }
            if (!(level.getBlockState(pos).getBlock() instanceof MessBlock)) {
                it.remove();
                continue;
            }
            for (TableRuntime t : tables) {
                if (t.group() != null && (t.state() == TableState.SEATING || t.state() == TableState.READY_TO_ORDER
                        || t.state() == TableState.DINING)) {
                    double dx = t.center().x - (pos.getX() + 0.5);
                    double dz = t.center().z - (pos.getZ() + 0.5);
                    if (dx * dx + dz * dz <= r2 && Math.abs(t.center().y - pos.getY()) < 6) {
                        CustomerGroup mg = t.group();
                        // short test games scale the per-second penalty so a mess hurts as much per stay as in a full game
                        float delta = GameTuning.MESS_PER_SECOND * (GameTuning.STAY_TICKS / (float) stayTicks);
                        delta = Math.max(delta, GameTuning.MESS_PENALTY_CAP - mg.messPenalty());
                        if (delta < 0) {
                            mg.addMessPenalty(delta);
                            mg.satisfaction().add(delta);
                        }
                    }
                }
            }
        }
    }

    private void pruneLeaving(long now) {
        ServerLevel level = level();
        Iterator<CustomerGroup> it = leaving.iterator();
        while (it.hasNext()) {
            CustomerGroup g = it.next();
            g.members().removeIf(id -> {
                Entity e = level.getEntity(id);
                return e == null || e.isRemoved();
            });
            if (!g.members().isEmpty() && now - g.leftAtTick() > GameTuning.FORCE_DISCARD_AFTER_LEAVE) {
                for (UUID id : g.members()) {
                    Entity e = level.getEntity(id);
                    if (e != null) {
                        e.discard();
                    }
                }
                g.members().clear();
            }
            if (g.members().isEmpty()) {
                groupsById.remove(g.id());
                it.remove();
            }
        }
    }

    // ------------------------------------------------------------------ labels

    public void refreshLabel(TableRuntime t, long now) {
        Component text = labelFor(t, now);
        String key = t.state() + "|" + text.getString();
        if (key.equals(t.lastLabel())) {
            return;
        }
        t.setLastLabel(key);
        if (t.state() == TableState.CLEAN) {
            RestaurantLabels.reset(level(), t.info());
        } else {
            RestaurantLabels.setText(level(), t.info(), text);
        }
    }

    /** Compact 5 segment patience bar of the table's most urgent ticket (null when it has none). */
    @Nullable
    private Component patienceBar(TableRuntime t, long now) {
        Ticket tk = urgentByTable.get(t.number());
        if (tk == null) {
            return null;
        }
        float frac = tk.fraction(now);
        int filled = Math.min(5, (int) Math.ceil(frac * 5.0F));
        ChatFormatting color = frac > 0.5F ? ChatFormatting.GREEN : frac > 0.25F ? ChatFormatting.YELLOW
                : ChatFormatting.RED;
        return Component.literal(" " + "▮".repeat(filled)).withStyle(color)
                .append(Component.literal("▯".repeat(5 - filled)).withStyle(ChatFormatting.DARK_GRAY));
    }

    private Component labelFor(TableRuntime t, long now) {
        MutableComponent head = Component.literal("Table " + t.number()).withStyle(ChatFormatting.GOLD,
                ChatFormatting.BOLD);
        if (t.group() != null && t.group().isVip()) {
            head = Component.literal("VIP · Table " + t.number()).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
        }
        Component bar = patienceBar(t, now);
        if (bar != null && t.state() != TableState.CLEAN) {
            head.append(bar);
        }
        switch (t.state()) {
            case SEATING, WAITING_FOR_GROUP:
                return head.append(Component.literal(" · Guests arriving").withStyle(ChatFormatting.GRAY));
            case READY_TO_ORDER:
                return head.append(Component.literal(" · Ready to order!").withStyle(ChatFormatting.YELLOW));
            case DIRTY:
                return head.append(Component.literal(" · Needs cleaning!").withStyle(ChatFormatting.RED));
            case DINING:
                CustomerGroup g = t.group();
                Map<String, Integer> outstanding = new LinkedHashMap<>();
                if (g != null) {
                    for (Order o : g.orders()) {
                        if (!o.isFulfilled()) {
                            outstanding.merge(FoodMenu.shortName(o.item()), o.remaining(), Integer::sum);
                        }
                    }
                }
                if (outstanding.isEmpty()) {
                    return head.append(Component.literal(g != null && g.hasOrdered() && !g.isRungIn()
                            ? " · Ring in the order!" : " · Dining").withStyle(ChatFormatting.GREEN));
                }
                int i = 0;
                for (Map.Entry<String, Integer> e : outstanding.entrySet()) {
                    head.append(Component.literal(i > 0 && i % 3 == 0 ? "\n" : " · ")
                            .withStyle(ChatFormatting.GRAY));
                    head.append(Component.literal(e.getKey() + " ×" + e.getValue())
                            .withStyle(ChatFormatting.AQUA));
                    i++;
                }
                if (passTables.contains(t.number())) {
                    head.append(Component.literal("\nOn the pass!").withStyle(ChatFormatting.GOLD,
                            ChatFormatting.BOLD));
                } else if (kitchen.isCookingFor(t.number())) {
                    head.append(Component.literal("\nCooking…").withStyle(ChatFormatting.RED));
                }
                return head;
            default:
                return RestaurantLabels.defaultText(t.info());
        }
    }

    // ------------------------------------------------------------------ player interaction

    /**
     * A player hit or used a table / pot block.
     *
     * @return true if the click was handled (and should be consumed)
     */
    public boolean handleTableInteract(ServerPlayer player, BlockPos pos, ItemStack held, boolean leftClick) {
        TableRuntime t = tableAt(pos);
        if (t == null || finished) {
            return false;
        }
        if (!participants.contains(player.getUUID())) {
            player.displayClientMessage(Component.literal("You are not part of this game.")
                    .withStyle(ChatFormatting.RED), true);
            return true;
        }
        if (countdown > 0) {
            return true;
        }
        long now = ticksElapsed;
        switch (t.state()) {
            case READY_TO_ORDER -> {
                if (player.containerMenu == player.inventoryMenu) {
                    openOrderMenu(player, t);
                }
            }
            case DINING -> {
                if (!leftClick && ServiceItems.isPlatedDish(held)) {
                    deliverPlated(player, t, held, now);
                } else if (!leftClick && FoodMenu.isSelfServe(held.getItem())) {
                    deliver(player, t, held, now);
                } else if (!leftClick && FoodMenu.isKitchenMade(held.getItem())) {
                    player.displayClientMessage(Component.literal("Order it through the kitchen: only plated dishes "
                            + "from the pass are served.").withStyle(ChatFormatting.RED), true);
                } else {
                    player.displayClientMessage(statusLine(t), true);
                }
            }
            case SEATING, WAITING_FOR_GROUP -> player.displayClientMessage(
                    Component.literal("Table " + t.number() + ": guests are still arriving.")
                            .withStyle(ChatFormatting.GRAY), true);
            case DIRTY -> player.displayClientMessage(Component.literal("Table " + t.number()
                    + " needs cleaning - break the dirty dishes!").withStyle(ChatFormatting.RED), true);
            default -> player.displayClientMessage(Component.literal("Table " + t.number() + " is empty.")
                    .withStyle(ChatFormatting.GRAY), true);
        }
        return true;
    }

    private Component statusLine(TableRuntime t) {
        CustomerGroup g = t.group();
        if (g == null) {
            return Component.literal("Table " + t.number());
        }
        Map<String, Integer> outstanding = new LinkedHashMap<>();
        for (Order o : g.orders()) {
            if (!o.isFulfilled()) {
                outstanding.merge(FoodMenu.shortName(o.item()), o.remaining(), Integer::sum);
            }
        }
        MutableComponent c = Component.literal("Table " + t.number() + ": ").withStyle(ChatFormatting.GOLD);
        if (outstanding.isEmpty()) {
            return c.append(Component.literal("enjoying the meal").withStyle(ChatFormatting.GREEN));
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : outstanding.entrySet()) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(e.getKey()).append(" x").append(e.getValue());
        }
        return c.append(Component.literal("wants " + sb).withStyle(ChatFormatting.AQUA));
    }

    private void openOrderMenu(ServerPlayer player, TableRuntime t) {
        CustomerGroup g = t.group();
        if (g == null) {
            return;
        }
        UUID groupId = g.id();
        String wants = "Group wants: " + g.desiredTier().displayName() + " + " + g.desiredSoup().displayName();
        MenuSelectMenu.open(player, t.number(), wants, (sp, tier, soup) -> confirmOrder(sp, groupId, tier, soup));
    }

    /** @param player null only for the developer self-test (auto-confirm) */
    void confirmOrder(@Nullable ServerPlayer player, UUID groupId, MenuTier tier, SoupBase soup) {
        CustomerGroup g = groupsById.get(groupId);
        TableRuntime t = g == null ? null : table(g.tableNumber());
        if (finished || t == null || t.group() != g || t.state() != TableState.READY_TO_ORDER) {
            if (player != null) {
                player.displayClientMessage(Component.literal("That order was already taken.")
                        .withStyle(ChatFormatting.RED), true);
            }
            return;
        }
        if (player != null && !participants.contains(player.getUUID())) {
            return; // e.g. the player was removed from the game while the menu was open
        }
        long now = ticksElapsed;
        g.choose(tier, soup);
        boolean correct = tier == g.desiredTier() && soup == g.desiredSoup();
        g.satisfaction().add(correct ? GameTuning.MENU_CORRECT : GameTuning.MENU_WRONG);
        if (player != null) {
            g.servers().add(player.getUUID());
        }
        g.setOrderTakenAtTick(now);
        t.setState(TableState.DINING);
        setSteaming(t.info(), true);
        if (debug != null) {
            debug.onOrderTaken(t, g, tier, soup, correct);
        }
        if (player != null) {
            player.displayClientMessage(Component.literal(correct
                    ? "Table " + t.number() + ": perfect order! Ring the slip in at a POS terminal."
                    : "Table " + t.number() + ": that wasn't what they wanted... Ring the slip in at a POS terminal.")
                    .withStyle(correct ? ChatFormatting.GREEN : ChatFormatting.RED), true);
            ItemStack slip = ServiceItems.orderSlip(t.number(), tier, soup);
            if (!player.getInventory().add(slip)) {
                player.drop(slip, false); // inventory full: it lands at the player's feet
            }
        }
        refreshLabel(t, now);
    }

    // ------------------------------------------------------------------ POS / ring-in

    /** A player used a POS terminal. Only an order slip does something. */
    public InteractionResult handlePosUse(ServerPlayer player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (finished || countdown > 0) {
            return InteractionResult.PASS;
        }
        if (!participants.contains(player.getUUID())) {
            player.displayClientMessage(Component.literal("You are not part of this game.")
                    .withStyle(ChatFormatting.RED), true);
            return InteractionResult.CONSUME;
        }
        if (!ServiceItems.isOrderSlip(held)) {
            if (hand == InteractionHand.MAIN_HAND) {
                player.displayClientMessage(Component.literal("POS: use an order slip here to send it to the kitchen."
                        + " Clean plates: " + kitchen.cleanPlates()).withStyle(ChatFormatting.GRAY), true);
            }
            return hand == InteractionHand.MAIN_HAND ? InteractionResult.CONSUME : InteractionResult.PASS;
        }
        int table = ServiceItems.table(held);
        TableRuntime t = table(table);
        CustomerGroup g = t == null ? null : t.group();
        if (t == null || g == null || !g.hasOrdered() || t.state() != TableState.DINING || g.isRungIn()) {
            player.displayClientMessage(Component.literal("That slip is no longer valid.")
                    .withStyle(ChatFormatting.RED), true);
            held.shrink(1);
            return InteractionResult.CONSUME;
        }
        held.shrink(1);
        ringIn(player, t, ticksElapsed);
        return InteractionResult.CONSUME;
    }

    /** Sends the table's order to the kitchen: from now on the group requests food. {@code player} may be null. */
    void ringIn(@Nullable ServerPlayer player, TableRuntime t, long now) {
        CustomerGroup g = t.group();
        if (g == null || g.isRungIn()) {
            return;
        }
        g.setRungIn(true);
        g.setNextOrderAt(now + between(GameTuning.FIRST_ORDER_MIN, GameTuning.FIRST_ORDER_MAX));
        slipsRungIn++;
        if (player != null) {
            g.servers().add(player.getUUID());
            player.displayClientMessage(Component.literal("Table " + t.number() + " rung in - the kitchen is on it!")
                    .withStyle(ChatFormatting.GREEN), true);
            player.level().playSound(null, player.blockPosition(),
                    net.minecraft.sounds.SoundEvents.NOTE_BLOCK_CHIME.value(),
                    net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.4F);
        }
        if (debug != null) {
            debug.onRungIn(t, g);
        }
        refreshLabel(t, now);
    }

    // ------------------------------------------------------------------ kitchen callbacks

    /** The kitchen uses ({@code +1}) or gives back ({@code -1}) a plate for a table. */
    void addPlateUse(int tableNumber, int delta) {
        TableRuntime t = table(tableNumber);
        if (t != null) {
            t.setPlatesUsed(Math.max(0, t.platesUsed() + delta));
        }
    }

    /** A dish was put on the pass: "Order up!". */
    void onDishReady(int tableNumber, Item item) {
        broadcastActionbar(Component.literal("Order up! Table " + tableNumber + " · " + FoodMenu.shortName(item))
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        if (debug != null) {
            debug.onDishReady(tableNumber, item);
        }
    }

    // ------------------------------------------------------------------ delivery of plated dishes

    private void deliverPlated(ServerPlayer player, TableRuntime t, ItemStack held, long now) {
        int target = ServiceItems.table(held);
        if (target != t.number()) {
            player.displayClientMessage(Component.literal("That dish is for table " + target + ", not table "
                    + t.number() + "!").withStyle(ChatFormatting.RED), true);
            return;
        }
        String error = deliverPlatedDish(player, held, now);
        if (error != null) {
            player.displayClientMessage(Component.literal(error).withStyle(ChatFormatting.RED), true);
        }
    }

    /**
     * Delivers a plated dish to the table named in its tag. Consumes one dish from {@code stack} on success.
     *
     * @param player the runner, null only for the developer self-test
     * @return null on success, otherwise the reason
     */
    @Nullable
    String deliverPlatedDish(@Nullable ServerPlayer player, ItemStack stack, long now) {
        TableRuntime t = table(ServiceItems.table(stack));
        CustomerGroup g = t == null ? null : t.group();
        Item food = ServiceItems.food(stack);
        if (t == null || g == null || food == null || t.state() != TableState.DINING) {
            return "Nobody is waiting for that dish.";
        }
        Order match = null;
        for (Order o : g.orders()) {
            if (!o.isFulfilled() && o.item() == food) {
                match = o;
                break;
            }
        }
        if (match == null) {
            return "Table " + t.number() + " didn't order that";
        }
        if (player == null || !player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        long waited = completeDelivery(player, t, g, match, now);
        if (player != null) {
            player.displayClientMessage(Component.literal("Delivered to table " + t.number() + " ("
                    + String.format("%.1f", waited / 20.0) + "s)").withStyle(ChatFormatting.GREEN), true);
        }
        return null;
    }

    private void deliver(ServerPlayer player, TableRuntime t, ItemStack held, long now) {
        CustomerGroup g = t.group();
        if (g == null) {
            return;
        }
        Order match = null;
        for (Order o : g.orders()) {
            if (!o.isFulfilled() && o.item() == held.getItem()) {
                match = o;
                break;
            }
        }
        if (match == null) {
            player.displayClientMessage(Component.literal("Table " + t.number() + " didn't order that")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        if (!player.getAbilities().instabuild) {
            held.shrink(1);
        }
        long waited = completeDelivery(player, t, g, match, now);
        player.displayClientMessage(Component.literal("Delivered to table " + t.number() + " ("
                + String.format("%.1f", waited / 20.0) + "s)").withStyle(ChatFormatting.GREEN), true);
    }

    /** Applies one delivered unit of {@code match}; {@code player} is null only for the self-test. */
    long completeDelivery(@Nullable ServerPlayer player, TableRuntime t, CustomerGroup g, Order match, long now) {
        long waited = now - match.requestedAtTick();
        match.deliverOne();
        deliveries++;
        if (player != null) {
            leaderboard.addDelivery(player.getUUID(), waited / 20.0);
            g.servers().add(player.getUUID());
        }
        if (waited < patience(GameTuning.ON_TIME_TICKS) && !match.lateApplied()) {
            g.satisfaction().add(GameTuning.DELIVERY_ON_TIME);
            comboOnTime();
        }
        if (match.isFulfilled()) {
            g.orders().removeIf(Order::isFulfilled);
        }
        if (debug != null) {
            debug.onDelivered(t, g, match.item(), waited);
        }
        refreshLabel(t, now);
        return waited;
    }

    // ------------------------------------------------------------------ customer hooks

    public void onSeated(CustomerVillager v, @Nullable ServerPlayer usher) {
        CustomerGroup g = groupsById.get(v.groupId());
        TableRuntime t = g == null ? null : table(g.tableNumber());
        if (g == null || t == null || t.group() != g || countdown > 0) {
            return;
        }
        long now = ticksElapsed;
        boolean first = g.seated().add(v.getUUID());
        if (debug != null && first) {
            Long spawnedAt = villagerSpawnTick.get(v.getUUID());
            debug.onSeated(t, g, v, usher, spawnedAt == null ? 0 : now - spawnedAt);
        }
        if (usher != null && first) {
            Long spawned = villagerSpawnTick.get(v.getUUID());
            long ticks = spawned == null ? 0 : now - spawned;
            leaderboard.addUsher(usher.getUUID(), ticks / 20.0);
            g.servers().add(usher.getUUID());
            if (ticks < GameTuning.FAST_SEATING_TICKS && !g.seatingBonusGiven()) {
                g.satisfaction().add(GameTuning.FAST_SEATING);
                g.setSeatingBonusGiven(true);
            }
            usher.displayClientMessage(Component.literal("Seated at table " + t.number() + " in "
                    + String.format("%.1f", ticks / 20.0) + "s").withStyle(ChatFormatting.GREEN), true);
        }
        if (t.state() == TableState.SEATING) {
            g.setReadyToOrderAtTick(now);
            t.setState(TableState.READY_TO_ORDER);
        }
        if (g.seatedAtTick() < 0 && g.seated().size() >= g.members().size()) {
            g.setSeatedAtTick(now);
        }
        refreshLabel(t, now);
    }

    public void onUpsetHit(CustomerVillager v, ServerPlayer player) {
        CustomerGroup g = groupsById.get(v.groupId());
        if (g == null) {
            return;
        }
        g.satisfaction().add(GameTuning.UPSET_HIT);
        breakCombo("Table " + g.tableNumber() + " is upset");
        player.displayClientMessage(Component.literal("You bumped a customer who wasn't lost! Table "
                + g.tableNumber() + " is upset.").withStyle(ChatFormatting.RED), true);
    }

    public void onErrandArrived(CustomerVillager v, ErrandType type, BlockPos target) {
        CustomerGroup g = groupsById.get(v.groupId());
        if (g != null && debug != null) {
            debug.onErrandArrived(g, v, type);
        }
        if (g == null || type == ErrandType.RESTROOM) {
            return;
        }
        ServerLevel level = level();
        BarBlockEntity bar = findBar(level, target);
        if (bar == null) {
            return;
        }
        int before = bar.getStock();
        bar.consume(GameTuning.BAR_CONSUME);
        String name = type == ErrandType.VEGGIE_BAR ? "Veggie bar" : "Drink bar";
        if (before <= 0) {
            g.satisfaction().add(GameTuning.EMPTY_BAR);
            level.sendParticles(ParticleTypes.ANGRY_VILLAGER, v.getX(), v.getY() + 2.0, v.getZ(), 3, 0.3, 0.2,
                    0.3, 0.0);
            Component msg = Component.literal("Table " + g.tableNumber() + ": the " + name.toLowerCase()
                    + " is empty!").withStyle(ChatFormatting.RED);
            for (ServerPlayer p : level.players()) {
                if (p.distanceToSqr(v) < 20 * 20) {
                    p.displayClientMessage(msg, true);
                }
            }
        }
        if (bar.getStock() <= GameTuning.BAR_LOW_WARNING) {
            long now = ticksElapsed;
            Long last = barWarnings.get(bar.getBlockPos());
            if (last == null || now - last >= GameTuning.BAR_WARNING_COOLDOWN) {
                barWarnings.put(bar.getBlockPos().immutable(), now);
                broadcastActionbar(Component.literal(name + " running low!").withStyle(ChatFormatting.GOLD));
            }
        }
    }

    @Nullable
    private BarBlockEntity findBar(ServerLevel level, BlockPos target) {
        if (level.getBlockEntity(target) instanceof BarBlockEntity be) {
            return be;
        }
        BarBlockEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(target.offset(-3, -2, -3), target.offset(3, 2, 3))) {
            if (level.getBlockState(p).getBlock() instanceof BarBlock && level.getBlockEntity(p) instanceof BarBlockEntity be) {
                double d = p.distSqr(target);
                if (d < bestDist) {
                    bestDist = d;
                    best = be;
                }
            }
        }
        return best;
    }

    public void onMessCreated(BlockPos pos) {
        messes.put(pos.immutable(), (long) ticksElapsed);
        if (debug != null) {
            debug.onMessCreated(pos);
        }
    }

    public void onLeft(CustomerVillager v) {
        villagerSpawnTick.remove(v.getUUID());
        CustomerGroup g = groupsById.get(v.groupId());
        if (g != null && g.leftAtTick() >= 0) {
            g.members().remove(v.getUUID());
        }
    }

    /** True if no other group may use this seat (it belongs to a table without an active group). */
    public boolean isSeatFree(BlockPos seat) {
        for (TableRuntime t : tables) {
            if (t.info().seatPositions().contains(seat)) {
                return t.hasActiveGroup() || t.state() == TableState.WAITING_FOR_GROUP;
            }
        }
        return true;
    }

    /**
     * A mess block is about to be / was broken. {@code BlockEvent.BREAK} fires before the break and can still be
     * cancelled by another mod, so nothing is credited here: the break is verified and credited on the next tick
     * ({@link #processPendingBreaks()}). {@code player} is null for the developer self-test.
     */
    public void onBlockBreak(@Nullable ServerPlayer player, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof MessBlock) || finished) {
            return;
        }
        boolean isDish = false;
        int dishTable = 0;
        int dishPlates = 0;
        if (state.getBlock() instanceof DirtyDishesBlock) {
            for (TableRuntime t : tables) {
                if (t.dishes().contains(pos)) {
                    isDish = true;
                    dishTable = t.number();
                    dishPlates = t.dishPlates().getOrDefault(pos, 0);
                    t.setCheckDishes(true);
                }
            }
        }
        boolean tracked = messes.containsKey(pos) || isDish;
        boolean credit = countdown <= 0 && player != null && participants.contains(player.getUUID());
        pendingBreaks.add(new PendingBreak(pos.immutable(), player == null ? null : player.getUUID(), tracked,
                credit, dishTable, dishPlates));
    }

    /**
     * Called before a player breaks a block during a game: dirty dishes can only be picked up while the player has a
     * free hand (carry limit), and only participants may bus.
     *
     * @return false to cancel the break (an actionbar message was shown)
     */
    public boolean allowBreak(ServerPlayer player, BlockPos pos, BlockState state) {
        if (finished || countdown > 0 || !(state.getBlock() instanceof DirtyDishesBlock)) {
            return true;
        }
        boolean tableDish = false;
        for (TableRuntime t : tables) {
            tableDish |= t.dishes().contains(pos);
        }
        if (!tableDish) {
            return true;
        }
        if (!participants.contains(player.getUUID())) {
            player.displayClientMessage(Component.literal("You are not part of this game.")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        int pending = 0;
        for (PendingBreak b : pendingBreaks) {
            if (b.dishTable() > 0 && player.getUUID().equals(b.player())) {
                pending++;
            }
        }
        if (!CarryRules.canCarry(player, 1 + pending)) {
            CarryRules.warnFull(player);
            return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ dish return / counters / dropped dishes

    /** A player used the dish return window. */
    public InteractionResult handleDishReturn(ServerPlayer player, InteractionHand hand) {
        if (finished || countdown > 0) {
            return InteractionResult.PASS;
        }
        if (!participants.contains(player.getUUID())) {
            player.displayClientMessage(Component.literal("You are not part of this game.")
                    .withStyle(ChatFormatting.RED), true);
            return InteractionResult.CONSUME;
        }
        ItemStack held = player.getItemInHand(hand);
        if (!ServiceItems.isDirtyStack(held)) {
            if (hand == InteractionHand.MAIN_HAND) {
                player.displayClientMessage(Component.literal("Dish return: bring dirty plate stacks here. Clean plates: "
                        + kitchen.cleanPlates() + " (+" + kitchen.platesInWash() + " washing)")
                        .withStyle(ChatFormatting.GRAY), true);
                return InteractionResult.CONSUME;
            }
            return InteractionResult.PASS;
        }
        int plates = ServiceItems.plates(held);
        held.shrink(1);
        returnDirtyPlates(player, plates, ticksElapsed);
        player.displayClientMessage(Component.literal("Dirty plates returned (" + plates + ") - washing...")
                .withStyle(ChatFormatting.GREEN), true);
        player.level().playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.BREWING_STAND_BREW,
                net.minecraft.sounds.SoundSource.BLOCKS, 0.8F, 1.2F);
        return InteractionResult.CONSUME;
    }

    /** Dirty plates reached the dish return: they are washed and then refill the clean pool. */
    void returnDirtyPlates(@Nullable ServerPlayer player, int plates, long now) {
        kitchen.wash(plates, now);
        platesBussed += plates;
        if (player != null) {
            leaderboard.addPlatesBussed(player.getUUID(), plates);
        }
        if (debug != null) {
            debug.onPlatesBussed(plates);
        }
    }

    /** Right-click on a pass / service counter. */
    public InteractionResult handleCounter(ServerPlayer player, BlockPos pos, boolean pass) {
        if (!participants.contains(player.getUUID())) {
            player.displayClientMessage(Component.literal("You are not part of this game.")
                    .withStyle(ChatFormatting.RED), true);
            return InteractionResult.CONSUME;
        }
        if (!(level().getBlockEntity(pos) instanceof CounterBlockEntity counter)) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getMainHandItem();
        boolean holdsGameplay = ServiceItems.isServiceItem(held) || ServiceItems.isOrderSlip(held);
        if (!pass && holdsGameplay) {
            if (!counter.isEmpty()) {
                player.displayClientMessage(Component.literal("The counter is already occupied.")
                        .withStyle(ChatFormatting.RED), true);
            } else {
                counter.setItem(held);
                held.shrink(1);
            }
            return InteractionResult.CONSUME;
        }
        if (counter.isEmpty()) {
            player.displayClientMessage(Component.literal(pass ? "Nothing on the pass here."
                    : "Put a plated dish or dirty plates here to hand them off.").withStyle(ChatFormatting.GRAY), true);
            return InteractionResult.CONSUME;
        }
        ItemStack onCounter = counter.item();
        if (ServiceItems.isServiceItem(onCounter) && !CarryRules.canCarry(player, 1)) {
            CarryRules.warnFull(player);
            return InteractionResult.CONSUME;
        }
        ItemStack taken = counter.take();
        if (!player.getInventory().add(taken)) {
            player.drop(taken, false);
        }
        return InteractionResult.CONSUME;
    }

    /** Called once a second: service items on the floor break after {@link GameTuning#DROPPED_DISH_BREAK_TICKS}. */
    private void scanGround() {
        AABB bounds = layout.bounds();
        if (bounds == null) {
            return;
        }
        ServerLevel level = level();
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, bounds,
                ie -> ServiceItems.isServiceItem(ie.getItem()))) {
            if (e.getAge() >= GameTuning.DROPPED_DISH_BREAK_TICKS) {
                BlockPos at = e.blockPosition();
                loseServiceItem(e.getItem());
                e.discard();
                level.playSound(null, at, net.minecraft.sounds.SoundEvents.GLASS_BREAK,
                        net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.0F);
                level.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY() + 0.2, e.getZ(), 6, 0.2, 0.1, 0.2, 0.05);
                placeSpillNear(level, at);
                broadcastActionbar(Component.literal("A dropped dish broke!").withStyle(ChatFormatting.RED));
            }
        }
    }

    /** Accounts for a service item that was destroyed (dropped and broken, or carried out of the restaurant). */
    private void loseServiceItem(ItemStack stack) {
        if (ServiceItems.isPlatedDish(stack)) {
            dishesLost++;
            addPlateUse(ServiceItems.table(stack), -1); // the plate is gone for good
        } else if (ServiceItems.isDirtyStack(stack)) {
            platesLost += ServiceItems.plates(stack);
        }
    }

    private void placeSpillNear(ServerLevel level, BlockPos around) {
        AABB area = layout.diningArea();
        for (int i = 0; i < 9; i++) {
            BlockPos p = i == 0 ? around : around.offset(random.nextInt(3) - 1, 0, random.nextInt(3) - 1);
            if (!level.hasChunkAt(p) || !level.getBlockState(p).isAir()) {
                continue;
            }
            BlockPos below = p.below();
            if (!level.getBlockState(below).isFaceSturdy(level, below, net.minecraft.core.Direction.UP)) {
                continue;
            }
            if (area != null && !area.contains(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)) {
                continue;
            }
            level.setBlock(p, ModBlocks.SPILL.get().defaultBlockState(), 3);
            onMessCreated(p);
            return;
        }
    }

    /** Dishes cooked for a group that is gone (left, or seated elsewhere) are cleared from the pass. */
    private void purgeStalePass() {
        ServerLevel level = level();
        for (BlockPos pos : layout.passCounters()) {
            if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof CounterBlockEntity c)
                    || c.isEmpty() || !ServiceItems.isPlatedDish(c.item())) {
                continue;
            }
            ItemStack dish = c.item();
            TableRuntime t = table(ServiceItems.table(dish));
            Item food = ServiceItems.food(dish);
            boolean wanted = false;
            if (t != null && t.group() != null && t.state() == TableState.DINING && food != null) {
                for (Order o : t.group().orders()) {
                    wanted |= !o.isFulfilled() && o.item() == food;
                }
            }
            if (!wanted) {
                c.take();
                addPlateUse(ServiceItems.table(dish), -1);
                kitchen.refundPlate();
            }
        }
    }

    /** Players that walk out of the restaurant with service items lose them (no hoarding). */
    private void checkLeavers() {
        AABB bounds = layout.bounds();
        if (bounds == null) {
            return;
        }
        AABB room = bounds.inflate(1.0);
        for (ServerPlayer p : onlineParticipants()) {
            if (room.contains(p.getX(), p.getY(), p.getZ()) || CarryRules.carried(p) == 0) {
                continue;
            }
            net.minecraft.world.entity.player.Inventory inv = p.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack st = inv.getItem(i);
                if (ServiceItems.isServiceItem(st)) {
                    loseServiceItem(st);
                    inv.setItem(i, ItemStack.EMPTY);
                }
            }
            p.displayClientMessage(Component.literal("You left the restaurant - the dishes you carried were lost.")
                    .withStyle(ChatFormatting.RED), true);
        }
    }

    // ------------------------------------------------------------------ tickets

    /**
     * Everything that currently has a patience timer, most urgent first: queued groups (SEAT_GROUP), tables ready to
     * order (TAKE_ORDER), orders not rung in yet (RING_IN), outstanding food requests (FOOD) and dirty tables
     * (CLEAN_TABLE).
     */
    public List<Ticket> activeTickets() {
        long now = ticksElapsed;
        List<Ticket> list = new ArrayList<>();
        for (HostQueue.Entry e : hostQueue.entries()) {
            CustomerGroup g = e.group();
            list.add(new Ticket(g.id(), 0, Ticket.Kind.SEAT_GROUP, null, g.members().size(), g.queuedAtTick(),
                    g.queuePatienceTicks()));
        }
        for (TableRuntime t : tables) {
            CustomerGroup g = t.group();
            switch (t.state()) {
                case READY_TO_ORDER -> {
                    if (g != null) {
                        list.add(new Ticket(g.id(), t.number(), Ticket.Kind.TAKE_ORDER, null, 1,
                                g.readyToOrderAtTick() < 0 ? now : g.readyToOrderAtTick(),
                                patience(GameTuning.ORDER_PATIENCE_TICKS)));
                    }
                }
                case DINING -> {
                    if (g == null) {
                        break;
                    }
                    if (g.hasOrdered() && !g.isRungIn()) {
                        list.add(new Ticket(g.id(), t.number(), Ticket.Kind.RING_IN, null, 1,
                                g.orderTakenAtTick() < 0 ? now : g.orderTakenAtTick(),
                                patience(GameTuning.RING_IN_PATIENCE_TICKS)));
                    }
                    for (Order o : g.orders()) {
                        if (!o.isFulfilled()) {
                            list.add(new Ticket(o.id(), t.number(), Ticket.Kind.FOOD, o.item(), o.remaining(),
                                    o.requestedAtTick(), patience(GameTuning.ON_TIME_TICKS)));
                        }
                    }
                }
                case DIRTY -> list.add(new Ticket(java.util.UUID.nameUUIDFromBytes(("clean" + t.number()).getBytes()),
                        t.number(), Ticket.Kind.CLEAN_TABLE, null, Math.max(1, t.dishes().size()),
                        t.dirtyAtTick() < 0 ? now : t.dirtyAtTick(), patience(GameTuning.CLEAN_PATIENCE_TICKS)));
                default -> {
                }
            }
        }
        list.sort(java.util.Comparator.comparingInt(tk -> tk.remaining(now)));
        return list;
    }

    public int queueLength() {
        return hostQueue.size();
    }

    public int cleanPlates() {
        return kitchen.cleanPlates();
    }

    public int groupsQueued() {
        return groupsQueued;
    }

    public int groupsSeatedByHost() {
        return groupsSeatedByHost;
    }

    public int groupsWalkedOut() {
        return groupsWalkedOut;
    }

    public int slipsRungIn() {
        return slipsRungIn;
    }

    public int deliveries() {
        return deliveries;
    }

    public int platesBussed() {
        return platesBussed;
    }

    public int platesLost() {
        return platesLost;
    }

    public int dishesLost() {
        return dishesLost;
    }

    private void processPendingBreaks() {
        if (pendingBreaks.isEmpty()) {
            return;
        }
        List<PendingBreak> batch = new ArrayList<>(pendingBreaks);
        pendingBreaks.clear();
        ServerLevel level = level();
        Set<BlockPos> done = new HashSet<>();
        for (PendingBreak b : batch) {
            if (!done.add(b.pos())) {
                continue;
            }
            if (!level.hasChunkAt(b.pos()) || level.getBlockState(b.pos()).getBlock() instanceof MessBlock) {
                continue; // the break was cancelled (or the block was replaced by another mess)
            }
            // each tracked mess is credited at most once: it is removed from the tracking map here
            boolean wasTracked = messes.remove(b.pos()) != null || b.tracked();
            if (b.dishTable() > 0) {
                bussDish(b);
            }
            if (wasTracked) {
                if (b.credit() && b.player() != null) {
                    leaderboard.addMessCleaned(b.player());
                }
                if (debug != null) {
                    debug.onMessCleaned(b.pos(), b.player() != null);
                }
            }
        }
    }

    /** A dirty-dishes block was removed: the player holds a dirty plate stack now (self-test: straight to the wash). */
    private void bussDish(PendingBreak b) {
        TableRuntime t = table(b.dishTable());
        if (t != null) {
            t.dishPlates().remove(b.pos());
        }
        ServerPlayer p = b.player() == null ? null : server.getPlayerList().getPlayer(b.player());
        if (b.player() == null) {
            returnDirtyPlates(null, b.dishPlates(), ticksElapsed);
        } else if (p != null) {
            ItemStack stack = ServiceItems.dirtyStack(b.dishTable(), b.dishPlates());
            if (!p.getInventory().add(stack)) {
                p.drop(stack, false);
            }
            p.displayClientMessage(Component.literal("Dirty plates - carry them to the dish return!")
                    .withStyle(ChatFormatting.AQUA), true);
        } else {
            returnDirtyPlates(null, b.dishPlates(), ticksElapsed);
        }
    }

    // ------------------------------------------------------------------ HUD

    private void refreshTicketCache(long now) {
        urgentByTable.clear();
        for (Ticket tk : activeTickets()) {
            if (tk.table() > 0) {
                urgentByTable.merge(tk.table(), tk, (a, b) -> a.fraction(now) <= b.fraction(now) ? a : b);
            }
        }
    }

    /** Which tables have a plated dish waiting on the pass (once per second). */
    private void refreshPassTables() {
        passTables.clear();
        ServerLevel level = level();
        for (BlockPos pos : layout.passCounters()) {
            if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof CounterBlockEntity c && !c.isEmpty()
                    && ServiceItems.isPlatedDish(c.item())) {
                passTables.add(ServiceItems.table(c.item()));
            }
        }
    }

    private List<TicketView> ticketViews(long now) {
        List<TicketView> views = new ArrayList<>(events.hudTickets(now));
        for (Ticket tk : activeTickets()) {
            CustomerGroup g = tk.kind() == Ticket.Kind.SEAT_GROUP ? groupsById.get(tk.id()) : null;
            if (g == null && tk.table() > 0) {
                TableRuntime t = table(tk.table());
                g = t == null ? null : t.group();
            }
            int flags = 0;
            if (g != null && g.isVip()) {
                flags |= TicketView.FLAG_VIP;
            }
            if (tk.item() == com.mikiya.shabu.registry.ModItems.BIRTHDAY_CAKE.get()) {
                flags |= TicketView.FLAG_BIRTHDAY;
            }
            if (tk.expired(now)) {
                flags |= TicketView.FLAG_LATE;
            }
            views.add(new TicketView(java.util.Objects.hash(tk.id(), tk.kind()), tk.table(),
                    TicketView.TicketKind.valueOf(tk.kind().name()),
                    tk.item() == null ? null : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(tk.item()),
                    tk.count(), tk.remaining(now), tk.patienceTicks(), flags));
        }
        return views;
    }

    /** Sends the ticket rail and shift status to the participants (every second and whenever tickets change). */
    void sendHud(long now, boolean force) {
        if (countdown > 0 || finished || participants.isEmpty()) {
            return;
        }
        List<ServerPlayer> online = onlineParticipants();
        if (online.isEmpty()) {
            return;
        }
        List<TicketView> views = ticketViews(now);
        int sig = combo.streak() * 31 + totalTips;
        for (TicketView v : views) {
            sig = sig * 31 + java.util.Objects.hash(v.id, v.count, v.flags, v.kind);
        }
        if (!force && sig == hudSignature) {
            return;
        }
        hudSignature = sig;
        int[] thresholds = StarRating.visibleThresholds(tables.size(), participantCount(), shift);
        for (ServerPlayer p : online) {
            try {
                ShabuNetwork.sendTickets(p, views);
                ShabuNetwork.sendStatus(p, new ShiftStatusData(shift.ordinal(), ticksRemaining(), durationTicks,
                        combo.multiplier(), combo.streak(), totalTips, thresholds, kitchen.cleanPlates(),
                        hostQueue.size(), leaderboard.tips(p.getUUID())));
            } catch (RuntimeException e) {
                noteException(e);
            }
        }
    }

    /** Announces something to every participant: HUD banner + sound. */
    public void announce(Component title, Component subtitle, int color, net.minecraft.sounds.SoundEvent sound,
                         float pitch) {
        for (ServerPlayer p : onlineParticipants()) {
            ShabuNetwork.sendBanner(p, title, subtitle, color, 100);
            p.playNotifySound(sound, net.minecraft.sounds.SoundSource.MASTER, 1.0F, pitch);
        }
    }

    // ------------------------------------------------------------------ chefs

    private void spawnChefs() {
        AABB k = layout.kitchen();
        ServerLevel level = level();
        if (k == null || !level.hasChunkAt(BlockPos.containing(k.getCenter()))) {
            return;
        }
        int n = Math.max(2, Math.min(4, 2 + tables.size() / 15));
        for (int i = 0; i < n; i++) {
            ChefVillager chef = com.mikiya.shabu.registry.ModEntities.CHEF_VILLAGER.get().create(level);
            if (chef == null) {
                return;
            }
            double x = k.minX + 1.0 + random.nextDouble() * Math.max(0.5, k.maxX - k.minX - 2.0);
            double z = k.minZ + 1.0 + random.nextDouble() * Math.max(0.5, k.maxZ - k.minZ - 2.0);
            chef.moveTo(x, k.minY, z, random.nextFloat() * 360.0F, 0.0F);
            chef.setWorkArea(k);
            level.addFreshEntity(chef);
            chefs.add(chef.getUUID());
        }
    }

    private void tickChefs() {
        boolean cooking = kitchen.pendingDishes() > 0;
        ServerLevel level = level();
        for (UUID id : chefs) {
            if (level.getEntity(id) instanceof ChefVillager c && c.isCooking() != cooking) {
                c.setCooking(cooking);
            }
        }
    }

    private void discardChefs() {
        ServerLevel level = level();
        for (UUID id : chefs) {
            Entity e = level.getEntity(id);
            if (e != null) {
                e.discard();
            }
        }
        chefs.clear();
    }

    // ------------------------------------------------------------------ boss bar / scoreboard / titles

    private String formatTime(int ticks) {
        int s = (ticks + 19) / 20;
        return String.format("%02d:%02d", s / 60, s % 60);
    }

    /** Keeps the leaderboard's player names fresh (the clock lives on the HUD; no boss bar). */
    private void syncPlayers() {
        for (ServerPlayer p : onlineParticipants()) {
            leaderboard.setName(p.getUUID(), p.getGameProfile().getName());
        }
    }

    private void setupScoreboard() {
        Scoreboard sb = server.getScoreboard();
        Objective old = sb.getObjective(OBJECTIVE);
        if (old != null) {
            sb.removeObjective(old);
        }
        previousSidebar = sb.getDisplayObjective(Scoreboard.DISPLAY_SLOT_SIDEBAR);
        objective = sb.addObjective(OBJECTIVE, ObjectiveCriteria.DUMMY,
                Component.literal("Shabu Tips").withStyle(ChatFormatting.GOLD), ObjectiveCriteria.RenderType.INTEGER);
        sb.setDisplayObjective(Scoreboard.DISPLAY_SLOT_SIDEBAR, objective);
        updateScoreboard();
    }

    private void updateScoreboard() {
        if (objective == null) {
            return;
        }
        Scoreboard sb = server.getScoreboard();
        for (UUID id : participants) {
            sb.getOrCreatePlayerScore(leaderboard.name(id), objective).setScore(leaderboard.tips(id));
        }
        sb.getOrCreatePlayerScore("Team total", objective).setScore(totalTips);
    }

    private void removeScoreboard() {
        if (objective == null) {
            return;
        }
        Scoreboard sb = server.getScoreboard();
        sb.removeObjective(objective);
        if (previousSidebar != null && sb.getObjective(previousSidebar.getName()) == previousSidebar
                && sb.getDisplayObjective(Scoreboard.DISPLAY_SLOT_SIDEBAR) == null) {
            sb.setDisplayObjective(Scoreboard.DISPLAY_SLOT_SIDEBAR, previousSidebar);
        }
        objective = null;
    }

    private void title(Component title, Component subtitle, int in, int stay, int out) {
        for (ServerPlayer p : onlineParticipants()) {
            p.connection.send(new ClientboundSetTitlesAnimationPacket(in, stay, out));
            p.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
            p.connection.send(new ClientboundSetTitleTextPacket(title));
        }
    }

    // ------------------------------------------------------------------ end

    /** Ends the game: cleans the world, shows the results and records all-time bests. Idempotent. */
    public void finish(boolean early) {
        if (finished) {
            return;
        }
        finished = true;
        endedEarly = early;
        pendingBreaks.clear();
        if (debug != null) {
            debug.onFinishing(this);
        }
        events.finish();
        stars = StarRating.stars(totalTips, tables.size(), participantCount(), shift);
        removeScoreboard();
        cleanupWorld();
        buildResults();
        if (!early && stars >= 3) {
            launchFireworks();
        }
        for (ServerPlayer p : onlineParticipants()) {
            for (Component line : lastResults) {
                p.sendSystemMessage(line);
            }
        }
        if (debug != null) {
            debug.onFinish(this, early);
        }
        Component starTitle = starsComponent(stars);
        title(early ? Component.literal("Game ended").withStyle(ChatFormatting.GOLD) : starTitle,
                Component.literal((early ? "" : "Time's up! ") + "Team tips: " + totalTips + " coins · "
                        + shift.displayName + (early ? " · " + stars + " star" + (stars == 1 ? "" : "s") : "")),
                10, 100, 30);
        for (ServerPlayer p : onlineParticipants()) {
            ShabuNetwork.sendClear(p);
        }
        sendResultsToParticipants();
    }

    /** "★★★": earned stars gold, empty stars gray, a hidden 4th star in light purple. */
    public static Component starsComponent(int stars) {
        net.minecraft.network.chat.MutableComponent c = Component.empty();
        for (int i = 0; i < 3; i++) {
            c.append(Component.literal("★").withStyle(i < stars ? ChatFormatting.GOLD : ChatFormatting.DARK_GRAY,
                    ChatFormatting.BOLD));
        }
        if (stars >= 4) {
            c.append(Component.literal("★").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD));
        }
        return c;
    }

    /** Fireworks over the break room and every online participant (3 stars or more). */
    private void launchFireworks() {
        ServerLevel level = level();
        List<net.minecraft.world.phys.Vec3> spots = new ArrayList<>();
        AABB room = layout.breakRoom();
        if (room != null) {
            net.minecraft.world.phys.Vec3 c = room.getCenter();
            for (int i = 0; i < 4; i++) {
                spots.add(new net.minecraft.world.phys.Vec3(c.x + (random.nextDouble() - 0.5) * (room.getXsize() - 1),
                        room.minY + 1.0, c.z + (random.nextDouble() - 0.5) * (room.getZsize() - 1)));
            }
        }
        for (ServerPlayer p : onlineParticipants()) {
            for (int i = 0; i < 3; i++) {
                spots.add(new net.minecraft.world.phys.Vec3(p.getX() + (random.nextDouble() - 0.5) * 4.0, p.getY(),
                        p.getZ() + (random.nextDouble() - 0.5) * 4.0));
            }
        }
        int[][] palette = {{0xFFD34D, 0xFF5A5A}, {0x7EC850, 0xFFFFFF}, {0x8CE8FF, 0xFF7EC8}, {0xFFB030, 0xFFFFFF}};
        for (net.minecraft.world.phys.Vec3 v : spots) {
            ItemStack rocket = new ItemStack(net.minecraft.world.item.Items.FIREWORK_ROCKET);
            net.minecraft.nbt.CompoundTag fw = rocket.getOrCreateTagElement("Fireworks");
            fw.putByte("Flight", (byte) (1 + random.nextInt(2)));
            net.minecraft.nbt.ListTag exps = new net.minecraft.nbt.ListTag();
            net.minecraft.nbt.CompoundTag e = new net.minecraft.nbt.CompoundTag();
            e.putByte("Type", (byte) random.nextInt(5));
            e.putIntArray("Colors", palette[random.nextInt(palette.length)]);
            e.putBoolean("Flicker", random.nextBoolean());
            exps.add(e);
            fw.put("Explosions", exps);
            level.addFreshEntity(new net.minecraft.world.entity.projectile.FireworkRocketEntity(level, v.x, v.y, v.z,
                    rocket));
        }
    }

    /** Removes everything this session spawned or caused. */
    public void cleanupWorld() {
        for (ServerPlayer p : onlineParticipants()) {
            CarryRules.clearServiceItems(p);
        }
        hostQueue.clear();
        events.cleanup();
        discardChefs();
        for (CustomerGroup g : groups) {
            for (UUID m : g.members()) {
                Entity e = level().getEntity(m);
                if (e != null) {
                    e.discard();
                }
            }
        }
        GameManager.cleanupRestaurant(server, layout);
        groupsById.clear();
        leaving.clear();
        messes.clear();
        missingSeconds.clear();
        vanished.clear();
        for (TableRuntime t : tables) {
            t.setGroup(null);
            t.setState(TableState.CLEAN);
            t.dishes().clear();
        }
    }

    private void buildResults() {
        lastResults.clear();
        lastResults.add(Component.literal("=== Shabu Rush results" + (endedEarly ? " (ended early)" : "") + " ===")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        lastResults.add(Component.literal("Team tips: " + totalTips + " coins · Tables served: "
                + tablesServedCount + " · Missed: " + missedTables).withStyle(ChatFormatting.YELLOW));
        lastResults.add(Component.literal(shift.displayName + " · ").withStyle(ChatFormatting.YELLOW)
                .append(starsComponent(stars)).append(Component.literal(" · Best combo x" + maxComboMultiplier
                        + " (" + maxComboStreak + " in a row) · Bonuses " + (bonusTips >= 0 ? "+" : "") + bonusTips)
                        .withStyle(ChatFormatting.YELLOW)));
        addCategory("Most messes cleaned", leaderboard.topMessesCleaned(3), "", "");
        addCategory("Fastest usher", leaderboard.topUsher(3), "s avg", "%.1f");
        addCategory("Fastest food runner", leaderboard.topDelivery(3), "s avg", "%.1f");
        addCategory("Most tips per table", leaderboard.topTipsPerTable(3), " coins/table", "%.1f");
        addCategory("Most dishes run", leaderboard.topDishesRun(3), "", "");
        addCategory("Most tables seated", leaderboard.topTablesSeated(3), "", "");
        addCategory("Most plates bussed", leaderboard.topPlatesBussed(3), "", "");
        ServerLevel level = level();
        LeaderboardSavedData data = LeaderboardSavedData.get(level);
        record Cat(String key, String label, List<Leaderboard.Entry> top, boolean higher) {
        }
        for (Cat c : List.of(
                new Cat(Leaderboard.CAT_MESSES, "Most messes cleaned", leaderboard.topMessesCleaned(1), true),
                new Cat(Leaderboard.CAT_USHER, "Fastest usher", leaderboard.topUsher(1), false),
                new Cat(Leaderboard.CAT_DELIVERY, "Fastest food runner", leaderboard.topDelivery(1), false),
                new Cat(Leaderboard.CAT_TIPS, "Most tips per table", leaderboard.topTipsPerTable(1), true),
                new Cat(Leaderboard.CAT_DISHES_RUN, "Most dishes run", leaderboard.topDishesRun(1), true),
                new Cat(Leaderboard.CAT_TABLES_SEATED, "Most tables seated", leaderboard.topTablesSeated(1), true),
                new Cat(Leaderboard.CAT_PLATES_BUSSED, "Most plates bussed", leaderboard.topPlatesBussed(1),
                        true))) {
            if (!c.top().isEmpty()) {
                Leaderboard.Entry e = c.top().get(0);
                if (data.offer(c.key(), e.name(), e.value(), c.higher())) {
                    lastResults.add(Component.literal("New all-time record - " + c.label() + ": " + e.name() + " ("
                            + String.format("%.1f", e.value()) + ")").withStyle(ChatFormatting.LIGHT_PURPLE));
                }
            }
        }
        if (!endedEarly) {
            StringBuilder who = new StringBuilder();
            for (UUID id : participants) {
                who.append(who.length() > 0 ? ", " : "").append(leaderboard.name(id));
            }
            String holder = who.length() == 0 ? "Self-test" : who.toString();
            String key = shift.name().toLowerCase(java.util.Locale.ROOT);
            Double prevStars = data.getRecord(Leaderboard.CAT_BEST_STARS + key);
            if (data.offer(Leaderboard.CAT_BEST_STARS + key, holder, stars, true)) {
                lastResults.add(Component.literal("New best rating for " + shift.displayName + ": ")
                        .withStyle(ChatFormatting.LIGHT_PURPLE).append(starsComponent(stars)));
            }
            if (data.offer(Leaderboard.CAT_BEST_SCORE + key, holder, totalTips, true)) {
                lastResults.add(Component.literal("New best score for " + shift.displayName + ": " + totalTips
                        + " coins").withStyle(ChatFormatting.LIGHT_PURPLE));
            }
        }
    }

    private void addCategory(String title, List<Leaderboard.Entry> top, String unit, String fmt) {
        if (top.isEmpty()) {
            return;
        }
        lastResults.add(Component.literal(title + ":").withStyle(ChatFormatting.AQUA));
        int rank = 1;
        for (Leaderboard.Entry e : top) {
            String v = fmt.isEmpty() ? String.valueOf((int) e.value()) : String.format(fmt, e.value());
            lastResults.add(Component.literal("  " + rank++ + ". " + e.name() + " - " + v + unit)
                    .withStyle(ChatFormatting.WHITE));
        }
    }

    /** Lines for /shabu status. */
    public List<String> statusLines() {
        List<String> lines = new ArrayList<>();
        if (finished) {
            lines.add("Last game finished. Team tips: " + totalTips);
            return lines;
        }
        if (countdown > 0) {
            lines.add("Game starting...");
            return lines;
        }
        lines.add("Game running (" + shift.displayName + "): " + formatTime(ticksRemaining()) + " left, total tips "
                + totalTips + ", combo x" + combo.multiplier() + " (" + combo.streak() + "), players "
                + participants.size());
        Map<TableState, Integer> counts = new java.util.EnumMap<>(TableState.class);
        for (TableRuntime t : tables) {
            counts.merge(t.state(), 1, Integer::sum);
        }
        StringBuilder sb = new StringBuilder("Tables: ");
        for (TableState s : TableState.values()) {
            sb.append(s.name().toLowerCase().replace('_', ' ')).append('=').append(counts.getOrDefault(s, 0)).append(' ');
        }
        lines.add(sb.toString().trim());
        lines.add("Tables served " + tablesServedCount + ", missed " + missedTables);
        lines.add("Queue " + hostQueue.size() + ", clean plates " + kitchen.cleanPlates() + ", cooking backlog "
                + kitchen.pendingDishes() + ", deliveries " + deliveries + ", plates bussed " + platesBussed);
        return lines;
    }

    /** v3 UI: sends the end-of-shift results screen data to the online participants (read-only use of this session). */
    public void sendResultsToParticipants() {
        try {
            com.mikiya.shabu.net.ShiftResultsBuilder.send(onlineParticipants(),
                    com.mikiya.shabu.net.ShiftResultsBuilder.build(this, maxComboMultiplier, new ArrayList<>(participants)));
        } catch (RuntimeException e) {
            noteException(e);
        }
    }
}
