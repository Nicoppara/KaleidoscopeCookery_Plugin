package net.kaleidoscope.lib.bukkit.inventory;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.logging.Logger;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.inventory.InventoryService;
import net.kaleidoscope.lib.api.inventory.InventoryService.DeliveryMode;
import net.kaleidoscope.lib.api.scheduler.ModuleScheduler;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

class ModuleDeliveryQueueTest {
    @TempDir Path directory;
    private final ModuleContext context=mock(ModuleContext.class);
    private final InventoryService inventory=mock(InventoryService.class);
    private final ModuleScheduler scheduler=mock(ModuleScheduler.class);
    private final Player player=mock(Player.class);
    private final ArrayDeque<Runnable> tasks=new ArrayDeque<>();
    private final List<ModuleDeliveryQueue> queues=new ArrayList<>();
    private final ItemStack item=mock(ItemStack.class);
    private MockedStatic<Bukkit> bukkit;
    private MockedStatic<ItemStack> stacks;
    @BeforeEach void setup(){
        when(context.active()).thenReturn(true);when(context.dataDirectory()).thenReturn(directory);when(context.scheduler()).thenReturn(scheduler);when(context.logger()).thenReturn(Logger.getLogger("return-test"));
        var owner=mock(Plugin.class);var server=mock(Server.class);when(context.owner()).thenReturn(owner);when(owner.getServer()).thenReturn(server);doReturn(List.of(player)).when(server).getOnlinePlayers();
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());when(player.getLocation()).thenReturn(new Location(mock(World.class),1,64,1));
        when(item.getType()).thenReturn(Material.BOWL);when(item.getAmount()).thenReturn(1);when(item.serializeAsBytes()).thenReturn(new byte[]{1});when(item.clone()).thenReturn(item);
        when(scheduler.entity(eq(player),any(),any())).thenAnswer(call->{tasks.add(call.getArgument(1));return null;});
        when(inventory.claim(eq(player),anyList(),any(),any())).thenAnswer(call->((BooleanSupplier)call.getArgument(2)).getAsBoolean()&&((BooleanSupplier)call.getArgument(3)).getAsBoolean());
        when(inventory.drop(anyList(),any(),any())).thenAnswer(call->((BooleanSupplier)call.getArgument(1)).getAsBoolean()&&((BooleanSupplier)call.getArgument(2)).getAsBoolean());
        bukkit=mockStatic(Bukkit.class);bukkit.when(()->Bukkit.isOwnedByCurrentRegion(player)).thenReturn(true);
        stacks=mockStatic(ItemStack.class);stacks.when(()->ItemStack.deserializeBytes(any(byte[].class))).thenReturn(item);
    }
    @AfterEach void close(){queues.forEach(ModuleDeliveryQueue::close);stacks.close();bukkit.close();}
    private ModuleDeliveryQueue queue(String file,DeliveryMode mode){var queue=new ModuleDeliveryQueue(context,inventory,file,mode);queues.add(queue);return queue;}
    @Test void defersUntilPlayerTaskAndCoalescesRepeatedRetries()throws Exception{
        var queue=queue("batch.tsv",DeliveryMode.BATCH);queue.defer(player,item);queue.defer(player,item);queue.retry(player);
        verifyNoInteractions(inventory);assertEquals(1,tasks.size());tasks.remove().run();verify(inventory).claim(eq(player),argThat(items->items.size()==2),any(),any());assertNull(new ItemReturnLedger(directory.resolve("batch.tsv")).first(player.getUniqueId()));
    }
    @Test void singleModeAcknowledgesOnlyOneTicketPerRetry()throws Exception{
        var queue=queue("single.tsv",DeliveryMode.ONE_AT_A_TIME);queue.defer(player,item);queue.defer(player,item);tasks.remove().run();
        assertEquals(1,new ItemReturnLedger(directory.resolve("single.tsv")).entries(player.getUniqueId()).size());assertTrue(tasks.isEmpty());queue.retry(player);tasks.remove().run();assertNull(new ItemReturnLedger(directory.resolve("single.tsv")).first(player.getUniqueId()));
    }
    @Test void footDropPreservesNaturalWorldDelivery()throws Exception{
        var queue=queue("foot.tsv",DeliveryMode.DROP_AT_PLAYER);queue.defer(player,item);tasks.remove().run();
        verify(inventory).drop(argThat(outputs->outputs.size()==1&&outputs.getFirst().natural()&&outputs.getFirst().location().equals(player.getLocation())),any(),any());verify(inventory,never()).claim(any(),any(),any(),any());
    }
    @Test void failedDeliveryAndShutdownKeepPersistentTickets()throws Exception{
        when(inventory.claim(any(),any(),any(),any())).thenReturn(false);var queue=queue("retry.tsv",DeliveryMode.BATCH);queue.defer(player,item);tasks.remove().run();assertNotNull(new ItemReturnLedger(directory.resolve("retry.tsv")).first(player.getUniqueId()));
        queue.retry(player);queue.close();tasks.remove().run();verify(inventory,times(1)).claim(any(),any(),any(),any());assertNotNull(new ItemReturnLedger(directory.resolve("retry.tsv")).first(player.getUniqueId()));
    }
}
