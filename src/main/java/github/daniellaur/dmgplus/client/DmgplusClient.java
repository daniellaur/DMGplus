package github.daniellaur.dmgplus.client;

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
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

import java.util.List;
import java.util.UUID;

public class DmgplusClient implements ClientModInitializer {

    public static final CustomPayload.Id<WallSeedPayload> WALL_SEED_ID =
            new CustomPayload.Id<>(Identifier.of("blockdash", "wall_seed"));
    public static final CustomPayload.Id<WallStopPayload> WALL_STOP_ID =
            new CustomPayload.Id<>(Identifier.of("blockdash", "wall_stop"));
    public static final CustomPayload.Id<WallSeedMgPayload> WALL_SEED_MG_ID =
            new CustomPayload.Id<>(Identifier.of("blockdash", "wall_seed_mg"));
    public static final CustomPayload.Id<WallStopMgPayload> WALL_STOP_MG_ID =
            new CustomPayload.Id<>(Identifier.of("blockdash", "wall_stop_mg"));
    public static final CustomPayload.Id<ConfigPayload> WALL_CONFIG_ID =
            new CustomPayload.Id<>(Identifier.of("blockdash", "config"));
    public static final CustomPayload.Id<HelloPayload> HELLO_ID =
            new CustomPayload.Id<>(Identifier.of("blockdash", "hello"));
    public static final CustomPayload.Id<WallVelocityPayload> WALL_VELOCITY_ID =
            new CustomPayload.Id<>(Identifier.of("blockdash", "wall_velocity"));

    public static final CustomPayload.Id<BoostPadConfigPayload> BOOSTPAD_CONFIG_ID =
            new CustomPayload.Id<>(Identifier.of("boostpads", "config"));
    public static final CustomPayload.Id<SpeedPadConfigPayload> SPEEDPAD_CONFIG_ID =
            new CustomPayload.Id<>(Identifier.of("boostpads", "speedpad_config"));
    public static final CustomPayload.Id<SpeedPadActivatePayload> SPEEDPAD_ACTIVATE_ID =
            new CustomPayload.Id<>(Identifier.of("boostpads", "speedpad_activate"));

    public static final CustomPayload.Id<BorderTintPayload> BORDER_TINT_ID =
            new CustomPayload.Id<>(Identifier.of("roundworldborder", "tint"));

    public static final CustomPayload.Id<ShootPayload> COWSTRIKE_SHOOT_ID =
            new CustomPayload.Id<>(Identifier.of("cowstrike", "shoot"));
    public static final CustomPayload.Id<StatePayload> COWSTRIKE_STATE_ID =
            new CustomPayload.Id<>(Identifier.of("cowstrike", "state"));

    public record WallSeedPayload(long seed, long elapsedMillis) implements CustomPayload {
        @Override public CustomPayload.Id<WallSeedPayload> getId() { return WALL_SEED_ID; }
    }

    public record WallStopPayload() implements CustomPayload {
        @Override public CustomPayload.Id<WallStopPayload> getId() { return WALL_STOP_ID; }
    }

    public record WallSeedMgPayload(long seed, long elapsedMillis,
                                     List<WallSimulatorMg.SpeedPoint> speedHistory) implements CustomPayload {
        @Override public CustomPayload.Id<WallSeedMgPayload> getId() { return WALL_SEED_MG_ID; }
    }

    public record WallStopMgPayload() implements CustomPayload {
        @Override public CustomPayload.Id<WallStopMgPayload> getId() { return WALL_STOP_MG_ID; }
    }

    public record ConfigPayload(WallConfig config) implements CustomPayload {
        @Override public CustomPayload.Id<ConfigPayload> getId() { return WALL_CONFIG_ID; }
    }

    public record HelloPayload(String version) implements CustomPayload {
        @Override public CustomPayload.Id<HelloPayload> getId() { return HELLO_ID; }
    }

    public record WallVelocityPayload(double bdSpeed, double mgBdSpeed, boolean sidewaysActive) implements CustomPayload {
        @Override public CustomPayload.Id<WallVelocityPayload> getId() { return WALL_VELOCITY_ID; }
    }

    public record BoostPadConfigPayload(List<BoostPadConfig> configs) implements CustomPayload {
        @Override public CustomPayload.Id<BoostPadConfigPayload> getId() { return BOOSTPAD_CONFIG_ID; }
    }

    public record SpeedPadConfigPayload(List<SpeedPadConfig> configs) implements CustomPayload {
        @Override public CustomPayload.Id<SpeedPadConfigPayload> getId() { return SPEEDPAD_CONFIG_ID; }
    }

    public record SpeedPadActivatePayload() implements CustomPayload {
        @Override public CustomPayload.Id<SpeedPadActivatePayload> getId() { return SPEEDPAD_ACTIVATE_ID; }
    }

    public record BorderTintPayload(boolean outside) implements CustomPayload {
        @Override public CustomPayload.Id<BorderTintPayload> getId() { return BORDER_TINT_ID; }
    }

    public record ShootPayload(double ox, double oy, double oz,
                                double dx, double dy, double dz,
                                List<UUID> hits) implements CustomPayload {
        @Override public CustomPayload.Id<ShootPayload> getId() { return COWSTRIKE_SHOOT_ID; }
    }

    public record StatePayload(boolean inContext, int ammo, boolean reloading, boolean noThrow) implements CustomPayload {
        @Override public CustomPayload.Id<StatePayload> getId() { return COWSTRIKE_STATE_ID; }
    }

    @Override
    public void onInitializeClient() {
        WallCollisionHandler.register();
        WallSimulator.registerTick();
        WallSimulatorMg.registerTick();
        SpeedPadHandler.register();
        BoostPadHandler.register();
        BorderTintRenderer.register();
        CowStrikeHitscan.register();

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

        ClientPlayNetworking.registerGlobalReceiver(BORDER_TINT_ID,
                (payload, context) -> BorderTintRenderer.setOutside(payload.outside()));

        ClientPlayNetworking.registerGlobalReceiver(COWSTRIKE_STATE_ID,
                (payload, context) -> CowStrikeState.update(
                        payload.inContext(), payload.ammo(), payload.reloading(), payload.noThrow()));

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
        BorderTintRenderer.setOutside(false);
        CowStrikeState.reset();
    }
}
