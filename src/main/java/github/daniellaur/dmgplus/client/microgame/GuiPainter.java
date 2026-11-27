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

import github.daniellaur.dmgplus.client.ShapeMesh;
import org.joml.Vector2f;

import java.util.HashMap;
import java.util.Map;

/**
 * {@link Painter} on top of Minecraft's GUI renderer. Polygons ({@link #quad}) are batched into
 * a {@link ShapeMesh} that is submitted before the next fill or texture, so draw order holds.
 */
public final class GuiPainter implements Painter {

    private static final Map<String, Identifier> TEXTURES = new HashMap<>();

    private final GuiGraphicsExtractor g;
    private final Font font;
    private final Vector2f tmp = new Vector2f();
    private Identifier skin;
    private ShapeMesh shapes;

    public GuiPainter(GuiGraphicsExtractor g, Font font) {
        this.g = g;
        this.font = font;
    }

    @Override
    public void fill(float x0, float y0, float x1, float y1, int argb) {
        if (x1 <= x0 || y1 <= y0 || (argb >>> 24) == 0) return;
        flush();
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
        flush();
        Identifier id = SKIN.equals(texture) ? skin() : TEXTURES.computeIfAbsent(texture, GuiPainter::textureId);
        // Same trick as fill(): blit the region at texel size and let the pose stretch it.
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(w / uw, h / vh);
        g.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, u, v, uw, vh, uw, vh, texW, texH, argb);
        g.pose().popMatrix();
    }

    private static Identifier textureId(String texture) {
        int colon = texture.indexOf(':');
        return colon < 0
                ? Identifier.withDefaultNamespace("textures/" + texture + ".png")
                : Identifier.fromNamespaceAndPath(texture.substring(0, colon), "textures/" + texture.substring(colon + 1) + ".png");
    }

    @Override
    public void quad(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int argb) {
        if ((argb >>> 24) == 0) return;
        if (shapes == null) shapes = new ShapeMesh(g.guiWidth(), g.guiHeight());
        // The mesh has its own (identity) pose, so the corners go in already transformed.
        float[] c = {x0, y0, x1, y1, x2, y2, x3, y3};
        for (int i = 0; i < 4; i++) {
            g.pose().transformPosition(c[i * 2], c[i * 2 + 1], tmp);
            c[i * 2] = tmp.x;
            c[i * 2 + 1] = tmp.y;
        }
        shapes.quad(c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7], argb);
    }

    @Override
    public void flush() {
        if (shapes != null) {
            g.guiRenderState.addGuiElement(shapes);
            shapes = null;
        }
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
        flush();
        // The scissor rectangle may be transformed by the current pose; the interface promises
        // screen coordinates, so set it with an identity pose.
        g.pose().pushMatrix();
        g.pose().identity();
        g.enableScissor(x0, y0, x1, y1);
        g.pose().popMatrix();
    }

    @Override
    public void disableClip() {
        flush();
        g.disableScissor();
    }
}
