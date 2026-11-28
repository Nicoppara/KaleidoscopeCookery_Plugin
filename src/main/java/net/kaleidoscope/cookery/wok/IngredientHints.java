package net.kaleidoscope.cookery.wok;

import net.kaleidoscope.cookery.wok.render.ItemDisplayPackets;
import net.kaleidoscope.cookery.wok.render.ItemDisplaySet;
import net.kaleidoscope.cookery.wok.render.TrackedPlayers;
import net.momirealms.craftengine.bukkit.entity.data.DisplayData;
import net.momirealms.craftengine.bukkit.util.ComponentUtils;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.libraries.adventure.text.Component;
import net.momirealms.craftengine.libraries.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.libraries.adventure.text.format.TextColor;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundBundlePacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSetEntityDataPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypesProxy;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.scheduler.BukkitTask;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

final class IngredientHints {
    private static final int LIGHT = (15 << 4) | (15 << 20);
    private static final int COMPLETE_LIGHT = (7 << 4) | (7 << 20);
    private static final double REAR_OFFSET = .44;

    record Style(double height, double spacing, float itemScale, float textScale, String font, int fadeTicks) {
        static Style load(ConfigurationSection config) {
            return new Style(config.getDouble("pot.hints.height", .6),
                    config.getDouble("pot.hints.spacing", .24),
                    (float) config.getDouble("pot.hints.item-scale", .27),
                    (float) config.getDouble("pot.hints.quantity-scale", .30),
                    config.getString("pot.hints.font", "minecraft:default"),
                    Math.max(1, config.getInt("pot.hints.fade-ticks", 4)));
        }
    }

    record Labels(Object[] ordinary, Object[] complete) {}

    private final PotController pot;
    private final HintAudience audience;
    private final Style style;
    private final Labels labels;
    private ItemDisplaySet display;
    private WokRecipes.MenuRecipe shown;
    private Key[] keys = new Key[0];
    private Item[] icons = new Item[0];
    private boolean[] complete = new boolean[0];
    private Quaternionf rotation;
    private World activeWorld;
    private BukkitTask fadeTask;
    private Object zero;
    private Object grow;
    private Object shrink;
    private boolean enterAnimation;
    private final Set<UUID> growing = new HashSet<>();

    IngredientHints(PotController pot, HintAudience audience, Style style, Labels labels) {
        this.pot = pot;
        this.audience = audience;
        this.style = style;
        this.labels = labels;
    }

    static Labels labels(Style style) {
        Object[] ordinary = new Object[PotController.MAX_INGREDIENTS + 1];
        Object[] complete = new Object[ordinary.length];
        var font = net.momirealms.craftengine.libraries.adventure.key.Key.key(style.font());
        var completeColor = TextColor.color(0x999999);
        for (int i = 1; i < ordinary.length; i++) {
            String number = Integer.toString(i);
            ordinary[i] = ComponentUtils.adventureToMinecraft(Component.text(number, NamedTextColor.WHITE).font(font));
            complete[i] = ComponentUtils.adventureToMinecraft(Component.text(number, completeColor).font(font));
        }
        return new Labels(ordinary, complete);
    }

    World world() { return activeWorld; }
    int chunkX() { return pot.blockEntity().pos.x() >> 4; }
    int chunkZ() { return pot.blockEntity().pos.z() >> 4; }

    private void registerIfLoaded() {
        if (activeWorld == null && pot.blockEntity().world != null) {
            activeWorld = pot.location().getWorld();
            audience.add(this);
        }
    }

