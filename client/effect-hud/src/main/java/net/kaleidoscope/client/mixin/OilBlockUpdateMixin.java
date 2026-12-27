package net.kaleidoscope.client.mixin;

import net.kaleidoscope.client.OilRenderer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
abstract class OilBlockUpdateMixin {
    @Inject(method = "setBlocksDirty", at = @At("HEAD"))
    private void kaleidoscope$oilUpdate(BlockPos pos, BlockState before, BlockState after, CallbackInfo ci) {
        OilRenderer.blockChanged((ClientLevel)(Object)this, pos);
    }
}
