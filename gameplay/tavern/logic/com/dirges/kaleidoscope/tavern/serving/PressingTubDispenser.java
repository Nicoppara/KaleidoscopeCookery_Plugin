package com.dirges.kaleidoscope.tavern.serving;

import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.PreparedEntityOutput;
import com.dirges.kaleidoscope.tavern.cellar.PressingTubBehavior;
import com.dirges.kaleidoscope.tavern.cellar.PressingTubController;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import io.papermc.paper.event.block.BlockPreDispenseEvent;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.block.data.Directional;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;

/** Paper's bucket preflight has no real storage world and rebuilds the native result without CE components. */
public final class PressingTubDispenser implements Listener, AutoCloseable {
    private final KaleidoscopeTavernPlugin plugin;
    private final long activation;
    private final Set<Block> pending=ConcurrentHashMap.newKeySet();
    private volatile boolean closed;

    public PressingTubDispenser(KaleidoscopeTavernPlugin plugin) {
        this.plugin=plugin;
        activation=plugin.activation();
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void beforeDispense(BlockPreDispenseEvent event) {
        if (closed || !plugin.isEnabled() || !"minecraft:bucket".equals(Items.id(event.getItemStack()))) return;
        Block source=event.getBlock();
        if (!owned(source) || source.getType()!=Material.DISPENSER || !(source.getBlockData() instanceof Directional data)) return;
        BlockFace facing=data.getFacing();
        Block target=source.getRelative(facing);
        PressingTubController tub=controller(target);
        if (tub==null) return;
        var offer=tub.dispenserOffer();
        if (offer==null) return; // Empty, partial and waterlogged tubs keep native bucket behavior.
        if (!(source.getState(false) instanceof Dispenser dispenser)) return;
        Inventory inventory=dispenser.getInventory();
        int slot=event.getSlot();
        if (slot<0 || slot>=inventory.getSize()) return;
        ItemStack held=inventory.getItem(slot);
        if (held==null || !held.equals(event.getItemStack())) return;
        ItemStack selected=held.clone();
        event.setCancelled(true);
        if (!active() || !pending.add(source)) return;
        long generation=plugin.contentGeneration();
        try {
            net.kaleidoscope.lib.api.runtime.ModuleTasks.region().run(plugin,source.getLocation(),task -> {
                try {
                    if (event.isCancelled()) dispense(source,target,facing,inventory,slot,selected,tub,offer,generation);
                } catch (RuntimeException | LinkageError error) {
                    plugin.getLogger().log(Level.WARNING,"Pressing-tub dispenser transfer failed",error);
                } finally { pending.remove(source); }
            });
        } catch (RuntimeException error) { pending.remove(source); throw error; }
    }

    private void dispense(Block source, Block target, BlockFace face, Inventory inventory, int slot, ItemStack selected,
                          PressingTubController tub, PressingTubController.DispenserOffer offer, long generation) {
        BooleanSupplier sourceOwned=()->sameInventory(source,inventory);
        BooleanSupplier valid=()->active() && plugin.contentGeneration()==generation && sourceOwned.getAsBoolean() &&
                source.getBlockData() instanceof Directional d && d.getFacing()==face && controller(target)==tub && offer.equals(tub.dispenserOffer());
        if (!valid.getAsBoolean() || !selected.equals(inventory.getItem(slot))) return;
        ItemStack cost=selected.asOne();
        var event=new BlockDispenseEvent(source,cost.clone(),target.getLocation().toVector());
        if (!event.callEvent() || !cost.equals(event.getItem()) || !target.getLocation().toVector().equals(event.getVelocity()) ||
                !valid.getAsBoolean() || !selected.equals(inventory.getItem(slot))) return;
        ItemStack result=Items.create(offer.result(),1);
        if (result==null || result.isEmpty() || !offer.result().equals(Items.id(result))) return;
        var plan=BucketInventoryTransaction.plan(inventory.getStorageContents(),slot,result,inventory.getMaxStackSize());
        BooleanSupplier commit=()->BucketInventoryTransaction.commit(inventory,plan,valid,sourceOwned,()->tub.finishDispenserOffer(offer));
        boolean taken;
        if (plan.overflow()==null) taken=commit.getAsBoolean();
        else {
            var direction=face.getDirection();
            var output=source.getLocation().toCenterLocation().add(direction.clone().multiply(.7));
            taken=PreparedEntityOutput.give(output,plan.overflow(),plugin,item->{
                item.setPickupDelay(10); item.setVelocity(direction.clone().multiply(.2));
            },()->valid.getAsBoolean() && BucketInventoryTransaction.unchanged(inventory,plan),commit);
        }
        if (taken && owned(source)) {
            var world=BukkitAdaptor.adapt(source.getWorld());
            var pos=new BlockPos(source.getX(),source.getY(),source.getZ());
            world.levelEvent(1000,pos,0);
            world.levelEvent(2000,pos,Direction.valueOf(face.name()).data3d());
        }
    }

    private static boolean owned(Block block) {
        var world=block.getWorld();
        return block.getY()>=world.getMinHeight() && block.getY()<world.getMaxHeight() &&
                world.isChunkLoaded(block.getX()>>4,block.getZ()>>4) && Bukkit.isOwnedByCurrentRegion(block.getLocation());
    }

    private static boolean sameInventory(Block source, Inventory expected) {
        return owned(source) && source.getType()==Material.DISPENSER && source.getState(false) instanceof Dispenser live && live.getInventory().equals(expected);
    }

    private static PressingTubController controller(Block target) {
        if (!owned(target)) return null;
        var state=CraftEngineBlocks.getCustomBlockState(target);
        if (state==null || state.behavior().getFirst(PressingTubBehavior.class)==null) return null;
        var storage=BukkitAdaptor.adapt(target.getWorld()).storageWorld();
        var entity=storage==null?null:storage.getBlockEntityAtIfLoaded(new BlockPos(target.getX(),target.getY(),target.getZ()));
        return entity==null?null:entity.controller.get(PressingTubController.class,0);
    }

    private boolean active() {
        return !closed && plugin.isEnabled() && plugin.activation()==activation && !CraftEngine.instance().isReloading();
    }

    @Override public void close() {
        closed=true;
        pending.clear();
        HandlerList.unregisterAll(this);
    }
}
