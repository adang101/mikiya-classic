package com.mikiya.shabu.net;

import com.mikiya.shabu.MikiyaShabu;
import com.mikiya.shabu.game.TicketView;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * Server to client packets for the HUD. This class is safe to load on a dedicated server: it never
 * references client classes. Client receivers are registered by {@code client.hud.ShabuHud.init()} only.
 */
public final class ShabuNetwork {
    public static final ResourceLocation TICKET_RAIL = new ResourceLocation(MikiyaShabu.MOD_ID, "ticket_rail");
    public static final ResourceLocation SHIFT_STATUS = new ResourceLocation(MikiyaShabu.MOD_ID, "shift_status");
    public static final ResourceLocation EVENT_BANNER = new ResourceLocation(MikiyaShabu.MOD_ID, "event_banner");
    public static final ResourceLocation CLEAR = new ResourceLocation(MikiyaShabu.MOD_ID, "clear");
    /** v3: static restaurant map (table positions, stations, bounds), sent once per shift. */
    public static final ResourceLocation TABLE_MAP = new ResourceLocation(MikiyaShabu.MOD_ID, "table_map");
    /** v3: end-of-shift results screen data. */
    public static final ResourceLocation SHIFT_RESULTS = new ResourceLocation(MikiyaShabu.MOD_ID, "shift_results");

    /** Cap on tickets per packet. */
    public static final int MAX_TICKETS = 32;

    private ShabuNetwork() {
    }

    /** Common init hook. S2C packets need no server side registration with Architectury 9 on 1.20.1. */
    public static void init() {
    }

    private static FriendlyByteBuf buf() {
        return new FriendlyByteBuf(Unpooled.buffer());
    }

    public static void sendTickets(ServerPlayer player, List<TicketView> tickets) {
        FriendlyByteBuf b = buf();
        int n = Math.min(MAX_TICKETS, tickets.size());
        b.writeVarInt(n);
        for (int i = 0; i < n; i++) {
            tickets.get(i).write(b);
        }
        NetworkManager.sendToPlayer(player, TICKET_RAIL, b);
    }

    /** The map of the running game and the players that already received it (rejoiners get it with the next status). */
    private static TableMapData currentMap;
    private static final java.util.Set<java.util.UUID> MAP_SENT = new java.util.HashSet<>();
    private static final java.util.Map<com.mikiya.shabu.game.GameSession, Integer> PREVIOUS_BEST =
            new java.util.WeakHashMap<>();

    /**
     * Called once when the shift starts ("GO"): builds the table map for the session, remembers the previous best
     * star rating (for the results screen) and sends the map to every online participant.
     */
    public static void sendTableMap(com.mikiya.shabu.game.GameSession session) {
        currentMap = TableMapData.of(session.layout());
        MAP_SENT.clear();
        java.util.List<ServerPlayer> online = session.onlineParticipants();
        if (!online.isEmpty()) {
            try {
                var data = com.mikiya.shabu.game.LeaderboardSavedData.get(online.get(0).serverLevel());
                Double prev = data.getRecord(com.mikiya.shabu.game.Leaderboard.CAT_BEST_STARS
                        + session.shift().name().toLowerCase(java.util.Locale.ROOT));
                PREVIOUS_BEST.put(session, prev == null ? -1 : (int) Math.round(prev));
            } catch (RuntimeException ignored) {
                PREVIOUS_BEST.put(session, -1);
            }
        }
        for (ServerPlayer p : online) {
            sendMapTo(p);
        }
    }

    private static void sendMapTo(ServerPlayer player) {
        if (currentMap == null) {
            return;
        }
        FriendlyByteBuf b = buf();
        currentMap.write(b);
        NetworkManager.sendToPlayer(player, TABLE_MAP, b);
        MAP_SENT.add(player.getUUID());
    }

    /** Previous best stars of the session's shift recorded at its start (-1 = none). */
    public static int previousBestStars(com.mikiya.shabu.game.GameSession session) {
        return PREVIOUS_BEST.getOrDefault(session, -1);
    }

    public static void sendResults(ServerPlayer player, ShiftResultsData data) {
        FriendlyByteBuf b = buf();
        data.write(b);
        NetworkManager.sendToPlayer(player, SHIFT_RESULTS, b);
    }

    public static void sendStatus(ServerPlayer player, ShiftStatusData data) {
        if (currentMap != null && !MAP_SENT.contains(player.getUUID())) {
            sendMapTo(player);
        }
        FriendlyByteBuf b = buf();
        data.write(b);
        NetworkManager.sendToPlayer(player, SHIFT_STATUS, b);
    }

    public static void sendBanner(ServerPlayer player, Component title, Component subtitle, int color, int durationTicks) {
        FriendlyByteBuf b = buf();
        b.writeComponent(title);
        b.writeComponent(subtitle);
        b.writeInt(color);
        b.writeVarInt(durationTicks);
        NetworkManager.sendToPlayer(player, EVENT_BANNER, b);
    }

    public static void sendClear(ServerPlayer player) {
        MAP_SENT.remove(player.getUUID());
        if (MAP_SENT.isEmpty()) {
            currentMap = null;
        }
        NetworkManager.sendToPlayer(player, CLEAR, buf());
    }

    /** Decoders used by the client receivers. */
    public static List<TicketView> readTickets(FriendlyByteBuf b) {
        int n = Math.min(MAX_TICKETS, b.readVarInt());
        List<TicketView> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(TicketView.read(b));
        }
        return list;
    }
}
