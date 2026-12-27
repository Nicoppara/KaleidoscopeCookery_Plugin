package net.kaleidoscope.client.mixin;

import net.kaleidoscope.client.Visuals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.state.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class HandMixin {
    @Inject(method="submitArmWithItem",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V",ordinal=0,shift=At.Shift.AFTER))
    private void kaleidoscope$pose(PlayerRenderState state,FirstPersonHandsAndItemsRenderState items,float partial,float pitch,
            InteractionHand hand,float swing,ItemStack stack,float equip,PoseStack pose,SubmitNodeCollector collector,int light,CallbackInfo ci){
        var actor=Minecraft.getInstance().player;
        if(actor==null || stack.isEmpty())return;
        boolean off=hand==InteractionHand.OFF_HAND;
        var strike=Visuals.strike(actor.getId());
        if(strike!=null && strike.off()==off){
            strike.transform(pose,true,(actor.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT)!=off);
            return;
        }
        float amount=Visuals.pose(actor.getId(),off,actor.isUsingItem() && actor.getUsedItemHand()==hand);
        if(amount==0)return;
        pose.translate(0,.19f*amount,-.08f*amount);
        pose.rotateDegrees(com.mojang.math.Axis.XP,24*amount);
    }
}
