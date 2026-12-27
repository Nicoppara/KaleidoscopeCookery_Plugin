package com.dirges.kaleidoscope.tavern.cellar;

import net.kaleidoscope.lib.api.client.StationPreview;

import com.dirges.kaleidoscope.runtime.block.entity.WorkstationController;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.PreparedEntityOutput;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.bukkit.world.BukkitContainer;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.WorldlyContainer;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftInventoryProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.*;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** One complete stack, a 1000 mB tank, native landing callback, and CE's native hopper container. */
public final class PressingTubController extends WorkstationController implements StationPreview {
    @Override protected net.kaleidoscope.lib.api.protection.ProtectionService.Action pickupAction(){return net.kaleidoscope.lib.api.protection.ProtectionService.Action.PICKUP_CHECK;}

    private final JuiceReservoir tank = new JuiceReservoir();
    private final PressingTubContents contents;
    private final Object container;
    private final Inventory inventory;
    private boolean dirty = true, suppressDrops,scattering;
    private int lastSignal = -1;
    private long dispenserRevision;
    public PressingTubController(BlockEntity entity, AddonPlugin plugin) {
        super(entity, plugin, "pressing_tub");
        contents = new PressingTubContents(plugin, entity.pos);
        container = CraftEngine.instance().platform().createContainer(new TubContainer());
        inventory = CraftInventoryProxy.INSTANCE.newInstance(container);
    }
    private KaleidoscopeTavernPlugin tavern() { return (KaleidoscopeTavernPlugin) plugin; }
    private org.bukkit.World world() { return (org.bukkit.World) blockEntity.world.world().platformWorld(); }
    private Location location() { return new Location(world(), blockEntity.pos.x() + .5, blockEntity.pos.y() + .5, blockEntity.pos.z() + .5); }
    private boolean present(){return sourceOwned()&&blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos,false)==blockEntity&&blockEntity.world.getBlockStateAtIfLoaded(blockEntity.pos)==blockEntity.blockState;}
    public boolean owned() { return !delivering()&&!scattering&&present(); }
    public int fluidAmount() { return tank.amount(); }
    public Object container() { return owned() ? container : null; }
    private ItemStack stack() { return inputs.isEmpty() ? ItemStack.empty() : inputs.getFirst(); }
    private void updateStack(ItemStack stack) { inputs.clear(); if (!stack.isEmpty()) inputs.add(stack); changed(); }
    public int add(ItemStack held) {
        var prepared=prepareAddition(held);if(prepared==null)return 0;updateStack(prepared.result);return prepared.accepted;
    }
    private record Addition(int accepted,ItemStack result){ }
    private Addition prepareAddition(ItemStack held){
        if (!owned() || held == null || held.isEmpty()) return null;
        ItemStack current = stack();
        if (!current.isEmpty() && !current.isSimilar(held)) return null;
        int accepted = Math.min(held.getAmount(), Math.min(64, held.getMaxStackSize()) - current.getAmount());
        if (accepted <= 0) return null;
        return new Addition(accepted,(current.isEmpty()?held:current).asQuantity(current.getAmount()+accepted));
    }
    public boolean interact(Player player, org.bukkit.inventory.EquipmentSlot hand) {
        if (!owned() || !Bukkit.isOwnedByCurrentRegion(player)||player.getWorld()!=world()) return false;
        ItemStack held=player.getInventory().getItem(hand).clone();
        if (held.isEmpty()) {
            if (!outputs.isEmpty()) { returnItems(player,outputs,outputs.size()); return true; }
            ItemStack stack = stack();
            if (stack.isEmpty()) return false;
            int count = Math.min(stack.getAmount(), player.isSneaking() ? 64 : 1);
            ItemStack before=stack.clone(),removed=stack.asQuantity(count);
            if(claim(player,List.of(removed),()->stack().equals(before),()->{stack.subtract(count);if(stack.isEmpty())inputs.clear();}))
                sound("minecraft:entity.item_frame.remove_item", .5f + random(), .6f + random() * .7f);
            return true;
        }
        if (tank.canExtract()) {
            var mapping = tavern().barrelFluids().empty(Items.id(held), tank.fluid(), tank.amount());
            ItemStack result = mapping == null ? null : Items.create(mapping.filled(), 1);
            if (result != null) {
                String fluid=tank.fluid();int amount=tank.amount();
                if(exchange(player,hand,result,()->tank.fluid().equals(fluid)&&tank.amount()==amount,()->tank.drain(mapping.amount())))
                    sound("minecraft:item.bucket.fill", 1, 1);
                return true;
            }
        }
        var prepared=prepareAddition(held);if(prepared==null)return false;var before=copyItems(inputs);String fluid=tank.fluid();int amount=tank.amount();
        // Forge's addIngredient moves the complete accepted portion, even for creative players.
        if(replaceHand(player,hand,held,held.asQuantity(held.getAmount()-prepared.accepted),()->present()&&!scattering&&before.equals(inputs)&&fluid.equals(tank.fluid())&&amount==tank.amount(),()->{inputs.clear();inputs.add(prepared.result);return true;}))
            sound("minecraft:entity.item_frame.add_item", .5f + random(), .6f + random() * .7f);return true;
    }
    @Override public void interact(Player player) { interact(player, org.bukkit.inventory.EquipmentSlot.HAND); }
    public boolean press(double fallDistance) {
        if (!owned()) return false;
        boolean tilted = blockEntity.blockState.get(blockEntity.blockState.<Boolean>getProperty("tilt"), false);
        if (!JuiceReservoir.canPress(fallDistance, tilted)) return false;
        ItemStack ingredient = stack();
        if (ingredient.isEmpty()) { feedback(tank.amount() > 0 ? "minecraft:block.slime_block.fall" : "minecraft:block.wood.fall", null); return false; }
        var recipe = tavern().pressingRecipes().match(Items.id(ingredient));
        if (recipe == null) { failed(ingredient); return false; }
        if (tank.amount() < 1000 && (tank.amount() == 0 || tank.fluid().equals(recipe.fluid()))) {
            var bucket = tavern().barrelFluids().empty("minecraft:bucket", recipe.fluid(), 1000);
            if (bucket == null || bucket.amount() != 1000 || Items.create(bucket.filled(), 1) == null) {
                feedback("minecraft:block.wood.fall", ingredient.asOne()); return false;
            }
        }
        var outcome = tank.press(recipe.fluid(), recipe.amount());
        if (outcome == JuiceReservoir.Result.DIFFERENT_FLUID) { failed(ingredient); return false; }
        if (outcome == JuiceReservoir.Result.FULL) { feedback("minecraft:block.honey_block.hit", null); return false; }
        ItemStack particles = ingredient.asOne(); ingredient.subtract(1);
        if (ingredient.isEmpty()) inputs.clear();
        changed(); feedback("minecraft:block.slime_block.fall", particles); return true;
    }
    private void failed(ItemStack ingredient) {
        feedback("minecraft:block.wood.fall", ingredient.asOne());
        if (!plugin.getConfig().getBoolean("pressing-tub-drop-contents-on-non-juiceable", true)) return;
        if (!Boolean.TRUE.equals(world().getGameRuleValue(GameRule.DO_TILE_DROPS))){inputs.clear();changed();return;}
        var outputs = scatterOutputs(ingredient);
        var before = copyItems(inputs);
        var sourceWorld = blockEntity.world;
        var state = blockEntity.blockState;
        String fluid = tank.fluid();
        int amount = tank.amount();
        java.util.function.BooleanSupplier same = () -> present() && blockEntity.world == sourceWorld
                && blockEntity.blockState == state && before.equals(inputs)
                && fluid.equals(tank.fluid()) && amount == tank.amount()
                && Boolean.TRUE.equals(world().getGameRuleValue(GameRule.DO_TILE_DROPS));
        scattering = true;
        boolean done;
        try {
            done = PreparedEntityOutput.giveAll(outputs, plugin, same, () -> {
                if (!same.getAsBoolean()) return false;
                inputs.clear();
                return true;
            });
        } finally {
            scattering = false;
        }
        if (done) changed();
    }

    private List<PreparedEntityOutput.Output> scatterOutputs(ItemStack ingredient) {
        int total = ingredient.getAmount();
        int directions = Math.min(8, total);
        var random = ThreadLocalRandom.current();
        var outputs=new ArrayList<PreparedEntityOutput.Output>(directions);
        for (int index = 0; index < directions; index++) {
            double angle = index * Math.PI / 4, x = Math.cos(angle), z = Math.sin(angle);
            int count = total / directions + (index < total % directions ? 1 : 0);
            Location spawn = location().add(x * .3 + random.nextDouble(-.05, .05), random.nextDouble(0, .1), z * .3 + random.nextDouble(-.05, .05));
            Vector velocity=new Vector(x*.15+random.nextDouble(-.02,.02),.1+random.nextDouble(-.02,.02),z*.15+random.nextDouble(-.02,.02));
            outputs.add(new PreparedEntityOutput.Output(spawn,ingredient.asQuantity(count),entity->{entity.setPickupDelay(10);entity.setVelocity(velocity);}));
        }
        return outputs;
    }

    private static float random() { return ThreadLocalRandom.current().nextFloat(); }
    private void sound(String sound, float volume, float pitch) { world().playSound(location(), sound, org.bukkit.SoundCategory.BLOCKS, volume, pitch); }
    private void feedback(String sound, ItemStack ingredient) {
        sound(sound, .5f + random(), .7f + random() * .3f);
        if (ingredient != null) world().spawnParticle(Particle.ITEM, location(), 10, .25, .2, .25, .05, ingredient);
        else if (tank.amount() > 0) world().spawnParticle(Particle.RAIN, location(), 10, .25, .2, .25, .05);
        else world().spawnParticle(Particle.BLOCK, location(), 10, .25, .2, .25, .05,
                    BlockStateUtils.fromBlockData(blockEntity.blockState.customBlockState().minecraftState()));
    }
    public record DispenserOffer(String result, long revision) {}

    /** Pure lookup under the owning region. Native waterlogging always takes precedence. */
    public DispenserOffer dispenserOffer() {
        if (!owned() || !tank.canExtract() || blockEntity.blockState.get(blockEntity.blockState.<Boolean>getProperty("waterlogged"),false)) return null;
        var mapping=tavern().barrelFluids().empty("minecraft:bucket",tank.fluid(),tank.amount());
        if (mapping==null || mapping.amount()!=1000) return null;
        return new DispenserOffer(mapping.filled(),dispenserRevision);
    }

    /** Called only once the dispenser output and source slot are ready, with no intermediate event callbacks. */
    public boolean finishDispenserOffer(DispenserOffer expected) {
        if (expected==null || !expected.equals(dispenserOffer())) return false;
        String fluid=tank.fluid();
        tank.drain(1000);
        try { changed(); }
        catch (RuntimeException | LinkageError failure) {
            tank.restore(fluid,1000); dispenserRevision++; dirty=true;
            throw failure;
        }
        return true;
    }

    /** Real-world CE bucket pickup (never Paper's simulation), after waterlogging has priority. */
    public Item takeBucket() {
        if (!owned() || !tank.canExtract()) return Item.empty();
        var mapping = tavern().barrelFluids().empty("minecraft:bucket", tank.fluid(), tank.amount());
        if (mapping == null || mapping.amount() != 1000) return Item.empty();
        Item item = Item.byId(net.momirealms.craftengine.core.util.Key.of(mapping.filled()));
        if (item == null) return Item.empty();
        tank.drain(1000); changed(); return item;
    }
    @Override public boolean insert(ItemStack item) { return add(item.asOne()) > 0; }
    @Override public boolean begin() { return false; }
    @Override protected void processChanged() { dispenserRevision++; dirty = true; }
    @Override public void preBlockStateChange(ImmutableBlockState state) { dispenserRevision++; dirty = true; }
    @Override public boolean hasElement() { return true; }
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer) { consumer.accept(contents.display); }
    @Override public void onLoad() { contents.display.activate(); dirty = true; render(); }
    @Override public void onUnload() { contents.display.deactivate(); }
    @Override public void tick() { if (plugin.isEnabled()) render(); }
    private void render() {
        if (!dirty || blockEntity.world == null) return;
        int signal = Math.min(15, tank.amount());
        if (signal != lastSignal && owned()) {
            lastSignal = signal;
            LevelProxy.INSTANCE.updateNeighbourForOutputSignal(blockEntity.world.world().minecraftWorld(), LocationUtils.toBlockPos(blockEntity.pos),
                    BlockStateUtils.getBlockOwner(blockEntity.blockState.customBlockState().minecraftState()));
        }
        var state = blockEntity.blockState;
        contents.rebuild(stack(), tank.fluid(), tank.amount(), state.get(state.<Direction>getProperty("facing"), Direction.NORTH), state.get(state.<Boolean>getProperty("tilt"), false));
        dirty = false;
    }
    public void suppressDrops(boolean suppress) { suppressDrops = suppress; }
    @Override public void onRemove() {
        contents.display.deactivate();
        if (suppressDrops || blockEntity.world != null && !Boolean.TRUE.equals(world().getGameRuleValue(GameRule.DO_TILE_DROPS))) { inputs.clear(); outputs.clear(); }
        // The original drops raw ingredients, but discards tank fluid when broken.
        super.onRemove();
    }
    @Override protected void saveProcess(CompoundTag data) { data.putBoolean("pressing_native", true); data.putString("fluid", tank.fluid()); data.putInt("fluid_amount", tank.amount()); }
    @Override protected void loadProcess(CompoundTag data) {
        if (data.getBoolean("pressing_native", false)) {
            tank.restore(data.getString("fluid", ""), data.getInt("fluid_amount", 0));
            if (inputs.size() > 1 || !inputs.isEmpty() && inputs.getFirst().getAmount() > Math.min(64, inputs.getFirst().getMaxStackSize())) throw new IllegalArgumentException("Invalid pressing tub inventory");
        } else {
            // v0.1's pending result still owns its inputs. Preserve materials, rather than manufacture a second result.
            List<ItemStack> old = new ArrayList<>(inputs); inputs.clear(); pending = null; remainder = null; remaining = 0;
            for (var item : old) {
                if (Items.id(item).equals("minecraft:bucket")) { outputs.add(item); continue; }
                int accepted = add(item);
                if (accepted < item.getAmount()) outputs.add(item.asQuantity(item.getAmount() - accepted));
            }
        }
        dirty = true;
    }
    private final class TubContainer implements BukkitContainer, WorldlyContainer, InventoryHolder {
        @Override public int containerSize() { return 1; }
        @Override public boolean isEmpty() { return !owned() || stack().isEmpty(); }
        @Override public Item getItem(int slot) { return slot == 0 && owned() ? ItemStackUtils.wrap(stack()) : Item.empty(); }
        @Override public Item removeItem(int slot, int count) {
            if (slot != 0 || count <= 0 || !owned() || stack().isEmpty()) return Item.empty();
            int removed = Math.min(count, stack().getAmount()); ItemStack result = stack().asQuantity(removed);
            stack().subtract(removed); if (stack().isEmpty()) inputs.clear(); changed(); return ItemStackUtils.wrap(result);
        }
        @Override public Item removeItemNoUpdate(int slot) {
            if (slot != 0 || !owned()) return Item.empty();
            ItemStack result = stack(); inputs.clear(); return ItemStackUtils.wrap(result);
        }
        @Override public void setItem(int slot, Item item) {
            if (slot != 0 || !owned()) return;
            ItemStack stack = ((ItemStack) item.platformItem()).clone();
            if (stack.getAmount() > Math.min(64, stack.getMaxStackSize())) throw new IllegalArgumentException("Too many pressing tub items");
            updateStack(stack);
        }
        @Override public int maxStackSize() { return 64; }
        @Override public void setChanged() { if (owned()) { if (stack().isEmpty()) inputs.clear(); changed(); } }
        @Override public boolean stillValid(net.momirealms.craftengine.core.entity.player.Player player) { return owned() && blockEntity.isValid(); }
        @Override public void clearContent() { if (owned()) { inputs.clear(); changed(); } }
        @Override public List<Item> contents() { return List.of(getItem(0)); }
        @Override public void setMaxStackSize(int size) { }
        @Override public WorldPosition position() { return blockEntity.world == null ? null : new WorldPosition(blockEntity.world.world(), blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z()); }
        @Override public int[] getSlotsForFace(Direction direction) { return owned() && direction != Direction.UP && direction != Direction.DOWN ? new int[]{0} : new int[0]; }
        @Override public boolean canPlaceItem(int slot, Item item) { return slot == 0 && owned() && !item.isEmpty() && (stack().isEmpty() || stack().isSimilar((ItemStack) item.platformItem())); }
        @Override public boolean canPlaceItemThroughFace(int slot, Item item, Direction direction) { return direction != Direction.UP && direction != Direction.DOWN && canPlaceItem(slot, item); }
        @Override public boolean canTakeItemThroughFace(int slot, Item item, Direction direction) { return slot == 0 && owned() && direction != Direction.UP && direction != Direction.DOWN; }
        @Override public void onOpen(HumanEntity player) { }
        @Override public void onClose(HumanEntity player) { }
        @Override public List<HumanEntity> getViewers() { return List.of(); }
        @Override public InventoryHolder getOwner() { return this; }
        @Override public Inventory getInventory() { return inventory; }
    }

    @Override public String preview(Player viewer, Output out) {
        if (!owned()) return "";
        if (!stack().isEmpty()) out.item(stack());
        String liquid = tank.amount() == 0 ? "压榨" : BarrelController.liquidName(tank.fluid());
        out.detail(Material.BUCKET, liquid + " " + tank.amount() + "/1000 mB", Output.percent(tank.amount(), 1000));
        if (tank.canExtract()) return "果盆 · 空桶取汁";
        if (blockEntity.blockState.get(blockEntity.blockState.<Boolean>getProperty("tilt"), false)) return "果盆 · 仅存储";
        return inputs.isEmpty() ? "果盆" : "果盆 · 跳跃压榨";
    }
}
