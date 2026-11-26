package github.daniellaur.dmgplus.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fStack;
import org.joml.Vector2f;

/**
 * A one-frame batch of flat-coloured shapes for the GUI, built from quads (triangles are quads
 * with a repeated corner) and submitted as a single GUI element. Everything is transformed by
 * this mesh's own pose stack as it is added, so later shapes always draw over earlier ones in
 * exactly the order they were added.
 *
 * This lets the loading screen draw polygons, discs, thick lines and soft gradients purely in
 * code, with no texture files. A new mesh is built every frame, because the GUI renderer reads
 * submitted elements after the HUD has finished extracting.
 */
public final class ShapeMesh implements GuiElementRenderState {

    private static final Matrix3x2f IDENTITY = new Matrix3x2f();

    private final Matrix3x2fStack pose = new Matrix3x2fStack(16);
    private final Vector2f tmp = new Vector2f();
    private final ScreenRectangle bounds;
    private float[] xy = new float[8192];
    private int[] colors = new int[4096];
    private int count;

    public ShapeMesh(int guiWidth, int guiHeight) {
        this.bounds = new ScreenRectangle(0, 0, guiWidth, guiHeight);
    }

    public Matrix3x2fStack pose() {
        return pose;
    }

    private final float[] q = new float[8];

    private void corner(int i, float x, float y) {
        pose.transformPosition(x, y, tmp);
        q[i * 2] = tmp.x;
        q[i * 2 + 1] = tmp.y;
    }

    private void emit(int i, int color) {
        if (count == colors.length) {
            xy = java.util.Arrays.copyOf(xy, xy.length * 2);
            colors = java.util.Arrays.copyOf(colors, colors.length * 2);
        }
        xy[count * 2] = q[i * 2];
        xy[count * 2 + 1] = q[i * 2 + 1];
        colors[count++] = color;
    }

    public void quad(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int color) {
        quad(x0, y0, x1, y1, x2, y2, x3, y3, color, color, color, color);
    }

