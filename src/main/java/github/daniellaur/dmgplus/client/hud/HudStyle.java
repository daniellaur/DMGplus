package github.daniellaur.dmgplus.client.hud;

import github.daniellaur.dmgplus.client.LoadingScreenRenderer;
import github.daniellaur.dmgplus.client.ShapeMesh;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The Crests HUD look, shared by the timer bar, sidebar, pop-ups and tab list: the loading
 * screen's navy / gold / pink palette, flat shapes from {@link ShapeMesh}, the default
 * Minecraft font. Sizes are GUI pixels and match the HUD Studio mock-up 1:1.
 */
final class HudStyle {

    static final int NAVY = 0xFF2F3A6F;
    static final int NAVY_DEEP = 0xFF232C5D;
    static final int OUTLINE = 0xFF121428;
    static final int GOLD = 0xFFF8E45C;
    static final int GOLD_LO = 0xFFD4A82E;
    static final int PINK = 0xFFF080B8;
    static final int RED = 0xFFFF6B6B;
    static final int WHITE = 0xFFFFFFFF;
    static final int MUTED = 0xFFA5B4FC;
    static final int SILVER = 0xFFD6DCEE;
    static final int BRONZE = 0xFFE39A5B;
    static final int GREYED = 0xFF8C94B4;

    /** Sidebar panel: rgba(18, 22, 52, .72); the tab list is a little more solid. */
    static final int PANEL = 0x80121634;      // see-through, like the vanilla sidebar
    static final int PANEL_TAB = 0x80121634;
    static final int RULE = 0x38A5B4FC;
    static final int MINE = 0x2EF8E45C;
    static final int LINE_TRACK = 0x660A0C1E;
    static final int LINE_SHADOW = 0x730A0C1E;

    /** Team name colours (the chat colours the datapacks use) and full names, red ... pink. */
    static final int[] TEAM_TEXT = {
            0xFFFF5555, 0xFFFFAA00, 0xFFFFFF55, 0xFF55FF55, 0xFF00AA00, 0xFF5555FF, 0xFFAA00AA, 0xFFFF55FF};
    static final String[] TEAM_NAME = {
            "Red Roosters", "Orange Orangutans", "Yellow Yabbies", "Lime Lizards",
            "Green Gators", "Blue Butterflies", "Purple Panthers", "Pink Pigs"};

    private HudStyle() {
    }

    static Font font() {
        return Minecraft.getInstance().font;
    }

    /** Text width without the empty column the font adds after the last letter. */
    static int width(String s) {
        return s.isEmpty() ? 0 : font().width(s) - 1;
    }

    static void text(GuiGraphicsExtractor g, String s, int x, int y, int argb) {
        g.text(font(), s, x, y, argb, true);
    }

    static int rankColor(int place) {
        return switch (place) {
            case 1 -> GOLD;
            case 2 -> SILVER;
            case 3 -> BRONZE;
            default -> MUTED;
        };
    }

