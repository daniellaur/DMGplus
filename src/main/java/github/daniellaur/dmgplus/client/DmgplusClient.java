package github.daniellaur.dmgplus.client;

import github.daniellaur.dmgplus.ConfigManager;
import github.daniellaur.dmgplus.WallCollisionHandler;
import github.daniellaur.dmgplus.WallConfig;
import github.daniellaur.dmgplus.WallRegistry;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

import java.util.UUID;

public class DmgplusClient implements ClientModInitializer {

    public static final CustomPayload.Id<RawPayload> WALL_REGISTER_ID =
            new CustomPayload.Id<>(Identifier.of("blockdash", "wall_register"));
    public static final CustomPayload.Id<RawPayload> WALL_UNREGISTER_ID =
            new CustomPayload.Id<>(Identifier.of("blockdash", "wall_unregister"));
    public static final CustomPayload.Id<ConfigPayload> WALL_CONFIG_ID =
            new CustomPayload.Id<>(Identifier.of("blockdash", "config"));

    public static final CustomPayload.Id<KbPayload> PLAYER_KB_ID =
            new CustomPayload.Id<>(Identifier.of("blockdash", "player_kb"));
    public static final CustomPayload.Id<HelloPayload> HELLO_ID =
            new CustomPayload.Id<>(Identifier.of("blockdash", "hello"));

    public record RawPayload(UUID uuid, CustomPayload.Id<RawPayload> id) implements CustomPayload {
        @Override public CustomPayload.Id<RawPayload> getId() { return id; }
    }

    public record ConfigPayload(WallConfig config) implements CustomPayload {
        @Override public CustomPayload.Id<ConfigPayload> getId() { return WALL_CONFIG_ID; }
    }

    public record KbPayload(double x, double y, double z) implements CustomPayload {
        @Override public CustomPayload.Id<KbPayload> getId() { return PLAYER_KB_ID; }
    }

    public record HelloPayload() implements CustomPayload {
        @Override public CustomPayload.Id<HelloPayload> getId() { return HELLO_ID; }
    }

    @Override
    public void onInitializeClient() {
        WallCollisionHandler.register();

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            if (ClientPlayNetworking.canSend(HELLO_ID)) {
                ClientPlayNetworking.send(new HelloPayload());
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(WALL_REGISTER_ID,
                (payload, context) -> WallRegistry.register(payload.uuid()));

        ClientPlayNetworking.registerGlobalReceiver(WALL_UNREGISTER_ID,
                (payload, context) -> WallRegistry.unregister(payload.uuid()));

        ClientPlayNetworking.registerGlobalReceiver(WALL_CONFIG_ID,
                (payload, context) -> ConfigManager.setConfig(payload.config()));

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> WallRegistry.clear());
    }
}
