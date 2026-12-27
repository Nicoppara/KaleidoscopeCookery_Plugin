package com.dirges.kaleidoscope.grilling.generation;

import java.io.File;
import com.dirges.kaleidoscope.runtime.world.compat.WorldDecorationHooks;
import java.util.stream.Stream;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.ClassFileLocator;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PepperHookCompatibilityTest {
    private static final String GENERATOR = "net.minecraft.world.level.chunk.ChunkGenerator";
    @Test void capturesRealCraftEngineGeneratorCallbacks()throws Exception{
        File helper=new File(System.getProperty("kaleidoscope.ceNativeHelper"));assertTrue(helper.isFile());
        var nativeVersions=java.util.Map.of("v1_21_2","v1_21_R2","v1_21_4","v1_21_R3","v1_21_5","v1_21_R4","v1_21_6","v1_21_R5","v1_21_9","v1_21_R6","v1_21_11","v1_21_R7","v26_1","v26_1_R1","v26_2","v26_2_R1");
        for(String revision:nativeVersions.keySet()){
            String name="net.momirealms.craftengine.bukkit.nms."+revision+".worldgen.InjectedCustomChunkGenerator";
            try(var locator=new ClassFileLocator.Compound(ClassFileLocator.ForJarFile.of(helper),ClassFileLocator.ForJarFile.of(new File(System.getProperty("kaleidoscope.nmsInputs"),nativeVersions.get(revision)+".jar")),ClassFileLocator.ForClassLoader.of(getClass().getClassLoader()))){
                var pool=TypePool.Default.of(locator);var type=pool.describe(name).resolve();
                var output=WorldDecorationHooks.legacyVisitor(new ByteBuddy().redefine(type,locator)).make(pool);
                assertTrue(output.getBytes().length > locator.locate(name).resolve().length, revision);
            }
        }
    }
    static Stream<String> revisions(){return Stream.of("v1_21_R2","v1_21_R3","v1_21_R4","v1_21_R5","v1_21_R6","v1_21_R7","v26_1_R1","v26_2_R1","v26_3","26.4","26.4.1");}
    @ParameterizedTest @MethodSource("revisions") void locatesRealDecorationLoop(String revision)throws Exception{
        try(var locator=new ClassFileLocator.Compound(ClassFileLocator.ForJarFile.of((revision.startsWith("26.4")
                ? new File(System.getProperty("kaleidoscope.projectRoot"), ".tmp/addon-deps/paper-server-" + revision + ".jar")
                : new File(System.getProperty("kaleidoscope.nmsInputs"),revision+".jar"))),ClassFileLocator.ForClassLoader.of(getClass().getClassLoader()))){
            var pool=TypePool.Default.of(locator);var type=pool.describe(GENERATOR).resolve();
            boolean split = type.getDeclaredMethods().stream().anyMatch(method ->
                    method.getName().equals("addVanillaDecorations") && method.getParameters().size() == 3);
            var output=WorldDecorationHooks.nativeVisitor(new ByteBuddy().redefine(type,locator),split,revision.equals("v26_3") || revision.startsWith("26.4")).make(pool);
            assertTrue(output.getBytes().length>locator.locate(GENERATOR).resolve().length);
        }
    }
}
