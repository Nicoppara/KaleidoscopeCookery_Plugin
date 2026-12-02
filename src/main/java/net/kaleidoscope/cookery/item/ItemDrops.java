package net.kaleidoscope.cookery.item;

import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.item.ItemEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemStackProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;

import org.bukkit.event.entity.CreatureSpawnEvent;

import java.util.concurrent.ThreadLocalRandom;

public final class ItemDrops {
    private static final double ITEM_HALF_HEIGHT = EntityTypeProxy.INSTANCE.getHeight(EntityTypesProxy.ITEM) * .5;

    private ItemDrops() {}

    public static void spawn(Object world, double x, double y, double z, Item item) {
        spawnStack(world, x, y, z, ItemStackProxy.INSTANCE.copy(item.minecraftItem()));
    }

    // 只接收调用方已经从容器中移出或新建的栈
    public static void spawnOwned(Object world, double x, double y, double z, Item item) {
        spawnStack(world, x, y, z, item.minecraftItem());
    }

    private static void spawnStack(Object world, double x, double y, double z, Object stack) {
        var random = ThreadLocalRandom.current();
        var entities = ItemEntityProxy.INSTANCE;
        // 保留自然掉落的散布、初速度、拾取延迟和 Paper 的生成事件
        Object entity = entities.newInstance(world, x + random.nextDouble(-.25, .25),
                y + random.nextDouble(-.25, .25) - ITEM_HALF_HEIGHT, z + random.nextDouble(-.25, .25),
                stack);
        entities.setDefaultPickUpDelay(entity);
        LevelWriterProxy.INSTANCE.addFreshEntity(world, entity, CreatureSpawnEvent.SpawnReason.CUSTOM);
    }
}
