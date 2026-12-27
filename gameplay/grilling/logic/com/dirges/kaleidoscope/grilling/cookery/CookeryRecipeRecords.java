package com.dirges.kaleidoscope.grilling.cookery;

import com.dirges.kaleidoscope.cookery.cooking.ApplianceType;
import com.dirges.kaleidoscope.cookery.cooking.ExactFoodRecipe;
import com.dirges.kaleidoscope.cookery.cooking.FoodRecipeRegistry;
import com.dirges.kaleidoscope.cookery.stations.PotController;
import com.dirges.kaleidoscope.cookery.stations.PotStage;
import com.dirges.kaleidoscope.cookery.stations.StockpotController;
import com.dirges.kaleidoscope.cookery.stations.StockpotStage;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.PreparedPlayerOutput;
import com.dirges.kaleidoscope.cookery.ingredients.ItemMatch;
import com.dirges.kaleidoscope.cookery.interaction.RecipeUtils;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;

import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Feed source exact/fuzzy dishes into the kitchen's existing record, display and auto-fill format. */
public final class CookeryRecipeRecords {
    private final KaleidoscopeGrillingPlugin plugin;
    private final CookeryIngredientTransfers transfers;
    public CookeryRecipeRecords(KaleidoscopeGrillingPlugin plugin,CookeryIngredientTransfers transfers){this.plugin=plugin;this.transfers=transfers;}
    public InteractionResult use(BlockEntityController controller, net.momirealms.craftengine.core.entity.player.Player user,
                                 InteractionHand hand, Item held, boolean heat, Key blank, Key written) {
        ApplianceType appliance = controller instanceof PotController ? ApplianceType.POT : ApplianceType.STOCKPOT;
        List<Key> ingredients;
        Key liquid;
        boolean cooked;
        if(!(user.platformPlayer() instanceof Player actor))return null;
        long activation=plugin.activation(),generation=plugin.contentGeneration();
        if(!ready(actor,controller,activation,generation))return InteractionResult.SUCCESS_AND_CANCEL;
        if(held.isEmpty())return null;
        ItemStack original=((ItemStack)held.platformItem()).clone();if(RecipeUtils.hasRecipe(original))return transfers.autoFill(controller,user,hand,original,heat);
        if(!ItemMatch.is(held,blank))return null;
        if(controller instanceof PotController value){
            if(value.stage()!=PotStage.DONE)return null;
            ingredients=value.ingredients().stream().map(Item::id).toList();liquid=null;cooked=true;
        }else{
            var value=(StockpotController)controller;if(value.stage()!=StockpotStage.PUT_INGREDIENT&&value.stage()!=StockpotStage.FINISHED)return null;
            cooked=value.stage()==StockpotStage.FINISHED;ingredients=cooked?List.copyOf(value.lastCookedIngredients()):value.ingredients().stream().map(Item::id).toList();liquid=value.soupBaseId();
        }
        var recipe=FoodRecipeRegistry.instance().findExactRecipe(appliance,ingredients,liquid).orElse(null);
        if(recipe==null||!recipe.id().namespace().equals("kaleidoscope_grilling"))return null;
        if(cooked){var result=controller instanceof PotController pot?pot.peekResult():((StockpotController)controller).peekResult();if(result==null||result.isEmpty()||!result.id().equals(recipe.result()))return null;}
        var entity=controller.blockEntity();
        if(!ready(actor,controller,activation,generation))return InteractionResult.SUCCESS_AND_CANCEL;
        var point=entity.pos;var location=new Location(actor.getWorld(),point.x(),point.y(),point.z());
        if(!com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(actor,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,location)||!ready(actor,controller,activation,generation))return InteractionResult.SUCCESS_AND_CANCEL;
        var before=snapshot(controller);var origin=actor.getLocation();EquipmentSlot slot=hand==InteractionHand.MAIN_HAND?EquipmentSlot.HAND:EquipmentSlot.OFF_HAND;
        BooleanSupplier stable=()->ready(actor,controller,activation,generation)&&origin.equals(actor.getLocation())&&before.equals(snapshot(controller));
        boolean transferred;
        try{
            ItemStack output=create(written,recipe,ingredients);
            transferred=PreparedPlayerOutput.exchange(actor,slot,output,plugin,()->stable.getAsBoolean()
                    &&actor.getInventory().getItem(slot).equals(original)&&com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(actor,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,location)&&stable.getAsBoolean(),stable);
        }catch(RuntimeException failure){plugin.getLogger().log(java.util.logging.Level.WARNING,"Kitchen source recipe recording failed",failure);return InteractionResult.SUCCESS_AND_CANCEL;}
        if(transferred)try{user.swingHand(hand);}
        catch(RuntimeException feedback){plugin.getLogger().log(java.util.logging.Level.FINE,"Kitchen source recipe was recorded; feedback failed",feedback);}
        // A recognized source record must not fall through to the old flex-only lookup.
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
    public static ItemStack create(Key written,ExactFoodRecipe recipe,List<Key> ingredients){
        if(!recipe.id().namespace().equals("kaleidoscope_grilling"))throw new IllegalArgumentException("Expected a Grilling source recipe");
        ItemStack output=Items.create(written.asString(),1);if(output==null||output.isEmpty())throw new IllegalStateException("Kitchen written recipe item is unavailable");
        RecipeUtils.setRecipeItem(output,recipe.id(),"flex",CookeryVinegar.normalize(ingredients),recipe.liquids().isEmpty()?null:recipe.liquids().getFirst());return output;
    }
    private boolean ready(Player actor,BlockEntityController controller,long activation,long generation){
        if(!plugin.isEnabled()||plugin.activation()!=activation||plugin.contentGeneration()!=generation||CraftEngine.instance().isReloading()||!Bukkit.isOwnedByCurrentRegion(actor)||!actor.isValid()||actor.isDead()||actor.getGameMode()==GameMode.SPECTATOR)return false;
        var entity=controller.blockEntity();if(entity.world==null||!entity.isValid()||entity.world.world().platformWorld()!=actor.getWorld())return false;
        var pos=entity.pos;return Bukkit.isOwnedByCurrentRegion(actor.getWorld(),pos.x()>>4,pos.z()>>4)&&entity.world.getBlockEntityAtIfLoaded(pos,false)==entity
                &&entity.controller.get(controller.getClass(),0)==controller;
    }
    private static CompoundTag snapshot(BlockEntityController controller){var data=new CompoundTag();controller.saveCustomData(data);return data;}
}
