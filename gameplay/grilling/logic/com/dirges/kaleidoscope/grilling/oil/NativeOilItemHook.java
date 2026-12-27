package com.dirges.kaleidoscope.grilling.oil;

import net.momirealms.craftengine.libraries.bytebuddy.asm.AsmVisitorWrapper;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.*;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** Prepend only the fluid-movement choice, retaining the rest of the native item tick verbatim. */
final class NativeOilItemHook {
    private NativeOilItemHook(){ }
    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder){
        return builder.visit(new AsmVisitorWrapper.ForDeclaredMethods().method(named("tick").and(takesArguments(0)),(type,method,visitor,context,pool,writer,reader)->new MethodVisitor(Opcodes.ASM9,visitor){
            private final Label nativeChoice=new Label(),afterChoice=new Label();private int water,gravity;
            @Override public void visitMethodInsn(int opcode,String owner,String name,String descriptor,boolean itf){
                if(opcode==Opcodes.INVOKEVIRTUAL&&owner.equals(NativeOilEntityPhysics.ITEM.replace('.','/'))&&name.equals("isInWater")&&descriptor.equals("()Z")){
                    water++;super.visitInsn(Opcodes.DUP);super.visitMethodInsn(Opcodes.INVOKESTATIC,NativeOilEntityPhysics.ITEM_BRIDGE.replace('.','/'),"move","(Ljava/lang/Object;)Z",false);
                    super.visitJumpInsn(Opcodes.IFEQ,nativeChoice);super.visitInsn(Opcodes.POP);super.visitJumpInsn(Opcodes.GOTO,afterChoice);super.visitLabel(nativeChoice);
                }
                super.visitMethodInsn(opcode,owner,name,descriptor,itf);
                if(opcode==Opcodes.INVOKEVIRTUAL&&owner.equals(NativeOilEntityPhysics.ITEM.replace('.','/'))&&name.equals("applyGravity")&&descriptor.equals("()V")){gravity++;super.visitLabel(afterChoice);}
            }
            @Override public void visitEnd(){if(water!=1||gravity!=1)throw new IllegalStateException("Native item fluid choice changed: water="+water+", gravity="+gravity);super.visitEnd();}
        }).writerFlags(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS).readerFlags(ClassReader.EXPAND_FRAMES));
    }
}
