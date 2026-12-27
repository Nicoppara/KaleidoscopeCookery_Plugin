package com.dirges.kaleidoscope.tavern.vineyard;

import java.io.File;
import java.util.stream.Stream;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.ClassFileLocator;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import static org.junit.jupiter.api.Assertions.*;

class TreeHookCompatibilityTest {
    static Stream<String> revisions(){return Stream.of("v1_21_R2","v1_21_R3","v1_21_R4","v1_21_R5","v1_21_R6","v1_21_R7","v26_1_R1","v26_2_R1","v26_3","26.4","26.4.1");}
    @ParameterizedTest @MethodSource("revisions") void locatesRealTreeDecorator(String revision)throws Exception{
        try(var locator=new ClassFileLocator.Compound(ClassFileLocator.ForJarFile.of((revision.startsWith("26.4")
                ? new File(System.getProperty("kaleidoscope.projectRoot"), ".tmp/addon-deps/paper-server-" + revision + ".jar")
                : new File(System.getProperty("kaleidoscope.nmsInputs"),revision+".jar"))),ClassFileLocator.ForClassLoader.of(getClass().getClassLoader()))){
            var pool=TypePool.Default.of(locator);var type=pool.describe(NativeTreeGeneration.TARGET).resolve();
            var output=NativeTreeGeneration.visitor(new ByteBuddy().redefine(type,locator),NativeTreeGeneration.CONTEXT).make(pool);
            assertTrue(output.getBytes().length>locator.locate(NativeTreeGeneration.TARGET).resolve().length);
        }
    }
}
