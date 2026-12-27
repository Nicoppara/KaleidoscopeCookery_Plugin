package com.dirges.kaleidoscope.grilling.oil;

import java.util.*;
import net.kaleidoscope.lib.api.ModuleContext;

/** Gameplay defines oil variants; Lib owns native registry publication. */
public final class NativeOilRegistry {
    public static final List<String> IDS=List.of("canola_oil","secret_chili_oil","premium_chili_oil");
    public record Pair(Object source,Object flowing) {
        public boolean acceptsFlowProbe(Object actor, Object fluid) {
            return actor == null && (fluid == flowing || fluid == source);
        }
    }
    private NativeOilRegistry() { }
    public static Map<String,Pair> register(ModuleContext context) {
        Map<String,Object> values=context.nativeContent().registerFluidTypes(()->{
            Map<String,Object> fluids=new LinkedHashMap<>();
            for(String id:IDS){var pair=com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().createOilFluids();fluids.put(id,pair.get("source"));
                if (pair.get("source") != pair.get("flowing")) fluids.put("flowing_"+id,pair.get("flowing"));}
            return fluids;
        });
        Map<String,Pair> pairs=new LinkedHashMap<>();
        for(String id:IDS)pairs.put(id,new Pair(values.get(id),values.getOrDefault("flowing_"+id, values.get(id))));
        return Map.copyOf(pairs);
    }
}
