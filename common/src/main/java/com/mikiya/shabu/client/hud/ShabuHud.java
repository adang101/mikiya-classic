package com.mikiya.shabu.client.hud;

import com.mikiya.shabu.game.ShiftType;
import com.mikiya.shabu.game.TicketView;
import com.mikiya.shabu.game.TicketView.TicketKind;
import com.mikiya.shabu.net.ShabuNetwork;
import com.mikiya.shabu.net.ShiftStatusData;
import dev.architectury.event.events.client.ClientGuiEvent;
import dev.architectury.event.events.client.ClientTickEvent;
import dev.architectury.networking.NetworkManager;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Overcooked-style HUD: ticket rail across the top, shift panel top right, event banner in the centre.
 * CLIENT ONLY: referenced exclusively from MikiyaShabuClient.
 */
public final class ShabuHud {
    public static final HudState STATE = new HudState();

    private static final int CARD_W = 40;
    private static final int CARD_H = 44;
    private static final int GAP = 3;
    private static final int MAX_CARDS = 8;
    private static final int PANEL_W = 112;
    private static final int GOLD = 0xFFFFD34D;

    private static boolean initialised;

    private ShabuHud() {
    }

    /** Registers the S2C receivers (client only) and the render / tick hooks. */
    public static void init() {
        if (initialised) {
            return;
        }
        initialised = true;
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, ShabuNetwork.TICKET_RAIL, (buf, ctx) -> {
            List<TicketView> list = ShabuNetwork.readTickets(buf);
            ctx.queue(() -> STATE.setTickets(list));
        });
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, ShabuNetwork.SHIFT_STATUS, (buf, ctx) -> {
            ShiftStatusData d = ShiftStatusData.read(buf);
            ctx.queue(() -> STATE.setStatus(d));
        });
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, ShabuNetwork.EVENT_BANNER, (buf, ctx) -> {
            Component title = buf.readComponent();
            Component sub = buf.readComponent();
            int color = buf.readInt();
            int dur = buf.readVarInt();
            ctx.queue(() -> STATE.setBanner(title, sub, color, dur));
        });
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, ShabuNetwork.CLEAR, (buf, ctx) -> ctx.queue(STATE::clear));

        ClientTickEvent.CLIENT_POST.register(mc -> {
            STATE.tick();
            if (STATE.demo) {
                demoTick();
            }
        });
        ClientGuiEvent.RENDER_HUD.register((g, delta) -> render(g, delta));

        if (Boolean.getBoolean("mikiya.hudDemo")) {
            demoState();
        }
    }

    // ------------------------------------------------------------------ rendering

    private static void render(GuiGraphics g, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || !STATE.active() || mc.player == null) {
            return;
        }
        int w = g.guiWidth();
        int h = g.guiHeight();
        Font font = mc.font;
        float now = STATE.clientTicks + partial;
        drawRail(g, font, w, now);
        drawPanel(g, font, w, now);
        drawBanner(g, font, w, h, now);
    }

    private static void drawRail(GuiGraphics g, Font font, int w, float now) {
        int maxCards = Mth.clamp((w - PANEL_W - 16) / (CARD_W + GAP), 1, MAX_CARDS);
        List<HudState.Entry> list = STATE.sorted();
        int n = Math.min(maxCards, list.size());
        int x = 4;
        for (int i = 0; i < n; i++) {
            drawCard(g, font, list.get(i), x, 4, now);
            x += CARD_W + GAP;
        }
        if (list.size() > n) {
            g.drawString(font, "+" + (list.size() - n), x, 4, 0xFFFFFFFF, true);
        }
    }

    private static void drawCard(GuiGraphics g, Font font, HudState.Entry e, int x, int y, float now) {
        TicketView t = e.view;
        int remaining = e.remaining(STATE.clientTicks);
        float frac = Mth.clamp(remaining / (float) t.totalTicks, 0f, 1f);
        boolean expired = remaining <= 0 || t.has(TicketView.FLAG_LATE);
        if (frac < 0.2f && !expired) {
            x += Math.round(Mth.sin(now * 1.7f) * 1.5f);
        }
        int border = 0xFF000000;
        if (t.has(TicketView.FLAG_VIP)) {
            border = 0xFFFFC21A;
        } else if (t.has(TicketView.FLAG_BIRTHDAY)) {
            border = 0xFFFF7EC8;
        }
        if (expired && ((int) (now / 4)) % 2 == 0) {
            border = 0xFFFF3030;
        }
        int body = expired ? 0xE05A1A1A : 0xE0252525;
        g.fill(x - 1, y - 1, x + CARD_W + 1, y + CARD_H + 1, border);
        g.fill(x, y, x + CARD_W, y + CARD_H, body);
        g.fill(x, y, x + CARD_W, y + 12, 0xFF000000 | kindColor(t.kind));

        g.pose().pushPose();
        g.pose().translate(x + 3, y + 2, 0);
        g.pose().scale(1.25f, 1.25f, 1f);
        g.drawString(font, Integer.toString(t.tableNumber), 0, 0, 0xFFFFFFFF, true);
        g.pose().popPose();
        String label = kindLabel(t.kind);
        g.drawString(font, label, x + CARD_W - 2 - font.width(label), y + 3, 0xFFFFFFFF, true);

        g.renderItem(iconFor(t), x + (CARD_W - 16) / 2, y + 16);
        if (t.count > 1) {
            String c = "x" + t.count;
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            g.drawString(font, c, x + CARD_W - 3 - font.width(c), y + CARD_H - 18, 0xFFFFFFFF, true);
            g.pose().popPose();
        }
        // patience bar
        int by = y + CARD_H - 5;
        g.fill(x + 2, by, x + CARD_W - 2, by + 3, 0xFF101010);
        int fw = Math.round((CARD_W - 4) * frac);
        g.fill(x + 2, by, x + 2 + fw, by + 3, 0xFF000000 | patienceColor(frac));
    }

    private static void drawPanel(GuiGraphics g, Font font, int w, float now) {
        ShiftStatusData s = STATE.status;
        if (s == null) {
            return;
        }
        int x = w - PANEL_W - 4;
        int y = 4;
        g.fill(x - 3, y - 3, x + PANEL_W + 3, y + 102, 0x90000000);

        ShiftType shift = ShiftType.byOrdinal(s.shiftOrdinal);
        int secs = STATE.ticksLeft() / 20;
        String clock = String.format("%d:%02d", secs / 60, secs % 60);
        int clockColor = secs <= 30 ? 0xFFFF5555 : 0xFFFFFFFF;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(1.6f, 1.6f, 1f);
        g.drawString(font, clock, 0, 0, clockColor, true);
        g.pose().popPose();
        String sn = shift.displayName;
        g.drawString(font, sn, x + PANEL_W - font.width(sn), y + 2, 0xFF000000 | shift.color, true);
        g.fill(x, y + 15, x + PANEL_W, y + 16, 0x60FFFFFF);
        int timeFrac = Math.round(PANEL_W * (STATE.ticksLeft() / (float) s.totalTicks));
        g.fill(x, y + 15, x + timeFrac, y + 16, 0xFF000000 | shift.color);

        // tips
        int ty = y + 20;
        g.pose().pushPose();
        g.pose().translate(x - 1, ty - 1, 0);
        g.pose().scale(0.75f, 0.75f, 1f);
        g.renderItem(new ItemStack(Items.GOLD_NUGGET), 0, 0);
        g.pose().popPose();
        g.drawString(font, Integer.toString(s.teamTips), x + 14, ty + 2, GOLD, true);
        String own = "you " + s.ownTips;
        g.drawString(font, own, x + PANEL_W - font.width(own), ty + 2, 0xFFBBBBBB, true);

        // combo
        int cy = y + 38;
        int mult = Math.max(1, s.comboMultiplier);
        float pop = 1.0f + Math.max(0f, 0.4f - ((now - STATE.statusAt) * 0.05f)) * (mult > 1 ? 1 : 0);
        g.pose().pushPose();
        g.pose().translate(x, cy, 0);
        g.pose().scale(2.2f * pop, 2.2f * pop, 1f);
        g.drawString(font, "×" + mult, 0, 0, comboColor(mult), true);
        g.pose().popPose();
        int pips = mult >= 4 ? 3 : s.comboStreak % 3;
        for (int i = 0; i < 3; i++) {
            int px = x + 44 + i * 9;
            g.fill(px, cy + 6, px + 7, cy + 13, 0xFF000000);
            g.fill(px + 1, cy + 7, px + 6, cy + 12, i < pips ? comboColor(mult) : 0xFF3A3A3A);
        }
        g.drawString(font, "combo", x + 74, cy + 6, 0xFFAAAAAA, true);

        // stars
        int sy = y + 62;
        int[] th = s.starThresholds;
        int max = th.length >= 3 && th[2] > 0 ? th[2] : Math.max(1, s.teamTips);
        g.fill(x, sy, x + PANEL_W, sy + 6, 0xFF000000);
        int fill = Mth.clamp(Math.round((PANEL_W - 2) * s.teamTips / (float) max), 0, PANEL_W - 2);
        g.fill(x + 1, sy + 1, x + 1 + fill, sy + 5, GOLD);
        for (int i = 0; i < Math.min(3, th.length); i++) {
            int tx = x + Math.min(PANEL_W - 3, Math.round((PANEL_W - 2) * th[i] / (float) max));
            g.fill(tx, sy - 1, tx + 1, sy + 7, 0xFFFFFFFF);
            boolean got = s.teamTips >= th[i];
            g.drawString(font, "★", tx - 3, sy + 8, got ? GOLD : 0xFF666666, true);
        }

        // plates / queue
        int ry = y + 88;
        boolean low = s.cleanPlates <= 3;
        boolean flash = low && ((int) (now / 6)) % 2 == 0;
        g.renderItem(new ItemStack(Items.BOWL), x - 2, ry - 5);
        g.drawString(font, Integer.toString(s.cleanPlates), x + 15, ry, low ? (flash ? 0xFFFF2222 : 0xFFFF7777) : 0xFFFFFFFF, true);
        String q = "queue " + s.queueLength;
        g.drawString(font, q, x + PANEL_W - font.width(q), ry, s.queueLength >= 4 ? 0xFFFFAA55 : 0xFFFFFFFF, true);
    }

    private static void drawBanner(GuiGraphics g, Font font, int w, int h, float now) {
        HudState.Banner b = STATE.banner;
        if (b == null) {
            return;
        }
        float age = now - b.startedAt;
        float fade = Math.min(Math.min(1f, age / 8f), Math.min(1f, (b.duration - age) / 12f));
        if (fade <= 0f) {
            return;
        }
        int a = Mth.clamp((int) (fade * 255), 5, 255);
        int cy = h / 4;
        g.fill(0, cy - 8, w, cy + 40, (Mth.clamp((int) (fade * 140), 0, 140) << 24));
        g.pose().pushPose();
        g.pose().translate(w / 2f, cy, 0);
        g.pose().scale(3f, 3f, 1f);
        g.drawString(font, b.title, -font.width(b.title) / 2, 0, (a << 24) | (b.color & 0xFFFFFF), true);
        g.pose().popPose();
        g.drawString(font, b.subtitle, (w - font.width(b.subtitle)) / 2, cy + 30, (a << 24) | 0xFFFFFF, true);
    }

    // ------------------------------------------------------------------ helpers

    private static ItemStack iconFor(TicketView t) {
        switch (t.kind) {
            case FOOD:
                if (t.itemId != null && BuiltInRegistries.ITEM.containsKey(t.itemId)) {
                    return new ItemStack(BuiltInRegistries.ITEM.get(t.itemId));
                }
                return new ItemStack(Items.BOWL);
            case SEAT_GROUP:
                return new ItemStack(Items.NAME_TAG);
            case TAKE_ORDER:
                return new ItemStack(Items.PAPER);
            case RING_IN:
                return new ItemStack(Items.WRITABLE_BOOK);
            case CLEAN_TABLE:
                return new ItemStack(Items.BOWL);
            default:
                return new ItemStack(Items.BELL);
        }
    }

    private static int kindColor(TicketKind k) {
        return switch (k) {
            case SEAT_GROUP -> 0x3A7BD5;
            case TAKE_ORDER -> 0x8E5BD0;
            case RING_IN -> 0xD07A2B;
            case FOOD -> 0x2E9E4F;
            case CLEAN_TABLE -> 0x6B7480;
            case EVENT -> 0xC8372D;
            case CHECK -> 0xD4AF37;
            case REFILL -> 0x2B9FD0;
        };
    }

    private static String kindLabel(TicketKind k) {
        return switch (k) {
            case SEAT_GROUP -> "SEAT";
            case TAKE_ORDER -> "ORDER";
            case RING_IN -> "POS";
            case FOOD -> "FOOD";
            case CLEAN_TABLE -> "BUS";
            case EVENT -> "!";
            case CHECK -> "CHECK";
            case REFILL -> "REFILL";
        };
    }

    /** green -> yellow -> red. */
    static int patienceColor(float frac) {
        if (frac > 0.5f) {
            return lerp(0xE8D33A, 0x4CD964, (frac - 0.5f) * 2f);
        }
        return lerp(0xE5412D, 0xE8D33A, frac * 2f);
    }

    private static int lerp(int a, int b, float t) {
        t = Mth.clamp(t, 0f, 1f);
        int r = (int) Mth.lerp(t, (a >> 16) & 255, (b >> 16) & 255);
        int gr = (int) Mth.lerp(t, (a >> 8) & 255, (b >> 8) & 255);
        int bl = (int) Mth.lerp(t, a & 255, b & 255);
        return (r << 16) | (gr << 8) | bl;
    }

    private static int comboColor(int mult) {
        return switch (mult) {
            case 1 -> 0xFFFFFFFF;
            case 2 -> 0xFF8CE8FF;
            case 3 -> 0xFFFFB347;
            default -> 0xFFFF5A5A;
        };
    }

    // ------------------------------------------------------------------ demo (dev only)

    /** Fills the HUD with fake data (enabled with -Dmikiya.hudDemo=true) for screenshots. */
    public static void demoState() {
        STATE.demo = true;
        demoTick();
    }

    private static void demoTick() {
        long t = STATE.clientTicks;
        if (t % 20 == 0 || STATE.status == null) {
            STATE.setStatus(new ShiftStatusData(ShiftType.DINNER_RUSH.ordinal(), 14000 - (int) (t % 4000), 24000, 3, 7,
                    (int) (230 + t / 20 % 100), new int[] {120, 210, 300}, 3, 5, 85));
        }
        int phase = (int) (t % 600);
        if (STATE.tickets.isEmpty() || t % 600 == 0) {
            java.util.List<TicketView> l = new java.util.ArrayList<>();
            l.add(new TicketView(1, 3, TicketKind.FOOD, new net.minecraft.resources.ResourceLocation("minecraft:beef"), 2, 600, 1200, 0));
            l.add(new TicketView(2, 7, TicketKind.TAKE_ORDER, null, 1, 900, 1200, TicketView.FLAG_VIP));
            l.add(new TicketView(3, 2, TicketKind.SEAT_GROUP, null, 5, 1000, 1200, 0));
            l.add(new TicketView(4, 5, TicketKind.RING_IN, null, 1, 100, 1200, 0));
            l.add(new TicketView(5, 1, TicketKind.CLEAN_TABLE, null, 3, 150, 1200, 0));
            l.add(new TicketView(6, 4, TicketKind.FOOD, new net.minecraft.resources.ResourceLocation("minecraft:cooked_salmon"), 1, 1100, 1200, TicketView.FLAG_BIRTHDAY));
            l.add(new TicketView(7, 6, TicketKind.EVENT, null, 1, 20, 1200, TicketView.FLAG_LATE));
            STATE.setTickets(l);
        }
        if (phase == 5) {
            STATE.setBanner(Component.literal("RUSH HOUR!"), Component.literal("Seat the guests quickly"), 0xFFB030, 100);
        }
    }
}
