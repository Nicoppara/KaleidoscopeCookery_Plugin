package net.kaleidoscope.cookery.millstone;

import net.kaleidoscope.cookery.render.CookeryEffect;
import net.momirealms.craftengine.bukkit.util.SoundUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSoundPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.sounds.SoundSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemStackTemplateProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.ConstructorInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

final class MillstoneEffects {
    static final int DUST_INTERVAL = 6;
    private static final int SOUND_INTERVAL = 24;
    static final Object LOAD = sound("minecraft:block.stone.hit");
    static final Object FINISH = sound("minecraft:block.stone.break");
    private static final Object GRIND = sound("minecraft:block.grindstone.use");

    private MillstoneEffects() {}

    private static Object sound(String id) {
        return SoundUtils.getOrCreateSoundHolder(Key.of(id));
    }

    static Object soundPacket(WorldPosition center, Object sound, float pitch) {
        return ClientboundSoundPacketProxy.INSTANCE.newInstance(sound, SoundSourceProxy.BLOCKS,
                center.x, center.y + .9, center.z, .55f, pitch, ThreadLocalRandom.current().nextLong());
    }

    static void appendGrinding(List<Object> packets, WorldPosition center, MillstoneTrack.Pose pose,
                               MillstoneBatches.Batch batch, int frames) {
        if (batch.particle == null) batch.particle = itemParticle(batch.sample);
        // 尘屑从磨石下方的接触面散出
        double x = center.x - .54 * Math.cos(pose.angle());
        double z = center.z + .54 * Math.sin(pose.angle());
        double y = center.y + .93 + .54 * Math.tan(pose.tilt());
        packets.add(CookeryEffect.NativeParticles.INSTANCE.create(batch.particle, false, false,
                x, y, z, .10f, .035f, .10f, .04f, 5));
        if (frames == DUST_INTERVAL || frames % SOUND_INTERVAL == 0) {
            packets.add(soundPacket(center, GRIND, ThreadLocalRandom.current().nextFloat(.79f, .91f)));
        }
    }

    private static Object itemParticle(Item item) {
        return ItemParticle.INSTANCE.create(ParticleTypes.INSTANCE.item(), ItemStackTemplateProxy.INSTANCE.fromNonEmptyStack(item.minecraftItem()));
    }

    @ReflectionProxy(name = "net.minecraft.core.particles.ParticleTypes")
    public interface ParticleTypes {
        ParticleTypes INSTANCE = ASMProxyFactory.create(ParticleTypes.class);

        @FieldGetter(name = "ITEM", isStatic = true)
        Object item();
    }

    @ReflectionProxy(name = "net.minecraft.core.particles.ItemParticleOption")
    public interface ItemParticle {
        ItemParticle INSTANCE = ASMProxyFactory.create(ItemParticle.class);

        @ConstructorInvoker
        Object create(@Type(name = "net.minecraft.core.particles.ParticleType") Object type,
                      @Type(name = "net.minecraft.world.item.ItemStackTemplate") Object template);
    }
}
