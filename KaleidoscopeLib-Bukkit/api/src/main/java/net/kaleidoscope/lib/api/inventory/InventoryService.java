package net.kaleidoscope.lib.api.inventory;

import java.util.List;
import java.util.function.BooleanSupplier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;

/** Synchronous transactions on the player's owning thread. Commit must refuse without side effects or consume all sources. */
public interface InventoryService {
    record WorldOutput(org.bukkit.Location location,ItemStack item,java.util.function.Consumer<org.bukkit.entity.Item> initialize,boolean natural) {
        public WorldOutput {
            location=java.util.Objects.requireNonNull(location).clone();item=InventoryTransactions.copy(item);java.util.Objects.requireNonNull(initialize);
            if(InventoryTransactions.empty(item))throw new IllegalArgumentException("Missing output item");
        }
        @Override public org.bukkit.Location location(){return location.clone();}
        @Override public ItemStack item(){return item.clone();}
    }
    boolean drop(List<WorldOutput> outputs,BooleanSupplier valid,BooleanSupplier commit);
    boolean claim(Player player,List<ItemStack> outputs,BooleanSupplier valid,BooleanSupplier commit);
    boolean exchange(Player player,EquipmentSlot hand,ItemStack output,BooleanSupplier valid,BooleanSupplier commit);
    boolean consume(Player player,EquipmentSlot hand,List<ItemStack> outputs,boolean consumeCreative,BooleanSupplier valid,BooleanSupplier commit);
    boolean replaceHand(Player player,EquipmentSlot hand,ItemStack expected,ItemStack replacement,List<ItemStack> outputs,BooleanSupplier valid,BooleanSupplier commit);
    boolean replaceHands(Player player,ItemStack main,ItemStack off,ItemStack nextMain,ItemStack nextOff,List<ItemStack> outputs,BooleanSupplier valid,BooleanSupplier commit);
    boolean exchangeInventory(Player player,List<ItemStack> expected,List<ItemStack> replacement,List<ItemStack> outputs,BooleanSupplier valid,BooleanSupplier commit);
    /** Each queue owns a file in this module's directory; existing v1 return records are preserved. */
    DeliveryQueue deliveryQueue(String fileName, DeliveryMode mode);
    enum DeliveryMode { ONE_AT_A_TIME, BATCH, DROP_AT_PLAYER }
}
