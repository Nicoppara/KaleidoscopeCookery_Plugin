package net.kaleidoscope.lib.gameplayadapter;

import java.io.File;
import java.util.*;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.ClassFileLocator;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.*;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RegistryHookCompatibilityTest {
    @Test void gatesConfigurationStartAndFinishAndStartsAfterAcknowledgement()throws Exception{
        String revision=System.getProperty("kaleidoscope.revision");
        File root=new File(System.getProperty("kaleidoscope.projectRoot"));
        verify(new File(root,".tmp/nms-codemc/"+revision+".jar"));
        File paper=revision.equals("v1_21_R3")?new File(root,".tmp/paper-audit/1.21.4/versions/1.21.4/paper-1.21.4.jar"):null;
        if(paper!=null&&paper.isFile())verify(paper);
    }
    private void verify(File jar)throws Exception{
        assertTrue(jar.isFile(),jar.toString());
        var sources=new ArrayList<ClassFileLocator>();sources.add(ClassFileLocator.ForJarFile.of(jar));
        if(jar.getName().startsWith("paper-"))try(var files=java.nio.file.Files.walk(jar.toPath().getParent().getParent().getParent().resolve("libraries"))){
            for(var dependency:files.filter(p->p.toString().endsWith(".jar")).toList())sources.add(ClassFileLocator.ForJarFile.of(dependency.toFile()));
        }
        sources.add(ClassFileLocator.ForClassLoader.of(getClass().getClassLoader()));
        try(var locator=new ClassFileLocator.Compound(sources)){
            var pool=TypePool.Default.of(locator);var hooks=new HashSet<String>();
            for(String type:List.of("net.minecraft.server.network.ServerConfigurationPacketListenerImpl","net.minecraft.server.network.ServerGamePacketListenerImpl")){
                byte[] bytes=LegacyRegistryHooks.visitor(new ByteBuddy().redefine(pool.describe(type).resolve(),locator),type).make(pool).getBytes();
                new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9){
                    @Override public MethodVisitor visitMethod(int access,String name,String descriptor,String signature,String[] exceptions){return new MethodVisitor(Opcodes.ASM9){
                        @Override public void visitMethodInsn(int opcode,String owner,String method,String desc,boolean itf){if(owner.equals("net/kaleidoscope/lib/gameplayadapter/RegistrySyncDispatch")&&method.equals("call"))hooks.add(name);}
                    };}
                },ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
            }
            assertEquals(Set.of("startConfiguration","handleConfigurationFinished","handleConfigurationAcknowledged"),hooks,jar.toString());
        }
    }
}
