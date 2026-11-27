package github.daniellaur.dmgplus.client.screen;

import github.daniellaur.dmgplus.client.microgame.Draw;
import github.daniellaur.dmgplus.client.microgame.Painter;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws an {@link EventPage} full screen in the Crests style of the loading screen and HUD: the
 * eight navy banners with their team chevrons hanging from the gold rod as the backdrop, the
 * crown and the game's name in the title font, and an ink card with a gold rod for the content.
 *
 * Stateless and free of Minecraft classes (only {@link Painter}), so the in-game overlay, the
 * Super Steve menu and the dev harness all draw the exact same thing. Icons are glyphs from the
 * resource pack's default font (crown, coin, clock, trophy, team icons).
 *
 * The content is laid out on a {@value #CW} x {@value #CH} canvas, scaled to fit the screen (snapped
 * to whole real pixels when that costs little, so the pixel font stays sharp); the backdrop fills
 * the whole screen.
 */
public final class EventScreenView {

    // ---- palette (LoadingScreenRenderer / HudStyle) ----
    static final int NAVY = 0xFF2F3A6F;
    static final int NAVY_DEEP = 0xFF232C5D;
    static final int OUTLINE = 0xFF121428;
    static final int GOLD = 0xFFF8E45C;
    static final int GOLD_SHADE = 0xFFECD04A;
    static final int GOLD_LO = 0xFFD4A82E;
    static final int PINK = 0xFFF080B8;
    static final int WHITE = 0xFFFFFFFF;
    static final int MUTED = 0xFFA5B4FC;
    static final int SILVER = 0xFFD6DCEE;
    static final int BRONZE = 0xFFE39A5B;
    static final int RED_SOFT = 0xFFFF8A8A;
    static final int CARD = 0xF0161C42;
    static final int RULE = 0x38A5B4FC;
    static final int MINE_ROW = 0xFF3A4890;
    static final int ROW_STRIPE = 0x0FFFFFFF;
    static final int ROW_SOLID = 0xFF1E2552;
    static final int SHADE = 0x0A0C1E;
    private static final int HIGHLIGHT = 0x0FFFFFFF;
    private static final int CHEVRON_SHADOW = 0x38000000;
    private static final int[] TEAM_COLOR = {
            0xFFEF4444, 0xFFF97316, 0xFFEAB308, 0xFF84CC16, 0xFF15803D, 0xFF3B82F6, 0xFFA855F7, 0xFFD946EF};

    // ---- glyphs from the resource pack's default font ----
    static final String CROWN = "験";
    static final String STAR = "";
    static final String COIN = "";
    static final String TROPHY = "";
    static final String CLOCK = "";

    static String teamGlyph(int team) {
        return String.valueOf((char) (0x9A01 + team));
    }

    // ---- canvas ----
    public static final int CW = 400;
    public static final int CH = 225;
    private static final float CARD_X = 52;
    private static final float CARD_W = CW - CARD_X * 2;
    private static final float CARD_Y = 76;
    private static final float CARD_H = 136;
    private static final float PAD = 13;
    private static final float FOOTER_H = 15;
    /** The outro's result pages: a taller card (header moved up) so 8 rows plus your own fit. */
    private static final float TALL_CARD_Y = 64;
    private static final float TALL_CARD_H = 154;
    private static final float TALL_LIFT = 8;
    /** Ranked rows shown; a ninth (your own row, below a dotted gap) is shown when you're not among them. */
    private static final int SLOTS = 8;
    private static final float ROW_GAP = 5;

    private EventScreenView() {
    }

    /**
     * @param pixelsPerUnit real pixels per GUI unit (the GUI scale), to keep the layout crisp
     * @param page          the page to draw; null draws only the backdrop
     * @param t             seconds since this page appeared
     * @param cardT         seconds since a card first appeared in the current run of card pages
     *                      (the card only slides in once, not on every page)
     */
    public static void render(Painter p, int width, int height, int pixelsPerUnit, EventPage page, float t, float cardT) {
        backdrop(p, width, height);
        if (page == null) {
            p.flush();
            return;
        }

        float fit = Math.min(width / (float) CW, height / (float) CH);
        float snapped = (float) Math.floor(fit * pixelsPerUnit) / pixelsPerUnit;
        float scale = Math.max(0.1f, snapped >= fit * 0.85f ? snapped : fit);
        p.push();
        p.translate(Math.round((width - CW * scale) / 2f), Math.round((height - CH * scale) / 2f));
        p.scale(scale, scale);

        switch (page.kind()) {
            case TITLE -> titlePage(p, page, t);
            case COUNTDOWN -> countdownPage(p, page, t);
            case GAME_OVER -> gameOverPage(p, page, t);
            case TEXT, EARNED, LIST, STANDINGS -> cardPage(p, page, t, cardT);
        }
        p.pop();
        p.flush();
    }

