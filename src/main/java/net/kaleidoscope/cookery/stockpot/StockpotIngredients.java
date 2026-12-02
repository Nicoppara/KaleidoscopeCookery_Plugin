package net.kaleidoscope.cookery.stockpot;

import net.kaleidoscope.cookery.recipe.CookingRecipe;
import net.kaleidoscope.cookery.render.IngredientTicker;
import net.kaleidoscope.cookery.render.TrackedPlayers;
import net.kaleidoscope.cookery.render.packet.ItemDisplayPackets;
import net.kaleidoscope.cookery.render.packet.ItemDisplaySet;
import net.kaleidoscope.cookery.render.packet.PacketBundles;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.WorldPosition;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;

final class StockpotIngredients implements BlockEntityElement {
    private static final int SLOTS = CookingRecipe.MAX_PORTIONS;
    private static final int FALL_TICKS = 4;
    private static final float DRY_OFFSET = StockpotSurface.BOTTOM + .07f - StockpotSurface.FILLED_HEIGHT;
    private static final float[] WAVE = new float[12];

    static {
        for (int i = 0; i < WAVE.length; i++) {
            WAVE[i] = (float) Math.sin(2 * Math.PI * i / WAVE.length);
        }
    }

    private record Pose(float x, float y, float z, Quaternionf rotation, float amplitude, int phase) {}
    private record Portion(Item item, Pose pose, Object resting, Object landing) {}

    private final Plugin plugin;
    private final IngredientTicker ticker;
    private final BlockEntity entity;
    private volatile ItemDisplaySet view;
    private final Portion[] portions = new Portion[SLOTS];
    private final Object[] spawn = new Object[SLOTS];
    private final BooleanSupplier floatPulse = this::floatIngredients;
    private final float fromX;
    private final float fromZ;
    private int wave;
    private int shown;
    private int pending;
    private int next;
    // 一格对应未来一个 tick，合并同一 tick 落下的食材反馈
    private int splashes;
    private boolean visible;
    private boolean wet;

    StockpotIngredients(Plugin plugin, IngredientTicker ticker, BlockEntity entity, Direction facing) {
        this.plugin = plugin;
        this.ticker = ticker;
        this.entity = entity;
        fromX = facing.stepX() * .32f;
        fromZ = facing.stepZ() * .32f;
    }

    void reveal(List<Item> ingredients) {
        visible = true;
        refresh(ingredients);
    }

    void conceal() {
        visible = false;
        ticker.stop(floatPulse);
        if (shown != 0) {
            view.clearThrough(shown);
            shown = 0;
            flush();
        }
        pending = next = splashes = 0;
    }

    void refresh(List<Item> ingredients) {
        int count = ingredients.size();
        for (int i = count; i < SLOTS; i++) {
            portions[i] = null;
        }
        if (!visible) {
            return;
        }
        boolean changed = false;
        for (int i = 0, end = Math.max(shown, count); i < end; i++) {
            Item item = i < count ? ingredients.get(i) : null;
            Portion current = portions[i];
            if (i < shown && item != null && current != null && current.item == item) {
                continue;
            }
            pending &= ~(1 << i);
            next &= ~(1 << i);
            if (item == null) {
                view.clear(i);
            } else {
                Portion entry = prepare(i, item);
                view.setPackets(i, spawn[i], resting(i, entry));
            }
            changed = true;
        }
        shown = count;
        if (shown == 0) {
            splashes = 0;
        }
        if (changed) {
            flush();
            syncMotion();
        }
    }

    void setWet(boolean wet) {
        if (this.wet == wet) {
            return;
        }
        this.wet = wet;
        pending = next = splashes = 0;
        if (shown == 0) {
            return;
        }
        int delay = wet ? StockpotSurface.SPAWN_DELAY : 0;
        for (int slot = 0; slot < shown; slot++) {
            Portion entry = portions[slot];
            Pose pose = entry.pose;
            Object delta = motion(slot, pose, height(pose), StockpotSurface.INTERPOLATION, delay);
            view.updateMetadata(slot, resting(slot, entry), delta);
        }
        flush();
        syncMotion();
    }

    private float height(Pose pose) {
        return wet ? pose.y : pose.y + DRY_OFFSET;
    }

    private Object resting(int slot, Portion entry) {
        Pose pose = entry.pose;
        return wet ? entry.resting : full(slot, entry.item, pose, pose.x, height(pose), pose.z);
    }

    void add(int slot, Item item) {
        Portion entry = prepare(slot, item);
        Pose pose = entry.pose;
        view.setPackets(slot, spawn[slot], full(slot, item, pose, pose.x + fromX, pose.y + .40f, pose.z + fromZ));
        pending |= 1 << slot;
        shown = slot + 1;
        flush();
        syncMotion();
    }

    boolean active() {
        return (pending | next | splashes) != 0;
    }

    boolean advance() {
        boolean splash = (splashes & 1) != 0;
        splashes >>>= 1;
        int due = next;
        next = pending;
        pending = 0;
        if (due != 0) {
            for (int bits = due; bits != 0; bits &= bits - 1) {
                int slot = Integer.numberOfTrailingZeros(bits);
                Portion entry = portions[slot];
                view.updateMetadata(slot, entry.resting, entry.landing);
            }
            splashes |= 1 << (FALL_TICKS - 1);
            flush();
        }
        return splash;
    }

