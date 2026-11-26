package github.daniellaur.dmgplus.mixin;

import github.daniellaur.dmgplus.client.IntroCameraLock;
import net.minecraft.client.CameraType;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Options.class)
public class IntroCameraLockOptionsMixin {

    @Inject(method = "setCameraType", at = @At("HEAD"), cancellable = true)
    private void onSetCameraType(CameraType type, CallbackInfo ci) {
        if (IntroCameraLock.isPerspectiveLocked() && type != CameraType.FIRST_PERSON) {
            ci.cancel();
        }
    }
}