    // ---------------------------------------------------------------- backdrop

    /** The loading screen's banners at rest, dimmed, with the gold rod on top and a soft vignette. */
    private static void backdrop(Painter p, int w, int h) {
        float slot = w / 8f;
        float vy = h / 1080f; // the loading screen's banner art is authored for a 1080 px tall screen
        for (int i = 0; i < 8; i++) {
            float x0 = slot * i, x1 = slot * (i + 1);
            p.fill(x0, 0, x1 + 0.5f, h, i % 2 == 0 ? NAVY : NAVY_DEEP);
            p.fill(x0 + slot * 16 / 240f, 0, x0 + slot * 22 / 240f, h, HIGHLIGHT);
        }
        // Dim the cloth so the card and text stand out; the chevrons stay bright over it.
        p.fill(0, 0, w, h, Draw.withAlpha(SHADE, 0x59));
        for (int i = 0; i < 8; i++) {
            float x0 = slot * i, x1 = slot * (i + 1), xm = (x0 + x1) / 2f;
            float top = 10 * vy, band = 80 * vy, tip = 122 * vy;
            p.fill(x0, top, x1 + 0.5f, band, TEAM_COLOR[i]);
            p.tri(x0, band, x1 + 0.5f, band, xm, tip, TEAM_COLOR[i]);
            p.quad(x0, band, xm, tip, xm, tip + 14 * vy, x0, band + 14 * vy, CHEVRON_SHADOW);
            p.quad(xm, tip, x1, band, x1, band + 14 * vy, xm, tip + 14 * vy, CHEVRON_SHADOW);
        }
        // Vignette: darker towards the bottom and the sides.
        Draw.gradient(p, 0, h * 0.5f, w, h * 0.5f + 1, Draw.withAlpha(SHADE, 0), Draw.withAlpha(SHADE, 0xB0));
        int bands = 10;
        float side = w * 0.18f;
        for (int k = 0; k < bands; k++) {
            int a = Math.round(0x70 * (1 - k / (float) bands));
            float x = side * k / bands;
            p.fill(x, 0, x + side / bands + 0.05f, h, Draw.withAlpha(SHADE, a / 3));
            p.fill(w - x - side / bands - 0.05f, 0, w - x, h, Draw.withAlpha(SHADE, a / 3));
        }
        // The rod: dark underside, gold bar with a lighter top edge.
        float rod = Math.max(2, 26 * vy), under = Math.max(3, 36 * vy);
        p.fill(0, 0, w, under, OUTLINE);
        p.fill(0, 0, w, rod, GOLD_SHADE);
        p.fill(0, 0, w, rod * 0.55f, GOLD);
    }

    // ---------------------------------------------------------------- pages

    private static void header(Painter p, EventPage page) {
        header(p, page, 0);
    }

    private static void header(Painter p, EventPage page, float lift) {
        glyph(p, CROWN, CW / 2f, 31 - lift * 0.75f, 1.5f, WHITE);
        title(p, page.game(), CW / 2f, 49 - lift, 2f, GOLD);
        if (!page.tag().isEmpty()) centered(p, page.tag(), CW / 2f, 65 - lift * 1.25f, MUTED, false);
    }

    /** The outro's result pages, which get the taller card. */
    private static boolean tall(EventPage page) {
        return page.kind() == EventPage.Kind.EARNED || page.kind() == EventPage.Kind.LIST
                || page.kind() == EventPage.Kind.STANDINGS;
    }

