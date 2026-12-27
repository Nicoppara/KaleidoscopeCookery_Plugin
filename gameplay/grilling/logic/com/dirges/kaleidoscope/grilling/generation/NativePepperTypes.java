package com.dirges.kaleidoscope.grilling.generation;

import java.util.function.BiFunction;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.nativebridge.NativeContentService;

/** Gameplay callback facade; native codecs and registry ownership stay in Lib. */
public final class NativePepperTypes {
    public static final String FEATURE_ID="kaleidoscope_grilling:pepper_tree";
    private static NativeContentService.VegetationFeature feature;
    private static volatile BiFunction<String,Object[],Boolean> handler;
    private NativePepperTypes() { }
    public static synchronized void register(ModuleContext context) {
        if(feature!=null)throw new IllegalStateException("Pepper codec already registered");
        feature=context.nativeContent().registerVegetationFeature("pepper_tree",(profile,args)->{
            var callback=handler;return callback!=null&&Boolean.TRUE.equals(callback.apply(profile,args));
        });
    }
    public static Object feature(String profile){return require().feature(profile);}
    public static Object filter(String tag){return require().biomeFilter(tag);}
    static Object placed(String profile, Object configured, int rarity, int depth, String heightmap, String biomeTag) {
        return require().placedFeature(profile, configured, rarity, depth, heightmap, biomeTag);
    }
    public static synchronized void bind(BiFunction<String,Object[],Boolean> callback){require();if(handler!=null)throw new IllegalStateException("Pepper placement already bound");handler=callback;}
    public static synchronized void unbind(BiFunction<String,Object[],Boolean> callback){if(handler==callback)handler=null;}
    private static NativeContentService.VegetationFeature require(){if(feature==null)throw new IllegalStateException("Pepper native service unavailable");return feature;}
}
