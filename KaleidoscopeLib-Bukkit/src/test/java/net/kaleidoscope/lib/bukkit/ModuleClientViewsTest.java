package net.kaleidoscope.lib.bukkit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import io.netty.channel.*;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.client.ClientViewService.Position;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.*;

class ModuleClientViewsTest {
    private final EmbeddedChannel channel=new EmbeddedChannel();
    private final ModuleContext context=mock(ModuleContext.class);
    private final SharedPlayerSessions sessions=mock(SharedPlayerSessions.class);
    private final Player player=mock(Player.class);
    private ModuleClientViews views;
    @BeforeEach void setup(){
        when(context.id()).thenReturn("test");when(context.active()).thenReturn(true);when(context.logger()).thenReturn(Logger.getLogger("client-view-test"));
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());when(sessions.channel(player)).thenReturn(channel);
        channel.pipeline().addLast("encoder",new ChannelOutboundHandlerAdapter());channel.pipeline().addLast("packet_handler",new ChannelInboundHandlerAdapter());views=new ModuleClientViews(context,sessions);
    }
    @AfterEach void cleanup(){views.close();channel.finishAndReleaseAll();}
    @Test void restoresOnceAfterRemovingOnlyItsOwnHandlers(){
        var calls=new AtomicInteger();var external=new ChannelOutboundHandlerAdapter();channel.pipeline().addFirst("external",external);var handler=new ChannelOutboundHandlerAdapter();
        var view=views.open(player,"fake-item",connection->{assertNull(channel.pipeline().context(handler));assertSame(external,channel.pipeline().get("external"));connection.send("restored");calls.incrementAndGet();});
        view.ready().toCompletableFuture().join();view.intercept("encoder",Position.AFTER,handler).toCompletableFuture().join();assertNotNull(channel.pipeline().context(handler));
        view.execute(()->view.send("shown"));assertEquals("shown",channel.readOutbound());view.close();view.close();assertEquals("restored",channel.readOutbound());assertEquals(1,calls.get());
        assertFalse(view.execute(()->fail("closed task ran")));view.send("late");assertNull(channel.readOutbound());assertFalse(view.active());assertTrue(view.connected());
    }
    @Test void replacementCannotRemoveNewerViewAndKeysRemainIndependent(){
        var first=views.open(player,"same",connection->connection.send("clear-old"));var oldHandler=new ChannelOutboundHandlerAdapter();first.intercept("encoder",Position.BEFORE,oldHandler).toCompletableFuture().join();
        var second=views.open(player,"same",connection->{});var newHandler=new ChannelOutboundHandlerAdapter();second.intercept("encoder",Position.AFTER,newHandler).toCompletableFuture().join();
        var other=views.open(player,"other",connection->{});first.close();assertNull(channel.pipeline().context(oldHandler));assertNotNull(channel.pipeline().context(newHandler));assertTrue(second.active());assertTrue(other.active());assertEquals("clear-old",channel.readOutbound());
    }
    @Test void missingAnchorFailsAndClosesView(){
        var calls=new AtomicInteger();var view=views.open(player,"broken",connection->calls.incrementAndGet());
        assertThrows(java.util.concurrent.CompletionException.class,()->view.intercept("missing",Position.BEFORE,new ChannelOutboundHandlerAdapter()).toCompletableFuture().join());assertFalse(view.active());assertEquals(1,calls.get());
        assertTrue(channel.pipeline().names().stream().noneMatch(name->name.startsWith("kaleidoscope-view-")));
    }
    @Test void disconnectRemovesHooksWithoutSendingRestore(){
        var calls=new AtomicInteger();var view=views.open(player,"disconnect",connection->calls.incrementAndGet());var handler=new ChannelOutboundHandlerAdapter();view.intercept("encoder",Position.BEFORE,handler).toCompletableFuture().join();
        channel.close();assertFalse(view.active());assertFalse(view.connected());assertNull(channel.pipeline().context(handler));assertEquals(0,calls.get());
    }
    @Test void moduleShutdownRestoresEvenAfterActivationEndsAndBlocksNewViews(){
        var calls=new AtomicInteger();var view=views.open(player,"shutdown",connection->calls.incrementAndGet());when(context.active()).thenReturn(false);views.close();assertFalse(view.active());assertEquals(1,calls.get());
        assertThrows(IllegalStateException.class,()->views.open(player,"later",connection->{}));
    }
}
