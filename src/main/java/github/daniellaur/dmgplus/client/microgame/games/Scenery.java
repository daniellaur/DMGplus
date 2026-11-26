package github.daniellaur.dmgplus.client.microgame.games;

import github.daniellaur.dmgplus.client.microgame.Draw;
import github.daniellaur.dmgplus.client.microgame.Painter;

import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_H;
import static github.daniellaur.dmgplus.client.microgame.MicrogameController.CANVAS_W;

/** Shared overworld backdrop pieces. One block = {@link #BLOCK} canvas units = 16 texels. */
final class Scenery {

    static final float BLOCK = 16;
    /** Top of the grass row: two block rows of ground at the bottom of the canvas. */
    static final float GROUND_Y = CANVAS_H - BLOCK * 2;

    static final int GRASS_TINT = 0xFF79C05A;
    static final int LEAVES_TINT = 0xFF59AE30;

    private static final int SKY_TOP = 0xFF6C9BF5;
    private static final int SKY_BOTTOM = 0xFFB7D3FF;
    private static final int CLOUD = 0xF2FFFFFF;
    private static final int CLOUD_SHADE = 0xF2E2E8F2;

    private Scenery() {
    }

    static void sky(Painter p, float cloudOffset) {
        Draw.gradient(p, 0, 0, CANVAS_W, GROUND_Y, SKY_TOP, SKY_BOTTOM);
        // Square sun, like the real one.
        Draw.rect(p, 262, 14, 22, 22, 0x40FFF6B0);
        Draw.rect(p, 266, 18, 14, 14, 0xFFFFF6A0);
        // Flat, blocky clouds drifting slowly.
        for (int i = 0; i < 4; i++) {
            float span = CANVAS_W + 120;
            float w = 44 + (i % 3) * 18;
            float x = ((i * 113 + cloudOffset * (0.6f + i * 0.15f)) % span) - 80;
            float y = 12 + (i * 23) % 50;
            Draw.rect(p, x, y, w, 8, CLOUD);
            Draw.rect(p, x + 8, y - 4, w * 0.5f, 4, CLOUD);
            Draw.rect(p, x, y + 6, w, 2, CLOUD_SHADE);
        }
    }

    /** Grass row and a dirt row below it, scrolled left by {@code scroll} units. */
    static void ground(Painter p, float scroll) {
        float off = -(((scroll % BLOCK) + BLOCK) % BLOCK);
        for (float x = off; x < CANVAS_W; x += BLOCK) {
            Draw.block(p, "grass_block_side", x, GROUND_Y, BLOCK);
            Draw.block(p, "dirt", x, GROUND_Y + BLOCK, BLOCK);
        }
        // Thin lit edge on top of the grass, like seeing the top face.
        Draw.rect(p, 0, GROUND_Y - 1, CANVAS_W, 1, 0x50FFFFFF);
    }

    /** A small oak tree standing on the ground with its trunk's left edge at x. */
    static void tree(Painter p, float x, int height) {
        for (int i = 0; i < height; i++) {
            Draw.block(p, "oak_log", x, GROUND_Y - BLOCK * (i + 1), BLOCK);
        }
        float top = GROUND_Y - BLOCK * height;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= -1; dy++) {
                Draw.block(p, "oak_leaves", x + dx * BLOCK, top + dy * BLOCK + BLOCK, BLOCK, LEAVES_TINT);
            }
        }
        for (int dx = -1; dx <= 1; dx++) {
            Draw.block(p, "oak_leaves", x + dx * BLOCK, top - BLOCK * 2, BLOCK, LEAVES_TINT);
        }
    }

    /** Soft oval shadow on the ground. */
    static void shadow(Painter p, float cx, float halfWidth, int alpha) {
        Draw.ellipse(p, cx, GROUND_Y + 0.5f, halfWidth, 2, Draw.withAlpha(0xFF000000, alpha));
    }
}
