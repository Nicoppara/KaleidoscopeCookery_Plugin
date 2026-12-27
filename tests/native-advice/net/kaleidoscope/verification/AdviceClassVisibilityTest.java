package net.kaleidoscope.verification;

import java.nio.file.*;
import java.util.*;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Inlined native advice executes in the server/CE loader, which cannot link to Lib's API. */
class AdviceClassVisibilityTest {
    @Test void gameplayUsesTheModuleTaskFacade()throws Exception{
        var failures=new ArrayList<String>();
        try(var files=Files.walk(Path.of(System.getProperty("kaleidoscope.mainClasses")))){
            for(Path file:files.filter(p->p.toString().endsWith(".class")).toList())new ClassReader(Files.readAllBytes(file)).accept(new ClassVisitor(Opcodes.ASM9){
                @Override public MethodVisitor visitMethod(int access,String name,String descriptor,String signature,String[] exceptions){return new MethodVisitor(Opcodes.ASM9){
                    @Override public void visitMethodInsn(int opcode,String owner,String method,String desc,boolean itf){
                        if((owner.startsWith("org/bukkit/entity/")&&method.equals("getScheduler"))||
                            ((owner.equals("org/bukkit/Bukkit")||owner.equals("org/bukkit/Server"))&&Set.of("getScheduler","getGlobalRegionScheduler","getRegionScheduler","getAsyncScheduler").contains(method)))
                            failures.add(file.getFileName()+"#"+name+": "+owner+"."+method);
                    }
                };}
            },ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
        }
        assertEquals(List.of(),failures,"Gameplay tasks must be tracked by ModuleTasks");
    }
    @Test void inlinedMethodsNeverLinkDirectlyToHostClasses()throws Exception{
        var failures=new ArrayList<String>();int[] inspected={0};
        try(var files=Files.walk(Path.of(System.getProperty("kaleidoscope.mainClasses")))){
            for(Path file:files.filter(p->p.toString().endsWith(".class")).toList())new ClassReader(Files.readAllBytes(file)).accept(new ClassVisitor(Opcodes.ASM9){
                @Override public MethodVisitor visitMethod(int access,String name,String descriptor,String signature,String[] exceptions){return new MethodVisitor(Opcodes.ASM9){
                    boolean advice;
                    @Override public AnnotationVisitor visitAnnotation(String desc,boolean visible){if(desc.contains("/bytebuddy/asm/Advice$OnMethod")){advice=true;inspected[0]++;}return null;}
                    void check(String value){if(advice&&value!=null&&value.contains("net/kaleidoscope/lib/"))failures.add(file.getFileName()+"#"+name+": "+value);}
                    @Override public void visitMethodInsn(int opcode,String owner,String method,String desc,boolean itf){check(owner);check(desc);}
                    @Override public void visitFieldInsn(int opcode,String owner,String field,String desc){check(owner);check(desc);}
                    @Override public void visitTypeInsn(int opcode,String type){check(type);}
                };}
            },ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
        }
        assertTrue(inspected[0]>0,"No advice inspected");assertEquals(List.of(),failures);
    }
}
