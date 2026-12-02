package net.kaleidoscope.cookery.wok;

import net.kaleidoscope.cookery.recipe.CookingRecipe;

import net.kaleidoscope.cookery.wok.render.ItemDisplayPackets;
import net.kaleidoscope.cookery.wok.render.ItemDisplaySet;
import net.kaleidoscope.cookery.wok.render.PacketBundles;
import net.kaleidoscope.cookery.wok.render.TrackedPlayers;
import net.momirealms.craftengine.bukkit.entity.data.DisplayData;
import net.momirealms.craftengine.bukkit.util.ComponentUtils;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.plugin.config.Config;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.collision.AABB;
import net.momirealms.craftengine.libraries.adventure.text.Component;
import net.momirealms.craftengine.libraries.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.libraries.adventure.text.format.TextColor;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSetEntityDataPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypesProxy;
import net.momirealms.craftengine.libraries.yaml.node.SectionNode;
import net.momirealms.craftengine.libraries.yaml.route.Route;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.scheduler.BukkitTask;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;

public final class IngredientHints implements net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement {
    private static final int LIGHT = (15 << 4) | (15 << 20);
    private static final int COMPLETE_LIGHT = (7 << 4) | (7 << 20);
    private static final int COLUMNS = 3;
    private static final byte TEXT_SEE_THROUGH = 2;

    record Style(double height, double spacing, float itemScale, float textScale, String font, int fadeTicks) {
        static Style load(SectionNode config) {
            return new Style(config.getDoubleOrDefault(.6, Route.from("pot", "hints", "height")),
                    config.getDoubleOrDefault(.28, Route.from("pot", "hints", "spacing")),
                    (float) config.getDoubleOrDefault(.27, Route.from("pot", "hints", "item-scale")),
                    (float) config.getDoubleOrDefault(.30, Route.from("pot", "hints", "quantity-scale")),
                    config.getStringOrDefault("minecraft:default", Route.from("pot", "hints", "font")),
                    Math.max(1, config.getIntOrDefault(4, Route.from("pot", "hints", "fade-ticks"))));
        }
    }

    record Labels(Object[] ordinary, Object complete) {}
    private record IconFrame(Key key, Item item, Object full, Object delta) {}

    private static final class IconCycle {
        final int index;
        final List<IconFrame> frames;
        int phase;

        IconCycle(int index, List<IconFrame> frames) {
            this.index = index;
            this.frames = frames;
        }
    }

    private final CookeryPlugin plugin;
    private final RecipeStation pot;
    private final HintAudience audience;
    private final HintFocus focus;
    private final Style style;
    private final Labels labels;
    private final IngredientRotation ticker;
    private final BooleanSupplier rotationPulse = this::rotateIcons;
    private ItemDisplaySet display;
    private CookingRecipe shown;
    private Key[] keys = new Key[0];
    private Item[] icons = new Item[0];
    private int[] missing = new int[0];
    private List<IconCycle> cycles = List.of();
    private Quaternionf rotation;
    private World activeWorld;
    private BukkitTask fadeTask;
    private List<Object> zero;
    private List<Object> grow;
    private List<Object> shrink;
    private boolean enterAnimation;
    private final Set<Player> growing = new HashSet<>();

    IngredientHints(CookeryPlugin plugin, RecipeStation pot, HintAudience audience, HintFocus focus, Style style, Labels labels, IngredientRotation ticker) {
        this.plugin = plugin;
        this.pot = pot;
        this.audience = audience;
        this.focus = focus;
        this.style = style;
        this.labels = labels;
        this.ticker = ticker;
    }

    static Labels labels(Style style) {
        Object[] ordinary = new Object[CookingRecipe.MAX_PORTIONS + 1];
        var font = net.momirealms.craftengine.libraries.adventure.key.Key.key(style.font());
        for (int i = 1; i < ordinary.length; i++) {
            String number = Integer.toString(i);
            ordinary[i] = ComponentUtils.adventureToMinecraft(Component.text(number, NamedTextColor.WHITE).font(font));
        }
        var complete = Component.text("0", TextColor.color(0x999999)).font(font);
        return new Labels(ordinary, ComponentUtils.adventureToMinecraft(complete));
    }

    World world() { return activeWorld; }
    BlockPos blockPos() { return pot.blockEntity().pos; }
    int chunkX() { return pot.blockEntity().pos.x() >> 4; }
    int chunkZ() { return pot.blockEntity().pos.z() >> 4; }

