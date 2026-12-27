package net.kaleidoscope.client.mixin;

import net.kaleidoscope.client.EffectHudClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class TickMixin {
    @Inject(method="tick",at=@At("RETURN"))
    private void kaleidoscope$tick(CallbackInfo ci) {
        EffectHudClient.tick((Minecraft)(Object)this);
    }
}
