package net.kaleidoscope.client.mixin;

import net.kaleidoscope.client.OilRenderer;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientChunkCache.class)
abstract class OilLightUpdateMixin {
    @Inject(method = "onLightUpdate", at = @At("HEAD"))
    private void kaleidoscope$oilLight(LightLayer layer, SectionPos pos, CallbackInfo ci) {
        OilRenderer.lightChanged((ClientChunkCache)(Object)this, pos.x(), pos.y(), pos.z());
    }
}