    private void registerIfLoaded() {
        if (activeWorld == null && pot.blockEntity().world != null) {
            activeWorld = (World) pot.blockEntity().world.world().platformWorld();
            if (focus == null) {
                audience.add(this);
            } else {
                focus.add(this);
            }
        }
    }

    private void unregister() {
        if (activeWorld != null) {
            if (focus == null) {
                audience.remove(this);
            } else {
                focus.remove(this);
            }
            activeWorld = null;
        }
    }

    private boolean near(Player player) {
        return HintAudience.adjacent(chunkX(), chunkZ(), ((int) Math.floor(player.x())) >> 4,
                ((int) Math.floor(player.z())) >> 4);
    }

    void enter(Player player) {
        if (shown != null && display != null && !display.hasViewer(player)) {
            var chunk = pot.blockEntity().world.getChunkAtIfLoaded(chunkX(), chunkZ());
            if (chunk != null && chunk.getTrackedBy().contains(player)) {
                display.show(player);
                syncRotation();
            }
        }
    }

    public boolean refresh() {
        CookingRecipe wanted = pot.hintRecipe();
        if (wanted == shown) {
            if (shown == null) {
                return false;
            }
            registerIfLoaded();
            boolean changed = updateQuantities();
            if (changed) {
                syncRotation();
            }
            return changed;
        }
        if (wanted == null) {
            shown = null;
            ticker.stop(rotationPulse);
            unregister();
            fadeOut();
            return false;
        }
        cancelFade();
        if (display != null) {
            clearSlots();
        } else {
            display = new ItemDisplaySet(pot.blockEntity(), CookingRecipe.MAX_PORTIONS * 2, focus == null, focus != null);
        }
        shown = wanted;
        keys = new Key[wanted.ingredients().size()];
        icons = new Item[keys.length];
        missing = new int[keys.length];
        List<IconCycle> preparedCycles = new ArrayList<>();
        var state = pot.blockEntity().blockState;
        var facingProperty = state.<Direction>getProperty("facing");
        Direction facing = facingProperty == null ? Direction.NORTH : state.get(facingProperty);
        rotation = new Quaternionf().rotateY((float) Math.atan2(facing.stepX(), facing.stepZ()));
        var pos = pot.blockEntity().pos;
        double rear = pot.hintRearOffset();
        double centerX = pos.x() + .5 - facing.stepX() * rear;
        double centerZ = pos.z() + .5 - facing.stepZ() * rear;
        for (int index = 0; index < keys.length; index++) {
            int row = index / COLUMNS;
            int width = Math.min(COLUMNS, keys.length - row * COLUMNS);
            // 给两端的图标留出宽度，整排不越过锅的左右边线
            double spacing = Math.min(style.spacing(), (.94 - style.itemScale()) / Math.max(1, width - 1));
            double offset = (index % COLUMNS - (width - 1) * .5) * spacing;
            double x = centerX - facing.stepZ() * offset;
            double y = pos.y() + style.height() + row * .29;
            double z = centerZ + facing.stepX() * offset;
            int iconSlot = index * 2;
            int textSlot = iconSlot + 1;
            var ingredient = wanted.ingredients().get(index);
            missing[index] = Math.max(0, ingredient.amount() - pot.selectedCount(index));
            keys[index] = missing[index] == 0 && ingredient.accepts().size() > 1
                    ? pot.latestIngredientIn(index) : ingredient.accepts().getFirst();
            icons[index] = Item.byId(keys[index]);
            if (icons[index] != null && !icons[index].isEmpty()) {
                var location = new WorldPosition(null, x, y, z);
                var packet = icon(index);
                display.setPackets(iconSlot, ItemDisplayPackets.spawn(location, display.id(iconSlot),
                        display.uuid(iconSlot), EntityTypesProxy.ITEM_DISPLAY), packet);
                if (ingredient.accepts().size() > 1) {
                    IconCycle cycle = prepareCycle(index, ingredient.accepts());
                    if (cycle.frames.size() > 1) {
                        preparedCycles.add(cycle);
                    }
                }
            }
            // 数字贴在图标右下，CE 只按字的范围检测方块遮挡
            double textX = x + facing.stepZ() * .07 + facing.stepX() * .018;
            double textY = y - .082;
            double textZ = z - facing.stepX() * .07 + facing.stepZ() * .018;
            var location = new WorldPosition(null, textX, textY, textZ);
            Object spawn = ItemDisplayPackets.spawn(location, display.id(textSlot),
                    display.uuid(textSlot), EntityTypesProxy.TEXT_DISPLAY);
            if (focus == null && Config.entityCullingRayTracing()) {
                double half = style.textScale() * .10;
                var bounds = new AABB(textX - half, textY, textZ - half, textX + half,
                        textY + style.textScale() * .30, textZ + half);
                List<Object> flags = new ArrayList<>(1);
                DisplayData.TextDisplayData.Flags.addEntityData((byte) 0, flags);
                display.setCulledPackets(textSlot, spawn, text(index), bounds,
                        ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(display.id(textSlot), flags));
            } else {
                display.setPackets(textSlot, spawn, text(index));
            }
        }
        cycles = preparedCycles;
        zero = grow = shrink = null;
        enterAnimation = true;
        registerIfLoaded();
        syncRotation();
        return true;
    }