    /**
     * The GUI pipeline culls back faces, so every quad must reach the GPU with the same winding
     * as a vanilla fill (top-left, bottom-left, bottom-right, top-right on screen). Corners given
     * the other way round are emitted in reverse order, so shapes draw no matter how they were built.
     */
    public void quad(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3,
              int c0, int c1, int c2, int c3) {
        corner(0, x0, y0);
        corner(1, x1, y1);
        corner(2, x2, y2);
        corner(3, x3, y3);
        float area = 0f;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            area += q[i * 2] * q[j * 2 + 1] - q[j * 2] * q[i * 2 + 1];
        }
        if (area > 0f) {
            emit(0, c0);
            emit(3, c3);
            emit(2, c2);
            emit(1, c1);
        } else {
            emit(0, c0);
            emit(1, c1);
            emit(2, c2);
            emit(3, c3);
        }
    }

    public void tri(float x0, float y0, float x1, float y1, float x2, float y2, int color) {
        quad(x0, y0, x1, y1, x2, y2, x2, y2, color);
    }

    public void rect(float x0, float y0, float x1, float y1, int color) {
        quad(x0, y0, x0, y1, x1, y1, x1, y0, color);
    }

    private static int segments(float r) {
        return Math.max(12, Math.min(72, Math.round(r / 2.5f)));
    }

    public void disc(float cx, float cy, float r, int color) {
        int n = segments(r);
        float px = cx + r, py = cy;
        for (int i = 1; i <= n; i++) {
            double a = i * Math.PI * 2 / n;
            float x = cx + (float) Math.cos(a) * r, y = cy + (float) Math.sin(a) * r;
            tri(cx, cy, px, py, x, y, color);
            px = x;
            py = y;
        }
    }

    /** Ring whose colour blends from inner to outer; with a transparent inner colour this is a soft vignette. */
    public void gradientRing(float cx, float cy, float r0, float r1, int inner, int outer) {
        int n = segments(r1);
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            quad(cx + c0 * r0, cy + s0 * r0, cx + c0 * r1, cy + s0 * r1, cx + c1 * r1, cy + s1 * r1, cx + c1 * r0, cy + s1 * r0,
                    inner, outer, outer, inner);
        }
    }

    /** Rounded rectangle built from pieces that don't overlap, so translucent colours stay even. */
    public void roundRect(float x0, float y0, float x1, float y1, float r, int color) {
        r = Math.max(0f, Math.min(r, Math.min((x1 - x0) / 2f, (y1 - y0) / 2f)));
        rect(x0 + r, y0, x1 - r, y1, color);
        rect(x0, y0 + r, x0 + r, y1 - r, color);
        rect(x1 - r, y0 + r, x1, y1 - r, color);
        quarter(x0 + r, y0 + r, r, Math.PI, color);
        quarter(x1 - r, y0 + r, r, Math.PI * 1.5, color);
        quarter(x1 - r, y1 - r, r, 0, color);
        quarter(x0 + r, y1 - r, r, Math.PI * 0.5, color);
    }

    /** A quarter disc from angle {@code a0} to {@code a0 + 90 degrees} (y points down). */
    public void quarter(float cx, float cy, float r, double a0, int color) {
        if (r <= 0f) {
            return;
        }
        int n = Math.max(3, segments(r) / 4);
        float px = cx + (float) Math.cos(a0) * r, py = cy + (float) Math.sin(a0) * r;
        for (int i = 1; i <= n; i++) {
            double a = a0 + i * Math.PI / 2 / n;
            float x = cx + (float) Math.cos(a) * r, y = cy + (float) Math.sin(a) * r;
            tri(cx, cy, px, py, x, y, color);
            px = x;
            py = y;
        }
    }

    /**
     * A quarter ring between radius {@code r0} and {@code r1}, from angle {@code a0} to
     * {@code a0 + 90 degrees}. Its inner edge uses exactly the points {@link #quarter} uses for
     * radius {@code r0}, so a ring around a quarter disc of the same radius leaves no gap.
     */
    public void ringQuarter(float cx, float cy, float r0, float r1, double a0, int color) {
        if (r1 <= r0) {
            return;
        }
        int n = Math.max(3, segments(Math.max(r0, 0.5f)) / 4);
        for (int i = 0; i < n; i++) {
            double a = a0 + i * Math.PI / 2 / n, b = a0 + (i + 1) * Math.PI / 2 / n;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a), cb = (float) Math.cos(b), sb = (float) Math.sin(b);
            quad(cx + ca * r0, cy + sa * r0, cx + ca * r1, cy + sa * r1,
                    cx + cb * r1, cy + sb * r1, cx + cb * r0, cy + sb * r0, color);
        }
    }

    /** Fills a polygon (x,y pairs) that every edge can be seen from (cx, cy). */
    public void fan(float[] pts, float cx, float cy, int color) {
        int n = pts.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            tri(cx, cy, pts[i * 2], pts[i * 2 + 1], pts[j * 2], pts[j * 2 + 1], color);
        }
    }

    /** A thick line with round ends. */
    public void line(float x0, float y0, float x1, float y1, float width, int color) {
        segment(x0, y0, x1, y1, width, color);
        disc(x0, y0, width / 2, color);
        disc(x1, y1, width / 2, color);
    }

    private void segment(float x0, float y0, float x1, float y1, float width, int color) {
        float dx = x1 - x0, dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-4f) {
            return;
        }
        float nx = -dy / len * width / 2, ny = dx / len * width / 2;
        quad(x0 + nx, y0 + ny, x1 + nx, y1 + ny, x1 - nx, y1 - ny, x0 - nx, y0 - ny, color);
    }

    /** Strokes a closed polygon outline with round joins. */
    public void stroke(float[] pts, float width, int color) {
        int n = pts.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            segment(pts[i * 2], pts[i * 2 + 1], pts[j * 2], pts[j * 2 + 1], width, color);
            disc(pts[i * 2], pts[i * 2 + 1], width / 2, color);
        }
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        for (int i = 0; i < count; i++) {
            consumer.addVertexWith2DPose(IDENTITY, xy[i * 2], xy[i * 2 + 1]).setColor(colors[i]);
        }
    }

    @Override
    public RenderPipeline pipeline() {
        return RenderPipelines.GUI;
    }

    @Override
    public TextureSetup textureSetup() {
        return TextureSetup.noTexture();
    }

    @Override
    public ScreenRectangle scissorArea() {
        return null;
    }

    @Override
    public ScreenRectangle bounds() {
        return bounds;
    }
}
