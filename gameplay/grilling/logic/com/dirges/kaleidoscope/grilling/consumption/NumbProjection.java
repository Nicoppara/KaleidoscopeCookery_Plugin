package com.dirges.kaleidoscope.grilling.consumption;

import net.kaleidoscope.lib.api.client.ClientProtocol;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** The original moves only the affected player's own crosshair; do not broadcast it to trackers. */
final class NumbProjection implements AutoCloseable {
    private final org.bukkit.plugin.Plugin owner;
    NumbProjection(org.bukkit.plugin.Plugin owner){this.owner=owner;}
    private static final String CHANNEL = "dirges_kaleidoscope:numb_crosshair/self_v1";
    private final Map<UUID, Player> active = new HashMap<>();
    private boolean closed;

    synchronized void update(Player actor, boolean on, boolean rebind) {
        if (closed || !Bukkit.isOwnedByCurrentRegion(actor) || !actor.isOnline()) return;
        UUID id = actor.getUniqueId();
        if (on) {
            if (active.put(id, actor) == actor && !rebind) return;
        } else if (!active.remove(id, actor)) return;
        byte[] data = ByteBuffer.allocate(Integer.BYTES + 2 * Long.BYTES + 1)
                .putInt(actor.getEntityId()).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits())
                .put((byte) (on ? 1 : 0)).array();
        send(actor, new net.kaleidoscope.lib.api.client.ClientPayload(CHANNEL,data));
    }

    void tick(Player actor,int tick) {
        if(ClientProtocol.supports(actor.getListeningPluginChannels(), CHANNEL)) {
            if(tick%30==0)update(actor,true,true);
            return;
        }
        if(tick%3!=0)return;
        var eye=actor.getEyeLocation();
        var forward=eye.getDirection();
        double yaw=Math.toRadians(eye.getYaw()),angle=tick*.11;
        var right=new org.bukkit.util.Vector(-Math.cos(yaw),0,-Math.sin(yaw));
        var up=right.clone().crossProduct(forward);
        var pos=eye.add(forward.multiply(1.35)).add(right.multiply(.17*Math.cos(angle))).add(up.multiply(.17*Math.sin(angle)));
        actor.spawnParticle(org.bukkit.Particle.DUST,pos,1,0,0,0,0,
                new org.bukkit.Particle.DustOptions(org.bukkit.Color.fromRGB(0xd8a22a),.28f));
    }

    synchronized void departed(Player actor) { active.remove(actor.getUniqueId(), actor); }

    private void send(Player actor, net.kaleidoscope.lib.api.client.ClientPayload packet) {
        if(ClientProtocol.supports(actor.getListeningPluginChannels(), CHANNEL)) net.kaleidoscope.lib.api.client.ClientPayloads.send(owner,actor,packet);
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        var reset = new net.kaleidoscope.lib.api.client.ClientPayload(CHANNEL,new byte[0]);
        for (Player actor : active.values()) send(actor, reset);
        active.clear();
    }
}
