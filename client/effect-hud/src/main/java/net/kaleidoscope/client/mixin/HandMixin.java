package net.kaleidoscope.client.mixin;

import net.kaleidoscope.client.Visuals;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

@Mixin(ItemInHandRenderer.class)
abstract class HandMixin {
    @Inject(method="submitArmWithItem",at=@At("HEAD"),cancellable=true)
    private void kaleidoscope$press(AbstractClientPlayer actor,float partial,float pitch,InteractionHand hand,
            float swing,ItemStack stack,float equip,PoseStack pose,SubmitNodeCollector collector,int light,CallbackInfo ci){
        var strike=Visuals.strike(actor.getId());
        if(strike==null)return;
        ci.cancel();
        if(strike.off()!=(hand==InteractionHand.OFF_HAND))return;
        pose.pushPose();
        try {
            strike.transform(pose,true,(actor.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT)!=strike.off());
            ((ItemInHandRenderer)(Object)this).renderItem(actor,actor.getItemInHand(hand),
                    net.minecraft.world.item.ItemDisplayContext.FIXED,pose,collector,light);
        } finally {pose.popPose();}
    }

    @Inject(method="submitArmWithItem",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V",ordinal=0,shift=At.Shift.AFTER))
    private void kaleidoscope$pose(AbstractClientPlayer actor,float partial,float pitch,InteractionHand hand,
            float swing,ItemStack stack,float equip,PoseStack pose,SubmitNodeCollector collector,int light,CallbackInfo ci){
        float amount=Visuals.pose(actor.getId(),hand==InteractionHand.OFF_HAND,actor.isUsingItem() && actor.getUsedItemHand()==hand);
        if(amount==0 || stack.isEmpty())return;
        pose.translate(0,.19f*amount,-.08f*amount);
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(24*amount));
    }
}
