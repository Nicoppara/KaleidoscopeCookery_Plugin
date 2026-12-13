package net.kaleidoscope.cookery.block.entity;

import net.kaleidoscope.cookery.block.entity.render.ItemDisplayPackets;
import net.kaleidoscope.cookery.block.entity.render.ItemDisplaySet;
import net.kaleidoscope.cookery.block.entity.render.TrackedPlayers;
import net.kaleidoscope.cookery.recipe.BambooTrayRecipes;
import net.kaleidoscope.cookery.recipe.BambooTrayRecipes.Weather;
import net.kaleidoscope.cookery.util.BlockEntityNbt;
import net.kaleidoscope.cookery.util.DropUtils;
import net.kaleidoscope.cookery.util.InventoryUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.type.PointedDripstone;

import java.util.Arrays;
import java.util.function.Consumer;

public final class BambooTrayController extends BlockEntityController {
    public static final int SLOTS = 4;
    private static final int INTERVAL = 19;
    private static final String STORAGE = "kaleidoscopecookery:bamboo_tray";
    static final Key TRAY = Key.of("kaleidoscopecookery:bamboo_tray");
    private final Item[] items = new Item[SLOTS];
    private final Work[] progress = new Work[SLOTS];
    private final ItemDisplaySet displays = new ItemDisplaySet(SLOTS);
    private final BlockEntityElement element = new BlockEntityElement() {
        @Override public void show(Player player) { displays.show(player); }
        @Override public void hide(Player player) { displays.hide(player); }
        @Override public void update(Player player) { displays.update(player); }
    };

    private record Work(Weather weather, Key output, int required, int elapsed, boolean done) {}

    public BambooTrayController(BlockEntity tile) {
        super(tile);
        Arrays.fill(items, Item.empty());
    }

