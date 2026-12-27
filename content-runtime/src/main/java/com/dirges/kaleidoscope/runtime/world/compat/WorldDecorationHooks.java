package com.dirges.kaleidoscope.runtime.world.compat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import com.dirges.kaleidoscope.runtime.compat.EntityClassResolver;
import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.world.gen.CraftEngineFeatures;
import net.momirealms.craftengine.core.world.chunk.ChunkGenerationStage;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.asm.AsmVisitorWrapper;
import net.momirealms.craftengine.libraries.bytebuddy.description.method.MethodDescription;
import net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.Implementation;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.bytecode.assign.Assigner;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.ClassWriter;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.Label;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.MethodVisitor;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.Opcodes;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.hasDescriptor;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/**
 * Shares one decorator hook across modules for the versioned (CE 26.9–26.10) and staged
 * (CE 26.11+) generators. The vanilla decoration loop also differs between MC versions.
 */
public final class WorldDecorationHooks implements AutoCloseable {
    static final String TARGET = "net.minecraft.world.level.chunk.ChunkGenerator";
    static final String CE_TARGET = "net.momirealms.craftengine.bukkit.world.gen.InjectedCustomChunkGenerator";
    private static final String NATIVE_PLACED_FEATURE = "net/minecraft/world/level/levelgen/placement/PlacedFeature";
    private static final String NATIVE_PLACE_DESCRIPTOR = "(Lnet/minecraft/world/level/WorldGenLevel;"
            + "Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/util/RandomSource;Lnet/minecraft/core/BlockPos;)Z";
    private static final String BRIDGE_CLASS = FeatureDecorationBridge.class.getName();
    private static final String BRIDGE = BRIDGE_CLASS.replace('.', '/');
    private static final String CONDITIONAL_FEATURE = "net/momirealms/craftengine/bukkit/world/gen/ConditionalFeature";
    private static final String PLACED_FEATURE_PROXY = "net/momirealms/craftengine/proxy/minecraft/world/level/levelgen/placement/PlacedFeatureProxy";
    private static final String PLACE_DESCRIPTOR = "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Z";
    private static final String LEVEL = "Lnet/minecraft/world/level/WorldGenLevel;";
    private static final String WRAPPER = "(" + LEVEL + "Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/StructureManager;)V";

    private final Class<?> bridge;
    private final String registryName;
    private final Object token = new Object();

    WorldDecorationHooks(ClassLoader loader, Function<Object, Object[]> resolve, Consumer<Object[]> place) {
        this("providers", resolve, place);
    }

    /** Stage listeners share the source-feature hook and receive the captured flag as argument 7. */
    public static AutoCloseable registerStageCallback(int stage, Consumer<Object[]> callback) {
        if (callback == null) throw new IllegalArgumentException("Stage callback cannot be null");
        return new WorldDecorationHooks("stageCallbacks", stage, callback);
    }

