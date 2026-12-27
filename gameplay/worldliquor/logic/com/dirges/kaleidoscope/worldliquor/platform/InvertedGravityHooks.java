package com.dirges.kaleidoscope.worldliquor.platform;

import com.dirges.kaleidoscope.worldliquor.consumption.GravityHookSession;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;
import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.asm.AsmVisitorWrapper;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.ClassFileLocator;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.bytecode.assign.Assigner;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.ClassReader;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.ClassVisitor;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.ClassWriter;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.MethodVisitor;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.Opcodes;
import org.bukkit.World;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArgument;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/**
 * Multi-version (1.21.1-26.3) ByteBuddy/ASM weaver for Reverse Gravity, routed through
 * {@link ServerHookManager} with {@code Player} fast-guards on all advices.
 */
public final class InvertedGravityHooks {
    private static final String ENTITY = "net.minecraft.world.entity.Entity";
    private static final String LIVING = "net.minecraft.world.entity.LivingEntity";
    private static final String CONNECTION = "net.minecraft.server.network.ServerGamePacketListenerImpl";
    private static final String BRIDGE = "com.dirges.kaleidoscope.worldliquor.platform.ReverseGravityBridge";
    private static final String PLAYER_INTERNAL = "net/minecraft/server/level/ServerPlayer";

    private InvertedGravityHooks() { }

    static Object reverseGravityEye(Object original, double offset) {
        Vec3 eye = (Vec3) original;
        return Double.isFinite(eye.y) && Double.isFinite(offset) ? new Vec3(eye.x, eye.y + offset, eye.z) : original;
    }

    static double[] entityDeltaMovement(Object actor) {
        Vec3 motion = ((net.minecraft.world.entity.Entity) actor).getDeltaMovement();
        return new double[] { motion.x, motion.y, motion.z };
    }

    static void setEntityOnGround(Object actor, boolean onGround) {
        ((net.minecraft.world.entity.Entity) actor).setOnGround(onGround);
    }

    static boolean worldHasCollision(World world, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        AABB shifted = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        CollisionGetter level = (CollisionGetter) BukkitAdaptor.adapt(world).minecraftWorld();
        return !level.noCollision(shifted);
    }

