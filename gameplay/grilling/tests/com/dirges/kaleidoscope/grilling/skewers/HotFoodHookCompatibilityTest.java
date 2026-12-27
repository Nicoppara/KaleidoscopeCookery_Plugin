package com.dirges.kaleidoscope.grilling.skewers;

import java.nio.file.*;
import java.util.*;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.ClassFileLocator;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.*;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class HotFoodHookCompatibilityTest {
    @ParameterizedTest @ValueSource(strings={"1.21.4","26.3","26.4","26.4.1"})
    void paperUseClockAndInventoryHooksMatchActualBodies(String version)throws Exception{
        Path root=Path.of(System.getProperty("kaleidoscope.projectRoot"));
        Path base=root.resolve(version.startsWith("26.4") ? ".tmp/patch" + version : version.equals("26.3")?".tmp/paper-patch":".tmp/paper-audit/"+version);
        Path server=base.resolve("versions/"+version+"/paper-"+version+".jar");
        if(!Files.isRegularFile(server)){org.junit.jupiter.api.Assumptions.abort("Optional Paper audit artifact missing: "+server);return;}
        var sources=new ArrayList<ClassFileLocator>();sources.add(ClassFileLocator.ForJarFile.of(server.toFile()));
        try(var files=Files.walk(base.resolve("libraries"))){for(var library:files.filter(p->p.toString().endsWith(".jar")).toList())sources.add(ClassFileLocator.ForJarFile.of(library.toFile()));}
        sources.add(ClassFileLocator.ForClassLoader.of(getClass().getClassLoader()));
        try(var locator=new ClassFileLocator.Compound(sources)){
            var pool=TypePool.Default.of(locator);var calls=new HashSet<String>();
            for(String type:List.of("net.minecraft.world.entity.LivingEntity","net.minecraft.world.item.ItemStack","net.minecraft.world.inventory.AbstractContainerMenu","net.minecraft.world.inventory.AbstractFurnaceMenu","org.bukkit.craftbukkit.inventory.CraftContainer")){
                var builder=new ByteBuddy().redefine(pool.describe(type).resolve(),locator);
                var result=(type.contains("inventory")?HotFoodStorageBridge.visitor(builder,type,17):HotFoodUseBridge.visitor(builder,type,17)).make(pool);
                new ClassReader(result.getBytes()).accept(new ClassVisitor(Opcodes.ASM9){
                    @Override public MethodVisitor visitMethod(int access,String name,String desc,String sig,String[] exceptions){return new MethodVisitor(Opcodes.ASM9){
                        @Override public void visitMethodInsn(int opcode,String owner,String method,String descriptor,boolean itf) {
                            if (owner.endsWith("/ServerCallbackRegistry") && method.equals("getSlot")) calls.add(name);
                            assertFalse(owner.startsWith("com/dirges/kaleidoscope/grilling/"), owner);
                        }
                    };}
                },ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
            }
            assertTrue(calls.containsAll(Set.of("startUsingItem","completeUsingItem","stopUsingItem","releaseUsingItem","getTicksUsingItem","finishUsingItem","clicked","quickMoveStack","stillValid")),version+": "+calls);
        }
    }
}
