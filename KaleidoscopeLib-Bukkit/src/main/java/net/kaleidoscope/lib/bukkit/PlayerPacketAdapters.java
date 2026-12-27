package net.kaleidoscope.lib.bukkit;

import java.io.IOException;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.ServiceLoader;
import net.kaleidoscope.lib.api.internal.PlayerPacketAdapter;
import org.bukkit.plugin.java.JavaPlugin;

/** Packet adapters are independent of CE and the optional gameplay modules. */
final class PlayerPacketAdapters implements AutoCloseable {
    private URLClassLoader loader;
    PlayerPacketAdapter load(JavaPlugin host) {
        String version=host.getServer().getMinecraftVersion();
        String revision=revision(version);
        if(revision==null)return null;
        try {
            String name="kaleidoscope-player-"+revision+"-"+host.getDescription().getVersion()+".jar";
            Path target=host.getDataFolder().toPath().resolve(".cache/player").resolve(name);
            Files.createDirectories(target.getParent());
            try(var input=host.getResource("adapters/player/"+name)) {
                if(input==null)throw new IOException("Missing player adapter: "+name);
                Files.copy(input,target,StandardCopyOption.REPLACE_EXISTING);
            }
            loader=new URLClassLoader(new java.net.URL[]{target.toUri().toURL()},PlayerPacketAdapter.class.getClassLoader());
            return ServiceLoader.load(PlayerPacketAdapter.class,loader).findFirst().orElseThrow();
        } catch(Exception|LinkageError error) {
            close();host.getLogger().log(java.util.logging.Level.WARNING,"Player packet support unavailable for "+version,error);return null;
        }
    }
    static String revision(String version) {
        return switch(version) {
            case "1.21.2","1.21.3" -> "v1_21_R2";
            case "1.21.4" -> "v1_21_R3";
            case "1.21.5" -> "v1_21_R4";
            case "1.21.6","1.21.7","1.21.8" -> "v1_21_R5";
            case "1.21.9","1.21.10" -> "v1_21_R6";
            case "1.21.11" -> "v1_21_R7";
            case "26.1" -> "v26_1_R1";
            case "26.2" -> "v26_2_R1";
            case "26.3" -> "v26_3";
            case "26.4", "26.4.1" -> "v26_4";
            default -> null;
        };
    }
    public void close() {
        try{if(loader!=null)loader.close();}catch(IOException ignored){}loader=null;
    }
}
