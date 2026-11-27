package github.daniellaur.dmgplus.mixin;

import github.daniellaur.dmgplus.client.LoadingScreenRenderer;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While the loading screen is covering the view (via /loading, or automatically at the
 * start of an intro), the player is still technically free-flying in spectator for a
 * couple of seconds before being mounted - without this, they could wander off blind
 * before the camera ride even starts. Runs after vanilla's own key-reading tick and
 * simply overwrites whatever it computed, rather than intercepting individual keys.
 * Field access goes through ClientInputAccessor since keyPresses/moveVector are declared
 * on KeyboardInput's superclass, not on KeyboardInput itself.
 */
@Mixin(KeyboardInput.class)
public class LoadingScreenMovementLockMixin {

    @Inject(method = "tick", at = @At("TAIL"))
    private void onTick(CallbackInfo ci) {
        if (LoadingScreenRenderer.isShowing() || github.daniellaur.dmgplus.client.screen.EventScreenOverlay.isShowing()) {
            ClientInputAccessor accessor = (ClientInputAccessor) this;
            accessor.setKeyPresses(Input.EMPTY);
            accessor.setMoveVector(Vec2.ZERO);
        }
    }
}
