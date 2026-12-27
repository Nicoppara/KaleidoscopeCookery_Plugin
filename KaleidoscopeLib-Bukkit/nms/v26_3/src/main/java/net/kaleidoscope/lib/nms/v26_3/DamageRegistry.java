package net.kaleidoscope.lib.nms.v26_3;

import static net.kaleidoscope.lib.nms.v26_3.NativeFields.*;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;
import java.util.*;
import it.unimi.dsi.fastutil.objects.*;
import net.kaleidoscope.lib.api.DamageTypeDefinition;
import net.kaleidoscope.lib.api.nativebridge.NativeBridge.PreparedMutation;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.world.damagesource.*;
import org.bukkit.craftbukkit.CraftRegistry;

/** Append-only snapshots: existing holders, numeric IDs, and tag sets are never edited. */
final class DamageRegistry {
    private static final Field BY_ID = field(MappedRegistry.class, "byId");
    private static final Field TO_ID = field(MappedRegistry.class, "toId");
    private static final Field BY_KEY = field(MappedRegistry.class, "byKey");
    private static final Field BY_LOCATION = field(MappedRegistry.class, "byLocation");
    private static final Field BY_VALUE = field(MappedRegistry.class, "byValue");
    private static final Field INFOS = field(MappedRegistry.class, "registrationInfos");
    private static final Field COMPONENTS = field(MappedRegistry.class, "componentLookup");
    private static final List<Field> FIELDS = List.of(BY_ID, TO_ID, BY_KEY, BY_LOCATION, BY_VALUE, INFOS, COMPONENTS);
    private final MappedRegistry<DamageType> registry;
    @SuppressWarnings("unchecked") DamageRegistry() {
        var bukkit = io.papermc.paper.registry.PaperRegistryAccess.instance().getRegistry(io.papermc.paper.registry.RegistryKey.DAMAGE_TYPE);
        registry = (MappedRegistry<DamageType>) read(field(CraftRegistry.class, "minecraftRegistry"), bukkit);
    }
    @SuppressWarnings("unchecked") PreparedMutation prepare(List<DamageTypeDefinition> definitions) {
        if (!Boolean.TRUE.equals(read(field(MappedRegistry.class, "frozen"), registry)))
            throw new IllegalStateException("Damage registry must be fully frozen before preparing additions");
        Map<Field, Object> before = new LinkedHashMap<>();
        FIELDS.forEach(f -> before.put(f, read(f, registry)));
        ObjectList<Holder.Reference<DamageType>> ids = new ObjectArrayList<>((ObjectList<Holder.Reference<DamageType>>) before.get(BY_ID));
        Reference2IntMap<DamageType> numeric = new Reference2IntOpenHashMap<>((Reference2IntMap<DamageType>) before.get(TO_ID));
        numeric.defaultReturnValue(-1);
        Map<ResourceKey<DamageType>, Holder.Reference<DamageType>> keys = new HashMap<>((Map<ResourceKey<DamageType>, Holder.Reference<DamageType>>) before.get(BY_KEY));
        Map<Identifier, Holder.Reference<DamageType>> locations = new HashMap<>((Map<Identifier, Holder.Reference<DamageType>>) before.get(BY_LOCATION));
        Map<DamageType, Holder.Reference<DamageType>> values = new IdentityHashMap<>((Map<DamageType, Holder.Reference<DamageType>>) before.get(BY_VALUE));
        Map<ResourceKey<DamageType>, RegistrationInfo> infos = new IdentityHashMap<>((Map<ResourceKey<DamageType>, RegistrationInfo>) before.get(INFOS));
        for (DamageTypeDefinition definition : definitions) {
            ResourceKey<DamageType> key = ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.parse(definition.key()));
            if (keys.containsKey(key) || locations.containsKey(key.identifier())) throw new IllegalArgumentException("Damage type already exists: " + definition.key());
            DamageType type = new DamageType(definition.messageId(), DamageScaling.valueOf(definition.scaling().name()), definition.exhaustion());
            Holder.Reference<DamageType> holder = Holder.Reference.createStandAlone(registry, key);
            write(field(Holder.Reference.class, "value"), holder, type);
            write(field(Holder.Reference.class, "tags"), holder, Set.of());
            holder.bindComponents(DataComponentMap.EMPTY);
            numeric.put(type, ids.size()); ids.add(holder); keys.put(key, holder); locations.put(key.identifier(), holder);
            values.put(type, holder); infos.put(key, RegistrationInfo.BUILT_IN);
        }
        Map<Field, Object> after = new LinkedHashMap<>();
        // Publish numeric/index lookups before discoverable named keys; only new entries are added.
        after.put(TO_ID, numeric); after.put(BY_VALUE, values); after.put(INFOS, infos); after.put(BY_ID, ids);
        after.put(COMPONENTS, new DataComponentLookup<>(ids)); after.put(BY_KEY, keys); after.put(BY_LOCATION, locations);
        return new PreparedMutation() {
            boolean touched;
            public void commit() {
                for (Field f : FIELDS) if (read(f, registry) != before.get(f)) throw new IllegalStateException("Damage registry changed while preparing module");
                touched = true;
                after.forEach((f, v) -> write(f, registry, v)); VarHandle.fullFence();
                clearBukkitCache();
            }
            public void rollback() {
                if (!touched) return;
                before.forEach((f, v) -> write(f, registry, v)); VarHandle.fullFence(); clearBukkitCache(); touched = false;
            }
        };
    }
    private void clearBukkitCache() {
        var bukkit = io.papermc.paper.registry.PaperRegistryAccess.instance().getRegistry(io.papermc.paper.registry.RegistryKey.DAMAGE_TYPE);
        ((Map<?, ?>) read(field(CraftRegistry.class, "cache"), bukkit)).clear();
    }
}
