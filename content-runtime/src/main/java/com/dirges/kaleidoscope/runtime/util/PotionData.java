package com.dirges.kaleidoscope.runtime.util;

import java.util.*;
import org.bukkit.Color;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;

public final class PotionData {
    private PotionData() { }
    public static List<PotionEffect> effects(PotionMeta potion){
        var effects=new ArrayList<PotionEffect>();var base=potion.getBasePotionType();if(base!=null)effects.addAll(base.getPotionEffects());
        effects.addAll(potion.getCustomEffects());return List.copyOf(effects);
    }
    public static Color color(PotionMeta potion){
        if(potion.hasColor())return potion.getColor();long red=0,green=0,blue=0,weight=0;
        for(var effect:effects(potion))if(effect.hasParticles()){int w=effect.getAmplifier()+1;var c=effect.getType().getColor();red+=(long)c.getRed()*w;green+=(long)c.getGreen()*w;blue+=(long)c.getBlue()*w;weight+=w;}
        return weight==0?Color.fromRGB(0x385DC6):Color.fromRGB((int)(red/weight),(int)(green/weight),(int)(blue/weight));
    }
}
