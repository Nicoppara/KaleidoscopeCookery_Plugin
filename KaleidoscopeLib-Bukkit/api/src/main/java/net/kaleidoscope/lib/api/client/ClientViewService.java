package net.kaleidoscope.lib.api.client;

import io.netty.channel.ChannelHandler;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;
import org.bukkit.entity.Player;

/** Connection leases own only transport and cleanup; protocol-specific packets stay with their provider. */
public interface ClientViewService {
    /** Call on the player's thread. Replacing the same key closes the previous view first. */
    Connection open(Player player,String key,Consumer<Connection> restore);
    enum Position { BEFORE, AFTER }
    interface Connection extends AutoCloseable {
        CompletionStage<Void> ready();
        CompletionStage<Void> intercept(String anchor,Position position,ChannelHandler handler);
        /** Queues work on this connection's event loop, never on a world/entity thread. */
        boolean execute(Runnable action);
        /** Send from execute or restore only; closed views cannot publish later packets. */
        void send(Object packet);
        boolean active();
        /** Whether the wire is still connected, including while restore is running. */
        boolean connected();
        @Override void close();
    }
}
