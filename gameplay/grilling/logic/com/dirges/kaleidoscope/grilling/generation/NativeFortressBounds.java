package com.dirges.kaleidoscope.grilling.generation;

import net.momirealms.craftengine.core.util.Key;
import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import org.bukkit.*;
import org.bukkit.generator.structure.Structure;

/** Read structure metadata through the generation region's bounded manager, never a live-world chunk lookup. */
final class NativeFortressBounds {
    record Capture(World world,FortressWartRules.Box bounds) { }
    private NativeFortressBounds(){ }
    static void validate(){ NativeGameplay.bridge(); }
    static Capture capture(Object region,int chunkX,int chunkZ,Key id) {
        Structure structure=Registry.STRUCTURE.get(NamespacedKey.fromString(id.asString()));
        if(structure==null)return null;
        var result=NativeGameplay.bridge().fortressBounds(region,chunkX,chunkZ,structure);
        if(result==null||result.world().getEnvironment()!=World.Environment.NETHER)return null;
        var bounds=new FortressWartRules.Box(result.minX(),result.minY(),result.minZ(),result.maxX(),result.maxY(),result.maxZ());
        return new Capture(result.world(),bounds.clip(chunkX,chunkZ,result.world().getMinHeight(),result.world().getMaxHeight()));
    }
}
