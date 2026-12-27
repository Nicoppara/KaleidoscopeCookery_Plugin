package net.kaleidoscope.client;

import java.util.ArrayList;
import java.util.List;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.kaleidoscope.lib.api.client.FriendsDrinkPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.entity.EntityTypeTest;

/** Client-thread only. The self effect already travels on the normal timed HUD channel. */
public final class FriendsDrinkClient {
    private record Update(FriendsDrinkPacket snapshot) implements CustomPacketPayload {
        static final Type<Update> TYPE = new Type<>(Identifier.parse(FriendsDrinkPacket.CHANNEL));
        @Override public Type<Update> type() { return TYPE; }
    }

    private static final IntOpenHashSet affected = new IntOpenHashSet();
    private static final Int2ObjectOpenHashMap<Song> playing = new Int2ObjectOpenHashMap<>();
    private static final EntityTypeTest<Entity, LivingEntity> LIVING = EntityTypeTest.forClass(LivingEntity.class);
    private static final List<LivingEntity> nearby = new ArrayList<>();
    private static List<FriendsDrinkPacket.Target> sources = List.of();
    private static ClientLevel level;
    private static long tick;
    private static long received;

    private FriendsDrinkClient() {}

    static void register() {
        StreamCodec<RegistryFriendlyByteBuf, Update> codec = StreamCodec.of(
                (buf, packet) -> buf.writeBytes(packet.snapshot.encode()), buf -> {
                    if (buf.readableBytes() > FriendsDrinkPacket.LIMIT) throw new IllegalArgumentException("Drink payload too large");
                    var data = new byte[buf.readableBytes()];
                    buf.readBytes(data);
                    return new Update(FriendsDrinkPacket.decode(data));
                });
        PayloadTypeRegistry.clientboundPlay().register(Update.TYPE, codec);
        ClientPlayNetworking.registerGlobalReceiver(Update.TYPE, (update, context) -> {
            useLevel(context.client());
            sources = update.snapshot.targets();
            received = tick;
        });
    }

    private static void useLevel(Minecraft client) {
        if (level != client.level) {
            clear(client);
            level = client.level;
        }
    }

    static void clear(Minecraft client) {
        for (var song : playing.values()) song.end(client);
        playing.clear();
        sources = List.of();
        affected.clear();
        nearby.clear();
        level = null;
        tick = received = 0;
    }

    static void tick(Minecraft client, int self) {
        useLevel(client);
        if (level == null || client.player == null) return;
        tick++;
        long elapsed = tick - received;
        if (elapsed > FriendsDrinkPacket.INTERVAL * 3L) sources = List.of();
        if (sources.isEmpty() && self <= 0 && playing.isEmpty() && affected.isEmpty()) return;
        affected.clear();
        for (int i = 0; i < sources.size(); i++) {
            var target = sources.get(i);
            if (target.ticks() <= elapsed || !(level.getEntity(target.entityId()) instanceof LivingEntity entity)
                    || !entity.isAlive() || entity.distanceToSqr(client.player) > 4096) continue;
            dance(client, entity, target.ticks() - (int) elapsed);
        }
        if (self > 0 && client.player.isAlive()) dance(client, client.player, self);
        var iterator = playing.values().iterator();
        while (iterator.hasNext()) {
            var song = iterator.next();
            if (song.seen != tick) {
                song.end(client);
                iterator.remove();
            }
        }
    }

    private static void dance(Minecraft client, LivingEntity source, int duration) {
        affected.add(source.getId());
        // The typed query includes the source. The id set also handles overlapping ranges.
        try {
            level.getEntities(LIVING, source.getBoundingBox().inflate(16), entity -> true, nearby);
            for (int i = 0; i < nearby.size(); i++) affected.add(nearby.get(i).getId());
        } finally {
            nearby.clear();
        }
        int key = source.getId();
        var song = playing.get(key);
        if (song == null || song.source != source || song.isStopped() || duration > song.remaining + 1
                || tick - song.started >= 200 && !client.getSoundManager().isActive(song)) {
            if (song != null) song.end(client);
            song = new Song(source);
            playing.put(key, song);
            client.getSoundManager().play(song);
        }
        song.remaining = duration;
        song.seen = tick;
    }

    public static boolean affected(LivingEntity entity) {
        return !affected.isEmpty() && entity.level() == level && affected.contains(entity.getId());
    }

    private static final class Song extends AbstractTickableSoundInstance {
        private final LivingEntity source;
        private final long started = FriendsDrinkClient.tick;
        private long seen;
        private int remaining;

        Song(LivingEntity source) {
            super(SoundEvent.createVariableRangeEvent(Identifier.parse("kaleidoscope_world_liquor:music_disc_friends_drink")),
                    SoundSource.RECORDS, RandomSource.create());
            this.source = source;
            volume = 4;
            attenuation = Attenuation.LINEAR;
            tick();
        }
        @Override public void tick() {
            if (source.isRemoved() || !source.isAlive()) { stop(); return; }
            x = source.getX();
            y = source.getY();
            z = source.getZ();
        }
        void end(Minecraft client) {
            stop();
            client.getSoundManager().stop(this);
        }
    }
}
