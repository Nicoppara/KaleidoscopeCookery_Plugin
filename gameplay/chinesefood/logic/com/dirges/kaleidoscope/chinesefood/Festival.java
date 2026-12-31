package com.dirges.kaleidoscope.chinesefood;

import com.dirges.kaleidoscope.runtime.compat.CraftEnginePackets;
import com.dirges.kaleidoscope.runtime.util.BoardEditors;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.ProtectionAccess;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.bukkit.entity.furniture.element.*;
import net.momirealms.craftengine.bukkit.item.behavior.FurnitureItemBehavior;
import net.momirealms.craftengine.core.entity.furniture.*;
import net.momirealms.craftengine.core.entity.furniture.behavior.*;
import net.momirealms.craftengine.core.entity.furniture.element.FurnitureElement;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.behavior.*;
import net.momirealms.craftengine.core.loot.LootContext;
import net.momirealms.craftengine.core.loot.entry.*;
import net.momirealms.craftengine.core.loot.function.LootFunctions;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.context.CommonConditions;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.BlockHitResult;
import net.momirealms.craftengine.core.world.context.*;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.TrapDoor;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

final class Festival implements Listener,AutoCloseable {
    private static final String NS="kaleidoscope_chinesefood:";
    private static final BlockFace[] DIRECTIONS={BlockFace.SOUTH,BlockFace.WEST,BlockFace.NORTH,BlockFace.EAST};
    private final ModulePlugin host;
    private final Map<Mount,Decoration> walls=new ConcurrentHashMap<>();
    private volatile boolean closed;

    Festival(ModulePlugin host){
        this.host=host;
        FurnitureBehaviors.register(Key.of(NS+"festival"),(definition,section)->new FurnitureBehaviorTemplate(definition){
            @Override public FurnitureController createController(Furniture furniture){return new Decoration(furniture);}
        });
        LootEntryContainers.register(Key.of(NS+"festival_drop"),Drops::new);
        ItemBehaviors.register(Key.of(NS+"festival_item"),(pack,path,id,section)->
                new Placement(FurnitureItemBehavior.FACTORY.create(pack,path,id,section)));
        host.context().registerListener(this);
        host.context().registerListener(new Firecrackers(host));
    }
    @Override public void close(){closed=true;walls.clear();}
    private boolean active(){return !closed&&host.isEnabled();}
    private static boolean owned(Location at){
        return at.isChunkLoaded()&&Bukkit.isOwnedByCurrentRegion(at)
                &&at.getBlockY()>=at.getWorld().getMinHeight()&&at.getBlockY()<at.getWorld().getMaxHeight();
    }
    private static EquipmentSlot slot(InteractionHand hand){
        return hand==InteractionHand.MAIN_HAND?EquipmentSlot.HAND:EquipmentSlot.OFF_HAND;
    }
    record Mount(UUID world,int x,int y,int z,BlockFace side){
        static Mount at(Location location,BlockFace face){
            return new Mount(location.getWorld().getUID(),location.getBlockX(),location.getBlockY(),location.getBlockZ(),face);
        }
        Mount offset(int steps,boolean vertical){
            return vertical?new Mount(world,x,y+steps,z,side):
                    new Mount(world,x+steps*side.getModZ(),y,z-steps*side.getModX(),side);
        }
        Location location(World w){return new Location(w,x,y,z);}
    }
    record Span(int before,int after){
        int size(){return before+1+after;}
        int limit(boolean vertical){return vertical?(size()==2?7:11):4*size();}
        String name(){return "wall_"+before+"_"+after;}
        static Span parse(String name,boolean vertical){
            return switch(name){
                case "wall_0_1"->new Span(0,1);
                case "wall_1_0"->new Span(1,0);
                case "wall_1_1"->new Span(1,1);
                case "wall_2_0"->new Span(2,0);
                case "wall_0_2"->new Span(0,2);
                default->new Span(0,vertical?1:0);
            };
        }
    }
    private boolean supports(World world,Mount cell,boolean fu){
        var at=cell.location(world);
        if(!owned(at))return false;
        var data=at.getBlock().getBlockData();
        return fu&&(data instanceof Door||data instanceof TrapDoor)||data.isFaceSturdy(cell.side,org.bukkit.block.BlockSupport.FULL);
    }
    private boolean fits(Player player,Mount mount,boolean fu){
        var world=player.getWorld();
        if(walls.containsKey(mount)||!supports(world,mount,fu))return false;
        var front=mount.location(world).add(mount.side.getModX(),0,mount.side.getModZ());
        if(!owned(front))return false;
        var material=front.getBlock().getType();
        return (material.isAir()||material==Material.WATER)
                &&ProtectionAccess.instance().test(player,Action.PLACE,front)
                &&ProtectionAccess.instance().test(player,Action.INTERACT,mount.location(world));
    }

