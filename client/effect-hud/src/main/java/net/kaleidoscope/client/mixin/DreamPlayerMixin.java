package net.kaleidoscope.client.mixin;

import net.kaleidoscope.client.EffectHudClient;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

@Mixin(Player.class)
abstract class DreamPlayerMixin {
    @Inject(method = "updateSwimming", at = @At("HEAD"), cancellable = true)
    private void kaleidoscope$dreamSwimming(CallbackInfo ci) {
        if (!EffectHudClient.airSwimming(this) && !EffectHudClient.lavaSwimming(this)) return;
        var player = (net.minecraft.world.entity.player.Player) (Object) this;
        player.setSwimming(player.isSprinting());
        ci.cancel();
    }

    @ModifyExpressionValue(method = "travel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/material/FluidState;isEmpty()Z"))
    private boolean kaleidoscope$allowAscent(boolean empty) {
        return empty && !EffectHudClient.airSwimming(this);
    }
}
