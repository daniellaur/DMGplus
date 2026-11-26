package github.daniellaur.dmgplus;

import github.daniellaur.dmgplus.client.DmgplusClient;
import io.netty.handler.codec.DecoderException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class Dmgplus implements ModInitializer {

    private static final int MIN_BOOSTPAD_BYTES    = 26;
    private static final int MIN_SPEEDPAD_BYTES    = 11;
    private static final int UUID_BYTES            = 16;

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.WallSeedPayload> WALL_SEED_CODEC =
            StreamCodec.ofMember(
                    (payload, buf) -> {
                        buf.writeLong(payload.seed());
                        buf.writeLong(payload.elapsedMillis());
                    },
                    buf -> new DmgplusClient.WallSeedPayload(buf.readLong(), buf.readLong())
            );

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.WallStopPayload> WALL_STOP_CODEC =
            StreamCodec.ofMember((payload, buf) -> {}, buf -> new DmgplusClient.WallStopPayload());

    private static final int MIN_SPEEDPOINT_BYTES = 16;

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.WallSeedMgPayload> WALL_SEED_MG_CODEC =
            StreamCodec.ofMember(
                    (payload, buf) -> {
                        buf.writeLong(payload.seed());
                        buf.writeLong(payload.elapsedMillis());
                        List<WallSimulatorMg.SpeedPoint> history = payload.speedHistory();
                        buf.writeInt(history.size());
                        for (WallSimulatorMg.SpeedPoint point : history) {
                            buf.writeLong(point.atMs());
                            buf.writeDouble(point.speed());
                        }
                    },
                    buf -> {
                        long seed = buf.readLong();
                        long elapsedMillis = buf.readLong();
                        int count = buf.readInt();
                        if (count < 0 || count > buf.readableBytes() / MIN_SPEEDPOINT_BYTES) {
                            throw new DecoderException("Invalid mg speed history count: " + count);
                        }
                        List<WallSimulatorMg.SpeedPoint> history = new ArrayList<>();
                        for (int i = 0; i < count; i++) {
                            history.add(new WallSimulatorMg.SpeedPoint(buf.readLong(), buf.readDouble()));
                        }
                        return new DmgplusClient.WallSeedMgPayload(seed, elapsedMillis, history);
                    }
            );

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.WallStopMgPayload> WALL_STOP_MG_CODEC =
            StreamCodec.ofMember((payload, buf) -> {}, buf -> new DmgplusClient.WallStopMgPayload());

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.WallVelocityPayload> WALL_VELOCITY_CODEC =
            StreamCodec.ofMember(
                    (payload, buf) -> {
                        buf.writeDouble(payload.bdSpeed());
                        buf.writeDouble(payload.mgBdSpeed());
                        buf.writeBoolean(payload.sidewaysActive());
                    },
                    buf -> new DmgplusClient.WallVelocityPayload(
                            buf.readDouble(), buf.readDouble(), buf.readBoolean())
            );

    private static final StreamCodec<FriendlyByteBuf, WallConfig> WALL_CONFIG_CODEC = StreamCodec.ofMember(
            (cfg, buf) -> {
                buf.writeBoolean(cfg.knockbackEnabled);
                buf.writeDouble(cfg.pushBackMin);
                buf.writeDouble(cfg.pushBackMax);
                buf.writeDouble(cfg.verticalBoost);
                buf.writeInt(cfg.cooldownTicks);
                buf.writeDouble(cfg.inflateX);
                buf.writeDouble(cfg.inflateYmin);
                buf.writeDouble(cfg.inflateYmax);
                buf.writeDouble(cfg.inflateZ);
            },
            buf -> {
                WallConfig cfg = new WallConfig();
                cfg.knockbackEnabled     = buf.readBoolean();
                cfg.pushBackMin          = buf.readDouble();
                cfg.pushBackMax          = buf.readDouble();
                cfg.verticalBoost        = buf.readDouble();
                cfg.cooldownTicks        = buf.readInt();
                cfg.inflateX             = buf.readDouble();
                cfg.inflateYmin          = buf.readDouble();
                cfg.inflateYmax          = buf.readDouble();
                cfg.inflateZ             = buf.readDouble();
                return cfg;
            }
    );

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.HelloPayload> HELLO_CODEC =
            StreamCodec.ofMember(
                    (payload, buf) -> buf.writeUtf(payload.version()),
                    buf -> new DmgplusClient.HelloPayload(buf.readUtf())
            );

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.BoostPadConfigPayload> BOOSTPAD_CONFIG_CODEC =
            StreamCodec.ofMember(
                    (payload, buf) -> {
                        List<BoostPadConfig> configs = payload.configs();
                        buf.writeVarInt(configs.size());
                        for (BoostPadConfig cfg : configs) {
                            buf.writeUtf(cfg.blockId());
                            buf.writeDouble(cfg.horizontalSpeed());
                            buf.writeDouble(cfg.verticalSpeed());
                            buf.writeUtf(cfg.soundId());
                            buf.writeFloat(cfg.soundVolume());
                            buf.writeFloat(cfg.soundPitch());
                        }
                    },
                    buf -> {
                        int count = buf.readVarInt();
                        if (count < 0 || count > buf.readableBytes() / MIN_BOOSTPAD_BYTES) {
                            throw new DecoderException("Invalid boostpad config count: " + count);
                        }
                        List<BoostPadConfig> configs = new ArrayList<>();
                        for (int i = 0; i < count; i++) {
                            configs.add(new BoostPadConfig(
                                    buf.readUtf(),
                                    buf.readDouble(),
                                    buf.readDouble(),
                                    buf.readUtf(),
                                    buf.readFloat(),
                                    buf.readFloat()
                            ));
                        }
                        return new DmgplusClient.BoostPadConfigPayload(configs);
                    }
            );

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.SpeedPadConfigPayload> SPEEDPAD_CONFIG_CODEC =
            StreamCodec.ofMember(
                    (payload, buf) -> {
                        List<SpeedPadConfig> configs = payload.configs();
                        buf.writeVarInt(configs.size());
                        for (SpeedPadConfig cfg : configs) {
                            buf.writeUtf(cfg.blockId());
                            buf.writeVarInt(cfg.amplifier());
                            buf.writeUtf(cfg.soundId());
                            buf.writeFloat(cfg.soundVolume());
                            buf.writeFloat(cfg.soundPitch());
                        }
                    },
                    buf -> {
                        int count = buf.readVarInt();
                        if (count < 0 || count > buf.readableBytes() / MIN_SPEEDPAD_BYTES) {
                            throw new DecoderException("Invalid speedpad config count: " + count);
                        }
                        List<SpeedPadConfig> configs = new ArrayList<>();
                        for (int i = 0; i < count; i++) {
                            configs.add(new SpeedPadConfig(
                                    buf.readUtf(),
                                    buf.readVarInt(),
                                    buf.readUtf(),
                                    buf.readFloat(),
                                    buf.readFloat()
                            ));
                        }
                        return new DmgplusClient.SpeedPadConfigPayload(configs);
                    }
            );

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.SpeedPadActivatePayload> SPEEDPAD_ACTIVATE_CODEC =
            StreamCodec.ofMember((payload, buf) -> {}, buf -> new DmgplusClient.SpeedPadActivatePayload());

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.BingoHudPayload> BINGO_HUD_CODEC =
            StreamCodec.ofMember(
                    (payload, buf) -> {
                        buf.writeBoolean(payload.active());
                        buf.writeInt(payload.mapId());
                    },
                    buf -> new DmgplusClient.BingoHudPayload(buf.readBoolean(), buf.readInt())
            );

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.ShootPayload> COWSTRIKE_SHOOT_CODEC =
            StreamCodec.ofMember(
                    (payload, buf) -> {
                        buf.writeDouble(payload.ox());
                        buf.writeDouble(payload.oy());
                        buf.writeDouble(payload.oz());
                        buf.writeDouble(payload.dx());
                        buf.writeDouble(payload.dy());
                        buf.writeDouble(payload.dz());
                        buf.writeInt(payload.hits().size());
                        for (UUID id : payload.hits()) {
                            buf.writeLong(id.getMostSignificantBits());
                            buf.writeLong(id.getLeastSignificantBits());
                        }
                    },
                    buf -> {
                        double ox = buf.readDouble();
                        double oy = buf.readDouble();
                        double oz = buf.readDouble();
                        double dx = buf.readDouble();
                        double dy = buf.readDouble();
                        double dz = buf.readDouble();
                        int count = buf.readInt();
                        if (count < 0 || count > buf.readableBytes() / UUID_BYTES) {
                            throw new DecoderException("Invalid cowstrike hit count: " + count);
                        }
                        List<UUID> hits = new ArrayList<>();
                        for (int i = 0; i < count; i++) {
                            hits.add(new UUID(buf.readLong(), buf.readLong()));
                        }
                        return new DmgplusClient.ShootPayload(ox, oy, oz, dx, dy, dz, hits);
                    }
            );

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.StatePayload> COWSTRIKE_STATE_CODEC =
            StreamCodec.ofMember(
                    (payload, buf) -> {
                        buf.writeBoolean(payload.inContext());
                        buf.writeInt(payload.ammo());
                        buf.writeBoolean(payload.reloading());
                        buf.writeBoolean(payload.noThrow());
                    },
                    buf -> new DmgplusClient.StatePayload(
                            buf.readBoolean(), buf.readInt(), buf.readBoolean(), buf.readBoolean())
            );

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.CameraLockPayload> INTRO_CAMERA_LOCK_CODEC =
            StreamCodec.ofMember(
                    (payload, buf) -> buf.writeBoolean(payload.locked()),
                    buf -> new DmgplusClient.CameraLockPayload(buf.readBoolean())
            );

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.PerspectiveLockPayload> PERSPECTIVE_LOCK_CODEC =
            StreamCodec.ofMember(
                    (payload, buf) -> buf.writeBoolean(payload.locked()),
                    buf -> new DmgplusClient.PerspectiveLockPayload(buf.readBoolean())
            );

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.LoadingShowPayload> LOADING_SHOW_CODEC =
            StreamCodec.ofMember((payload, buf) -> {}, buf -> new DmgplusClient.LoadingShowPayload());

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.LoadingHidePayload> LOADING_HIDE_CODEC =
            StreamCodec.ofMember((payload, buf) -> {}, buf -> new DmgplusClient.LoadingHidePayload());

    // Microgame ids are short ("dodge", "target", ...); the cap just bounds a bad/hostile packet.
    private static final int MAX_MICROGAME_ID_LENGTH = 64;
    private static final int MAX_MICROGAME_TEAM_LENGTH = 32;
    private static final int MAX_MICROGAME_TEAMS = 16;

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.MicrogameStartPayload> MICROGAME_START_CODEC =
            StreamCodec.ofMember(
                    (payload, buf) -> {
                        buf.writeInt(payload.round());
                        buf.writeInt(payload.totalRounds());
                        buf.writeUtf(payload.gameId(), MAX_MICROGAME_ID_LENGTH);
                        buf.writeLong(payload.seed());
                        buf.writeFloat(payload.speed());
                        buf.writeInt(payload.introMs());
                        buf.writeInt(payload.durationMs());
                        buf.writeInt(payload.score());
                        buf.writeUtf(payload.teamName(), MAX_MICROGAME_TEAM_LENGTH);
                        buf.writeInt(payload.teamColor());
                    },
                    buf -> new DmgplusClient.MicrogameStartPayload(
                            buf.readInt(),
                            buf.readInt(),
                            buf.readUtf(MAX_MICROGAME_ID_LENGTH),
                            buf.readLong(),
                            buf.readFloat(),
                            buf.readInt(),
                            buf.readInt(),
                            buf.readInt(),
                            buf.readUtf(MAX_MICROGAME_TEAM_LENGTH),
                            buf.readInt())
            );


    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.MicrogameTeamStatePayload> MICROGAME_TEAM_STATE_CODEC =
            StreamCodec.ofMember(
                    (payload, buf) -> {
                        buf.writeInt(payload.round());
                        buf.writeVarInt(payload.teams().size());
                        for (DmgplusClient.TeamEntry team : payload.teams()) {
                            buf.writeUtf(team.name(), MAX_MICROGAME_TEAM_LENGTH);
                            buf.writeInt(team.color());
                            buf.writeInt(team.progress());
                            buf.writeInt(team.goal());
                            buf.writeByte(team.place());
                            buf.writeBoolean(team.mine());
                        }
                    },
                    buf -> {
                        int round = buf.readInt();
                        int count = buf.readVarInt();
                        if (count < 0 || count > MAX_MICROGAME_TEAMS) {
                            throw new IllegalArgumentException("Too many microgame teams: " + count);
                        }
                        java.util.List<DmgplusClient.TeamEntry> teams = new java.util.ArrayList<>(count);
                        for (int i = 0; i < count; i++) {
                            teams.add(new DmgplusClient.TeamEntry(buf.readUtf(MAX_MICROGAME_TEAM_LENGTH),
                                    buf.readInt(), buf.readInt(), buf.readInt(), buf.readByte(), buf.readBoolean()));
                        }
                        return new DmgplusClient.MicrogameTeamStatePayload(round, teams);
                    }
            );

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.MicrogameTeamActionPayload> MICROGAME_TEAM_ACTION_CODEC =
            StreamCodec.ofMember(
                    (payload, buf) -> {
                        buf.writeInt(payload.round());
                        buf.writeInt(payload.amount());
                    },
                    buf -> new DmgplusClient.MicrogameTeamActionPayload(buf.readInt(), buf.readInt())
            );

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.MicrogameScorePayload> MICROGAME_SCORE_CODEC =
            StreamCodec.ofMember(
                    (payload, buf) -> {
                        buf.writeInt(payload.round());
                        buf.writeInt(payload.points());
                        buf.writeInt(payload.total());
                        buf.writeInt(payload.placement());
                    },
                    buf -> new DmgplusClient.MicrogameScorePayload(buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt())
            );

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.MicrogameStopPayload> MICROGAME_STOP_CODEC =
            StreamCodec.ofMember((payload, buf) -> {}, buf -> new DmgplusClient.MicrogameStopPayload());

    private static final StreamCodec<FriendlyByteBuf, DmgplusClient.MicrogameResultPayload> MICROGAME_RESULT_CODEC =
            StreamCodec.ofMember(
                    (payload, buf) -> {
                        buf.writeInt(payload.round());
                        buf.writeBoolean(payload.success());
                        buf.writeInt(payload.timeMs());
                    },
                    buf -> new DmgplusClient.MicrogameResultPayload(
                            buf.readInt(), buf.readBoolean(), buf.readInt())
            );

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.serverboundPlay().register(DmgplusClient.HELLO_ID, HELLO_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(DmgplusClient.SPEEDPAD_ACTIVATE_ID, SPEEDPAD_ACTIVATE_CODEC);

        PayloadTypeRegistry.clientboundPlay().register(DmgplusClient.WALL_SEED_ID, WALL_SEED_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DmgplusClient.WALL_STOP_ID, WALL_STOP_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DmgplusClient.WALL_SEED_MG_ID, WALL_SEED_MG_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DmgplusClient.WALL_STOP_MG_ID, WALL_STOP_MG_CODEC);

        PayloadTypeRegistry.clientboundPlay().register(
                DmgplusClient.WALL_CONFIG_ID,
                WALL_CONFIG_CODEC.map(
                        DmgplusClient.ConfigPayload::new,
                        DmgplusClient.ConfigPayload::config
                )
        );

        PayloadTypeRegistry.clientboundPlay().register(DmgplusClient.WALL_VELOCITY_ID, WALL_VELOCITY_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DmgplusClient.BOOSTPAD_CONFIG_ID, BOOSTPAD_CONFIG_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DmgplusClient.SPEEDPAD_CONFIG_ID, SPEEDPAD_CONFIG_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DmgplusClient.BINGO_HUD_ID, BINGO_HUD_CODEC);

        PayloadTypeRegistry.serverboundPlay().register(DmgplusClient.COWSTRIKE_SHOOT_ID, COWSTRIKE_SHOOT_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DmgplusClient.COWSTRIKE_STATE_ID, COWSTRIKE_STATE_CODEC);

        PayloadTypeRegistry.clientboundPlay().register(DmgplusClient.INTRO_CAMERA_LOCK_ID, INTRO_CAMERA_LOCK_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DmgplusClient.PERSPECTIVE_LOCK_ID, PERSPECTIVE_LOCK_CODEC);

        PayloadTypeRegistry.clientboundPlay().register(DmgplusClient.LOADING_SHOW_ID, LOADING_SHOW_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DmgplusClient.LOADING_HIDE_ID, LOADING_HIDE_CODEC);

        PayloadTypeRegistry.clientboundPlay().register(DmgplusClient.MICROGAME_START_ID, MICROGAME_START_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DmgplusClient.MICROGAME_STOP_ID, MICROGAME_STOP_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(DmgplusClient.MICROGAME_RESULT_ID, MICROGAME_RESULT_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DmgplusClient.MICROGAME_TEAM_STATE_ID, MICROGAME_TEAM_STATE_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(DmgplusClient.MICROGAME_TEAM_ACTION_ID, MICROGAME_TEAM_ACTION_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DmgplusClient.MICROGAME_SCORE_ID, MICROGAME_SCORE_CODEC);
        github.daniellaur.dmgplus.client.microgame.MicrogamePayloads.registerTypes();
    }
}
