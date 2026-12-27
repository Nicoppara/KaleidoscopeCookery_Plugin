package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.runtime.effect.EffectProfiles.Effect;
import com.dirges.kaleidoscope.tavern.serving.DrinkSplash;
import com.dirges.kaleidoscope.tavern.serving.TavernProtection;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.world.BlockPos;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.block.BlockBreakEvent;
import java.util.*;

public final class DrinkEvents implements Listener {
    private final KaleidoscopeTavernPlugin plugin;
    public DrinkEvents(KaleidoscopeTavernPlugin plugin) { this.plugin = plugin; }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void protectFurnitureAnchor(BlockBreakEvent event) {
        var block = event.getBlock();
        if (!plugin.isEnabled() || !Bukkit.isOwnedByCurrentRegion(block.getLocation())) return;
        var state = CraftEngineBlocks.getCustomBlockState(block);
        if (state == null || state.behavior().getFirst(DrinkBehavior.class) == null) return;
        var entity = BukkitAdaptor.adapt(block.getWorld()).storageWorld()
                .getBlockEntityAtIfLoaded(new BlockPos(block.getX(), block.getY(), block.getZ()), false);
        var drink = entity == null ? null : entity.controller.get(DrinkController.class, 0);
        if (drink != null && drink.blocksDirectBreak(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void drops(BlockBreakEvent event) {
        var block = event.getBlock();
        var state = CraftEngineBlocks.getCustomBlockState(block);
        if (state == null || state.behavior().getFirst(DrinkBehavior.class) == null) return;
        var entity = BukkitAdaptor.adapt(block.getWorld()).storageWorld().getBlockEntityAtIfLoaded(new BlockPos(block.getX(), block.getY(), block.getZ()));
        DrinkController controller = entity == null ? null : entity.controller.get(DrinkController.class, 0);
        if (controller != null) {
            if (!controller.pendingDelivery() && event.isDropItems() && controller.furnitureAllowsDrops() && event.getPlayer().getGameMode() != GameMode.CREATIVE) controller.allowDrops();
            else controller.suppressDrops();
        }
    }
    public static void shatter(KaleidoscopeTavernPlugin plugin, Projectile projectile, org.bukkit.block.Block block) {
        if(!plugin.isEnabled()||!plugin.feature("projectile-shatter")||!Bukkit.isOwnedByCurrentRegion(block.getLocation()))return;
        var state = CraftEngineBlocks.getCustomBlockState(block);
        DrinkBehavior behavior = state == null ? null : state.behavior().getFirst(DrinkBehavior.class);
        if (behavior == null) return;
        var storage=BukkitAdaptor.adapt(block.getWorld()).storageWorld();var pos=new BlockPos(block.getX(),block.getY(),block.getZ());var entity=storage.getBlockEntityAtIfLoaded(pos,false);
        DrinkController controller=entity==null?null:entity.controller.get(DrinkController.class,0);
        if(controller==null||!entity.isValid()||entity.blockState!=state||controller.pendingDelivery())return;
        var before=controller.contents().stream().map(org.bukkit.inventory.ItemStack::clone).toList();long activation=plugin.activation(),generation=plugin.contentGeneration();
        var shooter = projectile.getShooter();
        if(controller.itemId().equals("kaleidoscope_tavern:molotov")
                && !TavernProtection.allowed(shooter,block.getLocation()))return;
        var bottle = behavior.bottled ? before.stream().max(Comparator.comparingInt(DrinkData::quality))
                .filter(item -> DrinkData.quality(item) > 0).orElse(null) : null;
        if (bottle != null && !DrinkSplash.allowed(plugin, shooter, block.getLocation(), bottle, DrinkData.quality(bottle))) return;
        if (shooter instanceof Player player) {
            if (!Bukkit.isOwnedByCurrentRegion(player) || !com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player, net.kaleidoscope.lib.api.protection.ProtectionService.Action.BREAK, block.getLocation())) return;
        } else if (shooter instanceof Entity && !Boolean.TRUE.equals(block.getWorld().getGameRuleValue(GameRule.MOB_GRIEFING))) return;
        if(!plugin.isEnabled()||!plugin.feature("projectile-shatter")||plugin.activation()!=activation||plugin.contentGeneration()!=generation||!Bukkit.isOwnedByCurrentRegion(block.getLocation())
                ||shooter instanceof Player player&&!Bukkit.isOwnedByCurrentRegion(player)||CraftEngineBlocks.getCustomBlockState(block)!=state
                ||storage.getBlockEntityAtIfLoaded(pos,false)!=entity||!controller.matches(state,before))return;
        var contents = controller.shatter();
        if(contents==null)return;
        if (controller.itemId().equals("kaleidoscope_tavern:molotov") && plugin.molotovs() != null)
            plugin.molotovs().stationary(block.getLocation().add(.5, .5, .5), shooter);
        if (bottle != null) DrinkSplash.spawn(plugin, block.getLocation(), bottle, DrinkData.quality(bottle), shooter);
        block.getWorld().playSound(block.getLocation(), "minecraft:block.glass.break", 1, 1);
        block.getWorld().spawnParticle(Particle.BLOCK, block.getLocation().add(0.5, 0.5, 0.5), 24, 0.2, 0.3, 0.2, Material.GLASS.createBlockData());
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void splash(PotionSplashEvent event) {
        if (event instanceof io.papermc.paper.event.entity.WaterBottleSplashEvent) return;
        List<Effect> effects;
        try { effects = DrinkSplash.effects(event.getPotion()); }
        catch (RuntimeException error) { plugin.getLogger().warning("Invalid persisted drink splash data: " + error.getMessage()); return; }
        if (effects.isEmpty()) return;
        var shooter = event.getPotion().getShooter();
        var impact = event.getPotion().getLocation();
        for (LivingEntity target : event.getAffectedEntities()) {
            List<Effect> scaled = scaledEffects(effects, event.getIntensity(target), plugin.effects()::instant);
            if (!scaled.isEmpty()) net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(target).run(plugin, task ->
                    TavernProtection.applySplash(shooter, impact, target, scaled,
                            permitted -> plugin.effectProfiles().applyEffects(target, permitted, plugin.effects())), null);
        }
    }

    static List<Effect> scaledEffects(List<Effect> effects, double intensity, java.util.function.Predicate<String> instant) {
        if (!Double.isFinite(intensity) || intensity <= 0) return List.of();
        return effects.stream().map(effect -> instant.test(effect.id()) ? effect
                : new Effect(effect.id(), (int) (effect.ticks() * intensity + 0.5), effect.amplifier(), 1))
                .filter(effect -> instant.test(effect.id()) || effect.ticks() > 20).toList();
    }
}
