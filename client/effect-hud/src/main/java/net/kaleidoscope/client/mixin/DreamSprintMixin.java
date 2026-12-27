package net.kaleidoscope.client.mixin;

import net.kaleidoscope.client.EffectHudClient;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

@Mixin(LocalPlayer.class)
abstract class DreamSprintMixin {
    @ModifyExpressionValue(method = {"shouldStopSwimSprinting", "aiStep"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;isInWater()Z"), require = 2)
    private boolean kaleidoscope$continueSwimming(boolean water) {
        return water || EffectHudClient.airSwimming(this) || EffectHudClient.lavaSwimming(this);
    }

    @ModifyExpressionValue(method = "canStartSprinting", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;isUnderWater()Z"))
    private boolean kaleidoscope$startSwimming(boolean underwater) {
        return underwater || EffectHudClient.airSwimming(this);
    }
}
