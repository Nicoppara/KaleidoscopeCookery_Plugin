package net.kaleidoscope.lib.bukkit;

import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.*;
import net.kaleidoscope.lib.api.ModuleContext;
import net.kaleidoscope.lib.api.advancement.*;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;

final class SharedAdvancements implements AutoCloseable {
    private final KaleidoscopeLibPlugin host;
    private URLClassLoader loader;
    private AdvancementProvider provider;
    private final Map<ModuleContext,AdvancementService> bindings=new IdentityHashMap<>();
    SharedAdvancements(KaleidoscopeLibPlugin host) { this.host=host; }
    synchronized AdvancementService bind(ModuleContext context) {
        var existing=bindings.get(context);if(existing!=null)return existing;
        var external=host.getServer().getPluginManager().getPlugin("UltimateAdvancementAPI");
        if(provider==null&&external!=null&&external.isEnabled())try{
            String name="kaleidoscope-advancements-"+host.getDescription().getVersion()+".jar";
            Path target=host.getDataFolder().toPath().resolve(".cache/integrations").resolve(name);Files.createDirectories(target.getParent());
            try(var input=host.getResource("adapters/integrations/"+name)){if(input==null)throw new IllegalStateException("Missing advancement integration");Files.copy(input,target,StandardCopyOption.REPLACE_EXISTING);}
            ClassLoader parent=new ClassLoader(AdvancementProvider.class.getClassLoader()){
                @Override protected Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException{
                    if(name.startsWith("com.fren_gor.ultimateAdvancementAPI."))return external.getClass().getClassLoader().loadClass(name);
                    return super.loadClass(name,resolve);
                }
            };
            loader=new URLClassLoader(new java.net.URL[]{target.toUri().toURL()},parent);
            provider=ServiceLoader.load(AdvancementProvider.class,loader).findFirst().orElseThrow();
        }catch(Exception|LinkageError error){host.getLogger().log(java.util.logging.Level.WARNING,"Advancement integration unavailable",error);close();}
        if(provider!=null){var bound=provider.bind(context);bindings.put(context,bound);context.own(()->{synchronized(SharedAdvancements.this){bindings.remove(context,bound);}});return bound;}
        return new AdvancementService(){
            public boolean available(){return false;}
            public Session register(String namespace,List<Node> nodes,java.util.function.Consumer<Player> ready){throw new IllegalStateException("UltimateAdvancementAPI is not available");}
            public boolean awardCriterion(Player player,String id,String criterion){
                return false;
            }
        };
    }
    @Override public void close(){bindings.clear();provider=null;if(loader!=null)try{loader.close();}catch(java.io.IOException ignored){}loader=null;}
}
