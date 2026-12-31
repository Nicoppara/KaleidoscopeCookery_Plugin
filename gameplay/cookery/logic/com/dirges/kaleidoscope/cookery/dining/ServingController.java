package com.dirges.kaleidoscope.cookery.dining;

import com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin;
import com.dirges.kaleidoscope.cookery.interaction.InteractGuard;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import com.dirges.kaleidoscope.runtime.util.ProtectionAccess;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.kaleidoscope.lib.api.inventory.InventoryService.WorldOutput;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.api.event.FurnitureBreakEvent;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.entity.furniture.*;
import net.momirealms.craftengine.core.entity.furniture.behavior.*;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.inventory.EquipmentSlot;

/** Plate variants count portions taken. Stack variants count extra pieces placed. */
public final class ServingController extends FurnitureController {
    private final Portions portions;
    private boolean busy;

    public static FurnitureBehaviorTemplate template(FurnitureDefinition definition, ConfigSection config) {
        var portions = new Portions(config.getNonNullIdentifier("food").asString(),
                config.getInt("capacity", 0), config.getBoolean("stack", false),
                config.getString("second", ""));
        return new FurnitureBehaviorTemplate(definition) {
            @Override public FurnitureController createController(Furniture furniture) {
                return new ServingController(furniture, portions);
            }
        };
    }

    private ServingController(Furniture furniture, Portions portions) {
        super(furniture);
        this.portions = portions;
    }

    @Override public InteractionResult useOnFurniture(FurnitureHitBox box, InteractEntityContext context) {
        var plugin = KaleidoscopeCookeryPlugin.instance();
        if (busy || plugin == null || !plugin.isEnabled() || context.getPlayer() == null
                || context.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.FAIL;
        var player = (org.bukkit.entity.Player) context.getPlayer().platformPlayer();
        var at = ((BukkitFurniture) furniture).location();
        if (!Bukkit.isOwnedByCurrentRegion(at) || !Bukkit.isOwnedByCurrentRegion(player)
                || !furniture.isValid() || player.getWorld() != at.getWorld()
                || player.getGameMode() == GameMode.SPECTATOR) return InteractionResult.FAIL;
        var before = furniture.currentVariant();
        var held = player.getInventory().getItemInMainHand().clone();
        var change = portions.change(before.name(), Items.id(held));
        if (change == null) return InteractionResult.FAIL;
        BooleanSupplier valid = () -> plugin.isEnabled() && Bukkit.isOwnedByCurrentRegion(player)
                && player.getWorld() == at.getWorld() && furniture.isValid() && furniture.currentVariant() == before
                && player.getInventory().getItemInMainHand().equals(held);
        busy = true;
        try {
            if (!InteractGuard.canInteract(player, at)
                    || !(change.add() ? InteractGuard.canPlace(player, at)
                            : ProtectionAccess.instance().test(player, Action.PICKUP_CHECK, at))
                    || !valid.getAsBoolean()) return InteractionResult.FAIL;
            if (change.remove()) {
                if (!InteractGuard.canRemoveServing(player, at)) return InteractionResult.FAIL;
                var event = new FurnitureBreakEvent(player, (BukkitFurniture) furniture);
                if (!event.callEvent() || !event.dropItems() || !valid.getAsBoolean()) return InteractionResult.FAIL;
            }
            BooleanSupplier commit = () -> {
                if (!furniture.isValid() || before != furniture.currentVariant()) return false;
                if (change.remove()) {
                    var meta = furniture.metaDataEntity.minecraftEntity();
                    var bridge = NativeGameplay.bridge();
                    return CraftEngineFurniture.remove(furniture, context.getPlayer(), false, false)
                            && bridge.wasDiscarded(meta);
                }
                if (!furniture.setVariant(change.next(), true)) return false;
                furniture.setUnsaved();
                return true;
            };
            var inventory = plugin.context().inventories();
            boolean success;
            if (change.add()) {
                success = inventory.consume(player, EquipmentSlot.HAND, List.of(), false, valid, commit);
            } else {
                var output = change.output().stream().map(id -> Items.create(id, 1)).toList();
                if (output.stream().anyMatch(item -> item == null || item.isEmpty())) return InteractionResult.FAIL;
                success = held.isEmpty() ? inventory.claim(player, output, valid, commit)
                        : inventory.drop(output.stream().map(item -> new WorldOutput(at, item, drop -> {}, true)).toList(), valid, commit);
            }
            if (!success) return InteractionResult.FAIL;
            player.swingMainHand();
            return InteractionResult.SUCCESS_AND_CANCEL;
        } finally {
            busy = false;
        }
    }
}
