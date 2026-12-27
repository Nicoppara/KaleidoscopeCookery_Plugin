package net.kaleidoscope.client.mixin;

import net.kaleidoscope.client.EffectHudClient;
import net.kaleidoscope.lib.api.client.TipsyMotion;
import net.minecraft.client.Camera;
import net.minecraft.world.level.material.FogType;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(Camera.class)
abstract class CameraMixin {
    @ModifyReturnValue(method = "getFluidInCamera", at = @At("RETURN"))
    private FogType kaleidoscope$lavaVision(FogType fluid) {
        return fluid == FogType.LAVA && EffectHudClient.lavaVision(((Camera) (Object) this).entity()) ? FogType.NONE : fluid;
    }

    @ModifyArg(method = "setRotation", index = 2, at = @At(value = "INVOKE",
            target = "Lorg/joml/Quaternionf;rotationYXZ(FFF)Lorg/joml/Quaternionf;"))
    private float kaleidoscope$tipsyRoll(float roll) {
        float strength = EffectHudClient.tipsyStrength();
        if (strength == 0) return roll;
        var client = Minecraft.getInstance();
        var player = client.player;
        if (player == null || !player.isAlive()) return roll;
        double tick = (double) player.tickCount + client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        return roll - (float) Math.toRadians(TipsyMotion.degrees(tick) * strength);
    }
}
