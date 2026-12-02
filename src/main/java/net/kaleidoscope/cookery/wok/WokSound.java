package net.kaleidoscope.cookery.wok;

import net.kaleidoscope.cookery.render.CookeryEffect;
import net.kaleidoscope.cookery.render.TrackedPlayers;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSoundPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.sounds.SoundSourceProxy;

import java.util.concurrent.ThreadLocalRandom;

enum WokSound {
    STIR("block.lava.extinguish"),
    ITEM("block.lantern.place");

    private static final double HEAR_DISTANCE_SQUARED = 16 * 16;
    private final Object holder;

    WokSound(String path) {
        holder = CookeryEffect.soundHolder(Key.of("minecraft", path));
    }

    void play(BlockEntity entity) {
        var pos = entity.pos;
        double x = pos.x() + .5, y = pos.y() + .5, z = pos.z() + .5;
        Object packet = null;
        for (var player : TrackedPlayers.snapshot(entity)) {
            double dx = player.x() - x, dy = player.y() - y, dz = player.z() - z;
            if (dx * dx + dy * dy + dz * dz >= HEAR_DISTANCE_SQUARED) continue;
            if (packet == null) {
                packet = ClientboundSoundPacketProxy.INSTANCE.newInstance(holder, SoundSourceProxy.BLOCKS,
                        x, y, z, 1f, 1f, ThreadLocalRandom.current().nextLong());
            }
            player.sendPacket(packet, false);
        }
    }
}
