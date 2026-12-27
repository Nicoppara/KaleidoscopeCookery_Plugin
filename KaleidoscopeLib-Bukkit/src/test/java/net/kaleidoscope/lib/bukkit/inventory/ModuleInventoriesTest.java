package net.kaleidoscope.lib.bukkit.inventory;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static net.kaleidoscope.lib.bukkit.inventory.TestItems.*;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.inventory.InventoryService.WorldOutput;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

class ModuleInventoriesTest {
    @TempDir Path directory;
    private final ModuleContext context=mock(ModuleContext.class);
    private final SharedEntityRollback cleanup=mock(SharedEntityRollback.class);
    private final Player player=mock(Player.class);
    private final World world=mock(World.class);
    private final List<ItemStack> slots=empty();
    private MockedStatic<Bukkit> bukkit;
    private ModuleInventories service;
    @BeforeEach void setup(){
        when(context.active()).thenReturn(true);when(context.dataDirectory()).thenReturn(directory);when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        var storage=inventory(slots);when(player.getInventory()).thenReturn(storage);when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);when(player.getLocation()).thenReturn(new Location(world,0,64,0));
        when(world.isChunkLoaded(anyInt(),anyInt())).thenReturn(true);
        bukkit=mockStatic(Bukkit.class);bukkit.when(()->Bukkit.isOwnedByCurrentRegion(any(Entity.class))).thenReturn(true);bukkit.when(()->Bukkit.isOwnedByCurrentRegion(any(Location.class))).thenReturn(true);bukkit.when(()->Bukkit.getPlayer(player.getUniqueId())).thenReturn(player);
        emptyStacks(bukkit);
        service=new ModuleInventories(context,cleanup);
    }
    @AfterEach void close(){service.close();bukkit.close();}
    @Test void copiesOutputBeforeCallbacksAndRejectsCrossModuleReentry(){
        var other=new ModuleInventories(context,cleanup);var output=item(Material.BOWL,1);var nested=new AtomicBoolean(true);
        assertTrue(service.claim(player,List.of(output),()->{output.setAmount(30);nested.set(other.claim(player,List.of(item(Material.STONE,1)),()->true,()->true));return true;},()->true));
        assertFalse(nested.get());assertEquals(item(Material.BOWL,1),slots.getFirst());other.close();
    }
    @Test void refusingSourceRestoresChargedHandAndOutput(){
        slots.set(0,item(Material.BOWL,2));assertFalse(service.exchange(player,org.bukkit.inventory.EquipmentSlot.HAND,item(Material.DIAMOND,1),()->true,()->false));
        assertEquals(item(Material.BOWL,2),slots.getFirst());assertTrue(net.kaleidoscope.lib.api.inventory.InventoryTransactions.empty(slots.get(1)));
    }
    @Test void cancelledOverflowIsDiscardedWithoutConsumingSource(){
        for(int slot=0;slot<36;slot++)slots.set(slot,item(Material.STONE,64));var drop=mock(Item.class);var committed=new AtomicBoolean();
        when(world.dropItem(any(Location.class),any(ItemStack.class),any())).thenAnswer(call->{Consumer<Item> initialize=call.getArgument(2);initialize.accept(drop);return drop;});
        assertFalse(service.claim(player,List.of(item(Material.BOWL,1)),()->true,()->{committed.set(true);return true;}));assertFalse(committed.get());verify(cleanup).discard(drop);
    }
    @Test void cancelledOverflowPreservesOffhandDoughAndCursorTransaction() {
        for (int i = 0; i < 36; i++) slots.set(i, item(Material.STONE, 64));
        slots.set(40, item(Material.WHEAT, 3));
        var drop = mock(Item.class);
        when(world.dropItem(any(Location.class), any(ItemStack.class), any())).thenAnswer(call -> {
            Consumer<Item> initialize = call.getArgument(2);
            initialize.accept(drop);
            return drop; // invalid after the spawn callback
        });
        var reward = List.of(item(Material.BREAD, 1));
        assertFalse(service.replaceHand(player, org.bukkit.inventory.EquipmentSlot.OFF_HAND,
                item(Material.WHEAT, 3), item(Material.WHEAT, 2), reward, () -> true, () -> true));
        assertEquals(item(Material.WHEAT, 3), slots.get(40));

        var replacement = new ArrayList<>(slots);
        replacement.set(3, item(Material.STONE, 63));
        var cursorChanged = new AtomicBoolean();
        assertFalse(service.exchangeInventory(player, slots, replacement, reward, () -> true, () -> {
            cursorChanged.set(true);
            return true;
        }));
        assertFalse(cursorChanged.get());
        assertEquals(item(Material.STONE, 64), slots.get(3));
        verify(cleanup, times(2)).discard(drop);
    }
    @Test void sourceChangeRollsBackAllPreparedWorldDrops(){
        var drops=new ArrayList<Item>();when(world.dropItem(any(Location.class),any(ItemStack.class),any())).thenAnswer(call->{var drop=mock(Item.class);when(drop.isValid()).thenReturn(true);when(drop.getItemStack()).thenReturn(call.getArgument(1));drops.add(drop);Consumer<Item> initialize=call.getArgument(2);initialize.accept(drop);return drop;});
        var valid=new AtomicBoolean(true);var at=player.getLocation();var first=new WorldOutput(at,item(Material.BOWL,1),drop->{},false);var second=new WorldOutput(at,item(Material.DIAMOND,1),drop->valid.set(false),false);
        assertFalse(service.drop(List.of(first,second),valid::get,()->fail("consumed invalid source")));assertEquals(2,drops.size());drops.forEach(drop->verify(cleanup).discard(drop));
    }
    @Test void rejectsWorldOutputOnAnotherRegion(){
        bukkit.when(()->Bukkit.isOwnedByCurrentRegion(any(Location.class))).thenReturn(false);
        assertFalse(service.drop(List.of(new WorldOutput(player.getLocation(),item(Material.BOWL,1),drop->{},true)),()->true,()->fail("wrong region")));verify(world,never()).dropItemNaturally(any(Location.class),any(ItemStack.class),any());
    }
    @Test void closedServiceCannotPublish(){
        service.close();assertFalse(service.claim(player,List.of(item(Material.BOWL,1)),()->fail("closed"),()->fail("closed")));
    }
}
