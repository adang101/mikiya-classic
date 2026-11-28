package com.mikiya.shabu.game;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;

/** Per-player cooldown for left-click block events, which repeat while the attack key is held. */
public final class ClickCooldown {
    private static final Map<UUID, Long> LAST = new ConcurrentHashMap<>();

    private ClickCooldown() {
    }

    /** @return true (and starts the cooldown) if the player may act now */
    public static boolean tryAcquire(ServerPlayer player, String key, int ticks) {
        long now = player.level().getGameTime();
        UUID k = new UUID(player.getUUID().getMostSignificantBits() ^ key.hashCode(), player.getUUID().getLeastSignificantBits());
        Long last = LAST.get(k);
        if (last != null && now >= last && now - last < ticks) {
            return false;
        }
        LAST.put(k, now);
        return true;
    }
}
