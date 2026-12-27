package net.kaleidoscope.lib.api.internal;

import io.netty.channel.Channel;
import org.bukkit.entity.Player;

/** Host SPI; implemented against each exact Minecraft dependency. Never exposed to gameplay. */
public interface PlayerPacketAdapter {
    boolean isRespawnRequest(Object packet);
    boolean isSpectatorTeleport(Object packet);
    Channel channel(Player player);
    default boolean supportsClientTicks(){return true;}
    default boolean isClientTick(Object packet){return false;}
}
