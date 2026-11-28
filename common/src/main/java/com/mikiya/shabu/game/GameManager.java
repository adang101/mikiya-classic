package com.mikiya.shabu.game;

import com.mikiya.shabu.block.MessBlock;
import com.mikiya.shabu.block.entity.BarBlockEntity;
import com.mikiya.shabu.block.entity.HotPotBlockEntity;
import com.mikiya.shabu.entity.CustomerVillager;
import com.mikiya.shabu.entity.SeatEntity;
import com.mikiya.shabu.structure.RestaurantLabels;
import com.mikiya.shabu.structure.RestaurantLayout;
import com.mikiya.shabu.structure.RestaurantSavedData;
import com.mikiya.shabu.structure.TableInfo;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/** Per-server singleton holding the restaurant layout and the active session. */
public class GameManager {
    private static final Map<MinecraftServer, GameManager> INSTANCES = new WeakHashMap<>();

    @Nullable
    private GameSession session;
    private final WeakReference<MinecraftServer> server;
    private int tickCounter;

    private GameManager(MinecraftServer server) {
        this.server = new WeakReference<>(server);
    }

    public static synchronized GameManager get(MinecraftServer server) {
        return INSTANCES.computeIfAbsent(server, GameManager::new);
    }

    public boolean isRunning() {
        return session != null && !session.isFinished();
    }

    /** The running session, or null. */
    @Nullable
    public GameSession runningSession() {
        return isRunning() ? session : null;
    }

    /** The running or most recently finished session. */
    @Nullable
    public GameSession session() {
        return session;
    }

    /** The restaurant layout, persisted in {@link RestaurantSavedData}. */
    @Nullable
    public RestaurantLayout layout() {
        MinecraftServer srv = server.get();
        return srv == null ? null : RestaurantSavedData.get(srv).layout();
    }

    public void setLayout(@Nullable RestaurantLayout layout) {
        MinecraftServer srv = server.get();
        if (srv != null) {
            RestaurantSavedData.get(srv).setLayout(layout);
        }
    }

    /** Call after mutating the layout in place (e.g. a respawned label entity). */
    public void markLayoutDirty() {
        MinecraftServer srv = server.get();
        if (srv != null) {
            RestaurantSavedData.get(srv).setDirty();
        }
    }

    // ---- ticking ----

    public void tick() {
        tickCounter++;
        if (session != null && !session.isFinished()) {
            try {
                session.tick();
            } catch (RuntimeException e) {
                session.noteException(e); // never let a game bug take the whole server down
            }
        } else if (tickCounter % 100 == 0) {
            MinecraftServer srv = server.get();
            if (srv != null && layout() != null) {
                discardStrayCustomers(srv.overworld(), v -> false);
            }
        }
    }

    /** Server shutdown: end a running developer self-test so its force-loaded chunks are released. */
    public void onServerStopping() {
        if (session != null && !session.isFinished() && session.debug() != null) {
            session.finish(true);
        }
    }

    /** Server start: remove leftovers of a session that was interrupted by a shutdown. */
    public void onServerStarted() {
        MinecraftServer srv = server.get();
        if (srv == null) {
            return;
        }
        var scoreboard = srv.getScoreboard();
        var objective = scoreboard.getObjective(GameSession.OBJECTIVE);
        if (objective != null) {
            scoreboard.removeObjective(objective);
        }
        RestaurantLayout layout = layout();
        if (layout != null) {
            cleanupRestaurant(srv, layout);
        }
    }

    // ---- game mode entry points ----

    private static boolean inBreakRoom(RestaurantLayout layout, ServerPlayer p) {
        AABB room = layout.breakRoom();
        return room != null && p.level().dimension() == Level.OVERWORLD
                && room.contains(p.getX(), p.getY() + 0.5, p.getZ());
    }

