package github.daniellaur.dmgplus.mixin;

import github.daniellaur.dmgplus.client.BingoCardHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the BingoCard after the whole HUD (vanilla, Fabric HUD elements and most other mods'
 * overlays), so coordinate / info mods in the top-left can't cover it.
 * Priority 2000 (default is 1000) = applied after other mixins, so our RETURN hook is inserted
 * after theirs and runs last.
 */
@Mixin(value = Hud.class, priority = 2000)
public class BingoCardHudMixin {

    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At("RETURN"))
    private void dmgplus$drawBingoCard(GuiGraphicsExtractor context, DeltaTracker tickCounter, CallbackInfo ci) {
        BingoCardHud.render(context, ((Hud) (Object) this).isHidden());
    }
}
