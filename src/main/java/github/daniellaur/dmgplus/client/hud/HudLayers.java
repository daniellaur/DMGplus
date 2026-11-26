package github.daniellaur.dmgplus.client.hud;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * Hooks the Crests HUD into the vanilla HUD layers.
 *
 * <ul>
 *   <li>Sidebar: drawn in place of the vanilla scoreboard while the server sends HUD data;
 *       otherwise the vanilla sidebar shows as before.</li>
 *   <li>Tab list: ours while the server sends tab data, otherwise vanilla.</li>
 *   <li>Team strip (players alive): right after the (unused) boss bars, top middle. The timer
 *       is part of the sidebar.</li>
 *   <li>Points pop-ups: right after the actionbar.</li>
 *   <li>XP bar and level number: always hidden. The hearts, food, armour and air move down into
 *       the space the bar used. While riding a horse the jump bar still shows (and nothing moves).</li>
 * </ul>
 *
 * Titles, subtitles (the countdown) and the actionbar itself are left alone.
 */
public final class HudLayers {

    /** How far the status bars move down once the XP bar is gone (it was 5 px + 2 px spacing). */
    private static final int XP_GAP = 6;

    private static final Identifier TOP_ID = Identifier.fromNamespaceAndPath("dmghud", "top");
    private static final Identifier PILLS_ID = Identifier.fromNamespaceAndPath("dmghud", "points");

    private HudLayers() {
    }

    public static void register() {
        HudElementRegistry.replaceElement(VanillaHudElements.SCOREBOARD, vanilla -> (g, delta) -> {
            if (HudState.state() != null) {
                HudOverlay.renderSidebar(g);
            } else {
                vanilla.extractRenderState(g, delta);
            }
        });

        HudElementRegistry.replaceElement(VanillaHudElements.PLAYER_LIST, vanilla -> (g, delta) -> {
            HudNetwork.TabPayload tab = HudState.tab();
            if (tab == null) {
                vanilla.extractRenderState(g, delta);
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            if (mc.options.keyPlayerList.isDown()) {
                HudTab.render(g, tab);
            }
        });

        HudElementRegistry.attachElementAfter(VanillaHudElements.BOSS_BAR, TOP_ID, (g, delta) -> HudOverlay.renderTop(g));
        HudElementRegistry.attachElementAfter(VanillaHudElements.OVERLAY_MESSAGE, PILLS_ID, (g, delta) -> HudPills.render(g));

        // ---- XP bar ----
        HudElementRegistry.replaceElement(VanillaHudElements.EXPERIENCE_LEVEL, vanilla -> (g, delta) -> { });
        HudElementRegistry.replaceElement(VanillaHudElements.INFO_BAR, vanilla -> (g, delta) -> {
            if (jumpBarShowing()) vanilla.extractRenderState(g, delta); // horse jump bar only
        });
        shiftDown(VanillaHudElements.HEALTH_BAR);
        shiftDown(VanillaHudElements.ARMOR_BAR);
        shiftDown(VanillaHudElements.FOOD_BAR);
        shiftDown(VanillaHudElements.AIR_BAR);
        shiftDown(VanillaHudElements.MOUNT_HEALTH);
        shiftDown(VanillaHudElements.HELD_ITEM_TOOLTIP);
    }

    private static boolean jumpBarShowing() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.jumpableVehicle() != null;
    }

    private static void shiftDown(Identifier id) {
        HudElementRegistry.replaceElement(id, vanilla -> (HudElement) (g, delta) -> {
            if (jumpBarShowing()) {
                vanilla.extractRenderState(g, delta);
                return;
            }
            g.pose().pushMatrix();
            g.pose().translate(0f, XP_GAP);
            vanilla.extractRenderState(g, delta);
            g.pose().popMatrix();
        });
    }
}
