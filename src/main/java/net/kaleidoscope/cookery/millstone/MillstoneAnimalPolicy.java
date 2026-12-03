package net.kaleidoscope.cookery.millstone;

import net.kaleidoscope.cookery.config.MobLists;
import net.momirealms.craftengine.libraries.yaml.node.SectionNode;
import net.momirealms.craftengine.libraries.yaml.route.Route;
import org.bukkit.entity.EntityType;

import java.util.List;
import java.util.Set;

public record MillstoneAnimalPolicy(MobLists lists, Mode mode, boolean allowLead,
                                    boolean allowEgg, EntityType leadAnimal) {
    private static final Set<String> PREVIOUS_DEFAULT = Set.of("minecraft:donkey", "minecraft:mule", "minecraft:horse");

    public enum Mode { MOD, WHITELIST, BLACKLIST }

    public static boolean updateOldDefaults(SectionNode config) {
        if (config == null) return false;
        boolean removedNote = config.removeSubNode("integration-note") != null;
        var whitelist = config.getStringList(Route.from("whitelist"));
        if ("whitelist".equals(config.getValue(Route.from("mode"))) && whitelist.size() == PREVIOUS_DEFAULT.size()
                && PREVIOUS_DEFAULT.containsAll(whitelist) && config.getStringList(Route.from("blacklist")).isEmpty()) {
            config.setSubNode("mode", "mod");
            config.setSubNode("whitelist", List.of());
            config.setSubNode("blacklist", List.of("minecraft:player"));
            return true;
        }
        return removedNote;
    }

    public static MillstoneAnimalPolicy load(SectionNode config) {
        Mode mode = switch (config.getStringOrDefault("mod", Route.from("mode"))) {
            case "mod" -> Mode.MOD;
            case "whitelist" -> Mode.WHITELIST;
            case "blacklist" -> Mode.BLACKLIST;
            default -> throw new IllegalArgumentException("millstone-animals.mode must be mod, whitelist or blacklist");
        };
        String lead = config.getStringOrDefault("minecraft:donkey", Route.from("lead-animal"));
        EntityType leadAnimal = MobLists.type(lead);
        if (!MillstoneAnimal.supports(leadAnimal)) throw new IllegalArgumentException("Invalid millstone-animals.lead-animal: " + lead);
        return new MillstoneAnimalPolicy(MobLists.load(config), mode,
                config.getBooleanOrDefault(true, Route.from("allow-lead")),
                config.getBooleanOrDefault(true, Route.from("allow-spawn-egg")), leadAnimal);
    }

    boolean allows(EntityType type) {
        if (!MillstoneAnimal.supports(type) || lists.blacklist().contains(type)) return false;
        if (lists.whitelist().contains(type)) return true;
        return switch (mode) {
            case MOD -> MillstoneAnimal.of(type).height() >= 1;
            case BLACKLIST -> true;
            case WHITELIST -> false;
        };
    }
}
