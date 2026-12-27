package net.kaleidoscope.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.Collection;
import net.kaleidoscope.client.EffectHudClient;
import net.minecraft.client.gui.Hud;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Hud.class)
abstract class HudMixin {
    @org.spongepowered.asm.mixin.Unique private boolean kaleidoscope$offset;

    @Inject(method="extractCrosshair",at=@At("HEAD"))
    private void kaleidoscope$move(net.minecraft.client.gui.GuiGraphicsExtractor graphics,
            net.minecraft.client.DeltaTracker delta,org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        kaleidoscope$offset=net.kaleidoscope.client.Visuals.numb();
        if(!kaleidoscope$offset)return;
        double a=System.nanoTime()*2.2e-9;
        graphics.pose().pushMatrix().translate((float)Math.cos(a)*24,(float)Math.sin(a)*24);
    }
    @Inject(method="extractCrosshair",at=@At("RETURN"))
    private void kaleidoscope$restore(net.minecraft.client.gui.GuiGraphicsExtractor graphics,
            net.minecraft.client.DeltaTracker delta,org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if(kaleidoscope$offset) graphics.pose().popMatrix();
    }

    @ModifyExpressionValue(method = "extractEffects", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;getActiveEffects()Ljava/util/Collection;"))
    private Collection<MobEffectInstance> kaleidoscope$displayEffects(Collection<MobEffectInstance> effects) {
        return EffectHudClient.withServerEffects(effects);
    }

    @Inject(method = "getMobEffectSprite", at = @At("HEAD"), cancellable = true)
    private static void kaleidoscope$effectSprite(Holder<MobEffect> effect,
                                                 CallbackInfoReturnable<Identifier> callback) {
        Identifier sprite = EffectHudClient.displaySprite(effect);
        if (sprite != null) callback.setReturnValue(sprite);
    }
}
