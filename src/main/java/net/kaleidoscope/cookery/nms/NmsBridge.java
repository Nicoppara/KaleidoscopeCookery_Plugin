package net.kaleidoscope.cookery.nms;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

public interface NmsBridge {
    Object litBlockStateProperty();

    Object bukkitEntity(Object nmsEntity);

    Object nmsHandle(Entity entity);

    java.nio.file.Path dataPacksDirectory();

    java.io.InputStream villagePool(String path) throws java.io.IOException;

    static java.io.InputStream villagePoolSource(Object server, Object id) throws java.io.IOException {
        // Server builds disagree about the concrete ResourceManager return type.
        try {
            Object manager = server.getClass().getMethod("getResourceManager").invoke(server);
            var stack = (java.util.List<?>) manager.getClass().getMethod("getResourceStack", id.getClass())
                    .invoke(manager, id);
            for (Object resource : stack.reversed()) {
                String source = (String) resource.getClass().getMethod("sourcePackId").invoke(resource);
                if (!source.equals("file/kaleidoscopecookery-kitchens")
                        && !source.equals("file/kaleidoscopecookery-kitchens.zip")) {
                    return (java.io.InputStream) resource.getClass().getMethod("open").invoke(resource);
                }
            }
            return null;
        } catch (ReflectiveOperationException failure) {
            throw new java.io.IOException("Cannot access server data packs", failure);
        }
    }

    boolean rainingAt(Object level, int x, int y, int z);

    void notifyComparators(Object level, int x, int y, int z);

    Object finishFood(Object singleItem, Player player);

    boolean isSpectatePacket(Object packet);

    boolean isPerformRespawnPacket(Object packet);

    default Player bukkitPlayer(Object nmsEntity) {
        Object bukkit = bukkitEntity(nmsEntity);
        return bukkit instanceof Player player ? player : null;
    }
}
