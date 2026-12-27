package com.dirges.kaleidoscope.worldliquor.consumption;

import com.dirges.kaleidoscope.worldliquor.platform.WorldLiquorEffectBridge;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.logging.Level;

/** Uses the original raw spawn and search order, not the vanilla death/anchor-consumption path. */
final class CocktailRespawn implements AutoCloseable {
    record Pos(int x,int y,int z) {
        Pos add(int dx,int dy,int dz){return new Pos(x+dx,y+dy,z+dz);}
    }
    record ChunkPos(int x,int z) {}
    private record Request(Player player,World origin) {}
    private static final List<Pos> OFFSETS=offsets();
    private static final String NO_DIMENSION="message.kaleidoscope_world_liquor.respawn.no_dimension";
    private final AddonPlugin plugin;
    private final Map<UUID,Request> pending=new ConcurrentHashMap<>();
    private volatile boolean closed;

    CocktailRespawn(AddonPlugin plugin){this.plugin=plugin;}

    private static List<Pos> offsets(){
        var candidates=new ArrayList<Pos>();candidates.add(new Pos(0,0,0));
        for(int y:new int[]{0,-1,-2,-3,1,2,3})for(int r=1;r<=3;r++){
            for(int x=-r;x<=r;x++)candidates.add(new Pos(x,y,-r));
            for(int z=-r+1;z<=r;z++)candidates.add(new Pos(r,y,z));
            for(int x=r-1;x>=-r;x--)candidates.add(new Pos(x,y,r));
            for(int z=r-1;z>=-r+1;z--)candidates.add(new Pos(-r,y,z));
        }
        return List.copyOf(candidates);
    }

    // Search indices retain the vanilla traversal order even when regions finish out of order.
    static Pos candidate(Pos base, int index) {
        var delta = OFFSETS.get(index);
        return base.add(delta.x, delta.y, delta.z);
    }

    static Pos select(Pos base, Predicate<Pos> isSafe) {
        for (int i = 0; i < OFFSETS.size(); i++) {
            Pos pos = candidate(base, i);
            if (isSafe.test(pos)) return pos;
        }
        return base;
    }

    static Map<ChunkPos, BitSet> partitions(Pos base) {
        var slices = new LinkedHashMap<ChunkPos, BitSet>(4);
        for (int i = 0; i < OFFSETS.size(); i++) {
            var offset = OFFSETS.get(i);
            var chunk = new ChunkPos((base.x + offset.x) >> 4, (base.z + offset.z) >> 4);
            slices.computeIfAbsent(chunk, ignored -> new BitSet(OFFSETS.size())).set(i);
        }
        return slices;
    }

    static int firstSafe(Pos base, BitSet slice, Predicate<Pos> safe) {
        for (int i = slice.nextSetBit(0); i >= 0; i = slice.nextSetBit(i + 1)) {
            if (safe.test(candidate(base, i))) return i;
        }
        return Integer.MAX_VALUE;
    }

    void apply(LivingEntity actor){
        if(closed||!(actor instanceof Player player)||player.isDead()||!player.isOnline())return;
        var rawTarget = WorldLiquorEffectBridge.INSTANCE.respawnTarget(player);
        if(rawTarget==null){player.sendActionBar(Component.translatable(NO_DIMENSION));return;}
        var uuid=player.getUniqueId();var request=new Request(player,player.getWorld());
        if(pending.putIfAbsent(uuid,request)!=null)return;
        var world = rawTarget.world();
        var base = rawTarget.base();
        try {
            var chunks = partitions(base);
            var slices = new ArrayList<CompletableFuture<Integer>>(chunks.size());
            chunks.forEach((chunk, indices) -> slices.add(safeSlice(uuid, request, world, chunk, base, indices)));
            CompletableFuture.allOf(slices.toArray(CompletableFuture[]::new)).whenComplete((done,error)->{
                if(error!=null){failed(uuid,request,error);return;}
                if(!active(uuid,request))return;
                int best = Integer.MAX_VALUE;
                for (var slice : slices) best = Math.min(best, slice.join());
                Pos pos = best == Integer.MAX_VALUE ? base : candidate(base, best);
                schedule(uuid,request,()->teleport(uuid,request,world,pos));
            });
        }catch(RuntimeException error){failed(uuid,request,error);}
    }

