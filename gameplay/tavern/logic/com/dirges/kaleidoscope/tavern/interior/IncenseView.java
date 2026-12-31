package com.dirges.kaleidoscope.tavern.interior;

import com.dirges.kaleidoscope.runtime.compat.CraftEnginePackets;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiPredicate;
import net.momirealms.craftengine.bukkit.entity.data.DisplayData.TextDisplayData;
import net.momirealms.craftengine.bukkit.util.ComponentUtils;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.core.entity.display.Billboard;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.libraries.adventure.text.Component;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.*;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import org.joml.Vector3f;

/** Packet-only displays owned by one viewer. No world entities or per-particle tasks. */
final class IncenseView {
    private static final int LIMIT = 24;
    private static final Object[] GLYPHS = glyphs();
    private final Player viewer;
    private final List<Sprite> sprites = new ArrayList<>();
    private final List<Object> packets = new ArrayList<>();
    private int emitted;

    IncenseView(Player viewer) { this.viewer = viewer; }

    private static Object[] glyphs() {
        var font = net.momirealms.craftengine.libraries.adventure.key.Key.key("kaleidoscope_tavern:incense");
        Object[] values = new Object[19];
        for (int i = 0; i < values.length; i++)
            values[i] = ComponentUtils.adventureToMinecraft(Component.text(Character.toString(0xe100 + i)).font(font));
        return values;
    }

    boolean empty() { return sprites.isEmpty(); }
    boolean full() { return sprites.size() >= LIMIT || emitted >= 8; }
    void useBudget() { emitted++; }

    void spawn(BlockPos pos, Object source, IncenseSprite style, boolean ambient, double x, double y, double z) {
        if (full()) return;
        emitted++;
        var sprite = new Sprite(pos, source, style, ambient);
        sprites.add(sprite);
        packets.add(ClientboundAddEntityPacketProxy.INSTANCE.newInstance(sprite.id, UUID.randomUUID(), x, y, z,
                0, 0, EntityTypesProxy.TEXT_DISPLAY, 0, Vec3Proxy.ZERO, 0));
        packets.add(sprite.metadata());
    }

    void advance(int x, int y, int z, BiPredicate<BlockPos, Object> valid) {
        emitted = 0;
        if (sprites.isEmpty()) return;
        var removed = new IntArrayList();
        for (var it = sprites.iterator(); it.hasNext();) {
            var sprite = it.next();
            var pos = sprite.pos;
            if (++sprite.age >= sprite.life || Math.abs(x-pos.x()) > 32 || Math.abs(y-pos.y()) > 32
                    || Math.abs(z-pos.z()) > 32 || !valid.test(pos, sprite.source)) {
                removed.add(sprite.id);
                it.remove();
            } else if (sprite.age % 5 == 0) packets.add(sprite.metadata());
        }
        if (!removed.isEmpty()) packets.add(ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(removed));
    }

    void flush() {
        if (!packets.isEmpty()) {
            CraftEnginePackets.sendAll(viewer, List.copyOf(packets));
            packets.clear();
        }
    }

    synchronized void clear() {
        if (sprites.isEmpty()) return;
        var ids = new IntArrayList();
        for (var sprite : sprites) ids.add(sprite.id);
        sprites.clear();
        CraftEnginePackets.send(viewer, ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(ids));
    }

    private static final class Sprite {
        final int id = EntityUtils.ENTITY_COUNTER.incrementAndGet();
        final BlockPos pos;
        final Object source;
        final IncenseSprite style;
        final boolean ambient;
        final int life, seed;
        final float drift;
        int age;

        Sprite(BlockPos pos, Object source, IncenseSprite style, boolean ambient) {
            this.pos = pos;
            this.source = source;
            this.style = style;
            this.ambient = ambient;
            var random = ThreadLocalRandom.current();
            life = ambient ? random.nextInt(8, 15) * 5 : 25;
            seed = random.nextInt(128);
            drift = (random.nextFloat() - .5f) * (ambient ? .06f : .014f);
        }

        Object metadata() {
            var data = new ArrayList<Object>();
            boolean flying = ambient && (style == IncenseSprite.BUTTERFLY || style == IncenseSprite.FIREFLY);
            if (age == 0) {
                TextDisplayData.BackgroundColor.addEntityData(0, data);
                TextDisplayData.BillboardConstraints.addEntityData(Billboard.CENTER.id(), data);
                TextDisplayData.Scale.addEntityData(new Vector3f(ambient ? .85f : .46f), data);
                TextDisplayData.TransformationInterpolationDuration.addEntityData(5, data);
                if (style == IncenseSprite.FIREFLY) TextDisplayData.BrightnessOverride.addEntityData(0xf000f0, data);
            }
            if (age == 0 || ambient && style == IncenseSprite.BUTTERFLY)
                TextDisplayData.Text.addEntityData(GLYPHS[ambient ? style.frame(seed, age) : style.small], data);
            TextDisplayData.TextOpacity.addEntityData((byte) style.opacity(age, life, ambient), data);
            float wave = (float) (Math.sin(seed + age * .13) - Math.sin(seed));
            float y = flying ? wave * .24f : age * (ambient ? -.035f : .028f);
            TextDisplayData.Translation.addEntityData(new Vector3f(age * drift, y, wave * (ambient ? .22f : .04f)), data);
            TextDisplayData.TransformationInterpolationDelay.addEntityData(0, data);
            return ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(id, data);
        }
    }
}
