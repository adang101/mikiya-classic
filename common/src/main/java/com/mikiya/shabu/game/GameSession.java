package com.mikiya.shabu.game;

import com.mikiya.shabu.block.BarBlock;
import com.mikiya.shabu.block.DirtyDishesBlock;
import com.mikiya.shabu.block.MessBlock;
import com.mikiya.shabu.block.entity.BarBlockEntity;
import com.mikiya.shabu.block.entity.HotPotBlockEntity;
import com.mikiya.shabu.entity.CustomerVillager;
import com.mikiya.shabu.entity.ErrandType;
import com.mikiya.shabu.menu.MenuSelectMenu;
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
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Entity;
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

/** One 20-minute Shabu Rush game: owns the tables, groups, stats, boss bar and scoreboard. */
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
    private final ServerBossEvent bar = new ServerBossEvent(Component.literal("Shabu Rush"),
            BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);

    private final int durationTicks;
    private final int stayTicks;
    /** Non-null only in the developer self-test mode (see {@link SelfTest}); all hooks are guarded by it. */
    @Nullable
    private SelfTest debug;
    private final List<PendingBreak> pendingBreaks = new ArrayList<>();
    private final Map<UUID, Integer> missingSeconds = new HashMap<>();
    private final Set<UUID> vanished = new HashSet<>();
    private int errorCount;

    private record PendingBreak(BlockPos pos, @Nullable UUID player, boolean tracked, boolean credit) {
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
        this(server, layout, players, GameTuning.DURATION_TICKS);
    }

    /** @param durationTicks game length; stay time is scaled proportionally when it differs from the default */
    public GameSession(MinecraftServer server, RestaurantLayout layout, List<ServerPlayer> players,
                       int durationTicks) {
        this.server = server;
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
        bar.setProgress(1.0F);
        bar.setName(Component.literal("Shabu Rush - get ready!"));
        setupScoreboard();
        syncPlayers();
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
        if (ticksElapsed % 20 == 0) {
            perSecond(now);
        }
        if (ticksElapsed % 100 == 0) {
            GameManager.discardStrayCustomers(level(),
                    v -> groupsById.containsKey(v.groupId()) && !vanished.contains(v.getUUID()));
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
                    Component.literal("Seat guests, take orders, serve food!"), 0, 30, 10);
            updateBar();
        }
        if (countdown % 20 == 0) {
            syncPlayers();
        }
    }

    // ------------------------------------------------------------------ arrivals

    private void spawnGroups(long now) {
        if (now < nextGlobalSpawn) {
            return;
        }
        TableRuntime best = null;
        for (TableRuntime t : tables) {
            if (t.state() == TableState.CLEAN && now >= t.readyAtTick()
                    && (best == null || t.readyAtTick() < best.readyAtTick())) {
                best = t;
            }
        }
        if (best != null && spawnGroup(best, now)) {
            nextGlobalSpawn = now + between(GameTuning.GROUP_STAGGER_MIN, GameTuning.GROUP_STAGGER_MAX);
        }
    }

    private boolean spawnGroup(TableRuntime t, long now) {
        BlockPos entrance = layout.entrance();
        ServerLevel level = level();
        TableInfo info = t.info();
        if (entrance == null || !level.hasChunkAt(entrance) || info.seatPositions().isEmpty()) {
            return false;
        }
        t.setState(TableState.WAITING_FOR_GROUP);
        int maxSize = Math.max(1, info.activeSeats());
        int minSize = Math.min(GameTuning.MIN_GROUP_SIZE, maxSize);
        int size = minSize + random.nextInt(maxSize - minSize + 1);
        MenuTier tier = pickTier();
        SoupBase soup = SoupBase.values()[random.nextInt(SoupBase.values().length)];
        CustomerGroup group = new CustomerGroup(info.number(), tier, soup);
        group.setSpawnedAtTick(now);
        groupsById.put(group.id(), group);
        groups.add(group);
        t.setGroup(group);

        List<BlockPos> seats = new ArrayList<>(info.seatPositions());
        Collections.shuffle(seats, new java.util.Random(random.nextLong()));
        int lostCount = 0;
        try {
            for (int i = 0; i < size && i < seats.size(); i++) {
                boolean lost = random.nextDouble() < GameTuning.LOST_CHANCE;
                CustomerVillager v = CustomerVillager.spawn(level, spawnSpot(level, entrance), info.number(),
                        group.id(), lost);
                v.assignSeat(seats.get(i));
                group.members().add(v.getUUID());
                villagerSpawnTick.put(v.getUUID(), now);
                if (lost) {
                    lostCount++;
                }
            }
        } catch (RuntimeException e) {
            // roll back so the table is not stuck in WAITING_FOR_GROUP forever
            noteException(e);
            for (UUID id : group.members()) {
                Entity m = level.getEntity(id);
                if (m != null) {
                    m.discard();
                }
                villagerSpawnTick.remove(id);
            }
            groupsById.remove(group.id());
            groups.remove(group);
            t.setGroup(null);
            t.setState(TableState.CLEAN);
            t.setReadyAtTick(now + between(GameTuning.REARRIVAL_MIN, GameTuning.REARRIVAL_MAX));
            return false;
        }
        t.setState(TableState.SEATING);
        if (debug != null) {
            debug.onGroupSpawned(t, group, group.members().size(), lostCount);
        }
        refreshLabel(t, now);
        return true;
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
        if (t.state() == TableState.DINING) {
            tickDining(t, g, now);
        }
    }

    private void tickDining(TableRuntime t, CustomerGroup g, long now) {
        boolean changed = false;
        if (now >= g.nextOrderAt()) {
            if (g.outstandingUnits() < GameTuning.MAX_OUTSTANDING_UNITS) {
                createRequest(g, now);
                changed = true;
            }
            g.setNextOrderAt(now + between(GameTuning.ORDER_INTERVAL_MIN, GameTuning.ORDER_INTERVAL_MAX));
        }
        for (Order o : g.orders()) {
            if (!o.isFulfilled() && !o.lateApplied() && now - o.requestedAtTick() > GameTuning.ON_TIME_TICKS) {
                o.markLate();
                g.satisfaction().add(GameTuning.DELIVERY_LATE);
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
        counts.forEach((item, c) -> g.orders().add(new Order(item, c, now)));
        if (debug != null) {
            debug.onRequest(g, counts);
        }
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
        int tip = tier == null ? 0 : Math.round(tier.baseTip() * size * g.satisfaction().tipMultiplier());
        g.orders().clear();
        for (UUID id : g.members()) {
            if (level.getEntity(id) instanceof CustomerVillager v) {
                v.leave();
            }
        }
        if (debug != null) {
            debug.onLeaving(t, g, tier, tip);
        }
        g.setLeftAtTick(now);
        leaving.add(g);
        setSteaming(t.info(), false);
        distributeTip(t, g, tip);
        t.setGroup(null);
        t.dishes().clear();
        placeDishes(t);
        if (t.dishes().isEmpty()) {
            markClean(t, now);
        } else {
            t.setState(TableState.DIRTY);
            refreshLabel(t, now);
        }
    }

    private void distributeTip(TableRuntime t, CustomerGroup g, int tip) {
        List<UUID> servers = new ArrayList<>(g.servers());
        if (debug != null) {
            debug.onTip(t, g, tip, servers.size());
            if (servers.isEmpty() && g.hasOrdered()) {
                // no participants in self-test mode: count the tip so the run exercises the whole cycle
                tablesServedCount++;
                totalTips += tip;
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
                        ? "Table " + t.number() + " tipped you " + amount + " coins (satisfaction " + pct + "%)"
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
        for (int i = 0; i < count; i++) {
            BlockPos p = candidates.get(i);
            level.setBlock(p, ModBlocks.DIRTY_DISHES.get().defaultBlockState(), 3);
            t.dishes().add(p);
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
        t.setState(TableState.CLEAN);
        t.setReadyAtTick(now + between(GameTuning.REARRIVAL_MIN, GameTuning.REARRIVAL_MAX));
        refreshLabel(t, now);
    }

    // ------------------------------------------------------------------ per second housekeeping

    private void perSecond(long now) {
        syncPlayers();
        updateBar();
        updateScoreboard();
        tickMesses();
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
                        t.group().satisfaction().add(GameTuning.MESS_PER_SECOND);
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

    private Component labelFor(TableRuntime t, long now) {
        MutableComponent head = Component.literal("Table " + t.number()).withStyle(ChatFormatting.GOLD,
                ChatFormatting.BOLD);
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
                    return head.append(Component.literal(" · Dining").withStyle(ChatFormatting.GREEN));
                }
                int i = 0;
                for (Map.Entry<String, Integer> e : outstanding.entrySet()) {
                    head.append(Component.literal(i > 0 && i % 3 == 0 ? "\n" : " · ")
                            .withStyle(ChatFormatting.GRAY));
                    head.append(Component.literal(e.getKey() + " ×" + e.getValue())
                            .withStyle(ChatFormatting.AQUA));
                    i++;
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
                if (!leftClick && FoodMenu.isFood(held.getItem())) {
                    deliver(player, t, held, now);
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
        g.setNextOrderAt(now + between(GameTuning.FIRST_ORDER_MIN, GameTuning.FIRST_ORDER_MAX));
        t.setState(TableState.DINING);
        setSteaming(t.info(), true);
        if (debug != null) {
            debug.onOrderTaken(t, g, tier, soup, correct);
        }
        if (player != null) {
            player.displayClientMessage(Component.literal(correct
                    ? "Table " + t.number() + ": perfect order!"
                    : "Table " + t.number() + ": that wasn't what they wanted...")
                    .withStyle(correct ? ChatFormatting.GREEN : ChatFormatting.RED), true);
        }
        refreshLabel(t, now);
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
        if (player != null) {
            leaderboard.addDelivery(player.getUUID(), waited / 20.0);
            g.servers().add(player.getUUID());
        }
        if (waited < GameTuning.ON_TIME_TICKS && !match.lateApplied()) {
            g.satisfaction().add(GameTuning.DELIVERY_ON_TIME);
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
        if (state.getBlock() instanceof DirtyDishesBlock) {
            for (TableRuntime t : tables) {
                if (t.dishes().contains(pos)) {
                    isDish = true;
                    t.setCheckDishes(true);
                }
            }
        }
        boolean tracked = messes.containsKey(pos) || isDish;
        boolean credit = countdown <= 0 && player != null && participants.contains(player.getUUID());
        pendingBreaks.add(new PendingBreak(pos.immutable(), player == null ? null : player.getUUID(), tracked,
                credit));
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

    // ------------------------------------------------------------------ boss bar / scoreboard / titles

    private String formatTime(int ticks) {
        int s = (ticks + 19) / 20;
        return String.format("%02d:%02d", s / 60, s % 60);
    }

    private void updateBar() {
        if (countdown > 0) {
            return;
        }
        bar.setName(Component.literal("Shabu Rush - " + formatTime(ticksRemaining()) + " left · Tips: "
                + totalTips));
        bar.setProgress(Math.max(0.0F, Math.min(1.0F, ticksRemaining() / (float) durationTicks)));
    }

    /** Keeps the boss bar's player set equal to the participants that are currently online. */
    private void syncPlayers() {
        List<ServerPlayer> online = onlineParticipants();
        for (ServerPlayer p : new ArrayList<>(bar.getPlayers())) {
            if (!online.contains(p)) {
                bar.removePlayer(p);
            }
        }
        for (ServerPlayer p : online) {
            if (!bar.getPlayers().contains(p)) {
                bar.addPlayer(p);
            }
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
        bar.removeAllPlayers();
        removeScoreboard();
        cleanupWorld();
        buildResults();
        for (ServerPlayer p : onlineParticipants()) {
            for (Component line : lastResults) {
                p.sendSystemMessage(line);
            }
        }
        if (debug != null) {
            debug.onFinish(this, early);
        }
        title(Component.literal(early ? "Game ended" : "Time's up!").withStyle(ChatFormatting.GOLD),
                Component.literal("Team tips: " + totalTips + " coins"), 10, 80, 20);
    }

    /** Removes everything this session spawned or caused. */
    public void cleanupWorld() {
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
        addCategory("Most messes cleaned", leaderboard.topMessesCleaned(3), "", "");
        addCategory("Fastest usher", leaderboard.topUsher(3), "s avg", "%.1f");
        addCategory("Fastest food runner", leaderboard.topDelivery(3), "s avg", "%.1f");
        addCategory("Most tips per table", leaderboard.topTipsPerTable(3), " coins/table", "%.1f");
        ServerLevel level = level();
        LeaderboardSavedData data = LeaderboardSavedData.get(level);
        record Cat(String key, String label, List<Leaderboard.Entry> top, boolean higher) {
        }
        for (Cat c : List.of(
                new Cat(Leaderboard.CAT_MESSES, "Most messes cleaned", leaderboard.topMessesCleaned(1), true),
                new Cat(Leaderboard.CAT_USHER, "Fastest usher", leaderboard.topUsher(1), false),
                new Cat(Leaderboard.CAT_DELIVERY, "Fastest food runner", leaderboard.topDelivery(1), false),
                new Cat(Leaderboard.CAT_TIPS, "Most tips per table", leaderboard.topTipsPerTable(1), true))) {
            if (!c.top().isEmpty()) {
                Leaderboard.Entry e = c.top().get(0);
                if (data.offer(c.key(), e.name(), e.value(), c.higher())) {
                    lastResults.add(Component.literal("New all-time record - " + c.label() + ": " + e.name() + " ("
                            + String.format("%.1f", e.value()) + ")").withStyle(ChatFormatting.LIGHT_PURPLE));
                }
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
        lines.add("Game running: " + formatTime(ticksRemaining()) + " left, total tips " + totalTips
                + ", players " + participants.size());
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
        return lines;
    }
}
