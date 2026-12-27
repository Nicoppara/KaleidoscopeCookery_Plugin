package com.dirges.kaleidoscope.worldliquor.platform;

import com.dirges.kaleidoscope.worldliquor.rewards.WorldLiquorLootBridge;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.LivingEntityProxy;
import org.bukkit.entity.LivingEntity;

/**
 * Multi-version (1.21.1-26.4.1) NMS bridge for World Liquor LuckLoot.
 * Reads LootContextParams fields reflectively once so bytecode carries zero static
 * ContextKey (1.21.2+) vs LootContextParam (1.21.1) field-descriptor coupling.
 */
public final class WorldLiquorLootCompat implements WorldLiquorLootBridge {
    // Bind each key to its getter once. No version-specific parameter descriptors
    // escape into the public bridge or the hot loop.
    private record Source(MethodHandle read, boolean fishingOwner) {
        LivingEntity resolve(Object context) {
            try {
                Object value = read.invokeExact(context);
                if (fishingOwner && value instanceof FishingHook hook) value = hook.getPlayerOwner();
                if (!(value instanceof net.minecraft.world.entity.LivingEntity)) return null;
                return (LivingEntity) EntityProxy.INSTANCE.getBukkitEntity(value);
            } catch (RuntimeException | Error failure) {
                throw failure;
            } catch (Throwable failure) {
                throw new IllegalStateException("Cannot read loot source", failure);
            }
        }
    }

    private static final class Access {
        static final Source[] ORDER = sources();
        static final MethodHandle VISITED = visitedGetter();

        private static Source[] sources() {
            try {
                var params = LootContextParams.class;
                var keyType = params.getField("THIS_ENTITY").getType();
                MethodHandle getter = optionalGetter(keyType);
                String[] keys = {"LAST_DAMAGE_PLAYER", "ATTACKING_ENTITY", "DIRECT_ATTACKING_ENTITY", "THIS_ENTITY"};
                Source[] readers = new Source[keys.length];
                for (int i = 0; i < keys.length; i++) {
                    Object key = params.getField(keys[i]).get(null);
                    var bound = MethodHandles.insertArguments(getter, 1, key);
                    readers[i] = new Source(bound.asType(MethodType.methodType(Object.class, Object.class)),
                            keys[i].equals("THIS_ENTITY"));
                }
                return readers;
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Cannot bind loot source keys", error);
            }
        }

        private static MethodHandle optionalGetter(Class<?> keyType) throws ReflectiveOperationException {
            var lookup = MethodHandles.publicLookup();
            for (String name : new String[]{"getOptional", "getOptionalParameter", "getParamOrNull"}) {
                try {
                    return lookup.unreflect(LootContext.class.getMethod(name, keyType));
                } catch (NoSuchMethodException absent) {
                    // Different names on older server versions.
                }
            }
            throw new NoSuchMethodException("Optional loot getter for " + keyType);
        }

        private static MethodHandle visitedGetter() {
            try {
                var lookup = MethodHandles.privateLookupIn(LootContext.class, MethodHandles.lookup());
                return lookup.unreflectGetter(LootContext.class.getDeclaredField("visitedElements"))
                        .asType(MethodType.methodType(Set.class, Object.class));
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Cannot bind loot recursion guard", error);
            }
        }
    }

    public WorldLiquorLootCompat() { }

    @Override
    public Object lootContextRandom(Object nmsContext) {
        return ((LootContext) nmsContext).getRandom();
    }

    @Override
    public float nextRandomFloat(Object nmsRandom) {
        return ((RandomSource) nmsRandom).nextFloat();
    }

    @Override
    @SuppressWarnings("unchecked")
    public Set<Object> visitedElements(Object nmsContext) {
        try {
            return (Set<Object>) Access.VISITED.invokeExact(nmsContext);
        } catch (RuntimeException | Error error) {
            throw error;
        } catch (Throwable error) {
            throw new IllegalStateException(error);
        }
    }

    @Override
    public void rollVanillaRaw(Object nmsTable, Object nmsContext, Consumer<Object> consumer) {
        LootContext ctx = (LootContext) nmsContext;
        ServerLevel level = ctx.getLevel();
        Consumer<ItemStack> sink = consumer::accept;
        ((LootTable) nmsTable).getRandomItemsRaw(ctx, LootTable.createStackSplitter(level, sink));
    }

    @Override
    public LivingEntity findVanillaHolder(Object nmsContext, ToIntFunction<LivingEntity> amplifierLookup) {
        for (Source source : Access.ORDER) {
            LivingEntity candidate = source.resolve(nmsContext);
            if (candidate != null && amplifierLookup.applyAsInt(candidate) >= 0) return candidate;
        }
        return null;
    }

    @Override
    public Object unwrapFishingOwner(Object nativeEntity) {
        return nativeEntity instanceof FishingHook hook ? hook.getPlayerOwner() : nativeEntity;
    }

    @Override
    public Object lastHurtByPlayer(Object nativeEntity) {
        if (!(nativeEntity instanceof net.minecraft.world.entity.LivingEntity)) {
            return null;
        }
        return VersionHelper.isOrAbove1_21_5
                ? LivingEntityProxy.INSTANCE.getLastHurtByPlayer(nativeEntity)
                : LivingEntityProxy.INSTANCE.getLastHurtByPlayerField(nativeEntity);
    }

    @Override
    public boolean isLivingEntity(Object nativeEntity) {
        return nativeEntity instanceof net.minecraft.world.entity.LivingEntity;
    }
}
