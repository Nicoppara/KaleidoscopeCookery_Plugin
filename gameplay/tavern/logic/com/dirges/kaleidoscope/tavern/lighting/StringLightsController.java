package com.dirges.kaleidoscope.tavern.lighting;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.PreparedPlayerOutput;
import com.dirges.kaleidoscope.runtime.util.NativeBlockUpdates;
import com.dirges.kaleidoscope.runtime.block.entity.render.FunctionalBlockModel;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureController;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;

import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidStateProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.FluidsProxy;
import org.bukkit.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.block.BlockFace;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class StringLightsController extends FurnitureController {
    private static final NamespacedKey OWNED = new NamespacedKey("kaleidoscope_tavern", "light_anchor_owned");
    public static boolean ownsAnchor(org.bukkit.entity.Entity entity) { return entity.getPersistentDataContainer().getOrDefault(OWNED, PersistentDataType.BYTE, (byte) 0) == 1; }
    public static final class PlacementRejected extends RuntimeException {
        private final StringLightsController controller;
        private PlacementRejected(StringLightsController controller) { super("Lamp placement changed before commit", null, false, false); this.controller = controller; }
        public void abort() { if (controller.furniture.isValid()) controller.furniture.destroy(); }
    }
    private record Anchor(UUID world, int x, int y, int z) { }
    private static final Map<Anchor, StringLightsController> ANCHORS = new ConcurrentHashMap<>();
    private record PendingDrop(Item item) { }
    private static final Map<Anchor,PendingDrop> REMOVED_DROPS=new ConcurrentHashMap<>();
    private static final Key SHARED=Key.of("kaleidoscope_tavern:string_lights_colorless");
    public static void clearPendingDrops(){REMOVED_DROPS.clear();}
    public static Item claimDrop(Location at){
        if(!Bukkit.isOwnedByCurrentRegion(at))return null;
        var removed=REMOVED_DROPS.remove(key(at));if(removed!=null)return removed.item.copyWithCount(1);
        var controller=at(at);if(controller==null||controller.dropClaimed||!controller.owned())return null;
        var item=controller.sourceItem();if(item!=null)controller.dropClaimed=true;return item;
    }
    private static Anchor key(Location location) { return new Anchor(location.getWorld().getUID(), location.getBlockX(), location.getBlockY(), location.getBlockZ()); }
    public static StringLightsController at(Location location) { return ANCHORS.get(key(location)); }
    private final KaleidoscopeTavernPlugin plugin;
    private final FunctionalBlockModel model;
    private boolean compact,dropClaimed;
    private boolean initialized, installed, removing,dyeing;
    private Anchor registered;
    private BlockData rollback;
    private ImmutableBlockState prepared;
    private Location preparedAt;
    private float preparedYaw;
    public StringLightsController(Furniture furniture, KaleidoscopeTavernPlugin plugin) {
        super(furniture);this.plugin=plugin;
        // CE constructs controllers from Furniture's base constructor, before BukkitFurniture.location is set.
        var at=furniture.position();
        model=new FunctionalBlockModel(plugin,new net.momirealms.craftengine.core.world.BlockPos((int)Math.floor(at.x),(int)Math.floor(at.y),(int)Math.floor(at.z)));
    }
    public Item sourceItem(){var source=furniture.sourceItem();return source==null?null:source.copyWithCount(1);}
    private static net.momirealms.craftengine.core.block.BlockDefinition definition(Key id){var block=CraftEngineBlocks.byId(id);return block==null?CraftEngineBlocks.byId(SHARED):block;}
    @Override public void gatherElements(java.util.function.Consumer<net.momirealms.craftengine.core.entity.furniture.element.FurnitureElement> consumer){consumer.accept(model.display);}
    private void render(){
        var state=current();var behavior=state==null?null:state.behavior().getFirst(StringLightsBehavior.class);compact=behavior!=null&&behavior.palette;
        if(!compact){model.display.deactivate();return;}
        var source=sourceItem();if(source==null)return;model.display.activate();
        var facing=state.get(state.<Direction>getProperty("facing"),Direction.NORTH);
        model.update(source.id().asString(),switch(facing){case EAST->90;case SOUTH->180;case WEST->270;default->0;});
    }
    private void rememberDrop(){
        if(!compact||dropClaimed||!plugin.isEnabled())return;
        var item=sourceItem();if(item==null)return;dropClaimed=true;var point=anchor();var key=key(point);var pending=new PendingDrop(item);REMOVED_DROPS.put(key,pending);
        // Native player destruction can calculate loot after removing the block and furniture.
        // Retain the original colour for that call only; creative/no-drop removals expire next tick.
        try{var task=net.kaleidoscope.lib.api.runtime.ModuleTasks.region().runDelayed(plugin,point,ignored->REMOVED_DROPS.remove(key,pending),1);if(task==null)REMOVED_DROPS.remove(key,pending);}
        catch(RuntimeException failure){REMOVED_DROPS.remove(key,pending);throw failure;}
    }
    public Location anchor() { var location = ((BukkitFurniture) furniture).location(); return new Location(location.getWorld(), location.getBlockX(), location.getBlockY(), location.getBlockZ()); }
    public boolean owned() { return Bukkit.isOwnedByCurrentRegion(anchor()) && Bukkit.isOwnedByCurrentRegion((org.bukkit.entity.Entity) furniture.metaDataEntity.platformEntity()); }
    private ImmutableBlockState current() { return CraftEngineBlocks.getCustomBlockState(anchor().getBlock()); }
    private boolean ownBlock(ImmutableBlockState state) { return state != null && StringLightRules.light(state.owner().value().id().asString()); }
    public boolean stage(Player player) {
        if (!plugin.isEnabled() || !owned() || !furniture.isValid()) return false;
        var location = anchor(); var existing = ANCHORS.get(key(location));
        if (existing != null && existing != this) return false;
        if (player != null && (!com.dirges.kaleidoscope.tavern.lighting.LightWaterInteraction.permitted(player, location)
                || !com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player, net.kaleidoscope.lib.api.protection.ProtectionService.Action.PLACE, location))) return false;
        var source = furniture.sourceItem();if(source==null)source=furniture.buildNewFurnitureItem();if(source==null||!StringLightRules.light(source.id().asString()))return false;
        var definition = definition(source.id()); if (definition == null || !location.getBlock().isReplaceable()) return false;
        if(furniture.sourceItem()==null)furniture.setSourceItem(source.copy());
        rollback = location.getBlock().getBlockData();
        var pos = new net.momirealms.craftengine.core.world.BlockPos(location.getBlockX(), location.getBlockY(), location.getBlockZ());
        Object fluid = FluidStateProxy.INSTANCE.getType(BlockGetterProxy.INSTANCE.getFluidState(BukkitAdaptor.adapt(location.getWorld()).minecraftWorld(), LocationUtils.toBlockPos(pos)));
        boolean wet = fluid == FluidsProxy.WATER || fluid == FluidsProxy.INSTANCE.getFlowingWater();
        var state = definition.defaultState();
        Direction facing = Direction.valueOf(StringLightRules.facing(furniture.position().yRot).toUpperCase(Locale.ROOT));
        state = state.with(state.<Direction>getProperty("facing"), facing).with(state.<Boolean>getProperty("waterlogged"), wet);
        prepared = state; preparedAt = location; preparedYaw = furniture.position().yRot;
        // Reserve the cell, but defer block writes and neighbour physics until all placement cancellation hooks finish.
        ANCHORS.put(key(location), this);
        registered = key(location);
        return true;
    }
    @Override public void loadCustomDataFromItem(Item item) { commit(); }
    private void commit() {
        if (prepared == null && initialized && ownBlock(current())) return;
        if (prepared == null || !owned() || !furniture.isValid() || !preparedAt.equals(anchor()) || preparedYaw != furniture.position().yRot
                || ANCHORS.get(key(anchor())) != this || !rollback.equals(anchor().getBlock().getBlockData())) throw new PlacementRejected(this);
        installed = true;
        ((org.bukkit.entity.Entity) furniture.metaDataEntity.platformEntity()).getPersistentDataContainer().set(OWNED, PersistentDataType.BYTE, (byte) 1);
        if (!CraftEngineBlocks.place(anchor(), prepared, false)) throw new PlacementRejected(this);
        initialized = true; prepared = null; rollback = null; furniture.setUnsaved();render();
    }
    @Override public void onLoad() {
        if (!owned()) return;
        if (ownBlock(current()) && (initialized || !StringLightsItemBehavior.placing())) {
            initialized = true; installed = true; rollback = null; furniture.setUnsaved();
            ((org.bukkit.entity.Entity) furniture.metaDataEntity.platformEntity()).getPersistentDataContainer().set(OWNED, PersistentDataType.BYTE, (byte) 1);
            var previous = ANCHORS.putIfAbsent(key(anchor()), this);
            if (previous != null && previous != this) retire(); else {registered = key(anchor());render();}
        }
        else if (initialized) retire();
        else if (!initialized && !StringLightsItemBehavior.placing() && stage(null)) commit();
    }
    @Override public void onPlace(net.momirealms.craftengine.core.entity.player.Player player){if(!StringLightsItemBehavior.placing())onLoad();}
    private void retire() { net.kaleidoscope.lib.api.runtime.ModuleTasks.entity((org.bukkit.entity.Entity)furniture.metaDataEntity.platformEntity()).run(plugin, task -> removedFromBlock(), null); }
    private Anchor unregister() { Anchor previous = registered; if (previous != null) ANCHORS.remove(previous, this); registered = null; return previous; }
    @Override public void onUnload() { model.display.deactivate();unregister(); }
    @Override public void saveCustomData(CompoundTag data) { data.putBoolean("kaleidoscope_tavern:light_anchor", initialized); }
    @Override public void loadCustomData(CompoundTag data) { initialized = data.getBoolean("kaleidoscope_tavern:light_anchor", false); }
    public void removedFromBlock() {
        if (removing || !owned()) return;
        rememberDrop();removing = true; model.display.deactivate();unregister();
        if (furniture.isValid()) furniture.destroy();
    }
    public boolean represents(UUID entity) { return furniture.uuid().equals(entity); }
    public void metadataRemoved() { cleanup(); }
    @Override public void preRemove(net.momirealms.craftengine.core.entity.player.Player player) {
        cleanup();
    }
    private void cleanup() {
        model.display.deactivate();
        Anchor previous = unregister(); Location location = anchor();
        if (previous != null) {
            var world = Bukkit.getWorld(previous.world); if (world == null) return;
            location = new Location(world, previous.x, previous.y, previous.z);
        }
        if (removing || !installed || !Bukkit.isOwnedByCurrentRegion(location)) return;
        removing = true; var state = CraftEngineBlocks.getCustomBlockState(location.getBlock());
        if (!ownBlock(state)) return;
        boolean wet = state.get(state.<Boolean>getProperty("waterlogged"), false);
        CraftEngineBlocks.remove(location.getBlock(), null, false, false, false);
        if (location.getBlock().getType().isAir()) location.getBlock().setBlockData(rollback != null && !initialized ? rollback
                : (wet ? Material.WATER : Material.AIR).createBlockData(), false);
    }
    public static void cleanupUnlinked(Location location) {
        if (!Bukkit.isOwnedByCurrentRegion(location)) return;
        var state = CraftEngineBlocks.getCustomBlockState(location.getBlock());
        if (state == null || !StringLightRules.light(state.owner().value().id().asString())) return;
        boolean wet = state.get(state.<Boolean>getProperty("waterlogged"), false);
        CraftEngineBlocks.remove(location.getBlock(), null, false, false, false);
        if (wet && location.getBlock().getType().isAir()) location.getBlock().setBlockData(Material.WATER.createBlockData(), false);
    }
    @Override public Item getItemToPickup(net.momirealms.craftengine.core.entity.player.Player player, FurnitureHitBox box) {
        var source = furniture.sourceItem(); return source == null ? null : source.copyWithCount(1);
    }
    @Override public InteractionResult useOnFurniture(FurnitureHitBox box, InteractEntityContext context) {
        var result=useHand(context);
        if(result!=InteractionResult.PASS)return result;
        if(context.getHand()!=net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND)return InteractionResult.SUCCESS_AND_CANCEL;
        var hand=net.momirealms.craftengine.core.entity.player.InteractionHand.OFF_HAND;var at=context.getClickLocation();
        var event=new net.momirealms.craftengine.bukkit.api.event.FurnitureInteractEvent((Player)context.getPlayer().platformPlayer(),(BukkitFurniture)furniture,hand,
            new Location(anchor().getWorld(),at.x,at.y,at.z),box);
        if(!event.callEvent())return InteractionResult.FAIL;
        result=useHand(new InteractEntityContext(context.getPlayer(),hand,context.getHitResult(),context.getTarget()));
        // Both native hands already ran; never fall through to CE's temporary-block furniture forwarding.
        return result==InteractionResult.PASS?InteractionResult.SUCCESS_AND_CANCEL:result;
    }
    private InteractionResult useHand(InteractEntityContext context){
        if (dyeing||!plugin.isEnabled() || net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading() || !owned() || context.getPlayer() == null || !furniture.isValid()) return InteractionResult.FAIL;
        Player player = (Player) context.getPlayer().platformPlayer();
        var point=anchor();
        if (player.getWorld()!=point.getWorld()||!Bukkit.isOwnedByCurrentRegion(player) || player.getGameMode() == GameMode.SPECTATOR
                ||!context.getPlayer().canInteractPoint(new net.momirealms.craftengine.core.world.Vec3d(point.getBlockX()+.5,point.getBlockY()+.5,point.getBlockZ()+.5),1)
                || !com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player, net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT, anchor())) return InteractionResult.FAIL;
        if (!com.dirges.kaleidoscope.tavern.lighting.LightWaterInteraction.permitted(player, anchor())) return InteractionResult.FAIL;
        ItemStack held = (ItemStack) context.getItem().platformItem();
        var state = current();
        if (!ownBlock(state)) return InteractionResult.FAIL;
        if (Items.id(held).equals("minecraft:bucket") || Items.id(held).equals("minecraft:water_bucket")) return water(player, context, held, state);
        if (context.isSecondaryUseActive()) return forward(context,state);
        var dyed=dye(player,context.getHand()==net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND?EquipmentSlot.HAND:EquipmentSlot.OFF_HAND,held,state);return dyed==InteractionResult.PASS?forward(context,state):dyed;
    }
    public InteractionResult dye(Player player,EquipmentSlot hand,ItemStack held,ImmutableBlockState state){
        if(dyeing||!plugin.isEnabled()||net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading()||!owned()||!Bukkit.isOwnedByCurrentRegion(player)||player.getWorld()!=anchor().getWorld()||player.getGameMode()==GameMode.SPECTATOR||!furniture.isValid()||current()!=state
                ||!com.dirges.kaleidoscope.tavern.lighting.LightWaterInteraction.permitted(player,anchor())||!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,anchor()))return InteractionResult.FAIL;
        String target = StringLightRules.target(Items.id(held));
        var source=furniture.sourceItem();
        if (target == null || source!=null&&source.id().asString().equals(target)) return InteractionResult.PASS;
        var change=prepareDye(target,state);if(change==null)return InteractionResult.FAIL;
        ItemStack before=held.clone(),after=player.getGameMode()==GameMode.CREATIVE?before:before.asQuantity(before.getAmount()-1);var inventory=player.getInventory();var origin=player.getLocation();var mode=player.getGameMode();int selected=inventory.getHeldItemSlot();
        java.util.function.BooleanSupplier actor=()->Bukkit.isOwnedByCurrentRegion(player)&&Bukkit.getPlayer(player.getUniqueId())==player&&player.getInventory()==inventory&&origin.equals(player.getLocation())&&player.getGameMode()==mode&&inventory.getHeldItemSlot()==selected;
        dyeing=true;boolean done;
        try{done=PreparedPlayerOutput.replaceHand(player,hand,before,after,List.of(),plugin,
                ()->actor.getAsBoolean()&&change.ready()&&com.dirges.kaleidoscope.tavern.lighting.LightWaterInteraction.permitted(player,change.point)&&com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,change.point)&&actor.getAsBoolean()&&change.ready(),
                ()->{var published=PreparedPlayerOutput.snapshot(inventory);return change.commit(()->actor.getAsBoolean()&&PreparedPlayerOutput.same(published,PreparedPlayerOutput.snapshot(inventory)));});}
        finally{dyeing=false;}
        if(!done)return InteractionResult.FAIL;
        try{change.publish();}catch(RuntimeException failure){plugin.getLogger().log(java.util.logging.Level.WARNING,"Lamp dye committed; native notification failed",failure);}
        if(owned()&&furniture.isValid()&&current()==change.next){change.point.getWorld().playSound(change.point,Sound.ITEM_DYE_USE,SoundCategory.BLOCKS,1,1);change.point.getWorld().playEffect(change.point,Effect.BONE_MEAL_USE,0);}
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
    private DyeChange prepareDye(String target,ImmutableBlockState state){
        if(!plugin.isEnabled()||!owned()||!furniture.isValid()||removing||current()!=state||ANCHORS.get(key(anchor()))!=this||!ownBlock(state))return null;
        var definition = definition(Key.of(target)); ItemStack replacement = Items.create(target, 1);
        if (definition == null || replacement == null||!StringLightRules.light(target)) return null;
        var next = definition.defaultState();
        next = next.with(next.<Direction>getProperty("facing"), state.get(state.<Direction>getProperty("facing")))
                .with(next.<Boolean>getProperty("waterlogged"), state.get(state.<Boolean>getProperty("waterlogged")));
        Item original=furniture.sourceItem()==null?null:furniture.sourceItem().copy();Item prepared=original==null?ItemStackUtils.wrap(replacement):original.copy().customId(Key.of(target));
        var defaults=ItemStackUtils.wrap(replacement);for(String component:List.of("minecraft:item_name","minecraft:item_model")){var value=defaults.getComponentAsJson(component);if(value!=null)prepared.setJsonComponent(component,value);}
        prepared.toBytes();if(original!=null)original.toBytes();return new DyeChange(anchor(),furniture.position().yRot,state,next,original,prepared);
    }
    private final class DyeChange {
        private final Location point;private final float yaw;private final ImmutableBlockState before,next;private final Item original,replacement;private final ItemStack originalStack,replacementStack;
        private final long activation=plugin.activation(),generation=plugin.contentGeneration();private boolean used,done,published;
        private DyeChange(Location point,float yaw,ImmutableBlockState before,ImmutableBlockState next,Item original,Item replacement){this.point=point;this.yaw=yaw;this.before=before;this.next=next;this.original=original;this.replacement=replacement;originalStack=original==null?null:((ItemStack)original.platformItem()).clone();replacementStack=((ItemStack)replacement.platformItem()).clone();}
        private boolean owns(){return owned()&&furniture.isValid()&&!removing&&point.equals(anchor())&&yaw==furniture.position().yRot&&ANCHORS.get(key(point))==StringLightsController.this;}
        private boolean active(){return plugin.isEnabled()&&plugin.activation()==activation&&plugin.contentGeneration()==generation&&!net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading()&&owns();}
        private boolean source(ItemStack expected){var value=furniture.sourceItem();return Objects.equals(expected,value==null?null:value.platformItem());}
        private boolean ready(){return !used&&active()&&current()==before&&source(originalStack);}
        private boolean commit(java.util.function.BooleanSupplier confirm){
            if(!ready())return false;used=true;
            try{
                if(!confirm.getAsBoolean()||!active()||current()!=before||!source(originalStack))return false;
                if(next!=before&&!CraftEngineBlocks.place(point,next,UpdateFlags.UPDATE_SKIP_ALL_SIDEEFFECTS,false))return false;
                if(!active()||current()!=next||!source(originalStack)||!confirm.getAsBoolean()||!active()||current()!=next||!source(originalStack))return false;
                furniture.setSourceItem(replacement.copy());
                if(!active()||current()!=next||!source(replacementStack)||!confirm.getAsBoolean()||!active()||current()!=next||!source(replacementStack))return false;
                done=true;return true;
            }finally{if(!done)restore();}
        }
        private void restore(){
            try{
                if(owns()){
                    if(next!=before&&current()==next&&!CraftEngineBlocks.place(point,before,UpdateFlags.UPDATE_SKIP_ALL_SIDEEFFECTS,false))throw new IllegalStateException("Cannot restore lamp block");
                    if(source(replacementStack))furniture.setSourceItem(original==null?null:original.copy());
                    furniture.setUnsaved();if(!ownBlock(current()))removedFromBlock();
                }
            }catch(RuntimeException failure){plugin.getLogger().log(java.util.logging.Level.SEVERE,"Cannot restore failed lamp dye; foreign replacements retained",failure);}
        }
        private boolean publish(){if(published||!done||!owns()||current()!=next)return false;published=true;furniture.setUnsaved();render();return next==before||NativeBlockUpdates.publish(point,before.customBlockState().minecraftState(),next.customBlockState().minecraftState());}
    }
    private InteractionResult forward(InteractEntityContext context,ImmutableBlockState state){
        if(!plugin.lightShapesReady())return InteractionResult.FAIL;
        return com.dirges.kaleidoscope.tavern.lighting.LightBlockInteraction.interact(context,anchor(),()->plugin.isEnabled()&&plugin.lightShapesReady()&&!net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading()&&owned()&&furniture.isValid()&&current()==state);
    }
    private InteractionResult water(Player player, InteractEntityContext context, ItemStack held, ImmutableBlockState state) {
        EquipmentSlot hand = context.getHand() == net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
        return com.dirges.kaleidoscope.tavern.lighting.LightWaterInteraction.interact(player, hand, anchor(), BlockFace.valueOf(context.getClickedFace().name()),
                () -> owned() && furniture.isValid() && current() == state);
    }
}
