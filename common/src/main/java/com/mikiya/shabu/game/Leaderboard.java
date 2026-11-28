package com.mikiya.shabu.game;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Per-game statistics per player. */
public class Leaderboard {
    private final Map<UUID, Integer> messesCleaned = new HashMap<>();
    private final Map<UUID, Integer> usherCount = new HashMap<>();
    private final Map<UUID, Double> usherSeconds = new HashMap<>();
    private final Map<UUID, Integer> deliveries = new HashMap<>();
    private final Map<UUID, Double> deliverySeconds = new HashMap<>();
    private final Map<UUID, Integer> tips = new HashMap<>();
    private final Map<UUID, Integer> tablesServed = new HashMap<>();

    public void addMessCleaned(UUID player) {
        messesCleaned.merge(player, 1, Integer::sum);
    }

    public void addUsher(UUID player, double seconds) {
        usherCount.merge(player, 1, Integer::sum);
        usherSeconds.merge(player, seconds, Double::sum);
    }

    public void addDelivery(UUID player, double seconds) {
        deliveries.merge(player, 1, Integer::sum);
        deliverySeconds.merge(player, seconds, Double::sum);
    }

    public void addTip(UUID player, int coins) {
        tips.merge(player, coins, Integer::sum);
        tablesServed.merge(player, 1, Integer::sum);
    }

    public int messesCleaned(UUID player) {
        return messesCleaned.getOrDefault(player, 0);
    }

    public double averageUsherSeconds(UUID player) {
        int n = usherCount.getOrDefault(player, 0);
        return n == 0 ? 0 : usherSeconds.getOrDefault(player, 0.0) / n;
    }

    public double averageDeliverySeconds(UUID player) {
        int n = deliveries.getOrDefault(player, 0);
        return n == 0 ? 0 : deliverySeconds.getOrDefault(player, 0.0) / n;
    }

    public int tips(UUID player) {
        return tips.getOrDefault(player, 0);
    }

    public double tipsPerTable(UUID player) {
        int n = tablesServed.getOrDefault(player, 0);
        return n == 0 ? 0 : tips.getOrDefault(player, 0) / (double) n;
    }

    public Map<UUID, Integer> tipsView() {
        return tips;
    }
}
