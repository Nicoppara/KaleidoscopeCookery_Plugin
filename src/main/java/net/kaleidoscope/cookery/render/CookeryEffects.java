package net.kaleidoscope.cookery.render;

import net.kaleidoscope.cookery.wok.render.PacketBundles;
import net.kaleidoscope.cookery.wok.render.TrackedPlayers;
import net.momirealms.craftengine.bukkit.util.SoundUtils;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.util.Key;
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

public enum CookeryEffects {
    LID_OPEN("minecraft:block.iron_trapdoor.open", .42f, 1.2f, null, 0, 0, .46),
    LID_CLOSE("minecraft:block.iron_trapdoor.close", .48f, 1.12f, null, 0, 0, .46),
    WATER_IN("minecraft:item.bucket.empty", .60f, 1.08f, Particles.INSTANCE.splash(), 7, .13f, .42),
    LAVA_IN("minecraft:item.bucket.empty_lava", .62f, 1.10f, Particles.INSTANCE.lava(), 3, .08f, .43),
    WATER_OUT("minecraft:item.bucket.fill", .56f, 1.02f, null, 0, 0, .42),
    LAVA_OUT("minecraft:item.bucket.fill_lava", .56f, 1.02f, null, 0, 0, .42),
    FOOD_WATER("minecraft:entity.fish.swim", .67f, 1.32f, Particles.INSTANCE.splash(), 5, .08f, .44),
    FOOD_LAVA("minecraft:block.lava.pop", .44f, 1.24f, Particles.INSTANCE.lava(), 2, .07f, .44),
    SIMMER("kaleidoscopecookery:block.stockpot", .61f, 1.0f, Particles.INSTANCE.whiteSmoke(), 3, .12f, .60),
    READY("minecraft:block.brewing_stand.brew", .56f, 1.18f, Particles.INSTANCE.whiteSmoke(), 5, .12f, .58),
    SERVE("minecraft:item.bottle.fill", .62f, 1.02f, null, 0, 0, .43),
    WOK_FLICK("minecraft:block.lava.extinguish", .75f, 1.23f, Particles.INSTANCE.smoke(), 5, .14f, .38),
    BASIN_TAP("minecraft:block.lantern.break", .65f, .9f, null, 0, 0, .32),
    BASIN_REST("minecraft:block.decorated_pot.step", .60f, .78f, null, 0, 0, .20),
    BASIN_OIL_IN("minecraft:block.honey_block.break", .68f, .82f, null, 0, 0, .18),
    BASIN_OIL_OUT("minecraft:block.honey_block.break", .60f, 1.2f, null, 0, 0, .18),
    CHOP("minecraft:block.wood.hit", .68f, 1.24f, Particles.INSTANCE.crit(), 2, .035f, .24),
    WOK_LAND("minecraft:block.lantern.place", .50f, .88f, Particles.INSTANCE.smoke(), 2, .12f, .28);

    private final Object sound;
    private final Object particle;
    private final float volume;
    private final float pitch;
    private final int count;
    private final float spread;
    private final double height;

    CookeryEffects(String sound, float volume, float pitch, Object particle, int count, float spread, double height) {
        this.sound = SoundUtils.getOrCreateSoundHolder(Key.of(sound));
        this.particle = particle;
        this.volume = volume;
        this.pitch = pitch;
        this.count = count;
        this.spread = spread;
        this.height = height;
    }

    public void play(BlockEntity entity) {
        play(entity, 0, 0);
    }

    public void play(BlockEntity entity, double xOffset, double zOffset) {
        var players = TrackedPlayers.snapshotInRange(entity, TrackedPlayers.DEFAULT_ANIM_CHUNK_RADIUS);
        if (players.isEmpty()) {
            return;
        }
        List<Object> packets = new ArrayList<>(particle == null ? 1 : 2);
        append(entity, packets, xOffset, zOffset);
        Object packet = packets.size() == 1 ? packets.getFirst() : PacketBundles.of(packets);
        for (int i = 0; i < players.size(); i++) {
            players.get(i).sendPacket(packet, false);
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
