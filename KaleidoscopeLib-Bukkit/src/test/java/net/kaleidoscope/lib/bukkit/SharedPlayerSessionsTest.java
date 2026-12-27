package net.kaleidoscope.lib.bukkit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import io.netty.buffer.*;
import io.netty.channel.*;
import io.netty.channel.embedded.EmbeddedChannel;
import io.papermc.paper.threadedregions.scheduler.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;
import java.util.logging.Logger;
import net.kaleidoscope.lib.api.internal.PlayerPacketAdapter;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

class SharedPlayerSessionsTest {
    private final Plugin host=mock(Plugin.class);
    private final Object request=new Object();
    private final EmbeddedChannel channel=new EmbeddedChannel();
    private Player player(){var player=mock(Player.class);when(player.getUniqueId()).thenReturn(UUID.randomUUID());when(player.isOnline()).thenReturn(true);return player;}
    private SharedPlayerSessions service(){
        channel.pipeline().addLast("packet_handler",new ChannelInboundHandlerAdapter());
        when(host.getLogger()).thenReturn(Logger.getLogger("player-test"));
        return new SharedPlayerSessions(host,new PlayerPacketAdapter(){
            public Channel channel(Player player){return channel;}
            public boolean isRespawnRequest(Object packet){return packet==request;}
            public boolean isSpectatorTeleport(Object packet){return packet instanceof ByteBuf;}
        },true);
    }
    @Test void overlappingLeasesBlockUntilLastCloseAndReleaseDiscardedBuffers()throws Exception {
        var service=service();var player=player();
        var first=service.blockSpectatorTeleport(player);var second=service.blockSpectatorTeleport(player);
        ByteBuf packet=Unpooled.buffer().writeByte(1);assertFalse(channel.writeInbound(packet));assertEquals(0,packet.refCnt());
        first.close();first.close();assertFalse(channel.writeInbound(Unpooled.buffer().writeByte(2)));
        second.close();ByteBuf passed=Unpooled.buffer().writeByte(3);assertTrue(channel.writeInbound(passed));assertSame(passed,channel.readInbound());passed.release();
        service.close();channel.runPendingTasks();assertNull(channel.pipeline().get("kaleidoscope_player_sessions"));channel.finishAndReleaseAll();
    }
    @Test void respawnPacketWaitsForLivingPlayerAndBukkitEventCoalesces()throws Exception {
        var service=service();var player=player();AtomicBoolean dead=new AtomicBoolean(true);when(player.isDead()).thenAnswer(call->dead.get());
        EntityScheduler scheduler=mock(EntityScheduler.class);when(player.getScheduler()).thenReturn(scheduler);
        AtomicReference<Consumer<ScheduledTask>> tick=new AtomicReference<>();ScheduledTask task=mock(ScheduledTask.class);
        when(scheduler.runAtFixedRate(eq(host),any(),any(),eq(1L),eq(1L))).thenAnswer(call->{tick.set(call.getArgument(1));return task;});
        var lease=service.blockSpectatorTeleport(player);AtomicInteger calls=new AtomicInteger();service.onRespawn(ignored->calls.incrementAndGet());
        channel.writeInbound(request);assertSame(request,channel.readInbound());assertNotNull(tick.get());assertEquals(0,calls.get());
        var event=mock(PlayerRespawnEvent.class);when(event.getPlayer()).thenReturn(player);service.respawned(event);
        verify(scheduler,times(1)).runAtFixedRate(eq(host),any(),any(),eq(1L),eq(1L));
        tick.get().accept(task);assertEquals(0,calls.get());dead.set(false);tick.get().accept(task);assertEquals(1,calls.get());verify(task).cancel();
        lease.close();service.close();channel.finishAndReleaseAll();
    }
    @Test void selectsAllPreviouslySupportedPacketVersions() {
        assertNull(PlayerPacketAdapters.revision("1.21.1"));
        assertEquals("v1_21_R5",PlayerPacketAdapters.revision("1.21.8"));
        assertEquals("v26_1_R1",PlayerPacketAdapters.revision("26.1"));
        assertEquals("v26_3",PlayerPacketAdapters.revision("26.3"));
        assertEquals("v26_4",PlayerPacketAdapters.revision("26.4"));
        assertEquals("v26_4",PlayerPacketAdapters.revision("26.4.1"));
        assertNull(PlayerPacketAdapters.revision("26.4.2"));
        assertNull(PlayerPacketAdapters.revision("27.1"));
    }
}
