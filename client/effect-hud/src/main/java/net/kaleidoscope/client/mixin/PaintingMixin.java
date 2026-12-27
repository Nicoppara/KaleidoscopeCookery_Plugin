package net.kaleidoscope.client.mixin;

import net.kaleidoscope.client.Visuals;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.*;

@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class PaintingMixin {
    @Inject(method="getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",at=@At("HEAD"),cancellable=true)
    private void kaleidoscope$outline(net.minecraft.world.level.BlockGetter world,net.minecraft.core.BlockPos pos,
            CollisionContext ctx,CallbackInfoReturnable<VoxelShape> cir){
        if(Visuals.paintings()==0 || world!=net.minecraft.client.Minecraft.getInstance().level)return;
        var s=(BlockState)(Object)this;
        if(!s.is(Blocks.IRON_TRAPDOOR) || !s.getValue(TrapDoorBlock.POWERED))return;
        var face=s.getValue(TrapDoorBlock.FACING);
        boolean wall=s.getValue(TrapDoorBlock.OPEN),floor=s.getValue(TrapDoorBlock.HALF)==Half.BOTTOM;
        if(wall?floor:face!=Direction.EAST)return;
        int bit=(wall?16:floor?1:4)*(s.getValue(TrapDoorBlock.WATERLOGGED)?1:2);
        if((Visuals.paintings()&bit)==0)return;
        cir.setReturnValue(!wall ? (floor?Block.box(1,0,1,15,1,15):Block.box(1,15,1,15,16,15)) : switch(face){
            case NORTH -> Block.box(1,1,15,15,15,16);
            case SOUTH -> Block.box(1,1,0,15,15,1);
            case WEST -> Block.box(15,1,1,16,15,15);
            default -> Block.box(0,1,1,1,15,15);
        });
    }
}
