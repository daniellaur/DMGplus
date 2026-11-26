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
     *                "block/dirt", "item/diamond", or {@link #SKIN}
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
