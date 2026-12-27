package com.dirges.kaleidoscope.grilling.rack;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import com.dirges.kaleidoscope.runtime.block.entity.render.FunctionalBlockModel;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.world.BukkitContainer;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftInventoryProxy;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.joml.Vector3f;
import java.util.*;

public final class AdvancedRackController extends BlockEntityController implements InventoryHolder {
    private static final String DATA="grilling_advanced_rack";
    private final KaleidoscopeGrillingPlugin plugin;
    private final ItemStack[] items=new ItemStack[9],filters=new ItemStack[9];
    private final ItemStack[] removed=new ItemStack[9];
    private final List<HumanEntity> viewers=new java.util.concurrent.CopyOnWriteArrayList<>();
    private record SoundMenu(InventoryView view,Object menu){ }
    private final Map<UUID,SoundMenu> soundMenus=new java.util.concurrent.ConcurrentHashMap<>();
    private final ItemDisplaySlots display;
    private final FunctionalBlockModel model;
    private final Object container;
    private final Inventory inventory;
    private final RackContainer storage=new RackContainer();
    private AdvancedRackMenuView menuView;
    private ItemStack template;
    private ItemStack[] checkedItems,checkedFilters;
    private long checkedGeneration=-1;
    private boolean dirty=true,suppressDrops,soundFailed,removalPending;
    private volatile boolean destroyed,loaded;
    private long generation=-1;
    private Direction facing=Direction.SOUTH;
    public AdvancedRackController(BlockEntity entity,KaleidoscopeGrillingPlugin plugin) {
        super(entity);this.plugin=plugin;Arrays.fill(items,ItemStack.empty());Arrays.fill(filters,ItemStack.empty());
        display=new ItemDisplaySlots(plugin,entity.pos,3);model=new FunctionalBlockModel(plugin,entity.pos);container=CraftEngine.instance().platform().createContainer(storage);inventory=CraftInventoryProxy.INSTANCE.newInstance(container);
    }
    public Location location(){return new Location((org.bukkit.World)blockEntity.world.world().platformWorld(),blockEntity.pos.x()+.5,blockEntity.pos.y()+.5,blockEntity.pos.z()+.5);}
    public boolean valid(){return !destroyed&&loaded&&plugin.isEnabled()&&blockEntity.world!=null&&Bukkit.isOwnedByCurrentRegion((org.bukkit.World)blockEntity.world.world().platformWorld(),blockEntity.pos.x()>>4,blockEntity.pos.z()>>4)&&blockEntity.isValid()&&!CraftEngine.instance().isReloading();}
    public boolean accessible(Player player){return valid()&&Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==location().getWorld()&&player.getGameMode()!=GameMode.SPECTATOR&&player.getLocation().distanceSquared(location())<=64;}
    public Object container(){return valid()?container:null;}
    @Override public Inventory getInventory(){return inventory;}
    public boolean isInventory(Inventory view){return inventory.equals(view)||menuView!=null&&menuView.getInventory().equals(view);}
    public int logicalSlot(Inventory view,int raw){return inventory.equals(view)?raw>=0&&raw<9?raw:-1:menuView!=null&&menuView.getInventory().equals(view)?RackMenuSlots.storage(raw):-1;}
    ItemStack preview(int cell){return items[cell].isEmpty()?filters[cell]:ItemStack.empty();}
    public boolean accepts(int slot, ItemStack item) {
        return slot >= 0 && slot < items.length && !item.isEmpty() && valid() && fits(slot, item);
    }

    private boolean fits(int slot, ItemStack item) {
        return plugin.rackItems().accepts(slot, item)
                && (filters[slot].isEmpty() || AdvancedRackItems.sameCategory(filters[slot], item));
    }

    // Keep the filter after a compartment is emptied. Only a first insertion binds it.
    private final class Draft {
        final ItemStack[] stacks = items.clone();
        final ItemStack[] bindings = filters.clone();
        int changedSlots;

        void replace(int slot, ItemStack stack) {
            stacks[slot] = stack;
            if (bindings[slot].isEmpty() && !stack.isEmpty()) bindings[slot] = stack.asOne();
            changedSlots |= 1 << slot;
        }