    private CompletableFuture<Integer> safeSlice(UUID id,Request request,World world,ChunkPos chunk,Pos base,BitSet positions){
        var result=new CompletableFuture<Integer>();
        Runnable sample=()->{
            try {
                if(!active(id,request)){result.cancel(false);return;}
                if(!Bukkit.isOwnedByCurrentRegion(world,chunk.x,chunk.z)||!world.isChunkLoaded(chunk.x,chunk.z))
                    throw new IllegalStateException("Spawn search chunk lost its owning region or unload raced block sampling");
                result.complete(firstSafe(base, positions, p ->
                        WorldLiquorEffectBridge.INSTANCE.isRespawnPositionSafe(world, p.x, p.y, p.z)));
            }catch(RuntimeException error){result.completeExceptionally(error);}
        };
        if(Bukkit.isOwnedByCurrentRegion(world,chunk.x,chunk.z)&&world.isChunkLoaded(chunk.x,chunk.z))sample.run();
        else world.getChunkAtAsync(chunk.x,chunk.z,true).whenComplete((loaded,error)->{
            if(error!=null){result.completeExceptionally(error);return;}
            if(!active(id,request)){result.cancel(false);return;}
            try {
                if(Bukkit.isOwnedByCurrentRegion(world,chunk.x,chunk.z))sample.run();
                else net.kaleidoscope.lib.api.runtime.ModuleTasks.region().execute(plugin,world,chunk.x,chunk.z,sample);
            }catch(RuntimeException failure){result.completeExceptionally(failure);}
        });
        return result;
    }

    private void teleport(UUID id,Request request,World world,Pos safe){
        var player=request.player;
        if(!player.isOnline()||player.isDead()||player.getWorld()!=request.origin){pending.remove(id,request);return;}
        var from=player.getLocation();var to=new Location(world,safe.x+.5,safe.y,safe.z+.5,from.getYaw(),from.getPitch());
        from.getWorld().playSound(from,Sound.ITEM_CHORUS_FRUIT_TELEPORT,SoundCategory.PLAYERS,1f,1f);
        player.teleportAsync(to,PlayerTeleportEvent.TeleportCause.PLUGIN).whenComplete((ok,error)->{
            if(error!=null){failed(id,request,error);return;}
            schedule(id,request,()->{
                if(!pending.remove(id,request)||!Boolean.TRUE.equals(ok)||!player.isOnline()||player.isDead()||player.getWorld()!=world)return;
                var actual=player.getLocation();
                world.playSound(actual,Sound.ITEM_CHORUS_FRUIT_TELEPORT,SoundCategory.PLAYERS,1f,1f);
                player.addPotionEffect(new PotionEffect(PotionEffectType.HUNGER,300,0));
            });
        });
    }

    private void schedule(UUID id,Request request,Runnable action){
        if(!active(id,request))return;
        try {
            if(net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(request.player).run(plugin,task->{if(active(id,request))try{action.run();}catch(RuntimeException error){failed(id,request,error);}},
                    ()->pending.remove(id,request))==null)pending.remove(id,request);
        }catch(RuntimeException error){failed(id,request,error);}
    }
    private boolean active(UUID id,Request request){return !closed&&pending.get(id)==request;}
    private void failed(UUID id,Request request,Throwable error){
        if(pending.remove(id,request)&&!closed)plugin.getLogger().log(Level.WARNING,"World Liquor could not complete a spawn teleport",error);
    }
    @Override public void close(){closed=true;pending.clear();}
}