    private static void titlePage(Painter p, EventPage page, float t) {
        float pop = Draw.easeOutBack((t - 0.05f) / 0.4f);
        if (pop > 0) {
            glyph(p, CROWN, CW / 2f, 58 + (1 - pop) * 6, 4f * pop, WHITE);
            title(p, page.game(), CW / 2f, 100, 4f * pop, GOLD);
        }
        float in = Draw.clamp01((t - 0.35f) / 0.3f);
        ornament(p, CW / 2f, 127, 70 * Draw.easeOutCubic(in), in);
        float y = 141;
        for (EventPage.Line line : page.lines()) {
            for (String part : wrap(p, line.text(), CW - 80, line.bold())) {
                centered(p, part, CW / 2f, y, Draw.fade(0xFF000000 | line.color(), in), line.bold());
                y += 11;
            }
        }
        if (!page.tag().isEmpty()) pill(p, page.tag(), CW / 2f, Math.max(y + 8, 172), in);
        timer(p, page, t, CW / 2f, CH - 14, true, in);
    }

    private static void countdownPage(Painter p, EventPage page, float t) {
        title(p, page.game(), CW / 2f, 40, 2f, GOLD);
        centered(p, page.title().isEmpty() ? "starts in" : page.title(), CW / 2f, 57, MUTED, false);
        int n = page.number();
        int color = switch (n) {
            case 3 -> 0xFFFF5555;
            case 2 -> 0xFFFFAA00;
            case 1 -> 0xFF55FF55;
            default -> GOLD;
        };
        float s = 8f * (1 + 0.3f * (1 - Draw.easeOutCubic(t / 0.25f)));
        float glow = Draw.clamp01(1 - t / 0.5f);
        if (glow > 0) diamond(p, CW / 2f, 118, 46 + 10 * (1 - glow), Draw.withAlpha(color, Math.round(40 * glow)));
        title(p, String.valueOf(n), CW / 2f, 118, s, color);
        // Ten pips, one per second left.
        int total = Math.max(10, n);
        float gap = 13;
        float x0 = CW / 2f - (total - 1) * gap / 2f;
        for (int i = 0; i < total; i++) {
            boolean lit = i < n;
            float x = x0 + i * gap;
            diamond(p, x, 184, 4.5f, OUTLINE);
            diamond(p, x, 184, 3.5f, lit ? color : NAVY_DEEP);
        }
    }

    private static void gameOverPage(Painter p, EventPage page, float t) {
        float in = Draw.clamp01(t / 0.3f);
        title(p, page.game(), CW / 2f, 62, 2f, Draw.fade(GOLD, in));
        float s = 5f * Draw.easeOutBack((t - 0.05f) / 0.4f);
        String text = page.title().isEmpty() ? "Game Over!" : page.title();
        if (s > 0) title(p, text, CW / 2f, 104, s, RED_SOFT);
        float line = Draw.clamp01((t - 0.3f) / 0.3f);
        ornament(p, CW / 2f, 140, 90 * Draw.easeOutCubic(line), line);
        float y = 154;
        for (EventPage.Line l : page.lines()) {
            centered(p, l.text(), CW / 2f, y, Draw.fade(0xFF000000 | l.color(), line), l.bold());
            y += 11;
        }
    }

    private static void cardPage(Painter p, EventPage page, float t, float cardT) {
        boolean tall = tall(page);
        header(p, page, tall ? TALL_LIFT : 0);

        float slide = Draw.easeOutCubic(cardT / 0.3f);
        float x = CARD_X, w = CARD_W;
        float y = (tall ? TALL_CARD_Y : CARD_Y) + (1 - slide) * 10, h = tall ? TALL_CARD_H : CARD_H;
        card(p, x, y, w, h, slide);
        if (slide <= 0) return;

        float inner = x + PAD;
        float innerW = w - PAD * 2;
        float top = y + 9;
        if (!page.title().isEmpty()) {
            String icon = page.kind() == EventPage.Kind.LIST || page.kind() == EventPage.Kind.STANDINGS ? TROPHY : "";
            float tx = inner;
            if (!icon.isEmpty()) {
                glyph(p, icon, tx + 4, top + 5, 1f, Draw.fade(WHITE, slide));
                tx += 12;
            }
            titleLeft(p, page.title(), tx, top + 5, 1f, Draw.fade(GOLD, slide));
            top += 15;
            p.fill(inner, top, inner + innerW, top + 1, RULE);
            top += 6;
        }
        boolean footer = page.step() > 0 || !page.timerLabel().isEmpty();
        float bottom = y + h - (footer ? FOOTER_H + 4 : 8);

        switch (page.kind()) {
            case EARNED -> earned(p, page, t, inner, top, innerW, bottom);
            case LIST -> rows(p, page, t, inner, top, innerW, bottom);
            case STANDINGS -> standings(p, page, t, inner, top, innerW, bottom);
            default -> textLines(p, page, t, inner, top, innerW, bottom);
        }

        if (footer) {
            float fy = y + h - FOOTER_H;
            p.fill(inner, fy - 2, inner + innerW, fy - 1, RULE);
            if (page.step() > 0) pips(p, page.step(), page.steps(), inner + 4, fy + 6);
            timer(p, page, t, inner + innerW, fy + 6, false, 1f);
        }
    }

