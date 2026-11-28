package com.mikiya.shabu.game;

import com.mikiya.shabu.structure.RestaurantLayout;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;

/** Per-server singleton holding the restaurant layout and the active session. */
public class GameManager {
    private static final Map<MinecraftServer, GameManager> INSTANCES = new WeakHashMap<>();

    @Nullable
    private GameSession session;
    @Nullable
    private RestaurantLayout layout;

    public static synchronized GameManager get(MinecraftServer server) {
        return INSTANCES.computeIfAbsent(server, s -> new GameManager());
    }

    public boolean isRunning() {
        return session != null && !session.isFinished();
    }

    @Nullable
    public GameSession session() {
        return session;
    }

    @Nullable
    public RestaurantLayout layout() {
        return layout;
    }

    public void setLayout(@Nullable RestaurantLayout layout) {
        this.layout = layout;
    }

    /** Human readable status line. */
    public String statusMessage() {
        if (!isRunning()) {
            return "No game running";
        }
        return "Game running: " + (session.ticksRemaining() / 20) + "s remaining";
    }
}
