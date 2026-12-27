package net.kaleidoscope.client.mixin;

import net.kaleidoscope.client.Visuals;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.InteractionHand;

@Mixin(PlayerModel.class)
abstract class ArmMixin {
    @Inject(method="setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V",at=@At("RETURN"))
    private void kaleidoscope$arms(AvatarRenderState state,CallbackInfo ci){
        var model=(PlayerModel)(Object)this;
        boolean right=state.mainArm==HumanoidArm.RIGHT;
        var strike=Visuals.strike(state.id);
        if(strike!=null){
            model.leftArm.xRot=model.rightArm.xRot=strike.arm(model.rightArm.xRot);
            model.rightArm.yRot=-.16f;
            model.leftArm.yRot=.16f;
            model.rightArm.zRot=.08f;
            model.leftArm.zRot=-.08f;
            return;
        }
        float main=Visuals.pose(state.id,false,state.isUsingItem && state.useItemHand==InteractionHand.MAIN_HAND);
        float off=Visuals.pose(state.id,true,state.isUsingItem && state.useItemHand==InteractionHand.OFF_HAND);
        if(main!=0) (right?model.rightArm:model.leftArm).xRot-=main*1.55f;
        if(off!=0) (right?model.leftArm:model.rightArm).xRot-=off*1.55f;
    }
}