    private WorldDecorationHooks(String registryName, Object selector, Consumer<Object[]> callback) {
        this.registryName = registryName;
        try {
            this.bridge = ServerHookManager.injectClass(ChunkGenerator.class.getClassLoader(), FeatureDecorationBridge.class);
            synchronized (this.bridge) {
                Field registry = this.bridge.getField(registryName);
                Object[][] prior = (Object[][]) registry.get(null);
                Object[][] next = Arrays.copyOf(prior, prior.length + 1);
                next[prior.length] = new Object[] {this.token, selector, callback};
                if (this.bridge.getField("restore").get(null) == null) {
                    installShared(this.bridge);
                }
                registry.set(null, next);
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot link source feature decoration bridge", error);
        }
    }

    private static void installShared(Class<?> bridge) throws ReflectiveOperationException {
        ClassLoader ceLoader = BukkitCraftEngine.class.getClassLoader();
        Class<?> ceClass;
        boolean legacy;
        try {
            ceClass = Class.forName(CE_TARGET, true, ceLoader);
            legacy = false;
        } catch (ClassNotFoundException older) {
            String revision = NativeGameplay.craftEngineRevision();
            ceClass = Class.forName("net.momirealms.craftengine.bukkit.nms." + revision
                    + ".worldgen.InjectedCustomChunkGenerator", true, ceLoader);
            legacy = true;
        }
        Method features;
        if (legacy) {
            Class<?> level = net.minecraft.world.level.WorldGenLevel.class;
            ceClass.getDeclaredMethod("applyBiomeDecoration", level,
                    net.minecraft.world.level.chunk.ChunkAccess.class, net.minecraft.world.level.StructureManager.class);
            features = ceClass.getDeclaredMethod("getFeatures", level);
        } else {
            ceClass.getDeclaredMethod("beginStage", Object.class, ChunkGenerationStage.class);
            features = ceClass.getDeclaredMethod("features", Object.class);
            ceClass.getDeclaredMethod("placeFeatures", CraftEngineFeatures.class, Object.class, Object.class, Object.class);
            ceClass.getDeclaredMethod("finishDecoration", Object.class, Object.class, Object.class, Runnable.class);
        }
        features.setAccessible(true);
        Field methodField = bridge.getField("featuresMethod");
        Field restoreField = bridge.getField("restore");
        boolean split = hasAddVanillaDecorations(ChunkGenerator.class);
        boolean placer = EntityClassResolver.resolveOptional("net.minecraft.world.level.levelgen.placement.FeaturePlacer") != null;
        methodField.set(null, features);
        try {
            restoreField.set(null, install(split, placer, ceClass.getName(), legacy));
        } catch (RuntimeException | Error failure) {
            methodField.set(null, null);
            throw failure;
        }
    }

    private static boolean hasAddVanillaDecorations(Class<?> generatorClass) {
        for (Method method : generatorClass.getDeclaredMethods()) {
            if ("addVanillaDecorations".equals(method.getName()) && method.getParameterCount() == 3) {
                return true;
            }
        }
        return false;
    }

    private static Runnable install(boolean hasVanillaSplit, boolean hasFeaturePlacer, String ceTarget, boolean legacy) {
        ServerHookManager.InstalledHook installed = ServerHookManager.retransform(
                "Native source feature decoration",
                Set.of(TARGET, ceTarget),
                (builder, type, l, module, domain) ->
                        TARGET.equals(type.getName()) ? nativeVisitor(builder, hasVanillaSplit, hasFeaturePlacer)
                                : legacy ? legacyVisitor(builder) : ceVisitor(builder));
        return installed::close;
    }

    public static DynamicType.Builder<?> nativeVisitor(DynamicType.Builder<?> builder, boolean hasVanillaSplit, boolean hasFeaturePlacer) {
        String loopMethod = hasVanillaSplit ? "addVanillaDecorations" : "applyBiomeDecoration";
        return builder
                .visit(Advice.to(ApplyDecorationAdvice.class).on(named("applyBiomeDecoration").and(hasDescriptor(WRAPPER))))
                .visit(new AsmVisitorWrapper.ForDeclaredMethods()
                        .method(named(loopMethod).and(hasDescriptor(WRAPPER)), new StageVisitor(hasFeaturePlacer))
                        .writerFlags(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES));
    }

    static DynamicType.Builder<?> ceVisitor(DynamicType.Builder<?> builder) {
        return builder
                .visit(Advice.to(BeginStageAdvice.class).on(named("beginStage").and(takesArguments(2))))
                .visit(Advice.to(FeaturesAdvice.class).on(named("features").and(takesArguments(1))))
                .visit(Advice.to(FinishDecorationAdvice.class).on(named("finishDecoration").and(takesArguments(4))))
                .visit(new AsmVisitorWrapper.ForDeclaredMethods()
                        .method(named("placeFeatures").and(takesArguments(4)), new PlaceFeaturesVisitor(false))
                        .writerFlags(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES));
    }

    // CE 26.9/26.10 run capture, delegation and post-placement in a version-specific wrapper.
    public static DynamicType.Builder<?> legacyVisitor(DynamicType.Builder<?> builder) {
        return builder
                .visit(Advice.to(LegacyDecorationAdvice.class).on(named("applyBiomeDecoration").and(hasDescriptor(WRAPPER))))
                .visit(Advice.to(FeaturesAdvice.class).on(named("getFeatures").and(takesArguments(1))))
                .visit(new AsmVisitorWrapper.ForDeclaredMethods()
                        .method(named("applyBiomeDecoration").and(hasDescriptor(WRAPPER)), new PlaceFeaturesVisitor(true))
                        .writerFlags(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES));
    }

    public static final class LegacyDecorationAdvice {
        @Advice.OnMethodEnter
        public static int enter() {
            return FeatureDecorationBridge.depth();
        }

        @Advice.OnMethodExit(onThrowable = Throwable.class)
        public static void exit(@Advice.Enter int depth) {
            // Errors before capture and errors in the delegated vanilla loop must not pop a parent.
            if (FeatureDecorationBridge.depth() > depth) FeatureDecorationBridge.end();
        }
    }

    public static final class BeginStageAdvice {
        @Advice.OnMethodExit
        public static void exit(@Advice.This Object logic,
                                @Advice.Argument(1) Object stage,
                                @Advice.Return Object save) {
            if (stage instanceof Enum<?> value && "FEATURE".equals(value.name())) {
                FeatureDecorationBridge.begin(logic, save);
            }
        }
    }

    public static final class FeaturesAdvice {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        public static boolean enter() {
            return FeatureDecorationBridge.isPinned();
        }

        @Advice.OnMethodExit
        public static void exit(@Advice.Enter boolean skipped,
                                @Advice.Return(readOnly = false, typing = Assigner.Typing.DYNAMIC) Object result) {
            if (skipped) {
                result = FeatureDecorationBridge.pinned();
            }
        }
    }

    public static final class FinishDecorationAdvice {
        @Advice.OnMethodExit(onThrowable = Throwable.class)
        public static void exit() {
            FeatureDecorationBridge.end();
        }
    }

    public static final class ApplyDecorationAdvice {
        @Advice.OnMethodEnter
        public static boolean enter(@Advice.Argument(0) Object level) {
            return FeatureDecorationBridge.ensurePinned(level);
        }

        @Advice.OnMethodExit(onThrowable = Throwable.class)
        public static void exit(@Advice.Enter boolean entered, @Advice.Thrown Throwable thrown) {
            if (entered && thrown != null) {
                FeatureDecorationBridge.end();
            }
        }
    }

    static final class PlaceFeaturesVisitor implements AsmVisitorWrapper.ForDeclaredMethods.MethodVisitorWrapper {
        private final boolean oldLayout;

        PlaceFeaturesVisitor(boolean oldLayout) {
            this.oldLayout = oldLayout;
        }

        @Override
        public MethodVisitor wrap(TypeDescription type, MethodDescription method, MethodVisitor visitor,
                                  Implementation.Context context, TypePool pool, int writerFlags, int readerFlags) {
            return new MethodVisitor(Opcodes.ASM9, visitor) {
                int featureGets;
                int captures;
                int placeCalls;

                @Override
                public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
                    super.visitFieldInsn(opcode, owner, name, descriptor);
                    if (opcode == Opcodes.GETFIELD
                            && CONDITIONAL_FEATURE.equals(owner)
                            && "feature".equals(name)
                            && "Ljava/lang/Object;".equals(descriptor)) {
                        super.visitInsn(Opcodes.DUP);
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "markFeature", "(Ljava/lang/Object;)V", false);
                        this.featureGets++;
                    }
                }

                @Override
                public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean itf) {
                    if (oldLayout && opcode == Opcodes.INVOKEVIRTUAL
                            && "net/momirealms/craftengine/bukkit/world/BukkitWorldManager".equals(owner)
                            && "handleChunkGenerate".equals(name) && descriptor.endsWith(")Ljava/lang/Runnable;")) {
                        super.visitMethodInsn(opcode, owner, name, descriptor, itf);
                        // Leave the save action on the operand stack for the original wrapper.
                        super.visitInsn(Opcodes.DUP);
                        super.visitVarInsn(Opcodes.ALOAD, 0);
                        super.visitInsn(Opcodes.SWAP);
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "begin", "(Ljava/lang/Object;Ljava/lang/Object;)V", false);
                        this.captures++;
                        return;
                    }
                    boolean place = oldLayout
                            ? opcode == Opcodes.INVOKEVIRTUAL && NATIVE_PLACED_FEATURE.equals(owner)
                                    && NATIVE_PLACE_DESCRIPTOR.equals(descriptor)
                            : opcode == Opcodes.INVOKEINTERFACE && PLACED_FEATURE_PROXY.equals(owner)
                                    && PLACE_DESCRIPTOR.equals(descriptor);
                    if (place && "place".equals(name)) {
                        Label legacy = new Label();
                        Label end = new Label();
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "shouldSkip", "()Z", false);
                        super.visitJumpInsn(Opcodes.IFEQ, legacy);
                        for (int i = 0; i < (oldLayout ? 5 : 6); i++) {
                            super.visitInsn(Opcodes.POP);
                        }
                        super.visitInsn(Opcodes.ICONST_0);
                        super.visitJumpInsn(Opcodes.GOTO, end);
                        super.visitLabel(legacy);
                        super.visitMethodInsn(opcode, owner, name, descriptor, itf);
                        super.visitLabel(end);
                        this.placeCalls++;
                        return;
                    }
                    super.visitMethodInsn(opcode, owner, name, descriptor, itf);
                }

                @Override
                public void visitEnd() {
                    if (this.featureGets != 1 || this.placeCalls != 1 || this.captures != (oldLayout ? 1 : 0)) {
                        throw new IllegalStateException("Unexpected CE placeFeatures layout: " + this.featureGets + "/" + this.placeCalls + "/" + this.captures);
                    }
                    super.visitEnd();
                }
            };
        }
    }

    static final class StageVisitor implements AsmVisitorWrapper.ForDeclaredMethods.MethodVisitorWrapper {
        private final boolean expectFeaturePlacer;

        StageVisitor(boolean expectFeaturePlacer) {
            this.expectFeaturePlacer = expectFeaturePlacer;
        }

        @Override
        public MethodVisitor wrap(TypeDescription type, MethodDescription method, MethodVisitor visitor,
                                  Implementation.Context context, TypePool pool, int writerFlags, int readerFlags) {
            if (!"net.minecraft.world.level.WorldGenLevel".equals(method.getParameters().get(0).getType().asErasure().getName())) {
                throw new IllegalStateException("Unexpected decoration world parameter");
            }
            boolean usePlacer = this.expectFeaturePlacer;
            return new MethodVisitor(Opcodes.ASM9, visitor) {
                int origin = -1;
                int features = -1;
                int random = -1;
                int placer = -1;
                int seed = -1;
                int stage = -1;
                int lastVar = -1;
                int lastOpcode = -1;
                int biomes = -1;
                int biomeSets;
                int hooks;
                int seedCalls;
                int featureFields;
                int originCalls;
                int randomConstructors;
                int placerConstructors;
                boolean originStore;
                boolean seedStore;
                boolean featureCast;
                boolean featuresStore;
                boolean randomStore;
                boolean placerStore;
                boolean biomeStore;

                @Override
                public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
                    if (opcode == Opcodes.GETFIELD
                            && TARGET.replace('.', '/').equals(owner)
                            && "featuresPerStep".equals(name)
                            && "Ljava/util/function/Supplier;".equals(descriptor)) {
                        this.featureCast = true;
                        this.featureFields++;
                    }
                    super.visitFieldInsn(opcode, owner, name, descriptor);
                }

                @Override
                public void visitTypeInsn(int opcode, String typeName) {
                    if (this.featureCast && opcode == Opcodes.CHECKCAST && "java/util/List".equals(typeName)) {
                        this.featuresStore = true;
                        this.featureCast = false;
                    }
                    super.visitTypeInsn(opcode, typeName);
                }

                @Override
                public void visitVarInsn(int opcode, int variable) {
                    if (this.originStore && opcode == Opcodes.ASTORE) {
                        this.origin = variable;
                        this.originStore = false;
                    }
                    if (this.seedStore && opcode == Opcodes.LSTORE) {
                        this.seed = variable;
                        this.seedStore = false;
                    }
                    if (this.featuresStore && opcode == Opcodes.ASTORE) {
                        this.features = variable;
                        this.featuresStore = false;
                    }
                    if (this.randomStore && opcode == Opcodes.ASTORE) {
                        this.random = variable;
                        this.randomStore = false;
                    }
                    if (this.placerStore && opcode == Opcodes.ASTORE) {
                        this.placer = variable;
                        this.placerStore = false;
                    }
                    if (this.biomeStore && opcode == Opcodes.ASTORE) {
                        this.biomes = variable;
                        this.biomeStore = false;
                    }
                    this.lastVar = variable;
                    this.lastOpcode = opcode;
                    super.visitVarInsn(opcode, variable);
                }

                @Override
                public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
                    if ("net/minecraft/core/SectionPos".equals(owner) && "origin".equals(name)
                            && "()Lnet/minecraft/core/BlockPos;".equals(descriptor)) {
                        this.originStore = true;
                        this.originCalls++;
                    }
                    if ("net/minecraft/world/level/levelgen/WorldgenRandom".equals(owner)) {
                        if ("<init>".equals(name) && "(Lnet/minecraft/util/RandomSource;)V".equals(descriptor)) {
                            this.randomStore = true;
                            this.randomConstructors++;
                        }
                        if ("setDecorationSeed".equals(name) && "(JII)J".equals(descriptor) && this.seed < 0) {
                            this.seedStore = true;
                        }
                        if ("setFeatureSeed".equals(name) && "(JII)V".equals(descriptor)) {
                            if (this.lastOpcode != Opcodes.ILOAD || (this.stage >= 0 && this.stage != this.lastVar)) {
                                throw new IllegalStateException("Decoration step local changed");
                            }
                            this.stage = this.lastVar;
                            this.seedCalls++;
                        }
                    }
                    if ("it/unimi/dsi/fastutil/objects/ObjectArraySet".equals(owner) && "<init>".equals(name)
                            && "()V".equals(descriptor)) {
                        this.biomeStore = true;
                        this.biomeSets++;
                    }
                    if (usePlacer && "net/minecraft/world/level/levelgen/placement/FeaturePlacer".equals(owner)
                            && "<init>".equals(name)
                            && "(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/chunk/ChunkGenerator;)V".equals(descriptor)) {
                        this.placerStore = true;
                        this.placerConstructors++;
                    }
                    super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
                }

                @Override
                public void visitIincInsn(int variable, int increment) {
                    if (variable == this.stage) {
                        if (increment != 1 || this.origin < 0 || this.features < 0 || this.seed < 0
                                || this.random < 0 || this.biomes < 0 || (usePlacer && this.placer < 0)) {
                            throw new IllegalStateException("Native decoration loop layout changed");
                        }
                        super.visitVarInsn(Opcodes.ALOAD, 1);
                        super.visitVarInsn(Opcodes.ALOAD, this.origin);
                        super.visitVarInsn(Opcodes.ALOAD, this.features);
                        super.visitVarInsn(Opcodes.ALOAD, this.random);
                        // >=26.3 passes FeaturePlacer local; <26.3 passes `this` (ChunkGenerator).
                        super.visitVarInsn(Opcodes.ALOAD, usePlacer ? this.placer : 0);
                        super.visitVarInsn(Opcodes.LLOAD, this.seed);
                        super.visitVarInsn(Opcodes.ILOAD, this.stage);
                        super.visitVarInsn(Opcodes.ALOAD, this.biomes);
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "decorate",
                                "(Ljava/lang/Object;Ljava/lang/Object;Ljava/util/List;Ljava/lang/Object;Ljava/lang/Object;JILjava/util/Set;)V",
                                false);
                        this.hooks++;
                    }
                    super.visitIincInsn(variable, increment);
                }

                @Override
                public void visitEnd() {
                    int expectedPlacers = usePlacer ? 1 : 0;
                    if (this.hooks != 1 || this.seedCalls != 2 || this.featureFields != 1 || this.originCalls != 1
                            || this.randomConstructors != 1 || this.placerConstructors != expectedPlacers || this.biomeSets != 1) {
                        throw new IllegalStateException("Unexpected native decoration layout: " + this.hooks + "/"
                                + this.seedCalls + "/" + this.featureFields + "/" + this.originCalls + "/"
                                + this.randomConstructors + "/" + this.placerConstructors + "/" + this.biomeSets);
                    }
                    super.visitEnd();
                }
            };
        }
    }

    @Override
    public void close() {
        synchronized (this.bridge) {
            try {
                Field registry = this.bridge.getField(this.registryName);
                Object[][] prior = (Object[][]) registry.get(null);
                int index = 0;
                while (index < prior.length && prior[index][0] != this.token) {
                    index++;
                }
                if (index == prior.length) {
                    return;
                }
                Object[][] next = new Object[prior.length - 1][];
                System.arraycopy(prior, 0, next, 0, index);
                System.arraycopy(prior, index + 1, next, index, next.length - index);
                registry.set(null, next);
                if (next.length == 0 && ((Object[][]) this.bridge.getField(
                        "providers".equals(this.registryName) ? "stageCallbacks" : "providers").get(null)).length == 0) {
                    Field restore = this.bridge.getField("restore");
                    ((Runnable) restore.get(null)).run();
                    restore.set(null, null);
                    this.bridge.getField("featuresMethod").set(null, null);
                }
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException(error);
            }
        }
    }
}
