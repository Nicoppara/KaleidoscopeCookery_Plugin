package com.dirges.kaleidoscope.tavern.mixology;

import net.momirealms.craftengine.core.plugin.config.template.argument.ObjectTemplateArgument;
import net.momirealms.craftengine.core.plugin.config.template.argument.TemplateArguments;
import net.momirealms.craftengine.core.util.Key;
import java.util.Locale;

/** Selects the actual CE wire carrier before its chunk and block mappings are built. */
public final class TapCarrierArguments {
    private TapCarrierArguments() {}
    public static String state(boolean dedicated,String facing,boolean wet){
        String direction=facing.toLowerCase(Locale.ROOT);
        if(!java.util.Set.of("north","east","south","west").contains(direction))throw new IllegalArgumentException("Tap requires a horizontal facing");
        return dedicated?"minecraft:player_wall_head[facing="+direction+"]":"minecraft:light[level=0,waterlogged="+wet+"]";
    }
    public static void install(){
        TemplateArguments.register(Key.of("kaleidoscope_tavern:tap_carrier"),section->ObjectTemplateArgument.object(
                state(DedicatedTapHead.supported(),section.getString("facing","north"),section.getBoolean("waterlogged",false))));
        TemplateArguments.register(Key.of("kaleidoscope_tavern:legacy_tap_hitboxes"),section->ObjectTemplateArgument.object(
                DedicatedTapHead.supported()?java.util.List.of():section.getList("value")));
    }
}