    /** Text and bullet lines, centered vertically in the space they have. */
    private static void textLines(Painter p, EventPage page, float t, float x, float top, float w, float bottom) {
        List<List<String>> wrapped = new ArrayList<>();
        float total = 0;
        for (EventPage.Line line : page.lines()) {
            float indent = line.style() == EventPage.Style.BULLET ? 12 : 0;
            List<String> parts = wrap(p, line.text(), w - indent, line.bold());
            wrapped.add(parts);
            total += parts.size() * 11 + 5;
        }
        total -= 5;
        boolean centerText = page.lines().stream().allMatch(l -> l.style() == EventPage.Style.TEXT);
        float y = top + Math.min(12, Math.max(0, (bottom - top - total) / 2f)) + 4;
        for (int i = 0; i < page.lines().size(); i++) {
            EventPage.Line line = page.lines().get(i);
            float in = Draw.clamp01((t - 0.08f - i * 0.12f) / 0.25f);
            float dx = (1 - Draw.easeOutCubic(in)) * 6;
            int color = Draw.fade(0xFF000000 | line.color(), in);
            boolean bullet = line.style() == EventPage.Style.BULLET;
            if (bullet) {
                diamond(p, x + 4 + dx, y, 3f, Draw.fade(OUTLINE, in));
                diamond(p, x + 4 + dx, y, 2f, Draw.fade(GOLD, in));
            }
            for (String part : wrapped.get(i)) {
                if (centerText) centered(p, part, x + w / 2f, y, color, line.bold());
                else left(p, part, x + (bullet ? 12 : 0) + dx, y, color, line.bold());
                y += 11;
            }
            y += 5;
        }
    }

    /**
     * Ranked rows: badge, team icon, name, value; the viewer's own row on a gold tint. A ninth row
     * (the viewer, when not in the top 8) sits below a dotted gap.
     */
    private static void rows(Painter p, EventPage page, float t, float x, float top, float w, float bottom) {
        List<EventPage.Line> lines = page.lines().size() > SLOTS + 1 ? page.lines().subList(0, SLOTS + 1) : page.lines();
        boolean extra = lines.size() > SLOTS;
        float gap = extra ? ROW_GAP : 0;
        float rowH = Math.min(13, (bottom - top - gap) / Math.max(1, lines.size()));
        for (int i = 0; i < lines.size(); i++) {
            EventPage.Line line = lines.get(i);
            float y = top + rowH / 2f + i * rowH + (i >= SLOTS ? gap : 0);
            float in = Draw.clamp01((t - 0.08f - i * 0.07f) / 0.25f);
            if (in <= 0) continue;
            if (i == SLOTS) gapDots(p, x, top + SLOTS * rowH + gap / 2f, in);
            float dx = (1 - Draw.easeOutCubic(in)) * 8;
            float y0 = y - rowH / 2f + 0.5f, y1 = y + rowH / 2f - 0.5f;
            if (line.style() != EventPage.Style.ROW) {
                centered(p, line.text(), x + w / 2f, y, Draw.fade(0xFF000000 | line.color(), in), line.bold());
                continue;
            }
            if (line.highlight()) {
                p.fill(x - 4, y0, x + w + 4, y1, Draw.fade(MINE_ROW, in));
                p.fill(x - 4, y0, x - 2, y1, Draw.fade(GOLD, in));
            } else if (i % 2 == 1) {
                p.fill(x - 4, y0, x + w + 4, y1, Draw.fade(ROW_STRIPE, in));
            }
            float bx = x + 2 + dx;
            badge(p, line.rank(), bx, y, in);
            float nx = bx + 16;
            if (line.team() >= 0 && line.team() < 8) {
                glyph(p, teamGlyph(line.team()), nx + 4, y, 1f, Draw.fade(WHITE, in));
                nx += 12;
            }
            left(p, line.text(), nx, y, Draw.fade(0xFF000000 | line.color(), in), line.bold() || line.highlight());
            if (!line.value().isEmpty()) {
                int vw = width(p, line.value(), false);
                left(p, line.value(), x + w - vw - 2, y, Draw.fade(GOLD, in), false);
            }
        }
    }

