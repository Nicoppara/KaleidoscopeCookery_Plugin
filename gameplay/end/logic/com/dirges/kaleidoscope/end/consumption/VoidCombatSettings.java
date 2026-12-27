package com.dirges.kaleidoscope.end.consumption;

import com.dirges.kaleidoscope.runtime.plugin.RetainingSectionParser;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.entity.EntityType;
import java.nio.file.Path;
import java.util.*;

/** Source combat settings compile once per CE reload, then publish as one immutable snapshot. */
public final class VoidCombatSettings extends RetainingSectionParser {
    public record Settings(Set<EntityType> endMobs,double assaultChance,double assaultBase,double shotChance,double shotBase,
                           double echoChance,double echoPercent,double echoPerLevel,double echoFlat,double echoFlatPerLevel,double echoRadius,
                           double survivalChance, boolean consumeOnSave, double bypassChance, double mintMultiplier) {
        public Settings {
            endMobs=Set.copyOf(endMobs);
            range(survivalChance,0,1); range(bypassChance,0,1); range(mintMultiplier,0,1);
            range(assaultChance,0,1);range(shotChance,0,1);range(echoChance,0,1);
            range(assaultBase,1,100);range(shotBase,1,100);range(echoPercent,0,10);range(echoPerLevel,0,10);
            range(echoFlat,0,100);range(echoFlatPerLevel,0,100);range(echoRadius,0,64);
        }
        public double echoDamage(double incoming,int level){return incoming*(echoPercent+(level-1)*echoPerLevel)+echoFlat+(level-1)*echoFlatPerLevel;}
    }
    public static final Settings DEFAULTS=new Settings(Set.of(EntityType.ENDERMAN,EntityType.ENDERMITE,EntityType.SHULKER,EntityType.ENDER_DRAGON),.15,1,.15,1,.25,.4,.15,0,0,4,.25,true,.25,.6);
    private final LoadingStage stage=new LoadingStage("end void combat");
    private volatile Settings active=DEFAULTS;
    private Settings pending;
    private static void range(double value,double min,double max){if(!Double.isFinite(value)||value<min||value>max)throw new IllegalArgumentException("Void combat value outside source range "+min+".."+max);}
    public Settings current(){return active;}
    @Override public Key type(){return Key.of("kaleidoscope_end:void_combat");}
    @Override public String[] sectionId(){return new String[]{type().asString()};}
    @Override public LoadingStage loadingStage(){return stage;}
    @Override public List<LoadingStage> dependencies(){return List.of();}
    @Override public int count(){return pending==null?0:1;}
    @Override public void preProcess(){pending=null;clearIdToPath();}
    @Override protected synchronized void parseSection(Pack pack,Path path,Key id,ConfigSection section){
        if(pending!=null)throw new IllegalArgumentException("Only one End combat settings section is supported");
        pending=read(section);
    }
    @Override public void postProcess(){if(!loadFailed())active=pending==null?DEFAULTS:pending;}
    static Settings read(ConfigSection section){
        Set<EntityType> types=EnumSet.noneOf(EntityType.class);
        for(String id:section.getStringList("extra_end_mobs",List.of("minecraft:enderman","minecraft:endermite","minecraft:shulker","minecraft:ender_dragon"))){
            if(!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))throw new IllegalArgumentException("Invalid End combat entity ID: "+id);
            for(EntityType type:EntityType.values())if(type!=EntityType.UNKNOWN&&type.getKey().toString().equals(id)){types.add(type);break;}
        }
        return new Settings(types,section.getDouble("void_assault_chance",.15),section.getDouble("void_assault_base_multiplier",1),
                section.getDouble("void_shot_chance",.15),section.getDouble("void_shot_base_multiplier",1),section.getDouble("void_echo_chance",.25),
                section.getDouble("void_echo_percent_damage",.4),section.getDouble("void_echo_percent_damage_per_level",.15),
                section.getDouble("void_echo_flat_damage",0),section.getDouble("void_echo_flat_damage_per_level",0),section.getDouble("void_echo_radius",4),
                section.getDouble("void_erosion_survival_chance",DEFAULTS.survivalChance()),
                section.getBoolean("void_erosion_consume_on_save",DEFAULTS.consumeOnSave()),
                section.getDouble("void_erosion_bypass_chance",DEFAULTS.bypassChance()),
                section.getDouble("mint_damage_multiplier",DEFAULTS.mintMultiplier()));
    }
}
