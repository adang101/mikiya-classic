package com.mikiya.shabu.game;

import com.mikiya.shabu.block.MessBlock;
import com.mikiya.shabu.entity.CustomerState;
import com.mikiya.shabu.entity.CustomerVillager;
import com.mikiya.shabu.entity.ErrandType;
import com.mikiya.shabu.structure.RestaurantLayout;
import com.mikiya.shabu.structure.RestaurantService;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Developer self-test driver ({@code /shabu selftest}). It plays a whole shortened game without any player: it
 * auto-confirms orders, auto-fulfils requests, auto-seats lost customers and auto-cleans messes and dirty dishes
 * through the same code paths players use, and logs everything with a {@code [selftest]} prefix so a developer can
 * verify the game loop on a dedicated server from the log alone.
 *
 * <p>Nothing here runs in normal play: {@link GameSession} only calls into this class when a self-test instance was
 * attached with {@code enableDebug}, which only {@link GameManager#startSelfTest} does.
 */
public final class SelfTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("mikiya/selftest");
    private static final String P = "[selftest] ";

    public static final int DEFAULT_SECONDS = 300;
    public static final int MIN_SECONDS = 30;
    public static final int MAX_SECONDS = GameTuning.DURATION_TICKS / 20;

    // automation delays (ticks)
    private static final int ORDER_DELAY = 100;
    private static final int REQUEST_DELAY = 200;
    private static final int USHER_DELAY = 400;
    private static final int MESS_DELAY = 100;
    private static final int DISH_DELAY = 200;
    private static final int PROGRESS_EVERY = 600;
    private static final int HOST_DELAY = 100;
    private static final int RING_DELAY = 60;
    private static final int PASS_PICKUP_DELAY = 60;

    private final MinecraftServer server;
    private final List<ChunkPos> forcedChunks = new ArrayList<>();
    @Nullable
    private GameSession session;
    private long buildMillis = -1;
    private boolean built;
    private boolean quiet;
    private boolean summarised;

    private final Map<Integer, Long> readySince = new HashMap<>();
    private final Map<Integer, Long> dirtySince = new HashMap<>();
    private final Map<UUID, Long> lostSince = new HashMap<>();
    private final Set<UUID> ushered = new HashSet<>();
    private final Map<BlockPos, Long> passSeen = new HashMap<>();
    private final Map<Integer, TableState> lastStates = new HashMap<>();
    private final Map<TableState, Integer> finalStates = new EnumMap<>(TableState.class);

    // counters for the summary
    private int groupsQueued;
    private int groupsSeatedHost;
    private int groupsWalkedOut;
    private int slipsRungIn;
    private int dishesReady;
    private int deliveriesFailed;
    private int platesBussed;
    private int villagersSpawned;
    private int lostSpawned;
    private int seatedWalked;
    private int seatedUshered;
    private int seatedFallback;
    private int orders;
    private int requests;
    private int requestUnits;
    private int requestsFilled;
    private int errands;
    private int errandsArrived;
    private int messesCreated;
    private int messesCleaned;
    private int groupsLeft;
    private int tablesCycled;
    private int vanished;
    private int exceptions;
    private int combosLost;
    private int eventLines;

    public SelfTest(MinecraftServer server) {
        this.server = server;
    }

    // ------------------------------------------------------------------ setup

    /** Builds a restaurant near the world spawn when none exists yet. @return null on success, else the reason */
    @Nullable
    String prepareRestaurant(GameManager manager, int tables) {
        RestaurantLayout existing = manager.layout();
        if (existing != null) {
            LOGGER.info(P + "using the existing restaurant ({} tables, origin {})", existing.tables().size(),
                    existing.origin());
            return null;
        }
        ServerLevel level = server.overworld();
        BlockPos spawn = level.getSharedSpawnPos();
        int x = spawn.getX() + 40;
        int z = spawn.getZ();
        level.getChunk(x >> 4, z >> 4); // generate/load so the height lookup is real
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos origin = new BlockPos(x, y, z);
        long start = System.nanoTime();
        String error = RestaurantService.buildAt(server, origin, Direction.EAST, tables);
        buildMillis = (System.nanoTime() - start) / 1_000_000L;
        if (error != null) {
            return error;
        }
        built = true;
        LOGGER.info(P + "restaurant built at {} facing east, {} tables requested, build time {} ms", origin, tables,
                buildMillis);
        return null;
    }

    /** Force-loads every chunk of the restaurant (plus a margin) so it keeps ticking without players. */
    void forceLoad(RestaurantLayout layout) {
        ServerLevel level = server.overworld();
        var bounds = layout.bounds();
        if (bounds == null) {
            return;
        }
        var b = bounds.inflate(8.0);
        for (int cx = (int) Math.floor(b.minX) >> 4; cx <= (int) Math.floor(b.maxX) >> 4; cx++) {
            for (int cz = (int) Math.floor(b.minZ) >> 4; cz <= (int) Math.floor(b.maxZ) >> 4; cz++) {
                if (level.setChunkForced(cx, cz, true)) {
                    forcedChunks.add(new ChunkPos(cx, cz));
                }
            }
        }
        LOGGER.info(P + "force-loaded {} chunks", forcedChunks.size());
    }

    void started(GameSession session, int seconds) {
        this.session = session;
        for (TableRuntime t : session.tables()) {
            lastStates.put(t.number(), t.state());
        }
        LOGGER.info(P + "chefs spawned: {}", session.chefIds().size());
        LOGGER.info(P + "START tables={} duration={}s stay={}s shift={} restaurantBuilt={} buildMillis={}",
                session.tables().size(), seconds, session.stayTicks() / 20, session.shift(), built, buildMillis);
    }

    // ------------------------------------------------------------------ logging helpers

    private void log(String msg, Object... args) {
        if (quiet) {
            return;
        }
        long now = session == null ? 0 : session.ticksElapsed();
        Object[] all = new Object[args.length + 1];
        all[0] = String.format("%.1f", now / 20.0);
        System.arraycopy(args, 0, all, 1, args.length);
        LOGGER.info(P + "t={}s " + msg, all);
    }

    // ------------------------------------------------------------------ hooks called by GameSession

    void onTableState(TableRuntime t, TableState from, TableState to) {
        lastStates.put(t.number(), to);
        if (to == TableState.READY_TO_ORDER) {
            readySince.put(t.number(), tick());
        } else if (to == TableState.DIRTY) {
            dirtySince.put(t.number(), tick());
        }
        if (from == TableState.DIRTY && to == TableState.CLEAN && !quiet) {
            tablesCycled++;
        }
        log("table {} state {} -> {}", t.number(), from, to);
    }

    void onGroupQueued(CustomerGroup g, int size) {
        groupsQueued++;
        villagersSpawned += size;
        log("group queued{} size={} wants={}/{} queue={}", g.isVip() ? " (VIP)" : "", size, g.desiredTier(), g.desiredSoup(),
                session == null ? 0 : session.hostQueue().size());
    }

    void onGroupSeatedByHost(TableRuntime t, CustomerGroup g, int size, int lost, long waitedTicks) {
        groupsSeatedHost++;
        lostSpawned += lost;
        log("group seated by host table={} size={} lost={} waited={}s", t.number(), size, lost,
                String.format("%.1f", waitedTicks / 20.0));
    }

    void onWalkOut(CustomerGroup g) {
        groupsWalkedOut++;
        log("group WALKED OUT of the queue size={}", g.members().size());
    }

    void onRungIn(TableRuntime t, CustomerGroup g) {
        slipsRungIn++;
        log("order rung in table={}", t.number());
    }

    void onDishReady(int table, Item item) {
        dishesReady++;
        log("order up table={} item={} cleanPlates={}", table, FoodMenu.shortName(item),
                session == null ? 0 : session.kitchen().cleanPlates());
    }

    void onPlatesBussed(int plates) {
        platesBussed += plates;
        log("plates bussed {} (clean pool {})", plates, session == null ? 0 : session.kitchen().cleanPlates());
    }

    void onSeated(TableRuntime t, CustomerGroup g, CustomerVillager v, @Nullable ServerPlayer usher, long ticksSinceSpawn) {
        boolean auto = ushered.remove(v.getUUID());
        String how;
        if (auto || usher != null) {
            seatedUshered++;
            how = auto ? "ushered(auto)" : "ushered(player)";
        } else {
            seatedWalked++;
            how = "walked";
        }
        lostSince.remove(v.getUUID());
        log("seat event table={} villager={} {} after {}s ({}/{} seated)", t.number(), shortId(v.getUUID()), how,
                String.format("%.1f", ticksSinceSpawn / 20.0), g.seated().size(), g.members().size());
    }

    void onSeatFallback(TableRuntime t, CustomerGroup g, int unseated) {
        seatedFallback += unseated;
        log("seat FALLBACK table={} unseated={} (stay timer started anyway)", t.number(), unseated);
    }

    void onOrderTaken(TableRuntime t, CustomerGroup g, MenuTier tier, SoupBase soup, boolean correct) {
        orders++;
        log("order taken table={} tier={} soup={} correct={}", t.number(), tier, soup, correct);
    }

    void onRequest(CustomerGroup g, Map<Item, Integer> counts) {
        requests++;
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Item, Integer> e : counts.entrySet()) {
            requestUnits += e.getValue();
            sb.append(' ').append(FoodMenu.shortName(e.getKey())).append('x').append(e.getValue());
        }
        log("request table={}{}", g.tableNumber(), sb);
    }

    void onDelivered(TableRuntime t, CustomerGroup g, Item item, long waitedTicks) {
        requestsFilled++;
        log("delivery table={} item={} waited={}s", t.number(), FoodMenu.shortName(item),
                String.format("%.1f", waitedTicks / 20.0));
    }

    void onErrandStarted(CustomerGroup g, CustomerVillager v, ErrandType type) {
        errands++;
        log("errand start table={} villager={} type={}", g.tableNumber(), shortId(v.getUUID()), type);
    }

    void onErrandArrived(CustomerGroup g, CustomerVillager v, ErrandType type) {
        errandsArrived++;
        log("errand arrived table={} villager={} type={}", g.tableNumber(), shortId(v.getUUID()), type);
    }

    void onMessCreated(BlockPos pos) {
        messesCreated++;
        log("mess created at {}", pos.toShortString());
    }

    void onMessCleaned(BlockPos pos, boolean byActor) {
        messesCleaned++;
        log("mess cleaned at {} ({})", pos.toShortString(), byActor ? "player" : "auto/other");
    }

    void onLeaving(TableRuntime t, CustomerGroup g, @Nullable MenuTier tier, int tip) {
        groupsLeft++;
        log("group leaving table={} members={} tier={} satisfaction={}", t.number(), g.members().size(), tier,
                String.format("%.2f", g.satisfaction().get()));
    }

    void onTip(TableRuntime t, CustomerGroup g, int tip, int servers) {
        log("tip table={} coins={} servers={}", t.number(), tip, servers);
    }

    void onMemberVanished(TableRuntime t, CustomerGroup g, UUID id) {
        vanished++;
        log("WARN member vanished table={} villager={}", t.number(), shortId(id));
    }

    void onComboLost(String why, int streak) {
        combosLost++;
        log("COMBO LOST ({}) after a streak of {}", why, streak);
    }

    void onTipMultipliers(int rawTip, boolean vip, int comboMult) {
        log("tip multipliers raw={} vip={} combo=x{}", rawTip, vip, comboMult);
    }

    void onEvent(String msg) {
        eventLines++;
        log("EVENT {}", msg);
    }

    void noteException(RuntimeException e) {
        exceptions++;
        LOGGER.error(P + "EXCEPTION caught in game loop: {}", e.toString(), e);
    }

    /** First thing of {@code finish()}: snapshot the table states before the cleanup resets them. */
    void onFinishing(GameSession s) {
        finalStates.clear();
        for (TableRuntime t : s.tables()) {
            finalStates.merge(t.state(), 1, Integer::sum);
        }
        quiet = true;
    }

    void onFinish(GameSession s, boolean early) {
        quiet = false;
        releaseChunks();
        if (summarised) {
            return;
        }
        summarised = true;
        endCheck(s);
        KitchenRuntime k = s.kitchen();
        LOGGER.info(P + "FRONT-OF-HOUSE groupsQueued={} groupsSeated={} groupsWalkedOut={} slipsRungIn={} "
                        + "dishesCooked={} dishesOnPass={} plateStalls={} stallSeconds={} deliveries={} "
                        + "deliveriesFailed={} platesBussed={} platesWashed={} cleanPlatesLeft={} "
                        + "platesLost={} dishesLost={} queueLeft={}",
                groupsQueued, groupsSeatedHost, groupsWalkedOut, slipsRungIn, k.dishesCooked(), dishesReady,
                k.plateStalls(), k.stallTicks() / 20, s.deliveries(), deliveriesFailed, platesBussed,
                k.platesWashed(), k.cleanPlates(), s.platesLost(), s.dishesLost(), s.hostQueue().size());
        ShiftType shiftType = s.shift();
        int[] th = StarRating.thresholds(s.tables().size(), s.participantCount(), shiftType);
        LOGGER.info(P + "SHIFT shift={} stars={} totalTips={} baseTipsNoCombo={} bonusTips={} comboMax=x{} streakMax={} "
                        + "combosLost={} thresholds={} (1-4 stars) tipsPerTableMeasured={} arrivalScale={}",
                shiftType, s.stars(), s.totalTips(), s.baseTips(), s.bonusTips(), s.maxComboMultiplier(),
                s.maxComboStreak(), combosLost, java.util.Arrays.toString(th),
                String.format("%.1f", s.totalTips() / (double) Math.max(1, s.tables().size())),
                String.format("%.2f", s.arrivalRateScale()));
        LOGGER.info(P + "EVENTS {}", s.events().summary());
        LOGGER.info(P + "SUMMARY {} groupsQueued={} villagersSpawned={} lostSpawned={} seatedWalked={} "
                        + "seatedUshered={} seatedFallback={} orders={} requests={} requestUnits={} "
                        + "requestsFilled={} errands={} errandsArrived={} messesCreated={} messesCleaned={} "
                        + "groupsLeft={} tablesCycled={} totalTips={} exceptions={} vanishedMembers={} "
                        + "buildMillis={} finalTableStates={}",
                early ? "(ended early)" : "(completed)", groupsQueued, villagersSpawned, lostSpawned, seatedWalked,
                seatedUshered, seatedFallback, orders, requests, requestUnits, requestsFilled, errands,
                errandsArrived, messesCreated, messesCleaned, groupsLeft, tablesCycled, s.totalTips(), exceptions,
                vanished, buildMillis, finalStates);
    }

    /** Counts leftover customers, seat entities and mess blocks inside the restaurant bounds after cleanup. */
    private void endCheck(GameSession s) {
        try {
            ServerLevel level = s.level();
            var bounds = s.layout().bounds();
            if (bounds == null) {
                return;
            }
            var b = bounds.inflate(4.0);
            int customers = level.getEntitiesOfClass(CustomerVillager.class, b).size();
            int seats = level.getEntitiesOfClass(com.mikiya.shabu.entity.SeatEntity.class, b).size();
            int chefs = 0;
            int inspectors = 0;
            for (com.mikiya.shabu.entity.ChefVillager c : level.getEntitiesOfClass(
                    com.mikiya.shabu.entity.ChefVillager.class, b.inflate(40.0))) {
                if (c.isInspector()) {
                    inspectors++;
                } else {
                    chefs++;
                }
            }
            int messes = 0;
            for (int x = (int) Math.floor(b.minX); x <= (int) Math.floor(b.maxX); x++) {
                for (int z = (int) Math.floor(b.minZ); z <= (int) Math.floor(b.maxZ); z++) {
                    for (int y = (int) Math.floor(b.minY); y <= (int) Math.floor(b.maxY); y++) {
                        BlockPos p = new BlockPos(x, y, z);
                        if (level.hasChunkAt(p) && level.getBlockState(p).getBlock() instanceof MessBlock) {
                            messes++;
                        }
                    }
                }
            }
            int counterItems = 0;
            java.util.List<BlockPos> counters = new ArrayList<>(s.layout().passCounters());
            counters.addAll(s.layout().serviceCounters());
            for (BlockPos p : counters) {
                if (level.hasChunkAt(p) && level.getBlockEntity(p)
                        instanceof com.mikiya.shabu.block.entity.CounterBlockEntity c && !c.isEmpty()) {
                    counterItems++;
                }
            }
            LOGGER.info(P + "END-CHECK remainingCustomers={} remainingSeatEntities={} remainingMessBlocks={} "
                            + "remainingCounterItems={} remainingChefs={} remainingInspectors={} {}",
                    customers, seats, messes, counterItems, chefs, inspectors,
                    customers + seats + messes + counterItems + chefs + inspectors == 0 ? "OK" : "LEFTOVERS");
        } catch (RuntimeException e) {
            noteException(e);
        }
    }

    private void releaseChunks() {
        ServerLevel level = server.overworld();
        for (ChunkPos p : forcedChunks) {
            level.setChunkForced(p.x, p.z, false);
        }
        if (!forcedChunks.isEmpty()) {
            LOGGER.info(P + "released {} force-loaded chunks", forcedChunks.size());
        }
        forcedChunks.clear();
    }

    // ------------------------------------------------------------------ automation (every tick)

    void tick(GameSession s, long now) {
        if (session == null) {
            session = s;
        }
        try {
            if (now % 20 == 0) {
                autoHost(s, now);
            }
            if (now % 10 == 0) {
                autoRunPass(s, now);
            }
            for (TableRuntime t : s.tables()) {
                CustomerGroup g = t.group();
                if (t.state() == TableState.DINING && g != null && g.hasOrdered() && !g.isRungIn()
                        && now - g.orderTakenAtTick() >= RING_DELAY) {
                    s.ringIn(null, t, now);
                }
                if (t.state() == TableState.READY_TO_ORDER && g != null) {
                    Long since = readySince.get(t.number());
                    if (since != null && now - since >= ORDER_DELAY) {
                        s.confirmOrder(null, g.id(), g.desiredTier(), g.desiredSoup());
                    }
                } else if (t.state() == TableState.DINING && g != null) {
                    autoFulfil(s, t, g, now);
                } else if (t.state() == TableState.DIRTY) {
                    autoCleanDishes(s, t, now);
                }
                if (g != null && t.hasActiveGroup() && now % 20 == 0) {
                    autoUsher(s, t, g, now);
                }
            }
            if (now % 20 == 0) {
                autoCleanMesses(s, now);
            }
            if (now % PROGRESS_EVERY == 0) {
                Map<TableState, Integer> c = new EnumMap<>(TableState.class);
                for (TableRuntime t : s.tables()) {
                    c.merge(t.state(), 1, Integer::sum);
                }
                log("progress tables={} tips={} orders={} filled={} messes(open)={} queue={} cleanPlates={} "
                                + "kitchenBacklog={}", c, s.totalTips(), orders, requestsFilled, s.messes().size(),
                        s.hostQueue().size(), s.kitchen().cleanPlates(), s.kitchen().pendingDishes());
            }
        } catch (RuntimeException e) {
            noteException(e);
        }
    }

    /** The bot host seats the longest waiting group at the first free table that fits once it waited a while. */
    private void autoHost(GameSession s, long now) {
        for (HostQueue.Entry e : new ArrayList<>(s.hostQueue().entries())) {
            if (e.waited(now) < HOST_DELAY) {
                continue;
            }
            for (TableRuntime t : s.freeTablesFor(e.group().members().size())) {
                if (s.hostSeat(null, e.group().id(), t.number()) == null) {
                    break;
                }
            }
        }
    }

    /** The bot runner picks finished dishes off the pass after a short delay and delivers them. */
    private void autoRunPass(GameSession s, long now) {
        ServerLevel level = s.level();
        for (BlockPos pos : s.layout().passCounters()) {
            if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos)
                    instanceof com.mikiya.shabu.block.entity.CounterBlockEntity c) || c.isEmpty()) {
                passSeen.remove(pos);
                continue;
            }
            long since = passSeen.computeIfAbsent(pos.immutable(), k -> now);
            if (now - since < PASS_PICKUP_DELAY) {
                continue;
            }
            passSeen.remove(pos);
            net.minecraft.world.item.ItemStack dish = c.take();
            String error = s.deliverPlatedDish(null, dish, now);
            if (error != null) {
                deliveriesFailed++;
                log("delivery FAILED table={} ({})", com.mikiya.shabu.item.ServiceItems.table(dish), error);
            }
        }
    }

    private void autoFulfil(GameSession s, TableRuntime t, CustomerGroup g, long now) {
        for (Order o : new ArrayList<>(g.orders())) {
            // kitchen-made dishes reach the table through the pass (autoRunPass); only self-serve items are faked
            if (!o.isFulfilled() && FoodMenu.isSelfServe(o.item()) && now - o.requestedAtTick() >= REQUEST_DELAY) {
                while (!o.isFulfilled()) {
                    s.completeDelivery(null, t, g, o, now);
                }
            }
        }
    }

    private void autoUsher(GameSession s, TableRuntime t, CustomerGroup g, long now) {
        ServerLevel level = s.level();
        for (UUID id : new ArrayList<>(g.members())) {
            if (!(level.getEntity(id) instanceof CustomerVillager v) || g.seated().contains(id)) {
                continue;
            }
            if (v.state() != CustomerState.LOST_WANDERING && !v.isLost()) {
                lostSince.remove(id);
                continue;
            }
            long since = lostSince.computeIfAbsent(id, k -> now);
            if (now - since < USHER_DELAY) {
                continue;
            }
            for (BlockPos seat : t.info().seatPositions()) {
                if (v.isSeatFreeFor(seat)) {
                    ushered.add(id);
                    // same tail as CustomerVillager.usherTo: sit down, then fire the seated hook (usher = null)
                    v.forceSit(seat);
                    CustomerHooks.get().onSeated(v, seat, null);
                    break;
                }
            }
        }
    }

    private void autoCleanMesses(GameSession s, long now) {
        ServerLevel level = s.level();
        for (Map.Entry<BlockPos, Long> e : new ArrayList<>(s.messes().entrySet())) {
            // half of the messes near the inspector are cleaned at once, the rest at the normal pace (so the
            // inspector sometimes finds a mess and the penalty path is exercised too)
            boolean nearInspector = s.events().nearInspector(e.getKey()) && (e.getKey().hashCode() & 1) == 0;
            if (now - e.getValue() >= (nearInspector ? 30 : MESS_DELAY)) {
                breakMess(s, level, e.getKey());
            }
        }
    }

    private void autoCleanDishes(GameSession s, TableRuntime t, long now) {
        Long since = dirtySince.get(t.number());
        if (since == null || now - since < DISH_DELAY) {
            return;
        }
        ServerLevel level = s.level();
        for (BlockPos p : new ArrayList<>(t.dishes())) {
            breakMess(s, level, p);
        }
    }

    /** Removes the block and reports it exactly like a player break would ({@code onBlockBreak}). */
    private void breakMess(GameSession s, ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof MessBlock)) {
            return;
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        s.onBlockBreak(null, pos, state);
    }

    private long tick() {
        return session == null ? 0 : session.ticksElapsed();
    }

    private static String shortId(UUID id) {
        return id.toString().substring(0, 8);
    }
}