    /** Three dots under the badge column: the rows between the top 8 and your own row. */
    private static void gapDots(Painter p, float x, float cy, float alpha) {
        if (alpha <= 0) return;
        for (int k = -1; k <= 1; k++) {
            float dx = x + 8 + k * 3;
            p.fill(dx - 0.5f, cy - 0.5f, dx + 0.5f, cy + 0.5f, Draw.fade(MUTED, alpha));
        }
    }

    // Standings timeline (seconds into the page).
    private static final float ST_COUNT = 1.6f;   // this game's points count up
    private static final float ST_COUNT_LEN = 1.2f;
    private static final float ST_SLIDE = 3.2f;   // the rows slide to their new places
    private static final float ST_SLIDE_LEN = 1.0f;
    private static final float ST_ARROWS = 4.1f;  // climbed / dropped arrows
    private static final int UP = 0xFF55FF55;
    private static final int DOWN = 0xFFFF5555;

    /**
     * The event standings: rows appear in their order before this game with the old totals, this
     * game's points count up ("+184" in green), the rows slide to their new places, and arrows show
     * how many places each row climbed (green) or dropped (red).
     *
     * With more than 8 lines (the players' standings), only the top 8 show: rows leaving the top 8
     * slide down and fade out, rows entering it fade in and slide up, and the viewer's own row
     * (highlight) stays in sight below a dotted gap while it is outside the top 8.
     */
    private static void standings(Painter p, EventPage page, float t, float x, float top, float w, float bottom) {
        List<EventPage.Line> lines = page.lines();
        int n = lines.size();
        if (n == 0) return;
        boolean extra = n > SLOTS;
        float gap = extra ? ROW_GAP : 0;
        float rowH = Math.min(13, (bottom - top - gap) / (extra ? SLOTS + 1 : n));

        // Where each row stood before: by the old total (then old rank, then new place).
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> {
            EventPage.Line la = lines.get(a), lb = lines.get(b);
            if (la.prevValue() != lb.prevValue()) return Integer.compare(lb.prevValue(), la.prevValue());
            if (la.prevRank() != lb.prevRank()) return Integer.compare(la.prevRank(), lb.prevRank());
            return Integer.compare(a, b);
        });
        int[] oldIndex = new int[n];
        for (int k = 0; k < n; k++) oldIndex[order[k]] = k;

        float count = smooth(Draw.clamp01((t - ST_COUNT) / ST_COUNT_LEN));
        float slide = smooth(Draw.clamp01((t - ST_SLIDE) / ST_SLIDE_LEN));
        float arrows = Draw.clamp01((t - ST_ARROWS) / 0.3f);

        // Columns from the right: total, "+gain", arrow.
        int valueW = 0, gainW = 0;
        for (EventPage.Line l : lines) {
            valueW = Math.max(valueW, width(p, String.valueOf(Math.max(l.total(), l.prevValue())), false));
            gainW = Math.max(gainW, width(p, "+" + Math.max(0, l.total() - l.prevValue()), false));
        }
        float valueRight = x + w - 2;
        float gainRight = valueRight - valueW - 8;
        float arrowRight = gainRight - gainW - 10;

        // Stripes stay put; the rows move over them.
        for (int j = 0; j < Math.min(n, SLOTS); j++) {
            float in = Draw.clamp01((t - 0.08f - j * 0.07f) / 0.25f);
            if (j % 2 == 1) {
                float y = top + j * rowH;
                p.fill(x - 4, y + 0.5f, x + w + 4, y + rowH - 0.5f, Draw.fade(ROW_STRIPE, in));
            }
        }
        // Rows that leave the top 8 first, then the ones that drop, stay, climb, and the viewer's
        // row last, so the climbers pass over the others and your own row stays in sight.
        List<Integer> drawOrder = new ArrayList<>();
        for (int i = 0; i < n; i++) drawOrder.add(i);
        drawOrder.sort((a, b) -> Integer.compare(drawKey(lines.get(a), oldIndex[a], a), drawKey(lines.get(b), oldIndex[b], b)));
        boolean moving = slide > 0 && slide < 1;

