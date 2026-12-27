package com.dirges.kaleidoscope.grilling.pantry;

import net.kaleidoscope.lib.api.client.ClientProtocol;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;

import java.nio.ByteBuffer;

/** Accepted strikes only. Trackers and the actor get a short cosmetic cue, never a gameplay instruction. */
public final class OilPressAnimation {
    private static final String CHANNEL="dirges_kaleidoscope:oil_press_strike/v2";
    private OilPressAnimation() { }

    public static void start(org.bukkit.plugin.Plugin owner, Player actor, EquipmentSlot hand, boolean mainHandTool) {
        if (!Bukkit.isOwnedByCurrentRegion(actor) || !actor.isOnline()) return;
        int toolId=mainHandTool?com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().itemId(actor.getInventory().getItemInMainHand()):-1;
        var id=actor.getUniqueId();
        byte[] body=ByteBuffer.allocate(28).putInt(actor.getEntityId()).putLong(id.getMostSignificantBits())
                .putLong(id.getLeastSignificantBits()).putInt(actor.getTicksLived()).putInt(toolId).array();
        var packet=new net.kaleidoscope.lib.api.client.ClientPayload(CHANNEL,body);
        var hit=actor.getEyeLocation();
        hit.add(hit.getDirection().multiply(1.15));
        send(owner,actor,packet,hit);
        for(var observer:actor.getTrackedBy())if(observer!=actor)send(owner,observer,packet,hit);
        // Vanilla clients discard the cue and still see the ordinary swing.
        if(hand==EquipmentSlot.HAND)actor.swingMainHand();else actor.swingOffHand();
    }

    private static void send(org.bukkit.plugin.Plugin owner, Player viewer, net.kaleidoscope.lib.api.client.ClientPayload packet, org.bukkit.Location hit) {
        if(ClientProtocol.supports(viewer.getListeningPluginChannels(), CHANNEL))
            net.kaleidoscope.lib.api.client.ClientPayloads.send(owner,viewer,packet);
        else viewer.spawnParticle(org.bukkit.Particle.CRIT,hit,5,.12,.1,.12,.035);
    }
}
