package com.mikiya.shabu.client.hud;

/**
 * Pure layout math of the HUD (GUI-scaled coordinates, no Minecraft dependencies, so it can be checked headless with
 * {@code main}). The GUI width/height passed in are what {@code GuiGraphics.guiWidth()/guiHeight()} return, i.e.
 * the window size divided by the GUI scale. A 1708x960 window at GUI scale 4 gives 427x240, the smallest layout
 * we promise to support; GUI scale 1 on a 1920x1080 window gives 1920x1080.
 */
public final class HudLayout {
    public static final int MARGIN = 4;
    public static final int CARD_W = 44;
    public static final int CARD_H = 48;
    public static final int GAP = 4;
    public static final int MAX_CARDS = 8;
    public static final int PANEL_MAX_W = 116;
    public static final int PANEL_MIN_W = 88;
    /** Height of the right hand status panel (clock, tips, combo, stars, plates). */
    public static final int PANEL_H = 112;
    /** Width reserved for the "+N" overflow label after the last card. */
    public static final int OVERFLOW_W = 16;

    private HudLayout() {
    }

    /** Panel width: a third of a narrow screen, between 88 and 116. */
    public static int panelW(int guiW) {
        return Math.max(PANEL_MIN_W, Math.min(PANEL_MAX_W, guiW / 3));
    }

    public static int panelX(int guiW) {
        return guiW - panelW(guiW) - MARGIN;
    }

    /** How many ticket cards fit left of the panel (at least 1). */
    public static int maxCards(int guiW) {
        int avail = guiW - panelW(guiW) - MARGIN * 3 - OVERFLOW_W;
        return Math.max(1, Math.min(MAX_CARDS, avail / (CARD_W + GAP)));
    }

    public static int cardX(int slot) {
        return MARGIN + slot * (CARD_W + GAP);
    }

    /** Right edge of the rail with {@code n} cards. */
    public static int railRight(int n) {
        return n <= 0 ? MARGIN : cardX(n - 1) + CARD_W;
    }

    /** Top of the context hint line: above the action bar message (h-68) and the held item tooltip (h-59). */
    public static int hintY(int guiH) {
        return guiH - 86;
    }

    /** Maximum width of the hint box. */
    public static int hintMaxW(int guiW) {
        return Math.min(guiW - 16, 300);
    }

    /** Y of the banner card; below the rail on every size, in the upper quarter. */
    public static int bannerY(int guiH) {
        return Math.max(CARD_H + MARGIN * 3, guiH / 4);
    }

    /** Radius of the off-screen table indicator ring around the crosshair. */
    public static int compassRadius(int guiW, int guiH) {
        return Math.max(24, Math.min(guiW, guiH) * 3 / 10);
    }

    /** True if the rail and the panel overlap horizontally (must never happen). */
    public static boolean railOverlapsPanel(int guiW) {
        return railRight(maxCards(guiW)) + OVERFLOW_W > panelX(guiW);
    }

    public static void main(String[] args) {
        int[][] sizes = {{427, 240}, {480, 270}, {640, 360}, {854, 480}, {960, 540}, {1280, 720}, {1920, 1080},
                {320, 180}, {256, 144}};
        for (int[] s : sizes) {
            int w = s[0];
            int h = s[1];
            check(!railOverlapsPanel(w) || maxCards(w) == 1, "rail/panel overlap at " + w);
            check(panelX(w) >= 0 && panelX(w) + panelW(w) <= w, "panel off-screen at " + w);
            check(PANEL_H + MARGIN < hintY(h) || h < 240, "panel overlaps hint at " + h);
            check(h < 240 || bannerY(h) + 60 < h - 90, "banner overlaps hotbar area at " + h);
            check(hintMaxW(w) > 60, "hint width at " + w);
            check(railRight(maxCards(w)) <= w, "rail off-screen at " + w);
        }
        // GUI scales 1..4 of common window sizes
        int[][] windows = {{854, 480}, {1280, 720}, {1920, 1080}, {2560, 1440}};
        for (int[] win : windows) {
            for (int scale = 1; scale <= 4; scale++) {
                int w = win[0] / scale;
                int h = win[1] / scale;
                if (w < 240) {
                    continue;
                }
                check(maxCards(w) >= 1, "cards at " + w + "x" + h);
                check(panelX(w) > railRight(1) || maxCards(w) == 1, "panel/rail at " + w + "x" + h);
            }
        }
        System.out.println("HudLayout OK (427x240: " + maxCards(427) + " cards, panel " + panelW(427) + ")");
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }
}
