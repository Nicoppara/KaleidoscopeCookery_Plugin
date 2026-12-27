package com.dirges.kaleidoscope.grilling.cookery;

import com.dirges.kaleidoscope.cookery.cooking.ApplianceFoodRegistry;
import com.dirges.kaleidoscope.cookery.cooking.ApplianceType;
import com.dirges.kaleidoscope.cookery.cooking.FoodRecipeRegistry;
import com.dirges.kaleidoscope.cookery.interaction.RecipeUtils;
import com.dirges.kaleidoscope.cookery.stations.PotController;
import com.dirges.kaleidoscope.cookery.stations.PotStage;
import com.dirges.kaleidoscope.cookery.stations.StockpotController;
import com.dirges.kaleidoscope.cookery.stations.StockpotStage;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.util.*;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.entity.player.*;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;

import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import com.dirges.kaleidoscope.cookery.kitchen.KitchenExtension.Mutation;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.*;

/** Joint inventory/source changes for the addon's bottled ingredient and source recipe auto-fill. */
public final class CookeryIngredientTransfers {
    private static final class Frame {
        final List<Item> inserted=new ArrayList<>();boolean removed;
    }
    private static final class Permit {
        final BlockEntityController controller;
        final Mutation operation;
        boolean used;
        Permit(BlockEntityController controller, Mutation operation) {
            this.controller = controller;
            this.operation = operation;
        }
    }
    private static final Map<BlockEntityController, Frame> BUSY = new ConcurrentHashMap<>();
    private static final ThreadLocal<Permit> PERMIT = new ThreadLocal<>();
    private final KaleidoscopeGrillingPlugin plugin;

    public CookeryIngredientTransfers(KaleidoscopeGrillingPlugin plugin) { this.plugin = plugin; }

    static boolean guarded(BlockEntityController controller, Mutation operation) {
        if (!BUSY.containsKey(controller)) return false;
        var permit = PERMIT.get();
        if (permit != null && permit.controller == controller && permit.operation == operation && !permit.used) {
            permit.used = true;
            return false;
        }
        return true;
    }

    private static <T> T allowed(BlockEntityController controller, Mutation operation, Supplier<T> action) {
        var previous = PERMIT.get();
        PERMIT.set(new Permit(controller, operation));
        try { return action.get(); }
        finally {
            if (previous == null) PERMIT.remove();
            else PERMIT.set(previous);
        }
    }

