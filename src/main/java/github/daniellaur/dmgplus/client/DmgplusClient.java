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

    public static final CustomPacketPayload.Type<BorderTintPayload> BORDER_TINT_ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("roundworldborder", "tint"));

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

    public record BorderTintPayload(boolean outside) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<BorderTintPayload> type() { return BORDER_TINT_ID; }
    }

    public record ShootPayload(double ox, double oy, double oz,
                                double dx, double dy, double dz,
                                List<UUID> hits) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<ShootPayload> type() { return COWSTRIKE_SHOOT_ID; }
    }

    public record StatePayload(boolean inContext, int ammo, boolean reloading, boolean noThrow) implements CustomPacketPayload {
        @Override public CustomPacketPayload.Type<StatePayload> type() { return COWSTRIKE_STATE_ID; }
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
