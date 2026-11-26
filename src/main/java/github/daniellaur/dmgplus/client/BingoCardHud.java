package github.daniellaur.dmgplus.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.MapRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

/**
 * Draws the BingoCard map on the HUD. The BingoCard plugin sends "bingocard:hud"
 * (active + map id) when the player is in the Bingo world, and pushes the map's pixels
 * directly, so the player doesn't need the map item at all.
 *
 * Drawn from BingoCardHudMixin at the very end of the HUD, in its own render layer, so
 * other mods' overlays (coordinates, info HUDs, ...) can't draw over it.
 * Always top-left, also while the F3 debug screen is open.
 *
 * While the card should be visible, the mod reports once a second on "bingocard:hud_status"
 * whether it is really drawing it. If not, the plugin gives the map item as a fallback.
 *
 * If a card item is held in the offhand anyway, the first-person copy is hidden
 * (see BingoCardHandMixin).
 */
public final class BingoCardHud {

    private static final int MARGIN = 4;
    private static final int MAP_PIXELS = 128;

    // Status report, must match BingoHudSync in the BingoCard plugin.
    public static final byte STATUS_OK = 0;            // card drawn
    public static final byte STATUS_NO_DATA = 1;       // hook runs, but map pixels missing
    public static final byte STATUS_NOT_RENDERING = 2; // our HUD hook isn't running at all
    public static final byte STATUS_PAUSED = 3;        // window minimized: can't tell, keep state
    private static final int STATUS_INTERVAL_TICKS = 20;
    /** No HUD frame for this long while the game is visible = something blocks the HUD. */
    private static final long HOOK_TIMEOUT_MS = 1500;

    public static final CustomPacketPayload.Type<StatusPayload> STATUS_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("bingocard", "hud_status"));

    public record StatusPayload(byte status) implements CustomPacketPayload {
        @Override
        public CustomPacketPayload.Type<StatusPayload> type() {
            return STATUS_ID;
        }
    }

    private static final StreamCodec<FriendlyByteBuf, StatusPayload> STATUS_CODEC = StreamCodec.of(
            (buf, payload) -> buf.writeByte(payload.status()),
            buf -> new StatusPayload(buf.readByte()));

    private static volatile boolean active = false;
    private static volatile int mapId = -1;

    /** Last time the HUD hook ran / what it found. */
    private static volatile long lastHookMillis = 0;
    private static volatile boolean lastHookDrew = false;
    private static int tickCounter = 0;
    private static boolean registered = false;

    private static final MapRenderState RENDER_STATE = new MapRenderState();

    private BingoCardHud() {
    }

    public static void update(boolean newActive, int newMapId) {
        if (newActive && !active) {
            lastHookMillis = System.currentTimeMillis(); // fresh grace period
            tickCounter = 0;
        }
        active = newActive;
        mapId = newMapId;
        if (!newActive) github.daniellaur.dmgplus.client.hud.HudBingo.clear();
    }

    public static void reset() {
        active = false;
        mapId = -1;
        github.daniellaur.dmgplus.client.hud.HudBingo.clear();
    }

    /** Registers the status report. Drawing itself is hooked in by BingoCardHudMixin. */
    public static void register() {
        if (registered) return;
        registered = true;
        PayloadTypeRegistry.serverboundPlay().register(STATUS_ID, STATUS_CODEC);
        ClientTickEvents.END_CLIENT_TICK.register(BingoCardHud::tick);
    }

    private static void tick(Minecraft mc) {
        if (!active || mapId < 0 || mc.player == null || mc.level == null) return;
        if (++tickCounter % STATUS_INTERVAL_TICKS != 0) return;
        if (!ClientPlayNetworking.canSend(STATUS_ID)) return;

        byte status;
        if (mc.getWindow().isMinimized()) {
            status = STATUS_PAUSED; // no frames are drawn while minimized
        } else if (System.currentTimeMillis() - lastHookMillis > HOOK_TIMEOUT_MS) {
            status = STATUS_NOT_RENDERING;
        } else {
            status = lastHookDrew ? STATUS_OK : STATUS_NO_DATA;
        }
        ClientPlayNetworking.send(new StatusPayload(status));
    }

    /**
     * True when the given offhand stack is the BingoCard AND the HUD copy is really being drawn.
     * If the HUD fails, the held map (the plugin's fallback) stays visible in the hand.
     */
    public static boolean isHudCard(ItemStack stack) {
        if (!active || stack == null || stack.isEmpty()) return false;
        if (!lastHookDrew || System.currentTimeMillis() - lastHookMillis > HOOK_TIMEOUT_MS) return false;
        MapId id = stack.get(DataComponents.MAP_ID);
        return id != null && id.id() == mapId;
    }

    /** @param hudHidden true while the HUD is hidden with F1 */
    public static void render(GuiGraphicsExtractor context, boolean hudHidden) {
        if (!active || mapId < 0) return;
        lastHookMillis = System.currentTimeMillis();
        lastHookDrew = drawCard(context, hudHidden);
    }

    /** Returns false only when the card should show but couldn't be drawn. */
    private static boolean drawCard(GuiGraphicsExtractor context, boolean hudHidden) {
        // Hidden on purpose (F1 / loading screen): not a failure.
        if (hudHidden || LoadingScreenRenderer.isShowing()) return true;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return true;

        // Newer BingoCard plugins send the card's contents: draw it like the sidebar instead of
        // the map (see HudBingo). The map stays the fallback for older plugins.
        if (github.daniellaur.dmgplus.client.hud.HudBingo.hasCard()) {
            github.daniellaur.dmgplus.client.hud.HudBingo.render(context);
            return true;
        }

        // The server pushes the card's map data directly; no map item needed.
        MapId id = new MapId(mapId);
        MapItemSavedData data = MapItem.getSavedData(id, mc.level);
        if (data == null) return false;

        float scale = pickScale(context, mc);

        RENDER_STATE.decorations.clear();
        mc.getMapRenderer().extractRenderState(id, data, RENDER_STATE);

        // New layer: anything drawn earlier (other mods' text included) stays underneath.
        context.nextStratum();
        context.pose().pushMatrix();
        context.pose().translate(MARGIN, MARGIN);
        context.pose().scale(scale, scale);
        context.map(RENDER_STATE);
        context.pose().popMatrix();
        return true;
    }

    /**
     * Scale so the card is at most ~40% of the screen height, preferring a whole number of
     * real screen pixels per card pixel (crisp, every pixel the same size).
     */
    private static float pickScale(GuiGraphicsExtractor context, Minecraft mc) {
        int guiScale = Math.max(1, mc.getWindow().getGuiScale());
        float maxGui = Math.min(MAP_PIXELS, context.guiHeight() * 0.4f);
        int realPerPixel = (int) Math.floor(maxGui * guiScale / MAP_PIXELS);
        if (realPerPixel >= 1) {
            return (float) realPerPixel / guiScale;
        }
        return maxGui / MAP_PIXELS; // tiny window: fall back to a fractional size
    }
}
