package net.kaleidoscope.client.mixin;

import net.kaleidoscope.client.FriendsDrinkClient;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
abstract class FriendsDrinkPoseMixin {
    @org.spongepowered.asm.mixin.Unique private static final double kaleidoscope$normal = 1.0 / Math.tanh(2.0);

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            at = @At("TAIL"))
    private void kaleidoscope$friends(LivingEntity actor, LivingEntityRenderState state, float partial, CallbackInfo ci) {
        if (!FriendsDrinkClient.affected(actor)) return;
        double beat = (actor.level().getGameTime() + (double) partial) * (Math.PI / 10.0);
        state.bodyRot += (float) ((beat * 90) % 360);
        state.scale *= (float) (1 + .25 * kaleidoscope$normal * Math.tanh(2 * Math.sin(beat * 2)));
    }
}
