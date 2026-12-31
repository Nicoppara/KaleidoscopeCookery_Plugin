package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.PreparedPlayerOutput;
import com.dirges.kaleidoscope.runtime.util.ProtectionAccess;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import com.dirges.kaleidoscope.tavern.interior.SofaRules;
import java.util.Arrays;
import java.util.List;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.entity.furniture.*;
import net.momirealms.craftengine.core.entity.furniture.behavior.*;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.entity.player.*;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

public final class TiltedRack extends FurnitureController {
    private static final Key PROFILE = Key.of("kaleidoscope_tavern:tilted_rack");
    private final KaleidoscopeTavernPlugin plugin;
    private final ItemStack[] bottles = new ItemStack[TiltedLayout.SLOTS];
    private BottleStorageContents contents;
    private boolean busy, removed;

    public static FurnitureBehaviorTemplate template(FurnitureDefinition definition, KaleidoscopeTavernPlugin plugin) {
        return new FurnitureBehaviorTemplate(definition) {
            @Override public FurnitureController createController(Furniture furniture) {
                return new TiltedRack(furniture, plugin);
            }
        };
    }

    private TiltedRack(Furniture furniture, KaleidoscopeTavernPlugin plugin) {
        super(furniture);
        this.plugin = plugin;
        Arrays.fill(bottles, ItemStack.empty());
    }

    private Location origin() { return ((BukkitFurniture) furniture).location(); }

    @Override public void loadCustomData(CompoundTag data) {
        for (int i = 0; i < bottles.length; i++) {
            String value = data.getString("bottle_" + i, "");
            bottles[i] = value.isEmpty() ? ItemStack.empty() : Items.decodeBytes(value, 3_000_000);
        }
    }

    @Override public void saveCustomData(CompoundTag data) {
        for (int i = 0; i < bottles.length; i++) {
            data.putString("bottle_" + i, bottles[i].isEmpty() ? "" : Items.encodeBytes(bottles[i]));
        }
    }

    @Override public void onLoad() {
        if (contents != null) onUnload();
        var at = origin();
        var pos = new BlockPos(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        // Display packets are anchored at the block center, including on partial-height supports.
        float dx = (float) (at.getX() - pos.x() - .5);
        float dy = (float) (at.getY() - pos.y());
        float dz = (float) (at.getZ() - pos.z() - .5);
        contents = new BottleStorageContents(plugin, pos, PROFILE, TiltedLayout.SLOTS, (facing, slot) -> {
            var bottle = TiltedLayout.bottle(facing, slot);
            return new BottleStorageLayout.Layout(bottle.x() + dx, bottle.y() + dy, bottle.z() + dz,
                    bottle.scale(), bottle.yaw(), bottle.pitch());
        });
        contents.display.activate();
        render();
    }

    private void render() {
        contents.rebuild(bottles, SofaRules.furnitureFacing(furniture.position().yRot));
    }

    @Override public void onPlayerTrack(Player player) {
        if (contents != null) contents.display.showIfAbsent(player);
    }

    @Override public void onPlayerUntrack(Player player) {
        if (contents != null) contents.display.hide(player);
    }

    @Override public void onUnload() {
        if (contents != null) contents.display.deactivate();
        contents = null;
    }

    @Override public void preRemove(Player player) {
        if (removed) return;
        removed = true;
        onUnload();
        var at = origin();
        for (int i = 0; i < bottles.length; i++) {
            var bottle = bottles[i];
            bottles[i] = ItemStack.empty();
            if (!bottle.isEmpty()) at.getWorld().dropItemNaturally(at, bottle);
        }
    }

    @Override public InteractionResult useOnFurniture(FurnitureHitBox box, InteractEntityContext context) {
        if (context.getPlayer() == null || context.getHand() != InteractionHand.MAIN_HAND)
            return InteractionResult.FAIL;
        var player = (org.bukkit.entity.Player) context.getPlayer().platformPlayer();
        var at = origin();
        if (busy || removed || contents == null || !plugin.isEnabled() || !plugin.cabinetItems().active()
                || !furniture.isValid() || !Bukkit.isOwnedByCurrentRegion(at) || !Bukkit.isOwnedByCurrentRegion(player)
                || player.getGameMode() == GameMode.SPECTATOR || player.getWorld() != at.getWorld()) return InteractionResult.FAIL;
        var hit = context.getClickLocation();
        var facing = SofaRules.furnitureFacing(furniture.position().yRot);
        int slot = TiltedLayout.slot(facing, hit.x - at.getX(), hit.z - at.getZ());
        if (slot < 0) return InteractionResult.FAIL;
        var held = player.getInventory().getItemInMainHand().clone();
        boolean insert = !held.isEmpty();
        var previous = bottles[slot];
        if (insert != previous.isEmpty() || insert && plugin.cabinetItems().kind(PROFILE, held) == CabinetItems.Kind.NONE)
            return InteractionResult.FAIL;
        var stored = insert ? held.asOne() : ItemStack.empty();
        if (insert && stored.serializeAsBytes().length > 2_250_000) return InteractionResult.FAIL;
        var result = !insert ? previous.clone() : held.getAmount() == 1 ? ItemStack.empty() : held.asQuantity(held.getAmount() - 1);
        var access = ProtectionAccess.instance();
        long version = plugin.cabinetItems().version();
        busy = true;
        try {
            boolean ok = PreparedPlayerOutput.replaceHand(player, EquipmentSlot.HAND, held, result, List.of(), plugin,
                    () -> !removed && contents != null && furniture.isValid() && player.getWorld() == at.getWorld()
                            && access.test(player, Action.OPEN_CONTAINER, at)
                            && (insert || access.test(player, Action.PICKUP_CHECK, at)),
                    () -> {
                        if (removed || contents == null || !furniture.isValid() || previous != bottles[slot]
                                || version != plugin.cabinetItems().version()) return false;
                        bottles[slot] = stored;
                        furniture.setUnsaved();
                        return true;
                    });
            if (!ok) return InteractionResult.FAIL;
            render();
            at.getWorld().playSound(at, insert ? "minecraft:block.stone.place" : "minecraft:entity.item_frame.remove_item", 1, 1);
            return InteractionResult.SUCCESS_AND_CANCEL;
        } finally {
            busy = false;
        }
    }
}