    private Portion prepare(int slot, Item item) {
        if (view == null) {
            view = new ItemDisplaySet(entity, SLOTS);
        }
        Portion existing = portions[slot];
        if (existing != null && existing.item == item) {
            return existing;
        }
        if (spawn[slot] == null) {
            var pos = entity.pos;
            var anchor = new WorldPosition(null, pos.x() + .5, pos.y() + StockpotSurface.FILLED_HEIGHT, pos.z() + .5);
            spawn[slot] = ItemDisplayPackets.at(anchor).spawn(view.id(slot), view.uuid(slot));
        }
        Pose pose = samplePose(slot);
        Object resting = full(slot, item, pose, pose.x, pose.y, pose.z);
        Object landing = motion(slot, pose, pose.y, FALL_TICKS, 0);
        Portion entry = new Portion(item, pose, resting, landing);
        portions[slot] = entry;
        return entry;
    }

    private Pose samplePose(int slot) {
        var random = ThreadLocalRandom.current();
        float x = 0;
        float z = 0;
        float spaced = -1;
        // 在锅口内采样并优先留出间距，避免九份食材集中在一处
        for (int attempt = 0; attempt < 8; attempt++) {
            double angle = random.nextDouble(2 * Math.PI);
            double radius = .225 * Math.sqrt(random.nextDouble());
            float ox = (float) (Math.cos(angle) * radius);
            float oz = (float) (Math.sin(angle) * radius);
            float nearest = Float.POSITIVE_INFINITY;
            for (int i = 0; i < slot; i++) {
                Portion previous = portions[i];
                if (previous != null) {
                    float dx = ox - previous.pose.x;
                    float dz = oz - previous.pose.z;
                    nearest = Math.min(nearest, dx * dx + dz * dz);
                }
            }
            if (nearest > spaced) {
                spaced = nearest;
                x = ox;
                z = oz;
            }
            if (nearest >= .0121f) {
                break;
            }
        }
        float depth = (slot & 1) == 0 ? random.nextFloat(-.028f, -.014f) : random.nextFloat(-.008f, .019f);
        float tilt = random.nextFloat(18, 30) * (random.nextBoolean() ? 1 : -1);
        var rotation = new Quaternionf().rotateY(random.nextFloat((float) (2 * Math.PI)))
                .rotateX((float) Math.toRadians(-90 + tilt));
        return new Pose(x, depth, z, rotation, random.nextFloat(.014f, .024f), random.nextInt(WAVE.length));
    }

    private Object full(int slot, Item item, Pose pose, float x, float y, float z) {
        return ItemDisplayPackets.builder().item(item).itemTransform((byte) 8).scale(.39f)
                .leftRotation(pose.rotation).translation(x, y, z).meta(view.id(slot));
    }

    private Object motion(int slot, Pose pose, float y, int ticks, int delay) {
        return ItemDisplayPackets.builder().translation(pose.x, y, pose.z)
                .interpolation(ticks, delay).meta(view.id(slot));
    }

    private void syncTrackingMotion() {
        if (Bukkit.isPrimaryThread()) {
            syncMotion();
        } else if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, this::syncMotion);
        }
    }

    private void syncMotion() {
        if (wet && shown != 0 && view.hasViewers()) {
            ticker.start(floatPulse);
        } else {
            ticker.stop(floatPulse);
        }
    }

    private boolean floatIngredients() {
        if (!visible || !wet || shown == 0 || !view.hasViewers()) {
            return false;
        }
        if (active()) {
            return true;
        }
        var players = TrackedPlayers.snapshotInRange(entity, TrackedPlayers.DEFAULT_ANIM_CHUNK_RADIUS);
        int first = 0;
        while (first < players.size() && !view.hasViewer(players.get(first))) {
            first++;
        }
        if (first == players.size()) {
            return true;
        }
        wave = (wave + 1) % WAVE.length;
        List<Object> packets = new ArrayList<>(shown);
        for (int slot = 0; slot < shown; slot++) {
            Pose pose = portions[slot].pose;
            float y = pose.y + pose.amplitude * WAVE[(wave + pose.phase) % WAVE.length];
            packets.add(motion(slot, pose, y, IngredientTicker.PERIOD_TICKS, 0));
        }
        Object packet = packets.size() == 1 ? packets.getFirst() : PacketBundles.of(packets);
        for (int i = first; i < players.size(); i++) {
            Player player = players.get(i);
            if (view.hasViewer(player)) {
                player.sendPacket(packet, false);
            }
        }
        return true;
    }

    private void flush() {
        TrackedPlayers.forEach(entity, view::update);
    }

    @Override
    public void show(Player player) {
        update(player);
    }

    @Override
    public void update(Player player) {
        var current = view;
        if (current != null) {
            boolean first = !current.hasViewers();
            current.update(player);
            if (first && current.hasViewers()) {
                syncTrackingMotion();
            }
        }
    }

    @Override
    public void hide(Player player) {
        var current = view;
        if (current != null && current.hasViewer(player)) {
            current.hide(player);
            if (!current.hasViewers()) {
                syncTrackingMotion();
            }
        }
    }
}
