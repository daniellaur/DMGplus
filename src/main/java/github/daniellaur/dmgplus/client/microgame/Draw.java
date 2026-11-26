package github.daniellaur.dmgplus.client.microgame;

/** Drawing helpers on top of {@link Painter}: shapes, vanilla textures, menu-style widgets, text. */
public final class Draw {

    public static final int WHITE = 0xFFFFFFFF;
    private static final int OUTLINE = 0xFF14141F;

    private Draw() {
    }

    // ---------------------------------------------------------------- shapes

    public static void rect(Painter p, float x, float y, float w, float h, int color) {
        p.fill(x, y, x + w, y + h, color);
    }

    /** Rectangle with a darker 1-unit border. */
    public static void box(Painter p, float x, float y, float w, float h, int fill, int border) {
        rect(p, x, y, w, h, border);
        rect(p, x + 1, y + 1, w - 2, h - 2, fill);
    }

    /** Vertical gradient made of horizontal bands. */
    public static void gradient(Painter p, float x, float y, float w, float h, int top, int bottom) {
        int bands = Math.max(1, Math.min(32, Math.round(h / 3)));
        float bandH = h / bands;
        for (int i = 0; i < bands; i++) {
            int color = mix(top, bottom, bands == 1 ? 0 : i / (float) (bands - 1));
            // Overlap by a hair so no seams show at fractional scales.
            p.fill(x, y + i * bandH, x + w, y + (i + 1) * bandH + 0.05f, color);
        }
    }

    /** Filled circle built from half-unit horizontal spans. */
    public static void circle(Painter p, float cx, float cy, float radius, int color) {
        ellipse(p, cx, cy, radius, radius, color);
    }

    public static void ellipse(Painter p, float cx, float cy, float rx, float ry, int color) {
        if (rx <= 0 || ry <= 0) return;
        float step = 0.5f;
        for (float y = -ry; y < ry; y += step) {
            float mid = (y + step / 2) / ry;
            float half = rx * (float) Math.sqrt(Math.max(0, 1 - mid * mid));
            if (half > 0.01f) {
                p.fill(cx - half, cy + y, cx + half, cy + y + step + 0.02f, color);
            }
        }
    }

    // ---------------------------------------------------------------- Minecraft textures

    /** A 16x16 block texture, e.g. block(p, "dirt", ...). */
    public static void block(Painter p, String name, float x, float y, float size) {
        block(p, name, x, y, size, WHITE);
    }

    public static void block(Painter p, String name, float x, float y, float size, int tint) {
        p.texture("block/" + name, x, y, size, size, 0, 0, 16, 16, 16, 16, tint);
    }

    /** A 16x16 texture by full path, e.g. "item/diamond" or "block/torch". */
    public static void icon(Painter p, String path, float x, float y, float size) {
        icon(p, path, x, y, size, WHITE);
    }

    public static void icon(Painter p, String path, float x, float y, float size, int tint) {
        p.texture(path, x, y, size, size, 0, 0, 16, 16, 16, 16, tint);
    }

    /** Fills a rectangle with a 16x16 texture repeated every {@code tile} units (cut off at the edges). */
    public static void tile(Painter p, String path, float x, float y, float w, float h, float tile, int tint) {
        for (float ty = 0; ty < h - 0.01f; ty += tile) {
            float th = Math.min(tile, h - ty);
            int vh = Math.max(1, Math.round(16 * th / tile));
            for (float tx = 0; tx < w - 0.01f; tx += tile) {
                float tw = Math.min(tile, w - tx);
                int uw = Math.max(1, Math.round(16 * tw / tile));
                p.texture(path, x + tx, y + ty, tw, th, 0, 0, uw, vh, 16, 16, tint);
            }
        }
    }

    /** Light-gray inventory-style window with the classic bevel. */
    public static void panel(Painter p, float x, float y, float w, float h) {
        rect(p, x + 1, y, w - 2, h, 0xFF000000);
        rect(p, x, y + 1, w, h - 2, 0xFF000000);
        rect(p, x + 1, y + 1, w - 2, h - 2, 0xFFC6C6C6);
        rect(p, x + 1, y + 1, w - 3, 2, 0xFFFFFFFF);
        rect(p, x + 1, y + 1, 2, h - 3, 0xFFFFFFFF);
        rect(p, x + 3, y + h - 3, w - 4, 2, 0xFF555555);
        rect(p, x + w - 3, y + 3, 2, h - 4, 0xFF555555);
    }

    /** Inventory slot (sunken square) of the given outer size. */
    public static void slot(Painter p, float x, float y, float size) {
        rect(p, x, y, size, size, 0xFF8B8B8B);
        rect(p, x, y, size - 1, 1, 0xFF373737);
        rect(p, x, y, 1, size - 1, 0xFF373737);
        rect(p, x + 1, y + size - 1, size - 1, 1, 0xFFFFFFFF);
        rect(p, x + size - 1, y + 1, 1, size - 1, 0xFFFFFFFF);
    }

