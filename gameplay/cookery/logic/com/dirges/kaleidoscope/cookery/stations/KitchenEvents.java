package com.dirges.kaleidoscope.cookery.stations;

import com.dirges.kaleidoscope.cookery.cooking.ApplianceFoodRegistry;
import com.dirges.kaleidoscope.cookery.cooking.ApplianceType;
import com.dirges.kaleidoscope.cookery.cooking.SoupBaseRegistry;
import com.dirges.kaleidoscope.cookery.interaction.FoliaUtil;
import com.dirges.kaleidoscope.cookery.interaction.InteractGuard;
import com.dirges.kaleidoscope.cookery.interaction.InventoryUtils;
import com.dirges.kaleidoscope.cookery.world.HeatSourceUtils;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import com.dirges.kaleidoscope.cookery.ingredients.ItemKeys;
import com.dirges.kaleidoscope.cookery.dining.FruitSkewer;
import net.momirealms.craftengine.bukkit.api.*;
import net.momirealms.craftengine.bukkit.api.event.CustomBlockPlaceEvent;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Player;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.*;
import static com.dirges.kaleidoscope.cookery.stations.KitchenDevice.*;

public final class KitchenEvents implements Listener {


    private final Map<UUID,Long> cooldowns=new ConcurrentHashMap<>();

    @EventHandler(ignoreCancelled=true, priority=EventPriority.MONITOR)
    public void consume(org.bukkit.event.player.PlayerItemConsumeEvent event) {
        var id=CraftEngineItems.getCustomItemId(event.getItem());
        if (id==null) return;
        var actor=event.getPlayer();
        com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin.instance().applyFoodEffects(actor,id.asString());
        switch(id.asString()) {
            case NS+"clay_pot_milk_tea" -> {
                for (var active : actor.getActivePotionEffects()) {
                    if ("HARMFUL".equals(active.getType().getCategory().name()))
                        actor.removePotionEffect(active.getType());
                }
            }
        }
    }
    @EventHandler public void quit(org.bukkit.event.player.PlayerQuitEvent event) {

        LanternLinks.quit(event.getPlayer().getUniqueId());
        cooldowns.remove(event.getPlayer().getUniqueId());
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGH)
    public void place(CustomBlockPlaceEvent event) {
        String id=event.customBlock().id().asString();
        if (!Set.of("kaleidoscope_chinesefood:eggplant_seed","kaleidoscope_chinesefood:pickle_jar",NS+"tea_seed",NS+"kitchen_shelf",NS+"bamboo_tray").contains(id)) return;
        var player=event.player();
        var pos=event.location().toBlockLocation();
        if (!InteractGuard.canPlace(player,pos)) { event.setCancelled(true); return; }
        if ("kaleidoscope_chinesefood:eggplant_seed".equals(id)){
            if(pos.getBlock().getRelative(BlockFace.DOWN).getType()!=Material.FARMLAND)event.setCancelled(true);
            return;
        }
        if ("kaleidoscope_chinesefood:pickle_jar".equals(id))return;
        if (id.equals(NS+"tea_seed")) {
            var ground=pos.getBlock().getRelative(BlockFace.DOWN).getType();
            if (!Tag.DIRT.isTagged(ground)) event.setCancelled(true);
            return;
        }
        if (id.equals(NS+"bamboo_tray")) return;
        var entity=BukkitAdaptor.adapt(pos.getWorld()).storageWorld().getBlockEntityAtIfLoaded(
                new net.momirealms.craftengine.core.world.BlockPos(pos.getBlockX(),pos.getBlockY(),pos.getBlockZ()),true);
        var device=entity==null?null:entity.controller.get(KitchenDevice.class,0);
        if (device==null) {event.setCancelled(true);return;}
        if (id.equals(NS+"kitchen_shelf")) {
            device.front=player.getFacing().getOppositeFace();
            device.isolated=player.isSneaking();
            device.owner=player.getUniqueId();
            device.authorize(player);
        }
        device.changed();
        device.refreshShelf(true);
    }

