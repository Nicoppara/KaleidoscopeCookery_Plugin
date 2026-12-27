package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.core.item.*;
import net.momirealms.craftengine.core.item.network.*;
import com.dirges.kaleidoscope.runtime.item.NetworkItemProcessor;
import net.momirealms.craftengine.core.pack.AbstractPackManager;
import net.momirealms.craftengine.core.pack.workflow.PackWorkflowContext;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.DoubleChestInventory;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipInputStream;

/** CE's copied network item is the only item changed; the real food and its model parameters stay intact. */
public final class HotFoodBadge implements NetworkItemProcessor,AutoCloseable {
    private static final Key ID=Key.of("kaleidoscope_grilling:hot_food_badge"),DATA=Key.minecraft("custom_data");
    private static final String HEAT="kaleidoscope_grilling:hot_until";
    private final KaleidoscopeGrillingPlugin plugin;
    private final ItemManager items;
    private final ConcurrentMap<UUID,HotFoodBadgeClock> viewers=new ConcurrentHashMap<>();
    private final AtomicBoolean reported=new AtomicBoolean();
    private final NativeHotFoodPack pack;
    private AutoCloseable networkRegistration;
    private volatile boolean closed;
    public HotFoodBadge(KaleidoscopeGrillingPlugin plugin){
        this.plugin=plugin;items=CraftEngine.instance().itemManager();var assets=new HashMap<String,byte[]>();
        var required=Set.of("resourcepack/assets/kaleidoscope_grilling/models/item/ported/hot_food_badge.json","resourcepack/assets/kaleidoscope_grilling/textures/gui/hot_food_badge.png");
        try(var source=new ZipInputStream(Objects.requireNonNull(plugin.getResource("pack.zip")))){
            java.util.zip.ZipEntry entry;while((entry=source.getNextEntry())!=null)if(required.contains(entry.getName())){byte[] value=source.readNBytes(1_048_577);if(value.length>1_048_576)throw new IOException("Oversized badge asset");assets.put(entry.getName().substring("resourcepack/".length()),value);}
            if(assets.size()!=2)throw new IOException("Missing badge assets");
        }catch(IOException error){throw new UncheckedIOException(error);}
        var presets=new HashMap<String,com.google.gson.JsonObject>();
        try(var source=new InputStreamReader(Objects.requireNonNull(AbstractPackManager.class.getResourceAsStream("/internal/items/_all.json")),StandardCharsets.UTF_8)){
            var raw=com.google.gson.JsonParser.parseReader(source).getAsJsonObject();for(var entry:raw.entrySet())presets.put(Key.minecraft(entry.getKey()).asString(),entry.getValue().getAsJsonObject());
        }catch(IOException error){throw new UncheckedIOException(error);}
        networkRegistration=register(plugin,ID,200);
        try{pack=new NativeHotFoodPack(context->{
            if(closed)return;
            try{var path=((PackWorkflowContext)context).generatedPackPath();HotFoodBadgeModels.apply(path,presets,assets);plugin.seasoningUse().prepareModels(path);plugin.grillActions().prepareModels(path);}catch(IOException error){throw new UncheckedIOException(error);}
        });}catch(RuntimeException|Error failure){closeNetwork();throw failure;}
    }
    @Override public void apply(ItemBuildContext context){if(context instanceof NetworkItemBuildContext network)applyNetworkItem(network,null);}
    public HotFoodBadgeClock clock(net.momirealms.craftengine.core.entity.player.Player player){if(closed||player==null)return null;var clock=viewers.get(player.uuid());return clock!=null&&clock.active&&clock.actor==player.platformPlayer()?clock:null;}
    @Override public boolean applyNetworkItem(NetworkItemBuildContext context,NetworkItemData data){
        if(closed||context.player()==null)return false;
        try{
            var viewer=viewers.get(context.player().uuid());if(viewer==null||!viewer.active||viewer.actor!=context.player().platformPlayer())return false;
            Item item=context.item();Object until=item.getTagAsJava("PublicBukkitValues",HEAT);boolean hot=until instanceof Long value&&viewer.observe(value);
            Object marker=item.getTagAsJava("PublicBukkitValues",HotFoodBadgeModels.MARKER);if(hot&&marker instanceof Byte value&&value==1||!hot&&marker==null)return false;
            if(!viewer.active||viewers.get(context.player().uuid())!=viewer)return false;
            if(data!=null)data.saveComponentPatch(DATA);
            Item copy=item.copy();if(hot)copy.setTag((byte)1,"PublicBukkitValues",HotFoodBadgeModels.MARKER);else copy.removeTag("PublicBukkitValues",HotFoodBadgeModels.MARKER);context.setItem(copy);return true;
        }catch(RuntimeException|LinkageError error){report(error);return false;}
    }
    public void tick(Player player){
        if(closed)return;UUID id=player.getUniqueId(),world=player.getWorld().getUID();long ticks=player.getWorld().getGameTime();
        HotFoodBadgeClock clock;synchronized(viewers){if(closed)return;clock=viewers.compute(id,(key,old)->{if(old!=null&&old.actor==player&&old.world.equals(world))return old;if(old!=null)old.active=false;return new HotFoodBadgeClock(player,world,ticks );});}clock.publish(ticks );
        boolean full=clock.due(),frames=clock.frameDue();if(!full&&!frames||!canRefresh(player))return;
        clock.framesRefreshed();if(full)clock.refreshed();
        try{if(full)player.updateInventory();else if(!plugin.bookTooltips().refreshAnimatedSlots(player))clock.retryFrames();}
        catch(RuntimeException error){if(full)clock.retry();else clock.retryFrames();report(error);}
    }
    static boolean canRefresh(Player player){
        var top=player.getOpenInventory().getTopInventory();var location=top.getLocation();if(location!=null&&(location.getWorld()!=player.getWorld()||!Bukkit.isOwnedByCurrentRegion(location)))return false;
        if(top instanceof DoubleChestInventory pair)for(var side:List.of(pair.getLeftSide(),pair.getRightSide())){var point=side.getLocation();if(point!=null&&(point.getWorld()!=player.getWorld()||!Bukkit.isOwnedByCurrentRegion(point)))return false;}
        if(top.getHolder(false) instanceof org.bukkit.entity.Entity holder&&!Bukkit.isOwnedByCurrentRegion(holder))return false;
        return true;
    }
    public void forget(Player player){var clock=viewers.get(player.getUniqueId());if(clock!=null&&clock.actor==player&&viewers.remove(player.getUniqueId(),clock))clock.active=false;}
    private void report(Throwable error){if(reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Item window projection failed; original items are retained",error);}
    @Override public void close(){
        List<HotFoodBadgeClock> retiring;synchronized(viewers){if(closed)return;closed=true;retiring=List.copyOf(viewers.values());retiring.forEach(clock->clock.active=false);viewers.clear();}closeNetwork();
        try{pack.close();}finally{var scheduler=net.kaleidoscope.lib.api.runtime.ModulePlugin.find("CraftEngine");for(var clock:retiring)if(clock.actor instanceof Player player){Runnable refresh=()->{if(player.isValid()&&Bukkit.isOwnedByCurrentRegion(player)&&canRefresh(player))player.updateInventory();};if(Bukkit.isOwnedByCurrentRegion(player))refresh.run();else if(scheduler!=null&&scheduler.isEnabled())try{net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(scheduler,task->refresh.run(),null);}catch(org.bukkit.plugin.IllegalPluginAccessException ignored){/* CE stopping: future inventory packets contain the unchanged original data. */}}}
    }
    private void closeNetwork(){try{if(networkRegistration!=null)networkRegistration.close();}catch(Exception failure){throw new IllegalStateException("Cannot remove network projection",failure);}finally{networkRegistration=null;}}

}