    @Override
    public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState state) {
        return createTickerHelper((w, pos, block, controller) -> tick());
    }

    @Override public boolean hasElement() { return true; }
    @Override public void gatherElements(Consumer<BlockEntityElement> receiver) { receiver.accept(element); }
    @Override public void onLoad() { for (int i = 0; i < SLOTS; i++) render(i); }

    public int insert(int slot, Item input) {
        Work work = progress[slot];
        Item present = items[slot];
        if (input.isEmpty() || input.id().equals(TRAY) || work != null && work.done()) return 0;
        if (!present.isEmpty() && !present.isSimilar(input)) return 0;
        int existing = present.isEmpty() ? 0 : present.count();
        int added = Math.min(input.count(), input.maxStackSize() - existing);
        if (added <= 0) return 0;
        items[slot] = input.copyWithCount(existing + added);
        if (existing == 0) progress[slot] = null;
        changed(slot);
        return added;
    }

    public boolean insertOne(Item item) {
        if (item.isEmpty()) return false;
        Item one = item.copyWithCount(1);
        for (int i = 0; i < SLOTS; i++) if (insert(i, one) == 1) return true;
        return false;
    }

    public int completedSlot() {
        for (int i = 0; i < SLOTS; i++) {
            if (progress[i] != null && progress[i].done() && !items[i].isEmpty()) return i;
        }
        return -1;
    }

    public Item item(int slot) { return items[slot]; }

    public Item take(int slot, boolean all) {
        Item present = items[slot];
        if (present.isEmpty()) return Item.empty();
        Item removed = present.copyWithCount(all ? present.count() : 1);
        int remaining = present.count() - removed.count();
        items[slot] = remaining == 0 ? Item.empty() : present.copyWithCount(remaining);
        if (remaining == 0) progress[slot] = null;
        changed(slot);
        return removed;
    }

    private void tick() {
        KitchenAutomation.hoppers(blockEntity, this);
        Block here = KitchenAutomation.block(blockEntity);
        if ((here.getWorld().getFullTime() + here.getX() + here.getY() + here.getZ()) % INTERVAL != 0) return;
        if (Arrays.stream(items).allMatch(Item::isEmpty)) return;
        Weather weather = weather(here, blockEntity.world.world().minecraftWorld());
        if (weather == null) return;
        for (int slot = 0; slot < SLOTS; slot++) advance(slot, weather);
    }

    private void advance(int slot, Weather weather) {
        Item input = items[slot];
        if (input.isEmpty()) return;
        Work work = progress[slot];
        if (work != null && work.weather() == weather && work.done()) return;
        if (work == null || work.weather() != weather) {
            var recipe = BambooTrayRecipes.match(weather, input);
            if (recipe == null) {
                if (work != null && !work.done()) {
                    progress[slot] = null;
                    dirty();
                }
                return;
            }
            work = new Work(weather, recipe.output(), recipe.ticks(), 0, false);
        }
        int elapsed = (int) Math.min(work.required(), (long) work.elapsed() + INTERVAL);
        if (elapsed < work.required()) {
            progress[slot] = new Work(weather, work.output(), work.required(), elapsed, false);
            dirty();
            return;
        }
        var result = InventoryUtils.createOrEmpty(work.output());
        if (result.isEmpty()) return;
        int kept = Math.min(input.count(), result.maxStackSize());
        items[slot] = result.copyWithCount(kept);
        progress[slot] = new Work(weather, work.output(), work.required(), elapsed, true);
        changed(slot);
        for (int left = input.count() - kept; left > 0; ) {
            int amount = Math.min(left, result.maxStackSize());
            DropUtils.dropAtHeight(blockEntity, result.copyWithCount(amount), .55);
            left -= amount;
        }
    }

    private static Weather weather(Block here, Object level) {
        if (waterDrip(here)) return Weather.WETTING;
        var world = here.getWorld();
        Block above = here.getRelative(BlockFace.UP);
        if (net.kaleidoscope.cookery.nms.NmsBridgeProvider.bridge().rainingAt(level, above.getX(), above.getY(), above.getZ())) return Weather.WETTING;
        if (world.hasStorm() || world.getEnvironment() != org.bukkit.World.Environment.NORMAL) return null;
        int highest = world.getHighestBlockYAt(here.getX(), here.getZ());
        for (int y = above.getY(); y <= highest; y++) {
            var block = world.getBlockAt(here.getX(), y, here.getZ());
            var type = block.getType();
            if (type.isAir() || type == Material.GLASS || type == Material.GLASS_PANE) continue;
            var state = net.momirealms.craftengine.bukkit.api.CraftEngineBlocks.getCustomBlockState(block);
            if (state == null || !TRAY.equals(state.owner().value().id())) return null;
        }
        return Weather.DRYING;
    }

    private static boolean waterDrip(Block here) {
        Block tip = here;
        for (int i = 0; i < 10; i++) {
            tip = tip.getRelative(BlockFace.UP);
            if (tip.getY() >= here.getWorld().getMaxHeight()) return false;
            if (!tip.getType().isAir()) break;
        }
        if (!(tip.getBlockData() instanceof PointedDripstone drip) || drip.getVerticalDirection() != BlockFace.DOWN) return false;
        for (int i = 0; i < 10; i++) {
            tip = tip.getRelative(BlockFace.UP);
            if (tip.getY() + 1 >= here.getWorld().getMaxHeight()) return false;
            if (tip.getType() == Material.POINTED_DRIPSTONE) continue;
            Block fluid = tip.getRelative(BlockFace.UP);
            return tip.getType().isSolid() && fluid.getType() == Material.WATER
                    && fluid.getBlockData() instanceof Levelled water && water.getLevel() == 0;
        }
        return false;
    }

    private void dirty() { blockEntity.world.blockEntityChanged(blockEntity.pos); }

    private void changed(int slot) {
        dirty();
        render(slot);
        TrackedPlayers.forEach(blockEntity, element::update);
    }

    private void render(int slot) {
        Item item = items[slot];
        if (item.isEmpty()) {
            displays.clear(slot);
            return;
        }
        var w = blockEntity.world.world();
        var p = blockEntity.pos;
        var location = new WorldPosition(w, p.x() + .27 + (slot % 2) * .46, p.y() + .27,
                p.z() + .27 + (slot / 2) * .46);
        displays.setPackets(slot, ItemDisplayPackets.at(location).spawn(displays.id(slot), displays.uuid(slot)),
                ItemDisplayPackets.builder().item(item).scale(.36f).rotation(0).meta(displays.id(slot)));
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        var saved = BlockEntityNbt.newData();
        saved.put("items", BlockEntityNbt.saveItems(items));
        for (int i = 0; i < SLOTS; i++) {
            var work = progress[i];
            if (work == null) continue;
            CompoundTag slot = new CompoundTag();
            slot.putString("weather", work.weather().name());
            slot.putString("output", work.output().asString());
            slot.putInt("required", work.required());
            slot.putInt("elapsed", work.elapsed());
            slot.putBoolean("done", work.done());
            saved.put("work_" + i, slot);
        }
        tag.put(STORAGE, saved);
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        var saved = tag.getCompound(STORAGE);
        if (saved == null) return;
        BlockEntityNbt.loadItems(saved.getList("items"), BlockEntityNbt.dataVersion(saved), items);
        for (int i = 0; i < SLOTS; i++) {
            var slot = saved.getCompound("work_" + i);
            if (items[i].isEmpty() || slot == null) continue;
            String output = slot.getString("output", "");
            int time = slot.getInt("required", 0);
            if (time == 0 || output.isEmpty()) continue;
            try {
                progress[i] = new Work(Weather.valueOf(slot.getString("weather", "")), Key.of(output),
                        time, slot.getInt("elapsed", 0), slot.getBoolean("done", false));
            } catch (IllegalArgumentException ignored) {
                // A malformed process record does not discard its ingredients.
            }
        }
    }

    @Override
    public void onRemove() {
        for (int i = 0; i < SLOTS; i++) {
            if (!items[i].isEmpty()) DropUtils.dropOnRemove(blockEntity, items[i]);
            items[i] = Item.empty();
        }
        super.onRemove();
    }
}
