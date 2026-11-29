package com.mikiya.shabu.client.screen;

import com.mikiya.shabu.client.audio.ClientAudio;
import com.mikiya.shabu.game.ShiftType;
import com.mikiya.shabu.net.ShiftResultsData;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * End-of-shift results: stars pop in one by one (with their stings), tips count up, then the stats of the team, the
 * per-player table and the awards fade in. Does not pause the game (multiplayer). CLIENT ONLY.
 */
public final class ResultsScreen extends Screen {
    private static final int STAR_START = 16;
    private static final int STAR_STEP = 22;
    private static final int TIPS_START = 20;
    private static final int TIPS_LEN = 44;

    private final ShiftResultsData data;
    private int ticks;
    private final boolean[] starPlayed = new boolean[4];
    private boolean noStarPlayed;
    private final List<float[]> sparks = new ArrayList<>();
    private final Random random = new Random();

    public ResultsScreen(ShiftResultsData data) {
        super(Component.literal("Shift results"));
        this.data = data;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        int bw = 80;
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> {
            ClientAudio.uiClick();
            onClose();
        }).bounds((width - bw) / 2, Math.min(height - 8, panelBottom()) - 22, bw, 18).build());
    }

    private int panelW() {
        return Math.min(width - 16, 340);
    }

    private int panelH() {
        return Math.min(height - 12, 232);
    }

    private int panelTop() {
        return (height - panelH()) / 2;
    }

    private int panelBottom() {
        return panelTop() + panelH();
    }

    @Override
    public void tick() {
        ticks++;
        int stars = Math.min(4, data.stars);
        for (int i = 0; i < stars; i++) {
            if (!starPlayed[i] && ticks >= STAR_START + i * STAR_STEP) {
                starPlayed[i] = true;
                ClientAudio.star(Math.min(i, 2));
                burst(starX(i, stars), panelTop() + 56);
            }
        }
        if (stars == 0 && !noStarPlayed && ticks >= STAR_START) {
            noStarPlayed = true;
            ClientAudio.uiError();
        }
        for (float[] s : sparks) {
            s[0] += s[2];
            s[1] += s[3];
            s[3] += 0.12f;
            s[4] -= 1;
        }
        sparks.removeIf(s -> s[4] <= 0);
    }

    private void burst(int x, int y) {
        int[] palette = {0xFFD34D, 0xFFFFFF, 0xFF9A3C, 0x8CE8FF};
        for (int i = 0; i < 16; i++) {
            double a = random.nextDouble() * Math.PI * 2;
            float sp = 0.8f + random.nextFloat() * 2.4f;
            sparks.add(new float[] {x, y, (float) Math.cos(a) * sp, (float) Math.sin(a) * sp - 1f,
                    14 + random.nextInt(12), palette[random.nextInt(palette.length)]});
        }
    }

    private int starX(int i, int count) {
        int shown = Math.max(3, Math.min(4, count));
        int spacing = 34;
        return width / 2 - (shown - 1) * spacing / 2 + i * spacing;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        this.renderBackground(g);
        Font font = this.font;
        float t = ticks + partial;
        int pw = panelW();
        int x0 = (width - pw) / 2;
        int y0 = panelTop();
        int y1 = panelBottom();
        ShiftType shift = ShiftType.byOrdinal(data.shiftOrdinal);
        int accent = 0xFF000000 | shift.color;
        float open = Mth.clamp(t / 8f, 0f, 1f);
        int pa = (int) (open * 0xD8);
        g.fill(x0, y0, x0 + pw, y1, (pa << 24) | 0x101018);
        g.fill(x0, y0, x0 + pw, y0 + 2, accent);
        g.fill(x0, y1 - 2, x0 + pw, y1, accent);

        int y = y0 + 8;
        drawCentered(g, font, data.endedEarly ? "SHIFT ENDED EARLY" : "SHIFT COMPLETE", width / 2, y, 1.6f, 0xFFFFFFFF);
        y += 17;
        drawCentered(g, font, shift.displayName, width / 2, y, 1f, accent);
        y += 14;

        // stars
        int stars = Math.min(4, data.stars);
        int count = Math.max(3, stars);
        for (int i = 0; i < count; i++) {
            float age = t - (STAR_START + i * STAR_STEP);
            boolean earned = i < stars;
            boolean hidden = i == 3;
            if (hidden && !earned) {
                continue;
            }
            int cx = starX(i, count);
            if (earned && age >= 0) {
                float k = Mth.clamp(age / 10f, 0f, 1f);
                float sc = 3.2f * (1f + 2.2f * (1f - easeOutBack(k)));
                int col = hidden ? 0xFFD06BFF : 0xFFFFD34D;
                drawCentered(g, font, "★", cx, y + 14 - Math.round(sc * 4), sc, col);
            } else if (!earned) {
                drawCentered(g, font, "★", cx, y + 2, 3.2f, 0xFF3A3A44);
            }
        }
        for (float[] s : sparks) {
            int a = Mth.clamp((int) (s[4] * 14), 8, 255);
            int px = Math.round(s[0]);
            int py = Math.round(s[1]);
            g.fill(px, py, px + 2, py + 2, (a << 24) | ((int) s[5] & 0xFFFFFF));
        }
        y += 36;

        // tips
        float tp = Mth.clamp((t - TIPS_START) / TIPS_LEN, 0f, 1f);
        int shownTips = Math.round(data.totalTips * (1f - (1f - tp) * (1f - tp)));
        drawCentered(g, font, "Team tips: " + shownTips + " coins", width / 2, y, 1.4f, 0xFFFFD34D);
        y += 15;
        if (data.thresholds.length >= 3 && t > TIPS_START) {
            int max = Math.max(1, data.thresholds[2]);
            int bw = Math.min(pw - 40, 220);
            int bx = (width - bw) / 2;
            g.fill(bx, y, bx + bw, y + 5, 0xFF000000);
            g.fill(bx + 1, y + 1, bx + 1 + Math.min(bw - 2, Math.round((bw - 2) * shownTips / (float) max)), y + 4,
                    0xFFFFD34D);
            for (int i = 0; i < 3; i++) {
                int tx = bx + Math.min(bw - 2, Math.round((bw - 2) * data.thresholds[i] / (float) max));
                g.fill(tx, y - 2, tx + 1, y + 7, shownTips >= data.thresholds[i] ? 0xFFFFFFFF : 0xFF777777);
            }
            y += 11;
        }

        // team stats
        float statsA = Mth.clamp((t - 70f) / 10f, 0f, 1f);
        if (statsA > 0) {
            String line = "Served " + data.tablesServed + "   Missed " + data.missedTables + "   Walk-outs "
                    + data.walkouts + "   Best combo ×" + data.bestCombo;
            line = font.plainSubstrByWidth(line, pw - 12);
            g.drawString(font, line, (width - font.width(line)) / 2, y, ((int) (statsA * 255) << 24 | 0xFFFFFF) | 0, true);
        }
        y += 11;

        // record banner
        float recA = Mth.clamp((t - 84f) / 8f, 0f, 1f);
        if (recA > 0) {
            if (data.newRecord) {
                int col = 0xFF000000 | Mth.hsvToRgb(((t * 0.02f) % 1f), 0.45f, 1f);
                float sc = 1f + 0.06f * Mth.sin(t * 0.4f);
                drawCentered(g, font, "★ NEW RECORD! ★", width / 2, y, sc, col);
            } else if (data.previousBestStars >= 0) {
                String best = "Best so far: " + data.previousBestStars + (data.previousBestStars == 1 ? " star" : " stars");
                drawCentered(g, font, best, width / 2, y, 1f, 0xFFAAAAAA);
            }
        }
        y += 13;

        // per player table + awards
        int btnTop = y1 - 26;
        float tableT = t - 96f;
        if (tableT > 0) {
            int lines = Math.max(0, (btnTop - y) / 10);
            drawTable(g, font, x0 + 6, pw - 12, y, lines, tableT);
        }
        super.render(g, mx, my, partial);
    }

    private void drawTable(GuiGraphics g, Font font, int x, int w, int y, int lines, float tableT) {
        if (lines <= 0) {
            return;
        }
        if (data.rows.isEmpty() && data.awards.isEmpty()) {
            drawCentered(g, font, "No stats were recorded this shift.", width / 2, y + 2, 1f, 0xFF999999);
            return;
        }
        boolean wide = w >= 300;
        String[] heads = wide ? new String[] {"Tips", "Dish", "Seat", "Bus", "Mess", "Usher", "Run"}
                : new String[] {"Tips", "Dish", "Seat", "Bus", "Mess"};
        int colW = wide ? 32 : 30;
        int nameW = w - heads.length * colW;
        int awardLines = Math.min(data.awards.size(), lines >= 5 ? Math.min(3, lines - 3) : 0);
        int rowLines = Math.max(0, Math.min(data.rows.size(), lines - 1 - awardLines));
        if (rowLines == 0 && !data.rows.isEmpty()) {
            awardLines = Math.max(0, awardLines - 1);
            rowLines = Math.min(data.rows.size(), Math.max(0, lines - 1 - awardLines));
        }
        float a = Mth.clamp(tableT / 8f, 0f, 1f);
        int ha = (int) (a * 255);
        int head = (ha << 24) | 0x9AA3B8;
        if (!data.rows.isEmpty() && rowLines > 0) {
            g.drawString(font, "Player", x, y, head, false);
            for (int i = 0; i < heads.length; i++) {
                int rx = x + nameW + (i + 1) * colW;
                g.drawString(font, heads[i], rx - font.width(heads[i]), y, head, false);
            }
            g.fill(x, y + 9, x + w, y + 10, (ha / 3 << 24) | 0xFFFFFF);
            y += 11;
            for (int r = 0; r < rowLines; r++) {
                float ra = Mth.clamp((tableT - 8f - r * 6f) / 8f, 0f, 1f);
                if (ra <= 0) {
                    break;
                }
                ShiftResultsData.Row row = data.rows.get(r);
                int col = ((int) (ra * 255) << 24) | (r == 0 ? 0xFFE066 : 0xFFFFFF);
                g.drawString(font, font.plainSubstrByWidth(row.name(), nameW - 4), x, y, col, true);
                String[] vals = {Integer.toString(row.tips()), Integer.toString(row.dishesRun()),
                        Integer.toString(row.tablesSeated()), Integer.toString(row.platesBussed()),
                        Integer.toString(row.messesCleaned()), secs(row.avgUsherSec()), secs(row.avgRunSec())};
                for (int i = 0; i < heads.length; i++) {
                    int rx = x + nameW + (i + 1) * colW;
                    g.drawString(font, vals[i], rx - font.width(vals[i]), y, col, true);
                }
                y += 10;
            }
            if (data.rows.size() > rowLines) {
                g.drawString(font, "+" + (data.rows.size() - rowLines) + " more", x, y, head, false);
                y += 10;
            }
        }
        float awardT = tableT - 10f - rowLines * 6f - 10f;
        for (int i = 0; i < awardLines; i++) {
            float aa = Mth.clamp((awardT - i * 8f) / 8f, 0f, 1f);
            if (aa <= 0) {
                break;
            }
            String s = "★ " + data.awards.get(i);
            drawCentered(g, font, font.plainSubstrByWidth(s, w), width / 2, y + 2, 1f,
                    ((int) (aa * 255) << 24) | 0x8CE8FF);
            y += 10;
        }
    }

    private static String secs(float v) {
        return v <= 0.05f ? "-" : String.format("%.1fs", v);
    }

    private static void drawCentered(GuiGraphics g, Font font, String text, int cx, int y, float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(cx, y, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, text, -font.width(text) / 2, 0, color, true);
        g.pose().popPose();
    }

    private static float easeOutBack(float t) {
        float c1 = 1.70158f;
        float c3 = c1 + 1f;
        float u = t - 1f;
        return 1f + c3 * u * u * u + c1 * u * u;
    }
}
