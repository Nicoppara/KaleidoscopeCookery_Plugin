package com.dirges.kaleidoscope.runtime.item.compat;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.bytecode.assign.Assigner;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/**
 * Multi-version (1.21.1-26.3) native ByteBuddy hooks & collision helpers for boot walker enchantments,
 * gated by {@link ServerCallbackRegistry#activeMask} for ~0.5ns idle fast path.
 */
public final class WalkerCompat implements AutoCloseable {
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.PARAMETER)
    public @interface HookSlot { }

    private static final MethodHandle COLLIDE = bindCollide();

    private final int slot;
    private final ClassLoader serverLoader;
    private final BiFunction<Object, Object, Object> callback;
    private final ServerHookManager.InstalledHook hook;
    private boolean active;
    private boolean closed;

    private static MethodHandle bindCollide() {
        try {
            Method nativeCollide = Entity.class.getDeclaredMethod("collideWithShapes", Vec3.class, AABB.class, List.class);
            nativeCollide.setAccessible(true);
            return MethodHandles.lookup().unreflect(nativeCollide);
        } catch (ReflectiveOperationException error) {
            throw new ExceptionInInitializerError(error);
        }
    }

    public WalkerCompat(String hookKey, boolean lava, BiFunction<Object, Object, Object> callback) {
        this.slot = lava ? ServerCallbackRegistry.SLOT_WALKER_LAVA : ServerCallbackRegistry.SLOT_WALKER_VOID;
        this.callback = callback;
        try {
            Entity.class.getDeclaredMethod("collide", Vec3.class);
            net.minecraft.world.entity.LivingEntity.class.getDeclaredMethod(lava ? "tick" : "jumpFromGround");
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Native walker hook signatures changed", error);
        }
        this.serverLoader = Entity.class.getClassLoader();
        ServerHookManager.ensureRegistryInjected(this.serverLoader);
        Set<String> targets = Set.of("net.minecraft.world.entity.Entity", "net.minecraft.world.entity.LivingEntity");
        int boundSlot = this.slot;
        this.hook = ServerHookManager.retransform(
                "Native walker",
                targets,
                (builder, type, loader, module, domain) -> {
                    if (type.getName().endsWith(".Entity")) {
                        return builder.visit(Advice.withCustomMapping().bind(HookSlot.class, boundSlot)
                                .to(Collision.class).on(named("collide").and(takesArguments(1))));
                    }
                    if (lava) {
                        return builder.visit(Advice.withCustomMapping().bind(HookSlot.class, boundSlot)
                                .to(Tick.class).on(named("tick").and(takesArguments(0))));
                    }
                    return builder.visit(Advice.withCustomMapping().bind(HookSlot.class, boundSlot)
                            .to(Jump.class).on(named("jumpFromGround").and(takesArguments(0))));
                });
    }

    public synchronized void setActive(boolean active) {
        if (this.closed || this.active == active) {
            return;
        }
        this.active = active;
        if (active) {
            ServerHookManager.bindSlot(this.serverLoader, this.slot, this.callback);
        } else {
            ServerHookManager.unbindSlot(this.serverLoader, this.slot, this.callback);
        }
    }

    public static UUID entityUuid(Object nativeActor) {
        return ((Entity) nativeActor).getUUID();
    }

    public static double movementY(Object vec3) {
        return ((Vec3) vec3).y;
    }

    public static Object withY(Object vec3, double y) {
        Vec3 movement = (Vec3) vec3;
        return new Vec3(movement.x, y, movement.z);
    }

    public static void setOnGround(Object nativeActor, boolean onGround) {
        ((Entity) nativeActor).setOnGround(onGround);
    }

    public static Object collideWithBlock(Object nativeActor, Object vec3, int bx, int by, int bz) {
        try {
            Entity entity = (Entity) nativeActor;
            VoxelShape cube = Shapes.block().move(bx, by, bz);
            return COLLIDE.invoke((Vec3) vec3, entity.getBoundingBox(), List.of(cube));
        } catch (Throwable error) {
            throw new IllegalStateException("Cannot compute walker block collision", error);
        }
    }

    @Override
    public synchronized void close() {
        if (this.closed) {
            return;
        }
        this.closed = true;
        this.active = false;
        ServerHookManager.unbindSlot(this.serverLoader, this.slot, this.callback);
        this.hook.close();
    }

    public static final class Collision {
        @Advice.OnMethodExit
        @SuppressWarnings({"rawtypes", "unchecked"})
        public static void exit(@Advice.This Object actor, @HookSlot int slot,
                                @Advice.Return(readOnly = false, typing = Assigner.Typing.DYNAMIC) Object result) {
            if ((ServerCallbackRegistry.activeMask & (1L << slot)) == 0L) {
                return;
            }
            Object callback = ServerCallbackRegistry.getSlot(slot);
            if (callback instanceof BiFunction function) {
                Object changed = function.apply(actor, result);
                if (changed != null) {
                    result = changed;
                }
            }
        }
    }

    public static final class Tick {
        @Advice.OnMethodExit
        @SuppressWarnings({"rawtypes", "unchecked"})
        public static void exit(@Advice.This Object actor, @HookSlot int slot) {
            if ((ServerCallbackRegistry.activeMask & (1L << slot)) == 0L) {
                return;
            }
            Object callback = ServerCallbackRegistry.getSlot(slot);
            if (callback instanceof BiFunction function) {
                function.apply(actor, "tick");
            }
        }
    }

    public static final class Jump {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        @SuppressWarnings({"rawtypes", "unchecked"})
        public static boolean enter(@Advice.This Object actor, @HookSlot int slot) {
            if ((ServerCallbackRegistry.activeMask & (1L << slot)) == 0L) {
                return false;
            }
            Object callback = ServerCallbackRegistry.getSlot(slot);
            if (callback instanceof BiFunction function) {
                return Boolean.TRUE.equals(function.apply(actor, "jump"));
            }
            return false;
        }
    }
}
