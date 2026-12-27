package com.dirges.kaleidoscope.tavern.vineyard;

import java.util.EnumMap;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;

public final class GrapeRules {
    private final EnumMap<GrapeData.Strain,VineGrowthClimate> climates=new EnumMap<>(GrapeData.Strain.class);
    public GrapeRules(ConfigSection section){
        float base=section.getFloat("chance",.25f);var settings=section.getSection("strains");
        for(var strain:GrapeData.Strain.values()){
            var custom=settings==null?null:settings.getSection(strain.name().toLowerCase(java.util.Locale.ROOT));
            climates.put(strain,custom!=null?VineGrowthClimate.parse(custom):new VineGrowthClimate(base,strain==GrapeData.Strain.ICE?.15f:Float.NEGATIVE_INFINITY,strain==GrapeData.Strain.GOLD?1f:Float.POSITIVE_INFINITY,.8f));
        }
    }
    public float chance(GrapeData.Strain strain,float temperature){return climates.get(strain).chance(temperature);}
}
