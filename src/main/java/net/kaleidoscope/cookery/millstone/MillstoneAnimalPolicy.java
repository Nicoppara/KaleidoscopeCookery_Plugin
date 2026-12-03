package net.kaleidoscope.cookery.millstone;

import net.kaleidoscope.cookery.config.MobLists;
import net.momirealms.craftengine.libraries.yaml.node.SectionNode;
import net.momirealms.craftengine.libraries.yaml.route.Route;
import org.bukkit.entity.EntityType;

public record MillstoneAnimalPolicy(MobLists lists, boolean onlyListed, boolean allowLead,
                                    boolean allowEgg, EntityType leadAnimal) {
    public static MillstoneAnimalPolicy load(SectionNode config) {
        boolean onlyListed = switch (config.getStringOrDefault("whitelist", Route.from("mode"))) {
            case "whitelist" -> true;
            case "blacklist" -> false;
            default -> throw new IllegalArgumentException("millstone-animals.mode must be whitelist or blacklist");
        };
        String lead = config.getStringOrDefault("minecraft:donkey", Route.from("lead-animal"));
        EntityType leadAnimal = MobLists.type(lead);
        if (!MillstoneAnimal.supports(leadAnimal)) throw new IllegalArgumentException("Invalid millstone-animals.lead-animal: " + lead);
        return new MillstoneAnimalPolicy(MobLists.load(config), onlyListed,
                config.getBooleanOrDefault(true, Route.from("allow-lead")),
                config.getBooleanOrDefault(true, Route.from("allow-spawn-egg")), leadAnimal);
    }

    boolean allows(EntityType type) {
        return MillstoneAnimal.supports(type) && !lists.blacklist().contains(type)
                && (!onlyListed || lists.whitelist().contains(type));
    }
}
