package github.daniellaur.dmgplus.client.hud;

import github.daniellaur.dmgplus.client.ShapeMesh;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.List;

import static github.daniellaur.dmgplus.client.hud.HudStyle.*;

/**
 * "+12 points" pop-ups above the hotbar, replacing the [+N.0] chat lines and actionbar points.
 *
 * They stack: the newest pill sits at the bottom, full size, on top. Each older pill moves up
 * 8 GUI px (so it tucks half behind the newer one) and shrinks to 84% / 68%. A pill pops in
 * (50% -> 115% -> 100% in 0.3 s), stays 5 s and fades out over its last half second.
 */
public final class HudPills {

    private static final long LIFE_MS = 5000;
    private static final long FADE_MS = 500;
    private static final long POP_MS = 300;
    private static final int MAX = 3;
    private static final int BOTTOM_FROM_SCREEN_BOTTOM = 56;
    private static final float[] SCALE = {1f, 0.84f, 0.68f};
    private static final float[] OPACITY = {1f, 0.92f, 0.8f};

    private static final class Pill {
        final String value;
        final String label;
        final long born;
        float row = 0f; // eased stack position

        Pill(String value, String label, long born) {
            this.value = value;
            this.label = label;
            this.born = born;
        }
    }

    private static final List<Pill> PILLS = new ArrayList<>(); // newest first

    private HudPills() {
    }

    public static synchronized void add(int amount, String label) {
        String value = (amount >= 0 ? "+" : "") + amount;
        PILLS.add(0, new Pill(value, label == null || label.isEmpty() ? "points" : label, System.currentTimeMillis()));
        while (PILLS.size() > MAX) PILLS.remove(PILLS.size() - 1);
    }

    static synchronized void clear() {
        PILLS.clear();
    }

    static synchronized void render(GuiGraphicsExtractor g) {
        long now = System.currentTimeMillis();
        PILLS.removeIf(p -> now - p.born > LIFE_MS);
        if (PILLS.isEmpty()) return;

        float cx = g.guiWidth() / 2f;
        float bottom = g.guiHeight() - BOTTOM_FROM_SCREEN_BOTTOM;
        // oldest first, each on its own layer, so newer pills (and their text) cover older ones
        for (int i = PILLS.size() - 1; i >= 0; i--) {
            Pill p = PILLS.get(i);
            p.row += (i - p.row) * 0.35f;
            if (Math.abs(i - p.row) < 0.01f) p.row = i;
            long age = now - p.born;
            float alpha = Math.min(1f, (LIFE_MS - age) / (float) FADE_MS) * OPACITY[Math.min(i, OPACITY.length - 1)];
            float scale = lerp(SCALE, p.row) * pop(age / (float) POP_MS);
            g.nextStratum();
            draw(g, p, cx, bottom - 8f * p.row, scale, alpha);
        }
    }

    private static void draw(GuiGraphicsExtractor g, Pill p, float cx, float bottom, float scale, float alpha) {
        int vw = width(p.value), lw = width(p.label);
        float w = PAD + vw + 3 + lw + PAD;   // no coin: text centred between the round ends
        float h = 14;

        ShapeMesh m = new ShapeMesh(g.guiWidth(), g.guiHeight());
        Matrix3x2fStack mp = m.pose();
        mp.translate(cx, bottom);
        mp.scale(scale);
        mp.translate(-w / 2f, -h);
        // three stadiums around the same centres (radius = half their height), so the navy body
        // never cuts into the gold ring at the round ends
        m.roundRect(0, 0, w, h, h / 2f, withAlpha(OUTLINE, alpha));
        m.roundRect(1, 1, w - 1, h - 1, h / 2f - 1, withAlpha(GOLD, alpha));
        m.roundRect(2, 2, w - 2, h - 2, h / 2f - 2, withAlpha(NAVY, alpha));
        g.guiRenderState.addGuiElement(m);

        Matrix3x2fStack tp = g.pose();
        tp.pushMatrix();
        tp.translate(cx, bottom);
        tp.scale(scale);
        tp.translate(-w / 2f, -h);
        int tx = PAD;
        g.text(font(), p.value, tx, 3, withAlpha(GOLD, alpha), true);
        g.text(font(), p.label, tx + vw + 3 + 1, 3, withAlpha(WHITE, alpha), true);
        tp.popMatrix();
    }

    private static final int PAD = 7;

    private static float pop(float t) {
        if (t >= 1f) return 1f;
        if (t < 0.5f) return 0.5f + (1.15f - 0.5f) * (t / 0.5f);
        return 1.15f + (1f - 1.15f) * ((t - 0.5f) / 0.5f);
    }

    private static float lerp(float[] v, float i) {
        int a = Math.max(0, Math.min(v.length - 1, (int) Math.floor(i)));
        int b = Math.min(v.length - 1, a + 1);
        float f = Math.max(0f, Math.min(1f, i - a));
        return v[a] + (v[b] - v[a]) * f;
    }
}
