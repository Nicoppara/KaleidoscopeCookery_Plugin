package net.kaleidoscope.client.mixin;

import net.kaleidoscope.client.OilRenderer;
import net.kaleidoscope.client.BlockDisplayBatch;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelExtractor.class)
abstract class OilDisplayMixin {
    @Inject(method = "isEntityVisible", at = @At("RETURN"), cancellable = true)
    private void kaleidoscope$blockDisplay(Entity entity, Frustum frustum, double x, double y, double z,
                                         CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ() && entity instanceof Display.ItemDisplay display
                && (OilRenderer.replaces(display) || BlockDisplayBatch.collect(display))) result.setReturnValue(false);
    }
}
