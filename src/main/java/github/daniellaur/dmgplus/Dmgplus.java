package github.daniellaur.dmgplus;

import github.daniellaur.dmgplus.client.DmgplusClient;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.codec.PacketCodec;

import java.util.UUID;

public class Dmgplus implements ModInitializer {

    private static final PacketCodec<PacketByteBuf, UUID> UUID_CODEC = PacketCodec.of(
            (uuid, buf) -> {
                buf.writeLong(uuid.getMostSignificantBits());
                buf.writeLong(uuid.getLeastSignificantBits());
            },
            buf -> new UUID(buf.readLong(), buf.readLong())
    );

    private static final PacketCodec<PacketByteBuf, WallConfig> WALL_CONFIG_CODEC = PacketCodec.of(
            (cfg, buf) -> {
                buf.writeBoolean(cfg.knockbackEnabled);
                buf.writeDouble(cfg.pushBack);
                buf.writeDouble(cfg.verticalBoost);
                buf.writeInt(cfg.cooldownTicks);
                buf.writeDouble(cfg.inflateX);
                buf.writeDouble(cfg.inflateY);
                buf.writeDouble(cfg.inflateZ);
                buf.writeBoolean(cfg.lagCompensation);
                buf.writeInt(cfg.maxCompensationTicks);
                buf.writeDouble(cfg.minPenetration);
                buf.writeDouble(cfg.epsilon);
                buf.writeDouble(cfg.resolveAheadFactor);
                buf.writeDouble(cfg.maxDxPerTick);
                buf.writeBoolean(cfg.suppressRubberband);
                buf.writeDouble(cfg.suppressRadius);
            },
            buf -> {
                WallConfig cfg = new WallConfig();
                cfg.knockbackEnabled     = buf.readBoolean();
                cfg.pushBack             = buf.readDouble();
                cfg.verticalBoost        = buf.readDouble();
                cfg.cooldownTicks        = buf.readInt();
                cfg.inflateX             = buf.readDouble();
                cfg.inflateY             = buf.readDouble();
                cfg.inflateZ             = buf.readDouble();
                cfg.lagCompensation      = buf.readBoolean();
                cfg.maxCompensationTicks = buf.readInt();
                cfg.minPenetration       = buf.readDouble();
                cfg.epsilon              = buf.readDouble();
                cfg.resolveAheadFactor   = buf.readDouble();
                cfg.maxDxPerTick         = buf.readDouble();
                cfg.suppressRubberband   = buf.readBoolean();
                cfg.suppressRadius       = buf.readDouble();
                return cfg;
            }
    );

    private static final PacketCodec<PacketByteBuf, DmgplusClient.KbPayload> KB_CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeDouble(payload.x());
                buf.writeDouble(payload.y());
                buf.writeDouble(payload.z());
            },
            buf -> new DmgplusClient.KbPayload(buf.readDouble(), buf.readDouble(), buf.readDouble())
    );

    private static final PacketCodec<PacketByteBuf, DmgplusClient.HelloPayload> HELLO_CODEC =
            PacketCodec.of((payload, buf) -> {}, buf -> new DmgplusClient.HelloPayload());

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.playC2S().register(DmgplusClient.PLAYER_KB_ID, KB_CODEC);
        PayloadTypeRegistry.playC2S().register(DmgplusClient.HELLO_ID, HELLO_CODEC);

        PayloadTypeRegistry.playS2C().register(
                DmgplusClient.WALL_REGISTER_ID,
                UUID_CODEC.xmap(
                        uuid -> new DmgplusClient.RawPayload(uuid, DmgplusClient.WALL_REGISTER_ID),
                        DmgplusClient.RawPayload::uuid
                )
        );

        PayloadTypeRegistry.playS2C().register(
                DmgplusClient.WALL_UNREGISTER_ID,
                UUID_CODEC.xmap(
                        uuid -> new DmgplusClient.RawPayload(uuid, DmgplusClient.WALL_UNREGISTER_ID),
                        DmgplusClient.RawPayload::uuid
                )
        );

        PayloadTypeRegistry.playS2C().register(
                DmgplusClient.WALL_CONFIG_ID,
                WALL_CONFIG_CODEC.xmap(
                        DmgplusClient.ConfigPayload::new,
                        DmgplusClient.ConfigPayload::config
                )
        );
    }
}
