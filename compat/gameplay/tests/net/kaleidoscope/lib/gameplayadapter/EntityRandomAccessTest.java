package net.kaleidoscope.lib.gameplayadapter;

import java.io.InputStream;
import java.util.*;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EntityRandomAccessTest {
    @Test void particleRandomUsesPublicLivingEntityApiInsteadOfWidenedCodeMcField()throws Exception{
        try(InputStream input=Adapter.class.getResourceAsStream("Adapter.class")){
            assertNotNull(input);var calls=new HashSet<String>();
            new ClassReader(input.readAllBytes()).accept(new ClassVisitor(Opcodes.ASM9){
                @Override public MethodVisitor visitMethod(int access,String name,String descriptor,String signature,String[] exceptions){
                    if(!name.equals("randomDouble"))return null;
                    return new MethodVisitor(Opcodes.ASM9){
                        @Override public void visitFieldInsn(int opcode,String owner,String name,String descriptor){fail("Random sampling must not access native fields: "+owner+"."+name);}
                        @Override public void visitMethodInsn(int opcode,String owner,String name,String descriptor,boolean itf){calls.add(owner+"."+name);}
                    };
                }
            },ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
            assertTrue(calls.contains("net/minecraft/world/entity/LivingEntity.getRandom"));
            assertTrue(calls.contains("java/util/concurrent/ThreadLocalRandom.current"));
        }
    }
}
