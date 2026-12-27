package net.kaleidoscope.client.mixin;

import net.kaleidoscope.client.EffectHudClient;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
abstract class DreamEntityMixin {
    @Inject(method = "updateSwimming", at = @At("HEAD"), cancellable = true)
    private void kaleidoscope$swimInAir(CallbackInfo ci) {
        if (!EffectHudClient.airSwimming(this) && !EffectHudClient.lavaSwimming(this)) return;
        Entity actor = (Entity) (Object) this;
        actor.setSwimming(actor.isSprinting());
        ci.cancel();
    }

    @Inject(method = "isOnFire", at = @At("HEAD"), cancellable = true)
    private void kaleidoscope$hideLavaFire(CallbackInfoReturnable<Boolean> result) {
        if (EffectHudClient.lavaSwimming(this)) result.setReturnValue(false);
    }

    @Inject(method = {"isVisuallyCrawling", "canSpawnSprintParticle"}, at = @At("HEAD"), cancellable = true)
    private void kaleidoscope$swimVisuals(CallbackInfoReturnable<Boolean> cir) {
        if (EffectHudClient.airSwimming(this)) cir.setReturnValue(false);
    }
}
