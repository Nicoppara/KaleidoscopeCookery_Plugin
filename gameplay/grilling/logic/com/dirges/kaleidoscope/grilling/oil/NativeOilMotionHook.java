package com.dirges.kaleidoscope.grilling.oil;

import net.momirealms.craftengine.libraries.bytebuddy.asm.*;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.*;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

final class NativeOilMotionHook {
    private NativeOilMotionHook(){ }
    private static void wrap(MethodVisitor visitor,String method,String input,String result){visitor.visitVarInsn(Opcodes.ALOAD,0);visitor.visitMethodInsn(Opcodes.INVOKESTATIC,NativeOilEntityPhysics.MOTION_BRIDGE.replace('.','/'),method,"("+input+"Ljava/lang/Object;)"+result,false);}
    static DynamicType.Builder<?> entityVisitor(DynamicType.Builder<?> builder){
        return builder.visit(new AsmVisitorWrapper.ForDeclaredMethods()
            .method(named("updateSwimming").and(takesArguments(0)),(type,method,visitor,context,pool,writer,reader)->new MethodVisitor(Opcodes.ASM9,visitor){int contact,eye,foot;
                @Override public void visitMethodInsn(int opcode,String owner,String name,String desc,boolean itf){
                    if(opcode==Opcodes.INVOKEVIRTUAL&&owner.equals("net/minecraft/world/level/material/FluidState")&&name.equals("is")&&desc.equals("(Lnet/minecraft/tags/TagKey;)Z")){
                        // Retain the already-read FluidState across the original tag predicate.
                        foot++;super.visitInsn(Opcodes.SWAP);super.visitInsn(Opcodes.DUP_X1);super.visitInsn(Opcodes.SWAP);super.visitMethodInsn(opcode,owner,name,desc,itf);super.visitInsn(Opcodes.SWAP);wrap(this.mv,"swimFoot","ZLjava/lang/Object;","Z");return;
                    }
                    super.visitMethodInsn(opcode,owner,name,desc,itf);
                    if(opcode==Opcodes.INVOKEVIRTUAL&&owner.equals(NativeOilEntityPhysics.ENTITY.replace('.','/'))&&desc.equals("()Z")){
                        if(name.equals("isInWater")){contact++;wrap(this.mv,"jumpWater","Z","Z");}
                        if(name.equals("isUnderWater")){eye++;wrap(this.mv,"swimEye","Z","Z");}
                    }
                }
                @Override public void visitEnd(){if(contact!=1||eye!=1||foot!=1)throw new IllegalStateException("Native swimming layout changed: "+contact+"/"+eye+"/"+foot);super.visitEnd();}
            })
            .method(named("isVisuallyCrawling").and(takesArguments(0)),(type,method,visitor,context,pool,writer,reader)->new MethodVisitor(Opcodes.ASM9,visitor){int contact;
                @Override public void visitMethodInsn(int opcode,String owner,String name,String desc,boolean itf){super.visitMethodInsn(opcode,owner,name,desc,itf);if(opcode==Opcodes.INVOKEVIRTUAL&&owner.equals(NativeOilEntityPhysics.ENTITY.replace('.','/'))&&name.equals("isInWater")&&desc.equals("()Z")){contact++;wrap(this.mv,"jumpWater","Z","Z");}}
                @Override public void visitEnd(){if(contact!=1)throw new IllegalStateException("Native crawling layout changed: "+contact);super.visitEnd();}
            }).writerFlags(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS).readerFlags(ClassReader.EXPAND_FRAMES));
    }
    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder){
        boolean canvas = !builder.toTypeDescription().getDeclaredFields().filter(nameStartsWith("canvas$")).isEmpty();
        return builder.visit(Advice.to(TravelCondition.class).on(named("shouldTravelInFluid").and(takesArguments(1))))
            .visit(new AsmVisitorWrapper.ForDeclaredMethods()
            .method(named("travelInFluid").and(takesArguments(1)),(type,method,visitor,context,pool,writer,reader)->new MethodVisitor(Opcodes.ASM9,visitor){int calls;
                @Override public void visitMethodInsn(int opcode,String owner,String name,String desc,boolean itf){super.visitMethodInsn(opcode,owner,name,desc,itf);if(opcode==Opcodes.INVOKEVIRTUAL&&owner.equals(NativeOilEntityPhysics.LIVING.replace('.','/'))&&name.equals("isInWater")&&desc.equals("()Z")){calls++;wrap(this.mv,"water","Z","Z");}}
                @Override public void visitEnd(){if(calls!=1)throw new IllegalStateException("Native fluid travel choice changed: "+calls);super.visitEnd();}
            })
            .method(named("aiStep").and(takesArguments(0)),(type,method,visitor,context,pool,writer,reader)->new MethodVisitor(Opcodes.ASM9,visitor){boolean jumping;int starts,heights,water,shallow,jumps;
                // Canvas strips profiler sections. Its aiStep reads jumping once before the fluid choice.
                @Override public void visitFieldInsn(int opcode,String owner,String name,String desc) {
                    if (canvas && opcode == Opcodes.GETFIELD && owner.equals(NativeOilEntityPhysics.LIVING.replace('.', '/'))
                            && name.equals("jumping") && desc.equals("Z")) {
                        jumping = true;
                        starts++;
                    }
                    super.visitFieldInsn(opcode,owner,name,desc);
                }
                @Override public void visitLdcInsn(Object value){if(!canvas && value.equals("jump")){jumping=true;starts++;}super.visitLdcInsn(value);}
                @Override public void visitMethodInsn(int opcode,String owner,String name,String desc,boolean itf){
                    if(jumping&&opcode==Opcodes.INVOKEVIRTUAL&&owner.equals(NativeOilEntityPhysics.LIVING.replace('.','/'))&&name.equals("jumpInLiquid")&&desc.equals("(Lnet/minecraft/tags/TagKey;)V")){jumps++;if(canvas && jumps==2)jumping=false;super.visitMethodInsn(Opcodes.INVOKESTATIC,NativeOilEntityPhysics.MOTION_BRIDGE.replace('.','/'),"jump","(Ljava/lang/Object;Ljava/lang/Object;)V",false);return;}
                    super.visitMethodInsn(opcode,owner,name,desc,itf);
                    if(jumping&&opcode==Opcodes.INVOKEVIRTUAL&&owner.equals(NativeOilEntityPhysics.LIVING.replace('.','/'))){
                        if(name.equals("getFluidHeight")&&desc.equals("(Lnet/minecraft/tags/TagKey;)D")){heights++;wrap(this.mv,"jumpHeight","D","D");}
                        if(name.equals("isInWater")&&desc.equals("()Z")){water++;wrap(this.mv,"jumpWater","Z","Z");}
                        if(name.equals("isInShallowFluid")&&desc.equals("(Lnet/minecraft/tags/TagKey;)Z")){shallow++;wrap(this.mv,"shallow","Z","Z");}
                    }
                    if(!canvas&&jumping&&name.equals("pop")&&owner.equals("net/minecraft/util/profiling/ProfilerFiller"))jumping=false;
                }
                @Override public void visitEnd(){if(starts!=1||heights!=2||water!=1||shallow!=1||jumps!=2)throw new IllegalStateException("Native fluid jump layout changed: "+starts+"/"+heights+"/"+water+"/"+shallow+"/"+jumps);super.visitEnd();}
            }).writerFlags(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS).readerFlags(ClassReader.EXPAND_FRAMES));
    }
    public static final class TravelCondition {
        @Advice.OnMethodExit public static void exit(@Advice.This Object actor,@Advice.Argument(0) Object state,@Advice.Return(readOnly=false) boolean result){result=NativeOilMotionBridge.should(result,actor,state);}
    }
    public static final class FloatGoal {
        @Advice.OnMethodExit public static void exit(@Advice.FieldValue("mob") Object actor,@Advice.FieldValue("fluid") Object tag,@Advice.Return(readOnly=false) boolean result){result=NativeOilMotionBridge.goal(result,actor,tag);}
    }
}
