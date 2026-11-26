package github.daniellaur.dmgplus.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import github.daniellaur.dmgplus.client.BingoCardHud;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the first-person offhand BingoCard while it is drawn on the HUD instead. */
@Mixin(ItemInHandRenderer.class)
public class BingoCardHandMixin {

    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
    private void dmgplus$hideHudBingoCard(AbstractClientPlayer player, float frameInterp, float xRot,
                                          InteractionHand hand, float attack, ItemStack itemStack,
                                          float inverseArmHeight, PoseStack poseStack,
                                          SubmitNodeCollector submitNodeCollector, int lightCoords,
                                          CallbackInfo ci) {
        if (hand == InteractionHand.OFF_HAND && BingoCardHud.isHudCard(itemStack)) {
            ci.cancel();
        }
    }
}
