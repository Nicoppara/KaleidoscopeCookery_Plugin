package com.dirges.kaleidoscope.grilling.oil;

import java.io.File;
import java.util.*;
import java.util.stream.Stream;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.ClassFileLocator;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.*;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import static org.junit.jupiter.api.Assertions.*;

/** Real CodeMC class bodies are rewritten without initializing a Minecraft server. */
class OilHookCompatibilityTest {
    @org.junit.jupiter.api.Test void countsDistinctServerClassesAndReportsMissingTarget() throws Exception {
        var server = getClass().getClassLoader();
        var coverage = new NativeOilEntityPhysics.HookCoverage(server);
        var jar = new File(System.getProperty("kaleidoscope.nmsInputs"), "v26_3.jar");
        try (var locator = ClassFileLocator.ForJarFile.of(jar)) {
            var pool = TypePool.Default.of(locator);
            for (String name : NativeOilEntityPhysics.TARGETS) {
                var type = pool.describe(name).resolve();
                if (name.equals(NativeOilEntityPhysics.FLOAT)) {
                    coverage.onTransformation(type, new ClassLoader(server) {}, null, true, null);
                } else {
                    coverage.onTransformation(type, server, null, true, null);
                    coverage.onTransformation(type, server, null, true, null);
                }
            }
            var missing = assertThrows(IllegalStateException.class, coverage::verify);
            assertTrue(missing.getMessage().contains(NativeOilEntityPhysics.FLOAT));
            coverage.onTransformation(pool.describe(NativeOilEntityPhysics.FLOAT).resolve(), server, null, true, null);
            coverage.verify();
            var error = new IllegalArgumentException("unexpected bytecode");
            coverage.onError(NativeOilEntityPhysics.ITEM, server, null, true, error);
            var failure = assertThrows(IllegalStateException.class, coverage::verify);
            assertSame(error, failure.getCause().getCause());
        }
    }

    static Stream<String> revisions(){
        Stream<String> standard = Stream.of("v1_21_R2","v1_21_R3","v1_21_R4","v1_21_R5","v1_21_R6","v1_21_R7","v26_1_R1","v26_2_R1","v26_3");
        return System.getenv("KALEIDOSCOPE_CANVAS_1063") == null ? standard : Stream.concat(standard, Stream.of("canvas1063"));
    }
    @ParameterizedTest @MethodSource("revisions") void transformsActualNativeBodies(String revision)throws Exception{
        boolean canvas = revision.equals("canvas1063");
        File jar = canvas ? new File(System.getenv("KALEIDOSCOPE_CANVAS_1063"))
                : new File(System.getProperty("kaleidoscope.nmsInputs"),revision+".jar");assertTrue(jar.isFile(),"Run tools/prepare_nms_dependencies.py first");
        boolean modern=canvas || revision.equals("v26_3");var names=new ArrayList<>(List.of("net.minecraft.world.entity.Entity","net.minecraft.world.entity.LivingEntity","net.minecraft.world.entity.item.ItemEntity","net.minecraft.world.entity.ai.goal.FloatGoal","net.minecraft.world.level.pathfinder.WalkNodeEvaluator","net.minecraft.world.level.pathfinder.PathfindingContext"));
        if(revision.startsWith("v1_21"))names.add("net.minecraft.world.level.material.FluidState");else names.add("net.minecraft.world.entity.EntityFluidInteraction");
        if(!modern)names.add("net.minecraft.world.level.pathfinder.SwimNodeEvaluator");
        try(var locator=new ClassFileLocator.Compound(ClassFileLocator.ForJarFile.of(jar),ClassFileLocator.ForClassLoader.of(getClass().getClassLoader()))){
            var pool=TypePool.Default.of(locator);
            for(String name:names){
                var builder=new ByteBuddy().redefine(pool.describe(name).resolve(),locator);
                if (name.equals(NativeOilEntityPhysics.WALK))
                    assertEquals(canvas, CanvasOilPathHook.supports(builder.toTypeDescription()));
                byte[] bytes=(modern?NativeOilEntityPhysics.visitor(builder,name):LegacyOilPhysics.visitor(builder,name)).make(pool).getBytes();
                var calls=new HashSet<String>();new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9){
                    @Override public MethodVisitor visitMethod(int access,String method,String descriptor,String signature,String[] exceptions){return new MethodVisitor(Opcodes.ASM9){
                        @Override public void visitMethodInsn(int opcode,String owner,String method,String descriptor,boolean itf){if(owner.equals(LegacyOilPhysics.RUNTIME.replace('.','/'))||owner.startsWith(NativeOilEntityPhysics.class.getPackageName().replace('.','/')+"/NativeOil"))calls.add(method);}
                    };}
                },ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
                assertFalse(calls.isEmpty(),revision+" "+name+" has no oil hook");
                if (modern && name.equals(NativeOilEntityPhysics.WALK)) assertTrue(calls.contains("allows"));
                if(!modern&&name.endsWith(".Entity"))assertTrue(calls.contains("scan"),revision+" has no native oil scan");
                if(!modern&&name.endsWith(".LivingEntity"))assertTrue(calls.contains("eyeIn"),revision+" has no oil breathing hook");
                if(!modern&&name.endsWith(".WalkNodeEvaluator"))assertTrue(calls.contains("pathfindable"),revision+" has no oil path hook");
                if(!modern&&name.endsWith(".PathfindingContext"))assertTrue(calls.contains("context"),revision+" has no cache invalidation");
                if(!modern&&name.endsWith(".EntityFluidInteraction"))assertTrue(calls.contains("tracker"),revision+" has no custom tracker");
            }
        }
    }
}