        int insert(ItemStack source) {
            int left = source.getAmount();
            int empty = 0;
            for (int i = 0; i < stacks.length && left > 0; i++) {
                if (stacks[i].isEmpty()) {
                    empty |= 1 << i;
                    continue;
                }
                int room = RackStackTransfers.room(stacks[i], source);
                if (room == 0 || !fits(i, source)) continue;
                int moved = Math.min(left, room);
                replace(i, source.asQuantity(stacks[i].getAmount() + moved));
                left -= moved;
            }
            while (empty != 0 && left > 0) {
                int slot = Integer.numberOfTrailingZeros(empty);
                empty &= empty - 1;
                if (!fits(slot, source)) continue;
                int moved = Math.min(left, source.getMaxStackSize());
                replace(slot, source.asQuantity(moved));
                left -= moved;
            }
            return left;
        }

        void prepare() {
            validatePacked(stacks, bindings);
            for (int mask = changedSlots; mask != 0; mask &= mask - 1) {
                int slot = Integer.numberOfTrailingZeros(mask);
                stacks[slot] = craft(stacks[slot]);
                bindings[slot] = craft(bindings[slot]);
            }
        }

        void commit() {
            for (int mask = changedSlots; mask != 0; mask &= mask - 1) {
                int slot = Integer.numberOfTrailingZeros(mask);
                items[slot] = stacks[slot];
                filters[slot] = bindings[slot];
                removed[slot] = null;
            }
            changed();
        }
    }

