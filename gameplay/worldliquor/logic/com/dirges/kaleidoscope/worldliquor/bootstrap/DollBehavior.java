package com.dirges.kaleidoscope.worldliquor.bootstrap;

import com.dirges.kaleidoscope.runtime.block.RegionBlockAccess;
import com.dirges.kaleidoscope.runtime.block.ExtensionShapes;
import com.dirges.kaleidoscope.runtime.util.Items;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** World-scoped cooldown entries expire even when the doll is removed. */
final class DollBehavior extends WaterloggedBlockBehavior {
    private static final String NS = "kaleidoscope_world_liquor:";
    private static final int COOLDOWN = 20;
    private record Spot(UUID world, BlockPos pos) {}
    private final ModulePlugin plugin;
    private final Map<Spot,Long> fed;

    static void register(ModulePlugin plugin) {
        var shapes = plugin.context().own(new ExtensionShapes());
        plugin.context().registerListener(shapes);
        var active = new ConcurrentHashMap<Spot,Long>();
        plugin.context().own(active::clear);
        BlockBehaviors.register(Key.of(NS + "doll"), (block, section) -> new DollBehavior(block, plugin, active));
        for (int i = 0; i < 6; i++) shapes.register(NS + "doll_" + i, s -> new double[][]{{2,0,2,14,12,14}}, true);
    }
    private DollBehavior(BlockDefinition definition, ModulePlugin plugin, Map<Spot,Long> fed) {
        super(definition, definition.defaultState().getProperty("waterlogged"));
        this.plugin = plugin;
        this.fed = fed;
    }

    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        var next = super.updateStateForPlacement(context, state);
        return next == null ? null : next.with(state.<Direction>getProperty("facing"), context.getHorizontalDirection().opposite());
    }
    @Override public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) {
        return context.getPlayer() != null && context.getPlayer().getItemInHand(InteractionHand.MAIN_HAND).id()
                .asString().equals("kaleidoscope_twilight:pochi_pudding");
    }
    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (context.getPlayer() == null || context.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        var player = (Player) context.getPlayer().platformPlayer();
        var world = (World) context.getLevel().platformWorld();
        var pos = context.getClickedPos();
        if (!plugin.isEnabled() || !Bukkit.isOwnedByCurrentRegion(player) || !RegionBlockAccess.owned(world, pos)
                || player.getGameMode() == GameMode.SPECTATOR) return InteractionResult.FAIL;
        var stack = player.getInventory().getItemInMainHand();
        if (!stack.isEmpty() && (!blockDefinition.id().asString().equals(NS + "doll_4")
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
