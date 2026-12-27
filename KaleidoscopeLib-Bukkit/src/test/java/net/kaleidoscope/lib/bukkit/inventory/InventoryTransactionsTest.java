package net.kaleidoscope.lib.bukkit.inventory;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static net.kaleidoscope.lib.bukkit.inventory.TestItems.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import net.kaleidoscope.lib.api.inventory.*;
import org.bukkit.*;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.*;
import org.mockito.MockedStatic;

class InventoryTransactionsTest {
    private MockedStatic<Bukkit> bukkit;
    @BeforeEach void setup(){bukkit=mockStatic(Bukkit.class);emptyStacks(bukkit);}
    @AfterEach void close(){bukkit.close();}
    @Test void mergesSelectedThenOffhandThenStorageAndPreservesArmor(){
        var before=empty();before.set(4,item(Material.STONE,63));before.set(40,item(Material.STONE,62));before.set(0,item(Material.STONE,60));before.set(36,item(Material.DIAMOND,1));
        var plan=InventoryTransactions.plan(before,4,List.of(item(Material.STONE,5)),-1,false);
        assertEquals(64,plan.inventory().get(4).getAmount());assertEquals(64,plan.inventory().get(40).getAmount());assertEquals(62,plan.inventory().get(0).getAmount());
        assertEquals(before.get(36),plan.inventory().get(36));assertTrue(plan.excess().isEmpty());assertEquals(63,before.get(4).getAmount());
    }
    @Test void fullStorageDoesNotFillEmptyOffhandOrArmor(){
        var before=empty();for(int i=0;i<36;i++)before.set(i,item(Material.STONE,64));
        var plan=InventoryTransactions.plan(before,0,List.of(item(Material.DIAMOND,2)),-1,false);
        assertTrue(InventoryTransactions.empty(plan.inventory().get(40)));assertTrue(InventoryTransactions.empty(plan.inventory().get(36)));assertEquals(item(Material.DIAMOND,2),plan.excess().getFirst());
    }
    @Test void batchReusesFreedContainerSlotAndReturnsOnlyUnplacedItems() {
        var before = empty();
        for (int i = 0; i < 36; i++) before.set(i, item(Material.STONE, 64));
        before.set(2, item(Material.BOWL, 1));
        before.set(40, item(Material.DIAMOND, 63));
        var outputs = List.of(item(Material.DIAMOND, 3), item(Material.DIAMOND, 64), item(Material.STONE, 2));

        var plan = InventoryTransactions.plan(before, 2, outputs, 2, false);

        assertEquals(item(Material.DIAMOND, 64), plan.inventory().get(2));
        assertEquals(item(Material.DIAMOND, 64), plan.inventory().get(40));
        assertEquals(List.of(item(Material.DIAMOND, 2), item(Material.STONE, 2)), plan.excess());
        assertEquals(item(Material.BOWL, 1), before.get(2));
        assertEquals(item(Material.DIAMOND, 63), before.get(40));
        assertEquals(item(Material.DIAMOND, 3), outputs.getFirst());
    }
    @Test void survivalChargesOneContainerAndCreativeKeepsIt(){
        var before=empty();before.set(0,item(Material.BOWL,2));
        assertEquals(1,InventoryTransactions.plan(before,0,List.of(),0,false).inventory().getFirst().getAmount());
        assertEquals(2,InventoryTransactions.plan(before,0,List.of(),0,true).inventory().getFirst().getAmount());
        assertThrows(IllegalArgumentException.class,()->InventoryTransactions.plan(empty(),0,List.of(),0,false));
    }
    @Test void planAndStorageResultsDoNotExposeOwnedStacks(){
        var before=empty();before.set(0,item(Material.STONE,1));var plan=InventoryTransactions.plan(before,0,List.of(),-1,false);
        before.getFirst().setAmount(50);plan.inventory().getFirst().setAmount(20);assertEquals(1,plan.inventory().getFirst().getAmount());
        var storage=PlayerStoragePlan.add(plan.inventory().subList(0,37),0,item(Material.STONE,1));storage.inventory().getFirst().setAmount(30);assertEquals(2,storage.inventory().getFirst().getAmount());
    }
    @Test void sourceRefusalAndExceptionRestoreInventory(){
        var slots=empty();slots.set(0,item(Material.BOWL,1));var inventory=inventory(slots);var before=InventoryTransactions.snapshot(inventory);var after=new ArrayList<>(before);after.set(0,item(Material.DIAMOND,1));
        assertFalse(InventoryTransactions.commitSource(inventory,before,after,()->true,()->false));assertTrue(InventoryTransactions.same(before,slots));
        assertThrows(IllegalStateException.class,()->InventoryTransactions.commitSource(inventory,before,after,()->true,()->{throw new IllegalStateException("source refused");}));assertTrue(InventoryTransactions.same(before,slots));
    }
    @Test void rollbackPreservesForeignWrites(){
        var slots=empty();var inventory=inventory(slots);var before=InventoryTransactions.snapshot(inventory);var after=new ArrayList<>(before);after.set(0,item(Material.DIAMOND,1));after.set(1,item(Material.BOWL,1));
        assertFalse(InventoryTransactions.commitSource(inventory,before,after,()->true,()->{slots.set(0,item(Material.GOLD_INGOT,1));return false;}));
        assertEquals(item(Material.GOLD_INGOT,1),slots.getFirst());assertTrue(InventoryTransactions.empty(slots.get(1)));
    }
    @Test void rejectsStaleSnapshotsAndRollsBackPartialWriteFailures(){
        var slots=empty();var inventory=inventory(slots);var before=InventoryTransactions.snapshot(inventory);var after=new ArrayList<>(before);after.set(0,item(Material.DIAMOND,1));after.set(1,item(Material.BOWL,1));
        slots.set(2,item(Material.STONE,1));assertThrows(IllegalStateException.class,()->InventoryTransactions.commitInventory(inventory,before,after,()->true));assertNull(slots.getFirst());
        slots.set(2,null);doThrow(new IllegalStateException("slot failure")).when(inventory).setItem(eq(1),any(ItemStack.class));
        assertThrows(IllegalStateException.class,()->InventoryTransactions.commitInventory(inventory,before,after,()->true));assertTrue(InventoryTransactions.empty(slots.getFirst()));
    }
    @Test void neverCommitsSourceAfterLosingRegionOwnership(){
        var slots=empty();var inventory=inventory(slots);var before=InventoryTransactions.snapshot(inventory);var after=new ArrayList<>(before);after.set(0,item(Material.DIAMOND,1));
        var owner=new AtomicBoolean(true);var source=new AtomicBoolean();doAnswer(call->{slots.set(0,call.getArgument(1));owner.set(false);return null;}).when(inventory).setItem(eq(0),any(ItemStack.class));
        assertThrows(IllegalStateException.class,()->InventoryTransactions.commitSource(inventory,before,after,owner::get,()->{source.set(true);return true;}));assertFalse(source.get());
    }
}
