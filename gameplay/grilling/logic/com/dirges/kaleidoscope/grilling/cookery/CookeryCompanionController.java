package com.dirges.kaleidoscope.grilling.cookery;

import com.dirges.kaleidoscope.grilling.pantry.PotSeasonings;
import com.dirges.kaleidoscope.grilling.pantry.OilPotState;
import com.dirges.kaleidoscope.grilling.consumption.GrillingListener;
import com.dirges.kaleidoscope.grilling.pantry.SeasoningData;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.cookery.stations.PotController;
import com.dirges.kaleidoscope.cookery.stations.StockpotController;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.World;
import org.bukkit.Bukkit;
import net.kyori.adventure.text.Component;
import com.dirges.kaleidoscope.cookery.world.HeatSourceUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.inventory.ItemStack;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.BooleanSupplier;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;

/** CE saves this alongside the untouched kitchen controller, including while the addon is disabled. */
public final class CookeryCompanionController extends BlockEntityController {
    private static final String DATA = "kaleidoscope_grilling:cookery";
    private final KaleidoscopeGrillingPlugin plugin;
    private final BlockEntityController delegate;
    private final BlockEntityController kitchen;
    private final PotSeasonings state = new PotSeasonings();
    public record HudData(int stage,boolean heat,boolean hasOil,String oil,List<Component> ingredients,boolean seasoned,boolean integration){ }
    public HudData hudData(){
        if(!plugin.isEnabled()||blockEntity.world==null||!blockEntity.isValid()||!(kitchen instanceof PotController pot))return null;
        World world=(World)blockEntity.world.world().platformWorld();var pos=blockEntity.pos;if(!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4))return null;
        boolean heat=pos.y()>world.getMinHeight()&&HeatSourceUtils.isHeatSource(blockEntity.world.world().minecraftWorld(),LocationUtils.toBlockPos(new BlockPos(pos.x(),pos.y()-1,pos.z())));
        var names=pot.ingredients().stream().filter(item->!item.isEmpty()).map(item->com.dirges.kaleidoscope.runtime.util.ItemData.name(((ItemStack)item.platformItem()))).toList();
        return new HudData(pot.stage().ordinal(),heat,pot.hasOil(),state.oil(),names,!state.seasoning().isEmpty(),enabled());
    }
    public CookeryCompanionController(BlockEntity entity, BlockEntityController delegate, BlockEntityController kitchen, KaleidoscopeGrillingPlugin plugin) {
        super(entity); this.delegate = delegate; this.kitchen = kitchen; this.plugin = plugin;
    }
    @Override public <C> C get(Class<C> type, int order) {
        C original = delegate.get(type, order); if (original != null) return original;
        int count = 0; while (delegate.get(type, count) != null) count++;
        return order == count && type.isInstance(this) ? type.cast(this) : null;
    }
    @Override public <C> C getAt(Class<C> type, int index) {
        C original = delegate.getAt(type, index); if (original != null) return original;
        int count = 0; while (delegate.getAt(BlockEntityController.class, count) != null) count++;
        return index == count && type.isInstance(this) ? type.cast(this) : null;
    }
    @Override public <C> void let(Class<C> type, int order, Consumer<C> action) { C value = get(type, order); if (value != null) action.accept(value); }
    @Override public <C, V> V let(Class<C> type, int order, Function<C, V> action) { C value = get(type, order); return value == null ? null : action.apply(value); }
    @Override public <C> void let(Class<C> type, Consumer<C> action) { delegate.let(type, action); if (type.isInstance(this)) action.accept(type.cast(this)); }
    @Override public boolean hasElement() { return delegate.hasElement(); }
    @Override public void gatherElements(Consumer<BlockEntityElement> action) { delegate.gatherElements(action); }
    @Override public void preBlockStateChange(ImmutableBlockState state) { delegate.preBlockStateChange(state); }
    @Override public void loadCustomDataFromItem(Item item) { delegate.loadCustomDataFromItem(item); }
    @Override public void onUnload() { delegate.onUnload(); }
    @Override public void onRemove() { delegate.onRemove(); }
    private boolean enabled() { return plugin.isEnabled() && plugin.getConfig().getBoolean("hot-food.cookery-integration", true); }
    private void dirty() { if (blockEntity.world != null) blockEntity.world.blockEntityChanged(blockEntity.pos); }
    public void oil(String type) { state.oil(type); dirty(); }
    public BooleanSupplier prepareSeason(List<String> values) {
        var ingredients=List.copyOf(values);var before=new CompoundTag();saveCustomData(before);
        return ()->{
            var current=new CompoundTag();saveCustomData(current);
            if(!before.equals(current))return false;
            var previous=state.seasoning();state.seasoning(ingredients);
            try{dirty();}catch(RuntimeException failure){state.seasoning(previous);throw failure;}
            return true;
        };
    }
    public void resetPot() { state.resetPot(); dirty(); }
    public ItemStack serve(ItemStack source) { return decorate(source, true); }
    private ItemStack decorate(ItemStack source, boolean heat) {
        ItemStack dish = source.clone();
        if (!enabled() || dish.isEmpty()) return dish;
        if (heat) {
            int ticks = kitchen instanceof StockpotController ? 1200 : plugin.oils().heatTicks(
                    state.oil().isEmpty() || state.oil().equals("default") ? OilPotState.Type.FAT : OilPotState.Type.of(state.oil()));
            GrillingListener.setHeat(dish, ((World) blockEntity.world.world().platformWorld()).getGameTime() + ticks);
        }
        if (!state.seasoning().isEmpty()) SeasoningData.ingredients(dish, state.seasoning());
        return dish;
    }
    @Override public void onLoad() { delegate.onLoad(); }

    /** Called once, before the kitchen publishes a new batch to renderers or players. */
    public Item prepared(Item result) {
        if (!enabled()) return result;
        boolean heat = kitchen instanceof PotController ? !state.oil().isEmpty() : !state.seasoning().isEmpty();
        if (!heat && state.seasoning().isEmpty()) return result;
        return ItemStackUtils.wrap(decorate((ItemStack) result.platformItem(), heat));
    }
    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState block) {
        BlockEntityTicker<BlockEntityController> original = delegate.createBlockEntityTicker(world, block);
        return original == null ? null : createTickerHelper((BlockEntityTicker<CookeryCompanionController>)
                (level, pos, state, controller) -> original.tick(level, pos, state, delegate));
    }
    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createAsyncBlockEntityTicker(CEWorld world, ImmutableBlockState block) {
        BlockEntityTicker<BlockEntityController> original = delegate.createAsyncBlockEntityTicker(world, block);
        return original == null ? null : createTickerHelper((BlockEntityTicker<CookeryCompanionController>) (level, pos, state, controller) -> original.tick(level, pos, state, delegate));
    }
    @Override public void saveCustomData(CompoundTag tag) {
        delegate.saveCustomData(tag);
        CompoundTag data = new CompoundTag(); data.putInt("version", 1); data.putString("oil", state.oil());
        data.putString("seasoning", String.join("\n", state.seasoning())); tag.put(DATA, data);
    }
    @Override public void loadCustomData(CompoundTag tag) {
        delegate.loadCustomData(tag);
        CompoundTag data = tag.getCompound(DATA); if (data == null) return;
        if (data.getInt("version", 1) != 1) throw new IllegalArgumentException("Unsupported cookery companion data version");
        state.oil(data.getString("oil", "")); String values = data.getString("seasoning", "");
        state.seasoning(values.isEmpty() ? List.of() : List.of(values.split("\n", -1)));
    }
}
