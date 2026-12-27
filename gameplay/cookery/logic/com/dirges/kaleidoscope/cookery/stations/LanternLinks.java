package com.dirges.kaleidoscope.cookery.stations;

import com.dirges.kaleidoscope.cookery.interaction.DropUtils;
import com.dirges.kaleidoscope.cookery.interaction.FoliaUtil;
import com.dirges.kaleidoscope.cookery.interaction.InteractGuard;
import com.dirges.kaleidoscope.cookery.interaction.InventoryUtils;
import com.dirges.kaleidoscope.cookery.stations.display.ItemDisplayPackets;
import com.dirges.kaleidoscope.cookery.stations.display.ItemDisplaySet;
import com.dirges.kaleidoscope.cookery.stations.display.TrackedPlayers;
import com.dirges.kaleidoscope.runtime.block.entity.render.CompatibleFurnitureTicker;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.FurnitureDefinition;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorTemplate;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureController;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.entity.furniture.tick.FurnitureTicker;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.momirealms.craftengine.bukkit.api.*;
import net.momirealms.craftengine.core.entity.player.*;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.block.*;
import org.joml.Vector3f;
import org.joml.Quaternionf;

public final class LanternLinks extends FurnitureController {
    private static final Particle.DustOptions RED=new Particle.DustOptions(Color.RED,.8f);
    private static final Particle.DustOptions YELLOW=new Particle.DustOptions(Color.YELLOW,.35f);
    static void quit(UUID id){markers.remove(id);}
    private static final Key ID=Key.of(KitchenDevice.NS+"red_lantern_string");
    private static boolean supportValid(Block block) {
        return !block.getType().isAir() && !block.isReplaceable();
    }
    private static boolean available(Block block) {
        return block.getType().isAir() || (block.isReplaceable() && CraftEngineBlocks.getCustomBlockState(block)==null);
    }
    private record Point(Block b,BlockFace face){
        Block support(){return b.getRelative(face.getOppositeFace());}
        Vector3f offset(){return new Vector3f(.5f-.375f*face.getModX(),.5f-.375f*face.getModY(),.5f-.375f*face.getModZ());}
        boolean valid(){return KitchenDevice.accessible(b)&&KitchenDevice.accessible(support())&&supportValid(support())
                && (available(b) || existing(b)!=null);}
    }
    private record Marker(Point start,Block clicked,int slot){}
    private static final Map<UUID,Marker> markers=new ConcurrentHashMap<>();
    private record Link(int x,int y,int z,BlockFace face,boolean source){}
    private final Map<Link,ItemDisplaySet> links=new LinkedHashMap<>();
    private static final Map<Block,LanternLinks> anchors = new ConcurrentHashMap<>();
    private final ItemDisplaySet knot = new ItemDisplaySet(1);
    private Block base;
    private BlockFace front = BlockFace.UP;
    private int clock;
    private boolean loaded;

    private LanternLinks(Furniture furniture) { super(furniture); }

    public static FurnitureBehaviorTemplate template(FurnitureDefinition definition) {
        return new FurnitureBehaviorTemplate(definition) {
            @Override public FurnitureController createController(Furniture f) { return new LanternLinks(f); }
        };
    }

    public static void clear() { markers.clear(); anchors.clear(); }

    @Override public void onLoad() {
        var p = furniture.position();
        base = new Location((World)p.world().platformWorld(), p.x, p.y, p.z).getBlock();
        loaded = true;
        anchors.putIfAbsent(base, this);
        build(false);
    }

    @Override public void onUnload() {
        loaded = false;
        if (base != null) anchors.remove(base, this);
        furniture.trackedBy().forEach(this::onPlayerUntrack);
    }

    @Override public <T extends FurnitureController> FurnitureTicker<T> createFurnitureTicker() {
        return (CompatibleFurnitureTicker<T>) () -> {
            if (!loaded || removed || !furniture.isValid()) return;
            ++clock;
            if (clock % 20 == 0 && !checkSupport()) { cleanup(); return; }
            if (clock % 100 == 0) check();
            if (!removed && clock % 8 == 0) animate();
        };
    }

