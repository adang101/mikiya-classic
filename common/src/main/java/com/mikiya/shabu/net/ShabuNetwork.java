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

    public static void sendStatus(ServerPlayer player, ShiftStatusData data) {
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
