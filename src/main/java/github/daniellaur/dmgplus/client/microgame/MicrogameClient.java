package github.daniellaur.dmgplus.client.microgame;

import github.daniellaur.dmgplus.client.DmgplusClient;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/**
 * Glue between the Super Steve plugin's packets and the on-screen game. The plugin decides
 * which microgame plays, how fast, and for how long, and keeps score; this side only opens the
 * screen, runs the round, and reports results and team contributions back.
 *
 * Fabric runs play-payload handlers on the client thread, so touching the screen here is safe.
 */
public final class MicrogameClient {

    private MicrogameClient() {
    }

    public static void startRound(DmgplusClient.MicrogameStartPayload payload) {
        Microgame game = MicrogameRegistry.create(payload.gameId());
        if (game == null) {
            // Plugin is newer than this mod: count it as a miss rather than stalling the round.
            sendResult(payload.round(), false, 0);
            return;
        }

        openScreen().beginRound(payload, game);
    }

    public static void teamState(DmgplusClient.MicrogameTeamStatePayload payload) {
        if (Minecraft.getInstance().gui.screen() instanceof MicrogameScreen screen) {
            screen.updateTeams(payload);
        }
    }

    public static void score(DmgplusClient.MicrogameScorePayload payload) {
        if (Minecraft.getInstance().gui.screen() instanceof MicrogameScreen screen) {
            screen.roundScored(payload);
        }
    }

    /** A menu page (rules, countdown, results): opens the Super Steve screen if needed. */
    public static void page(github.daniellaur.dmgplus.client.screen.EventPage page) {
        openScreen().showPage(page);
    }

    private static MicrogameScreen openScreen() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() instanceof MicrogameScreen open) return open;
        MicrogameScreen screen = new MicrogameScreen();
        mc.gui.setScreen(screen);
        return screen;
    }

    public static void stop() {
        Minecraft mc = Minecraft.getInstance();
        // Only close our own screen, never whatever else the player has open.
        if (mc.gui.screen() instanceof MicrogameScreen) {
            mc.gui.setScreen(null);
        }
    }

    static void sendResult(int round, boolean success, int timeMs) {
        if (ClientPlayNetworking.canSend(DmgplusClient.MICROGAME_RESULT_ID)) {
            ClientPlayNetworking.send(new DmgplusClient.MicrogameResultPayload(round, success, timeMs));
        }
    }

    /** The player's current score for a round; travels on the microgame:team_action channel. */
    static void sendScore(int round, int score) {
        if (ClientPlayNetworking.canSend(DmgplusClient.MICROGAME_TEAM_ACTION_ID)) {
            ClientPlayNetworking.send(new DmgplusClient.MicrogameTeamActionPayload(round, score));
        }
    }
}
