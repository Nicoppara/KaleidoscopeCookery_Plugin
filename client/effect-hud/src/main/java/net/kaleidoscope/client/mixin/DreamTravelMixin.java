package net.kaleidoscope.client.mixin;

import net.kaleidoscope.client.EffectHudClient;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

@Mixin(LivingEntity.class)
abstract class DreamTravelMixin {
    @ModifyExpressionValue(method = {"shouldTravelInFluid", "travelInFluid"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;isInWater()Z"), require = 2)
    private boolean kaleidoscope$useWaterMovement(boolean water) {
        return water || EffectHudClient.airSwimming(this) || EffectHudClient.lavaSwimming(this);
    }
}
