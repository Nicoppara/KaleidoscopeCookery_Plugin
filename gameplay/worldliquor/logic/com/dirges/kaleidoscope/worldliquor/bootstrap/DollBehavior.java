package com.dirges.kaleidoscope.worldliquor.bootstrap;

import com.dirges.kaleidoscope.runtime.block.RegionBlockAccess;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.entity.furniture.*;
import net.momirealms.craftengine.core.entity.furniture.behavior.*;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** World-scoped cooldown entries expire even when the doll is removed. */
final class DollBehavior extends FurnitureController {
    private static final String NS = "kaleidoscope_world_liquor:";
    private static final int COOLDOWN = 20;
    private record Spot(UUID world, BlockPos pos) {}
    private final ModulePlugin plugin;
    private final Map<Spot,Long> fed;

    static void register(ModulePlugin plugin) {
        var active = new ConcurrentHashMap<Spot,Long>();
        plugin.context().own(active::clear);
        FurnitureBehaviors.register(Key.of(NS + "doll"), (definition, section) -> new FurnitureBehaviorTemplate(definition) {
            @Override public FurnitureController createController(Furniture furniture) {
                return new DollBehavior(furniture, plugin, active);
            }
        });
    }

    private DollBehavior(Furniture furniture, ModulePlugin plugin, Map<Spot,Long> fed) {
        super(furniture);
        this.plugin = plugin;
        this.fed = fed;
    }

    @Override public InteractionResult useOnFurniture(FurnitureHitBox hitbox, InteractEntityContext context) {
        if (!furniture.isValid() || context.getPlayer() == null || context.getHand() != InteractionHand.MAIN_HAND)
            return InteractionResult.PASS;
        var player = (Player) context.getPlayer().platformPlayer();
        var location = ((BukkitFurniture) furniture).location();
        var world = location.getWorld();
        var pos = new BlockPos(location.getBlockX(), location.getBlockY(), location.getBlockZ());
        if (world != player.getWorld()) return InteractionResult.FAIL;
        if (!plugin.isEnabled() || !Bukkit.isOwnedByCurrentRegion(player) || !RegionBlockAccess.owned(world, pos)
                || player.getGameMode() == GameMode.SPECTATOR) return InteractionResult.FAIL;
        var stack = player.getInventory().getItemInMainHand();
        if (!stack.isEmpty() && (!furniture.id().asString().equals(NS + "doll_4")
                || !"kaleidoscope_twilight:pochi_pudding".equals(Items.id(stack)))) return InteractionResult.PASS;
        var at = RegionBlockAccess.location(world, pos).add(.5, .5, .5);
        if (!plugin.context().protection().allowed(player, Action.INTERACT, at)) return InteractionResult.FAIL;
        if (stack.isEmpty()) {
            var random = ThreadLocalRandom.current();
            world.spawnParticle(Particle.NOTE, at.clone().add(random.nextDouble(-.1, .1),random.nextDouble(.25),
                    random.nextDouble(-.1,.1)), 0, random.nextInt(24) / 24.0, 0, 0, 1);
            world.playSound(at, NS + "duck_toy", SoundCategory.BLOCKS, 1, .75f + random.nextFloat() * .5f);
        } else {
            var key = new Spot(world.getUID(), pos);
            long now = world.getGameTime();
            if (now < fed.getOrDefault(key, 0L)) return InteractionResult.PASS;
            long until = now + COOLDOWN;
            fed.put(key, until);
            ModuleTasks.region().runDelayed(plugin, world, pos.x() >> 4, pos.z() >> 4,
                    task -> fed.remove(key, until), COOLDOWN);
            if (player.getGameMode() != GameMode.CREATIVE) {
                Items.consume(player, stack);
                Items.give(player, new ItemStack(Material.BOWL));
            }
            world.playSound(at, NS + "pochi_pudding_feed", SoundCategory.PLAYERS, 1, 1);
            world.spawnParticle(Particle.HEART, at.add(0,1,0), 7, .4,.15,.4,.15);
            player.addPotionEffect(new PotionEffect(PotionEffectType.LUCK, 2652, 0, false, true));
        }
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
}
