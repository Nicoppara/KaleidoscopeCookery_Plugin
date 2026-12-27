package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.grilling.rack.RackStackTransfers;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.entity.player.*;
import net.momirealms.craftengine.core.item.behavior.ItemBehavior;
import net.momirealms.craftengine.core.item.behavior.FurnitureItem;
import net.momirealms.craftengine.bukkit.item.behavior.FurnitureItemBehavior;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import net.momirealms.craftengine.core.plugin.CraftEngine;

public final class SkewerBookUse extends ItemBehavior implements FurnitureItem {
    private static final Set<UUID> INTERACTING=ConcurrentHashMap.newKeySet();
    private final KaleidoscopeGrillingPlugin plugin;
    private final FurnitureItemBehavior placement;
    public SkewerBookUse(KaleidoscopeGrillingPlugin plugin, FurnitureItemBehavior placement) { this.plugin = plugin; this.placement = placement; }
    @Override public Key furniture() { return placement.furniture(); }
    @Override public InteractionResult useOnBlock(UseOnContext context) {
        if (!plugin.isEnabled()) return InteractionResult.FAIL;
        var face = context.getClickedFace();
        if (face.stepY() != 0) return InteractionResult.PASS;
        var pos = context.getClickedPos(); var world = (org.bukkit.World) context.getLevel().platformWorld();
        var support = new org.bukkit.Location(world, pos.x(), pos.y(), pos.z());
        var target = support.clone().add(face.stepX(), 0, face.stepZ());
        if(!world.isChunkLoaded(support.getBlockX()>>4,support.getBlockZ()>>4)||!world.isChunkLoaded(target.getBlockX()>>4,target.getBlockZ()>>4))return InteractionResult.FAIL;
        if (context.getPlayer() == null || !Bukkit.isOwnedByCurrentRegion((org.bukkit.entity.Player) context.getPlayer().platformPlayer())
                || !Bukkit.isOwnedByCurrentRegion(support) || !Bukkit.isOwnedByCurrentRegion(target)) return InteractionResult.FAIL;
        try { if (SkewerBookData.read((ItemStack) context.getItem().platformItem()) == null) return InteractionResult.FAIL; }
        catch (IllegalArgumentException invalid) { return InteractionResult.FAIL; }
        if (!target.getBlock().isReplaceable() || !support.getBlock().getBlockData().isFaceSturdy(
                org.bukkit.block.BlockFace.valueOf(face.name()), org.bukkit.block.BlockSupport.FULL)) return InteractionResult.FAIL;
        return placement.place(context);
    }
    @Override public InteractionResult use(World world, Player user, InteractionHand hand) {
        if (!plugin.isEnabled() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        var player = (org.bukkit.entity.Player) user.platformPlayer();
        if(!Bukkit.isOwnedByCurrentRegion(player))return InteractionResult.FAIL;
        return craft(player, EquipmentSlot.OFF_HAND, player.getInventory().getItemInMainHand().clone(), plugin, ()->true);
    }
    public static InteractionResult craft(org.bukkit.entity.Player player, EquipmentSlot stickHand, ItemStack book, KaleidoscopeGrillingPlugin plugin, BooleanSupplier recipeValid) {
        long activation=plugin.activation(),generation=plugin.contentGeneration();
        if(!active(player,plugin,activation,generation)||player.getGameMode()==GameMode.SPECTATOR||stickHand!=EquipmentSlot.HAND&&stickHand!=EquipmentSlot.OFF_HAND)return InteractionResult.FAIL;
        if(!Items.id(player.getInventory().getItem(stickHand)).equals("minecraft:stick"))return InteractionResult.PASS;
        UUID id=player.getUniqueId();if(!INTERACTING.add(id))return InteractionResult.FAIL;
        try {
            var mode=player.getGameMode();var origin=player.getLocation();int selected=player.getInventory().getHeldItemSlot();var slots=snapshot(player);
            if(!recipeValid.getAsBoolean()||!unchanged(player,plugin,activation,generation,origin,selected,mode,slots))return InteractionResult.FAIL;
            ItemStack recorded = SkewerBookData.read(book);
            if (recorded == null) return InteractionResult.PASS;
            boolean custom = SkewerData.secret(recorded);
            List<ItemStack> exact = custom ? SkewerData.raw(recorded) : List.of();
            if (custom && exact.size() != 3) return InteractionResult.FAIL;
            List<Set<String>> ingredients = custom ? exact.stream().map(item -> Set.of(Items.id(item))).toList() : plugin.skewers().ingredients(Items.id(recorded));
            if (ingredients.isEmpty()) return InteractionResult.PASS;
            var reservation = SkewerBookRules.reserve(ingredients, slots.size(), selected,
                    slot -> Items.id(slots.get(slot)), slot -> slots.get(slot).getAmount());
            if (!reservation.complete()) {
                Component missing = Component.empty();
                for (String ingredient : ingredients.get(reservation.missing()).stream().sorted().toList()) {
                    var item = Items.create(ingredient, 1); missing = missing.append(missing.equals(Component.empty()) ? Component.empty() : Component.text("/"))
                            .append(item == null ? Component.text(ingredient) : com.dirges.kaleidoscope.runtime.util.ItemData.name(item));
                }
                player.sendActionBar(Component.translatable("message.kaleidoscope_grilling.skewer_book_missing", missing, Component.text(1)));
                return InteractionResult.FAIL;
            }
            ItemStack output = custom ? SkewerData.rawCopy(recorded, player,plugin) : Items.create(Items.id(recorded), 1);
            if (output == null) return InteractionResult.FAIL;
            var plan=SkewerBookPlan.craft(slots,selected,stickHand==EquipmentSlot.HAND?selected:40,reservation,mode==GameMode.CREATIVE,output);
            if(!unchanged(player,plugin,activation,generation,origin,selected,mode,slots))return InteractionResult.FAIL;
            org.bukkit.entity.Item[] offered={null};boolean committed=false;
            try{
                if(!prepareDrop(player,plan.excess(),offered,()->active(player,plugin,activation,generation)))return InteractionResult.FAIL;
                if(!active(player,plugin,activation,generation)||!recipeValid.getAsBoolean()||!unchanged(player,plugin,activation,generation,origin,selected,mode,slots))return InteractionResult.FAIL;
                commit(player.getInventory(),slots,plan.inventory(),()->Bukkit.isOwnedByCurrentRegion(player));committed=true;
            }finally{if(!committed&&offered[0]!=null)discard(offered[0],plugin);}
            if(active(player,plugin,activation,generation)){
                player.getWorld().playSound(player.getLocation(), "kaleidoscope_grilling:action_success", org.bukkit.SoundCategory.PLAYERS, .7f, 1);
            }
            return InteractionResult.SUCCESS_AND_CANCEL;
        } catch (IllegalArgumentException invalid) {
            return InteractionResult.FAIL;
        }finally{INTERACTING.remove(id);}
    }
    public static InteractionResult take(org.bukkit.entity.Player player,ItemStack book,boolean dropItems,KaleidoscopeGrillingPlugin plugin,BooleanSupplier contextValid,BooleanSupplier remove){
        long activation=plugin.activation(),generation=plugin.contentGeneration();if(!active(player,plugin,activation,generation)||player.getGameMode()==GameMode.SPECTATOR)return InteractionResult.FAIL;
        UUID id=player.getUniqueId();if(!INTERACTING.add(id))return InteractionResult.FAIL;
        org.bukkit.entity.Item[] offered={null};boolean committed=false;
        try{
            var origin=player.getLocation();var mode=player.getGameMode();int selected=player.getInventory().getHeldItemSlot();var before=snapshot(player);
            if(!contextValid.getAsBoolean()||!unchanged(player,plugin,activation,generation,origin,selected,mode,before))return InteractionResult.FAIL;
            var plan=dropItems?SkewerBookPlan.take(before,selected,book):new SkewerBookPlan(before,book.asQuantity(0));
            if(!prepareDrop(player,plan.excess(),offered,()->active(player,plugin,activation,generation)))return InteractionResult.FAIL;
            if(!active(player,plugin,activation,generation)||!contextValid.getAsBoolean()||!unchanged(player,plugin,activation,generation,origin,selected,mode,before))return InteractionResult.FAIL;
            committed=commitReturn(player.getInventory(),before,plan.inventory(),()->Bukkit.isOwnedByCurrentRegion(player),remove);
            return committed?InteractionResult.SUCCESS_AND_CANCEL:InteractionResult.FAIL;
        }finally{try{if(!committed&&offered[0]!=null)discard(offered[0],plugin);}finally{INTERACTING.remove(id);}}
    }
    private static boolean prepareDrop(org.bukkit.entity.Player player,ItemStack excess,org.bukkit.entity.Item[] offered,BooleanSupplier active){
        if(excess.isEmpty())return true;if(!active.getAsBoolean())return false;
        var point=player.getEyeLocation().subtract(0,.3,0);var random=ThreadLocalRandom.current();double angle=random.nextDouble()*Math.PI*2,spread=random.nextDouble()*.02;
        var velocity=point.getDirection().multiply(.3).add(new org.bukkit.util.Vector(Math.cos(angle)*spread,.1+(random.nextDouble()-random.nextDouble())*.1,Math.sin(angle)*spread));
        var dropped=point.getWorld().dropItem(point,excess,entity->{offered[0]=entity;entity.setPickupDelay(40);entity.setThrower(player.getUniqueId());entity.setVelocity(velocity);});
        if(!active.getAsBoolean()||!Bukkit.isOwnedByCurrentRegion(dropped)||!dropped.isValid()||!dropped.getItemStack().equals(excess))return false;
        var event=new PlayerDropItemEvent(player,dropped);if(!event.callEvent())return false;
        return Bukkit.isOwnedByCurrentRegion(dropped)&&dropped.isValid()&&dropped.getItemStack().equals(excess)&&active.getAsBoolean();
    }
    private static List<ItemStack> snapshot(org.bukkit.entity.Player player){
        var slots = player.getInventory().getContents();
        for (int i = 0; i < slots.length; i++) slots[i] = slots[i] == null ? ItemStack.empty() : slots[i].clone();
        return List.of(slots);
    }
    private static boolean active(org.bukkit.entity.Player player,KaleidoscopeGrillingPlugin plugin,long activation,long generation){return plugin.isEnabled()&&plugin.activation()==activation&&plugin.contentGeneration()==generation&&!CraftEngine.instance().isReloading()&&Bukkit.isOwnedByCurrentRegion(player)&&Bukkit.getPlayer(player.getUniqueId())==player;}
    private static boolean unchanged(org.bukkit.entity.Player player,KaleidoscopeGrillingPlugin plugin,long activation,long generation,org.bukkit.Location origin,int selected,GameMode mode,List<ItemStack> before){return active(player,plugin,activation,generation)&&origin.equals(player.getLocation())&&mode==player.getGameMode()&&selected==player.getInventory().getHeldItemSlot()&&RackStackTransfers.unchanged(before,player.getInventory().getContents(),null);}
    static void commit(PlayerInventory inventory,List<ItemStack> before,List<ItemStack> after,BooleanSupplier owned){
        com.dirges.kaleidoscope.runtime.util.PreparedPlayerOutput.commitInventory(inventory,before,after,owned);
    }
    static boolean commitReturn(PlayerInventory inventory,List<ItemStack> before,List<ItemStack> after,BooleanSupplier owned,BooleanSupplier remove){
        return com.dirges.kaleidoscope.runtime.util.PreparedPlayerOutput.commitSource(inventory,before,after,owned,remove);
    }
    private static void discard(org.bukkit.entity.Item item,KaleidoscopeGrillingPlugin plugin){
        com.dirges.kaleidoscope.runtime.util.OwnedEntityCleanup.discard(item,plugin.getLogger());
    }
}
