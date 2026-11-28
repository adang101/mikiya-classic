package com.mikiya.shabu.game;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Per-game statistics per player (keyed by UUID, names cached). */
public class Leaderboard {
    public static final String CAT_MESSES = "messes_cleaned";
    public static final String CAT_USHER = "fastest_usher";
    public static final String CAT_DELIVERY = "fastest_food_runner";
    public static final String CAT_TIPS = "tips_per_table";

    public record Entry(UUID player, String name, double value) {
    }

    private final Map<UUID, String> names = new HashMap<>();
    private final Map<UUID, Integer> messesCleaned = new HashMap<>();
    private final Map<UUID, Integer> usherCount = new HashMap<>();
    private final Map<UUID, Double> usherSeconds = new HashMap<>();
    private final Map<UUID, Integer> deliveries = new HashMap<>();
    private final Map<UUID, Double> deliverySeconds = new HashMap<>();
    private final Map<UUID, Integer> tips = new HashMap<>();
    private final Map<UUID, Integer> tablesServed = new HashMap<>();

    public void setName(UUID player, String name) {
        names.put(player, name);
    }

    public String name(UUID player) {
        return names.getOrDefault(player, player.toString().substring(0, 8));
    }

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

    /** Credits {@code coins} and one served table to the player. */
    public void addTip(UUID player, int coins) {
        tips.merge(player, coins, Integer::sum);
        tablesServed.merge(player, 1, Integer::sum);
    }

    public int messesCleaned(UUID player) {
        return messesCleaned.getOrDefault(player, 0);
    }

    public int usherCount(UUID player) {
        return usherCount.getOrDefault(player, 0);
    }

    public int deliveries(UUID player) {
        return deliveries.getOrDefault(player, 0);
    }

    public int tablesServed(UUID player) {
        return tablesServed.getOrDefault(player, 0);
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

    public List<Entry> topMessesCleaned(int n) {
        return top(messesCleaned.keySet(), n, false, this::messesCleaned, p -> messesCleaned(p) > 0);
    }

    public List<Entry> topUsher(int n) {
        return top(usherCount.keySet(), n, true, this::averageUsherSeconds, p -> usherCount(p) >= 1);
    }

    public List<Entry> topDelivery(int n) {
        return top(deliveries.keySet(), n, true, this::averageDeliverySeconds, p -> deliveries(p) >= 1);
    }

    public List<Entry> topTipsPerTable(int n) {
        return top(tablesServed.keySet(), n, false, this::tipsPerTable, p -> tablesServed(p) >= 1);
    }

    private List<Entry> top(Iterable<UUID> players, int n, boolean lowestFirst,
                            java.util.function.ToDoubleFunction<UUID> value,
                            java.util.function.Predicate<UUID> eligible) {
        List<Entry> list = new ArrayList<>();
        for (UUID p : players) {
            if (eligible.test(p)) {
                list.add(new Entry(p, name(p), value.applyAsDouble(p)));
            }
        }
        Comparator<Entry> cmp = Comparator.comparingDouble(Entry::value);
        list.sort(lowestFirst ? cmp : cmp.reversed());
        return list.size() > n ? new ArrayList<>(list.subList(0, n)) : list;
    }
}
