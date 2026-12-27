package net.kaleidoscope.lib.api.runtime;

/** A single cached platform check, independent of a fork's display name. */
public final class ServerPlatform {
    private static final boolean FOLIA=detectFolia();
    private ServerPlatform(){ }
    public static boolean folia(){return FOLIA;}
    private static boolean detectFolia(){
        try{Class.forName("io.papermc.paper.threadedregions.RegionizedServer",false,org.bukkit.Bukkit.class.getClassLoader());return true;}
        catch(ClassNotFoundException absent){return false;}
    }
}
