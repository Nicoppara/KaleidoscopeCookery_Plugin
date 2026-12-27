package net.kaleidoscope.lib.bukkit;

import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.ServiceLoader;
import net.kaleidoscope.lib.api.nativebridge.GameplayNativeBridge;
import org.bukkit.plugin.java.JavaPlugin;

final class GameplayNativeAdapters implements AutoCloseable {
    private URLClassLoader loader;
    GameplayNativeBridge load(JavaPlugin plugin){
        String revision=PlayerPacketAdapters.revision(plugin.getServer().getMinecraftVersion());
        if(revision==null)return null;
        String resource="adapters/gameplay/kaleidoscope-gameplay-"+revision+"-"+plugin.getDescription().getVersion()+".jar";
        try(var input=plugin.getResource(resource)){
            if(input==null)throw new IllegalStateException("Missing gameplay adapter: "+revision);
            Path jar=plugin.getDataFolder().toPath().resolve(".cache/gameplay/"+revision+".jar");Files.createDirectories(jar.getParent());Files.copy(input,jar,StandardCopyOption.REPLACE_EXISTING);
            loader=new URLClassLoader(new java.net.URL[]{jar.toUri().toURL()},GameplayNativeBridge.class.getClassLoader());
            var providers=ServiceLoader.load(GameplayNativeBridge.class,loader).stream().toList();
            if(providers.size()!=1)throw new IllegalStateException("Expected one gameplay adapter");
            var bridge=providers.getFirst().get();if(!revision.equals(bridge.revision()))throw new IllegalStateException("Wrong gameplay adapter revision");return bridge;
        }catch(java.io.IOException failure){throw new IllegalStateException("Cannot load gameplay adapter",failure);}
    }
    public void close(){try{if(loader!=null)loader.close();}catch(java.io.IOException ignored){}loader=null;}
}
