package com.dirges.kaleidoscope.tavern.mixology;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import com.dirges.kaleidoscope.runtime.effect.EffectTooltipText;
import java.util.*;

/** Source PotionUtils formatting, with vanilla attribute information supplied by Paper. */
public final class DrinkTooltipText {
    private DrinkTooltipText(){ }
    private static Component plain(Component value){return value.decoration(TextDecoration.ITALIC,false);}
    public static List<Component> effects(List<EffectTooltipText.Effect> effects){return EffectTooltipText.effects(effects);}
    public static String duration(int ticks){return EffectTooltipText.duration(ticks);}
    public static Component color(int rgb){
        Component name=null;for(var entry:NamedTextColor.NAMES.keys())if(NamedTextColor.NAMES.value(entry).value()==rgb){name=Component.translatable("color.kaleidoscope_tavern."+entry);break;}
        if(name==null)name=Component.text(String.format(Locale.ROOT,"#%06X",rgb));
        return plain(Component.translatable("color.kaleidoscope_tavern.prefix").color(NamedTextColor.GRAY).append(name.color(TextColor.color(rgb))));
    }
    public static List<Component> merge(List<Component> current,List<Component> generated,int quality){
        var extra=current==null?new ArrayList<Component>():new ArrayList<>(current);
        if(extra.size()>=generated.size()&&extra.subList(0,generated.size()).equals(generated))return List.copyOf(extra);
        if(quality>0){extra.remove(DrinkData.qualityLine(quality));}
        var result=new ArrayList<>(generated);result.addAll(extra);return List.copyOf(result);
    }
}
