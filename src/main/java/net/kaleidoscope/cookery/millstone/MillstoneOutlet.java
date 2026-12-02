package net.kaleidoscope.cookery.millstone;

import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.item.ItemEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import org.bukkit.event.entity.CreatureSpawnEvent;

final class MillstoneOutlet {
    private final Object level;
    private final double x, y, z, velocityX, velocityZ;

    MillstoneOutlet(WorldPosition center) {
        level = center.world().minecraftWorld();
        double radians = Math.toRadians(center.yRot());
        double facingX = -Math.sin(radians);
        double facingZ = Math.cos(radians);
        // 槽口外沿在磨心前 1.125 格，物品从边缘外一点弹出
        x = center.x + facingX * 1.16;
        y = center.y + .72;
        z = center.z + facingZ * 1.16;
        velocityX = facingX * .20;
        velocityZ = facingZ * .20;
    }

    boolean eject(Item stack) {
        var items = ItemEntityProxy.INSTANCE;
        Object entity = items.newInstance(level, x, y, z, stack.minecraftItem());
        items.setPickupDelay(entity, 10);
        EntityProxy.INSTANCE.setDeltaMovement(entity, velocityX, .10, velocityZ);
        return LevelWriterProxy.INSTANCE.addFreshEntity(level, entity, CreatureSpawnEvent.SpawnReason.CUSTOM);
    }
}