    private static LanternLinks existing(Block b) {
        var anchor = anchors.get(b);
        return anchor != null && anchor.loaded && !anchor.removed && anchor.furniture.isValid() ? anchor : null;
    }
    private static Point point(Block b,BlockFace face) {
        return new Point(b.getRelative(face), face);
    }
    private static LanternCurve curve(Point a,Point b){
        var end=b.offset().add(b.b.getX()-a.b.getX(),b.b.getY()-a.b.getY(),b.b.getZ()-a.b.getZ());
        return LanternCurve.of(a.offset(),end);
    }
    private static Location world(Block b,Vector3f v){return b.getLocation().add(v.x,v.y,v.z);}
    private static void lanternHint(org.bukkit.entity.Player player,String key,String zh,String en){
        player.sendActionBar(net.kyori.adventure.text.Component.translatable("message.kaleidoscope_cookery.lantern_string."+key,
                player.locale().getLanguage().equals("zh")?zh:en));
    }
    private static void preview(org.bukkit.entity.Player player,Marker marker){
        var key=player.getUniqueId();
        if(markers.get(key)!=marker)return;
        var a=marker.start;
        if(!player.isOnline() || player.getWorld()!=a.b.getWorld()
                || player.getInventory().getHeldItemSlot()!=marker.slot || player.getLocation().distanceSquared(a.b.getLocation().add(.5,.5,.5))>576
                || !a.valid()
                || !ID.equals(CraftEngineItems.getCustomItemId(player.getInventory().getItemInMainHand()))){
            markers.remove(key,marker);return;
        }
        player.spawnParticle(Particle.DUST,world(a.b,a.offset()),1,RED);
        var eye=player.getEyeLocation();
        var world=eye.getWorld();
        boolean safe=true;
        for(int x=(eye.getBlockX()-6)>>4;x<=(eye.getBlockX()+6)>>4 && safe;x++)
            for(int z=(eye.getBlockZ()-6)>>4;z<=(eye.getBlockZ()+6)>>4;z++)
                if(!Bukkit.isOwnedByCurrentRegion(world,x,z) || !world.isChunkLoaded(x,z)){safe=false;break;}
        var hit=safe?player.rayTraceBlocks(6):null;
        if(hit!=null && hit.getHitBlock()!=null && hit.getHitBlockFace()!=null){
            var b=point(hit.getHitBlock(),hit.getHitBlockFace());
            if(b.valid() && !a.b.equals(b.b) && a.b.getLocation().distanceSquared(b.b.getLocation())<=256){
                var line=curve(a,b);
                for(var v:line.points())player.spawnParticle(Particle.DUST,world(a.b,v),1,YELLOW);
                for(var v:line.lamps())player.spawnParticle(Particle.DUST,world(a.b,v).subtract(0,.5,0),1,RED);
            }
        }
        FoliaUtil.runLater(()->preview(player,marker),()->markers.remove(key,marker),5,player);
    }
    public static InteractionResult click(UseOnContext ctx){
        var player=ctx.getPlayer();
        if(player==null || ctx.getHand()!=InteractionHand.MAIN_HAND)return InteractionResult.PASS;
        var pos=ctx.getClickedPos();
        var clicked=((org.bukkit.entity.Player)player.platformPlayer()).getWorld().getBlockAt(pos.x(),pos.y(),pos.z());
        return select(player,point(clicked,BlockFace.valueOf(ctx.getClickedFace().name())));
    }

