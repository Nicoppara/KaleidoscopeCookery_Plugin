package com.dirges.kaleidoscope.chinesefood;

import com.dirges.kaleidoscope.runtime.block.RegionBlockAccess;
import com.dirges.kaleidoscope.runtime.block.ExtensionShapes;
import com.dirges.kaleidoscope.runtime.util.Items;
import io.papermc.paper.event.block.BlockPreDispenseEvent;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import org.bukkit.*;
import org.bukkit.block.Dispenser;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

final class SkyLanterns implements Listener, AutoCloseable {
    static final String ID = "kaleidoscope_chinesefood:kongming_lantern";
    private final ModulePlugin plugin;
    private final Set<ItemDisplay> flying = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;

    SkyLanterns(ModulePlugin plugin, ExtensionShapes shapes) {
        this.plugin = plugin;
        shapes.register(ID, s -> new double[][]{{2,0,2,14,16,14}}, true);
        BlockBehaviors.register(Key.of(ID), (block, section) -> new BukkitBlockBehavior(block) {
            @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext ctx, ImmutableBlockState state) {
                return state.with(state.<Direction>getProperty("facing"), ctx.getHorizontalDirection().opposite());
            }
            @Override public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) {
                return true;
            }
            @Override public InteractionResult useOnBlock(UseOnContext ctx, ImmutableBlockState state) {
                if (ctx.getPlayer() == null) return InteractionResult.PASS;
                var player = (Player) ctx.getPlayer().platformPlayer();
                var slot = ctx.getHand() == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
                var at = RegionBlockAccess.location((World) ctx.getLevel().platformWorld(), ctx.getClickedPos());
                return light(player, slot, at, state);
            }
        });
    }

    private InteractionResult light(Player player, EquipmentSlot slot, Location at, ImmutableBlockState state) {
        if (closed || !plugin.isEnabled() || !Bukkit.isOwnedByCurrentRegion(player)
                || !RegionBlockAccess.owned(at) || player.getGameMode() == GameMode.SPECTATOR) return InteractionResult.FAIL;
        var held = player.getInventory().getItem(slot).clone();
        boolean charge = held.getType() == Material.FIRE_CHARGE;
        if (!charge && held.getType() != Material.FLINT_AND_STEEL) return InteractionResult.PASS;
        var access = plugin.context().protection();
        if (!access.allowed(player, Action.INTERACT, at) || !access.allowed(player, Action.BREAK, at)
                || CraftEngineBlocks.getCustomBlockState(at.getBlock()) != state) return InteractionResult.FAIL;
        var body = launch(at.add(.5,.5,.5), new Vector());
        if (body == null) return InteractionResult.FAIL;
        // Spawning a display can invoke another plugin. Recheck both sources before charging.
        if (!held.equals(player.getInventory().getItem(slot)) || CraftEngineBlocks.getCustomBlockState(at.getBlock()) != state
                || !CraftEngineBlocks.remove(at.getBlock(), null, false, false, false)) {
            body.remove();
            return InteractionResult.FAIL;
        }
        if (player.getGameMode() != GameMode.CREATIVE) {
            if (charge) player.getInventory().setItem(slot, held.asQuantity(held.getAmount() - 1));
            else player.damageItemStack(slot, 1);
        }
        sound(at);
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void dispense(BlockPreDispenseEvent event) {
        var block = event.getBlock();
        var item = event.getItemStack();
        if (block.getType() != Material.DISPENSER || item.getType() != Material.PAPER || !ID.equals(Items.id(item))) return;
        event.setCancelled(true);
        if (closed || !plugin.isEnabled() || !RegionBlockAccess.owned(block.getLocation())
                || !(block.getState(false) instanceof Dispenser dispenser)) return;
        var inventory = dispenser.getInventory();
        int slot = event.getSlot();
        var before = inventory.getItem(slot);
        if (before == null || !before.isSimilar(item)) return;
        before = before.clone();
        var direction = ((Directional) block.getBlockData()).getFacing().getDirection();
        var at = block.getLocation().add(.5,.5,.5).add(direction);
        if (!RegionBlockAccess.owned(at) || !plugin.context().protection().automationAllowed(at)) return;
        var approval = new BlockDispenseEvent(block, before.asOne(), direction.multiply(.3).setY(.1));
        if (!approval.callEvent() || !approval.getItem().equals(before.asOne()) || closed) return;
        var velocity = approval.getVelocity();
        if (!(velocity.lengthSquared() <= 1)) return;
        var body = launch(at, velocity);
        if (body == null) return;
        if (!(block.getState(false) instanceof Dispenser live) || !inventory.equals(live.getInventory())
                || !before.equals(inventory.getItem(slot))) {
            body.remove();
            return;
        }
        inventory.setItem(slot, before.getAmount() == 1 ? null : before.asQuantity(before.getAmount()-1));
        sound(at);
    }

    private void sound(Location at) {
        at.getWorld().playSound(at, Sound.ITEM_FIRECHARGE_USE, SoundCategory.BLOCKS, 1, 1);
    }

    private ItemDisplay launch(Location at, Vector velocity) {
        var model = Items.create(ID, 1);
        if (model == null) return null;
        var world = at.getWorld();
        var body = world.spawn(at, ItemDisplay.class, entity -> {
            entity.setItemStack(model);
            entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            entity.setPersistent(false);
            entity.setGravity(false);
            entity.setInvulnerable(true);
            entity.setBrightness(new Display.Brightness(15, 15));
            entity.setDisplayWidth(1);
            entity.setDisplayHeight(1);
            entity.setTeleportDuration(1);
            var transform = entity.getTransformation();
            transform.getTranslation().y = .5f;
            entity.setTransformation(transform);
        });
        if (!body.isValid()) return null;
        flying.add(body);
        if (closed || !plugin.isEnabled()) {
            flying.remove(body);
            body.remove();
            return null;
        }
        var motion = new LanternMotion(body.getUniqueId(), at.getX(), at.getY(), at.getZ(),
                velocity.getX(), velocity.getY(), velocity.getZ());
        Object handle = CraftEntityProxy.INSTANCE.getEntity(body);
        var task = ModuleTasks.entity(body).runAtFixedRate(plugin, job -> {
            if (closed || !body.isValid() || !advance(world, handle, motion)) {
                job.cancel();
                flying.remove(body);
                if (body.isValid()) body.remove();
            }
        }, () -> flying.remove(body), 1, 1);
        if (task != null && !task.isCancelled()) return body;
        flying.remove(body);
        body.remove();
        return null;
    }

    private static boolean advance(World world, Object handle, LanternMotion motion) {
        int oldX = (int) Math.floor(motion.x) >> 4, oldZ = (int) Math.floor(motion.z) >> 4;
        int top = world.getMaxHeight() - 1;
        if (!motion.advance(top)) return false;
        int x = (int) Math.floor(motion.x), y = (int) Math.floor(motion.y), z = (int) Math.floor(motion.z);
        if (!RegionBlockAccess.ownedChunk(world, x >> 4, z >> 4)) return false;
        if ((motion.age == 1 || motion.age % 10 == 0 || oldX != (x >> 4) || oldZ != (z >> 4))
                && world.getPlayersSeeingChunk(x >> 4, z >> 4).isEmpty()) return false;
        if (motion.age > 1 && y <= top && (world.getBlockAt(x, y, z).getType() == Material.WATER
                || y < top && world.getBlockAt(x, y + 1, z).getType().isSolid())) return false;
        // Same-region display movement only. Never schedule a teleport or load a chunk on each step.
        EntityProxy.INSTANCE.setPos(handle, motion.x, motion.y, motion.z);
        EntityProxy.INSTANCE.setRot(handle, motion.yaw, 0);
        return true;
    }

    @Override public void close() {
        closed = true;
        var engine = ModulePlugin.find("CraftEngine");
        for (var body : flying) {
            if (Bukkit.isOwnedByCurrentRegion(body)) body.remove();
            else if (engine != null && engine.isEnabled())
                ModuleTasks.entity(body).run(engine, job -> body.remove(), null);
        }
        flying.clear();
    }
}
