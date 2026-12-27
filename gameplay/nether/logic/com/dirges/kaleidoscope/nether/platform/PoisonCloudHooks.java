package com.dirges.kaleidoscope.nether.platform;

import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AreaEffectCloud;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.libraries.bytebuddy.asm.AsmVisitorWrapper;
import net.momirealms.craftengine.libraries.bytebuddy.description.method.MethodDescription;
import net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.Implementation;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.ClassWriter;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.Label;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.MethodVisitor;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.Opcodes;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.hasDescriptor;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;

/** Multi-version (1.21.1 tick() / >=1.21.2 serverTick(ServerLevel); 1-arg / 2-arg forEachEffect) AreaEffectCloud weave. */
final class PoisonCloudHooks implements NetherPlatform.ActiveHook {
    static final String TARGET = "net.minecraft.world.entity.AreaEffectCloud";
    private static final String CLOUD = TARGET.replace('.', '/');
    private static final String BRIDGE = PoisonCloudBridge.class.getName().replace('.', '/');
    private static final String NATIVE_LIVING = "net/minecraft/world/entity/LivingEntity";
    private static final String CRAFT_LIVING = "org/bukkit/craftbukkit/entity/CraftLivingEntity";

    private final ServerHookManager.InstalledHook hook;
    private final AtomicReference<Object> route;
    private final Object callbacks;
    private final BooleanSupplier activeCheck;
    private final Object activeLock = new Object();
    private boolean closed;

    @SuppressWarnings("unchecked")
    PoisonCloudHooks(ClassLoader loader, Predicate<Object> marked, BiPredicate<Object, Object> eligible,
                     Predicate<Object[]> guard, BiConsumer<Object, Object> effect, BooleanSupplier activeCheck) {
        boolean useServerTick = VersionHelper.isOrAbove1_21_2;
        String methodName = useServerTick ? "serverTick" : "tick";
        String methodDescriptor = useServerTick ? "(Lnet/minecraft/server/level/ServerLevel;)V" : "()V";
        this.activeCheck = activeCheck;
        try {
            if (useServerTick) {
                AreaEffectCloud.class.getDeclaredMethod("serverTick", ServerLevel.class);
            } else {
                AreaEffectCloud.class.getDeclaredMethod("tick");
            }
            Class<?> bridge = ServerHookManager.injectClass(AreaEffectCloud.class.getClassLoader(), PoisonCloudBridge.class);
            this.route = (AtomicReference<Object>) bridge.getField("route").get(null);
            this.callbacks = bridge.getConstructor(Predicate.class, BiPredicate.class, Predicate.class, BiConsumer.class)
                    .newInstance(marked, eligible, guard, effect);
            if (route.get() != null) {
                throw new IllegalStateException("Poison cloud route already bound");
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Native poison cloud link changed", error);
        }
        this.hook = ServerHookManager.retransform(
                "Native poison cloud",
                named(TARGET),
                1,
                (builder, type, actualLoader, module, domain) -> visitor(builder, methodName, methodDescriptor));
        try {
            syncActive();
        } catch (RuntimeException | Error failure) {
            this.hook.close();
            throw failure;
        }
    }

    @Override
    public void syncActive() {
        synchronized (activeLock) {
            if (closed) return;
            boolean want = activeCheck.getAsBoolean();
            Object current = route.get();
            if (want && current != callbacks) {
                if (!route.compareAndSet(null, callbacks)) {
                    throw new IllegalStateException("Poison cloud route already bound");
                }
            } else if (!want && current == callbacks) {
                route.compareAndSet(callbacks, null);
            }
        }
    }

    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder, String methodName, String descriptor) {
        return builder.visit(new AsmVisitorWrapper.ForDeclaredMethods()
                .method(named(methodName).and(hasDescriptor(descriptor)), new NativePass())
                .writerFlags(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES));
    }

