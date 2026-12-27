package com.dirges.kaleidoscope.runtime.plugin;

import org.bukkit.entity.Player;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;

public abstract class EffectModule extends ModulePlugin {
    protected EffectModule(net.kaleidoscope.lib.api.ModuleContext context,String name,String version){
        super(context,name,version);
    }
    public abstract String namespace();
    public abstract long activation();
    public boolean clientCamera(Player player){return false;}
    public abstract void refreshEffectHud(Player player);
    public abstract void heartbeatEffectHud(Player player);
    public abstract void clearEffectHud(Player player);
    public float tipsyStrength(){return net.kaleidoscope.lib.api.client.TipsyMotion.DEFAULT_STRENGTH;}
}
