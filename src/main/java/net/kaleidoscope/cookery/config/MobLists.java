package net.kaleidoscope.cookery.config;

import net.momirealms.craftengine.libraries.yaml.node.SectionNode;
import net.momirealms.craftengine.libraries.yaml.route.Route;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.entity.EntityType;

import java.util.EnumSet;
import java.util.Set;

public record MobLists(Set<EntityType> whitelist, Set<EntityType> blacklist) {
    public static MobLists load(SectionNode config) {
        return new MobLists(read(config, "whitelist"), read(config, "blacklist"));
    }

    public static EntityType type(String id) {
        NamespacedKey key = NamespacedKey.fromString(id);
        return key == null ? null : Registry.ENTITY_TYPE.get(key);
    }

    private static Set<EntityType> read(SectionNode config, String key) {
        var result = EnumSet.noneOf(EntityType.class);
        for (String id : config.getStringList(Route.from(key))) {
            EntityType type = type(id);
            if (type == null || !type.isAlive()) {
                throw new IllegalArgumentException(config.route().add(key) + " contains an unknown living entity: " + id);
            }
            result.add(type);
        }
        return Set.copyOf(result);
    }
}
