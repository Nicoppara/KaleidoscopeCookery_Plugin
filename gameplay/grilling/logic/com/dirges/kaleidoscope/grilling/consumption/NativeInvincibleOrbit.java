package com.dirges.kaleidoscope.grilling.consumption;

import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

final class NativeInvincibleOrbit {
    private NativeInvincibleOrbit() { }
    static void validate(){NativeGameplay.bridge();}
    static InvincibilityParticles.Offset sample(Player player){
        if(!Bukkit.isOwnedByCurrentRegion(player)||!player.isValid()||player.isDead())return null;
        var bridge=NativeGameplay.bridge();if(bridge.entityTicks(player)%10!=0)return null;
        return InvincibilityParticles.orbit(bridge.randomDouble(player),bridge.randomDouble(player));
    }
}
