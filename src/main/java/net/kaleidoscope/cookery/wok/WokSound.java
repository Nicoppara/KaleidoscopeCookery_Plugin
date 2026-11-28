package net.kaleidoscope.cookery.wok;

import net.momirealms.craftengine.bukkit.util.SoundUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.proxy.minecraft.sounds.SoundSourceProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

enum WokSound {
    STIR("block.lava.extinguish"),
    ITEM("block.lantern.place");

    private final Object holder;

    WokSound(String path) {
        holder = SoundUtils.getOrCreateSoundHolder(Key.of("minecraft", path));
    }

    void play(Object level, BlockPos pos) {
        LevelSound.INSTANCE.play(level, null, pos.x() + .5, pos.y() + .5, pos.z() + .5,
                holder, SoundSourceProxy.BLOCKS, 1f, 1f);
    }

    @ReflectionProxy(name = "net.minecraft.world.level.Level")
    public interface LevelSound {
        LevelSound INSTANCE = ASMProxyFactory.create(LevelSound.class);

        @MethodInvoker(name = "playSound")
        void play(Object level, @Type(name = "net.minecraft.world.entity.Entity") Object excluded, double x, double y, double z,
                  @Type(name = "net.minecraft.core.Holder") Object sound,
                  @Type(name = "net.minecraft.sounds.SoundSource") Object category,
                  float volume, float pitch);
    }
}
