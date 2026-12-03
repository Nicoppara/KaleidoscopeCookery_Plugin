package net.kaleidoscope.cookery.millstone;

import net.kaleidoscope.cookery.api.MillstoneAccess.Worker;
import net.kaleidoscope.cookery.api.MillstoneMobResolver;
import net.kaleidoscope.cookery.config.MobLists;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.LivingEntity;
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
import java.util.List;
import java.util.Map;

record MillstoneAnimal(Worker worker, Object entityType, int ticksPerTurn, boolean canCarryChest,
                       double halfWidth, double height, List<?> initialMetadata) {
    private static final Map<EntityType, MillstoneAnimal> PROFILES = new EnumMap<>(EntityType.class);
    private static final Map<EntityType, MillstoneAnimal> BABIES = new EnumMap<>(EntityType.class);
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

    static Worker load(String saved, boolean baby) {
        EntityType type = MobLists.type(saved.toLowerCase(Locale.ROOT));
        return supports(type) ? new Worker(type, baby) : null;
    }

    static Worker resolve(LivingEntity carrier) {
        for (var registration : Bukkit.getServicesManager().getRegistrations(MillstoneMobResolver.class)) {
            var supplied = registration.getProvider().resolve(carrier);
            if (supplied != null) return supplied;
        }
        // 组合实体的身份交给拥有它的插件，避免把载体的年龄当成外观的年龄
        if (carrier.isInsideVehicle() || !carrier.getPassengers().isEmpty()) return null;
        return new Worker(carrier.getType(), carrier instanceof Ageable ageable && !ageable.isAdult());
    }

    static MillstoneAnimal of(Worker worker, Location location) {
        return worker.baby() ? BABIES.computeIfAbsent(worker.type(), type -> babyProfile(type, location)) : of(worker.type());
    }

    private static MillstoneAnimal babyProfile(EntityType type, Location location) {
        var adult = of(type);
        var worker = new Worker(type, true);
        if (!Ageable.class.isAssignableFrom(type.getEntityClass())) {
            return new MillstoneAnimal(worker, adult.entityType(), adult.ticksPerTurn() / 2, false,
                    adult.halfWidth(), adult.height(), List.of());
        }
        // 仅从未加入世界的实体取得幼体显示数据，不参与年龄判定
        var preview = (Ageable) location.getWorld().createEntity(location, type.getEntityClass());
        Object handle = CraftEntityProxy.INSTANCE.getEntity(preview);
        Object data = EntityProxy.INSTANCE.getEntityData(handle);
        Metadata.INSTANCE.packDirty(data);
        preview.setBaby();
        var changed = Metadata.INSTANCE.packDirty(data);
        return new MillstoneAnimal(worker, adult.entityType(), adult.ticksPerTurn() / 2, false,
                preview.getWidth() * .5, preview.getHeight(), changed == null ? List.of() : List.copyOf(changed));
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
        return new MillstoneAnimal(new Worker(type, false), entityType, ticks * 2, type == EntityType.DONKEY || type == EntityType.MULE,
                Dimensions.INSTANCE.width(entityType) * .5, Dimensions.INSTANCE.height(entityType), List.of());
    }

    @ReflectionProxy(name = "net.minecraft.network.syncher.SynchedEntityData")
    public interface Metadata {
        Metadata INSTANCE = ASMProxyFactory.create(Metadata.class);

        @MethodInvoker(name = "packDirty")
        List<?> packDirty(Object data);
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