    /** @return null on success, otherwise the reason it could not start */
    @Nullable
    public String tryStart(ServerPlayer issuer, @Nullable Integer tablesArg) {
        MinecraftServer srv = server.get();
        if (srv == null) {
            return "Server not available.";
        }
        if (isRunning()) {
            return "A game is already running.";
        }
        RestaurantLayout layout = layout();
        if (layout == null || layout.tables().isEmpty()) {
            return "There is no restaurant yet. Build one with a Restaurant Deed first.";
        }
        if (layout.breakRoom() == null) {
            return "This restaurant has no break room.";
        }
        if (!inBreakRoom(layout, issuer)) {
            return "You must be inside the Employee Break Room to start the game.";
        }
        List<ServerPlayer> players = new ArrayList<>();
        for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
            if (!p.isSpectator() && inBreakRoom(layout, p)) {
                players.add(p);
            }
        }
        cleanupRestaurant(srv, layout);
        session = new GameSession(srv, layout, players);
        if (tablesArg != null && tablesArg != layout.tables().size()) {
            issuer.displayClientMessage(Component.literal("Note: the table count is fixed when the restaurant is built ("
                    + layout.tables().size() + " tables); ignoring " + tablesArg + "."), false);
        }
        return null;
    }

    /**
     * Developer self-test: builds a restaurant if none exists, force-loads its chunks and starts a session without
     * participants. Console usable. See {@link SelfTest}.
     *
     * @return null on success, otherwise the reason it could not start
     */
    @Nullable
    public String startSelfTest(int tables, int seconds) {
        MinecraftServer srv = server.get();
        if (srv == null) {
            return "Server not available.";
        }
        if (isRunning()) {
            return "A game is already running.";
        }
        SelfTest test = new SelfTest(srv);
        String error = test.prepareRestaurant(this, tables);
        if (error != null) {
            return error;
        }
        RestaurantLayout layout = layout();
        if (layout == null || layout.tables().isEmpty()) {
            return "There is no restaurant.";
        }
        test.forceLoad(layout);
        cleanupRestaurant(srv, layout);
        session = new GameSession(srv, layout, List.of(), seconds * 20);
        session.enableDebug(test);
        test.started(session, seconds);
        return null;
    }

    /** @return null on success, otherwise the reason */
    @Nullable
    public String tryStop(@Nullable ServerPlayer player, boolean op) {
        GameSession s = runningSession();
        if (s == null) {
            return "No game is running.";
        }
        if (!op && (player == null || !s.isParticipant(player.getUUID()))) {
            return "Only participants or operators can end the game.";
        }
        s.finish(true);
        return null;
    }

    /** @return null on success, otherwise the reason */
    @Nullable
    public String tryRestart(ServerPlayer issuer) {
        RestaurantLayout layout = layout();
        if (layout == null || layout.tables().isEmpty()) {
            return "There is no restaurant yet.";
        }
        if (!inBreakRoom(layout, issuer)) {
            return "You must be inside the Employee Break Room to restart the game.";
        }
        GameSession s = runningSession();
        if (s != null) {
            s.finish(true);
        }
        return tryStart(issuer, null);
    }

    public void startGame(ServerPlayer player) {
        report(player, tryStart(player, null));
    }

    public void stopGame(ServerPlayer player) {
        report(player, tryStop(player, player.hasPermissions(2)));
    }

    public void restartGame(ServerPlayer player) {
        report(player, tryRestart(player));
    }

    private static void report(ServerPlayer player, @Nullable String error) {
        if (error != null) {
            player.displayClientMessage(Component.literal(error).withStyle(net.minecraft.ChatFormatting.RED), false);
        }
    }

    /** Human readable status (multi-line). */
    public String statusMessage() {
        if (session == null) {
            return "No game running";
        }
        return String.join("\n", session.statusLines());
    }

    /** Lines for /shabu leaderboard. */
    public List<Component> leaderboardLines(MinecraftServer srv) {
        List<Component> lines = new ArrayList<>();
        if (session != null) {
            lines.add(Component.literal(session.isFinished() ? "== Last game ==" : "== Current game ==")
                    .withStyle(net.minecraft.ChatFormatting.GOLD));
            lines.add(Component.literal("Team tips: " + session.totalTips() + " coins, tables served: "
                    + session.tablesServedCount()));
            Leaderboard lb = session.leaderboard();
            addTop(lines, "Most messes cleaned", lb.topMessesCleaned(3), "");
            addTop(lines, "Fastest usher", lb.topUsher(3), "s");
            addTop(lines, "Fastest food runner", lb.topDelivery(3), "s");
            addTop(lines, "Most tips per table", lb.topTipsPerTable(3), "");
            addTop(lines, "Most dishes run", lb.topDishesRun(3), "");
            addTop(lines, "Most tables seated", lb.topTablesSeated(3), "");
            addTop(lines, "Most plates bussed", lb.topPlatesBussed(3), "");
        } else {
            lines.add(Component.literal("No game played yet."));
        }
        LeaderboardSavedData data = LeaderboardSavedData.get(srv.overworld());
        lines.add(Component.literal("== All-time records ==").withStyle(net.minecraft.ChatFormatting.GOLD));
        record Cat(String key, String label) {
        }
        for (Cat c : List.of(new Cat(Leaderboard.CAT_MESSES, "Most messes cleaned"),
                new Cat(Leaderboard.CAT_USHER, "Fastest usher"),
                new Cat(Leaderboard.CAT_DELIVERY, "Fastest food runner"),
                new Cat(Leaderboard.CAT_TIPS, "Most tips per table"))) {
            Double v = data.getRecord(c.key());
            lines.add(Component.literal(c.label() + ": " + (v == null ? "-" : String.format("%.1f", v) + " by "
                    + data.getHolder(c.key()) + " (" + data.getDate(c.key()) + ")")));
        }
        return lines;
    }

    private static void addTop(List<Component> lines, String title, List<Leaderboard.Entry> top, String unit) {
        StringBuilder sb = new StringBuilder(title).append(": ");
        if (top.isEmpty()) {
            sb.append("-");
        }
        int i = 1;
        for (Leaderboard.Entry e : top) {
            sb.append(i++ == 1 ? "" : ", ").append(e.name()).append(' ').append(String.format("%.1f", e.value()))
                    .append(unit);
        }
        lines.add(Component.literal(sb.toString()));
    }

    // ---- world cleanup helpers ----

    /** Discards customers (and empty seats), removes mess blocks, resets labels, bars and pots. */
    public static void cleanupRestaurant(MinecraftServer server, RestaurantLayout layout) {
        ServerLevel level = server.overworld();
        AABB bounds = layout.bounds();
        if (bounds != null) {
            for (CustomerVillager v : level.getEntitiesOfClass(CustomerVillager.class, bounds.inflate(48.0))) {
                v.discard();
            }
            for (SeatEntity s : level.getEntitiesOfClass(SeatEntity.class, bounds.inflate(48.0))) {
                s.discard();
            }
            removeMesses(level, bounds);
        }
        for (TableInfo info : layout.tables()) {
            RestaurantLabels.reset(level, info);
            BlockPos pot = info.potPos();
            if (pot != null && level.hasChunkAt(pot) && level.getBlockEntity(pot) instanceof HotPotBlockEntity be) {
                be.setSteaming(false);
            }
        }
        clearCounters(level, layout);
        if (bounds != null) {
            for (net.minecraft.world.entity.item.ItemEntity ie : level.getEntitiesOfClass(
                    net.minecraft.world.entity.item.ItemEntity.class, bounds,
                    e -> com.mikiya.shabu.item.ServiceItems.isServiceItem(e.getItem())
                            || com.mikiya.shabu.item.ServiceItems.isOrderSlip(e.getItem()))) {
                ie.discard();
            }
        }
        List<BlockPos> bars = new ArrayList<>(layout.veggieBars());
        bars.addAll(layout.drinkBars());
        for (BlockPos p : bars) {
            if (level.hasChunkAt(p) && level.getBlockEntity(p) instanceof BarBlockEntity be) {
                be.setStock(BarBlockEntity.MAX_STOCK);
            }
        }
    }

    /** Empties the pass counters and the service counters. */
    private static void clearCounters(ServerLevel level, RestaurantLayout layout) {
        List<BlockPos> all = new ArrayList<>(layout.passCounters());
        all.addAll(layout.serviceCounters());
        for (BlockPos p : all) {
            if (level.hasChunkAt(p) && level.getBlockEntity(p)
                    instanceof com.mikiya.shabu.block.entity.CounterBlockEntity c && !c.isEmpty()) {
                c.setItem(net.minecraft.world.item.ItemStack.EMPTY);
            }
        }
    }

    private static void removeMesses(ServerLevel level, AABB bounds) {
        int x0 = (int) Math.floor(bounds.minX);
        int y0 = (int) Math.floor(bounds.minY);
        int z0 = (int) Math.floor(bounds.minZ);
        int x1 = (int) Math.ceil(bounds.maxX);
        int y1 = (int) Math.ceil(bounds.maxY);
        int z1 = (int) Math.ceil(bounds.maxZ);
        y0 = Math.max(y0, level.getMinBuildHeight());
        y1 = Math.min(y1, level.getMaxBuildHeight() - 1);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    continue;
                }
                LevelChunk chunk = level.getChunk(cx, cz);
                int xa = Math.max(x0, cx << 4);
                int xb = Math.min(x1, (cx << 4) + 15);
                int za = Math.max(z0, cz << 4);
                int zb = Math.min(z1, (cz << 4) + 15);
                for (int x = xa; x <= xb; x++) {
                    for (int z = za; z <= zb; z++) {
                        for (int y = y0; y <= y1; y++) {
                            pos.set(x, y, z);
                            if (chunk.getBlockState(pos).getBlock() instanceof MessBlock) {
                                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                            }
                        }
                    }
                }
            }
        }
    }

    /** Discards loaded customers whose group is not known to {@code known}. */
    public static void discardStrayCustomers(ServerLevel level, Predicate<CustomerVillager> known) {
        List<CustomerVillager> strays = new ArrayList<>();
        for (CustomerVillager v : level.getEntities(EntityTypeTest.forClass(CustomerVillager.class), e -> true)) {
            if (!known.test(v)) {
                strays.add(v);
            }
        }
        for (CustomerVillager v : strays) {
            v.discard();
        }
    }
}