    private final class Placement extends ItemBehavior implements FurnitureItem {
        private final FurnitureItemBehavior delegate;
        Placement(FurnitureItemBehavior delegate){this.delegate=delegate;}
        @Override public Key furniture(){return delegate.furniture();}
        @Override public InteractionResult useOnBlock(UseOnContext context){
            if(!active()||context.getPlayer()==null)return InteractionResult.FAIL;
            var player=(Player)context.getPlayer().platformPlayer();
            if(!Bukkit.isOwnedByCurrentRegion(player)||player.getGameMode()==GameMode.SPECTATOR||player.getGameMode()==GameMode.ADVENTURE)
                return InteractionResult.FAIL;
            String kind=furniture().value();
            if(kind.equals("firecracker")){
                if(!player.isSneaking())return InteractionResult.PASS;
                var placement=new net.momirealms.craftengine.core.world.context.BlockPlaceContext(context);
                var target=placement.getClickedPos();
                var where=new Location(player.getWorld(),target.x(),target.y(),target.z());
                if(!owned(where)||!placement.canPlace()||!ProtectionAccess.instance().test(player,Action.PLACE,where))
                    return InteractionResult.FAIL;
                var hit=new BlockHitResult(new Vec3d(target.x()+.5,target.y(),target.z()+.5),
                        net.momirealms.craftengine.core.util.Direction.UP,context.getClickedPos(),context.isInside());
                return delegate.place(new UseOnContext(context.getLevel(),context.getPlayer(),context.getHand(),context.getItem(),hit));
            }
            var side=BlockFace.valueOf(context.getClickedFace().name());
            if(side.getModY()!=0)return InteractionResult.FAIL;
            var pos=context.getClickedPos();
            Mount mount=new Mount(player.getWorld().getUID(),pos.x(),pos.y(),pos.z(),side);
            boolean fu=kind.equals("fu_character"),vertical=kind.equals("couplet");
            if(!fits(player,mount,fu))return InteractionResult.FAIL;
            if(!fu){
                for(int delta:new int[]{-1,1}){
                    var neighbor=walls.get(mount.offset(delta,vertical));
                    if(neighbor!=null&&neighbor.kind.equals(kind)&&neighbor.ready()&&neighbor.span().size()<3)
                        return neighbor.extend(player,slot(context.getHand()),mount,delta>0);
                }
                if(vertical&&!fits(player,mount.offset(1,true),false))return InteractionResult.FAIL;
            }
            // Anchor to the block face even for an inset door. Its model handles the leaf depth.
            var point=new Vec3d(pos.x()+.5+side.getModX()*.5,pos.y()+.5,pos.z()+.5+side.getModZ()*.5);
            var hit=new BlockHitResult(point,context.getClickedFace(),pos,context.isInside());
            return delegate.place(new UseOnContext(context.getLevel(),context.getPlayer(),context.getHand(),context.getItem(),hit));
        }
    }

