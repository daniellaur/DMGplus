package github.daniellaur.dmgplus.client;

import github.daniellaur.dmgplus.client.hud.HudLayers;
import github.daniellaur.dmgplus.client.hud.HudNetwork;
import github.daniellaur.dmgplus.client.hud.HudState;
import github.daniellaur.dmgplus.BoostPadConfig;
import github.daniellaur.dmgplus.BoostPadHandler;
import github.daniellaur.dmgplus.BoostPadRegistry;
import github.daniellaur.dmgplus.ConfigManager;
import github.daniellaur.dmgplus.SpeedPadHandler;
import github.daniellaur.dmgplus.SpeedPadRegistry;
import github.daniellaur.dmgplus.WallCollisionHandler;
import github.daniellaur.dmgplus.WallConfig;
import github.daniellaur.dmgplus.WallSimulator;
import github.daniellaur.dmgplus.WallSimulatorMg;
import github.daniellaur.dmgplus.SpeedPadConfig;
import github.daniellaur.dmgplus.client.microgame.MicrogameClient;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.UUID;

public class DmgplusClient implements ClientModInitializer {

    public static final CustomPacketPayload.Type<WallSeedPayload> WALL_SEED_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("blockdash", "wall_seed"));
    public static final CustomPacketPayload.Type<WallStopPayload> WALL_STOP_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("blockdash", "wall_stop"));
    public static final CustomPacketPayload.Type<WallSeedMgPayload> WALL_SEED_MG_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("blockdash", "wall_seed_mg"));
    public static final CustomPacketPayload.Type<WallStopMgPayload> WALL_STOP_MG_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("blockdash", "wall_stop_mg"));
    public static final CustomPacketPayload.Type<ConfigPayload> WALL_CONFIG_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("blockdash", "config"));
    public static final CustomPacketPayload.Type<HelloPayload> HELLO_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("blockdash", "hello"));
    public static final CustomPacketPayload.Type<WallVelocityPayload> WALL_VELOCITY_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("blockdash", "wall_velocity"));

    public static final CustomPacketPayload.Type<BoostPadConfigPayload> BOOSTPAD_CONFIG_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("boostpads", "config"));
    public static final CustomPacketPayload.Type<SpeedPadConfigPayload> SPEEDPAD_CONFIG_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("boostpads", "speedpad_config"));
    public static final CustomPacketPayload.Type<SpeedPadActivatePayload> SPEEDPAD_ACTIVATE_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("boostpads", "speedpad_activate"));

    public static final CustomPacketPayload.Type<ShootPayload> COWSTRIKE_SHOOT_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("cowstrike", "shoot"));
    public static final CustomPacketPayload.Type<StatePayload> COWSTRIKE_STATE_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("cowstrike", "state"));

    public record WallSeedPayload(long seed, long elapsedMillis) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<WallSeedPayload> type() { return WALL_SEED_ID; }
    }

    public record WallStopPayload() implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<WallStopPayload> type() { return WALL_STOP_ID; }
    }

    public record WallSeedMgPayload(long seed, long elapsedMillis,
                                     List<WallSimulatorMg.SpeedPoint> speedHistory) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<WallSeedMgPayload> type() { return WALL_SEED_MG_ID; }
    }

    public record WallStopMgPayload() implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<WallStopMgPayload> type() { return WALL_STOP_MG_ID; }
    }

    public record ConfigPayload(WallConfig config) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<ConfigPayload> type() { return WALL_CONFIG_ID; }
    }

    public record HelloPayload(String version) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<HelloPayload> type() { return HELLO_ID; }
    }

    public record WallVelocityPayload(double bdSpeed, double mgBdSpeed, boolean sidewaysActive) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<WallVelocityPayload> type() { return WALL_VELOCITY_ID; }
    }

    public record BoostPadConfigPayload(List<BoostPadConfig> configs) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<BoostPadConfigPayload> type() { return BOOSTPAD_CONFIG_ID; }
    }

    public record SpeedPadConfigPayload(List<SpeedPadConfig> configs) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<SpeedPadConfigPayload> type() { return SPEEDPAD_CONFIG_ID; }
    }

    public record SpeedPadActivatePayload() implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<SpeedPadActivatePayload> type() { return SPEEDPAD_ACTIVATE_ID; }
    }

    public record ShootPayload(double ox, double oy, double oz,
                                double dx, double dy, double dz,
                                List<UUID> hits) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<ShootPayload> type() { return COWSTRIKE_SHOOT_ID; }
    }

    public record StatePayload(boolean inContext, int ammo, boolean reloading, boolean noThrow) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<StatePayload> type() { return COWSTRIKE_STATE_ID; }
    }

    public static final CustomPacketPayload.Type<CameraLockPayload> INTRO_CAMERA_LOCK_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("intro", "camera_lock"));
    public static final CustomPacketPayload.Type<PerspectiveLockPayload> PERSPECTIVE_LOCK_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("intro", "perspective_lock"));

    public record CameraLockPayload(boolean locked) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<CameraLockPayload> type() { return INTRO_CAMERA_LOCK_ID; }
    }

    public record PerspectiveLockPayload(boolean locked) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<PerspectiveLockPayload> type() { return PERSPECTIVE_LOCK_ID; }
    }

    public static final CustomPacketPayload.Type<LoadingShowPayload> LOADING_SHOW_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("loadingscreen", "show"));
    public static final CustomPacketPayload.Type<LoadingHidePayload> LOADING_HIDE_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("loadingscreen", "hide"));

    public static final CustomPacketPayload.Type<BingoHudPayload> BINGO_HUD_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("bingocard", "hud"));

    public record BingoHudPayload(boolean active, int mapId) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<BingoHudPayload> type() { return BINGO_HUD_ID; }
    }

    public static final CustomPacketPayload.Type<MicrogameStartPayload> MICROGAME_START_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("microgame", "start"));
    public static final CustomPacketPayload.Type<MicrogameStopPayload> MICROGAME_STOP_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("microgame", "stop"));
    public static final CustomPacketPayload.Type<MicrogameResultPayload> MICROGAME_RESULT_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("microgame", "result"));

    public static final CustomPacketPayload.Type<MicrogameTeamStatePayload> MICROGAME_TEAM_STATE_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("microgame", "team_state"));
    public static final CustomPacketPayload.Type<MicrogameTeamActionPayload> MICROGAME_TEAM_ACTION_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("microgame", "team_action"));
    public static final CustomPacketPayload.Type<MicrogameScorePayload> MICROGAME_SCORE_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("microgame", "score"));

    /**
     * Server -> client: play one Super Steve round. Durations are already scaled by speed
     * server-side; {@code score} is the player's match total so far; team fields describe the
     * player's event team (empty name when they have none).
     */
    public record MicrogameStartPayload(int round, int totalRounds, String gameId, long seed, float speed,
                                        int introMs, int durationMs, int score,
                                        String teamName, int teamColor) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<MicrogameStartPayload> type() { return MICROGAME_START_ID; }
    }

    /** One team's live progress in a team race. {@code place} is 0 until the team finishes. */
    public record TeamEntry(String name, int color, int progress, int goal, int place, boolean mine) {
    }

    /** Server -> client: live standings of every team during a team round. */
    public record MicrogameTeamStatePayload(int round, java.util.List<TeamEntry> teams) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<MicrogameTeamStatePayload> type() { return MICROGAME_TEAM_STATE_ID; }
    }

    /** Client -> server: one contribution to the player's team in a team round. */
    public record MicrogameTeamActionPayload(int round, int amount) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<MicrogameTeamActionPayload> type() { return MICROGAME_TEAM_ACTION_ID; }
    }

    /** Server -> client: points earned this round, the new total, and the placement (0 = none). */
    public record MicrogameScorePayload(int round, int points, int total, int placement) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<MicrogameScorePayload> type() { return MICROGAME_SCORE_ID; }
    }

    /** Server -> client: close the microgame screen (session over or player eliminated). */
    public record MicrogameStopPayload() implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<MicrogameStopPayload> type() { return MICROGAME_STOP_ID; }
    }

    /** Client -> server: outcome of a round. */
    public record MicrogameResultPayload(int round, boolean success, int timeMs) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<MicrogameResultPayload> type() { return MICROGAME_RESULT_ID; }
    }

    public record LoadingShowPayload() implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<LoadingShowPayload> type() { return LOADING_SHOW_ID; }
    }

    public record LoadingHidePayload() implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<LoadingHidePayload> type() { return LOADING_HIDE_ID; }
    }

    @Override
    public void onInitializeClient() {
        WallCollisionHandler.register();
        WallSimulator.registerTick();
        WallSimulatorMg.registerTick();
        SpeedPadHandler.register();
        BoostPadHandler.register();
        CowStrikeHitscan.register();
        LoadingScreenRenderer.register();
        github.daniellaur.dmgplus.client.screen.EventScreenNetwork.register();
        BingoCardHud.register();
        HudNetwork.register();
        github.daniellaur.dmgplus.client.hud.HudBingo.register();
        HudLayers.register();

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            resetAll();
            if (ClientPlayNetworking.canSend(HELLO_ID)) {
                String version = FabricLoader.getInstance()
                        .getModContainer("dmgplus")
                        .map(c -> c.getMetadata().getVersion().getFriendlyString())
                        .orElse("unknown");
                ClientPlayNetworking.send(new HelloPayload(version));
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(WALL_SEED_ID,
                (payload, context) -> WallSimulator.start(payload.seed(), payload.elapsedMillis()));

        ClientPlayNetworking.registerGlobalReceiver(WALL_STOP_ID,
                (payload, context) -> WallSimulator.stop());

        ClientPlayNetworking.registerGlobalReceiver(WALL_SEED_MG_ID,
                (payload, context) -> WallSimulatorMg.start(payload.seed(), payload.elapsedMillis(), payload.speedHistory()));

        ClientPlayNetworking.registerGlobalReceiver(WALL_STOP_MG_ID,
                (payload, context) -> WallSimulatorMg.stop());

        ClientPlayNetworking.registerGlobalReceiver(WALL_CONFIG_ID,
                (payload, context) -> ConfigManager.setConfig(payload.config()));

        ClientPlayNetworking.registerGlobalReceiver(WALL_VELOCITY_ID,
                (payload, context) -> {
                    WallSimulator.setVelocity(payload.bdSpeed(), payload.sidewaysActive());
                    WallSimulatorMg.setVelocity(payload.mgBdSpeed());
                });

        ClientPlayNetworking.registerGlobalReceiver(BOOSTPAD_CONFIG_ID,
                (payload, context) -> BoostPadRegistry.set(payload.configs()));

        ClientPlayNetworking.registerGlobalReceiver(SPEEDPAD_CONFIG_ID,
                (payload, context) -> SpeedPadRegistry.set(payload.configs()));

        ClientPlayNetworking.registerGlobalReceiver(COWSTRIKE_STATE_ID,
                (payload, context) -> CowStrikeState.update(
                        payload.inContext(), payload.ammo(), payload.reloading(), payload.noThrow()));

        ClientPlayNetworking.registerGlobalReceiver(INTRO_CAMERA_LOCK_ID,
                (payload, context) -> IntroCameraLock.setIntroLocked(payload.locked()));

        ClientPlayNetworking.registerGlobalReceiver(PERSPECTIVE_LOCK_ID,
                (payload, context) -> IntroCameraLock.setPerspectiveLocked(payload.locked()));

        ClientPlayNetworking.registerGlobalReceiver(LOADING_SHOW_ID,
                (payload, context) -> LoadingScreenRenderer.show());

        ClientPlayNetworking.registerGlobalReceiver(LOADING_HIDE_ID,
                (payload, context) -> LoadingScreenRenderer.hide());

        ClientPlayNetworking.registerGlobalReceiver(BINGO_HUD_ID,
                (payload, context) -> BingoCardHud.update(payload.active(), payload.mapId()));

        ClientPlayNetworking.registerGlobalReceiver(MICROGAME_START_ID,
                (payload, context) -> MicrogameClient.startRound(payload));

        ClientPlayNetworking.registerGlobalReceiver(MICROGAME_STOP_ID,
                (payload, context) -> MicrogameClient.stop());

        ClientPlayNetworking.registerGlobalReceiver(MICROGAME_TEAM_STATE_ID,
                (payload, context) -> MicrogameClient.teamState(payload));

        ClientPlayNetworking.registerGlobalReceiver(MICROGAME_SCORE_ID,
                (payload, context) -> MicrogameClient.score(payload));
        github.daniellaur.dmgplus.client.microgame.MicrogamePayloads.registerReceivers();

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> resetAll());
    }

    private static void resetAll() {
        WallSimulator.stop();
        WallSimulatorMg.stop();
        WallCollisionHandler.reset();
        ConfigManager.reset();
        BoostPadRegistry.clear();
        BoostPadHandler.reset();
        SpeedPadRegistry.clear();
        SpeedPadHandler.reset();
        CowStrikeState.reset();
        IntroCameraLock.setIntroLocked(false);
        LoadingScreenRenderer.hide();
        github.daniellaur.dmgplus.client.screen.EventScreenOverlay.hide();
        BingoCardHud.reset();
        HudState.reset();
    }
}
