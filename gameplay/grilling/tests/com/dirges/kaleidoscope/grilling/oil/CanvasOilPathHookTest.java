package com.dirges.kaleidoscope.grilling.oil;

import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import javax.tools.ToolProvider;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.ClassFileLocator;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

class CanvasOilPathHookTest {
    private static final String PATH = "net.minecraft.world.level.pathfinder.";
    private static final String STATE = "net.minecraft.world.level.block.state.BlockState";
    @TempDir Path root;

    private void source(String type, String body) throws Exception {
        Path file = root.resolve(type.replace('.', '/') + ".java");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "package " + type.substring(0, type.lastIndexOf('.')) + "; " + body);
    }

    // Exercise the two cache layouts in isolation, including JVM verification of the injected branches.
    @ParameterizedTest
    @CsvSource({"true,true", "false,true", "false,false"})
    void cachedLookup(boolean direct, boolean legacy) throws Exception {
        String lookup = direct ? "canvasPathType" : "getPathTypeFromState";
        String bridge = legacy ? LegacyOilPhysics.RUNTIME : NativeOilEntityPhysics.PATH_BRIDGE;
        source(bridge, "public class " + bridge.substring(bridge.lastIndexOf('.') + 1) + """
                {
                    public static Object oil;
                    public static boolean %s(boolean original, Object state) { return original || state == oil; }
                }
                """.formatted(legacy ? "path" : "allows"));
        source(PATH + "PathType", "public enum PathType { OPEN, BLOCKED, WATER }");
        source("net.minecraft.core.BlockPos", "public class BlockPos {}");
        source(STATE, "public class BlockState { public " + (direct ? PATH + "PathType" : "byte") + " pathType; }");
        source("net.minecraft.world.level.BlockGetter", """
                import net.minecraft.world.level.block.state.BlockState;
                public class BlockGetter {
                    public BlockState state;
                    public int reads;
                    public BlockState getBlockStateIfLoaded(net.minecraft.core.BlockPos pos) { reads++; return state; }
                }
                """);
        source(NativeOilEntityPhysics.WALK, """
                import net.minecraft.world.level.block.state.BlockState;
                import net.minecraft.world.level.BlockGetter;
                public class WalkNodeEvaluator {
                    %s
                    public static PathType %s(BlockGetter level, net.minecraft.core.BlockPos pos) {
                        BlockState state = level.getBlockStateIfLoaded(pos);
                        if (state == null) return PathType.BLOCKED;
                        return %s;
                    }
                }
                """.formatted(direct ? "" : """
                    private static final PathType[] PATH_TYPES = PathType.values();
                    public static PathType canvas$getPathTypeFromBlockState(BlockState s) { return PathType.OPEN; }
                    """, lookup, direct ? "state.pathType" : "PATH_TYPES[state.pathType]"));
        var args = new ArrayList<>(java.util.List.of("-d", root.toString(), "-proc:none"));
        try (var files = Files.walk(root)) {
            files.filter(p -> p.toString().endsWith(".java")).forEach(p -> args.add(p.toString()));
        }
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, args.toArray(String[]::new)));
        try (var locator = new ClassFileLocator.Compound(new ClassFileLocator.ForFolder(root.toFile()),
                ClassFileLocator.ForClassLoader.ofPlatformLoader())) {
            var pool = TypePool.Default.of(locator);
            var type = pool.describe(NativeOilEntityPhysics.WALK).resolve();
            assertTrue(CanvasOilPathHook.supports(type));
            var builder = new ByteBuddy().redefine(type, locator);
            var patched = legacy ? LegacyOilPhysics.visitor(builder, type.getName())
                    : NativeOilEntityPhysics.visitor(builder, type.getName());
            patched.make(pool).saveIn(root.toFile());
        }
        try (var loader = new URLClassLoader(new java.net.URL[]{root.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
            var level = loader.loadClass("net.minecraft.world.level.BlockGetter").getConstructor().newInstance();
            var state = loader.loadClass(STATE).getConstructor().newInstance();
            var method = loader.loadClass(NativeOilEntityPhysics.WALK).getMethod(lookup, level.getClass(),
                    loader.loadClass("net.minecraft.core.BlockPos"));
            assertEquals("BLOCKED", method.invoke(null, level, null).toString());
            level.getClass().getField("state").set(level, state);
            if (direct) state.getClass().getField("pathType").set(state, loader.loadClass(PATH+"PathType").getField("OPEN").get(null));
            assertEquals("OPEN", method.invoke(null, level, null).toString());
            var oil = loader.loadClass(bridge).getField("oil");
            oil.set(null, state);
            assertEquals("WATER", method.invoke(null, level, null).toString());
            oil.set(null, null);
            assertEquals("OPEN", method.invoke(null, level, null).toString());
            assertEquals(4, level.getClass().getField("reads").getInt(level));
        }
    }
}
