package github.daniellaur.dmgplus.client.microgame;

/**
 * The only drawing surface microgames see. In-game it's backed by Minecraft's GUI renderer
 * ({@link GuiPainter}); keeping games on this interface (and free of Minecraft classes) means
 * they can also be rendered and simulated outside the game for testing.
 *
 * Coordinates are floats in the current transform, so motion stays smooth at any scale.
 */
public interface Painter {

    /** Texture name that stands for the local player's own skin (64x64). */
    String SKIN = "@skin";

    void fill(float x0, float y0, float x1, float y1, int argb);

    /**
     * Draws a region of a vanilla texture stretched over the rectangle (x, y, w, h).
     *
     * @param texture path under {@code assets/minecraft/textures/} without ".png", e.g.
     *                "block/dirt", "item/diamond", or {@link #SKIN}; "namespace:path" for
     *                another namespace (e.g. "dmg:font/crown", from the resource pack)
     * @param u       region left, in texels
     * @param v       region top, in texels
     * @param uw      region width, in texels
     * @param vh      region height, in texels
     * @param texW    full texture width, in texels
     * @param texH    full texture height, in texels
     * @param argb    tint (multiplied), 0xFFFFFFFF for none
     */
    void texture(String texture, float x, float y, float w, float h,
                 int u, int v, int uw, int vh, int texW, int texH, int argb);

    /** True if {@link #SKIN} uses the slim (3-texel arm) layout. */
    default boolean slimSkin() {
        return false;
    }

    /** Text with its top-left corner at (x, y). */
    void text(String text, float x, float y, int argb, boolean shadow);

    int textWidth(String text);

    /** Text in the game font's bold and/or italic style (like chat formatting). */
    default void styledText(String text, float x, float y, int argb, boolean shadow, boolean bold, boolean italic) {
        text(text, x, y, argb, shadow);
        if (bold) text(text, x + 1, y, argb, false);
    }

    /** Width of {@link #styledText}: bold text is one unit wider per character, like the game font. */
    default int styledWidth(String text, boolean bold) {
        return textWidth(text) + (bold ? text.length() : 0);
    }

    /** Text in a resource-pack font (e.g. "dmg:title"); falls back to bold text where unsupported. */
    default void fontText(String text, String font, float x, float y, int argb, boolean shadow) {
        styledText(text, x, y, argb, shadow, true, false);
    }

    default int fontWidth(String text, String font) {
        return styledWidth(text, true);
    }

    int lineHeight();

    /**
     * A filled quadrilateral (corners in order, either winding). The default builds it from
     * half-unit horizontal spans with {@link #fill}; painters that can draw polygons override it.
     */
    default void quad(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int argb) {
        float[] xs = {x0, x1, x2, x3};
        float[] ys = {y0, y1, y2, y3};
        float top = Math.min(Math.min(y0, y1), Math.min(y2, y3));
        float bottom = Math.max(Math.max(y0, y1), Math.max(y2, y3));
        float step = 0.5f;
        for (float y = top; y < bottom; y += step) {
            float mid = y + step / 2;
            float left = Float.MAX_VALUE, right = -Float.MAX_VALUE;
            for (int i = 0; i < 4; i++) {
                int j = (i + 1) & 3;
                float ya = ys[i], yb = ys[j];
                if ((mid >= ya && mid < yb) || (mid >= yb && mid < ya)) {
                    float x = xs[i] + (mid - ya) / (yb - ya) * (xs[j] - xs[i]);
                    left = Math.min(left, x);
                    right = Math.max(right, x);
                }
            }
            if (right > left) fill(left, y, right, y + step + 0.02f, argb);
        }
    }

    default void tri(float x0, float y0, float x1, float y1, float x2, float y2, int argb) {
        quad(x0, y0, x1, y1, x2, y2, x2, y2, argb);
    }

    /** Ends a frame: painters that batch shapes submit what is left. */
    default void flush() {
    }

    void push();

    void pop();

    void translate(float x, float y);

    void scale(float sx, float sy);

    /** Rotate the current transform, in radians (clockwise on screen). */
    void rotate(float radians);

    /** Clip to a rectangle given in screen (untransformed) coordinates. */
    void enableClip(int x0, int y0, int x1, int y1);

    void disableClip();
}