    private final class Decoration extends FurnitureController {
        final String kind;
        final boolean vertical,fu,fire;
        private Mount mount;
        private String text="";
        private boolean glow;
        private long version;
        private int fuse;
        private boolean pending;
        private final Lettering lettering;
        Decoration(Furniture furniture){
            super(furniture);
            kind=furniture.id().value();
            vertical=kind.equals("couplet");fu=kind.equals("fu_character");fire=kind.equals("firecracker");
            lettering=fu||fire?null:new Lettering(furniture);
        }
        private Span span(){return Span.parse(furniture.currentVariant().name(),vertical);}
        private org.bukkit.entity.Entity entity(){return ((BukkitFurniture)furniture).bukkitEntity();}
        private Location at(){return ((BukkitFurniture)furniture).location().clone();}
        private boolean ready(){return active()&&furniture.isValid()&&Bukkit.isOwnedByCurrentRegion(entity());}
        private boolean permits(Player player){
            return ready()&&Bukkit.isOwnedByCurrentRegion(player)&&player.isValid()&&player.isOnline()
                    &&player.getGameMode()!=GameMode.SPECTATOR&&player.getWorld()==at().getWorld()
                    &&player.getLocation().distanceSquared(at())<=64&&ProtectionAccess.instance().test(player,Action.INTERACT,at())&&ready();
        }
        @Override public void loadCustomData(CompoundTag data){
            text=data.getString("text","");glow=data.getBoolean("glow",false);
            fuse=Math.clamp(data.getInt("fuse",0),0,30);
        }
        @Override public void saveCustomData(CompoundTag data){
            data.putString("text",text);data.putBoolean("glow",glow);data.putInt("fuse",fuse);
        }
        @Override public void onLoad(){
            if(fire){if(fuse>0)burn(version);return;}
            var point=at();
            var face=DIRECTIONS[Math.floorMod(Math.round(point.getYaw()/90f),4)];
            mount=Mount.at(point.subtract(face.getModX()*.25,0,face.getModZ()*.25),face);
            index();
            if(lettering!=null)rebuild();
            queueCheck();
        }
        private void index(){
            var span=span();
            for(int i=-span.before;i<=span.after;i++)walls.put(mount.offset(i,vertical),this);
        }
        @Override public void onUnload(){
            version++;pending=false;
            if(mount!=null){
                var span=span();
                for(int i=-span.before;i<=span.after;i++)walls.remove(mount.offset(i,vertical),this);
                mount=null;
            }
        }
        @Override public void gatherElements(Consumer<FurnitureElement> consumer){
            if(lettering!=null){rebuild();consumer.accept(lettering);}
        }
        @Override public void onVariantChange(FurnitureVariant previous){if(lettering!=null)rebuild();}
        // CraftEngine 26.12 release invokes onVariantLoad for persisted furniture variants.
        public void onVariantLoad(){if(lettering!=null)rebuild();}
        private void rebuild(){lettering.update(text,glow,vertical,span());}
        private void change(){
            version++;
            furniture.setUnsaved();
            rebuild();
            furniture.refreshElements();
        }
        private boolean spend(Player player,EquipmentSlot hand,ItemStack held,java.util.function.BooleanSupplier action){
            var replacement=player.getGameMode()==GameMode.CREATIVE?held:held.asQuantity(held.getAmount()-1);
            long revision=version;
            return host.context().inventories().replaceHand(player,hand,held,replacement,List.of(),
                    ()->ready()&&version==revision,()->ready()&&version==revision&&action.getAsBoolean());
        }
        InteractionResult extend(Player player,EquipmentSlot hand,Mount extra,boolean before){
            if(!permits(player)||mount==null)return InteractionResult.FAIL;
            var held=player.getInventory().getItem(hand).clone();
            if(!Items.id(held).equals(furniture.id().asString()))return InteractionResult.FAIL;
            var current=span();
            var next=new Span(current.before+(before?1:0),current.after+(before?0:1));
            if(next.size()>3||!mount.offset(before?-next.before:next.after,vertical).equals(extra))return InteractionResult.FAIL;
            boolean ok=spend(player,hand,held,()->{
                if(walls.containsKey(extra)||!furniture.setVariant(next.name(),false))return false;
                index();version++;furniture.setUnsaved();
                return true;
            });
            return ok?InteractionResult.SUCCESS_AND_CANCEL:InteractionResult.FAIL;
        }
        @Override public InteractionResult useOnFurniture(FurnitureHitBox box,InteractEntityContext context){
            if(context.getPlayer()==null)return InteractionResult.FAIL;
            var player=(Player)context.getPlayer().platformPlayer();
            if(!permits(player))return InteractionResult.FAIL;
            var hand=slot(context.getHand());
            var held=player.getInventory().getItem(hand).clone();
            if(fire)return ignite(player,hand,held);
            if(fu)return toggle(player);
            if(held.getType()==Material.GLOW_INK_SAC||held.getType()==Material.INK_SAC){
                boolean next=held.getType()==Material.GLOW_INK_SAC;
                if(glow!=next&&spend(player,hand,held,()->{glow=next;change();return true;}))
                    player.getWorld().playSound(at(),next?Sound.ITEM_GLOW_INK_SAC_USE:Sound.ITEM_INK_SAC_USE,SoundCategory.BLOCKS,1,1);
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
            long revision=version;
            int limit=span().limit(vertical);
            BoardEditors.openCentered(host,player,Component.text(vertical?"对联":"横批"),clean(text,limit),limit,value->
                host.context().scheduler().entity(player,()->{
                    if(revision!=version||!permits(player))return;
                    var literal=clean(value,limit);
                    if(!literal.equals(text)){text=literal;change();}
                },null));
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        private InteractionResult ignite(Player player,EquipmentSlot hand,ItemStack held){
            boolean charge=held.getType()==Material.FIRE_CHARGE;
            if(!charge&&held.getType()!=Material.FLINT_AND_STEEL)return InteractionResult.PASS;
            if(fuse!=0)return InteractionResult.SUCCESS_AND_CANCEL;
            if(charge){
                if(!spend(player,hand,held,this::light))return InteractionResult.FAIL;
            }else{
                if(!light())return InteractionResult.FAIL;
                if(player.getGameMode()!=GameMode.CREATIVE)player.damageItemStack(hand,1);
            }
            var world=player.getWorld();
            world.playSound(at(),charge?Sound.ITEM_FIRECHARGE_USE:Sound.ITEM_FLINTANDSTEEL_USE,SoundCategory.BLOCKS,1,1);
            world.playSound(at(),Sound.ENTITY_CREEPER_PRIMED,SoundCategory.BLOCKS,1,1);
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        private boolean light(){
            if(fuse!=0)return false;
            fuse=30;
            furniture.setUnsaved();
            burn(version);
            return true;
        }
        private void burn(long expected){
            net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(entity()).runAtFixedRate(host,task->{
                if(!ready()||version!=expected||fuse<=0){task.cancel();return;}
                fuse=Math.max(0,fuse-2);
                furniture.setUnsaved();
                var pos=at().add(0,.55,0);
                if(fuse==0){
                    task.cancel();
                    furniture.destroy();
                    Firecrackers.burst(pos);
                }else{
                    pos.getWorld().spawnParticle(Particle.FLAME,pos,3,.02,.035,.02,.015);
                    pos.getWorld().spawnParticle(Particle.SMOKE,pos,1,.02,.02,.02,.01);
                }
            },null,2,2);
        }
        private InteractionResult toggle(Player player){
            if(mount==null||!owned(mount.location(player.getWorld())))return InteractionResult.FAIL;
            var block=mount.location(player.getWorld()).getBlock();
            if(!ProtectionAccess.instance().test(player,Action.INTERACT,block.getLocation()))return InteractionResult.FAIL;
            var data=block.getBlockData();
            if(block.getType()==Material.IRON_DOOR||block.getType()==Material.IRON_TRAPDOOR)return InteractionResult.PASS;
            if(!(data instanceof Door||data instanceof TrapDoor))return InteractionResult.PASS;
            var open=(org.bukkit.block.data.Openable)data;
            open.setOpen(!open.isOpen());
            block.setBlockData(data,true);
            if(data instanceof Door door){
                var other=block.getRelative(door.getHalf()==Bisected.Half.TOP?BlockFace.DOWN:BlockFace.UP);
                if(other.getType()==block.getType()&&other.getBlockData() instanceof Door half){
                    half.setOpen(door.isOpen());other.setBlockData(half,true);check(other);
                }
            }
            block.getWorld().playSound(block.getLocation(),open.isOpen()?Sound.BLOCK_WOODEN_DOOR_OPEN:Sound.BLOCK_WOODEN_DOOR_CLOSE,1,1);
            check(block);
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        private void queueCheck(){
            if(!active()||pending)return;
            pending=true;
            host.context().scheduler().entity(entity(),()->{
                pending=false;
                if(!ready()||mount==null)return;
                var world=at().getWorld();
                var span=span();
                for(int i=-span.before;i<=span.after;i++){
                    var support=mount.offset(i,vertical);
                    if(!owned(support.location(world)))return;
                    if(!supports(world,support,fu)){
                        CraftEngineFurniture.remove(furniture,true,true);
                        return;
                    }
                }
                if(fu){
                    var data=mount.location(world).getBlock().getBlockData();
                    String variant="wall";
                    if(data instanceof Door door){
                        boolean back=door.getFacing()==mount.side;
                        if(door.isOpen())variant=((door.getHinge()==Door.Hinge.LEFT)^back)?"left":"right";
                        else if(back)variant="back";
                    }else if(data instanceof TrapDoor trap){
                        if(!trap.isOpen())variant=trap.getHalf()==Bisected.Half.TOP?"top":"bottom";
                        else if(trap.getFacing()==mount.side)variant="back";
                    }
                    if(!variant.equals(furniture.currentVariant().name())&&furniture.setVariant(variant,true))furniture.setUnsaved();
                }
            },null);
        }
    }
    static String clean(String value,int limit){
        return value.codePoints().filter(c->!Character.isISOControl(c)&&c!='§'&&c!='<'&&c!='>'&&c!='\\')
                .limit(limit).collect(StringBuilder::new,StringBuilder::appendCodePoint,StringBuilder::append).toString();
    }
    private void check(Block block){
        if(walls.isEmpty())return;
        for(BlockFace side:DIRECTIONS){
            var board=walls.get(new Mount(block.getWorld().getUID(),block.getX(),block.getY(),block.getZ(),side));
            if(board!=null)board.queueCheck();
        }
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void broken(BlockBreakEvent event){check(event.getBlock());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void explosion(org.bukkit.event.entity.EntityExplodeEvent event){if(!walls.isEmpty())event.blockList().forEach(this::check);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void explosion(BlockExplodeEvent event){if(!walls.isEmpty())event.blockList().forEach(this::check);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void redstone(BlockRedstoneEvent event){if(!walls.isEmpty())check(event.getBlock());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void clicked(PlayerInteractEvent event){
        if(!walls.isEmpty()&&event.getAction()==org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK&&event.getClickedBlock()!=null){
            var block=event.getClickedBlock();
            if(block.getType().name().endsWith("_DOOR")&&block.getBlockData() instanceof Door door){
                check(block.getRelative(door.getHalf()==Bisected.Half.TOP?BlockFace.DOWN:BlockFace.UP));
                check(block);
            }else if(block.getType().name().endsWith("_TRAPDOOR"))check(block);
        }
    }

    private static final class Drops extends SingleItemLootEntryContainer {
        Drops(ConfigSection section){
            super(section.getNonNullIdentifier("item"),section.getList(ConfigKeys.of("condition(s)"),CommonConditions::fromConfig),
                    section.getList("functions",LootFunctions::fromConfig),section.getInt("weight",1),section.getInt("quality"));
        }
        @Override protected void createItem(Consumer<Item> consumer,LootContext context){
            var placed=context.getOptionalParameter(DirectContextParameters.FURNITURE).orElse(null);
            if(placed==null){super.createItem(consumer,context);return;}
            String kind=placed.id().value();
            boolean vertical=kind.equals("couplet");
            int count=Span.parse(placed.currentVariant().name(),vertical).size()-(vertical?1:0);
            super.createItem(item->consumer.accept(item.copyWithCount(count)),context);
        }
    }

    private static final class Lettering implements FurnitureElement {
        private final Furniture furniture;
        private volatile TextDisplayFurnitureElement frame;
        Lettering(Furniture furniture){this.furniture=furniture;}
        void update(String value,boolean glow,boolean vertical,Span span){
            // Keep the same text entity id across first edit, clearing and variant changes.
            String literal=clean(value,span.limit(vertical));
            if(vertical)literal=literal.codePoints().mapToObj(Character::toString).collect(java.util.stream.Collectors.joining("\n"));
            double scale=vertical?1.03:.96;
            var config=new LinkedHashMap<String,Object>();
            config.put("text",literal.isEmpty()?" ":"<black>"+literal);
            config.put("line_width",512);
            config.put("alignment","CENTER");
            config.put("scale",List.of(scale,scale,scale));
            double center=(span.after-span.before)*.5;
            double lines=vertical?Math.max(1,literal.codePoints().filter(c->c=='\n').count()+1):1;
            config.put("position",List.of(vertical?0:-center,(vertical?center:-.125)-.125*lines*scale,.022));
            config.put("background_color","#00000000");
            config.put("has_shadow",false);
            config.put("use_default_background_color",false);
            if(glow&&!literal.isEmpty()){
                config.put("text","<#f0ebcc>"+literal);
                config.put("brightness",Map.of("block_light",15,"sky_light",15));
            }
            var next=(TextDisplayFurnitureElementConfig)TextDisplayFurnitureElementConfig.FACTORY.create(ConfigSection.ofRoot(config));
            frame=frame==null?next.create(furniture,next.getPos(furniture)):next.transform(furniture,frame,next.getPos(furniture));
        }
        @Override public void gatherInteractableEntityId(java.util.function.IntConsumer collector){}
        @Override public void show(net.momirealms.craftengine.core.entity.player.Player player){var f=frame;if(f!=null)f.show(player);}
        @Override public void hide(net.momirealms.craftengine.core.entity.player.Player player){var f=frame;if(f!=null)f.hide(player);}
        @Override public void update(net.momirealms.craftengine.core.entity.player.Player player){
            var f=frame;if(f==null)return;
            var pos=f.position;
            CraftEnginePackets.send(player, net.momirealms.craftengine.bukkit.util.EntityUtils.createUpdatePosPacket(f.entityId,pos.x,pos.y,pos.z,pos.yRot,pos.xRot,false));
            f.update(player);
        }
    }
}
