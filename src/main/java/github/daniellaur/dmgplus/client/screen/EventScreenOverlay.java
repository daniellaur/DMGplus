package github.daniellaur.dmgplus.client.screen;

import github.daniellaur.dmgplus.client.LoadingScreenRenderer;
import github.daniellaur.dmgplus.client.microgame.GuiPainter;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * The full-screen event intro / outro: a HUD layer drawn on its own stratum (so it hides chat,
 * the sidebar and every other HUD element), right under the loading screen's layer, so the
 * loading screen's banners can drop over it and lift away to reveal it.
 *
 * While it is up, the player can't move (see LoadingScreenMovementLockMixin). Pages come from
 * the server ({@link EventScreenNetwork}); the drop-in and lift-away are animated here.
 */
public final class EventScreenOverlay {

    private static final Identifier LAYER_ID = Identifier.fromNamespaceAndPath("dmgplus", "event_screen");
    private static final Identifier LOADING_LAYER = Identifier.fromNamespaceAndPath("loadingscreen", "overlay");

    private static final long DROP_MS = 450;
    private static final long LIFT_MS = 650;

    private static volatile EventPage page;
    private static volatile long pageAt;
    private static volatile long cardAt = -1;
    private static volatile long dropAt = -1;
    private static volatile long liftAt = -1;

    private EventScreenOverlay() {
    }

    public static void register() {
        HudElementRegistry.attachElementBefore(LOADING_LAYER, LAYER_ID, EventScreenOverlay::render);
    }

    /** Whether the screen covers the view (movement is locked meanwhile). */
    public static boolean isShowing() {
        return page != null;
    }

    /**
     * @param transition 0 none, 1 the banners drop in, 2 the loading screen plays over it first
     *                   (both only when the screen isn't up yet)
     */
    public static void show(EventPage next, int transition) {
        long now = System.currentTimeMillis();
        boolean wasUp = page != null && liftAt < 0;
        boolean card = isCard(next);
        if (!card) {
            cardAt = -1;
        } else if (cardAt < 0 || !wasUp || !isCard(page)) {
            cardAt = now;
        }
        if (!wasUp) {
            dropAt = transition == 1 ? now : -1;
            if (transition == 2) LoadingScreenRenderer.show();
        }
        liftAt = -1;
        pageAt = now;
        page = next;
    }

    /** @param lift lift the screen away like the loading screen's banners, or remove it at once */
    public static void close(boolean lift) {
        if (page == null) return;
        if (lift) {
            if (liftAt < 0) liftAt = System.currentTimeMillis();
        } else {
            hide();
        }
    }

    public static void hide() {
        page = null;
        cardAt = -1;
        dropAt = -1;
        liftAt = -1;
    }

    private static boolean isCard(EventPage p) {
        return p != null && (p.kind() == EventPage.Kind.TEXT || p.kind() == EventPage.Kind.EARNED
                || p.kind() == EventPage.Kind.LIST || p.kind() == EventPage.Kind.STANDINGS);
    }

    private static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
        EventPage current = page;
        if (current == null) return;
        long now = System.currentTimeMillis();
        int w = g.guiWidth(), h = g.guiHeight();

        float offset = 0;
        if (liftAt >= 0) {
            float k = (now - liftAt) / (float) LIFT_MS;
            if (k >= 1) {
                hide();
                return;
            }
            offset = -inBack(k) * (h + 40);
        } else if (dropAt >= 0) {
            float k = (now - dropAt) / (float) DROP_MS;
            if (k >= 1) dropAt = -1;
            else offset = -(1 - outBack(k)) * (h + 40);
        }

        // A fresh stratum, so nothing drawn earlier this frame (chat text included) shows through.
        g.guiRenderState.nextStratum();
        GuiPainter painter = new GuiPainter(g, Minecraft.getInstance().font);
        painter.push();
        painter.translate(0, offset);
        float t = (now - pageAt) / 1000f;
        float cardT = cardAt < 0 ? t : (now - cardAt) / 1000f;
        EventScreenView.render(painter, w, h, (int) Minecraft.getInstance().getWindow().getGuiScale(), current, t, cardT);
        painter.pop();
        painter.flush();
    }

    private static float outBack(float t) {
        float c1 = 1.2f, c3 = c1 + 1, u = Math.max(0, Math.min(1, t)) - 1;
        return 1 + c3 * u * u * u + c1 * u * u;
    }

    private static float inBack(float t) {
        float c1 = 1.4f, c3 = c1 + 1, u = Math.max(0, Math.min(1, t));
        return c3 * u * u * u - c1 * u * u;
    }
}
