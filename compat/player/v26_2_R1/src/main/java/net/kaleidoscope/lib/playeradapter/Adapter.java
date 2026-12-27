package net.kaleidoscope.lib.playeradapter;

import net.kaleidoscope.lib.api.internal.PlayerPacketAdapter;
import io.netty.channel.Channel;
import org.bukkit.entity.Player;
import net.minecraft.network.Connection;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSpectatorActionPacket;
import net.minecraft.network.protocol.game.ServerboundTeleportToEntityPacket;

/** Compiled against the matching server; only the protected connection field needs native access. */
public final class Adapter implements PlayerPacketAdapter {
    private static final java.lang.reflect.Field CONNECTION;
    static {
        try { CONNECTION=ServerCommonPacketListenerImpl.class.getDeclaredField("connection"); CONNECTION.setAccessible(true); }
        catch(ReflectiveOperationException failure){throw new ExceptionInInitializerError(failure);}
    }
    public boolean isRespawnRequest(Object packet) {
        return packet instanceof ServerboundClientCommandPacket command
                && command.getAction() == ServerboundClientCommandPacket.Action.PERFORM_RESPAWN;
    }
    public boolean isSpectatorTeleport(Object packet) {
        return packet instanceof ServerboundTeleportToEntityPacket
                || packet instanceof ServerboundSpectatorActionPacket;
    }
    public boolean supportsClientTicks(){return true;}
    public boolean isClientTick(Object packet){return packet instanceof net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;}
    public Channel channel(Player player) {
        var listener=((CraftPlayer)player).getHandle().connection;
        if(listener==null)return null;
        try{return ((Connection)CONNECTION.get(listener)).channel;}
        catch(IllegalAccessException failure){throw new IllegalStateException("Cannot access player connection",failure);}
    }
}
