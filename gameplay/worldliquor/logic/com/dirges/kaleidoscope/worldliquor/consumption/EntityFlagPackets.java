package com.dirges.kaleidoscope.worldliquor.consumption;

import com.dirges.kaleidoscope.worldliquor.platform.WorldLiquorEffectBridge;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.network.syncher.SynchedEntityDataProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSetEntityDataPacketProxy;
import org.bukkit.entity.Entity;
import java.util.*;

final class EntityFlagPackets {
    private static final SynchedEntityDataProxy.DataValueProxy DATA = SynchedEntityDataProxy.DataValueProxy.INSTANCE;
    private static final ClientboundSetEntityDataPacketProxy PACKETS = ClientboundSetEntityDataPacketProxy.INSTANCE;
    private static final Object FLAGS = WorldLiquorEffectBridge.INSTANCE.sharedFlagsAccessor();
    static final int FLAGS_ID = DATA.getId(value((byte) 0));

    private EntityFlagPackets() {}

    static byte flags(Entity entity) {
        var handle = CraftEntityProxy.INSTANCE.getEntity(entity);
        var data = EntityProxy.INSTANCE.getEntityData(handle);
        return SynchedEntityDataProxy.INSTANCE.get(data, FLAGS);
    }

    static boolean enemy(Entity entity) {
        return WorldLiquorEffectBridge.INSTANCE.isEnemy(entity);
    }

    static Object value(byte mask) {
        return DATA.create(FLAGS, mask);
    }

    static Object packet(int id, byte mask) {
        return PACKETS.newInstance(id, List.of(value(mask)));
    }

    static Object replace(Object packet, List<?> entries, int index, byte mask) {
        var serializer = DATA.getSerializer(entries.get(index));
        Object updated = DATA.newInstance(FLAGS_ID, serializer, mask);
        int id = PACKETS.getId(packet);
        if (entries.size() == 1) return PACKETS.newInstance(id, List.of(updated));
        var copy = new ArrayList<Object>(entries);
        copy.set(index, updated);
        return PACKETS.newInstance(id, copy);
    }
}
