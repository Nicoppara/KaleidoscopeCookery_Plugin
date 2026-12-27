package net.kaleidoscope.lib.api.client;

import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Bukkit's transport avoids depending on the server fork's native payload constructor. */
public final class ClientPayloads {
    private ClientPayloads() { }
    public static void send(Plugin owner,Player player,ClientPayload payload){
        if(owner instanceof net.kaleidoscope.lib.api.runtime.ModulePlugin module)owner=module.owner();
        // Bukkit disables the host before invoking module shutdown callbacks.
        if(!owner.isEnabled() || !player.isOnline())return;
        var messenger=owner.getServer().getMessenger();
        if(!messenger.isOutgoingChannelRegistered(owner,payload.channel()))synchronized(ClientPayloads.class){
            if(!messenger.isOutgoingChannelRegistered(owner,payload.channel()))messenger.registerOutgoingPluginChannel(owner,payload.channel());
        }
        if(owner.isEnabled())player.sendPluginMessage(owner,payload.channel(),payload.bytes());
    }
}
