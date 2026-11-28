package com.mikiya.shabu.game;

import com.mikiya.shabu.structure.RestaurantLayout;
import com.mikiya.shabu.structure.RestaurantSavedData;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/** Per-server singleton holding the restaurant layout and the active session. */
public class GameManager {
    private static final Map<MinecraftServer, GameManager> INSTANCES = new WeakHashMap<>();

    @Nullable
    private GameSession session;
    private final WeakReference<MinecraftServer> server;

    private GameManager(MinecraftServer server) {
        this.server = new WeakReference<>(server);
    }

    public static synchronized GameManager get(MinecraftServer server) {
        return INSTANCES.computeIfAbsent(server, GameManager::new);
    }

    public boolean isRunning() {
        return session != null && !session.isFinished();
    }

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

    // ---- game mode entry points (stubs until the game logic lands) ----

    public void startGame(ServerPlayer player) {
        player.displayClientMessage(Component.literal("Starting a game is not implemented yet."), false);
    }

    public void stopGame(ServerPlayer player) {
        player.displayClientMessage(Component.literal("Stopping a game is not implemented yet."), false);
    }

    public void restartGame(ServerPlayer player) {
        player.displayClientMessage(Component.literal("Restarting a game is not implemented yet."), false);
    }

    /** Human readable status line. */
    public String statusMessage() {
        if (!isRunning()) {
            return "No game running";
        }
        return "Game running: " + (session.ticksRemaining() / 20) + "s remaining";
    }
}
