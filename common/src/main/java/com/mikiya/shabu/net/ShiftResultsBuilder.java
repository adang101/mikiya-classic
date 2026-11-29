package com.mikiya.shabu.net;

import com.mikiya.shabu.game.GameSession;
import com.mikiya.shabu.game.Leaderboard;
import com.mikiya.shabu.game.StarRating;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/** Server side: builds the {@link ShiftResultsData} of a finished session (read-only use of its getters). */
public final class ShiftResultsBuilder {
    private ShiftResultsBuilder() {
    }

    public static ShiftResultsData build(GameSession s, int bestCombo, List<UUID> participants) {
        Leaderboard lb = s.leaderboard();
        List<ShiftResultsData.Row> rows = new ArrayList<>();
        for (UUID id : participants) {
            rows.add(new ShiftResultsData.Row(lb.name(id), lb.tips(id), lb.deliveries(id), lb.tablesSeated(id),
                    lb.platesBussed(id), lb.messesCleaned(id), (float) lb.averageUsherSeconds(id),
                    (float) lb.averageDeliverySeconds(id)));
        }
        rows.sort((a, b) -> Integer.compare(b.tips(), a.tips()));
        int[] th = StarRating.thresholds(s.tables().size(), s.participantCount(), s.shift());
        int prev = ShabuNetwork.previousBestStars(s);
        int stars = Math.max(0, s.stars());
        boolean record = !s.endedEarly() && stars > 0 && stars > prev;
        return new ShiftResultsData(s.shift().ordinal(), stars, s.totalTips(), th, s.tablesServedCount(),
                s.missedTables(), s.groupsWalkedOut(), bestCombo, record, prev, s.endedEarly(), rows, awards(lb, rows));
    }

    private static List<String> awards(Leaderboard lb, List<ShiftResultsData.Row> rows) {
        List<String> out = new ArrayList<>();
        award(out, "Speed Runner", lb.topDelivery(1), "%.1fs per dish");
        award(out, "Door Master", lb.topUsher(1), "%.1fs to seat");
        award(out, "Clean Machine", lb.topMessesCleaned(1), "%.0f messes");
        award(out, "Dish Pit Hero", lb.topPlatesBussed(1), "%.0f plates");
        award(out, "Table Ace", lb.topTablesSeated(1), "%.0f parties");
        award(out, "Dish Runner", lb.topDishesRun(1), "%.0f dishes");
        if (rows.size() >= 2 && rows.get(0).tips() > 0) {
            out.add("Top Earner: " + rows.get(0).name() + " (" + rows.get(0).tips() + " coins)");
        }
        return out.size() > 6 ? new ArrayList<>(out.subList(0, 6)) : out;
    }

    private static void award(List<String> out, String title, List<Leaderboard.Entry> top, String fmt) {
        if (!top.isEmpty()) {
            Leaderboard.Entry e = top.get(0);
            out.add(title + ": " + e.name() + " (" + String.format(fmt, e.value()) + ")");
        }
    }

    /** Sends the results to every listed online player. */
    public static void send(List<ServerPlayer> players, ShiftResultsData data) {
        for (ServerPlayer p : players) {
            ShabuNetwork.sendResults(p, data);
        }
    }
}