    @Override public InteractionResult useOnFurniture(FurnitureHitBox box, InteractEntityContext ctx) {
        if (!loaded || removed || ctx.getPlayer()==null || ctx.getHand()!=InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        return select(ctx.getPlayer(), new Point(base,front));
    }

    private static InteractionResult select(Player player, Point b) {
        var plugin=com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin.instance();
        if (plugin==null || !plugin.isEnabled()) return InteractionResult.FAIL;
        var held=player.getItemInHand(InteractionHand.MAIN_HAND);
        if(held.isEmpty() || !held.id().equals(ID))return InteractionResult.PASS;
        var actor=(org.bukkit.entity.Player)player.platformPlayer();
        var clicked=b.support();
        if(!b.valid()){
            lanternHint(actor,"cannot_place","该位置无法固定灯笼串","Cannot attach lantern string here");
            return InteractionResult.FAIL;
        }
        if(!InteractGuard.canPlace(actor,b.b.getLocation()))return InteractionResult.FAIL;
        var key=actor.getUniqueId();
        var marker=markers.get(key);
        if(marker==null || marker.start.b.getWorld()!=actor.getWorld() || marker.slot!=actor.getInventory().getHeldItemSlot()){
            marker=new Marker(b,clicked,actor.getInventory().getHeldItemSlot());
            markers.put(key,marker);
            preview(actor,marker);
            knotSound(b,.8f,1.1f);
            lanternHint(actor,"click_other","点击另一个方块连接灯笼串","Click another block to connect a string of lanterns");
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        var a=marker.start;
        if(!a.valid()){
            markers.remove(key,marker);
            lanternHint(actor,"cannot_place","该位置无法固定灯笼串","Cannot attach lantern string here");
            return InteractionResult.FAIL;
        }
        if(marker.clicked.equals(clicked) || a.b.equals(b.b)){
            lanternHint(actor,"too_close","距离过近无法放置灯笼","Too close to place lantern string");
            return InteractionResult.FAIL;
        }
        if(a.b.getLocation().distanceSquared(b.b.getLocation())>256){
            lanternHint(actor,"too_far","距离过远无法放置灯笼","Too far to place lantern string");
            return InteractionResult.FAIL;
        }
        for(var v:curve(a,b).points()){
            var loc=world(a.b,v);
            if(!KitchenDevice.accessible(loc.getBlock()) || !InteractGuard.canPlace(actor,loc))return InteractionResult.FAIL;
        }
        if(!InteractGuard.canInteract(actor,a.support().getLocation()) || !InteractGuard.canInteract(actor,b.support().getLocation()))return InteractionResult.FAIL;
        var start=existing(a.b);
        var end=existing(b.b);
        if ((start!=null && start.has(b.b)) || (end!=null && end.has(a.b))) {
            markers.remove(key,marker);
            lanternHint(actor,"too_close","距离过近无法放置灯笼","Too close to place lantern string");
            return InteractionResult.FAIL;
        }
        var first=ensure(a);
        if(first==null)return InteractionResult.FAIL;
        LanternLinks second;
        try {
            second=ensure(b);
        } catch (RuntimeException | Error failure) {
            first.cleanup();
            throw failure;
        }
        if(second==null || first.removed || second.removed){
            first.cleanup();
            if(second!=null)second.cleanup();
            return InteractionResult.FAIL;
        }
        first.add(b,true);
        second.add(a,false);
        markers.remove(key);
        InventoryUtils.shrinkHeld(player,held,1);
        first.build(true);
        second.build(true);
        knotSound(b,1f,1f);
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
    private static void knotSound(Point point,float volume,float pitch){
        var at=point.b.getLocation().add(.5,.5,.5);
        at.getWorld().playSound(at,"entity.leash_knot.place",SoundCategory.BLOCKS,volume,pitch);
    }
    private static LanternLinks ensure(Point p){
        var old=existing(p.b);
        if(old!=null)return old.front==p.face?old:null;
        if(!available(p.b))return null;
        var placed = CraftEngineFurniture.place(world(p.b,p.offset()), ID, "default", false);
        if (placed == null) return null;
        var anchor = placed.controller.get(LanternLinks.class, 0);
        if (anchor == null || existing(p.b) != anchor) {
            placed.destroy();
            return null;
        }
        anchor.front = p.face;
        return anchor;
    }
    private Block other(Link e){return base.getRelative(e.x,e.y,e.z);}
    private boolean has(Block b){return links.keySet().stream().anyMatch(e->other(e).equals(b));}
    private void add(Point to,boolean source){
        var b=base;
        links.put(new Link(to.b.getX()-b.getX(),to.b.getY()-b.getY(),to.b.getZ()-b.getZ(),to.face,source),null);
        furniture.setUnsaved();
    }
    private void cleanup(){if(!removed && links.isEmpty())furniture.destroy();}
    boolean checkSupport(){
        if (removed || links.isEmpty()) return false;
        var b=base;
        var support=new Point(b,front).support();
        if(KitchenDevice.accessible(support) && !supportValid(support)){
            furniture.destroy();
            return false;
        }
        return true;
    }
    void check(){
        var b=base;
        for(var e:List.copyOf(links.keySet())){
            var end=other(e);
            // A chunk's blocks can be available before CE has restored its furniture entities.
            if(!KitchenDevice.accessible(end) || !end.getChunk().isEntitiesLoaded())continue;
            var peer=existing(end);
            if(peer==null || !peer.has(b))unlink(e);
        }
        cleanup();
    }
    private void unlink(Link e){
        // A drop listener can synchronously break the other endpoint.
        if(!links.containsKey(e))return;
        var display=links.remove(e);
        lampCounts.remove(display);
        if(display!=null)furniture.trackedBy().forEach(display::hide);
        if(!removed)furniture.setUnsaved();
        if(e.source)DropUtils.dropAll(furniture.position().world(),furniture.position(),List.of(InventoryUtils.createOrEmpty(ID)));
    }
    private boolean removed;
    @Override public void preRemove(Player player){
        if(removed)return;
        removed=true;
        for(var e:List.copyOf(links.keySet())){
            var end=other(e);
            unlink(e);
            var peer=KitchenDevice.accessible(end)?existing(end):null;
            if(peer!=null){
                for(var back:List.copyOf(peer.links.keySet()))if(peer.other(back).equals(base))peer.unlink(back);
                peer.cleanup();
            }
        }
    }
    @Override public void saveCustomData(CompoundTag tag){
        tag.putString("front", front.name());
        int i=0;
        for(var e:links.keySet()){
            String k="link"+i++;
            tag.putInt(k+"x",e.x);tag.putInt(k+"y",e.y);tag.putInt(k+"z",e.z);
            tag.putString(k+"face",e.face.name());tag.putInt(k+"source",e.source?1:0);
        }
        tag.putInt("links",i);
    }
    @Override public void loadCustomData(CompoundTag tag){
        front=BlockFace.valueOf(tag.getString("front","UP"));
        lampCounts.clear();
        links.clear();
        for(int i=0;i<tag.getInt("links",0);i++){
            String k="link"+i;
            links.put(new Link(tag.getInt(k+"x",0),tag.getInt(k+"y",0),tag.getInt(k+"z",0),
                    BlockFace.valueOf(tag.getString(k+"face","UP")),tag.getInt(k+"source",0)==1),null);
        }
    }
    private final Map<ItemDisplaySet, Integer> lampCounts = new IdentityHashMap<>();

    void animate() {
        if (lampCounts.isEmpty()) return;
        var viewers = TrackedPlayers.snapshotInRange(furniture.trackedBy(), base.getX() >> 4,
                base.getZ() >> 4, TrackedPlayers.DEFAULT_ANIM_CHUNK_RADIUS);
        if (viewers.isEmpty()) return;
        var world = base.getWorld();
        double time = world.getGameTime();
        int rain = world.hasStorm() ? 1 : 0;
        int thunder = world.isThundering() ? 1 : 0;
        var packets = new ArrayList<Object>();
        lampCounts.forEach((set, count) -> {
            for (int i = 0; i < count; i++) {
                double z = Math.sin(time * .06 + i * 1.3) * (2.5 + rain * 5 + thunder * 7.5)
                        + Math.sin(time * .13 + i * 2.1) * (rain * 1.5 + thunder * 3);
                double x = Math.cos(time * .05 + i * 1.7) * (.8 + rain * 2.2 + thunder * 3.5);
                var rotation = new Quaternionf().rotateZ((float)Math.toRadians(z)).rotateX((float)Math.toRadians(x));
                packets.add(ItemDisplayPackets.builder().leftRotation(rotation).interpolation(8, 0)
                        .meta(set.id(set.size() - count + i)));
            }
        });
        for (var viewer : viewers) com.dirges.kaleidoscope.cookery.stations.display.PacketBundles.send(viewer, packets);
    }

    private void build(boolean broadcast){
        if (!links.isEmpty() && knot.spawn(0)==null) {
            var rotation=new Quaternionf().rotationTo(0,1,0,front.getModX(),front.getModY(),front.getModZ());
            put(knot,0,new Vector3f(.5f),"show:kaleidoscopecookery/lantern_knot",1,1,rotation);
            if (broadcast) furniture.trackedBy().forEach(knot::show);
        }
        for(var entry:links.entrySet()){
            var e=entry.getKey();
            if(!e.source || entry.getValue()!=null)continue;
            var line=curve(new Point(base,front),new Point(other(e),e.face));
            var set=new ItemDisplaySet(line.points().size()-1+line.lamps().size());
            int i=0;
            for(int j=1;j<line.points().size();j++){
                var a=line.points().get(j-1);var b=line.points().get(j);
                var dir=new Vector3f(b).sub(a);
                put(set,i++,new Vector3f(a).lerp(b,.5f),"show:lantern_rope",16f/7f,dir.length()+.01f,
                        new Quaternionf().rotationTo(new Vector3f(0,1,0),dir.normalize()));
            }
            for(var v:line.lamps())put(set,i++,v,"show:kaleidoscopecookery/lantern_string",1,1,new Quaternionf());
            if (!line.lamps().isEmpty()) lampCounts.put(set, line.lamps().size());
            entry.setValue(set);
            if(broadcast)furniture.trackedBy().forEach(set::show);
        }
    }
    private void put(ItemDisplaySet set,int i,Vector3f v,String id,float w,float h,Quaternionf q){
        var at=new WorldPosition(furniture.position().world(),base.getX()+v.x,base.getY()+v.y,base.getZ()+v.z);
        var meta=ItemDisplayPackets.builder().item(InventoryUtils.createOrEmpty(Key.of(id))).scale(w,h,w)
                .leftRotation(q).brightness(0xf000f0).itemTransform((byte)8).meta(set.id(i));
        set.setPackets(i,ItemDisplayPackets.at(at).spawn(set.id(i),set.uuid(i)),meta);
    }
    @Override public void onPlayerTrack(Player p){knot.show(p);for(var set:links.values())if(set!=null)set.show(p);}
    @Override public void onPlayerUntrack(Player p){knot.hide(p);for(var set:links.values())if(set!=null)set.hide(p);}
}