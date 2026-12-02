package net.kaleidoscope.cookery.render;

import net.kaleidoscope.cookery.render.packet.PacketBundles;
import net.momirealms.craftengine.bukkit.util.KeyUtils;
import net.momirealms.craftengine.bukkit.util.SoundUtils;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.core.RegistryProxy;
import net.momirealms.craftengine.proxy.minecraft.core.registries.BuiltInRegistriesProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSoundPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.sounds.SoundSourceProxy;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.ConstructorInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.FieldGetter;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class CookeryEffect {
    private final Object sound;
    private final Object particle;
    private final float volume;
    private final float pitch;
    private final int count;
    private final float spread;
    private final double height;

    public CookeryEffect(String sound, float volume, float pitch, Object particle, int count, float spread, double height) {
        this.sound = soundHolder(Key.of(sound));
        this.particle = particle;
        this.volume = volume;
        this.pitch = pitch;
        this.count = count;
        this.spread = spread;
        this.height = height;
    }

    public static Object soundHolder(Key sound) {
        return RegistryProxy.INSTANCE.get$0(BuiltInRegistriesProxy.SOUND_EVENT, KeyUtils.toIdentifier(sound))
                .orElseGet(() -> SoundUtils.getOrCreateSoundHolder(sound));
    }

    public void play(BlockEntity entity) {
        play(entity, 0, 0);
    }

    public void play(BlockEntity entity, double xOffset, double zOffset) {
        Object packet = null;
        for (var player : TrackedPlayers.snapshot(entity)) {
            if (!TrackedPlayers.withinAnimationRange(entity, player)) continue;
            if (packet == null) {
                List<Object> packets = new ArrayList<>(particle == null ? 1 : 2);
                append(entity, packets, xOffset, zOffset);
                packet = packets.size() == 1 ? packets.getFirst() : PacketBundles.of(packets);
            }
            player.sendPacket(packet, false);
        }
    }

    public void append(BlockEntity entity, List<Object> packets, double xOffset, double zOffset) {
        var pos = entity.pos;
        double x = pos.x() + .5 + xOffset;
        double y = pos.y() + height;
        double z = pos.z() + .5 + zOffset;
        if (particle != null) {
            packets.add(NativeParticles.INSTANCE.create(particle, false, false, x, y, z, spread, .035f, spread, .025f, count));
        }
        packets.add(ClientboundSoundPacketProxy.INSTANCE.newInstance(sound, SoundSourceProxy.BLOCKS, x, y, z,
                volume, pitch, ThreadLocalRandom.current().nextLong()));
    }

    @ReflectionProxy(name = "net.minecraft.core.particles.ParticleTypes")
    public interface Particles {
        Particles INSTANCE = ASMProxyFactory.create(Particles.class);

        @FieldGetter(name = "SPLASH", isStatic = true)
        Object splash();

        @FieldGetter(name = "LAVA", isStatic = true)
        Object lava();

        @FieldGetter(name = "WHITE_SMOKE", isStatic = true)
        Object whiteSmoke();

        @FieldGetter(name = "SMOKE", isStatic = true)
        Object smoke();

        @FieldGetter(name = "CRIT", isStatic = true)
        Object crit();
    }

    @ReflectionProxy(name = "net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket")
    public interface NativeParticles {
        NativeParticles INSTANCE = ASMProxyFactory.create(NativeParticles.class);

        @ConstructorInvoker
        Object create(@Type(name = "net.minecraft.core.particles.ParticleOptions") Object options,
                      boolean overrideLimiter, boolean alwaysShow, double x, double y, double z,
                      float dx, float dy, float dz, float speed, int count);
    }
}
