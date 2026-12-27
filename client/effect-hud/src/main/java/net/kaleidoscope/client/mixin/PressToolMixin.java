package net.kaleidoscope.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.kaleidoscope.client.Visuals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
abstract class PressToolMixin {
    @Inject(method="submitArmWithItem",at=@At("HEAD"),cancellable=true)
    private void kaleidoscope$tool(ArmedEntityRenderState state,ItemStackRenderState original,ItemStack stack,
            HumanoidArm arm,PoseStack pose,SubmitNodeCollector collector,int light,CallbackInfo ci){
        if(!(state instanceof AvatarRenderState player) || stack.isEmpty())return;
        var strike=Visuals.strike(player.id);
        if(strike==null || strike.off()==(player.mainArm==arm))return;
        var client=Minecraft.getInstance();
        if(client.level==null || !(client.level.getEntity(player.id) instanceof net.minecraft.world.entity.player.Player actor))return;
        var tool=new ItemStackRenderState();
        client.getItemModelResolver().updateForLiving(tool,stack,ItemDisplayContext.FIXED,actor);
        pose.pushPose();
        try {
            strike.transform(pose,false,arm==HumanoidArm.RIGHT);
            tool.submit(pose,collector,light,OverlayTexture.NO_OVERLAY,player.outlineColor);
        } finally {pose.popPose();}
        ci.cancel();
    }
}
