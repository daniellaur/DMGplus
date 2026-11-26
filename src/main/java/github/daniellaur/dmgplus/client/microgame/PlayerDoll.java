package github.daniellaur.dmgplus.client.microgame;

/**
 * The local player's own skin as a little 2D side-view character, built from the side faces
 * of the 64x64 skin texture (head + hat, body + jacket, arms + sleeves, legs + pants), with
 * swinging limbs and an optional held item. Positions avoid negative scaling so nothing gets
 * culled in-game: facing left picks the left-side faces instead of mirroring.
 */
public final class PlayerDoll {

    /** Height of the doll in skin texels (multiply by the draw scale for canvas units). */
    public static final float HEIGHT = 32;
    /** Width of the head, the doll's widest part, in skin texels. */
    public static final float WIDTH = 8;

    private static final int TEX = 64;

    private PlayerDoll() {
    }

    /**
     * @param cx          horizontal center, in the caller's units
     * @param feetY       bottom of the feet
     * @param scale       caller units per skin texel
     * @param legSwing    near leg angle in radians (far leg swings the opposite way)
     * @param nearArm     near arm angle, radians; positive raises the arm forward
     * @param farArm      far arm angle, radians
     * @param heldItem    texture held in the near hand (e.g. "item/iron_pickaxe"), or null
     * @param tint        multiplied color, 0xFFFFFFFF for none
     */
    public static void draw(Painter p, float cx, float feetY, float scale, boolean facingRight,
                            float legSwing, float nearArm, float farArm, String heldItem, int tint) {
        int dir = facingRight ? 1 : -1;
        boolean slim = p.slimSkin();
        int farTint = Draw.mix(tint, 0xFF000000, 0.28f) | (tint & 0xFF000000);

        p.push();
        p.translate(cx, feetY);
        p.scale(scale, scale);

        // Far side first, so the near limbs cover it.
        if (facingRight) {
            limb(p, dir, -22, -2, 32, 52, 48, 52, farArm, farTint);       // left arm, inner face
            limb(p, dir, -12, 0, 16, 52, 0, 52, -legSwing, farTint);      // left leg, inner face
        } else {
            int u = slim ? 47 : 48;
            limb(p, dir, -22, -2, u, 20, u, 36, farArm, farTint);         // right arm, inner face
            limb(p, dir, -12, 0, 8, 20, 8, 36, -legSwing, farTint);       // right leg, inner face
        }

        // Body and head.
        int bodyU = facingRight ? 16 : 28;
        part(p, -2, -24, 4, 12, bodyU, 20, tint);
        part(p, -2.25f, -24.25f, 4.5f, 12.5f, bodyU, 36, tint);

        if (facingRight) {
            limb(p, dir, -12, 0, 0, 20, 0, 36, legSwing, tint);           // right leg, outer face
        } else {
            limb(p, dir, -12, 0, 24, 52, 8, 52, legSwing, tint);          // left leg, outer face
        }

        part(p, -4, -32, 8, 8, facingRight ? 0 : 16, 8, tint);
        part(p, -4.5f, -32.5f, 9, 9, facingRight ? 32 : 48, 8, tint);

        // Near arm (and whatever it holds) last.
        p.push();
        p.translate(0, -22);
        p.rotate(-nearArm * dir);
        if (heldItem != null) {
            heldItem(p, heldItem, facingRight, tint);
        }
        if (facingRight) {
            part(p, -2, -2, 4, 12, 40, 20, tint);
            part(p, -2.25f, -2.25f, 4.5f, 12.5f, 40, 36, tint);
        } else {
            int u = slim ? 39 : 40;
            part(p, -2, -2, 4, 12, u, 52, tint);
            part(p, -2.25f, -2.25f, 4.5f, 12.5f, u + 16, 52, tint);
        }
        p.pop();

        p.pop();
    }

    /** Just the face (head front + hat), as on the tab list. */
    public static void face(Painter p, float x, float y, float size, int tint) {
        float u = size / 8f;
        p.texture(Painter.SKIN, x, y, size, size, 8, 8, 8, 8, TEX, TEX, tint);
        p.texture(Painter.SKIN, x - u * 0.5f, y - u * 0.5f, size + u, size + u, 40, 8, 8, 8, TEX, TEX, tint);
    }

    private static void limb(Painter p, int dir, float pivotY, float top, int u, int v, int ou, int ov,
                             float angle, int tint) {
        p.push();
        p.translate(0, pivotY);
        p.rotate(-angle * dir);
        part(p, -2, top, 4, 12, u, v, tint);
        part(p, -2.25f, top - 0.25f, 4.5f, 12.5f, ou, ov, tint);
        p.pop();
    }

    private static void part(Painter p, float x, float y, float w, float h, int u, int v, int tint) {
        p.texture(Painter.SKIN, x, y, w, h, u, v, w >= 8 ? 8 : 4, h >= 12 ? 12 : 8, TEX, TEX, tint);
    }

    /**
     * Item textures are drawn diagonally (handle bottom-left, head top-right). Rotate so the
     * item sticks out forward from the hand, pivoting on the handle.
     */
    private static void heldItem(Painter p, String texture, boolean facingRight, int tint) {
        float size = 11;
        float s = size / 16f;
        float target = (float) Math.toRadians(facingRight ? -10 : -170);
        p.push();
        p.translate(0, 9);
        p.rotate(target + (float) Math.toRadians(45));
        p.texture(texture, -2.5f * s, -13.5f * s, size, size, 0, 0, 16, 16, 16, 16, tint);
        p.pop();
    }
}