    private boolean updateQuantities() {
        boolean changed = false;
        for (int i = 0; i < keys.length; i++) {
            var ingredient = shown.ingredients().get(i);
            int next = Math.max(0, ingredient.amount() - pot.selectedCount(i));
            int previous = missing[i];
            if (next == previous) {
                continue;
            }
            missing[i] = next;
            int slot = i * 2;
            if ((previous == 0 || next == 0) && display.spawn(slot) != null) {
                updateCompletionIcon(i, slot, next == 0, ingredient.accepts().size() > 1);
            }
            display.updateMetadata(slot + 1, text(i), text(i, false));
            changed = true;
        }
        return changed;
    }

    private void updateCompletionIcon(int index, int slot, boolean complete, boolean hasAlternatives) {
        var delta = ItemDisplayPackets.builder().brightness(brightness(index));
        if (complete && hasAlternatives) {
            Key key = pot.latestIngredientIn(index);
            if (!keys[index].equals(key)) {
                keys[index] = key;
                icons[index] = Item.byId(key);
                delta.item(icons[index]);
            }
        }
        display.updateMetadata(slot, icon(index), delta.meta(display.id(slot)));
    }

    private IconCycle prepareCycle(int index, List<Key> accepts) {
        List<IconFrame> frames = new ArrayList<>(accepts.size());
        int phase = 0;
        for (Key key : accepts) {
            Item item = Item.byId(key);
            if (item != null && !item.isEmpty()) {
                if (key.equals(keys[index])) {
                    phase = frames.size();
                }
                int id = display.id(index * 2);
                frames.add(new IconFrame(key, item, icon(item, LIGHT).meta(id),
                        ItemDisplayPackets.builder().item(item).meta(id)));
            }
        }
        IconCycle cycle = new IconCycle(index, frames);
        cycle.phase = phase;
        return cycle;
    }

    private void syncRotation() {
        if (shown != null && display.hasActiveViewers()) {
            for (int i = 0; i < cycles.size(); i++) {
                if (missing[cycles.get(i).index] != 0) {
                    ticker.start(rotationPulse);
                    return;
                }
            }
        }
        ticker.stop(rotationPulse);
    }

    private boolean rotateIcons() {
        if (shown == null || !display.hasActiveViewers()) {
            return false;
        }
        boolean pending = false;
        boolean changed = false;
        for (int i = 0; i < cycles.size(); i++) {
            IconCycle cycle = cycles.get(i);
            int index = cycle.index;
            if (missing[index] == 0) {
                continue;
            }
            pending = true;
            cycle.phase = (cycle.phase + 1) % cycle.frames.size();
            IconFrame frame = cycle.frames.get(cycle.phase);
            if (!keys[index].equals(frame.key())) {
                keys[index] = frame.key();
                icons[index] = frame.item();
                display.updateMetadata(index * 2, frame.full(), frame.delta());
                changed = true;
            }
        }
        if (changed) {
            TrackedPlayers.forEach(pot.blockEntity(), player -> {
                if (near(player) && display.hasActiveViewer(player)) {
                    display.update(player);
                }
            });
        }
        return pending;
    }

    private Object icon(int i) {
        return icon(icons[i], brightness(i)).meta(display.id(i * 2));
    }

    private ItemDisplayPackets icon(Item item, int brightness) {
        return ItemDisplayPackets.builder().item(item).scale(style.itemScale()).leftRotation(rotation)
                .itemTransform((byte) 8).brightness(brightness);
    }

    private int brightness(int i) {
        return missing[i] == 0 ? COMPLETE_LIGHT : LIGHT;
    }

    private Object text(int i) {
        return text(i, true);
    }

