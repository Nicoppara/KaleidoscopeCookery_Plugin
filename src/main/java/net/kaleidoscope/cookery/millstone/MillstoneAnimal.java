package net.kaleidoscope.cookery.millstone;

import net.kaleidoscope.cookery.config.MobLists;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.core.HolderProxy;
import net.momirealms.craftengine.proxy.minecraft.core.RegistryProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.BuiltInRegistriesProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

record MillstoneAnimal(EntityType type, Object entityType, int ticksPerTurn, boolean canCarryChest,
                       double halfWidth, double height) {
    private static final Map<EntityType, MillstoneAnimal> PROFILES = new EnumMap<>(EntityType.class);
    private static final Map<Key, EntityType> EGGS = eggs();

    static boolean supports(EntityType type) {
        return type != null && type != EntityType.ENDER_DRAGON && type.getEntityClass() != null
                && Mob.class.isAssignableFrom(type.getEntityClass());
    }

    static EntityType forEgg(Key key) {
        return key == null ? null : EGGS.get(key);
    }

    private static Map<Key, EntityType> eggs() {
        var types = new HashMap<Key, EntityType>();
        for (EntityType type : EntityType.values()) {
            if (type.isAlive()) types.put(Key.of(type.key().asString() + "_spawn_egg"), type);
        }
        return Map.copyOf(types);
    }

    static MillstoneAnimal load(String saved) {
        EntityType type = MobLists.type(saved.toLowerCase(Locale.ROOT));
        return supports(type) ? of(type) : null;
    }

    static MillstoneAnimal of(EntityType type) {
        return PROFILES.computeIfAbsent(type, MillstoneAnimal::profile);
    }

    private static MillstoneAnimal profile(EntityType type) {
        Object nativeType = RegistryProxy.INSTANCE.get$0(BuiltInRegistriesProxy.ENTITY_TYPE,
                KeyUtils.toIdentifier(Key.of(type.key().asString()))).orElseThrow();
        // Registry.get 返回 Holder，取其实体类型一次并复用
        Object entityType = HolderProxy.INSTANCE.value(nativeType);
        int ticks = switch (type) {
            case MULE -> 100;
            case DONKEY -> 120;
            case HORSE -> 240;
            default -> 160;
        };
        return new MillstoneAnimal(type, entityType, ticks, type == EntityType.DONKEY || type == EntityType.MULE,
                Dimensions.INSTANCE.width(entityType) * .5, Dimensions.INSTANCE.height(entityType));
    }

    @ReflectionProxy(name = "net.minecraft.world.entity.EntityType")
    public interface Dimensions {
        Dimensions INSTANCE = ASMProxyFactory.create(Dimensions.class);

        @MethodInvoker(name = "getWidth")
        float width(Object type);

        @MethodInvoker(name = "getHeight")
        float height(Object type);
    }
}
