package net.kaleidoscope.cookery.millstone;

import net.kaleidoscope.cookery.api.MillstoneAccess;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;

import java.util.Objects;

public record MillstoneAccessService(MillstoneAnimalPolicy policy) implements MillstoneAccess {
    @Override
    public boolean canPull(EntityType type) {
        return policy.allows(type);
    }

    @Override
    public Attachment attach(Entity target, EntityType type) {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("Millstone attach must run on the server thread");
        Objects.requireNonNull(target, "furniture");
        var furniture = CraftEngineFurniture.getLoadedFurnitureByMetaEntity(target);
        if (furniture == null) furniture = CraftEngineFurniture.getLoadedFurnitureByCollider(target);
        if (furniture == null || !(furniture.controller instanceof MillstoneController controller)) {
            return Attachment.NOT_A_LOADED_MILLSTONE;
        }
        return controller.attachAnimal(type, null);
    }
}
