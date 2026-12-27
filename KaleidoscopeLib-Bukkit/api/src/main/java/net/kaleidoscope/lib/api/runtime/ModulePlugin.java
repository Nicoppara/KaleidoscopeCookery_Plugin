package net.kaleidoscope.lib.api.runtime;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.kaleidoscope.lib.api.ModuleContext;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.file.*;
import org.bukkit.plugin.*;

/** Compatibility facade for migrated code. Never registered with Bukkit's PluginManager. */
public abstract class ModulePlugin implements Plugin {
    private static final Map<String, ModulePlugin> MODULES = new ConcurrentHashMap<>();
    private final ModuleContext context;
    private final PluginDescriptionFile description;
    private FileConfiguration config;
    protected ModulePlugin(ModuleContext context, String legacyName, String version) {
        this.context=Objects.requireNonNull(context);
        description=new PluginDescriptionFile(legacyName,version,getClass().getName());
        if(MODULES.putIfAbsent(legacyName,this)!=null)throw new IllegalStateException("Module already registered: "+legacyName);
        try{context.own(()->MODULES.remove(legacyName,this));}
        catch(RuntimeException|Error failure){MODULES.remove(legacyName,this);throw failure;}
    }
    public ModuleContext context(){return context;}
    /** Import missing state from the previous standalone plugin without overwriting module data. */
    public void importLegacyData() {
        Path source=owner().getDataFolder().toPath().resolveSibling(getName());
        Path target=context.dataDirectory();
        if (!Files.isDirectory(source,LinkOption.NOFOLLOW_LINKS)) return;
        try (var files=Files.walk(source)) {
            for(Path file:files.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)).toList()) {
                Path destination=target.resolve(source.relativize(file)).normalize();
                if(!destination.startsWith(target))throw new IOException("Invalid legacy data path");
                if(Files.exists(destination))continue;
                Files.createDirectories(destination.getParent());Files.copy(file,destination);
            }
        } catch(IOException error){throw new IllegalStateException("Cannot import legacy module data",error);}
    }
    public Plugin owner(){return context.owner();}
    public static Plugin find(String name){Plugin module=MODULES.get(name);return module!=null?module:Bukkit.getPluginManager().getPlugin(name);}
    public static java.util.List<Plugin> all() {
        var plugins=new java.util.ArrayList<Plugin>(java.util.Arrays.asList(Bukkit.getPluginManager().getPlugins()));
        plugins.addAll(MODULES.values());return java.util.List.copyOf(plugins);
    }
    public static boolean enabled(String name){Plugin module=find(name);return module!=null&&module.isEnabled();}
    public static void listen(Plugin owner,org.bukkit.event.Listener listener){
        if(owner instanceof ModulePlugin module)module.context().registerListener(listener);
        else owner.getServer().getPluginManager().registerEvents(listener,owner);
    }
    public static <T> T module(Class<T> type){return MODULES.values().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow(()->new IllegalStateException("Module unavailable: "+type.getName()));}
    public File getDataFolder(){return context.dataDirectory().toFile();}
    public PluginDescriptionFile getDescription(){return description;}
    public io.papermc.paper.plugin.configuration.PluginMeta getPluginMeta(){return description;}
    public synchronized FileConfiguration getConfig(){if(config==null)reloadConfig();return config;}
    public InputStream getResource(String name){return context.resource(name);}
    public void saveConfig(){try{getConfig().save(new File(getDataFolder(),"config.yml"));}catch(IOException e){throw new IllegalStateException(e);}}
    public void saveDefaultConfig(){if(!new File(getDataFolder(),"config.yml").exists())saveResource("config.yml",false);reloadConfig();}
    public void saveResource(String name,boolean replace){
        Path path=context.dataDirectory().resolve(name).normalize();if(!path.startsWith(context.dataDirectory()))throw new IllegalArgumentException("Invalid resource path");
        if(!replace&&Files.exists(path))return;
        try(InputStream input=getResource(name)){if(input==null)throw new IllegalArgumentException("Missing resource: "+name);Files.createDirectories(path.getParent());if(replace)Files.copy(input,path,StandardCopyOption.REPLACE_EXISTING);else Files.copy(input,path);}
        catch(IOException e){throw new IllegalStateException(e);}
    }
    public synchronized void reloadConfig(){
        var next=new YamlConfiguration();var file=new File(getDataFolder(),"config.yml");
        try{if(file.exists())next.load(file);config=next;}catch(IOException|org.bukkit.configuration.InvalidConfigurationException e){throw new IllegalArgumentException("Invalid module config",e);}
    }
    @SuppressWarnings("deprecation") public PluginLoader getPluginLoader(){return owner().getPluginLoader();}
    public Server getServer(){return owner().getServer();}
    public boolean isEnabled(){return context.active()||context.initializing();}
    public void onDisable(){}
    public void onLoad(){}
    public void onEnable(){}
    public boolean isNaggable(){return false;}
    public void setNaggable(boolean ignored){}
    public org.bukkit.generator.ChunkGenerator getDefaultWorldGenerator(String world,String id){return null;}
    public org.bukkit.generator.BiomeProvider getDefaultBiomeProvider(String world,String id){return null;}
    public java.util.logging.Logger getLogger(){return context.logger();}
    public String getName(){return description.getName();}
    public String getNamespace(){return description.getName().toLowerCase(Locale.ROOT);}
    public String namespace(){return getNamespace();}
    public io.papermc.paper.plugin.lifecycle.event.LifecycleEventManager<Plugin> getLifecycleManager(){return owner().getLifecycleManager();}
    public boolean onCommand(CommandSender sender,Command command,String label,String[] args){return false;}
    public List<String> onTabComplete(CommandSender sender,Command command,String alias,String[] args){return List.of();}
    public ClassLoader getClassLoader(){return getClass().getClassLoader();}
}
