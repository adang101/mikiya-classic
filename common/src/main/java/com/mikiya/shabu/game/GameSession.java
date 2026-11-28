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

/** One 20-minute Shabu Rush game: owns the tables, groups, stats, boss bar and scoreboard. */
public class GameSession {
    public static final int DURATION_TICKS = GameTuning.DURATION_TICKS;
    public static final String OBJECTIVE = "mikiya_tips";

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
        this.server = server;
        this.layout = layout;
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

    public ServerLevel level() {
        return server.overworld();
    }

    public int ticksElapsed() {
        return ticksElapsed;
    }

    public int ticksRemaining() {
        return Math.max(0, DURATION_TICKS - ticksElapsed);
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
        if (countdown > 0) {
            tickCountdown();
            return;
        }
        ticksElapsed++;
        long now = ticksElapsed;
        spawnGroups(now);
        for (TableRuntime t : tables) {
            tickTable(t, now);
        }
        if (ticksElapsed % 20 == 0) {
            perSecond(now);
        }
        if (ticksElapsed % 100 == 0) {
            GameManager.discardStrayCustomers(level(), groupsById::containsKey);
        }
        if (ticksElapsed >= DURATION_TICKS) {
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
        for (int i = 0; i < size && i < seats.size(); i++) {
            boolean lost = random.nextDouble() < GameTuning.LOST_CHANCE;
            CustomerVillager v = CustomerVillager.spawn(level, spawnSpot(level, entrance), info.number(),
                    group.id(), lost);
            v.assignSeat(seats.get(i));
            group.members().add(v.getUUID());
            villagerSpawnTick.put(v.getUUID(), now);
        }
        t.setState(TableState.SEATING);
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
        }
        if (g.seatedAtTick() >= 0 && now >= g.seatedAtTick() + GameTuning.STAY_TICKS) {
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
                p.displayClientMessage(Component.literal("Table " + t.number() + " tipped you " + amount
                        + " coins (satisfaction " + Math.round(g.satisfaction().get() * 100) + "%)")
                        .withStyle(ChatFormatting.GOLD), true);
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
            if (level.hasChunkAt(p) && level.getBlockState(p).getBlock() instanceof DirtyDishesBlock) {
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
        pruneLeaving(now);
        if (ticksElapsed % 100 == 0) {
            // refresh labels now and then in case a label entity was unloaded/respawned
            for (TableRuntime t : tables) {
                t.setLastLabel("");
                refreshLabel(t, now);
            }
        }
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

    private void confirmOrder(ServerPlayer player, UUID groupId, MenuTier tier, SoupBase soup) {
        CustomerGroup g = groupsById.get(groupId);
        TableRuntime t = g == null ? null : table(g.tableNumber());
        if (finished || t == null || t.group() != g || t.state() != TableState.READY_TO_ORDER) {
            player.displayClientMessage(Component.literal("That order was already taken.")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        long now = ticksElapsed;
        g.choose(tier, soup);
        boolean correct = tier == g.desiredTier() && soup == g.desiredSoup();
        g.satisfaction().add(correct ? GameTuning.MENU_CORRECT : GameTuning.MENU_WRONG);
        g.servers().add(player.getUUID());
        g.setNextOrderAt(now + between(GameTuning.FIRST_ORDER_MIN, GameTuning.FIRST_ORDER_MAX));
        t.setState(TableState.DINING);
        setSteaming(t.info(), true);
        player.displayClientMessage(Component.literal(correct
                ? "Table " + t.number() + ": perfect order!"
                : "Table " + t.number() + ": that wasn't what they wanted...")
                .withStyle(correct ? ChatFormatting.GREEN : ChatFormatting.RED), true);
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
        long waited = now - match.requestedAtTick();
        match.deliverOne();
        leaderboard.addDelivery(player.getUUID(), waited / 20.0);
        g.servers().add(player.getUUID());
        if (waited < GameTuning.ON_TIME_TICKS && !match.lateApplied()) {
            g.satisfaction().add(GameTuning.DELIVERY_ON_TIME);
        }
        if (match.isFulfilled()) {
            g.orders().removeIf(Order::isFulfilled);
        }
        player.displayClientMessage(Component.literal("Delivered to table " + t.number() + " ("
                + String.format("%.1f", waited / 20.0) + "s)").withStyle(ChatFormatting.GREEN), true);
        refreshLabel(t, now);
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

    public void onBlockBreak(ServerPlayer player, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof MessBlock) || finished) {
            return;
        }
        messes.remove(pos);
        if (state.getBlock() instanceof DirtyDishesBlock) {
            for (TableRuntime t : tables) {
                if (t.dishes().contains(pos)) {
                    t.setCheckDishes(true);
                }
            }
        }
        if (countdown <= 0 && participants.contains(player.getUUID())) {
            leaderboard.addMessCleaned(player.getUUID());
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
        bar.setProgress(Math.max(0.0F, Math.min(1.0F, ticksRemaining() / (float) DURATION_TICKS)));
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
        bar.removeAllPlayers();
        removeScoreboard();
        cleanupWorld();
        buildResults();
        for (ServerPlayer p : onlineParticipants()) {
            for (Component line : lastResults) {
                p.sendSystemMessage(line);
            }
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
