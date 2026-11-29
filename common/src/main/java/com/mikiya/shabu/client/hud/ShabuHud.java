package com.mikiya.shabu.client.hud;

import com.mikiya.shabu.client.audio.ClientAudio;
import com.mikiya.shabu.client.screen.ResultsScreen;
import com.mikiya.shabu.game.ShiftType;
import com.mikiya.shabu.game.TicketView;
import com.mikiya.shabu.game.TicketView.TicketKind;
import com.mikiya.shabu.net.ShabuNetwork;
import com.mikiya.shabu.net.ShiftResultsData;
import com.mikiya.shabu.net.ShiftStatusData;
import com.mikiya.shabu.net.TableMapData;
import dev.architectury.event.events.client.ClientGuiEvent;
import dev.architectury.event.events.client.ClientPlayerEvent;
import dev.architectury.event.events.client.ClientTickEvent;
import dev.architectury.networking.NetworkManager;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Overcooked-style HUD: animated ticket rail across the top, shift panel top right, context hint above the hotbar,
 * off-screen table indicator and a queued event banner. CLIENT ONLY: referenced exclusively from MikiyaShabuClient.
 * All positions come from {@link HudLayout}; all animation state lives in {@link HudState}.
 */
public final class ShabuHud {
    public static final HudState STATE = new HudState();

    private static final int GOLD = 0xFFFFD34D;