    /** Stone-gray button like the game's menus. */
    public static void button(Painter p, float x, float y, float w, float h, boolean pressed) {
        int face = pressed ? 0xFF5A5A5A : 0xFF6F6F6F;
        int light = pressed ? 0xFF4A4A4A : 0xFFA9A9A9;
        int dark = pressed ? 0xFF6F6F6F : 0xFF3C3C3C;
        rect(p, x, y, w, h, 0xFF000000);
        rect(p, x + 1, y + 1, w - 2, h - 2, face);
        rect(p, x + 1, y + 1, w - 2, 1, light);
        rect(p, x + 1, y + 1, 1, h - 2, light);
        rect(p, x + 1, y + h - 3, w - 2, 2, dark);
    }

    /** A control label drawn as a menu button, centered on (cx, cy). Returns its width. */
    public static float keycap(Painter p, String label, float cx, float cy) {
        float w = keycapWidth(p, label);
        float h = 18;
        button(p, cx - w / 2, cy - h / 2, w, h, false);
        p.text(label, cx - p.textWidth(label) / 2f, cy - h / 2 + (h - 2 - p.lineHeight()) / 2f + 1, WHITE, true);
        return w;
    }

    public static float keycapWidth(Painter p, String label) {
        return Math.max(20, p.textWidth(label) + 12);
    }

    // ---------------------------------------------------------------- text

    public static void text(Painter p, String text, float x, float y, int color) {
        p.text(text, x, y, color, true);
    }

    public static void centeredText(Painter p, String text, float cx, float y, int color) {
        p.text(text, cx - p.textWidth(text) / 2f, y, color, true);
    }

    /** Text centered on (cx, cy), scaled up, with a drop shadow. */
    public static void bigText(Painter p, String text, float cx, float cy, float scale, int color) {
        p.push();
        p.translate(cx, cy);
        p.scale(scale, scale);
        p.text(text, -p.textWidth(text) / 2f, -p.lineHeight() / 2f + 1, color, true);
        p.pop();
    }

    /** Big text with a thick dark outline, for headline words. */
    public static void headline(Painter p, String text, float cx, float cy, float scale, int color) {
        p.push();
        p.translate(cx, cy);
        p.scale(scale, scale);
        float x = -p.textWidth(text) / 2f;
        float y = -p.lineHeight() / 2f + 1;
        int outline = withAlpha(OUTLINE, alpha(color));
        p.text(text, x + 1, y + 1.6f, outline, false); // drop shadow
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                if (dx != 0 || dy != 0) {
                    p.text(text, x + dx * 0.75f, y + dy * 0.75f, outline, false);
                }
            }
        }
        p.text(text, x, y, color, false);
        p.pop();
    }

    /** Small text with a 1-unit black outline, like the XP level number. */
    public static void outlinedText(Painter p, String text, float cx, float y, int color) {
        float x = cx - p.textWidth(text) / 2f;
        int outline = withAlpha(0xFF000000, alpha(color));
        p.text(text, x + 1, y, outline, false);
        p.text(text, x - 1, y, outline, false);
        p.text(text, x, y + 1, outline, false);
        p.text(text, x, y - 1, outline, false);
        p.text(text, x, y, color, false);
    }

    // ---------------------------------------------------------------- math & color

    public static float lerp(float t, float from, float to) {
        return from + (to - from) * t;
    }

    public static float clamp01(float t) {
        return Math.max(0f, Math.min(1f, t));
    }

    /** Overshooting ease for "pop in" animations. */
    public static float easeOutBack(float t) {
        t = clamp01(t);
        float c1 = 1.70158f;
        float c3 = c1 + 1;
        float u = t - 1;
        return 1 + c3 * u * u * u + c1 * u * u;
    }

    public static float easeOutCubic(float t) {
        float u = 1 - clamp01(t);
        return 1 - u * u * u;
    }

    public static int alpha(int argb) {
        return argb >>> 24;
    }

    public static int withAlpha(int argb, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (argb & 0xFFFFFF);
    }

    /** Multiply a color's alpha by {@code factor} (0..1). */
    public static int fade(int argb, float factor) {
        return withAlpha(argb, Math.round(alpha(argb) * clamp01(factor)));
    }

    public static int mix(int a, int b, float t) {
        t = clamp01(t);
        int aa = a >>> 24, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = b >>> 24, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return (Math.round(aa + (ba - aa) * t) << 24)
                | (Math.round(ar + (br - ar) * t) << 16)
                | (Math.round(ag + (bg - ag) * t) << 8)
                | Math.round(ab + (bb - ab) * t);
    }
}
