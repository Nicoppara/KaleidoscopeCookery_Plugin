package com.dirges.kaleidoscope.worldliquor.freezer;

import com.dirges.kaleidoscope.runtime.compat.WorldGameRules;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.PreparedPlayerOutput;
import com.dirges.kaleidoscope.worldliquor.bootstrap.KaleidoscopeWorldLiquorPlugin;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.bukkit.world.BukkitContainer;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.*;
import com.dirges.kaleidoscope.runtime.block.entity.StationStorage;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftInventoryProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.GameMode;
import org.bukkit.inventory.*;
import org.bukkit.entity.*;
import org.bukkit.event.block.BlockRedstoneEvent;
import net.kyori.adventure.text.Component;
import java.util.*;
import java.util.function.BooleanSupplier;

/** One item per input slot; automation callbacks only mark state dirty and never start a batch reentrantly. */
public final class FreezerController extends BlockEntityController {
    private static final int[] SLOTS_EMPTY = new int[0];
    private static final int[] SLOTS_OUTPUT = new int[] { 4 };
    private static final int[] SLOTS_INPUT = new int[] { 0, 1, 2, 3 };
    private final KaleidoscopeWorldLiquorPlugin plugin;
    private final FreezerState state = new FreezerState();
    private final ItemStack[] inputs = {ItemStack.empty(),ItemStack.empty(),ItemStack.empty(),ItemStack.empty()};
    private ItemStack product = ItemStack.empty();
    private final FreezerContents contents;
    private final Object container;
    private final Inventory inventory;
    private final int chunkX, chunkZ;
    private boolean matchDirty=true, renderDirty=true, suppressDrops, powered, initialized, delivering;
    private long recipeVersion=-1, revision;
    private int lastSignal=-1, saveCounter;
    private FreezerRecipe matched;
    private org.bukkit.World cachedWorld;
    private Location cachedLocation;
    public FreezerController(BlockEntity entity, KaleidoscopeWorldLiquorPlugin plugin) {
        super(entity); this.plugin=plugin; this.chunkX=entity.pos.x()>>4; this.chunkZ=entity.pos.z()>>4; contents=new FreezerContents(plugin,entity.pos);
        container=CraftEngine.instance().platform().createContainer(new Container()); inventory=CraftInventoryProxy.INSTANCE.newInstance(container);
    }
    private org.bukkit.World world() {
        org.bukkit.World current=(org.bukkit.World)blockEntity.world.world().platformWorld();
        if (cachedWorld!=current) { cachedWorld=current; cachedLocation=null; }
        return current;
    }
    public Location location() {
        org.bukkit.World current=world();
        if (cachedLocation==null) cachedLocation=new Location(current,blockEntity.pos.x()+.5,blockEntity.pos.y()+.5,blockEntity.pos.z()+.5);
        return cachedLocation;
    }
    private boolean sourceOwned() {
        if (!plugin.isEnabled() || blockEntity.world == null || !blockEntity.isValid()) return false;
        org.bukkit.World current=world();
        return current.isChunkLoaded(chunkX,chunkZ)
                && Bukkit.isOwnedByCurrentRegion(current,chunkX,chunkZ)
                && blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos,false)==blockEntity
                && blockEntity.world.getBlockStateAtIfLoaded(blockEntity.pos)==blockEntity.blockState;
    }
    public boolean owned() { return !delivering && sourceOwned(); }
    private Object level() { return blockEntity.world.world().minecraftWorld(); }
    private Object pos() { return LocationUtils.toBlockPos(blockEntity.pos); }
    public boolean open() { return blockEntity.blockState.get(blockEntity.blockState.<Boolean>getProperty("open")); }
    public String fluid() { return state.fluid(); }
    public int fluidAmount() { return state.amount(); }
    public boolean working() { return state.working(); }
    public boolean hasOutput() { return state.hasOutput(); }
    public int remainingTicks() { return state.remaining(); }
    public int totalTicks() { return state.batch() == null ? 0 : state.batch().ticks(); }
    public int outputCount() { return state.output(); }
    public int batchMaxCount() { return state.batch() == null ? 0 : state.batch().count(); }
    public ItemStack snapshotProduct() { return product.isEmpty() ? ItemStack.empty() : product.clone(); }
    public Set<String> requiredCarriers() { return state.batch() == null ? Set.of() : state.batch().carriers(); }
    public List<ItemStack> snapshotInputs() {
        List<ItemStack> list = new ArrayList<>(4);
        for (ItemStack item : inputs) {
            if (!item.isEmpty()) list.add(item.clone());
        }
        return list;
    }
    public ItemStack previewMatchedOutput() {
        if (!owned() || !state.mutable()) return ItemStack.empty();
        if (matchDirty) match();
        if (matched == null) return ItemStack.empty();
        ItemStack result = Items.create(matched.result(), matched.count());
        return result == null ? ItemStack.empty() : result;
    }
    public int signal() { int filled=0; for (ItemStack item:inputs) if (!item.isEmpty()) filled++; return state.signal(filled); }
    public Object container() { return owned() && !state.working() ? container : null; }
    private void changed() { revision++; matchDirty=true; renderDirty=true; if (blockEntity.world!=null) blockEntity.world.blockEntityChanged(blockEntity.pos); }
    private boolean set(boolean open) {
        ImmutableBlockState current=blockEntity.blockState;
        ImmutableBlockState next=current.with(current.<Boolean>getProperty("open"),open);
        var workingProp=next.<Boolean>getProperty("working");
        if (workingProp!=null) next=next.with(workingProp,state.working());
        if (next==current) return true;
        return LevelWriterProxy.INSTANCE.setBlock(level(),pos(),next.customBlockState().minecraftState(),UpdateFlags.UPDATE_ALL);
    }
    private boolean blocked() {
        return com.dirges.kaleidoscope.worldliquor.freezer.FreezerNative.blocked(level(),pos());
    }
    public boolean acceptsTap(String fluid) { return owned() && open() && state.fill(fluid,1000,true)>0; }
    public boolean fillTap(String fluid) { if (!acceptsTap(fluid)) return false; state.fill(fluid,1000,false); changed(); return true; }
    public int fill(String fluid,int amount,boolean simulate) {
        if (!owned()) return 0;
        java.util.Objects.requireNonNull(fluid, "fluid");
        int filled=state.fill(fluid,amount,simulate); if (!simulate && filled>0) changed(); return filled;
    }
    private void match() {
        if (!matchDirty || !state.mutable()) return;
        List<String> ids=new ArrayList<>(); for (ItemStack item:inputs) if (!item.isEmpty()) ids.add(Items.id(item));
        matched=plugin.freezerRecipes().match(state.fluid(),state.amount(),ids); matchDirty=false;
    }
    private boolean begin() {
        if (!state.mutable()) return false;
        match(); if (matched==null) return false;
        ItemStack result=Items.create(matched.result(),1); if (result==null) { matched=null; return false; }
        if (!state.begin(matched)) return false;
        product=result; Arrays.fill(inputs,ItemStack.empty()); changed(); set(false); return true;
    }
    public boolean interact(Player player, EquipmentSlot hand) {
        if (delivering) return true;
        if (!owned() || !Bukkit.isOwnedByCurrentRegion(player) || player.getWorld() != world()) return false;
        if (state.working()) {
            message(player, "remaining_time", Component.text(state.remaining() / 20));
            return true;
        }
        if (player.isSneaking()) {
            toggleLid(player);
            return true;
        }
        if (!open()) return false;
        ItemStack held = player.getInventory().getItem(hand).clone();
        if (state.hasOutput()) return collect(player, hand, held);
        if (held.isEmpty()) return returnIngredient(player);
        ContainerSwap swap = fluidAction(held);
        if (swap != null) return exchangeFluid(player, hand, swap);
        return addIngredient(player, hand, held);
    }

    private static void message(Player player, String key, Component... args) {
        player.sendActionBar(Component.translatable("message.kaleidoscope_world_liquor.freezer." + key, args));
    }

    private void toggleLid(Player player) {
        if (open()) {
            if (begin()) message(player, "start_crafting");
            else {
                set(false);
                changed();
            }
            sound("minecraft:block.barrel.close");
        } else if (blocked()) {
            message(player, "blocked");
        } else {
            set(true);
            changed();
            sound("minecraft:block.barrel.open");
        }
    }

    private boolean collect(Player player, EquipmentSlot hand, ItemStack held) {
        Set<String> carriers = state.batch().carriers();
        if (!carriers.isEmpty() && !carriers.contains(Items.id(held))) {
            message(player, "need_item", carrierLabel(carriers));
            return true;
        }
        EquipmentSlot cost = carriers.isEmpty() ? null : hand;
        if (deliver(player, List.of(product.asOne()), cost, () -> state.take(1))) sound("minecraft:entity.item.pickup");
        return true;
    }

    private boolean returnIngredient(Player player) {
        for (int i = inputs.length - 1; i >= 0; i--) {
            if (inputs[i].isEmpty()) continue;
            int slot = i;
            if (deliver(player, List.of(inputs[i].clone()), null, () -> inputs[slot] = ItemStack.empty()))
                sound("minecraft:entity.item_frame.remove_item");
            break;
        }
        return true;
    }

    private boolean addIngredient(Player player, EquipmentSlot hand, ItemStack held) {
        for (int i = 0; i < inputs.length; i++) {
            if (!inputs[i].isEmpty()) continue;
            int slot = i;
            var remainder = held.asQuantity(held.getAmount() - 1);
            var ingredient = held.asOne();
            boolean accepted = transfer(player, () -> inputs[slot] = ingredient,
                    (allowed, commit) -> PreparedPlayerOutput.replaceHand(player, hand, held, remainder, List.of(), plugin, allowed, commit));
            if (accepted) sound("minecraft:entity.item_frame.add_item");
            return true;
        }
        return false;
    }

    private record ContainerSwap(String item, String sound, Runnable commit) {}

    private ContainerSwap fluidAction(ItemStack held) {
        var fluids = plugin.tavern().barrelFluids();
        String id = Items.id(held);
        boolean milk = held.getType() == org.bukkit.Material.MILK_BUCKET;
        var filled = milk ? null : fluids.filled(id);
        if (milk || filled != null) {
            String liquid = milk ? "minecraft:milk" : filled.fluid();
            int volume = milk ? 1000 : filled.amount();
            if (!liquid.isEmpty() && state.fill(liquid, volume, true) == volume)
                return new ContainerSwap(milk ? "minecraft:bucket" : filled.empty(), "minecraft:item.bucket.empty",
                        () -> state.fill(liquid, volume, false));
        }
        var empty = fluids.empty(id, state.fluid(), state.amount());
        if (empty == null || state.drain(empty.amount(), true) != empty.amount()) return null;
        return new ContainerSwap(empty.filled(), "minecraft:item.bucket.fill", () -> state.drain(empty.amount(), false));
    }

    private boolean exchangeFluid(Player player, EquipmentSlot hand, ContainerSwap swap) {
        ItemStack replacement = Items.create(swap.item(), 1);
        if (replacement == null) return false;
        boolean creative = player.getGameMode() == GameMode.CREATIVE;
        if (deliver(player, creative ? List.of() : List.of(replacement), creative ? null : hand, swap.commit()))
            sound(swap.sound());
        return true;
    }

    private static Component carrierLabel(Set<String> carriers) {
        var builder = Component.text();
        boolean first = true;
        for (String id : carriers) {
            if (!first) {
                builder.append(Component.text("/"));
            }
            first = false;
            ItemStack sample = Items.create(id, 1);
            if (sample != null && !sample.isEmpty()) {
                builder.append(sample.displayName());
            } else {
                builder.append(Component.text(id));
            }
        }
        return builder.build();
    }
    private boolean deliver(Player player,List<ItemStack> rewards,EquipmentSlot hand,Runnable remove) {
        return transfer(player,remove,(allowed,commit)->hand==null?PreparedPlayerOutput.claim(player,rewards,plugin,allowed,commit):PreparedPlayerOutput.exchange(player,hand,rewards.getFirst(),plugin,allowed,commit));
    }
    private boolean transfer(Player player,Runnable remove,java.util.function.BiFunction<BooleanSupplier,BooleanSupplier,Boolean> publish){
        if(!owned())return false;
        long version=revision;var world=blockEntity.world;var block=blockEntity.blockState;
        var before=Arrays.stream(inputs).map(ItemStack::clone).toArray(ItemStack[]::new);var originalProduct=product.clone();String fluid=state.fluid();int amount=state.amount(),remaining=state.remaining(),output=state.output();var batch=state.batch();
        BooleanSupplier same=()->sourceOwned()&&revision==version&&blockEntity.world==world&&blockEntity.blockState==block&&Arrays.equals(before,inputs)&&originalProduct.equals(product)
                &&fluid.equals(state.fluid())&&amount==state.amount()&&remaining==state.remaining()&&output==state.output()&&Objects.equals(batch,state.batch());
        BooleanSupplier allowed=()->same.getAsBoolean()&&Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==world()
                &&BukkitCraftEngine.instance().antiGriefProvider().test(player,Flag.INTERACT,location())&&same.getAsBoolean();
        BooleanSupplier commit=()->{if(!same.getAsBoolean())return false;remove.run();return true;};
        delivering=true;
        try {
            boolean done=publish.apply(allowed,commit);
            if(done)changed();return done;
        } finally { delivering=false; }
    }
    private void sound(String id) { world().playSound(location(),id,1,1); }
    public void powerChanged(boolean value) {
        if (!owned() || value==powered) return;
        var event=new BlockRedstoneEvent(location().getBlock(),powered?15:0,value?15:0);
        if (!event.callEvent() || !blockEntity.isValid()) return;
        value=event.getNewCurrent()>0; if (value==powered) return;
        powered=value; changed();
        if (value && !open()) { if (!state.working() && !blocked()) { set(true); sound("minecraft:block.barrel.open"); } }
        else if (!value && open()) { if (!begin()) set(false); sound("minecraft:block.barrel.close"); }
    }
    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world,ImmutableBlockState state) {
        return createTickerHelper((BlockEntityTicker<FreezerController>)(level,pos,block,controller)->controller.tick());
    }
    private void tick() {
        FreezerRecipes recipes = plugin.freezerRecipes();
        if (recipes == null) return;
        long version = recipes.version();
        boolean reload = version != recipeVersion;
        if (!reload && !renderDirty && !state.working()) {
            if (state.hasOutput() || (!matchDirty && (matched == null || open()))) return;
        }
        if (!owned()) return;
        if (reload) {
            recipeVersion = version;
            matchDirty = true;
            renderDirty = true;
            contents.invalidate();
        }
        if (state.working()) advanceClock();
        else if (state.mutable()) {
            match();
            if (matched != null && !open()) begin();
        }
        render();
    }

    private void advanceClock() {
        if (state.tick()) {
            saveCounter = 0;
            set(false);
            changed();
        } else if (++saveCounter >= 20) {
            saveCounter = 0;
            blockEntity.world.blockEntityChanged(blockEntity.pos);
        }
    }

    private void render() {
        if (!renderDirty || !owned()) return;
        int signal=signal(); if (signal!=lastSignal) { lastSignal=signal; LevelProxy.INSTANCE.updateNeighbourForOutputSignal(level(),pos(),BlockStateUtils.getBlockOwner(blockEntity.blockState.customBlockState().minecraftState())); }
        contents.rebuild(inputs,state.fluid(),state.amount(),state.batch()==null?"":state.batch().texture(),state.output(),state.batch()==null?0:state.batch().count(),blockEntity.blockState.get(blockEntity.blockState.<Direction>getProperty("facing")));
        renderDirty=false;
    }
    @Override public boolean hasElement() { return true; }
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer) { consumer.accept(contents.display); }
    @Override public void preBlockStateChange(ImmutableBlockState state) { revision++; renderDirty=true; }
    @Override public void onLoad() {
        contents.display.activate();
        if (owned()) { if (!initialized) { powered=open() && SignalGetterProxy.INSTANCE.hasNeighborSignal(level(),pos()); initialized=true; } set(open()); render(); }
    }
    @Override public void onUnload() { contents.display.deactivate(); }
    public void suppressDrops(boolean value) { suppressDrops=value; }
    @Override public void onRemove() {
        contents.display.deactivate();
        if (blockEntity.world!=null && !suppressDrops && WorldGameRules.blockDrops(world()))
            for (ItemStack input:inputs) if (!input.isEmpty()) world().dropItem(location(),input);
        Arrays.fill(inputs,ItemStack.empty()); // Source drops unused inputs; fluid and virtual finished/processing contents are discarded.
    }
    @Override public void saveCustomData(CompoundTag tag) {
        var data=new CompoundTag(); data.putInt("version",1); data.putString("fluid",state.fluid()); data.putInt("amount",state.amount());
        data.putInt("remaining",state.remaining()); data.putInt("output",state.output()); data.putBoolean("powered",powered); data.putBoolean("initialized",initialized);
        for (int i=0;i<4;i++) if (!inputs[i].isEmpty()) data.putString("input"+i,encode(inputs[i]));
        if (state.batch()!=null) {
            var batch=state.batch(); data.putString("recipe",batch.recipe()); data.putString("result",batch.result()); data.putInt("count",batch.count());
            data.putInt("ticks",batch.ticks()); data.putString("texture",batch.texture()); data.putString("carriers",String.join("|",batch.carriers())); data.putString("product",encode(product));
        }
        StationStorage.FREEZER.write(tag, data);
    }
    @Override public void loadCustomData(CompoundTag tag) {
        revision++;
        var data=StationStorage.FREEZER.read(tag); if (data==null) return;
        if (data.getInt("version",0)!=1) throw new IllegalArgumentException("Unknown freezer data version");
        ItemStack[] restored=new ItemStack[4];
        for (int i=0;i<4;i++) { restored[i]=data.containsKey("input"+i)?decode(data.getString("input"+i)):ItemStack.empty(); if (restored[i].getAmount()>1) throw new IllegalArgumentException("Too many freezer inputs"); }
        FreezerState.Batch batch=null; ItemStack product=ItemStack.empty();
        if (data.containsKey("recipe")) {
            String carriers=data.getString("carriers","");
            batch=new FreezerState.Batch(data.getString("recipe"),data.getString("result"),data.getInt("count",0),data.getInt("ticks",0),data.getString("texture"),carriers.isEmpty()?Set.of():Set.copyOf(Arrays.asList(carriers.split("\\|"))));
            product=decode(data.getString("product")); if (product.isEmpty() || product.getAmount()!=1) throw new IllegalArgumentException("Invalid frozen freezer product");
        }
        String fluid=data.getString("fluid",""); if (!fluid.isEmpty()) net.momirealms.craftengine.core.util.Key.of(fluid);
        if (batch!=null) {
            net.momirealms.craftengine.core.util.Key.of(batch.recipe()); net.momirealms.craftengine.core.util.Key.of(batch.result()); net.momirealms.craftengine.core.util.Key.of(batch.texture());
            for (String carrier:batch.carriers()) net.momirealms.craftengine.core.util.Key.of(carrier);
        }
        var checked=new FreezerState(); checked.restore(fluid,data.getInt("amount",0),batch,data.getInt("remaining",0),data.getInt("output",0));
        if (checked.working() || checked.hasOutput()) for (ItemStack input:restored) if (!input.isEmpty()) throw new IllegalArgumentException("Busy freezer also owns unconsumed inputs");
        state.restore(fluid,checked.amount(),batch,checked.remaining(),checked.output());
        System.arraycopy(restored,0,inputs,0,4); this.product=product; powered=data.getBoolean("powered",false); initialized=data.getBoolean("initialized",false); matchDirty=renderDirty=true;
    }
    private static String encode(ItemStack item) { return com.dirges.kaleidoscope.runtime.util.Items.encodeBytes(item); }
    private static ItemStack decode(String data) { return com.dirges.kaleidoscope.runtime.util.Items.decodeBytes(data,2_800_000); }
    private final class Container implements BukkitContainer,WorldlyContainer,InventoryHolder {
        @Override public int containerSize() { return 5; }
        @Override public boolean isEmpty() { for (int i=0;i<5;i++) if (!getItem(i).isEmpty()) return false; return true; }
        @Override public Item getItem(int slot) {
            if (!owned() || state.working()) return Item.empty();
            if (slot>=0 && slot<4) return inputs[slot].isEmpty()?Item.empty():ItemStackUtils.wrap(inputs[slot]);
            return slot==4 && state.hasOutput() && state.batch().carriers().isEmpty()?ItemStackUtils.wrap(product.asQuantity(state.output())):Item.empty();
        }
        @Override public Item removeItem(int slot,int amount) {
            if (!owned() || state.working() || amount<=0) return Item.empty();
            if (slot>=0 && slot<4) { ItemStack item=inputs[slot]; if (item.isEmpty()) return Item.empty(); inputs[slot]=ItemStack.empty(); changed(); return ItemStackUtils.wrap(item); }
            if (slot!=4 || !state.hasOutput() || !state.batch().carriers().isEmpty()) return Item.empty();
            int count=state.take(amount); changed(); return ItemStackUtils.wrap(product.asQuantity(count));
        }
        @Override public Item removeItemNoUpdate(int slot) { return removeItem(slot,Integer.MAX_VALUE); }
        @Override public void setItem(int slot,Item item) {
            if (!owned() || state.working()) return;
            ItemStack stack=item.isEmpty()?ItemStack.empty():((ItemStack)item.platformItem()).clone();
            if (slot>=0 && slot<4) { if (stack.getAmount()>1) throw new IllegalArgumentException("Freezer input slots hold one item"); inputs[slot]=stack; }
            else if (slot==4 && state.batch()!=null) { if (!stack.isEmpty() && !stack.isSimilar(product)) throw new IllegalArgumentException("Wrong freezer rollback product"); state.output(stack.getAmount()); }
            else return;
            changed();
        }
        @Override public int maxStackSize() { return 1; }
        @Override public void setMaxStackSize(int size) { }
        @Override public void setChanged() { if (owned()) changed(); }
        @Override public boolean stillValid(net.momirealms.craftengine.core.entity.player.Player player) { return owned() && blockEntity.isValid(); }
        @Override public void clearContent() { if (owned() && !state.working()) { Arrays.fill(inputs,ItemStack.empty()); if (state.batch()!=null) state.output(0); changed(); } }
        @Override public List<Item> contents() { return List.of(getItem(0),getItem(1),getItem(2),getItem(3),getItem(4)); }
        @Override public WorldPosition position() { return blockEntity.world==null?null:new WorldPosition(blockEntity.world.world(),blockEntity.pos.x(),blockEntity.pos.y(),blockEntity.pos.z()); }
        @Override public int[] getSlotsForFace(Direction side) { return !owned() || state.working() ? SLOTS_EMPTY : side == Direction.DOWN && state.hasOutput() ? SLOTS_OUTPUT : SLOTS_INPUT; }
        @Override public boolean canPlaceItem(int slot,Item item) { return owned() && state.mutable() && slot>=0 && slot<4 && inputs[slot].isEmpty() && !item.isEmpty(); }
        @Override public boolean canPlaceItemThroughFace(int slot,Item item,Direction side) { return canPlaceItem(slot,item); }
        @Override public boolean canTakeItemThroughFace(int slot,Item item,Direction side) { return owned() && !state.working() && (slot>=0 && slot<4 || slot==4 && side==Direction.DOWN && state.batch()!=null && state.batch().carriers().isEmpty()); }
        @Override public void onOpen(HumanEntity player) { }
        @Override public void onClose(HumanEntity player) { }
        @Override public List<HumanEntity> getViewers() { return List.of(); }
        @Override public InventoryHolder getOwner() { return this; }
        @Override public Inventory getInventory() { return inventory; }
    }
}