    static int withAlpha(int argb, float alpha) {
        int a = Math.round(((argb >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, alpha)));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    /** Desaturated, darker copy of a colour (knocked-out teams). */
    static int grey(int argb) {
        int r = (argb >> 16) & 0xFF, gr = (argb >> 8) & 0xFF, b = argb & 0xFF;
        int l = (r * 30 + gr * 59 + b * 11) / 100;
        int v = 40 + l * 45 / 100;
        return (argb & 0xFF000000) | (v << 16) | (v << 8) | Math.min(255, v + 18);
    }

    /** Team icons sit this much higher than their box, so they line up with the text next to them. */
    static final float ICON_RAISE = 1f;

    /** A team icon in a {@code size} x {@code size} box with its top-left at (x, y), raised by {@link #ICON_RAISE}. */
    static void teamIcon(ShapeMesh m, int team, float x, float y, float size, boolean out) {
        int w = LoadingScreenRenderer.teamIconWidth(team), h = LoadingScreenRenderer.teamIconHeight(team);
        float scale = size / Math.max(w, h);
        m.pose().pushMatrix();
        m.pose().translate(x + size / 2f, y - ICON_RAISE + size / 2f);
        if (out) {
            LoadingScreenRenderer.drawTeamIcon(m, team, scale, c -> withAlpha(grey(c), 0.6f));
        } else {
            LoadingScreenRenderer.drawTeamIcon(m, team, scale);
        }
        m.pose().popMatrix();
    }

    /** The ink panel with a 1 px outline, rounded corners and the gold rod across the top. */
    static void panel(ShapeMesh m, float x, float y, float w, float h, int fill) {
        // See-through fill first (built from non-overlapping pieces, so it stays even), then the
        // opaque 1 px outline traced around it, then the gold rod following the same top curve.
        float r = 2f;
        m.roundRect(x + 1, y + 1, x + w - 1, y + h - 1, r, fill);
        // outline as pieces that meet the fill exactly (a stroked path left see-through gaps in
        // the corners): four 1 px bars and four quarter rings around the fill's corner arcs
        float c = 1 + r;
        m.rect(x + c, y, x + w - c, y + 1, OUTLINE);
        m.rect(x + c, y + h - 1, x + w - c, y + h, OUTLINE);
        m.rect(x, y + c, x + 1, y + h - c, OUTLINE);
        m.rect(x + w - 1, y + c, x + w, y + h - c, OUTLINE);
        m.ringQuarter(x + c, y + c, r, r + 1, Math.PI, OUTLINE);
        m.ringQuarter(x + w - c, y + c, r, r + 1, Math.PI * 1.5, OUTLINE);
        m.ringQuarter(x + w - c, y + h - c, r, r + 1, 0, OUTLINE);
        m.ringQuarter(x + c, y + h - c, r, r + 1, Math.PI * 0.5, OUTLINE);
        // gold rod: 2 px gold + 1 px darker underside, its top corners rounded like the panel
        m.rect(x + 1 + r, y + 1, x + w - 1 - r, y + 1 + r, GOLD);
        m.quarter(x + 1 + r, y + 1 + r, r, Math.PI, GOLD);
        m.quarter(x + w - 1 - r, y + 1 + r, r, Math.PI * 1.5, GOLD);
        m.rect(x + 1, y + 3, x + w - 1, y + 4, GOLD_LO);
    }

    /** Outline points of a rounded rectangle (corner arcs of radius r), for {@link ShapeMesh#stroke}. */
    static float[] roundPath(float x0, float y0, float x1, float y1, float r) {
        int n = 6;
        float[] cx = {x1 - r, x1 - r, x0 + r, x0 + r};
        float[] cy = {y0 + r, y1 - r, y1 - r, y0 + r};
        double[] start = {-Math.PI / 2, 0, Math.PI / 2, Math.PI};
        float[] pts = new float[4 * (n + 1) * 2];
        int k = 0;
        for (int c = 0; c < 4; c++) {
            for (int i = 0; i <= n; i++) {
                double a = start[c] + i * Math.PI / 2 / n;
                pts[k++] = cx[c] + (float) Math.cos(a) * r;
                pts[k++] = cy[c] + (float) Math.sin(a) * r;
            }
        }
        return pts;
    }

    /** A small diamond (the dot between the game name and "GAME n/8"). */
    static void diamond(ShapeMesh m, float cx, float cy, float r, int color) {
        m.quad(cx, cy - r, cx - r, cy, cx, cy + r, cx + r, cy, color);
    }

    /** The coin of the points pop-up, centred on (cx, cy). */
    static void coin(ShapeMesh m, float cx, float cy, float r) {
        m.disc(cx, cy, r, OUTLINE);
        m.disc(cx, cy, r - 1, GOLD_LO);
        m.disc(cx, cy - 0.5f, r - 1.5f, GOLD);
        // star in the middle
        float[] pts = new float[20];
        for (int i = 0; i < 10; i++) {
            float rr = i % 2 == 0 ? r * 0.55f : r * 0.24f;
            double a = -Math.PI / 2 + i * Math.PI / 5;
            pts[i * 2] = cx + (float) Math.cos(a) * rr;
            pts[i * 2 + 1] = cy - 0.3f + (float) Math.sin(a) * rr;
        }
        m.fan(pts, cx, cy - 0.3f, GOLD_LO);
    }

    /** A cross over a knocked-out team. */
    static void cross(ShapeMesh m, float x, float y, float size) {
        float i = size * 0.18f;
        m.line(x + i, y + i, x + size - i, y + size - i, 2.4f, OUTLINE);
        m.line(x + size - i, y + i, x + i, y + size - i, 2.4f, OUTLINE);
        m.line(x + i, y + i, x + size - i, y + size - i, 1.2f, RED);
        m.line(x + size - i, y + i, x + i, y + size - i, 1.2f, RED);
    }

    static String clock(int seconds) {
        int s = Math.max(0, seconds);
        return String.format("%02d:%02d", s / 60, s % 60);
    }
}
