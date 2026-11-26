package github.daniellaur.dmgplus;

import github.daniellaur.dmgplus.client.DmgplusClient;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

public class SpeedPadHandler {

    private static final int Y_REACH = 1;

    private static boolean wasOnPad     = false;
    private static int     sendCooldown = 0;

    public static void register() {
        ClientTickEvents.START_CLIENT_TICK.register(SpeedPadHandler::tick);
    }

    public static void reset() {
        wasOnPad     = false;
        sendCooldown = 0;
    }

    private static void tick(Minecraft client) {
        if (client.player == null || client.level == null) return;
        if (client.player.isSpectator()) return;
        if (!ClientPlayNetworking.canSend(DmgplusClient.SPEEDPAD_ACTIVATE_ID)) return;

        LocalPlayer player = client.player;
        SpeedPadConfig cfg = getSpeedPadUnder(client, player);
        boolean onPad = cfg != null;

        if (onPad) {
            if (!wasOnPad && !cfg.soundId().isEmpty()) {
                Identifier soundId = Identifier.tryParse(cfg.soundId());
                if (soundId != null) {
                    client.getSoundManager().play(new SimpleSoundInstance(
                            SoundEvent.createVariableRangeEvent(soundId), SoundSource.AMBIENT,
                            cfg.soundVolume(), cfg.soundPitch(),
                            SoundInstance.createUnseededRandom(),
                            player.getX(), player.getY(), player.getZ()
                    ));
                }
            }

            if (sendCooldown <= 0) {
                if (ClientPlayNetworking.canSend(DmgplusClient.SPEEDPAD_ACTIVATE_ID)) {
                    ClientPlayNetworking.send(new DmgplusClient.SpeedPadActivatePayload());
                }
                player.addEffect(new MobEffectInstance(
                        MobEffects.SPEED, 40, cfg.amplifier(), true, false, false));
                sendCooldown = 20;
            } else {
                sendCooldown--;
            }
        } else {
            sendCooldown = 0;
        }

        wasOnPad = onPad;
    }

    private static SpeedPadConfig getSpeedPadUnder(Minecraft client, LocalPlayer player) {
        int feetY = (int) Math.floor(player.getY() - 0.2);
        double r = 0.3;
        for (int dy = 0; dy <= Y_REACH; dy++) {
            int y = feetY - dy;
            for (double dx : new double[]{-r, r}) {
                for (double dz : new double[]{-r, r}) {
                    int bx = (int) Math.floor(player.getX() + dx);
                    int bz = (int) Math.floor(player.getZ() + dz);
                    String blockId = BuiltInRegistries.BLOCK.getKey(
                            client.level.getBlockState(new BlockPos(bx, y, bz)).getBlock()).toString();
                    SpeedPadConfig cfg = SpeedPadRegistry.get(blockId);
                    if (cfg != null) return cfg;
                }
            }
        }
        return null;
    }
}
