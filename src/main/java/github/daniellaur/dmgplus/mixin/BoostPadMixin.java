package github.daniellaur.dmgplus.mixin;

import github.daniellaur.dmgplus.BoostPadConfig;
import github.daniellaur.dmgplus.BoostPadHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public class BoostPadMixin {

    @Inject(method = "jumpFromGround", at = @At("RETURN"))
    private void onJump(CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null) return;
        if ((Object) this != client.player) return;

        LocalPlayer player = client.player;

        BoostPadConfig cfg = BoostPadHandler.consumeRecentPad();
        if (cfg == null) return;

        double yawRad = Math.toRadians(player.getYRot());
        double vx = -Math.sin(yawRad) * cfg.horizontalSpeed();
        double vz = Math.cos(yawRad) * cfg.horizontalSpeed();
        player.setDeltaMovement(vx, cfg.verticalSpeed(), vz);

        if (!cfg.soundId().isEmpty()) {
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
    }
}
