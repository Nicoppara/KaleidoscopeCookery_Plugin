package com.dirges.kaleidoscope.grilling.oil;

import net.momirealms.craftengine.libraries.bytebuddy.asm.*;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.*;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** Change only breathing predicates, retaining native air, effects, damage and Bukkit event paths. */
final class NativeOilLivingHook {
    private NativeOilLivingHook(){ }
    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder){
        return builder.visit(Advice.to(Scope.class).on(named("baseTick").and(takesArguments(0))))
            .visit(new AsmVisitorWrapper.ForDeclaredMethods().method(named("baseTick").and(takesArguments(0)),(type,method,visitor,context,pool,writer,reader)->new MethodVisitor(Opcodes.ASM9,visitor){
                private int sample,eye,breather,refill,dismount;
                @Override public void visitMethodInsn(int opcode,String owner,String name,String descriptor,boolean itf){
                    super.visitMethodInsn(opcode,owner,name,descriptor,itf);String hook=null;
                    if(opcode==Opcodes.INVOKESPECIAL&&owner.equals(NativeOilEntityPhysics.ENTITY.replace('.','/'))&&name.equals("baseTick")&&descriptor.equals("()V")){sample++;super.visitVarInsn(Opcodes.ALOAD,0);super.visitMethodInsn(Opcodes.INVOKESTATIC,NativeOilEntityPhysics.LIVING_BRIDGE.replace('.','/'),"sample","(Ljava/lang/Object;)V",false);}
                    if(opcode==Opcodes.INVOKEVIRTUAL&&owner.equals(NativeOilEntityPhysics.LIVING.replace('.','/'))&&name.equals("isEyeInFluid")&&descriptor.equals("(Lnet/minecraft/tags/TagKey;)Z")){eye++;hook="eye";}
                    if(opcode==Opcodes.INVOKEVIRTUAL&&owner.equals(NativeOilEntityPhysics.LIVING.replace('.','/'))&&name.equals("canBreatheUnderwater")&&descriptor.equals("()Z")){breather++;hook="waterBreather";}
                    if(opcode==Opcodes.INVOKESTATIC&&owner.equals("net/minecraft/world/effect/MobEffectUtil")&&name.equals("shouldEffectsRefillAirsupply")){refill++;hook="refill";}
                    if(opcode==Opcodes.INVOKEVIRTUAL&&owner.equals(NativeOilEntityPhysics.ENTITY.replace('.','/'))&&name.equals("dismountsUnderwater")&&descriptor.equals("()Z")){dismount++;hook="dismount";}
                    if(hook!=null){super.visitVarInsn(Opcodes.ALOAD,0);super.visitMethodInsn(Opcodes.INVOKESTATIC,NativeOilEntityPhysics.LIVING_BRIDGE.replace('.','/'),hook,"(ZLjava/lang/Object;)Z",false);}
                }
                @Override public void visitEnd(){if(sample!=1||eye!=1||breather!=1||refill!=1||dismount!=1)throw new IllegalStateException("Native living breath layout changed: "+sample+"/"+eye+"/"+breather+"/"+refill+"/"+dismount);super.visitEnd();}
            }).writerFlags(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS).readerFlags(ClassReader.EXPAND_FRAMES));
    }
    public static final class Scope {
        @Advice.OnMethodEnter public static boolean enter(@Advice.This Object actor){return NativeOilLivingBridge.begin(actor);}
        @Advice.OnMethodExit(onThrowable=Throwable.class) public static void exit(@Advice.This Object actor,@Advice.Enter boolean entered){if(entered)NativeOilLivingBridge.end(actor);}
    }
}