    static void removing(BlockEntityController controller, List<Item> drops) {
        var frame = BUSY.get(controller);
        if (frame == null) return;
        frame.removed = true;
        drops.removeIf(item -> frame.inserted.stream().anyMatch(own -> own == item));
    }
    private static boolean canTake(BlockEntityController value){
        if(value instanceof StockpotController stock)return !stock.hasLid()&&(stock.stage()==StockpotStage.PUT_INGREDIENT||stock.stage()==StockpotStage.COOKING);
        var pot=(PotController)value;if(pot.stage()==PotStage.DONE||pot.stage()==PotStage.BURNT||pot.isAnimating())return false;
        return pot.stage()!=PotStage.COOKING||pot.isProcessingBlocked();
    }
    private static List<Item> inputs(BlockEntityController value){return value instanceof PotController pot?pot.ingredients():((StockpotController)value).ingredients();}
    private static ApplianceType kind(BlockEntityController value){return value instanceof PotController?ApplianceType.POT:ApplianceType.STOCKPOT;}
    private static CompoundTag save(BlockEntityController value){var tag=new CompoundTag();value.saveCustomData(tag);return tag;}
    private boolean live(Player actor,BlockEntityController value,long activation,long generation){
        if(!plugin.isEnabled()||plugin.activation()!=activation||plugin.contentGeneration()!=generation||CraftEngine.instance().isReloading()||!Bukkit.isOwnedByCurrentRegion(actor)||!actor.isValid()||actor.isDead()||actor.getGameMode()==GameMode.SPECTATOR)return false;
        var entity=value.blockEntity();if(entity.world==null||!entity.isValid()||entity.world.world().platformWorld()!=actor.getWorld())return false;
        var pos=entity.pos;return Bukkit.isOwnedByCurrentRegion(actor.getWorld(),pos.x()>>4,pos.z()>>4)&&entity.world.getBlockEntityAtIfLoaded(pos,false)==entity&&entity.controller.get(value.getClass(),0)==value;
    }
    private static boolean accepts(BlockEntityController value,int count){
        if(inputs(value).size()+count>9)return false;
        if(value instanceof PotController pot)return !pot.isAnimating()&&pot.stage()!=PotStage.DONE&&pot.stage()!=PotStage.BURNT&&pot.stage()!=PotStage.COOKING;
        var stock=(StockpotController)value;return !stock.hasLid()&&(stock.stage()==StockpotStage.PUT_INGREDIENT||stock.stage()==StockpotStage.COOKING);
    }
    public InteractionResult use(BlockEntityController value, net.momirealms.craftengine.core.entity.player.Player user,
                                 InteractionHand hand, Item held, boolean heat) {
        if (!held.isEmpty() && !held.id().equals(CookeryVinegar.FULL) && !held.id().equals(CookeryVinegar.CONTENTS)
                && !held.id().asString().equals(CookeryVinegar.BOTTLE)) return null;
        if(!(user.platformPlayer() instanceof Player actor))return null;
        long activation=plugin.activation(),generation=plugin.contentGeneration();if(!live(actor,value,activation,generation))return null;
        var source=inputs(value);Item last=source.isEmpty()?null:source.getLast();
        boolean add=held.id().equals(CookeryVinegar.FULL)||held.id().equals(CookeryVinegar.CONTENTS);
        boolean take=last!=null&&last.id().equals(CookeryVinegar.CONTENTS)&&(held.isEmpty()||held.id().asString().equals(CookeryVinegar.BOTTLE));
        if(!add&&!take)return null;
        if(take){
            if(!canTake(value))return InteractionResult.SUCCESS_AND_CANCEL;
            if(held.isEmpty()){return InteractionResult.SUCCESS_AND_CANCEL;}
            recover(actor,user,value,hand,last,activation,generation);return InteractionResult.SUCCESS_AND_CANCEL;
        }
        if(!ApplianceFoodRegistry.instance().isAllowed(kind(value),held.id()))return null;
        if(!accepts(value,1))return InteractionResult.SUCCESS_AND_CANCEL;
        try{
            Item addition=held.id().equals(CookeryVinegar.FULL)?CookeryVinegar.ingredient((ItemStack)held.platformItem()):held.copyWithCount(1);CookeryVinegar.bottle(addition);
            var before=PreparedPlayerOutput.snapshot(actor.getInventory());var next=new ArrayList<>(before);boolean creative=actor.getGameMode()==GameMode.CREATIVE;
            int slot=hand==InteractionHand.MAIN_HAND?actor.getInventory().getHeldItemSlot():40;if(!creative)next.set(slot,before.get(slot).asQuantity(before.get(slot).getAmount()-1));
            var returns=new ArrayList<ItemStack>();if(!creative&&held.id().equals(CookeryVinegar.FULL)){var bottle=Items.create(CookeryVinegar.BOTTLE,1);if(bottle==null)return InteractionResult.SUCCESS_AND_CANCEL;returns.add(bottle);}
            if(transfer(actor,user,value,heat,before,next,List.of(addition),returns,activation,generation))feedback(actor,user,value,hand);
        }catch(IllegalArgumentException invalid){plugin.getLogger().log(java.util.logging.Level.FINE,"Invalid ingredient data retained",invalid);}
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
    public record FillPlan(List<ItemStack> inventory,List<Item> additions,List<ItemStack> containers){ }
    public static FillPlan plan(List<ItemStack> inventory,List<Key> wanted,boolean creative){
        if(inventory.size()!=41||wanted.isEmpty()||wanted.size()>9)throw new IllegalArgumentException("Invalid kitchen fill plan");
        var next=new ArrayList<>(inventory.stream().map(ItemStack::clone).toList());var additions=new ArrayList<Item>();var returns=new ArrayList<ItemStack>();
        for(Key need:CookeryVinegar.normalize(wanted)){
            int found=-1;for(int slot=0;slot<41;slot++)if(!next.get(slot).isEmpty()&&Items.id(next.get(slot)).equals(need.asString())){found=slot;break;}
            if(found<0&&need.equals(CookeryVinegar.FULL))for(int slot=0;slot<41;slot++)if(!next.get(slot).isEmpty()&&Items.id(next.get(slot)).equals(CookeryVinegar.CONTENTS.asString())){found=slot;break;}
            if(found<0)return null;var held=next.get(found);Item addition;
            if(Items.id(held).equals(CookeryVinegar.FULL.asString())){
                addition=CookeryVinegar.ingredient(held);if(!creative){var bottle=Items.create(CookeryVinegar.BOTTLE,1);if(bottle==null)return null;returns.add(bottle);}
            }else{addition=ItemStackUtils.wrap(held).copyWithCount(1);if(addition.id().equals(CookeryVinegar.CONTENTS))CookeryVinegar.bottle(addition);}
            additions.add(addition);if(!creative)next.set(found,held.asQuantity(held.getAmount()-1));
        }
        return new FillPlan(List.copyOf(next),List.copyOf(additions),List.copyOf(returns));
    }
    public InteractionResult autoFill(BlockEntityController value,net.momirealms.craftengine.core.entity.player.Player user,InteractionHand hand,ItemStack book,boolean heat){
        var meta=book.getItemMeta();if(meta==null)return null;var data=meta.getPersistentDataContainer();String recipe=data.get(RecipeUtils.RECIPE_ID_KEY,PersistentDataType.STRING),type=data.get(RecipeUtils.RECIPE_TYPE_KEY,PersistentDataType.STRING),raw=data.get(RecipeUtils.RECIPE_INGREDIENTS_KEY,PersistentDataType.STRING);
        if(recipe==null||!recipe.startsWith("kaleidoscope_grilling:")||raw==null)return null;
        List<Key> wanted;try{String[] split=raw.split(",",10);if(split.length>9)return InteractionResult.SUCCESS_AND_CANCEL;wanted=Arrays.stream(split).map(Key::of).toList();}catch(IllegalArgumentException invalid){return InteractionResult.SUCCESS_AND_CANCEL;}
        if(!wanted.contains(CookeryVinegar.FULL)&&!wanted.contains(CookeryVinegar.CONTENTS))return null;
        if(!(user.platformPlayer() instanceof Player actor))return InteractionResult.SUCCESS_AND_CANCEL;
        long activation=plugin.activation(),generation=plugin.contentGeneration();if(!live(actor,value,activation,generation)||!inputs(value).isEmpty()||!accepts(value,wanted.size()))return InteractionResult.SUCCESS_AND_CANCEL;
        if(type!=null&&type.startsWith("source_")&&!type.equals("source_"+kind(value).name().toLowerCase(Locale.ROOT)))return InteractionResult.SUCCESS_AND_CANCEL;
        if(value instanceof PotController pot&&!pot.cookVerdict(heat,user).allowed())return InteractionResult.SUCCESS_AND_CANCEL;
        if(value instanceof StockpotController stock&&stock.stage()!=StockpotStage.PUT_INGREDIENT)return InteractionResult.SUCCESS_AND_CANCEL;
        Key liquid=value instanceof StockpotController stock?stock.soupBaseId():null;
        if(FoodRecipeRegistry.instance().findExactRecipe(kind(value),CookeryVinegar.normalize(wanted),liquid).isEmpty())return InteractionResult.SUCCESS_AND_CANCEL;
        try{var before=PreparedPlayerOutput.snapshot(actor.getInventory());var plan=plan(before,wanted,actor.getGameMode()==GameMode.CREATIVE);if(plan!=null&&transfer(actor,user,value,heat,before,plan.inventory,plan.additions,plan.containers,activation,generation))feedback(actor,user,value,hand);}
        catch(IllegalArgumentException invalid){plugin.getLogger().log(java.util.logging.Level.FINE,"Invalid ingredient data retained",invalid);}
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
    private void feedback(Player actor,net.momirealms.craftengine.core.entity.player.Player user,BlockEntityController value,InteractionHand hand){
        if(!Bukkit.isOwnedByCurrentRegion(actor)||!actor.isValid()||actor.isDead())return;
        try{user.swingHand(hand);if(value instanceof PotController){var pos=value.blockEntity().pos;actor.getWorld().playSound(new Location(actor.getWorld(),pos.x()+.5,pos.y()+.5,pos.z()+.5),"minecraft:block.lantern.place",SoundCategory.BLOCKS,1,.5f);}}
        catch(RuntimeException failure){plugin.getLogger().log(java.util.logging.Level.FINE,"Kitchen ingredient transfer completed; feedback failed",failure);}
    }
    private boolean transfer(Player actor,net.momirealms.craftengine.core.entity.player.Player user,BlockEntityController value,boolean heat,List<ItemStack> before,List<ItemStack> next,List<Item> additions,List<ItemStack> returns,long activation,long generation){
        var frame=new Frame();if(BUSY.putIfAbsent(value,frame)!=null)return false;
        try{
            var snapshot=save(value);var origin=actor.getLocation();var pos=value.blockEntity().pos;var location=new Location(actor.getWorld(),pos.x(),pos.y(),pos.z());
            BooleanSupplier ready=()->!frame.removed&&live(actor,value,activation,generation)&&origin.equals(actor.getLocation())&&snapshot.equals(save(value));
            if(!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(actor,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,location)||!ready.getAsBoolean())return false;
            return PreparedPlayerOutput.exchangeInventory(actor,before,next,returns,plugin,()->ready.getAsBoolean()&&com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(actor,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,location)&&ready.getAsBoolean(),()->{
                if(!ready.getAsBoolean())return false;
                try{for(Item addition:additions){frame.inserted.add(addition);boolean added=allowed(value,Mutation.ADD,()->value instanceof PotController pot?pot.addIngredient(addition,heat,user):((StockpotController)value).addIngredient(addition));if(!added||frame.removed)throw new IllegalStateException("Kitchen rejected a prepared ingredient");}return true;}
                catch(RuntimeException failure){if(!frame.removed&&live(actor,value,activation,generation))try{allowed(value,Mutation.LOAD,()->{value.loadCustomData(snapshot);return true;});value.blockEntity().world.blockEntityChanged(value.blockEntity().pos);}catch(RuntimeException rollback){failure.addSuppressed(rollback);}plugin.getLogger().log(java.util.logging.Level.WARNING,"Kitchen ingredient batch rolled back",failure);return false;}
            });
        }finally{BUSY.remove(value,frame);}
    }
    private void afterTake(Player actor,InteractionHand hand,boolean hot,boolean pot,long activation){
        Runnable feedback=()->{if(!plugin.isEnabled()||plugin.activation()!=activation||CraftEngine.instance().isReloading()||!Bukkit.isOwnedByCurrentRegion(actor)||!actor.isValid()||actor.isDead()||Bukkit.getPlayer(actor.getUniqueId())!=actor)return;
            try{var user=BukkitAdaptor.adapt(actor);if(user==null)return;user.swingHand(hand);if(hot){double health=actor.getHealth()+actor.getAbsorptionAmount();user.damage(2,Key.of("minecraft:generic"),null);if(actor.getHealth()+actor.getAbsorptionAmount()<health)com.dirges.kaleidoscope.cookery.kitchen.KaleidoscopeAdvancements.recordEvent(user,pot?"hurt_when_takeout_from_pot":"hurt_when_takeout_from_stockpot");}}
            catch(RuntimeException failure){plugin.getLogger().log(java.util.logging.Level.FINE,"Vinegar takeout completed; feedback failed",failure);}
        };
        if(Bukkit.isOwnedByCurrentRegion(actor))feedback.run();else try{net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(actor).run(plugin,task->feedback.run(),null);}catch(org.bukkit.plugin.IllegalPluginAccessException stopped){ }
    }
    private void recover(Player actor,net.momirealms.craftengine.core.entity.player.Player user,BlockEntityController value,InteractionHand hand,Item last,long activation,long generation){
        if(!canTake(value)||last.count()!=1)return;
        var frame=new Frame();if(BUSY.putIfAbsent(value,frame)!=null)return;
        try{
            var output=CookeryVinegar.bottle(last);var before=save(value);var origin=actor.getLocation();var pos=value.blockEntity().pos;var location=new Location(actor.getWorld(),pos.x(),pos.y(),pos.z());
            boolean hot=value instanceof PotController pot?pot.hasOil():((StockpotController)value).stage()==StockpotStage.COOKING;
            BooleanSupplier ready=()->!frame.removed&&live(actor,value,activation,generation)&&origin.equals(actor.getLocation())&&before.equals(save(value));
            var slot=hand==InteractionHand.MAIN_HAND?EquipmentSlot.HAND:EquipmentSlot.OFF_HAND;
            boolean done=PreparedPlayerOutput.exchange(actor,slot,output,plugin,()->ready.getAsBoolean()&&com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(actor,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,location)&&ready.getAsBoolean(),()->{
                if(!ready.getAsBoolean())return false;
                try{Item taken=allowed(value,Mutation.TAKE,()->value instanceof PotController pot?pot.extractItem(null):((StockpotController)value).extractIngredient(null));if(taken==null||taken!=last||frame.removed)throw new IllegalStateException("Kitchen source changed while taking vinegar");return true;}
                catch(RuntimeException failure){if(!frame.removed&&live(actor,value,activation,generation))try{allowed(value,Mutation.LOAD,()->{value.loadCustomData(before);return true;});value.blockEntity().world.blockEntityChanged(value.blockEntity().pos);}catch(RuntimeException rollback){failure.addSuppressed(rollback);}plugin.getLogger().log(java.util.logging.Level.WARNING,"Kitchen vinegar takeout rolled back",failure);return false;}
            });
            if(done)afterTake(actor,hand,hot,value instanceof PotController,activation);
        }catch(IllegalArgumentException invalid){plugin.getLogger().log(java.util.logging.Level.FINE,"Invalid ingredient data retained",invalid);}
        finally{BUSY.remove(value,frame);}
    }
}