    private static final class NativePass implements AsmVisitorWrapper.ForDeclaredMethods.MethodVisitorWrapper {
        @Override
        public MethodVisitor wrap(TypeDescription type, MethodDescription method, MethodVisitor delegate,
                                  Implementation.Context context, TypePool pool, int writerFlags, int readerFlags) {
            return new MethodVisitor(Opcodes.ASM9, delegate) {
                int effectList = -1;
                int lastRef = -1;
                int targetRef = -1;
                int accepted = -1;
                int effects;
                int candidates;
                int acceptances;
                int applies;
                int events;
                boolean instanceGuard;
                boolean storeVictim;
                Label nextVictim;

                @Override
                public void visitVarInsn(int opcode, int slot) {
                    super.visitVarInsn(opcode, slot);
                    if (opcode == Opcodes.ALOAD) {
                        this.lastRef = slot;
                    }
                    if (this.storeVictim && opcode == Opcodes.ASTORE) {
                        if (this.effectList < 0 || this.nextVictim == null) {
                            throw new IllegalStateException("Native cloud post-event branch changed");
                        }
                        this.accepted = slot;
                        this.storeVictim = false;
                        super.visitVarInsn(Opcodes.ALOAD, 0);
                        super.visitVarInsn(Opcodes.ALOAD, slot);
                        super.visitVarInsn(Opcodes.ALOAD, this.effectList);
                        super.visitVarInsn(Opcodes.ALOAD, 0);
                        super.visitFieldInsn(Opcodes.GETFIELD, CLOUD, "victims", "Ljava/util/Map;");
                        invoke("accept", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/util/List;Ljava/util/Map;)Z");
                        super.visitJumpInsn(Opcodes.IFEQ, this.nextVictim);
                        this.acceptances++;
                    }
                }

                @Override
                public void visitTypeInsn(int opcode, String typeName) {
                    super.visitTypeInsn(opcode, typeName);
                    if (this.events == 1 && opcode == Opcodes.INSTANCEOF && typeName.equals(CRAFT_LIVING)) {
                        this.instanceGuard = true;
                    }
                }

                @Override
                public void visitJumpInsn(int opcode, Label label) {
                    if (this.instanceGuard) {
                        if (opcode != Opcodes.IFEQ || this.nextVictim != null) {
                            throw new IllegalStateException("Native cloud recipient branch changed");
                        }
                        this.nextVictim = label;
                        this.instanceGuard = false;
                    }
                    super.visitJumpInsn(opcode, label);
                }

                @Override
                public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean itf) {
                    super.visitMethodInsn(opcode, owner, name, descriptor, itf);
                    switch (owner) {
                        case "net/minecraft/world/item/alchemy/PotionContents" -> potionCall(name, descriptor);
                        case NATIVE_LIVING -> {
                            if (name.equals("isAffectedByPotions") && descriptor.equals("()Z")) targetRef = lastRef;
                        }
                        case "java/util/List" -> {
                            if (targetRef >= 0 && name.equals("stream")) effectList = lastRef;
                        }
                        case "java/util/stream/Stream" -> {
                            if (name.equals("noneMatch") && descriptor.equals("(Ljava/util/function/Predicate;)Z")) {
                                emitCandidateCheck();
                            }
                        }
                        case "org/bukkit/craftbukkit/event/CraftEventFactory" -> {
                            if (name.equals("callAreaEffectCloudApplyEvent")) events++;
                        }
                        case CRAFT_LIVING -> {
                            if (events == 1 && name.equals("getHandle") && descriptor.equals("()L" + NATIVE_LIVING + ";")) {
                                storeVictim = true;
                            }
                        }
                        case "java/util/Map" -> {
                            if (accepted >= 0 && name.equals("put")
                                    && descriptor.equals("(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;")) {
                                super.visitVarInsn(Opcodes.ALOAD, 0);
                                super.visitVarInsn(Opcodes.ALOAD, accepted);
                                invoke("apply", "(Ljava/lang/Object;Ljava/lang/Object;)V");
                                applies++;
                            }
                        }
                    }
                }

                private void potionCall(String name, String descriptor) {
                    if (name.equals("hasEffects") && descriptor.equals("()Z")) {
                        super.visitVarInsn(Opcodes.ALOAD, 0);
                        invoke("hasEffects", "(ZLjava/lang/Object;)Z");
                        effects++;
                    }
                    // 1.21.5 added a float parameter to forEachEffect.
                    if (effects != 1 && name.equals("forEachEffect")
                            && (descriptor.equals("(Ljava/util/function/Consumer;F)V")
                            || descriptor.equals("(Ljava/util/function/Consumer;)V"))) {
                        throw new IllegalStateException("Native cloud effect list moved");
                    }
                }

                private void emitCandidateCheck() {
                    if (targetRef < 0 || effectList < 0) {
                        throw new IllegalStateException("Native cloud candidate layout changed");
                    }
                    super.visitVarInsn(Opcodes.ALOAD, 0);
                    super.visitVarInsn(Opcodes.ALOAD, targetRef);
                    invoke("noEligibleEffect", "(ZLjava/lang/Object;Ljava/lang/Object;)Z");
                    candidates++;
                }

                private void invoke(String name, String descriptor) {
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, name, descriptor, false);
                }

                @Override
                public void visitEnd() {
                    if (this.effects != 1 || this.candidates != 1 || this.events != 1 || this.acceptances != 1 || this.applies != 1) {
                        throw new IllegalStateException("Unexpected native cloud layout: "
                                + this.effects + "/" + this.candidates + "/" + this.events + "/" + this.acceptances + "/" + this.applies);
                    }
                    super.visitEnd();
                }
            };
        }
    }

    @Override
    public void close() {
        synchronized (this.activeLock) {
            if (this.closed) return;
            this.closed = true;
            route.compareAndSet(callbacks, null);
        }
        this.hook.close();
    }
}
