package com.dirges.kaleidoscope.runtime.effect;

import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import com.dirges.kaleidoscope.runtime.compat.ServerHookManager.HookSlot;
import com.dirges.kaleidoscope.runtime.hook.ServerCallbackRegistry;
import java.util.function.Function;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.persistence.PersistentDataType;
import static com.dirges.kaleidoscope.runtime.compat.ServerHookManager.adviceForSlot;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** The server counterpart of Cookery's PowderSnowBlock/LivingEntity mixins. */
final class PowderSnowPhysicsPatch implements AutoCloseable {
    static final NamespacedKey WALK = new NamespacedKey("kaleidoscope_addons", "tundra_walk");
    private final ServerHookManager.SlottedHook hook;

    PowderSnowPhysicsPatch() {
        String speedType;
        try {
            Class<?> snow = Class.forName("net.minecraft.world.level.block.PowderSnowBlock");
            boolean walkMethod = java.util.Arrays.stream(snow.getDeclaredMethods()).anyMatch(method -> method.getName().equals("canEntityWalkOnPowderSnow") && method.getParameterCount() == 1 && method.getReturnType() == boolean.class);
            if (!walkMethod) throw new IllegalStateException("Powder snow collision method is unavailable on this server");
            speedType = null;
            for (String name : new String[]{"net.minecraft.world.entity.Entity", "net.minecraft.world.entity.LivingEntity"}) {
                Class<?> type = Class.forName(name);
                if (java.util.Arrays.stream(type.getDeclaredMethods()).anyMatch(method -> method.getName().equals("getBlockSpeedFactor") && method.getParameterCount() == 0 && method.getReturnType() == float.class)) speedType = name;
            }
            if (speedType == null) throw new IllegalStateException("Block speed method is unavailable on this server");
        } catch (ClassNotFoundException error) { throw new IllegalStateException("Server snow implementation is unavailable", error); }
        Function<Object, LivingEntity> walker = raw -> {
            var bukkit = EntityProxy.INSTANCE.getBukkitEntity(raw);
            if (!(bukkit instanceof LivingEntity living) || !Bukkit.isOwnedByCurrentRegion(living)) return null;
            return living.getPersistentDataContainer().getOrDefault(WALK, PersistentDataType.BYTE, (byte) 0) == 1
                    ? living : null;
        };
        hook = ServerHookManager.installSlotted(EntityProxy.CLASS.getClassLoader(), "runtime:powder_snow",
                walker, named("net.minecraft.world.level.block.PowderSnowBlock").or(named(speedType)), 2, true, true,
                slot -> (builder, type, loader, module, domain) -> type.getName().endsWith("PowderSnowBlock")
                        ? builder.visit(adviceForSlot(WalkAdvice.class, slot).on(named("canEntityWalkOnPowderSnow")
                                .and(takesArguments(1)).and(returns(boolean.class))))
                        : builder.visit(adviceForSlot(SpeedAdvice.class, slot).on(named("getBlockSpeedFactor")
                                .and(takesArguments(0)).and(returns(float.class)))));
    }

    @Override public void close() { hook.close(); }

    public static final class WalkAdvice {
        @Advice.OnMethodExit(suppress = Throwable.class)
        @SuppressWarnings("unchecked")
        public static void exit(@Advice.Argument(0) Object entity, @Advice.Return(readOnly = false) boolean result,
                                @HookSlot int slot) {
            if (result) return;
            var walker = (Function<Object, LivingEntity>) ServerCallbackRegistry.getSlot(slot);
            result = walker != null && walker.apply(entity) != null;
        }
    }

    public static final class SpeedAdvice {
        @Advice.OnMethodExit(suppress = Throwable.class)
        @SuppressWarnings("unchecked")
        public static void exit(@Advice.This Object entity, @Advice.Return(readOnly = false) float result,
                                @HookSlot int slot) {
            var walker = (Function<Object, LivingEntity>) ServerCallbackRegistry.getSlot(slot);
            if (walker == null) return;
            LivingEntity living = walker.apply(entity);
            if (living == null || living instanceof Player) return;
            Material ground = living.getLocation().subtract(0, 0.5000001, 0).getBlock().getType();
            if (ground == Material.SNOW || ground == Material.SNOW_BLOCK || ground == Material.POWDER_SNOW || ground == Material.ICE
                    || ground == Material.PACKED_ICE || ground == Material.FROSTED_ICE || ground == Material.BLUE_ICE) {
                result = 1.1f + Math.max(1 - ground.getSlipperiness(), 0) * 0.5f;
            }
        }
    }
}
