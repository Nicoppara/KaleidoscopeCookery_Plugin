package com.dirges.kaleidoscope.runtime.util;
import net.kaleidoscope.lib.api.protection.ProtectionService;
import org.bukkit.*;
import org.bukkit.entity.*;

/** Neutral interface to Lib's single protection integration. */
public final class ProtectionAccess {
    private static final ProtectionAccess INSTANCE=new ProtectionAccess();
    public static ProtectionAccess instance(){return INSTANCE;}
    public boolean test(Player player,ProtectionService.Action action,Object target){
        var service=Bukkit.getServicesManager().load(ProtectionService.class);
        if(service==null)return false;
        if(target instanceof Location location)return service.allowed(player,action,location);
        if(target instanceof Entity entity)return service.allowed(player,action,entity);
        return false;
    }
}