        for (int i : drawOrder) {
            EventPage.Line line = lines.get(i);
            boolean mine = line.highlight();
            // Rows outside the top 8 wait in the slot under it (your own row stays visible there);
            // the others fade in / out only while passing through that last slot, solid elsewhere.
            float from = Math.min(oldIndex[i], SLOTS), to = Math.min(i, SLOTS);
            float pos = from + (to - from) * slide;
            float shown = mine ? 1 : Draw.clamp01(SLOTS - pos);
            if (shown <= 0) continue;
            float appear = Draw.clamp01((t - 0.08f - Math.min(oldIndex[i], SLOTS) * 0.07f) / 0.25f);
            float in = appear * shown;
            if (in <= 0) continue;
            float cy = top + rowH / 2f + pos * rowH + gap * Draw.clamp01(pos - (SLOTS - 1));
            float y0 = cy - rowH / 2f + 0.5f, y1 = cy + rowH / 2f - 0.5f;
            float dx = (1 - Draw.easeOutCubic(appear)) * 8;
            if (mine && extra) {
                // The dots between the top 8 and your row, while your row is below it.
                float wasBelow = oldIndex[i] >= SLOTS ? 1 : 0, isBelow = i >= SLOTS ? 1 : 0;
                gapDots(p, x, top + SLOTS * rowH + gap / 2f, Math.min(in, wasBelow + (isBelow - wasBelow) * slide));
            }
            if (moving && !mine) {
                // Solid while sliding, so passing rows cover each other cleanly.
                p.fill(x - 4, y0 - 0.5f, x + w + 4, y1 + 0.5f, Draw.fade(OUTLINE, shown));
                p.fill(x - 4, y0, x + w + 4, y1, Draw.fade(ROW_SOLID, shown));
            }
            if (mine) {
                if (moving) p.fill(x - 4, y0 - 0.5f, x + w + 4, y1 + 0.5f, OUTLINE);
                p.fill(x - 4, y0, x + w + 4, y1, Draw.fade(MINE_ROW, in));
                p.fill(x - 4, y0, x - 2, y1, Draw.fade(GOLD, in));
            }
            int before = line.prevRank() > 0 ? line.prevRank() : oldIndex[i] + 1;
            float bx = x + 2 + dx;
            badge(p, slide < 0.5f ? before : line.rank(), bx, cy, in);
            float nx = bx + 16;
            if (line.team() >= 0 && line.team() < 8) {
                glyph(p, teamGlyph(line.team()), nx + 4, cy, 1f, Draw.fade(WHITE, in));
                nx += 12;
            }
            left(p, line.text(), nx, cy, Draw.fade(0xFF000000 | line.color(), in), mine);

            int gain = line.total() - line.prevValue();
            String total = String.valueOf(Math.round(line.prevValue() + gain * count));
            left(p, total, valueRight - width(p, total, false), cy, Draw.fade(GOLD, in), false);
            if (count > 0 && gain != 0) {
                String g = (gain > 0 ? "+" : "") + gain;
                left(p, g, gainRight - width(p, g, false), cy, Draw.fade(gain > 0 ? UP : DOWN, Math.min(in, count * 3)), false);
            }
            if (arrows > 0) {
                int moved = before - line.rank();
                float ax = arrowRight;
                float a = Math.min(arrows, in);
                if (moved == 0) {
                    p.fill(ax - 6, cy - 0.5f, ax - 2, cy + 0.5f, Draw.fade(MUTED, a));
                } else {
                    String num = String.valueOf(Math.abs(moved));
                    int color = moved > 0 ? UP : DOWN;
                    float nw = width(p, num, false);
                    left(p, num, ax - nw, cy, Draw.fade(color, a), false);
                    float tx = ax - nw - 6;
                    float lift = (1 - Draw.easeOutCubic(arrows)) * (moved > 0 ? 3 : -3);
                    if (moved > 0) p.tri(tx - 3, cy + 2 + lift, tx + 3, cy + 2 + lift, tx, cy - 2.5f + lift, Draw.fade(color, a));
                    else p.tri(tx - 3, cy - 2 + lift, tx + 3, cy - 2 + lift, tx, cy + 2.5f + lift, Draw.fade(color, a));
                }
            }
        }
    }

    /** Draw order of a standings row: leaving the top 8, dropping, staying, climbing, then your own. */
    private static int drawKey(EventPage.Line line, int oldIndex, int newIndex) {
        if (line.highlight()) return 99;
        if (newIndex >= SLOTS) return -2;
        return Integer.signum(oldIndex - newIndex);
    }

    private static float smooth(float t) {
        return t * t * (3 - 2 * t);
    }

    /** The coin and a big "+124", then the lines under it. */
    private static void earned(Painter p, EventPage page, float t, float x, float top, float w, float bottom) {
        float cx = x + w / 2f;
        float lines = page.lines().size() * 11;
        float cy = top + Math.max(18, (bottom - top - lines - 16) / 2f);
        // Count up over the first second.
        float k = Draw.easeOutCubic(t / 1.0f);
        String number = "+" + Math.round(page.number() * k);
        float s = 3.5f;
        float numW = p.fontWidth("+" + page.number(), EventPage.TITLE_FONT) * s;
        float pop = Draw.easeOutBack(t / 0.35f);
        glyph(p, COIN, cx - numW / 2f - 12, cy, 4f * pop, WHITE);
        titleLeft(p, number, cx - numW / 2f + 10, cy, s, GOLD);
        float y = cy + 26;
        for (int i = 0; i < page.lines().size(); i++) {
            EventPage.Line line = page.lines().get(i);
            float in = Draw.clamp01((t - 0.3f - i * 0.15f) / 0.25f);
            centered(p, line.text(), cx, y, Draw.fade(0xFF000000 | line.color(), in), line.bold());
            y += 11;
        }
    }

    // ---------------------------------------------------------------- pieces

    /** The ink card: drop shadow, outline, see-through ink, the gold rod on top with a pink gem. */
    private static void card(Painter p, float x, float y, float w, float h, float alpha) {
        if (alpha <= 0) return;
        roundRect(p, x + 2, y + 3, w, h, Draw.fade(0x66000000, alpha));
        roundRect(p, x, y, w, h, Draw.fade(OUTLINE, alpha));
        roundRect(p, x + 1, y + 1, w - 2, h - 2, Draw.fade(CARD, alpha));
        p.fill(x + 2, y + 1, x + w - 2, y + 2, Draw.fade(GOLD, alpha));
        p.fill(x + 1, y + 2, x + w - 1, y + 3, Draw.fade(GOLD, alpha));
        p.fill(x + 1, y + 3, x + w - 1, y + 4, Draw.fade(GOLD_LO, alpha));
        diamond(p, x + w / 2f, y + 2.5f, 5f, Draw.fade(OUTLINE, alpha));
        diamond(p, x + w / 2f, y + 2.5f, 4f, Draw.fade(PINK, alpha));
        diamond(p, x + w / 2f - 1, y + 1.5f, 1.2f, Draw.fade(0xFFFFD0E8, alpha));
    }

    /** A rectangle with two-step pixel corners. */
    static void roundRect(Painter p, float x, float y, float w, float h, int color) {
        p.fill(x + 2, y, x + w - 2, y + 1, color);
        p.fill(x + 1, y + 1, x + w - 1, y + 2, color);
        p.fill(x, y + 2, x + w, y + h - 2, color);
        p.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color);
        p.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
    }

    private static void badge(Painter p, int rank, float x, float cy, float in) {
        int fill = switch (rank) {
            case 1 -> GOLD;
            case 2 -> SILVER;
            case 3 -> BRONZE;
            default -> NAVY;
        };
        roundRect(p, x, cy - 5.5f, 12, 11, Draw.fade(OUTLINE, in));
        roundRect(p, x + 1, cy - 4.5f, 10, 9, Draw.fade(fill, in));
        String s = String.valueOf(rank);
        int color = rank <= 3 ? OUTLINE : WHITE;
        p.text(s, x + 6 - (p.textWidth(s) - 1) / 2f, cy - 3.5f, Draw.fade(color, in), false);
    }

    /** Page dots: done ones gold-dark, this one gold, the rest outline-only. */
    private static void pips(Painter p, int step, int steps, float x, float cy) {
        for (int i = 1; i <= steps; i++) {
            float px = x + (i - 1) * 9;
            diamond(p, px, cy, 3.5f, OUTLINE);
            diamond(p, px, cy, 2.5f, i == step ? GOLD : i < step ? GOLD_LO : NAVY);
        }
    }

    /** "Starts in 0:42" with the clock glyph; right-aligned at x, or centered. */
    private static void timer(Painter p, EventPage page, float t, float x, float cy, boolean center, float alpha) {
        if (page.timerLabel().isEmpty() || alpha <= 0) return;
        int left = Math.max(0, (int) Math.ceil(page.seconds() - t));
        String time = (left / 60) + ":" + String.format("%02d", left % 60);
        String label = page.timerLabel() + " ";
        float w = 11 + width(p, label, false) + width(p, time, true);
        float x0 = center ? x - w / 2f : x - w;
        glyph(p, CLOCK, x0 + 4, cy, 1f, Draw.fade(WHITE, alpha));
        left(p, label, x0 + 11, cy, Draw.fade(MUTED, alpha), false);
        left(p, time, x0 + 11 + width(p, label, false), cy, Draw.fade(WHITE, alpha), true);
    }

    /** A dark rounded pill with muted text (the "GAME 3/8 · 1.5x" tag). */
    private static void pill(Painter p, String text, float cx, float cy, float alpha) {
        float w = width(p, text, false) + 12;
        roundRect(p, cx - w / 2f, cy - 6.5f, w, 13, Draw.fade(OUTLINE, alpha));
        roundRect(p, cx - w / 2f + 1, cy - 5.5f, w - 2, 11, Draw.fade(0xFF1B2250, alpha));
        centered(p, text, cx, cy, Draw.fade(MUTED, alpha), false);
    }

    /** A gold line with a diamond in the middle. */
    private static void ornament(Painter p, float cx, float cy, float half, float alpha) {
        if (alpha <= 0) return;
        p.fill(cx - half, cy - 0.5f, cx - 5, cy + 0.5f, Draw.fade(GOLD_LO, alpha));
        p.fill(cx + 5, cy - 0.5f, cx + half, cy + 0.5f, Draw.fade(GOLD_LO, alpha));
        diamond(p, cx, cy, 3f, Draw.fade(GOLD, alpha));
    }

    static void diamond(Painter p, float cx, float cy, float r, int color) {
        p.quad(cx, cy - r, cx - r, cy, cx, cy + r, cx + r, cy, color);
    }

    // ---------------------------------------------------------------- text

    /** Default-font text, left edge at x, vertically centered on cy. */
    private static void left(Painter p, String text, float x, float cy, int color, boolean bold) {
        p.styledText(text, x, cy - 4, color, true, bold, false);
    }

    private static void centered(Painter p, String text, float cx, float cy, int color, boolean bold) {
        left(p, text, cx - width(p, text, bold) / 2f, cy, color, bold);
    }

    /** Text width without the empty column the font leaves after the last letter. */
    private static int width(Painter p, String text, boolean bold) {
        return text.isEmpty() ? 0 : p.styledWidth(text, bold) - 1;
    }

    /** Title-font text centered on (cx, cy) at a scale. */
    private static void title(Painter p, String text, float cx, float cy, float scale, int color) {
        if (scale <= 0 || text.isEmpty()) return;
        p.push();
        p.translate(cx, cy);
        p.scale(scale, scale);
        p.fontText(text, EventPage.TITLE_FONT, -(p.fontWidth(text, EventPage.TITLE_FONT) - 1) / 2f, -4.5f, color, scale < 2.5f);
        p.pop();
    }

    private static void titleLeft(Painter p, String text, float x, float cy, float scale, int color) {
        if (scale <= 0 || text.isEmpty()) return;
        p.push();
        p.translate(x, cy);
        p.scale(scale, scale);
        p.fontText(text, EventPage.TITLE_FONT, 0, -4.5f, color, scale < 2.5f);
        p.pop();
    }

    /** A font glyph (icon) centered on (cx, cy); glyphs are 8 units tall with their top at the text top. */
    private static void glyph(Painter p, String glyph, float cx, float cy, float scale, int color) {
        if (scale <= 0) return;
        p.push();
        p.translate(cx, cy);
        p.scale(scale, scale);
        p.text(glyph, -(p.textWidth(glyph) - 1) / 2f, -4f, color, false);
        p.pop();
    }

    /** Splits text into lines no wider than maxWidth, breaking between words. */
    static List<String> wrap(Painter p, String text, float maxWidth, boolean bold) {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : text.trim().split(" ")) {
            String candidate = current.isEmpty() ? word : current + " " + word;
            if (!current.isEmpty() && p.styledWidth(candidate, bold) > maxWidth) {
                lines.add(current.toString());
                current = new StringBuilder(word);
            } else {
                current = new StringBuilder(candidate);
            }
        }
        if (!current.isEmpty() || lines.isEmpty()) lines.add(current.toString());
        return lines;
    }
}