    private Object text(int i, boolean full) {
        List<Object> metadata = new ArrayList<>(full ? 6 : 1);
        int count = missing[i];
        Object label = count == 0 ? labels.complete() : labels.ordinary()[count];
        DisplayData.TextDisplayData.Text.addEntityData(label, metadata);
        if (full) {
            DisplayData.LeftRotation.addEntityData(rotation, metadata);
            DisplayData.BrightnessOverride.addEntityData(LIGHT, metadata);
            DisplayData.Scale.addEntityData(new Vector3f(style.textScale()), metadata);
            DisplayData.TextDisplayData.BackgroundColor.addEntityData(0, metadata);
            if (focus != null || Config.entityCullingRayTracing()) {
                DisplayData.TextDisplayData.Flags.addEntityData(TEXT_SEE_THROUGH, metadata);
            }
        }
        return ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(display.id(i * 2 + 1), metadata);
    }

    @Override
    public void show(Player player) {
        if (focus == null && shown != null && near(player) && !display.hasViewer(player)) {
            display.show(player);
            syncRotation();
        }
    }

    @Override
    public void update(Player player) {
        if (shown == null || !near(player) || focus != null && !display.hasActiveViewer(player)) {
            return;
        }
        boolean firstView = !display.hasActiveViewer(player);
        display.update(player);
        if (!display.hasActiveViewer(player)) {
            return;
        }
        if (firstView) {
            syncRotation();
        }
        if (enterAnimation && !growing.contains(player)) {
            prepareScale();
            PacketBundles.send(player, zero);
            growNextTick(player);
        }
    }

    int focusFadeTicks() {
        return style.fadeTicks();
    }

    void showFocus(Player player) {
        if (shown == null) {
            return;
        }
        prepareScale();
        boolean firstView = display.resume(player, zero, grow);
        if (display.hasActiveViewer(player)) {
            syncRotation();
            if (firstView) {
                growNextTick(player);
            }
        }
    }

    void suspendFocus(Player player) {
        prepareScale();
        display.suspend(player, shrink);
        syncRotation();
    }

    private void prepareScale() {
        if (zero == null) {
            zero = scale(false, 0);
            grow = scale(true, style.fadeTicks());
            shrink = scale(false, style.fadeTicks());
        }
    }

    // 同一锅首包的放大共用一个任务，回看的观众直接恢复插值
    private void growNextTick(Player player) {
        growing.add(player);
        if (fadeTask != null) {
            return;
        }
        fadeTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            fadeTask = null;
            enterAnimation = false;
            for (Player viewer : growing) {
                if (near(viewer) && display.hasActiveViewer(viewer)) {
                    PacketBundles.send(viewer, grow);
                }
            }
            growing.clear();
        }, 1);
    }

    @Override
    public void hide(Player player) {
        if (focus == null) {
            removeFocus(player);
        }
    }

    void removeFocus(Player player) {
        if (display != null) {
            display.hide(player);
            syncRotation();
        }
    }

    private void fadeOut() {
        cancelFade();
        enterAnimation = false;
        if (display == null || !display.hasViewers() || pot.blockEntity().world == null) {
            clearSlots();
            return;
        }
        prepareScale();
        TrackedPlayers.forEach(pot.blockEntity(), viewer -> {
            if (display.hasViewer(viewer)) {
                PacketBundles.send(viewer, shrink);
            }
        });
        fadeTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            fadeTask = null;
            TrackedPlayers.forEach(pot.blockEntity(), this::removeFocus);
            clearSlots();
        }, style.fadeTicks() + 1L);
    }

    private List<Object> scale(boolean fullSize, int duration) {
        List<Object> packets = new ArrayList<>(keys.length * 2);
        for (int slot = 0; slot < keys.length * 2; slot++) {
            if (display.spawn(slot) != null) {
                float size = slot % 2 == 0 ? style.itemScale() : style.textScale();
                packets.add(ItemDisplayPackets.builder().scale(fullSize ? size : 0)
                        .interpolation(duration, 0).meta(display.id(slot)));
            }
        }
        return packets;
    }

    private void clearSlots() {
        for (int i = 0; display != null && i < keys.length * 2; i++) {
            display.clear(i);
        }
        keys = new Key[0];
        cycles = List.of();
    }

    private void cancelFade() {
        growing.clear();
        if (fadeTask != null) {
            fadeTask.cancel();
            fadeTask = null;
        }
    }

    @Override
    public void activate() {
        refresh();
    }

    @Override
    public void deactivate() {
        ticker.stop(rotationPulse);
        unregister();
        if (focus != null && display != null && display.hasViewers()) {
            TrackedPlayers.forEach(pot.blockEntity(), this::removeFocus);
        }
        cancelFade();
        enterAnimation = false;
    }
}
