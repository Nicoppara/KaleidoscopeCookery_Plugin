package com.dirges.kaleidoscope.grilling.oil;

import net.momirealms.craftengine.libraries.bytebuddy.asm.AsmVisitorWrapper;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.*;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** Reuse the state already read by the core; no duplicate world query on the pathfinding hot path. */
final class NativeOilPathHook {
    private NativeOilPathHook(){ }
    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder){
        return builder.visit(new AsmVisitorWrapper.ForDeclaredMethods().method(named("getPathTypeFromState").and(takesArguments(2)),(type,method,visitor,context,pool,writer,reader)->new MethodVisitor(Opcodes.ASM9,visitor){
            boolean capture,land,water;int state=-1,loads,lands,waters;
            @Override public void visitVarInsn(int opcode,int variable){super.visitVarInsn(opcode,variable);if(capture&&opcode==Opcodes.ASTORE){capture=false;state=variable;loads++;}}
            @Override public void visitFieldInsn(int opcode,String owner,String name,String descriptor){super.visitFieldInsn(opcode,owner,name,descriptor);if(opcode==Opcodes.GETSTATIC&&owner.equals("net/minecraft/world/level/pathfinder/PathComputationType"))land=name.equals("LAND");if(opcode==Opcodes.GETSTATIC&&owner.equals("net/minecraft/tags/FluidTags"))water=name.equals("WATER");}
            @Override public void visitMethodInsn(int opcode,String owner,String name,String desc,boolean itf){
                super.visitMethodInsn(opcode,owner,name,desc,itf);
                if((name.equals("getBlockStateIfLoaded")||name.equals("getBlockState"))&&desc.equals("(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))capture=true;
                boolean wrap=false;
                if(land&&name.equals("isPathfindable")&&desc.equals("(Lnet/minecraft/world/level/pathfinder/PathComputationType;)Z")){lands++;land=false;wrap=true;}
                if(water&&owner.equals("net/minecraft/world/level/material/FluidState")&&name.equals("is")&&desc.equals("(Lnet/minecraft/tags/TagKey;)Z")){waters++;water=false;wrap=true;}
                if(wrap){if(state<0)throw new IllegalStateException("Native path state not captured");super.visitVarInsn(Opcodes.ALOAD,state);super.visitMethodInsn(Opcodes.INVOKESTATIC,NativeOilEntityPhysics.PATH_BRIDGE.replace('.','/'),"allows","(ZLjava/lang/Object;)Z",false);}
            }
            @Override public void visitEnd(){if(loads!=1||lands!=1||waters!=1)throw new IllegalStateException("Native path layout changed: "+loads+"/"+lands+"/"+waters);super.visitEnd();}
        }).writerFlags(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS).readerFlags(ClassReader.EXPAND_FRAMES));
    }
}
