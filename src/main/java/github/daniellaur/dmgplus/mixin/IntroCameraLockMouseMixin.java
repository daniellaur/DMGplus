package github.daniellaur.dmgplus.mixin;

import github.daniellaur.dmgplus.client.IntroCameraLock;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public class IntroCameraLockMouseMixin {

    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;

    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void onTurnPlayer(double partialTick, CallbackInfo ci) {
        if (IntroCameraLock.isLookLocked()) {
            // Drain the accumulator instead of just cancelling, otherwise
            // mouse movement piles up while locked and snaps the camera
            // hard the instant the lock lifts.
            this.accumulatedDX = 0.0;
            this.accumulatedDY = 0.0;
            ci.cancel();
        }
    }
}