    public boolean preflight(Map<Integer, ItemStack> changes) {
        if (!valid()) return false;
        Draft draft = new Draft();
        for (var entry : changes.entrySet()) {
            int slot = entry.getKey();
            ItemStack item = entry.getValue();
            if (slot < 0 || slot >= items.length || (!item.isEmpty()
                    && (item.getAmount() > item.getMaxStackSize() || !fits(slot, item)))) return false;
            draft.replace(slot, item);
        }
        try {
            validatePacked(draft.stacks, draft.bindings);
            return true;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private void changed(){dirty=true;if(menuView!=null)menuView.changed();if(blockEntity.world!=null)blockEntity.world.blockEntityChanged(blockEntity.pos);}
    public Direction facing(){return facing;}
    public void facing(Direction value){if(value!=null&&value.axis().isHorizontal()&&facing!=value){facing=value;changed();}}
    public void clearFilter(int slot){if(valid()&&slot>=0&&slot<9&&items[slot].isEmpty()&&!filters[slot].isEmpty()){filters[slot]=ItemStack.empty();changed();}}
    public void open(Player player){
        if(!accessible(player))return;if(menuView==null)menuView=new AdvancedRackMenuView(this,storage);var view=player.openInventory(menuView.getInventory());if(view==null)return;view.setTitle("高级厨具架");Object menu=AdvancedRackFeedback.menu(player,view);
        if(!accessible(player)||menu==null)return;
        try{AdvancedRackMenuSlots.protect(menu);title(player);}catch(RuntimeException|LinkageError error){if(player.getOpenInventory()==view)player.closeInventory();throw error;}
        var watched=new SoundMenu(view,menu);var previous=soundMenus.put(player.getUniqueId(),watched);if(previous!=null&&previous.menu!=menu)AdvancedRackFeedback.forget(previous.menu);AdvancedRackFeedback.track(menu,this,player,plugin);
        if(!accessible(player)||player.getOpenInventory()!=view||soundMenus.get(player.getUniqueId())!=watched){soundMenus.remove(player.getUniqueId(),watched);AdvancedRackFeedback.forget(menu);}
    }
    private static void title(Player player){var engine=CraftEngine.instance();var image=engine.fontManager().imageById(net.momirealms.craftengine.core.util.Key.of("kaleidoscope_grilling:advanced_rack_menu"));if(image.isEmpty())return;
        var text=net.momirealms.craftengine.core.util.AdventureHelper.miniMessage().deserialize(engine.fontManager().createMiniMessageOffsets(-8)).append(image.get().componentAt(0,0)).color(net.momirealms.craftengine.libraries.adventure.text.format.NamedTextColor.WHITE);
        engine.guiManager().updateInventoryTitle(net.momirealms.craftengine.bukkit.api.BukkitAdaptor.adapt(player),text);player.updateInventory();}
    public void closeSound(Player player,InventoryView view){var watched=soundMenus.get(player.getUniqueId());if(watched!=null&&watched.view==view&&soundMenus.remove(player.getUniqueId(),watched))AdvancedRackFeedback.forget(watched.menu);}
    public int itemCount(){int count=0;for(var item:items)count+=item.getAmount();return count;}
    public void feedback(int before){int after=itemCount();if(after>before)playPlaceSound();else if(after<before)playPickupSound();}
    public void playPlaceSound(){sound("minecraft:entity.item_frame.add_item");}
    public void playPickupSound(){sound("minecraft:entity.item_frame.remove_item");}
    private void sound(String id){if(!valid())return;try{var at=location();at.getWorld().playSound(at,id,SoundCategory.BLOCKS,1,1);}catch(RuntimeException error){if(!soundFailed){soundFailed=true;plugin.getLogger().log(java.util.logging.Level.WARNING,"Rack transfer committed but its sound failed",error);}}}
    public void suppressDrops(boolean value){suppressDrops=value;}
    public AdvancedRackData.Contents contents(){return new AdvancedRackData.Contents(Arrays.asList(items),Arrays.asList(filters));}
    public BlockPos pos(){return blockEntity.pos;}
    boolean matches(AdvancedRackData.Contents before){return valid()&&RackStackTransfers.same(Arrays.asList(items),before.items())&&RackStackTransfers.same(Arrays.asList(filters),before.filters());}
    void applyDraft(AdvancedRackData.Contents before,AdvancedRackData.Contents after){if(!matches(before))throw new ConcurrentModificationException("Rack changed during transfer");restore(after);}
    private void restore(AdvancedRackData.Contents data){for(int i=0;i<9;i++){items[i]=craft(data.items().get(i));filters[i]=data.filters().get(i).isEmpty()&& !items[i].isEmpty()?items[i].asOne():craft(data.filters().get(i));}Arrays.fill(removed,null);changed();}
    private static ItemStack craft(ItemStack item){return item.isEmpty()?ItemStack.empty():ItemStackUtils.ensureCraftItemStack(item.clone());}
    public int insertFromPlayer(Player player, int playerSlot) {
        if (playerSlot < 0 || playerSlot >= 36 || !accessible(player)) return 0;
        var inventory = player.getInventory();
        var source = inventory.getItem(playerSlot);
        if (source == null || source.isEmpty()) return 0;
        Draft draft = new Draft();
        int left = draft.insert(source);
        int moved = source.getAmount() - left;
        if (moved == 0) return 0;
        draft.prepare();
        inventory.setItem(playerSlot, left == 0 ? ItemStack.empty() : source.asQuantity(left));
        draft.commit();
        playPlaceSound();
        return moved;
    }

    private static boolean sameMetadata(ItemStack[] first,ItemStack[] second){if(first==null)return false;for(int i=0;i<9;i++)if(first[i].isEmpty()!=second[i].isEmpty()||!first[i].isEmpty()&&!first[i].isSimilar(second[i]))return false;return true;}
    private void validatePacked(ItemStack[] next,ItemStack[] nextFilters) {
        if(checkedGeneration==plugin.contentGeneration()&&sameMetadata(checkedItems,next)&&sameMetadata(checkedFilters,nextFilters))return;
        ItemStack base=template==null?Items.create(AdvancedRackData.ID,1):template;if(base==null)throw new IllegalStateException("Rack item definition unavailable");
        // Check maximum counts once per metadata change, rather than serializing nine cells on every hopper query.
        var maximum=Arrays.stream(next).map(item->item.isEmpty()?ItemStack.empty():item.asQuantity(item.getMaxStackSize())).toList();
        AdvancedRackData.write(base,new AdvancedRackData.Contents(maximum,Arrays.asList(nextFilters)));
        checkedItems=Arrays.stream(next).map(item->item.isEmpty()?ItemStack.empty():item.asOne()).toArray(ItemStack[]::new);checkedFilters=Arrays.stream(nextFilters).map(AdvancedRackController::craft).toArray(ItemStack[]::new);checkedGeneration=plugin.contentGeneration();
    }
    private void set(int slot,ItemStack item) {
        ItemStack value=craft(item);if(!value.isEmpty()&&(!accepts(slot,value)||value.getAmount()>value.getMaxStackSize())&&!value.equals(removed[slot]))throw new IllegalArgumentException("Invalid rack item");
        ItemStack filter=filters[slot].isEmpty()&&!value.isEmpty()?value.asOne():filters[slot];
        if(!value.isEmpty()&&!value.equals(removed[slot])){var next=items.clone();var nextFilters=filters.clone();next[slot]=value;nextFilters[slot]=filter;validatePacked(next,nextFilters);}
        items[slot]=value;filters[slot]=craft(filter);removed[slot]=null;changed();
    }
    @Override public void loadCustomDataFromItem(Item item){var stack=(ItemStack)item.platformItem();var contents=AdvancedRackData.read(stack.asOne());template=stack.asOne();com.dirges.kaleidoscope.runtime.item.component.Components.unset(template,com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes.CONTAINER);checkedItems=null;restore(contents);}
    @Override public void saveCustomData(CompoundTag tag){var data=new CompoundTag();data.putInt("version",1);data.putString("items",Base64.getEncoder().encodeToString(ItemStack.serializeItemsAsBytes(Arrays.asList(items))));data.putString("filters",Base64.getEncoder().encodeToString(ItemStack.serializeItemsAsBytes(Arrays.asList(filters))));if(template!=null)data.putString("template",Base64.getEncoder().encodeToString(template.serializeAsBytes()));data.putString("facing",facing.name());tag.put(DATA,data);}
    private static byte[] bytes(CompoundTag data,String key){String value=data.getString(key,"");if(value.length()>3_000_000)throw new IllegalArgumentException("Oversized rack data");return Base64.getDecoder().decode(value);}
    @Override public void loadCustomData(CompoundTag tag){var data=tag.getCompound(DATA);if(data==null)return;if(data.getInt("version",0)!=1)throw new IllegalArgumentException("Unknown rack data version");
        var contents=new AdvancedRackData.Contents(Arrays.asList(ItemStack.deserializeItemsFromBytes(bytes(data,"items"))),Arrays.asList(ItemStack.deserializeItemsFromBytes(bytes(data,"filters"))));
        try{var loadedFacing=Direction.valueOf(data.getString("facing","SOUTH"));if(loadedFacing.axis().isHorizontal())facing=loadedFacing;}catch(IllegalArgumentException ignored){facing=Direction.SOUTH;}
        ItemStack base=data.containsKey("template")?ItemStack.deserializeBytes(bytes(data,"template")):null;if(base!=null&&!Items.id(base).equals(AdvancedRackData.ID))throw new IllegalArgumentException("Invalid rack template");template=base;checkedItems=null;restore(contents);}
    @Override public boolean hasElement(){return true;}
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer){consumer.accept(display);if(blockEntity.blockState.getProperty("spice_level")==null)consumer.accept(model.display);}
    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world,ImmutableBlockState state){return createTickerHelper((BlockEntityTicker<AdvancedRackController>)(level,pos,block,value)->value.tick());}
    @Override public void preBlockStateChange(ImmutableBlockState state){dirty=true;}
    private void tick() {
        if (removalPending) {
            Arrays.fill(removed, null);
            removalPending = false;
        }
        if (!dirty && generation == plugin.contentGeneration()) return;
        if (!valid()) return;
        generation = plugin.contentGeneration();
        dirty = false;
        int level=RackSlotPolicy.spiceLevel(Arrays.stream(items).map(item->!item.isEmpty()).toList());var state=blockEntity.blockState;var property=state.<Integer>getProperty("spice_level");
        if(property!=null&&state.get(property)!=level)blockEntity.world.world().setBlockState(blockEntity.pos.x(),blockEntity.pos.y(),blockEntity.pos.z(),state.with(property,level),UpdateFlags.UPDATE_ALL);
        var frame=new ArrayList<ItemDisplaySlots.Draw>();int hook=0;
        if(property==null)model.update("show:kaleidoscope_grilling/advanced_rack/"+level,switch(facing){case EAST->90;case SOUTH->180;case WEST->270;default->0;});
        for(int slot=5;slot<9&&hook<3;slot++)if(!items[slot].isEmpty()){var pose=RackSlotPolicy.hook(facing,hook++);frame.add(new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(ItemStackUtils.wrap(items[slot].asOne()),new Vector3f(.75f),pose.rotation(),(byte)8,-1),pose.translation()));}
        display.publish(frame);
        plugin.rackShortcuts().refresh(this);
    }
    @Override public void onLoad(){loaded=true;display.activate();if(blockEntity.blockState.getProperty("spice_level")==null)model.display.activate();else model.display.deactivate();plugin.rackShortcuts().register(this,true);dirty=true;tick();}
    public void closeViews(){var owner=net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine.instance().javaPlugin();if(owner.isEnabled())for(var viewer:List.copyOf(viewers))if(viewer instanceof Player player)net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(owner,task->{if(isInventory(player.getOpenInventory().getTopInventory()))player.closeInventory();},null);}
    @Override public void onUnload(){loaded=false;for(var watched:soundMenus.values())AdvancedRackFeedback.forget(watched.menu);soundMenus.clear();display.deactivate();model.display.deactivate();plugin.rackShortcuts().register(this,false);closeViews();viewers.clear();}
    @Override public void onRemove(){if(destroyed)return;destroyed=true;onUnload();if(!suppressDrops&&blockEntity.world!=null&&Boolean.TRUE.equals(location().getWorld().getGameRuleValue(GameRule.DO_TILE_DROPS))){var base=template==null?Items.create(AdvancedRackData.ID,1):template;if(base!=null)location().getWorld().dropItem(location(),AdvancedRackData.write(base,contents()));else for(var item:items)if(!item.isEmpty())location().getWorld().dropItem(location(),item.clone());}Arrays.fill(items,ItemStack.empty());}
    private final class RackContainer implements BukkitContainer,WorldlyContainer {
        @Override public int containerSize(){return 9;}
        @Override public boolean isEmpty(){return !valid()||Arrays.stream(items).allMatch(ItemStack::isEmpty);}
        @Override public Item getItem(int slot){return valid()&&slot>=0&&slot<9&&!items[slot].isEmpty()?ItemStackUtils.wrap(items[slot]):Item.empty();}
        @Override public Item removeItem(int slot,int amount){if(!valid()||slot<0||slot>=9||amount<=0||items[slot].isEmpty())return Item.empty();var before=items[slot].clone();int count=Math.min(amount,before.getAmount());items[slot]=count==before.getAmount()?ItemStack.empty():craft(before.asQuantity(before.getAmount()-count));removed[slot]=before;removalPending=true;changed();return ItemStackUtils.wrap(before.asQuantity(count));}
        @Override public Item removeItemNoUpdate(int slot){return removeItem(slot,Integer.MAX_VALUE);}
        @Override public void setItem(int slot,Item item){if(valid()&&slot>=0&&slot<9)set(slot,item.isEmpty()?ItemStack.empty():(ItemStack)item.platformItem());}
        @Override public int maxStackSize(){return 99;}
        @Override public void setMaxStackSize(int count){ }
        @Override public void setChanged(){if(valid())changed();}
        @Override public boolean stillValid(net.momirealms.craftengine.core.entity.player.Player player){return accessible((Player)player.platformPlayer());}
        @Override public void clearContent(){if(valid()){Arrays.fill(items,ItemStack.empty());changed();}}
        @Override public List<Item> contents(){var list=new ArrayList<Item>();for(int i=0;i<9;i++)list.add(getItem(i));return list;}
        @Override public WorldPosition position(){return blockEntity.world==null?null:new WorldPosition(blockEntity.world.world(),blockEntity.pos.x(),blockEntity.pos.y(),blockEntity.pos.z());}
        @Override public int[] getSlotsForFace(Direction direction){return valid()?new int[]{0,1,2,3,4,5,6,7,8}:new int[0];}
        @Override public boolean canPlaceItem(int slot,Item item){return !item.isEmpty()&&accepts(slot,(ItemStack)item.platformItem())&&preflight(Map.of(slot,((ItemStack)item.platformItem()).asQuantity(item.maxStackSize())));}
        @Override public boolean canPlaceItemThroughFace(int slot,Item item,Direction direction){return canPlaceItem(slot,item);}
        @Override public boolean canTakeItemThroughFace(int slot,Item item,Direction direction){return valid()&&slot>=0&&slot<9;}
        @Override public void onOpen(HumanEntity player){viewers.add(player);}
        @Override public void onClose(HumanEntity player){viewers.remove(player);}
        @Override public List<HumanEntity> getViewers(){return viewers;}
        @Override public InventoryHolder getOwner(){return AdvancedRackController.this;}
    }
}
