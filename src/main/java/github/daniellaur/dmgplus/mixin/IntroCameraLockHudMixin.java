package github.daniellaur.dmgplus.mixin;

import github.daniellaur.dmgplus.client.IntroCameraLock;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public class IntroCameraLockHudMixin {

    @Inject(method = "setOverlayMessage", at = @At("HEAD"), cancellable = true)
    private void onSetOverlayMessage(Component message, boolean tinted, CallbackInfo ci) {
        if (IntroCameraLock.isLookLocked()
                && message.getContents() instanceof TranslatableContents translatable
                && "mount.onboard".equals(translatable.getKey())) {
            ci.cancel();
        }
    }
}