    private void unregister() {
        if (activeWorld != null) {
            audience.remove(this);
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
            }
        }
    }

    boolean refresh() {
        WokRecipes.MenuRecipe wanted = pot.hintRecipe();
        if (wanted == shown) {
            if (shown == null) {
                return false;
            }
            registerIfLoaded();
            return updateQuantities();
        }
        if (wanted == null) {
            shown = null;
            unregister();
            fadeOut();
            return false;
        }
        cancelFade();
        if (display != null) {
            clearSlots();
        } else {
            display = new ItemDisplaySet(PotController.MAX_INGREDIENTS * 2);
        }
        shown = wanted;
        keys = new Key[wanted.ingredients().size()];
        icons = new Item[keys.length];
        complete = new boolean[keys.length];
        var state = pot.blockEntity().blockState;
        var facingProperty = state.<Direction>getProperty("facing");
        Direction facing = facingProperty == null ? Direction.NORTH : state.get(facingProperty);
        rotation = new Quaternionf().rotateY((float) Math.atan2(facing.stepX(), facing.stepZ()));
        var pos = pot.blockEntity().pos;
        double rearX = pos.x() + .5 - facing.stepX() * REAR_OFFSET;
        double rearZ = pos.z() + .5 - facing.stepZ() * REAR_OFFSET;
        for (int index = 0; index < keys.length; index++) {
            int row = index / 5;
            int width = Math.min(5, keys.length - row * 5);
            // 给两端的图标留出宽度，整排不越过锅的左右边线
            double spacing = Math.min(style.spacing(), (.94 - style.itemScale()) / Math.max(1, width - 1));
            double offset = (index % 5 - (width - 1) * .5) * spacing;
            double x = rearX - facing.stepZ() * offset;
            double y = pos.y() + style.height() + row * .29;
            double z = rearZ + facing.stepX() * offset;
            int iconSlot = index * 2;
            int textSlot = iconSlot + 1;
            var ingredient = wanted.ingredients().get(index);
            int loaded = pot.selectedCount(index);
            keys[index] = visibleItem(ingredient, loaded, null);
            icons[index] = Item.byId(keys[index]);
            complete[index] = loaded >= ingredient.amount();
            if (icons[index] != null && !icons[index].isEmpty()) {
                var location = new WorldPosition(null, x, y, z);
                var packet = icon(index);
                display.setPackets(iconSlot, ItemDisplayPackets.spawn(location, display.id(iconSlot),
                        display.uuid(iconSlot), EntityTypesProxy.ITEM_DISPLAY), packet);
            }
            // 数字固定在图标右下，沿锅面前移一点防止深度冲突
            var location = new WorldPosition(null, x + facing.stepZ() * .07 + facing.stepX() * .018,
                    y - .082, z - facing.stepX() * .07 + facing.stepZ() * .018);
            display.setPackets(textSlot, ItemDisplayPackets.spawn(location, display.id(textSlot),
                    display.uuid(textSlot), EntityTypesProxy.TEXT_DISPLAY), text(index));
        }
        zero = grow = shrink = null;
        enterAnimation = true;
        registerIfLoaded();
        return true;
    }

    private boolean updateQuantities() {
        boolean changed = false;
        for (int i = 0; i < keys.length; i++) {
            var ingredient = shown.ingredients().get(i);
            int loaded = pot.selectedCount(i);
            boolean next = loaded >= ingredient.amount();
            boolean changedBrightness = next != complete[i];
            Key key = visibleItem(ingredient, loaded, keys[i]);
            boolean changedIcon = !keys[i].equals(key);
            if (!changedBrightness && !changedIcon) {
                continue;
            }
            complete[i] = next;
            if (changedIcon) {
                keys[i] = key;
                icons[i] = Item.byId(key);
            }
            int slot = i * 2;
            if (display.spawn(slot) != null && icons[i] != null && !icons[i].isEmpty()) {
                var delta = ItemDisplayPackets.builder();
                if (changedIcon) {
                    delta.item(icons[i]);
                }
                if (changedBrightness) {
                    delta.brightness(brightness(i));
                }
                display.updateMetadata(slot, icon(i), delta.meta(display.id(slot)));
            }
            if (changedBrightness) {
                display.updateMetadata(slot + 1, text(i), text(i, false));
            }
            changed = true;
        }
        return changed;
    }

    private Key visibleItem(WokRecipes.Ingredient ingredient, int loaded, Key previous) {
        var accepts = ingredient.accepts();
        if (loaded == 0 || accepts.size() == 1) {
            return accepts.getFirst();
        }
        // 收到替换食材时更新一次图标，混合投料时保留仍在锅里的图标
        if (previous != null && pot.loadedCount(previous) > 0) {
            return previous;
        }
        for (int i = 0; i < accepts.size(); i++) {
            if (pot.loadedCount(accepts.get(i)) > 0) {
                return accepts.get(i);
            }
        }
        return accepts.getFirst();
    }

    private Object icon(int i) {
        return ItemDisplayPackets.builder().item(icons[i]).scale(style.itemScale()).leftRotation(rotation)
                .itemTransform((byte) 8).brightness(brightness(i)).meta(display.id(i * 2));
    }

    private int brightness(int i) {
        return complete[i] ? COMPLETE_LIGHT : LIGHT;
    }

    private Object text(int i) {
        return text(i, true);
    }

    private Object text(int i, boolean full) {
        List<Object> metadata = new ArrayList<>(full ? 6 : 1);
        int count = shown.ingredients().get(i).amount();
        DisplayData.TextDisplayData.Text.addEntityData((complete[i] ? labels.complete() : labels.ordinary())[count], metadata);
        if (full) {
            DisplayData.LeftRotation.addEntityData(rotation, metadata);
            DisplayData.BrightnessOverride.addEntityData(LIGHT, metadata);
            DisplayData.Scale.addEntityData(new Vector3f(style.textScale()), metadata);
            DisplayData.TextDisplayData.BackgroundColor.addEntityData(0, metadata);
            DisplayData.TextDisplayData.Flags.addEntityData((byte) 0, metadata);
        }
        return ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(display.id(i * 2 + 1), metadata);
    }

    void show(Player player) {
        if (shown != null && near(player) && !display.hasViewer(player)) {
            display.show(player);
        }
    }

    void update(Player player) {
        if (shown == null || !near(player)) {
            return;
        }
        display.update(player);
        if (enterAnimation && growing.add(player.uuid())) {
            if (zero == null) {
                zero = scale(false, 0);
                grow = scale(true, style.fadeTicks());
            }
            player.sendPacket(zero, false);
            if (fadeTask == null) {
                fadeTask = Bukkit.getScheduler().runTaskLater(pot.plugin(), () -> {
                    fadeTask = null;
                    enterAnimation = false;
                    TrackedPlayers.forEach(pot.blockEntity(), viewer -> {
                        if (growing.contains(viewer.uuid()) && near(viewer) && display.hasViewer(viewer)) {
                            viewer.sendPacket(grow, false);
                        }
                    });
                }, 1);
            }
        }
    }

    void hide(Player player) {
        if (display != null) {
            display.hide(player);
        }
    }

    private void fadeOut() {
        cancelFade();
        enterAnimation = false;
        if (display == null || !display.hasViewers() || pot.blockEntity().world == null) {
            clearSlots();
            return;
        }
        shrink = scale(false, style.fadeTicks());
        TrackedPlayers.forEach(pot.blockEntity(), viewer -> {
            if (display.hasViewer(viewer)) {
                viewer.sendPacket(shrink, false);
            }
        });
        fadeTask = Bukkit.getScheduler().runTaskLater(pot.plugin(), () -> {
            fadeTask = null;
            TrackedPlayers.forEach(pot.blockEntity(), this::hide);
            clearSlots();
        }, style.fadeTicks() + 1L);
    }

    private Object scale(boolean fullSize, int duration) {
        List<Object> packets = new ArrayList<>(keys.length * 2);
        for (int slot = 0; slot < keys.length * 2; slot++) {
            if (display.spawn(slot) != null) {
                float size = slot % 2 == 0 ? style.itemScale() : style.textScale();
                packets.add(ItemDisplayPackets.builder().scale(fullSize ? size : 0)
                        .interpolation(duration, 0).meta(display.id(slot)));
            }
        }
        return ClientboundBundlePacketProxy.INSTANCE.newInstance(packets);
    }

    private void clearSlots() {
        for (int i = 0; display != null && i < keys.length * 2; i++) {
            display.clear(i);
        }
        keys = new Key[0];
    }

    private void cancelFade() {
        growing.clear();
        if (fadeTask != null) {
            fadeTask.cancel();
            fadeTask = null;
        }
    }

    void deactivate() {
        unregister();
        cancelFade();
        enterAnimation = false;
    }
}