    @EventHandler(ignoreCancelled=true,priority=EventPriority.MONITOR)
    public void ham(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player actor) || !(event.getEntity() instanceof LivingEntity target)
                || event.getCause()!=org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK
                || event.getFinalDamage()<=0 || !Key.of(NS+"hercules_ham_bat").equals(
                    CraftEngineItems.getCustomItemId(actor.getInventory().getItemInMainHand()))) return;
        long now=actor.getWorld().getGameTime();
        if (cooldowns.getOrDefault(actor.getUniqueId(),0L)>now) return;
        var ham=actor.getInventory().getItemInMainHand();
        if(actor.hasCooldown(ham))return;
        actor.setCooldown(ham,160);
        cooldowns.put(actor.getUniqueId(),now+160);
        actor.setSaturation(Math.max(0, actor.getSaturation()-5));
        actor.setFoodLevel(Math.max(0,actor.getFoodLevel()-5));
        var at = target.getLocation();
        target.getWorld().playSound(at, "minecraft:block.anvil.land", 0.8f, 0.85f);
        target.getWorld().playSound(at, "minecraft:entity.player.attack.knockback", 1f, 0.7f);
        var facing = actor.getLocation();
        facing.setPitch(0);
        var direction=facing.getDirection();
        target.knockback(4,-direction.getX(),-direction.getZ());
    }

    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGHEST)
    public void dispense(BlockDispenseEvent event) {
        Block source=event.getBlock();
        if(source.getType()!=Material.DISPENSER || !(source.getBlockData() instanceof Directional facing)) return;
        Block target=source.getRelative(facing.getFacing());
        if(!accessible(target)) return;
        var state=CraftEngineBlocks.getCustomBlockState(target);
        if(state==null) return;
        String id=state.owner().value().id().asString();
        if(!Set.of(NS+"pot",NS+"stockpot",NS+"fruit_basket",NS+"bamboo_tray",NS+"chopping_board",NS+"teapot").contains(id)) return;
        // Let the dispenser eject a surplus lid normally, including at other appliances.
        if (ItemKeys.STOCKPOT_LID.equals(CraftEngineItems.getCustomItemId(event.getItem()))) {
            if (!id.equals(NS+"stockpot")) return;
            var pot = at(target, StockpotController.class);
            if (pot == null || pot.hasLid()) return;
        }
        if(!(source.getState(false) instanceof Dispenser original))return;
        var sourceInventory=original.getInventory();
        var storage=BukkitAdaptor.adapt(target.getWorld()).storageWorld();
        var pos=new net.momirealms.craftengine.core.world.BlockPos(target.getX(),target.getY(),target.getZ());
        var originalDevice=storage.getBlockEntityAtIfLoaded(pos,false);
        var stack=event.getItem().asQuantity(1);
        event.setCancelled(true);
        // Vanilla restores the reserved stack when the cancelled event returns.
        FoliaUtil.runLater(()->{
            if(!event.isCancelled() || !accessible(source) || !accessible(target)
                    || !(source.getState(false) instanceof Dispenser dispenser)
                    || !(source.getBlockData() instanceof Directional direction) || direction.getFacing()!=facing.getFacing()) return;
            if(!sourceInventory.equals(dispenser.getInventory()) || originalDevice==null || !originalDevice.isValid()
                    || storage.getBlockEntityAtIfLoaded(pos,false)!=originalDevice)return;
            var current=CraftEngineBlocks.getCustomBlockState(target);
            if(current==null || !id.equals(current.owner().value().id().asString())) return;
            var inv=dispenser.getInventory();
            for(int i=0;i<inv.getSize();i++) {
                var entry=inv.getItem(i);
                if(entry==null || entry.isEmpty() || !entry.isSimilar(stack)) continue;
                inv.setItem(i,entry.getAmount()==1?null:entry.asQuantity(entry.getAmount()-1));
                ItemStack back=apply(source,target,target.getRelative(direction.getFacing()),id,BukkitItemManager.instance().wrap(stack.clone()),stack);
                if(back!=null && !back.isEmpty()) {
                    if(!(source.getState(false) instanceof Dispenser live) || !inv.equals(live.getInventory())){
                        source.getWorld().dropItem(source.getLocation().add(.5,.5,.5),back);
                        return;
                    }
                    for(var extra:inv.addItem(back).values()) source.getWorld().dropItem(source.getLocation().add(.5,.5,.5),extra);
                }
                return;
            }
        },1,source.getLocation());
    }
    private static ItemStack apply(Block source,Block b,Block output,String kind,Item input,ItemStack original) {
        if(kind.equals(NS+"chopping_board")) {
            var board=at(b,ChoppingBoardController.class);
            if (board==null) return original;
            if (Set.of(ItemKeys.DIAMOND_KITCHEN_KNIFE,ItemKeys.IRON_KITCHEN_KNIFE,
                    ItemKeys.GOLD_KITCHEN_KNIFE,ItemKeys.NETHERITE_KITCHEN_KNIFE).contains(input.id())) {
                board.cut(QuickKnife.level(original), null, original);
                return original;
            }
            return board.place(input)?null:original;
        }
        if(kind.equals(NS+"bamboo_tray")) {
            var tray=at(b,KitchenDevice.class);
            return tray!=null && tray.insertHopper(input)?null:original;
        }
        if(kind.equals(NS+"teapot")) {
            var tea=at(b,TeapotController.class);
            if(tea==null) return original;
            Key liquid=switch(input.id().asString()) {
                case "minecraft:water_bucket" -> ItemKeys.WATER;
                case "minecraft:milk_bucket" -> Key.of("minecraft:milk");
                case "minecraft:lava_bucket" -> ItemKeys.LAVA;
                default -> null;
            };
            if(liquid!=null) return tea.addFluidBucket(null,null,input,liquid)?new ItemStack(Material.BUCKET):original;
            return tea.addIngredient(null,input)?null:original;
        }
        if(kind.equals(NS+"fruit_basket")) {
            var basket=at(b,FruitBasketController.class);
            return basket!=null && basket.putOn(input)==1?null:original;
        }
        var level=BukkitAdaptor.adapt(b.getWorld()).minecraftWorld();
        boolean hot=HeatSourceUtils.isHeatSource(level,LocationUtils.toBlockPos(b.getX(),b.getY()-1,b.getZ()));
        var key=input.id();
        if(kind.equals(NS+"pot")) {
            var pot=at(b,PotController.class);
            if(pot==null) return original;
            if(key.equals(ItemKeys.KITCHEN_SHOVEL)) {
                var product=pot.peekResult();
                if (!product.isEmpty() && pot.resultCarrier()==null) {
                    int amount=pot.resultCount();
                    pot.consumeResult(amount);
                    while(amount>0) {
                        int n=Math.min(amount,Math.max(1,product.maxStackSize()));
                        KitchenTransfer.output(source,output,ItemStackUtils.getBukkitStack(product.copyWithCount(n)));
                        amount-=n;
                    }
                } else pot.stirFry(hot,null,original);
                return original;
            }
            if(key.equals(ItemKeys.OIL) && !pot.hasOil() && pot.peekResult().isEmpty()) {
                pot.setHasOil(true);
                return null;
            }
            var out=pot.peekResult();
            if(!out.isEmpty() && key.equals(pot.resultCarrier())) {
                pot.consumeResult(1);
                KitchenTransfer.output(source,output,ItemStackUtils.getBukkitStack(out));
            return null;
            }
            return pot.addIngredient(input,hot,null)?null:original;
        }
        var pot=at(b,StockpotController.class);
        if(pot==null) return original;
        if (key.equals(ItemKeys.STOCKPOT_LID)) {
            if (!pot.addLid(input)) return original;
            var face = source.getFace(b);
            source.getWorld().playEffect(source.getLocation(), Effect.CLICK2, 0);
            source.getWorld().playEffect(source.getLocation(), Effect.SMOKE, face);
            return null;
        }
        if(pot.hasLid()) return original;
        if(SoupBaseRegistry.instance().isSoupBase(key))
            return pot.addSoupBase(key,hot)?new ItemStack(Material.BUCKET):original;
        var preview=pot.peekResult();
        if (!preview.isEmpty() && FruitSkewer.SYRUP.equals(preview.id())) {
            var coated=InventoryUtils.createOrEmpty(FruitSkewer.candied(key));
            if (coated.isEmpty() || pot.takeOutResult().isEmpty()) return original;
            KitchenTransfer.output(source,output,ItemStackUtils.getBukkitStack(coated));
            return null;
        }
        if(!preview.isEmpty() && key.equals(pot.resultCarrier())) {
            KitchenTransfer.output(source,output,ItemStackUtils.getBukkitStack(pot.takeOutResult()));
            return null;
        }
        return ApplianceFoodRegistry.instance().isAllowed(ApplianceType.STOCKPOT,key) && pot.addIngredient(input)?null:original;
    }
}