    private static boolean initialised;
    private static float lastNow;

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
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, ShabuNetwork.TABLE_MAP, (buf, ctx) -> {
            TableMapData d = TableMapData.read(buf);
            ctx.queue(() -> STATE.setMap(d));
        });
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, ShabuNetwork.SHIFT_RESULTS, (buf, ctx) -> {
            ShiftResultsData d = ShiftResultsData.read(buf);
            ctx.queue(() -> Minecraft.getInstance().setScreen(new ResultsScreen(d)));
        });

        ClientTickEvent.CLIENT_POST.register(mc -> {
            STATE.tick();
            if (STATE.demo) {
                demoTick();
            }
            tickAudio(mc);
        });
        ClientGuiEvent.RENDER_HUD.register((g, delta) -> render(g, delta));
        ClientPlayerEvent.CLIENT_PLAYER_QUIT.register(p -> STATE.clear());

        if (Boolean.getBoolean("mikiya.hudDemo")) {
            demoState();
        }
    }

    private static void tickAudio(Minecraft mc) {
        boolean active = STATE.active() && mc.player != null;
        STATE.insideRestaurant = active && STATE.map != null && STATE.map.inside(mc.player.getX(), mc.player.getY(),
                mc.player.getZ(), 3.0);
        ClientAudio.tick(STATE.insideRestaurant);
        if (active) {
            int urgent = STATE.countBelow(0.25f);
            if (urgent >= 3) {
                ClientAudio.tension(urgent >= 5 ? 14 : 22, Math.min(1f, (urgent - 2) / 5f));
            }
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
        float dt = Mth.clamp(now - lastNow, 0f, 2f);
        lastNow = now;
        drawRail(g, font, w, now, dt);
        drawPanel(g, font, w, now);
        drawCompass(g, font, mc, w, h, now);
        drawHint(g, font, mc, w, h, now);
        drawFinalCountdown(g, font, w, h, now);
        drawBanner(g, font, w, h, now);
    }

    // ---- ticket rail

    private static void drawRail(GuiGraphics g, Font font, int w, float now, float dt) {
        int maxCards = HudLayout.maxCards(w);
        List<HudState.Entry> list = STATE.sorted();
        int n = Math.min(maxCards, list.size());
        float follow = 1f - (float) Math.pow(0.55, dt);
        for (HudState.Entry e : list) {
            HudState.CardAnim a = STATE.anims.get(e.view.id);
            if (a != null) {
                float frac = e.fraction(STATE.clientTicks);
                a.shown += (frac - a.shown) * follow;
            }
        }
        for (int i = 0; i < n; i++) {
            HudState.Entry e = list.get(i);
            HudState.CardAnim a = STATE.anims.get(e.view.id);
            if (a == null) {
                continue;
            }
            int target = HudLayout.cardX(i);
            if (Float.isNaN(a.x)) {
                a.x = target;
            } else {
                a.x += (target - a.x) * follow;
            }
            float age = now - a.spawnAt;
            float s = Mth.clamp(age / HudState.SPAWN_TICKS, 0f, 1f);
            float yoff = -(1f - easeOutBack(s)) * (HudLayout.CARD_H + 8);
            int remaining = e.remaining(STATE.clientTicks);
            boolean expired = remaining <= 0 || e.view.has(TicketView.FLAG_LATE);
            float frac = e.fraction(STATE.clientTicks);
            float shake = (!expired && frac < 0.2f) ? Mth.sin(now * 2.1f) * 1.6f : 0f;
            drawCard(g, font, e.view, a.shown, expired, Math.round(a.x + shake), Math.round(4 + yoff), now, 1f,
                    0, Mth.clamp(s * 1.5f, 0f, 1f));
        }
        for (int i = STATE.leaving.size() - 1; i >= 0; i--) {
            HudState.Leaving l = STATE.leaving.get(i);
            float p = Mth.clamp((now - l.start) / HudState.LEAVE_TICKS, 0f, 1f);
            if (l.success) {
                float sx = Math.max(0.04f, Mth.cos(p * Mth.HALF_PI));
                drawCard(g, font, l.entry.view, l.anim.shown, false, Math.round(l.x), 4, now, sx, 0xFF40E070,
                        1f - p * p);
            } else {
                drawCard(g, font, l.entry.view, 0f, true, Math.round(l.x), 4 + Math.round(p * 14), now, 1f,
                        0xFFFF3030, 1f - p);
            }
        }
        if (list.size() > n) {
            g.drawString(font, "+" + (list.size() - n), HudLayout.railRight(n) + 3, 4 + HudLayout.CARD_H / 2 - 4,
                    0xFFFFFFFF, true);
        }
    }

    /**
     * Draws one ticket card.
     *
     * @param scaleX horizontal scale around the card centre (flip animation)
     * @param tint   ARGB overlay flashed over the card (0 = none)
     * @param alpha  overall opacity for fills
     */
    private static void drawCard(GuiGraphics g, Font font, TicketView t, float frac, boolean expired, int x, int y,
                                 float now, float scaleX, int tint, float alpha) {
        int W = HudLayout.CARD_W;
        int H = HudLayout.CARD_H;
        g.pose().pushPose();
        g.pose().translate(x + W / 2f, y, 0);
        g.pose().scale(scaleX, 1f, 1f);
        g.pose().translate(-W / 2f, 0, 0);
        int a = Mth.clamp((int) (alpha * 255), 8, 255);

        int border = 0xFF000000;
        if (t.has(TicketView.FLAG_VIP)) {
            border = 0xFFFFC21A;
        } else if (t.has(TicketView.FLAG_BIRTHDAY)) {
            border = 0xFFFF7EC8;
        }
        boolean danger = !expired && frac < 0.2f;
        if (expired && ((int) (now / 4)) % 2 == 0) {
            border = 0xFFFF3030;
        } else if (danger && ((int) (now / 3)) % 2 == 0) {
            border = 0xFFFF5040;
        }
        int body = expired ? 0xE05A1A1A : 0xE0252525;
        g.fill(-1, -1, W + 1, H + 1, (a << 24) | (border & 0xFFFFFF));
        g.fill(0, 0, W, H, (Math.min(a, (body >>> 24)) << 24) | (body & 0xFFFFFF));
        // kind colour stripe with the big table number
        g.fill(0, 0, W, 14, (a << 24) | kindColor(t.kind));
        g.fill(0, 14, W, 15, (a << 24) | darker(kindColor(t.kind)));
        if (danger) {
            int pulse = (int) ((0.16f + 0.16f * Mth.sin(now * 0.7f)) * 255);
            g.fill(0, 15, W, H, (Mth.clamp(pulse, 0, 255) << 24) | 0xFF2020);
        }

        g.pose().pushPose();
        g.pose().translate(3, 3, 0);
        g.pose().scale(1.5f, 1.5f, 1f);
        String num = t.tableNumber > 0 ? Integer.toString(t.tableNumber) : "-";
        g.drawString(font, num, 0, 0, 0xFFFFFFFF, true);
        g.pose().popPose();
        String label = kindLabel(t.kind);
        g.pose().pushPose();
        g.pose().translate(W - 2 - font.width(label) * 0.65f, 5, 0);
        g.pose().scale(0.65f, 0.65f, 1f);
        g.drawString(font, label, 0, 0, 0xFFFFFFFF, true);
        g.pose().popPose();

        if (alpha > 0.35f) {
            g.renderItem(iconFor(t), (W - 16) / 2, 18);
        }
        if (t.count > 1) {
            String c = "x" + t.count;
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            g.drawString(font, c, W - 3 - font.width(c), H - 19, 0xFFFFFFFF, true);
            g.pose().popPose();
        }
        if (t.has(TicketView.FLAG_VIP)) {
            g.fill(2, 17, 15, 25, 0xFFC8920A);
            g.pose().pushPose();
            g.pose().translate(3, 18, 300);
            g.pose().scale(0.7f, 0.7f, 1f);
            g.drawString(font, "VIP", 0, 0, 0xFFFFFFFF, true);
            g.pose().popPose();
        } else if (t.has(TicketView.FLAG_BIRTHDAY)) {
            g.fill(2, 17, 11, 25, 0xFFC84C95);
            g.pose().pushPose();
            g.pose().translate(3, 17, 300);
            g.pose().scale(0.8f, 0.8f, 1f);
            g.drawString(font, "♥", 0, 0, 0xFFFFFFFF, true);
            g.pose().popPose();
        }
        // patience bar
        int by = H - 6;
        g.fill(2, by, W - 2, by + 4, 0xFF101010);
        int fw = Math.round((W - 4) * Mth.clamp(frac, 0f, 1f));
        if (fw > 0) {
            int pc = 0xFF000000 | patienceColor(frac);
            g.fill(2, by, 2 + fw, by + 4, pc);
            g.fill(2, by, 2 + fw, by + 1, 0x55FFFFFF);
        }
        if (tint != 0) {
            int ta = Mth.clamp((int) (alpha * 150), 0, 255);
            g.fill(0, 0, W, H, (ta << 24) | (tint & 0xFFFFFF));
            if (t.kind != null && (tint & 0xFFFFFF) == 0x40E070) {
                g.pose().pushPose();
                g.pose().translate(W / 2f - 6, H / 2f - 8, 400);
                g.pose().scale(2f, 2f, 1f);
                g.drawString(font, "✔", 0, 0, 0xFFFFFFFF, true);
                g.pose().popPose();
            }
        }
        g.pose().popPose();
    }

    // ---- status panel

    private static void drawPanel(GuiGraphics g, Font font, int w, float now) {
        ShiftStatusData s = STATE.status;
        if (s == null) {
            return;
        }
        int pw = HudLayout.panelW(w);
        int x = HudLayout.panelX(w);
        int y = HudLayout.MARGIN;
        ShiftType shift = ShiftType.byOrdinal(s.shiftOrdinal);
        int accent = 0xFF000000 | shift.color;
        g.fill(x - 4, y - 3, x + pw + 3, y + HudLayout.PANEL_H, 0x98000000);
        g.fill(x - 4, y - 3, x - 3, y + HudLayout.PANEL_H, accent);

        // clock
        int ticksLeft = STATE.ticksLeft();
        int secs = (ticksLeft + 19) / 20;
        boolean last60 = secs <= 60;
        float frac = (ticksLeft % 20) / 20f;
        float beat = secs <= 10 ? Math.max(0f, 1f - frac * 3.5f) * 0.3f : (last60 ? 0.07f * Mth.sin(now * 0.6f) : 0f);
        int clockColor = 0xFFFFFFFF;
        if (last60) {
            float k = 0.5f + 0.5f * Mth.sin(now * (secs <= 10 ? 1.4f : 0.7f));
            clockColor = 0xFF000000 | lerp(0xFF5555, 0xFFFFFF, k * 0.5f);
        }
        String clock = String.format("%d:%02d", secs / 60, secs % 60);
        float cs = 1.7f + beat;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(cs, cs, 1f);
        g.drawString(font, clock, 0, 0, clockColor, true);
        g.pose().popPose();
        String sn = font.plainSubstrByWidth(shift.displayName, pw - 2);
        g.drawString(font, sn, x + pw - font.width(sn), y + 3, accent, true);
        g.fill(x, y + 16, x + pw, y + 17, 0x60FFFFFF);
        int timeFrac = Math.round(pw * (ticksLeft / (float) s.totalTicks));
        g.fill(x, y + 16, x + timeFrac, y + 17, last60 ? clockColor : accent);

        // tips (animated counter, floating +N popups)
        int ty = y + 22;
        g.pose().pushPose();
        g.pose().translate(x - 1, ty - 1, 0);
        g.pose().scale(0.75f, 0.75f, 1f);
        g.renderItem(new ItemStack(Items.GOLD_NUGGET), 0, 0);
        g.pose().popPose();
        float tipPop = 1.25f;
        if (!STATE.popups.isEmpty()) {
            float age = now - STATE.popups.get(STATE.popups.size() - 1).at;
            tipPop += Math.max(0f, 0.35f * (1f - age / 8f));
        }
        String tips = Integer.toString(Math.round(STATE.shownTips));
        g.pose().pushPose();
        g.pose().translate(x + 14, ty + 1, 0);
        g.pose().scale(tipPop, tipPop, 1f);
        g.drawString(font, tips, 0, 0, GOLD, true);
        g.pose().popPose();
        String own = "you " + s.ownTips;
        g.drawString(font, own, x + pw - font.width(own), ty + 8, 0xFFBBBBBB, true);
        int tipsW = Math.round(font.width(tips) * 1.25f);
        for (HudState.Popup p : STATE.popups) {
            float age = now - p.at;
            float k = Mth.clamp(age / HudState.POPUP_TICKS, 0f, 1f);
            int pa = Mth.clamp((int) ((1f - k * k) * 255), 8, 255);
            String txt = "+" + p.amount;
            int px = Math.min(x + pw - font.width(txt), x + 18 + tipsW + p.dx);
            g.drawString(font, txt, px, ty - 2 - Math.round(k * 16), (pa << 24) | 0x7CFF8A, true);
        }

        // combo
        int cy = y + 42;
        int mult = Math.max(1, s.comboMultiplier);
        int ccol = comboColor(mult);
        float gainAge = now - STATE.comboGainAt;
        float pop = 1f + Math.max(0f, 0.55f * (1f - gainAge / 12f));
        if (gainAge < 10f) {
            int fa = (int) ((1f - gainAge / 10f) * 140);
            g.fill(x - 2, cy - 2, x + 38, cy + 20, (Mth.clamp(fa, 0, 255) << 24) | 0xFFFFFF);
        }
        g.pose().pushPose();
        g.pose().translate(x, cy, 0);
        g.pose().scale(2.2f * pop, 2.2f * pop, 1f);
        g.drawString(font, "×" + mult, 0, 0, ccol, true);
        g.pose().popPose();
        float lostAge = now - STATE.comboLostAt;
        if (lostAge >= 0 && lostAge < HudState.SHATTER_TICKS) {
            drawShatter(g, font, x, cy, lostAge);
        }
        int pips = mult >= 4 ? 3 : s.comboStreak % 3;
        for (int i = 0; i < 3; i++) {
            int px = x + 42 + i * 9;
            g.fill(px, cy + 4, px + 7, cy + 11, 0xFF000000);
            g.fill(px + 1, cy + 5, px + 6, cy + 10, i < pips ? ccol : 0xFF3A3A3A);
        }
        g.drawString(font, mult >= 4 ? "MAX" : "combo", x + 42, cy + 13, 0xFFAAAAAA, true);

        // stars
        int sy = y + 70;
        int[] th = s.starThresholds;
        int max = th.length >= 3 && th[2] > 0 ? th[2] : Math.max(1, s.teamTips);
        g.fill(x, sy, x + pw, sy + 6, 0xFF000000);
        int fill = Mth.clamp(Math.round((pw - 2) * s.teamTips / (float) max), 0, pw - 2);
        g.fill(x + 1, sy + 1, x + 1 + fill, sy + 5, GOLD);
        g.fill(x + 1, sy + 1, x + 1 + fill, sy + 2, 0x66FFFFFF);
        for (int i = 0; i < Math.min(3, th.length); i++) {
            int tx = x + Math.min(pw - 3, Math.round((pw - 2) * th[i] / (float) max));
            g.fill(tx, sy - 1, tx + 1, sy + 7, 0xFFFFFFFF);
            boolean got = s.teamTips >= th[i];
            float age = now - STATE.starPopAt[i];
            float sc = got ? 1f + Math.max(0f, 0.9f * (1f - age / 16f)) : 1f;
            g.pose().pushPose();
            g.pose().translate(tx - 3 * sc + 0.5f, sy + 8 - 4 * (sc - 1f), 0);
            g.pose().scale(sc, sc, 1f);
            g.drawString(font, "★", 0, 0, got ? GOLD : 0xFF666666, true);
            g.pose().popPose();
        }

        // plates / queue
        int ry = y + 96;
        boolean low = s.cleanPlates <= 3;
        boolean flash = low && ((int) (now / 6)) % 2 == 0;
        g.renderItem(new ItemStack(Items.BOWL), x - 2, ry - 5);
        int pcol = low ? (flash ? 0xFFFF2222 : 0xFFFF7777) : 0xFFFFFFFF;
        g.drawString(font, Integer.toString(s.cleanPlates), x + 15, ry, pcol, true);
        if (low) {
            g.pose().pushPose();
            g.pose().translate(x + 15 + font.width(Integer.toString(s.cleanPlates)) + 3, ry + 1, 0);
            g.pose().scale(0.7f, 0.7f, 1f);
            g.drawString(font, "LOW PLATES", 0, 0, pcol, true);
            g.pose().popPose();
        }
        int qcol = s.queueLength >= 6 ? 0xFFFF5555 : s.queueLength >= 3 ? 0xFFFFC04D : 0xFF7CE88A;
        String q = "queue " + s.queueLength;
        g.drawString(font, q, x + pw - font.width(q), ry + 10, qcol, true);
    }

    private static void drawShatter(GuiGraphics g, Font font, int x, int cy, float age) {
        float k = age / HudState.SHATTER_TICKS;
        int a = Mth.clamp((int) ((1f - k) * 255), 8, 255);
        // the old number wobbles and fades
        g.pose().pushPose();
        g.pose().translate(x + Mth.sin(age * 2.5f) * 2f, cy + age * 0.9f, 0);
        g.pose().scale(2.2f, 2.2f, 1f);
        g.drawString(font, "×" + STATE.comboLostMult, 0, 0, (a << 24) | 0xFF4040, false);
        g.pose().popPose();
        for (HudState.Shard sh : STATE.shards) {
            int px = Math.round(x + 10 + sh.vx * age * 1.6f);
            int py = Math.round(cy + 8 + sh.vy * age * 1.6f + 0.07f * age * age);
            g.fill(px, py, px + sh.size, py + sh.size, (a << 24) | (sh.color & 0xFFFFFF));
        }
    }

    // ---- context hint and compass

    private static void drawHint(GuiGraphics g, Font font, Minecraft mc, int w, int h, float now) {
        HintLine.Hint hint = HintLine.compute(mc.player, STATE);
        if (hint == null) {
            return;
        }
        String text = hint.text();
        String suffix = "";
        if (hint.target() != null) {
            float rel = HintLine.relativeYaw(mc.player, hint.target());
            suffix = "  " + HintLine.arrow(rel) + " " + Math.round(HintLine.distance(mc.player, hint.target())) + " m";
        }
        int maxW = HudLayout.hintMaxW(w);
        int sufW = font.width(suffix);
        text = font.plainSubstrByWidth(text, Math.max(20, maxW - sufW - 10));
        int tw = font.width(text) + sufW;
        int bx = (w - tw) / 2;
        int by = HudLayout.hintY(h);
        int color = hint.color();
        if (hint.urgent()) {
            color = 0xFF000000 | lerp(0xFF5050, 0xFFFFFF, 0.5f + 0.5f * Mth.sin(now * 0.5f));
        }
        g.fill(bx - 5, by - 3, bx + tw + 5, by + 11, 0x88000000);
        g.fill(bx - 5, by + 10, bx + tw + 5, by + 11, 0xFF000000 | (hint.color() & 0xFFFFFF));
        g.drawString(font, text, bx, by, color, true);
        g.drawString(font, suffix, bx + font.width(text), by, 0xFFFFFFFF, true);
    }

    /** Subtle ring marker pointing at the table of the most urgent ticket when it is not in front of the player. */
    private static void drawCompass(GuiGraphics g, Font font, Minecraft mc, int w, int h, float now) {
        if (STATE.map == null || STATE.tickets.isEmpty()) {
            return;
        }
        List<HudState.Entry> list = STATE.sorted();
        HudState.Entry e = list.get(0);
        if (e.view.tableNumber <= 0 || e.remaining(STATE.clientTicks) <= 0) {
            return;
        }
        BlockPos pos = STATE.map.tables.get(e.view.tableNumber);
        if (pos == null) {
            return;
        }
        double dist = HintLine.distance(mc.player, pos);
        float rel = HintLine.relativeYaw(mc.player, pos);
        if (dist < 7 || Math.abs(rel) < 28f) {
            return;
        }
        int r = HudLayout.compassRadius(w, h);
        double rad = Math.toRadians(rel);
        int cx = w / 2 + (int) Math.round(Math.sin(rad) * r * 1.35);
        int cy = h / 2 - (int) Math.round(Math.cos(rad) * r);
        cx = Mth.clamp(cx, 14, w - 14);
        cy = Mth.clamp(cy, HudLayout.CARD_H + 10, h - 100);
        float frac = e.fraction(STATE.clientTicks);
        int col = 0x000000 | patienceColor(frac);
        int a = frac < 0.25f ? 200 : 120;
        String arrow = HintLine.arrow(rel);
        String label = "T" + e.view.tableNumber;
        g.fill(cx - 11, cy - 6, cx + 11, cy + 14, (a / 3 << 24));
        g.drawString(font, arrow, cx - font.width(arrow) / 2, cy - 4, (a << 24) | col, false);
        g.drawString(font, label, cx - font.width(label) / 2, cy + 5, (a << 24) | 0xFFFFFF, false);
    }

    // ---- final countdown and banner

    private static void drawFinalCountdown(GuiGraphics g, Font font, int w, int h, float now) {
        int ticksLeft = STATE.ticksLeft();
        int secs = (ticksLeft + 19) / 20;
        if (secs < 1 || secs > 10 || STATE.status == null) {
            return;
        }
        float frac = (ticksLeft % 20) / 20f;
        float pop = 1f + Math.max(0f, 1f - frac * 3f) * 0.5f;
        int a = Mth.clamp((int) (255 * (0.35f + 0.65f * (1f - (1f - frac) * 0.6f))), 40, 255);
        float scale = 6f * pop * Math.min(1f, h / 270f + 0.35f);
        String t = Integer.toString(secs);
        g.pose().pushPose();
        g.pose().translate(w / 2f, h / 2f - 52, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, t, -font.width(t) / 2, 0, (a << 24) | 0xFF4040, true);
        g.pose().popPose();
    }

    private static void drawBanner(GuiGraphics g, Font font, int w, int h, float now) {
        HudState.Banner b = STATE.banner;
        if (b == null) {
            return;
        }
        float age = now - b.startedAt;
        float in = Mth.clamp(age / 10f, 0f, 1f);
        float out = Mth.clamp((b.duration - age) / 12f, 0f, 1f);
        float fade = Math.min(in, out);
        if (fade <= 0f) {
            return;
        }
        int a = Mth.clamp((int) (fade * 255), 8, 255);
        int cy = HudLayout.bannerY(h);
        float slide = (1f - easeOutBack(in)) * -w * 0.35f + (1f - out) * w * 0.25f;
        int col = b.color & 0xFFFFFF;
        g.pose().pushPose();
        g.pose().translate(slide, 0, 0);
        g.fill(-w, cy - 10, 2 * w, cy + 44, (Mth.clamp((int) (fade * 150), 0, 150) << 24));
        g.fill(-w, cy - 10, 2 * w, cy - 8, (a << 24) | col);
        g.fill(-w, cy + 42, 2 * w, cy + 44, (a << 24) | col);
        float scale = Math.min(3f, (w - 90f) / Math.max(1, font.width(b.title)));
        scale = Math.max(1f, scale) * (0.85f + 0.15f * easeOutBack(in));
        ItemStack icon = bannerIcon(b.title.getString());
        float tw = font.width(b.title) * scale;
        g.pose().pushPose();
        g.pose().translate(w / 2f, cy, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, b.title, -font.width(b.title) / 2, 0, (a << 24) | col, true);
        g.pose().popPose();
        if (fade > 0.5f && tw + 80 < w) {
            for (int side = -1; side <= 1; side += 2) {
                g.pose().pushPose();
                g.pose().translate(w / 2f + side * (tw / 2f + 20), cy + 2, 0);
                g.pose().scale(1.6f, 1.6f, 1f);
                g.renderItem(icon, -8, 0);
                g.pose().popPose();
            }
        }
        String sub = font.plainSubstrByWidth(b.subtitle.getString(), w - 20);
        g.drawString(font, sub, (w - font.width(sub)) / 2, cy + 30, (a << 24) | 0xFFFFFF, true);
        g.pose().popPose();
    }

    private static ItemStack bannerIcon(String title) {
        String t = title.toUpperCase(java.util.Locale.ROOT);
        if (t.contains("VIP")) {
            return new ItemStack(Items.DIAMOND);
        }
        if (t.contains("BIRTHDAY")) {
            return new ItemStack(Items.CAKE);
        }
        if (t.contains("INSPECT")) {
            return new ItemStack(Items.SPYGLASS);
        }
        if (t.contains("STORM") || t.contains("SPILL")) {
            return new ItemStack(Items.WATER_BUCKET);
        }
        if (t.contains("RUSH")) {
            return new ItemStack(Items.BELL);
        }
        if (t.contains("COMBO")) {
            return new ItemStack(Items.FIREWORK_ROCKET);
        }
        return new ItemStack(Items.NETHER_STAR);
    }

    // ------------------------------------------------------------------ helpers

    private static float easeOutBack(float t) {
        float c1 = 1.70158f;
        float c3 = c1 + 1f;
        float u = t - 1f;
        return 1f + c3 * u * u * u + c1 * u * u;
    }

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
            case CHECK:
                return new ItemStack(Items.EMERALD);
            case REFILL:
                return new ItemStack(Items.WATER_BUCKET);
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

    private static int darker(int rgb) {
        return (((rgb >> 16) & 255) * 6 / 10 << 16) | (((rgb >> 8) & 255) * 6 / 10 << 8) | ((rgb & 255) * 6 / 10);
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
            case REFILL -> "FILL";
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