    @SuppressWarnings("unchecked")
    static GravityHookSession install(ClassLoader pluginLoader, BiFunction<Object, Object, Object> handler) {
        Class<?> fallDistanceType;
        boolean usePositionChangeMethod;
        ConcurrentMap<UUID, BiFunction<Object, Object, Object>> handlers;
        AtomicBoolean installed;
        AtomicBoolean activeFlag;
        try {
            if (net.minecraft.world.entity.Entity.class.getDeclaredField("uuid").getType() != UUID.class) {
                throw new IllegalStateException("Reverse gravity Entity.uuid field changed");
            }
            Method fallDouble = optionalDeclaredMethod(net.minecraft.world.entity.LivingEntity.class, "calculateFallDamage", double.class, float.class);
            Method fallFloat = fallDouble != null ? null : optionalDeclaredMethod(net.minecraft.world.entity.LivingEntity.class, "calculateFallDamage", float.class, float.class);
            Method fallMethod = fallDouble != null ? fallDouble : fallFloat;
            if (fallMethod == null || fallMethod.getReturnType() != int.class) {
                throw new IllegalStateException("Reverse gravity calculateFallDamage signature changed");
            }
            fallDistanceType = fallDouble != null ? double.class : float.class;

            Method posChange = optionalDeclaredMethod(ServerGamePacketListenerImpl.class, "handlePlayerPositionChange",
                    double.class, double.class, double.class, float.class, float.class, boolean.class, boolean.class);
            if (posChange != null && posChange.getReturnType() == void.class) {
                usePositionChangeMethod = true;
            } else {
                Class<?> movePacket = Class.forName("net.minecraft.network.protocol.game.ServerboundMovePlayerPacket");
                Method movePlayer = optionalDeclaredMethod(ServerGamePacketListenerImpl.class, "handleMovePlayer", movePacket);
                if (movePlayer == null || movePlayer.getReturnType() != void.class) {
                    throw new IllegalStateException("Reverse gravity movement classification signature changed");
                }
                usePositionChangeMethod = false;
            }

            ClassLoader serverLoader = net.minecraft.world.entity.Entity.class.getClassLoader();
            Class<?> bridge = ServerHookManager.injectClass(serverLoader, ReverseGravityBridge.class);
            handlers = (ConcurrentMap<UUID, BiFunction<Object, Object, Object>>) bridge.getField("handlers").get(null);
            installed = (AtomicBoolean) bridge.getField("installed").get(null);
            activeFlag = (AtomicBoolean) bridge.getField("active").get(null);
            if (!handlers.isEmpty()) {
                throw new IllegalStateException("Reverse gravity callbacks are already active");
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot bind reverse gravity", error);
        }

        if (!installed.compareAndSet(false, true)) {
            throw new IllegalStateException("Reverse gravity transformer is already installed");
        }
        activeFlag.set(false);
        Class<?> fallArg0 = fallDistanceType;
        boolean hookPosChange = usePositionChangeMethod;
        ServerHookManager.InstalledHook hook;
        try {
            boolean jumpUsesMathMax = jumpFromGroundUsesMathMax();
            hook = ServerHookManager.retransform(
                    "world-liquor-reverse-gravity",
                    Set.of(ENTITY, LIVING, CONNECTION),
                    (builder, type, loader, module, domain) -> visitor(builder, type.getName(), fallArg0, hookPosChange, jumpUsesMathMax));
        } catch (Throwable failure) {
            installed.set(false);
            throw failure;
        }
        return new GravitySession(handlers, handler, activeFlag, installed, hook);
    }

    private record GravitySession(ConcurrentMap<UUID, BiFunction<Object, Object, Object>> handlers,
                                  BiFunction<Object, Object, Object> handler, AtomicBoolean activeFlag,
                                  AtomicBoolean installed, ServerHookManager.InstalledHook hook,
                                  AtomicBoolean closed) implements GravityHookSession {
        GravitySession(ConcurrentMap<UUID, BiFunction<Object, Object, Object>> handlers,
                       BiFunction<Object, Object, Object> handler, AtomicBoolean activeFlag,
                       AtomicBoolean installed, ServerHookManager.InstalledHook hook) {
            this(handlers, handler, activeFlag, installed, hook, new AtomicBoolean());
        }

        @Override
        public void active(UUID id, boolean value) {
            synchronized (handlers) {
                if (closed.get()) return;
                if (value) {
                    boolean first = handlers.isEmpty();
                    if (handlers.putIfAbsent(id, handler) == null && first) activeFlag.set(true);
                } else if (handlers.remove(id, handler) && handlers.isEmpty()) {
                        }
            }
        }

        private void clearOwned() {
            if (handlers.isEmpty()) return;
            handlers.entrySet().removeIf(entry -> entry.getValue() == handler);
            if (handlers.isEmpty()) activeFlag.set(false);
        }

        @Override
        public void disableAll() {
            synchronized (handlers) {
                if (!closed.get()) clearOwned();
            }
        }

        @Override
        public boolean ready() {
            return !closed.get();
        }

        @Override
        public void close() {
            synchronized (handlers) {
                if (!closed.compareAndSet(false, true)) return;
                clearOwned();
            }
            try {
                hook.close();
            } finally {
                installed.set(false);
            }
        }
    }

    private static boolean jumpFromGroundUsesMathMax() {
        boolean[] found = new boolean[1];
        byte[] bytecode = ClassFileLocator.ForClassLoader.read(net.minecraft.world.entity.LivingEntity.class);
        new ClassReader(bytecode).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                if (!"jumpFromGround".equals(name) || !"()V".equals(descriptor)) {
                    return null;
                }
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String callName, String callDesc, boolean itf) {
                        if (opcode == Opcodes.INVOKESTATIC && "java/lang/Math".equals(owner)
                                && "max".equals(callName) && "(DD)D".equals(callDesc)) {
                            found[0] = true;
                        }
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return found[0];
    }

    private static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder, String target,
                                                  Class<?> fallDistanceType, boolean usePositionChangeMethod,
                                                  boolean jumpUsesMathMax) {
        if (target.equals(ENTITY)) {
            return builder.visit(Advice.to(EyeAdvice.class).on(named("getEyePosition").and(takesArguments(float.class))));
        }
        if (target.equals(CONNECTION)) {
            return floatingClassifier(builder, usePositionChangeMethod);
        }
        return builder.visit(Advice.to(TickAdvice.class).on(named("tick").and(takesArguments(0))))
                .visit(Advice.to(TravelAdvice.class).on(named("travel").and(takesArguments(1))
                        .and(takesArgument(0, named("net.minecraft.world.phys.Vec3")))))
                .visit(Advice.to(FallAdvice.class).on(named("calculateFallDamage").and(takesArguments(fallDistanceType, float.class))))
                .visit(new AsmVisitorWrapper.ForDeclaredMethods().method(named("jumpFromGround").and(takesArguments(0)),
                        (type, method, visitor, context, pool, writer, reader) -> new MethodVisitor(Opcodes.ASM9, visitor) {
                            private int calls;
                            private boolean afterJumpPowerLoad;

                            private void emitJumpHook() {
                                this.calls++;
                                // Leave native jump checks, sprint impulse limits and synchronization flags in place.
                                super.visitVarInsn(Opcodes.ALOAD, 0);
                                super.visitFieldInsn(Opcodes.GETFIELD, ENTITY.replace('.', '/'), "uuid", "Ljava/util/UUID;");
                                super.visitInsn(Opcodes.DUP_X2);
                                super.visitInsn(Opcodes.POP);
                                super.visitVarInsn(Opcodes.ALOAD, 0);
                                super.visitInsn(Opcodes.DUP_X2);
                                super.visitInsn(Opcodes.POP);
                                super.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE.replace('.', '/'),
                                        "jump", "(Ljava/util/UUID;Ljava/lang/Object;D)D", false);
                            }

                            @Override
                            public void visitVarInsn(int opcode, int varIndex) {
                                super.visitVarInsn(opcode, varIndex);
                                this.afterJumpPowerLoad = !jumpUsesMathMax && opcode == Opcodes.FLOAD && varIndex == 1;
                            }

                            @Override
                            public void visitInsn(int opcode) {
                                super.visitInsn(opcode);
                                if (this.afterJumpPowerLoad && opcode == Opcodes.F2D) {
                                    this.afterJumpPowerLoad = false;
                                    emitJumpHook();
                                } else {
                                    this.afterJumpPowerLoad = false;
                                }
                            }

                            @Override
                            public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean itf) {
                                this.afterJumpPowerLoad = false;
                                super.visitMethodInsn(opcode, owner, name, descriptor, itf);
                                if (jumpUsesMathMax && opcode == Opcodes.INVOKESTATIC && owner.equals("java/lang/Math")
                                        && name.equals("max") && descriptor.equals("(DD)D")) {
                                    emitJumpHook();
                                }
                            }

                            @Override
                            public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
                                this.afterJumpPowerLoad = false;
                                super.visitFieldInsn(opcode, owner, name, descriptor);
                            }

                            @Override
                            public void visitLdcInsn(Object value) {
                                this.afterJumpPowerLoad = false;
                                super.visitLdcInsn(value);
                            }

                            @Override
                            public void visitJumpInsn(int opcode, net.momirealms.craftengine.libraries.bytebuddy.jar.asm.Label label) {
                                this.afterJumpPowerLoad = false;
                                super.visitJumpInsn(opcode, label);
                            }

                            @Override
                            public void visitEnd() {
                                if (this.calls != 1) {
                                    throw new IllegalStateException("Native jump maximum changed: " + this.calls);
                                }
                                super.visitEnd();
                            }
                        }).writerFlags(ClassWriter.COMPUTE_MAXS));
    }

    private static DynamicType.Builder<?> floatingClassifier(DynamicType.Builder<?> builder, boolean usePositionChangeMethod) {
        final String owner = CONNECTION.replace('.', '/');
        final String bridge = BRIDGE.replace('.', '/');
        var matcher = usePositionChangeMethod
                ? named("handlePlayerPositionChange").and(takesArguments(
                        double.class, double.class, double.class, float.class, float.class, boolean.class, boolean.class))
                : named("handleMovePlayer").and(takesArguments(1));
        return builder.visit(new AsmVisitorWrapper.ForDeclaredMethods().method(matcher,
                (type, method, visitor, context, pool, writer, reader) -> new MethodVisitor(Opcodes.ASM9, visitor) {
                    private int thresholds;
                    private int support;

                    @Override
                    public void visitLdcInsn(Object value) {
                        if (Double.valueOf(-.03125D).equals(value)) {
                            thresholds++;
                            actorAndId();
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, bridge,
                                    "nativeY", "(DLjava/lang/Object;Ljava/util/UUID;)D", false);
                        }
                        super.visitLdcInsn(value);
                    }

                    @Override
                    public void visitMethodInsn(int op, String callOwner, String name, String descriptor, boolean itf) {
                        super.visitMethodInsn(op, callOwner, name, descriptor, itf);
                        if (op == Opcodes.INVOKEVIRTUAL && callOwner.equals(owner)
                                && name.equals("noBlocksAround") && descriptor.equals("(Lnet/minecraft/world/entity/Entity;)Z")) {
                            support++;
                            actorAndId();
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, bridge,
                                    "unsupported", "(ZLjava/lang/Object;Ljava/util/UUID;)Z", false);
                        }
                    }

                    private void actorAndId() {
                        super.visitVarInsn(Opcodes.ALOAD, 0);
                        super.visitFieldInsn(Opcodes.GETFIELD, owner, "player", "L" + PLAYER_INTERNAL + ";");
                        super.visitInsn(Opcodes.DUP);
                        super.visitMethodInsn(Opcodes.INVOKEVIRTUAL, PLAYER_INTERNAL, "getUUID", "()Ljava/util/UUID;", false);
                    }

                    @Override
                    public void visitEnd() {
                        if (thresholds != 1 || support != 1) {
                            throw new IllegalStateException("Native floating classifier changed: " + thresholds + ", " + support);
                        }
                        super.visitEnd();
                    }
                }).writerFlags(ClassWriter.COMPUTE_MAXS));
    }

    public static final class TickAdvice {
        @Advice.OnMethodEnter
        public static void enter(@Advice.This Object actor, @Advice.FieldValue("uuid") UUID id) {
            if (ReverseGravityBridge.active.get() && actor instanceof net.minecraft.world.entity.player.Player) {
                ReverseGravityBridge.run(id, actor, "head");
            }
        }

        @Advice.OnMethodExit
        public static void exit(@Advice.This Object actor, @Advice.FieldValue("uuid") UUID id) {
            if (ReverseGravityBridge.active.get() && actor instanceof net.minecraft.world.entity.player.Player) {
                ReverseGravityBridge.run(id, actor, "tail");
            }
        }
    }

    public static final class TravelAdvice {
        @Advice.OnMethodExit
        public static void exit(@Advice.This Object actor, @Advice.FieldValue("uuid") UUID id) {
            if (ReverseGravityBridge.active.get() && actor instanceof net.minecraft.world.entity.player.Player) {
                ReverseGravityBridge.run(id, actor, "travel");
            }
        }
    }

    public static final class FallAdvice {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        public static boolean enter(@Advice.This Object actor, @Advice.FieldValue("uuid") UUID id) {
            return ReverseGravityBridge.active.get()
                    && actor instanceof net.minecraft.world.entity.player.Player
                    && ReverseGravityBridge.run(id, actor, "fall");
        }

        @Advice.OnMethodExit
        public static void exit(@Advice.Enter boolean active, @Advice.Return(readOnly = false) int damage) {
            if (active) {
                damage = 0;
            }
        }
    }

    public static final class EyeAdvice {
        @Advice.OnMethodExit
        public static void exit(@Advice.This Object actor,
                                @Advice.FieldValue("uuid") UUID id,
                                @Advice.Return(readOnly = false, typing = Assigner.Typing.DYNAMIC) Object eye) {
            if (ReverseGravityBridge.active.get() && actor instanceof net.minecraft.world.entity.player.Player) {
                eye = ReverseGravityBridge.eye(id, actor, eye);
            }
        }
    }

    private static Method optionalDeclaredMethod(Class<?> owner, String name, Class<?>... args) {
        try {
            return owner.getDeclaredMethod(name, args);
        } catch (NoSuchMethodException missing) {
            return null;
        }
    }
}
