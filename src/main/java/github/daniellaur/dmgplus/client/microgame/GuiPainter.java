package github.daniellaur.dmgplus.client.microgame;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.HashMap;
import java.util.Map;

/** {@link Painter} on top of Minecraft's GUI renderer. */
final class GuiPainter implements Painter {

    private static final Map<String, Identifier> TEXTURES = new HashMap<>();

    private final GuiGraphicsExtractor g;
    private final Font font;
    private Identifier skin;

    GuiPainter(GuiGraphicsExtractor g, Font font) {
        this.g = g;
        this.font = font;
    }

    @Override
    public void fill(float x0, float y0, float x1, float y1, int argb) {
        if (x1 <= x0 || y1 <= y0 || (argb >>> 24) == 0) return;
        // fill() only takes ints; drawing a unit square through the pose keeps sub-pixel
        // positions, so things glide instead of snapping a whole canvas unit at a time.
        g.pose().pushMatrix();
        g.pose().translate(x0, y0);
        g.pose().scale(x1 - x0, y1 - y0);
        g.fill(0, 0, 1, 1, argb);
        g.pose().popMatrix();
    }

    @Override
    public void texture(String texture, float x, float y, float w, float h,
                        int u, int v, int uw, int vh, int texW, int texH, int argb) {
        if (uw <= 0 || vh <= 0 || w == 0 || h == 0 || (argb >>> 24) == 0) return;
        Identifier id = SKIN.equals(texture) ? skin() : TEXTURES.computeIfAbsent(texture,
                t -> Identifier.withDefaultNamespace("textures/" + t + ".png"));
        // Same trick as fill(): blit the region at texel size and let the pose stretch it.
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(w / uw, h / vh);
        g.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, u, v, uw, vh, uw, vh, texW, texH, argb);
        g.pose().popMatrix();
    }

    private Identifier skin() {
        if (skin == null) {
            PlayerSkin playerSkin = playerSkin();
            skin = playerSkin.body().texturePath();
        }
        return skin;
    }

    private static PlayerSkin playerSkin() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null ? player.getSkin() : DefaultPlayerSkin.getDefaultSkin();
    }

    @Override
    public boolean slimSkin() {
        return playerSkin().model() == PlayerModelType.SLIM;
    }

    @Override
    public void text(String text, float x, float y, int argb, boolean shadow) {
        if ((argb >>> 24) == 0) return;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.text(font, text, 0, 0, argb, shadow);
        g.pose().popMatrix();
    }

    @Override
    public int textWidth(String text) {
        return font.width(text);
    }

    @Override
    public void styledText(String text, float x, float y, int argb, boolean shadow, boolean bold, boolean italic) {
        if ((argb >>> 24) == 0) return;
        Component styled = Component.literal(text).withStyle(Style.EMPTY.withBold(bold).withItalic(italic));
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.text(font, styled, 0, 0, argb, shadow);
        g.pose().popMatrix();
    }

    @Override
    public int styledWidth(String text, boolean bold) {
        return font.width(Component.literal(text).withStyle(Style.EMPTY.withBold(bold)));
    }

    @Override
    public void fontText(String text, String fontId, float x, float y, int argb, boolean shadow) {
        if ((argb >>> 24) == 0) return;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.text(font, withFont(text, fontId), 0, 0, argb, shadow);
        g.pose().popMatrix();
    }

    @Override
    public int fontWidth(String text, String fontId) {
        return font.width(withFont(text, fontId));
    }

    private static Component withFont(String text, String fontId) {
        return Component.literal(text).withStyle(Style.EMPTY.withFont(
                new FontDescription.Resource(Identifier.parse(fontId))));
    }

    @Override
    public int lineHeight() {
        return font.lineHeight;
    }

    @Override
    public void push() {
        g.pose().pushMatrix();
    }

    @Override
    public void pop() {
        g.pose().popMatrix();
    }

    @Override
    public void translate(float x, float y) {
        g.pose().translate(x, y);
    }

    @Override
    public void scale(float sx, float sy) {
        g.pose().scale(sx, sy);
    }

    @Override
    public void rotate(float radians) {
        g.pose().rotate(radians);
    }

    @Override
    public void enableClip(int x0, int y0, int x1, int y1) {
        // The scissor rectangle may be transformed by the current pose; the interface promises
        // screen coordinates, so set it with an identity pose.
        g.pose().pushMatrix();
        g.pose().identity();
        g.enableScissor(x0, y0, x1, y1);
        g.pose().popMatrix();
    }

    @Override
    public void disableClip() {
        g.disableScissor();
    }
}
