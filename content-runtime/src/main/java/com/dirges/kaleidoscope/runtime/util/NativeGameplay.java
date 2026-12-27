package com.dirges.kaleidoscope.runtime.util;

import net.kaleidoscope.lib.api.nativebridge.GameplayNativeBridge;
import org.bukkit.Bukkit;

public final class NativeGameplay {
    private NativeGameplay() { }
    public static String craftEngineRevision(){return switch(bridge().revision()){
        case "v1_21_R2"->"v1_21_2";case "v1_21_R3"->"v1_21_4";
        case "v1_21_R4"->"v1_21_5";case "v1_21_R5"->"v1_21_6";case "v1_21_R6"->"v1_21_9";
        case "v1_21_R7"->"v1_21_11";case "v26_1_R1"->"v26_1";case "v26_2_R1"->"v26_2";case "v26_3"->"v26_3";case "v26_4"->"v26_4";
        default->throw new IllegalStateException("Unsupported CraftEngine native revision");};}
    public static GameplayNativeBridge bridge(){
        var bridge=Bukkit.getServicesManager().load(GameplayNativeBridge.class);
        if(bridge==null)throw new IllegalStateException("No compiled gameplay adapter for this Minecraft version");
        return bridge;
    }
}
