import java.util.*;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.world.level.GameType;
import net.momirealms.craftengine.bukkit.api.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.entity.furniture.FurniturePersistentData;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.context.ContextHolder;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.plugin.java.JavaPlugin;

public final class TavernSyncProbe extends JavaPlugin implements CommandExecutor,Listener {
    private static final String NS="kaleidoscope_tavern:";
    private World world; private ServerPlayer player; private boolean cancel,noDrops;
    private final List<Packet<?>> packets=new ArrayList<>();
    private final List<String> brokenDrops=new ArrayList<>();
    private int breaks;
    private final List<Location> hiddenTaps=new ArrayList<>();
    private void supportTap(Location at,net.momirealms.craftengine.core.util.Direction face){
        world.getBlockAt(at.getBlockX()-face.stepX(),at.getBlockY(),at.getBlockZ()-face.stepZ()).setType(Material.STONE,false);
    }
    private void seedHiddenTaps(){
        int index=0;
        for(var face:List.of(net.momirealms.craftengine.core.util.Direction.NORTH,net.momirealms.craftengine.core.util.Direction.EAST,net.momirealms.craftengine.core.util.Direction.SOUTH,net.momirealms.craftengine.core.util.Direction.WEST)){
            var at=new Location(world,2+3*index++,242,8);CraftEngineBlocks.remove(at.getBlock(),null,false,false,false);
            var state=CraftEngineBlocks.byId(Key.of(NS+"tap")).defaultState().with(CraftEngineBlocks.byId(Key.of(NS+"tap")).defaultState().<net.momirealms.craftengine.core.util.Direction>getProperty("facing"),face);
            supportTap(at,face);
            check(CraftEngineBlocks.place(at,state,UpdateFlags.UPDATE_CLIENTS,false),"seed hidden tap");
            var pos=new net.momirealms.craftengine.core.world.BlockPos(at.getBlockX(),at.getBlockY(),at.getBlockZ());
            var storage=BukkitAdaptor.adapt(world).storageWorld();storage.setBlockStateAtIfLoaded(pos,state);check(storage.getBlockEntityAtIfLoaded(pos,true)!=null,"hidden tap entity");hiddenTaps.add(at);
        }
    }
    private Runnable verifyHiddenTaps(){
        var bridge=Bukkit.getServicesManager().load(net.kaleidoscope.lib.api.nativebridge.GameplayNativeBridge.class);
        if(Boolean.TRUE.equals(bridge.packetOperation("dedicated_head_supported")))return verifyDedicatedHeads(bridge);
        int verified=0;
        for(var at:hiddenTaps){
            var found=Arrays.stream(world.getChunkAt(0,0).getEntities()).filter(CraftEngineFurniture::isFurniture)
                    .map(CraftEngineFurniture::getLoadedFurnitureByMetaEntity).filter(Objects::nonNull)
                    .filter(f->f.id().asString().equals(NS+"tap_collision")&&f.location().getBlock().equals(at.getBlock())).toList();
            check(found.size()==1,"hidden tap collision count="+found.size()+" at="+at);
            var f=found.getFirst();check(!((org.bukkit.entity.Entity)f.metaDataEntity.platformEntity()).isPersistent(),"collision should not be saved");
            var level=((CraftWorld)world).getHandle();var pos=new net.minecraft.core.BlockPos(at.getBlockX(),at.getBlockY(),at.getBlockZ());
            var box=level.getBlockState(pos).getCollisionShape(level,pos).bounds().move(pos);
            var boxes=f.colliders().stream().map(c->(net.minecraft.world.entity.Entity)c.handle()).filter(e->e.canBeCollidedWith(player)).map(net.minecraft.world.entity.Entity::getBoundingBox).toList();
            check(boxes.size()==1&&boxes.getFirst().equals(box),"client and server tap collision mismatch "+boxes+" vs "+box);
            // Confirm the actual spawn data makes the helper invisible.
            var target=new net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer(net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine.instance(),null){
                @Override public void sendPacket(Object packet,boolean immediate){packets.add((Packet<?>)packet);}
            };target.setPlayer(player.getBukkitEntity());packets.clear();f.snapshotState().showHitboxes(target);
            var flat=new ArrayList<Packet<?>>();for(var packet:packets)flatten(packet,flat);
            long invisible=flat.stream().filter(p->p instanceof net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket)
                    .map(p->(net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket)p)
                    .filter(p->p.packedItems().stream().anyMatch(value->value.id()==0&&value.value() instanceof Byte flag&&(flag&0x20)!=0)).count();
            check(invisible>=2,"helper invisibility metadata missing");
            var hit=new net.momirealms.craftengine.core.world.EntityHitResult(net.momirealms.craftengine.core.util.Direction.UP,new net.momirealms.craftengine.core.world.Vec3d(at.getX()+.5,at.getY()+.5,at.getZ()+.5));
            var context=new net.momirealms.craftengine.core.world.context.InteractEntityContext(BukkitAdaptor.adapt(player.getBukkitEntity()),net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND,hit);
            player.setPos(at.getX()+.5,at.getY()+1,at.getZ()+.5);player.getBukkitEntity().getInventory().setItemInMainHand(new org.bukkit.inventory.ItemStack(Material.AIR));
            var interaction=f.controller.useOnFurniture(f.snapshotState().hitboxes().getFirst(),context);
            check(interaction==net.momirealms.craftengine.core.entity.player.InteractionResult.SUCCESS_AND_CANCEL,"tap proxy interaction failed");
            var afterUse=CraftEngineBlocks.getCustomBlockState(at.getBlock());check(afterUse.get(afterUse.<Boolean>getProperty("open")),"tap proxy did not open native tap");
            f.controller.useOnFurniture(f.snapshotState().hitboxes().getFirst(),context);
            afterUse=CraftEngineBlocks.getCustomBlockState(at.getBlock());check(!afterUse.get(afterUse.<Boolean>getProperty("open")),"tap proxy did not close native tap");
            cancel=true;
            new net.momirealms.craftengine.bukkit.api.event.FurnitureBreakEvent(player.getBukkitEntity(),f).callEvent();
            cancel=false;check(f.isValid()&&CraftEngineBlocks.isCustomBlock(at.getBlock()),"cancelled native break removed tap");
            new net.momirealms.craftengine.bukkit.api.event.FurnitureBreakEvent(player.getBukkitEntity(),f).callEvent();
            check(!f.isValid(),"hidden collision survived root removal");verified++;
        }
        getLogger().info("HIDDEN_TAP_PASS views="+verified+" geometry=true invisible=true cleanup=true");
        return ()->{};
    }
    private Runnable verifyDedicatedHeads(net.kaleidoscope.lib.api.nativebridge.GameplayNativeBridge bridge){
        var target=new net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer(net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine.instance(),null){
            @Override public void sendPacket(Object packet,boolean immediate){packets.add((Packet<?>)packet);}
            @Override public void sendPackets(List<Object> values,boolean immediate){values.forEach(value->packets.add((Packet<?>)value));}
        };target.setPlayer(player.getBukkitEntity());
        var checks=new ArrayList<Runnable>();var stateUpdates=new ArrayList<Packet<?>>();
        for(var at:hiddenTaps){
            var entity=BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(new net.momirealms.craftengine.core.world.BlockPos(at.getBlockX(),at.getBlockY(),at.getBlockZ()),false);
            check(entity!=null&&entity.renderer!=null,"dedicated head renderer absent");packets.clear();entity.renderer.show(target);
            var flat=new ArrayList<Packet<?>>();for(var packet:packets)flatten(packet,flat);
            var statePacket=flat.stream().filter(p->p instanceof net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket).map(p->(net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket)p).findFirst().orElseThrow();
            check(statePacket.getBlockState().getBlock()==net.minecraft.world.level.block.Blocks.PLAYER_WALL_HEAD,"not a dedicated player head");
            var data=flat.stream().filter(p->p instanceof net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket).map(p->(net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket)p).findFirst().orElseThrow();
            var tag=data.getTag();check(tag!=null,"head profile absent");
            var skull=new net.minecraft.world.level.block.entity.SkullBlockEntity(statePacket.getPos(),statePacket.getBlockState());
            skull.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,((CraftWorld)world).getHandle().registryAccess(),tag));
            var profile=skull.getOwnerProfile();check(profile!=null,"client cannot decode head profile");
            check(profile.partialProfile().id().equals(UUID.fromString("b74f1e6a-7fc1-4dac-a1e0-45133c340a92")),"carrier must use a private UUID");
            check(profile.skinPatch().body().orElseThrow().texturePath().toString().equals("kaleidoscope_tavern:textures/entity/tap_carrier.png"),"head uses a player skin instead of the private texture");
            check(profile.partialProfile().properties().isEmpty(),"must not copy player texture properties");
            long helpers=Arrays.stream(world.getChunkAt(0,0).getEntities()).filter(CraftEngineFurniture::isFurniture).map(CraftEngineFurniture::getLoadedFurnitureByMetaEntity).filter(Objects::nonNull).filter(f->f.id().asString().equals(NS+"tap_collision")&&f.location().getBlock().equals(at.getBlock())).count();
            check(helpers==0,"dedicated head still creates shulker helpers");
            entity.renderer.hide(target);packets.clear();entity.renderer.update(target);check(packets.isEmpty(),"hidden tap still sends head packets");
            entity.renderer.show(target);
            player.setPos(at.getX()+.5,at.getY()+1,at.getZ()+.5);player.getBukkitEntity().getInventory().setItemInMainHand(new org.bukkit.inventory.ItemStack(Material.AIR));
            var state=CraftEngineBlocks.getCustomBlockState(at.getBlock());
            var hit=new net.momirealms.craftengine.core.world.BlockHitResult(new net.momirealms.craftengine.core.world.Vec3d(at.getX()+.5,at.getY()+.5,at.getZ()+.5),net.momirealms.craftengine.core.util.Direction.UP,entity.pos,false);
            var context=new net.momirealms.craftengine.core.world.context.UseOnContext(BukkitAdaptor.adapt(player.getBukkitEntity()),net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND,hit);
            state.behavior().useOnBlock(context,state);
            state=CraftEngineBlocks.getCustomBlockState(at.getBlock());check(state.get(state.<Boolean>getProperty("open")),"dedicated tap did not open");
            state.behavior().useOnBlock(context,state);
            state=CraftEngineBlocks.getCustomBlockState(at.getBlock());check(!state.get(state.<Boolean>getProperty("open")),"dedicated tap did not close");
            var facing=state.get(state.<net.momirealms.craftengine.core.util.Direction>getProperty("facing")).opposite();
            supportTap(at,facing);
            var next=state.with(state.<net.momirealms.craftengine.core.util.Direction>getProperty("facing"),facing);
            check(CraftEngineBlocks.place(at,next,UpdateFlags.UPDATE_CLIENTS,false),"tap facing update failed");entity.setBlockState(next);
            checks.add(()->{
                check(stateUpdates.stream().anyMatch(p->p instanceof net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket update&&update.getPos().equals(statePacket.getPos())&&update.getBlockState().getBlock()==net.minecraft.world.level.block.Blocks.PLAYER_WALL_HEAD&&update.getBlockState().getValue(net.minecraft.world.level.block.WallSkullBlock.FACING).name().equals(facing.name())),"changed tap did not resend its facing at "+at);
                player.setPos(at.getX()+.5,at.getY()+1,at.getZ()+.5);player.setGameMode(GameType.SURVIVAL);
                var level=((CraftWorld)world).getHandle();level.players().add(player);
                try{
                    packets.clear();cancel=true;
                    check(!player.gameMode.destroyBlock(statePacket.getPos()),"cancelled tap break succeeded");
                    check(packets.stream().noneMatch(p->p instanceof net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket),"cancelled tap emitted fragments");
                    cancel=false;packets.clear();
                    check(player.gameMode.destroyBlock(statePacket.getPos()),"tap native break failed");
                    check(packets.stream().filter(p->p instanceof net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket).map(p->(net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket)p).anyMatch(p->p.getParticle() instanceof net.minecraft.core.particles.ItemParticleOption),"tap break has no item fragments");
                }finally{cancel=false;level.players().remove(player);}
                var sent=new ArrayList<>(packets);entity.renderer.update(target);check(packets.equals(sent),"removed tap still sends head packets");
            });
        }
        // Folia's entity RNG is thread-local and intentionally ignores setSeed.
        var samples=new HashSet<Double>();
        for(int i=0;i<64;i++){double value=bridge.randomDouble(player.getBukkitEntity());check(value>=0&&value<1,"invalid entity random sample");samples.add(value);}
        check(samples.size()>1,"entity RNG never changes");packets.clear();
        return ()->{for(var packet:packets)flatten(packet,stateUpdates);checks.forEach(Runnable::run);getLogger().info("DEDICATED_HEAD_PASS count="+hiddenTaps.size()+" private_texture=true helpers=0 state_updates=true cleanup=true random_access=true fragments=true");};
    }
    private static void flatten(Packet<?> packet,List<Packet<?>> out){
        if(packet instanceof net.minecraft.network.protocol.BundlePacket<?> bundle)for(var child:bundle.subPackets())flatten(child,out);else out.add(packet);
    }
    private net.momirealms.craftengine.core.world.context.UseOnContext use(int y){
        var hit=new net.momirealms.craftengine.core.world.BlockHitResult(new net.momirealms.craftengine.core.world.Vec3d(8.5,y+.5,8.5),net.momirealms.craftengine.core.util.Direction.UP,new net.momirealms.craftengine.core.world.BlockPos(8,y,8),false);
        return new net.momirealms.craftengine.core.world.context.UseOnContext(BukkitAdaptor.adapt(player.getBukkitEntity()),net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND,hit);
    }
    private String strain(int y){
        var entity=BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(new net.momirealms.craftengine.core.world.BlockPos(8,y,8),false);
        check(entity!=null,"missing crop entity at "+y);var tag=new CompoundTag();entity.saveCustomData(tag);return tag.getString("grape_strain","");
    }
    private void drinkFacing(boolean verify){
        var maotai=Key.of("kaleidoscope_world_liquor:maotai");
        int total=CraftEngineBlocks.byId(maotai)==null?4:8;
        player.setShiftKeyDown(true);
        try {
            for(int i=0;i<total;i++){
                int y=245+i*2;
                int yaw=i%4*90;
                var key=i<4?Key.of(NS+"honey_wine"):maotai;
                if(!verify){
                    world.getBlockAt(8,y-1,8).setType(Material.STONE,false);
                    player.setPos(8.5+2*Math.sin(Math.toRadians(yaw)),y,8.5-2*Math.cos(Math.toRadians(yaw)));
                    player.setYRot(yaw);
                    var item=Item.byId(key).copyWithCount(1);
                    player.getBukkitEntity().getInventory().setItemInMainHand((org.bukkit.inventory.ItemStack)item.platformItem());
                    check(item.getBehavior().orElseThrow().useOnBlock(use(y-1)).success(),"drink placement "+key+" yaw="+yaw);
                    continue;
                }
                var found=Arrays.stream(world.getChunkAt(0,0).getEntities()).filter(CraftEngineFurniture::isFurniture)
                        .map(CraftEngineFurniture::getLoadedFurnitureByMetaEntity).filter(Objects::nonNull)
                        .filter(f->f.location().getBlock().equals(world.getBlockAt(8,y,8))).toList();
                check(found.size()==1,"drink furniture "+key+" count="+found.size());
                var f=found.getFirst();
                check(Math.abs(Math.IEEEremainder(f.position().yRot()-yaw-180,360))<.01,"drink facing "+key+" player="+yaw+" bottle="+f.position().yRot());
                var boxes=f.colliders().stream().map(c->(net.minecraft.world.entity.Entity)c.handle()).filter(e->e.canBeCollidedWith(player)).map(net.minecraft.world.entity.Entity::getBoundingBox).toList();
                check(!boxes.isEmpty()&&boxes.stream().allMatch(b->b.getXsize()<1&&b.getZsize()<1),"drink collision "+boxes);
            }
        } finally {player.setShiftKeyDown(false);}
        if(verify)getLogger().info("DRINK_FACING_PASS placements="+total);
    }
    private void planting(){
        var level=((CraftWorld)world).getHandle();
        for(Material soil:List.of(Material.DIRT,Material.SNOW_BLOCK,Material.ICE,Material.PACKED_ICE,Material.BLUE_ICE,Material.NETHERRACK,Material.MAGMA_BLOCK,Material.STONE)){
            int y=228;var pos=new net.minecraft.core.BlockPos(8,y,8);
            world.getBlockAt(8,y-1,8).setType(soil,false);world.getBlockAt(8,y+1,8).setType(Material.AIR,false);
            place("grapevine_trellis","NONE",0,y);
            player.setPos(8.5,y+1,8.5);player.setGameMode(GameType.SURVIVAL);
            player.getBukkitEntity().getInventory().setItemInMainHand((org.bukkit.inventory.ItemStack)Item.byId(Key.of(NS+"grapevine")).copyWithCount(2).platformItem());
            var state=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(8,y,8));
            var result=state.behavior().useOnBlock(use(y),state);
            String expected=soil==Material.DIRT?"NORMAL":soil==Material.NETHERRACK||soil==Material.MAGMA_BLOCK?"GOLD":soil==Material.STONE?"NONE":"ICE";
            check(strain(y).equals(expected),"plant "+soil+" expected="+expected+" actual="+strain(y)+" result="+result);
            check(player.getBukkitEntity().getInventory().getItemInMainHand().getAmount()==(expected.equals("NONE")?2:1),"plant consumption "+soil);
            if(!expected.equals("NONE")){
                world.getBlockAt(8,y-1,8).setType(Material.AIR,false);
                var grow=state.behavior().getFirst(net.momirealms.craftengine.core.block.behavior.BonemealableBlock.class);
                for(int i=0;i<5;i++)grow.performBonemeal(null,new Object[]{level,level.getRandom(),pos,state.customBlockState().minecraftState()});
                check(strain(y-1).equals(expected),"fruit changed strain "+soil);
                CraftEngineBlocks.remove(world.getBlockAt(8,y-1,8),null,false,false,false);
                place("grapevine_trellis","NONE",0,y+1);
                grow.performBonemeal(null,new Object[]{level,level.getRandom(),pos,state.customBlockState().minecraftState()});
                check(strain(y+1).equals(expected),"upward growth changed strain "+soil);
                CraftEngineBlocks.remove(world.getBlockAt(8,y+1,8),null,false,false,false);
            }
            CraftEngineBlocks.remove(world.getBlockAt(8,y,8),null,false,false,false);
            getLogger().info("PLANTING_PASS soil="+soil+" strain="+expected);
        }
    }
    private void shearSupport(){
        place("grapevine_trellis","NORMAL",3,225);place("grape_crop","NORMAL",5,224);
        var state=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(8,225,8));
        player.setPos(8.5,226,8.5);player.setGameMode(GameType.SURVIVAL);
        player.getBukkitEntity().getInventory().setItemInMainHand(new org.bukkit.inventory.ItemStack(Material.SHEARS));
        var cePlayer=BukkitAdaptor.adapt(player.getBukkitEntity());
        var hit=new net.momirealms.craftengine.core.world.BlockHitResult(new net.momirealms.craftengine.core.world.Vec3d(8.5,225.5,8.5),net.momirealms.craftengine.core.util.Direction.UP,new net.momirealms.craftengine.core.world.BlockPos(8,225,8),false);
        var use=new net.momirealms.craftengine.core.world.context.UseOnContext(cePlayer,net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND,hit);
        var result=state.behavior().useOnBlock(use,state);
        getLogger().info("SHEAR_DEBUG result="+result+" cePlayer="+cePlayer+" item="+use.getItem().vanillaId()+" owner="+Bukkit.isOwnedByCurrentRegion(player.getBukkitEntity())+" world="+player.getBukkitEntity().getWorld().getName());
        var entity=BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(new net.momirealms.craftengine.core.world.BlockPos(8,225,8),false);
        var tag=new CompoundTag();entity.saveCustomData(tag);check(tag.getString("grape_strain","").equals("NONE"),"shear did not prune");
        check(world.getBlockAt(8,224,8).isEmpty(),"pruned trellis left floating grapes");
        CraftEngineBlocks.remove(world.getBlockAt(8,225,8),null,false,false,false);
        getLogger().info("SUPPORT_PRUNING_PASS");
    }
    private void sounds(){
        var cePlayer=new net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer(net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine.instance(),null){
            @Override public void sendPacket(Object packet,boolean immediate){packets.add((Packet<?>)packet);}
        };
        cePlayer.setPlayer(player.getBukkitEntity());int count=0;
        for(String name:List.of("grapevine_trellis","grape_crop","wild_grapevine","empty_bottle","barrel","shaker","tap")){
            var state=CraftEngineBlocks.byId(Key.of(NS+name)).defaultState();var s=state.settings().sounds();
            for(var sound:List.of(s.breakSound(),s.hitSound(),s.placeSound(),s.stepSound(),s.fallSound())){
                packets.clear();cePlayer.playSound(new WorldPosition(BukkitAdaptor.adapt(world),8,225,8,0,0),sound,net.momirealms.craftengine.core.sound.SoundSource.BLOCK);
                check(packets.size()==1&&packets.getFirst() instanceof net.minecraft.network.protocol.game.ClientboundSoundPacket,"no sound packet "+name);
                var packet=(net.minecraft.network.protocol.game.ClientboundSoundPacket)packets.getFirst();
                check(!packet.getSound().value().location().toString().contains("empty"),"silent "+name);count++;
            }
        }
        getLogger().info("SOUND_PACKET_PASS count="+count);
    }
    private void advancements(){
        var owner=getServer().getPluginManager().getPlugin("KaleidoscopeLib");
        var api=com.fren_gor.ultimateAdvancementAPI.UltimateAdvancementAPI.getInstance(owner);
        var tab=api.getAdvancementTab("kaleidoscope_tavern");check(tab!=null,"tavern criteria were removed");
        int hidden=0;
        for(var node:tab.getAdvancements())if(node instanceof com.fren_gor.ultimateAdvancementAPI.advancement.BaseAdvancement){
            check(!node.isVisible((com.fren_gor.ultimateAdvancementAPI.database.TeamProgression)null),"recipe became visible "+node.getKey());hidden++;
        }
        check(hidden==114,"recipe criteria count "+hidden);check(!tab.isShownTo(player.getBukkitEntity()),"hidden recipe tab was shown");
        getLogger().info("ADVANCEMENT_PASS hidden_recipes="+hidden);
    }
    private void emptyBottleCollision(){
        var level=((CraftWorld)world).getHandle();var pos=new net.minecraft.core.BlockPos(8,231,8);
        for(boolean wet:List.of(false,true)){
            var state=CraftEngineBlocks.byId(Key.of(NS+"empty_bottle")).defaultState();state=state.with(state.<Boolean>getProperty("waterlogged"),wet);
            var at=new Location(world,8,231,8);CraftEngineBlocks.remove(at.getBlock(),null,false,false,false);
            check(CraftEngineBlocks.place(at,state,UpdateFlags.UPDATE_CLIENTS,false),"empty bottle placement");
            var actual=level.getBlockState(pos).getCollisionShape(level,pos);
            check(actual.isEmpty(),"drink anchor must not block the entire cell: "+actual.toAabbs());
            check(level.getBlockState(pos).getShape(level,pos).isEmpty(),"drink anchor still selectable as a full cube");
            int wire=net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager.instance().remapBlockState(state.customBlockState().registryId(),false);
            var light=((org.bukkit.craftbukkit.block.data.CraftBlockData)Bukkit.createBlockData("minecraft:light[level=0,waterlogged="+wet+"]")).getState();
            check(wire==net.minecraft.world.level.block.Block.getId(light),"drink carrier must be light wet="+wet);
            CraftEngineBlocks.remove(at.getBlock(),null,false,false,false);
        }
        getLogger().info("EMPTY_BOTTLE_COLLISION_PASS dry_and_waterlogged=true");
    }
    private void tapCollision(){
        var level=((CraftWorld)world).getHandle();var pos=new net.minecraft.core.BlockPos(8,233,8);int count=0;
        for(var face:List.of(net.momirealms.craftengine.core.util.Direction.NORTH,net.momirealms.craftengine.core.util.Direction.EAST,net.momirealms.craftengine.core.util.Direction.SOUTH,net.momirealms.craftengine.core.util.Direction.WEST))
            for(boolean open:List.of(false,true))for(boolean wet:List.of(false,true))for(boolean triggered:List.of(false,true)){
                var state=CraftEngineBlocks.byId(Key.of(NS+"tap")).defaultState();
                state=state.with(state.<net.momirealms.craftengine.core.util.Direction>getProperty("facing"),face).with(state.<Boolean>getProperty("open"),open).with(state.<Boolean>getProperty("waterlogged"),wet).with(state.<Boolean>getProperty("triggered"),triggered);
                var at=new Location(world,8,233,8);CraftEngineBlocks.remove(at.getBlock(),null,false,false,false);
                supportTap(at,face);
                check(CraftEngineBlocks.place(at,state,UpdateFlags.UPDATE_CLIENTS,false),"tap placement");
                var vanilla=((org.bukkit.craftbukkit.block.data.CraftBlockData)Bukkit.createBlockData("minecraft:player_wall_head[facing="+face.name().toLowerCase(Locale.ROOT)+"]")).getState();
                check(level.getBlockState(pos).getCollisionShape(level,pos).toAabbs().equals(vanilla.getCollisionShape(level,pos).toAabbs()),"tap head collision "+face);
                int wire=net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager.instance().remapBlockState(state.customBlockState().registryId(),false);
                check(wire==net.minecraft.world.level.block.Block.getId(vanilla),"CE chunk/block wire carrier differs from player-head collision");
                var cracks=state.settings().destroyStageDisplay();check(cracks!=null&&cracks.items.size()==10,"tap cracks are not configured");
                check(cracks.yaw==switch(face){case NORTH->180;case EAST->270;case SOUTH->0;case WEST->90;default->throw new AssertionError();},"tap crack facing differs from model");
                for(var item:cracks.items)check(Item.byId(item)!=null,"missing tap crack stage "+item);
                if(!wet&&!triggered){
                    var overlay=new net.momirealms.craftengine.bukkit.block.entity.renderer.display.BukkitDestroyStageDisplayEntity(cracks,123456,new net.momirealms.craftengine.core.world.BlockPos(8,233,8));
                    var sent=new ArrayList<Object>();overlay.ensureSpawned(BukkitAdaptor.adapt(player.getBukkitEntity()),0,sent::add);
                    check(sent.size()==2&&sent.getFirst() instanceof net.minecraft.network.protocol.game.ClientboundAddEntityPacket,"crack display spawn missing");
                    sent.clear();overlay.ensureSpawned(BukkitAdaptor.adapt(player.getBukkitEntity()),9,sent::add);
                    check(sent.size()==1&&sent.getFirst() instanceof net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket,"crack progress update missing");
                    check(overlay.removePacket() instanceof net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket,"crack cleanup missing");
                }
                CraftEngineBlocks.remove(at.getBlock(),null,false,false,false);count++;
            }
        getLogger().info("TAP_HEAD_COLLISION_PASS variants="+count);
    }
    private void tapPlacement(){
        var state=CraftEngineBlocks.byId(Key.of(NS+"tap")).defaultState();
        var ceWorld=BukkitAdaptor.adapt(world);var support=new net.momirealms.craftengine.core.world.BlockPos(8,240,8);
        world.getBlockAt(8,240,8).setType(Material.STONE,false);
        for(var face:net.momirealms.craftengine.core.util.Direction.values()){
            var target=support.relative(face);world.getBlockAt(target.x(),target.y(),target.z()).setType(Material.AIR,false);
            var hit=new net.momirealms.craftengine.core.world.BlockHitResult(new net.momirealms.craftengine.core.world.Vec3d(8.5,240.5,8.5),face,support,false);
            var context=new net.momirealms.craftengine.core.world.context.BlockPlaceContext(ceWorld,BukkitAdaptor.adapt(player.getBukkitEntity()),net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND,Item.byId(Key.of(NS+"tap")),hit);
            var result=state.behavior().updateStateForPlacement(context,state);
            var expected=face.axis().isVertical()?context.getHorizontalDirection().opposite():face;
            check(result!=null&&result.get(result.<net.momirealms.craftengine.core.util.Direction>getProperty("facing"))==expected,"tap placement differs from mod "+face);
        }
        world.getBlockAt(8,240,8).setType(Material.AIR,false);
        var hit=new net.momirealms.craftengine.core.world.BlockHitResult(new net.momirealms.craftengine.core.world.Vec3d(8.5,240.5,8.5),net.momirealms.craftengine.core.util.Direction.NORTH,support,false);
        var context=new net.momirealms.craftengine.core.world.context.BlockPlaceContext(ceWorld,BukkitAdaptor.adapt(player.getBukkitEntity()),net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND,Item.byId(Key.of(NS+"tap")),hit);
        check(state.behavior().updateStateForPlacement(context,state)!=null,"tap incorrectly requires a solid wall");
        var at=new Location(world,8,240,8);supportTap(at,net.momirealms.craftengine.core.util.Direction.NORTH);
        check(CraftEngineBlocks.place(at,state,UpdateFlags.UPDATE_CLIENTS,false),"wall removal test placement failed");
        world.getBlockAt(8,240,9).setType(Material.AIR,true);
        check(CraftEngineBlocks.isCustomBlock(at.getBlock()),"tap must survive wall removal like the mod");
        CraftEngineBlocks.remove(at.getBlock(),null,false,false,false);
        int placements=0;
        player.setPos(2.5,242,2.5);
        for(String source:List.of("minecraft:cauldron","minecraft:water_cauldron[level=1]","minecraft:lava_cauldron"))for(var face:net.momirealms.craftengine.core.util.Direction.values()){
            world.getBlockAt(8,240,8).setBlockData(Bukkit.createBlockData(source),false);
            var target=support.relative(face);CraftEngineBlocks.remove(world.getBlockAt(target.x(),target.y(),target.z()),null,false,false,false);world.getBlockAt(target.x(),target.y(),target.z()).setType(Material.AIR,false);
            var item=Item.byId(Key.of(NS+"tap")).copyWithCount(1);player.getBukkitEntity().getInventory().setItemInMainHand((org.bukkit.inventory.ItemStack)item.platformItem());
            var click=new net.momirealms.craftengine.core.world.BlockHitResult(new net.momirealms.craftengine.core.world.Vec3d(8.5+face.stepX()*.5,240.5+face.stepY()*.5,8.5+face.stepZ()*.5),face,support,false);
            var use=new net.momirealms.craftengine.core.world.context.UseOnContext(BukkitAdaptor.adapt(player.getBukkitEntity()),net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND,click);
            item.getBehavior().orElseThrow().useOnBlock(use);
            var placed=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(target.x(),target.y(),target.z()));
            check(placed!=null&&placed.owner().value().id().asString().equals(NS+"tap"),"CE item could not place on cauldron "+source+" face="+face);
            CraftEngineBlocks.remove(world.getBlockAt(target.x(),target.y(),target.z()),null,false,false,false);placements++;
        }
        player.getBukkitEntity().getInventory().setItemInMainHand(new org.bukkit.inventory.ItemStack(Material.AIR));
        getLogger().info("TAP_MOD_PLACEMENT_PASS faces=6 cauldron_item_placements="+placements+" solid_support_required=false");
    }
    private enum ShakerPlacement { BUKKIT_CANCEL, CE_CANCEL, ACCEPT }
    private ShakerPlacement shakerPlacement;
    private boolean reachedPlaceEvent;
    private int bottleDrops, shakerDrops;
    private boolean countingReturns;

    @EventHandler(priority=EventPriority.HIGH)
    public void cancelBukkitPlacement(BlockPlaceEvent event) {
        if (shakerPlacement == ShakerPlacement.BUKKIT_CANCEL && event.getPlayer() == player.getBukkitEntity()) {
            reachedPlaceEvent = true;
            event.setCancelled(true);
        }
    }

    @EventHandler(priority=EventPriority.HIGH)
    public void cancelCEPlacement(net.momirealms.craftengine.bukkit.api.event.CustomBlockPlaceEvent event) {
        if (shakerPlacement == ShakerPlacement.CE_CANCEL && event.player() == player.getBukkitEntity()) {
            reachedPlaceEvent = true;
            event.setCancelled(true);
        }
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void countReturns(org.bukkit.event.entity.ItemSpawnEvent event) {
        if (!countingReturns || event.getLocation().getWorld() != world
                || event.getLocation().getBlockX() >> 4 != 0 || event.getLocation().getBlockZ() >> 4 != 0) return;
        var stack=event.getEntity().getItemStack();
        String key=net.momirealms.craftengine.bukkit.item.BukkitItemManager.instance().wrap(stack).id().asString();
        if (key.equals(NS+"empty_bottle")) bottleDrops+=stack.getAmount();
        if (key.equals(NS+"shaker")) shakerDrops+=stack.getAmount();
    }

    private void shakerUseStates(org.bukkit.inventory.ItemStack cup) {
        try {
            var listener=Arrays.stream(org.bukkit.event.player.PlayerInteractEvent.getHandlerList().getRegisteredListeners())
                    .map(r->r.getListener().getClass()).filter(c->c.getSimpleName().equals("ShakerListener")).findFirst().orElseThrow();
            var data=listener.getClassLoader().loadClass(listener.getPackageName()+".ShakerData");
            var write=Arrays.stream(data.getMethods()).filter(m->m.getName().equals("write")).findFirst().orElseThrow();
            var repair=data.getMethod("repairUse",org.bukkit.inventory.ItemStack.class,int.class);
            var update=data.getDeclaredMethod("updateUse",org.bukkit.inventory.ItemStack.class,boolean.class);
            update.setAccessible(true);
            var ingredient=new org.bukkit.inventory.ItemStack(Material.APPLE);
            for(int count:new int[]{0,1,2,3,4,0}){
                if(count==4) write.invoke(null,cup,java.util.Collections.nCopies(3,ingredient),ingredient,null,3);
                else write.invoke(null,cup,java.util.Collections.nCopies(Math.min(3,count),ingredient),null,null,3);
                repair.invoke(null,cup,3);
                var nativeCup=org.bukkit.craftbukkit.inventory.CraftItemStack.asNMSCopy(cup);
                check(nativeCup.has(net.minecraft.core.component.DataComponents.CONSUMABLE)==(count==3),"shaker use state "+count);
            }
            getLogger().info("SHAKER_USE_PASS empty partial ready result cleared");
        } catch (ReflectiveOperationException failure) {throw new AssertionError(failure);}
    }
    private void drinkReturns(){
        bottleDrops=shakerDrops=0;
        countingReturns=true;
        var actor=world.spawn(new Location(world,5.5,236,5.5),org.bukkit.entity.Villager.class,
                entity->{entity.setAI(false);entity.setSilent(true);});
        try {
            var living=((org.bukkit.craftbukkit.entity.CraftLivingEntity)actor).getHandle();
            var original=(org.bukkit.inventory.ItemStack)Item.byId(Key.of(NS+"honey_wine")).copyWithCount(2).platformItem();
            actor.getEquipment().setItemInMainHand(original);
            var stack=living.getMainHandItem();
            check(stack.has(net.minecraft.core.component.DataComponents.USE_REMAINDER),"wine has no remainder");
            for(int i=0;i<2;i++){
                var result=stack.finishUsingItem(living.level(),living);
                check(result==stack && living.getMainHandItem()==stack && stack.getCount()==2,"NPC drink was debited");
            }
            // A direct consumption outside finishUsingItem still consumes an item.
            stack.consume(1,living);
            check(stack.getCount()==1,"standalone NPC consumption was suppressed");
            getLogger().info("NPC_DRINK_RESULT kept=2 emptyBottles="+bottleDrops+" directDebit=true");
        } finally {
            actor.remove();
            countingReturns=false;
        }
        var support=world.getBlockAt(8,235,8);
        var target=world.getBlockAt(8,236,8);
        var inventory=player.getBukkitEntity().getInventory();
        player.setPos(10.5,236,8.5);
        player.setGameMode(GameType.SURVIVAL);
        support.setType(Material.STONE,false);
        countingReturns=true;
        int cancelledDrops=0;
        try {
            for(ShakerPlacement mode:ShakerPlacement.values()){
                shakerPlacement=mode;
                reachedPlaceEvent=false;
                int before=shakerDrops;
                var item=Item.byId(Key.of(NS+"shaker")).copyWithCount(1);
                inventory.setItemInMainHand((org.bukkit.inventory.ItemStack)item.platformItem());
                var original=inventory.getItemInMainHand().clone();
                if(mode==ShakerPlacement.ACCEPT)shakerUseStates(original.clone());
                var result=item.getBehavior().orElseThrow().useOnBlock(use(235));
                if(mode!=ShakerPlacement.ACCEPT){
                    check(reachedPlaceEvent && !result.success() && target.isEmpty(),"shaker cancellation "+mode+" "+result);
                    check(inventory.getItemInMainHand().equals(original),"cancelled placement consumed shaker "+mode);
                    cancelledDrops+=shakerDrops-before;
                }else{
                    check(result.success() && CraftEngineBlocks.isCustomBlock(target),"could not place shaker "+result);
                    check(inventory.getItemInMainHand().isEmpty(),"shaker placement didn't debit");
                    CraftEngineBlocks.remove(target,null,false,false,false);
                    check(shakerDrops==before+1,"expected one return on normal removal, got "+(shakerDrops-before));
                }
                getLogger().info("SHAKER_RESULT mode="+mode+" drops="+(shakerDrops-before));
            }
        } finally {
            countingReturns=false;
            shakerPlacement=null;
            support.setType(Material.AIR,false);
        }
        check(bottleDrops==0 && cancelledDrops==0,"extra delivery: emptyBottles="+bottleDrops+" cancelledShakers="+cancelledDrops);
        getLogger().info("DRINK_RETURNS_PASS npc=2 emptyBottles=0 directDebit=true cancelBukkit=true cancelCE=true remove=1");
    }
    private void sofaCollision(){
        int count=0;
        for(String variant:List.of("ground","single","left","right","middle","left_corner","right_corner"))for(int yaw:List.of(0,90,180,270)){
            var key=Key.of(NS+"white_sofa");var data=FurniturePersistentData.ofVariant(variant);data.setItem(Item.byId(key));
            var furniture=CraftEngineFurniture.place(new Location(world,4.5,235,4.5,yaw,0),CraftEngineFurniture.byId(key),data,false);
            check(furniture!=null,"sofa placement");
            try{
                var boxes=furniture.colliders().stream().map(c->(net.minecraft.world.entity.Entity)c.handle()).filter(e->e.canBeCollidedWith(player)).map(net.minecraft.world.entity.Entity::getBoundingBox).toList();
                check(!boxes.isEmpty(),"sofa collision missing");
                double angle=Math.toRadians(180-yaw),cos=Math.cos(angle),sin=Math.sin(angle);
                for(int ix=-17;ix<17;ix++)for(int iz=-17;iz<17;iz++)for(int iy=0;iy<38;iy++){
                    double dx=(ix+.5)/32,dz=(iz+.5)/32,y=(iy+.5)/32;
                    double x=cos*dx-sin*dz,z=sin*dx+cos*dz;
                    boolean expected=Math.abs(x)<.5&&Math.abs(z)<.5&&(y<.5||y<1.125&&(z>.1875||variant.equals("left_corner")&&x>.1875||variant.equals("right_corner")&&x<-.1875));
                    boolean actual=boxes.stream().anyMatch(b->b.contains(4.5+dx,235+y,4.5+dz));
                    check(expected==actual,"sofa collider/model mismatch variant="+variant+" yaw="+yaw+" local="+x+","+y+","+z+" boxes="+boxes);
                }
                count++;
            }finally{furniture.destroy();}
        }
        getLogger().info("SOFA_COLLISION_PASS variants_and_yaws="+count);
    }
    @Override public void onEnable(){getCommand("tavernsyncprobe").setExecutor(this);getServer().getPluginManager().registerEvents(this,this);}
    @EventHandler(priority=EventPriority.HIGH) public void breaking(BlockBreakEvent event){
        if(player!=null&&event.getPlayer().getUniqueId().equals(player.getUUID())){breaks++;if(cancel)event.setCancelled(true);if(noDrops)event.setDropItems(false);}
    }
    @EventHandler public void dropped(BlockDropItemEvent event){
        if(player!=null&&event.getPlayer().getUniqueId().equals(player.getUUID()))for(var item:event.getItems()){
            var ce=net.momirealms.craftengine.bukkit.item.BukkitItemManager.instance().wrap(item.getItemStack());
            brokenDrops.add(ce.id().asString()+"="+item.getItemStack().getAmount());
        }
    }
    @Override public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args){
        world=Bukkit.getWorlds().getFirst();
        world.getChunkAtAsync(0,0).thenAccept(c->Bukkit.getRegionScheduler().execute(this,world,0,0,()->{
            world.addPluginChunkTicket(0,0,this);
            Bukkit.getRegionScheduler().runDelayed(this,world,0,0,t->{try{run();}catch(Throwable error){getLogger().log(java.util.logging.Level.SEVERE,"TAVERN_SYNC_FAIL",error);}},30);
        }));return true;
    }
    private void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private net.momirealms.craftengine.core.block.entity.BlockEntity place(String name,String strain,int age,int y){
        var location=new Location(world,8,y,8);var state=CraftEngineBlocks.byId(Key.of(NS+name)).defaultState();
        if(CraftEngineBlocks.isCustomBlock(location.getBlock()))CraftEngineBlocks.remove(location.getBlock(),null,false,false,false);
        else location.getBlock().setType(Material.AIR,false);
        check(CraftEngineBlocks.place(location,state,UpdateFlags.UPDATE_CLIENTS,false),"place "+name);
        var storage=BukkitAdaptor.adapt(world).storageWorld();var pos=new net.momirealms.craftengine.core.world.BlockPos(8,y,8);
        storage.setBlockStateAtIfLoaded(pos,state);var entity=storage.getBlockEntityAtIfLoaded(pos,true);
        if(entity!=null){var data=new CompoundTag();data.putString("grape_strain",strain);data.putInt("grape_age",age);entity.loadCustomData(data);}
        return entity;
    }
    private void destroy(String strain,int age,boolean trellis,boolean creative,boolean prevent,boolean skipDrops){
        int y=223;
        if(!trellis)place("grapevine_trellis",strain,3,y+1);
        var entity=place(trellis?"grapevine_trellis":"grape_crop",strain,age,y);check(entity!=null,"entity absent");
        var state=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(8,y,8));
        // Preview must not consume the subsequent real break's loot.
        var context=ContextHolder.builder(DirectContextParameters.CUSTOM_BLOCK_STATE,state,DirectContextParameters.POSITION,new WorldPosition(BukkitAdaptor.adapt(world),8,y,8,0,0)).build();
        state.getDrops(context,BukkitAdaptor.adapt(world),null);
        player.setPos(8.5,y+1,8.5);player.setGameMode(creative?GameType.CREATIVE:GameType.SURVIVAL);
        cancel=prevent;noDrops=skipDrops;brokenDrops.clear();packets.clear();int before=breaks;
        boolean result=player.gameMode.destroyBlock(new net.minecraft.core.BlockPos(8,y,8));
        cancel=false;noDrops=false;
        check(breaks==before+1,"native break event missing");
        if(prevent){check(!result&&CraftEngineBlocks.isCustomBlock(world.getBlockAt(8,y,8)),"cancel removed block");}
        else {
            check(result&&!CraftEngineBlocks.isCustomBlock(world.getBlockAt(8,y,8)),"native removal failed");
            check(BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(new net.momirealms.craftengine.core.world.BlockPos(8,y,8),false)==null,"entity still alive");
            if(creative||skipDrops||(!trellis&&age<5))check(brokenDrops.isEmpty(),"unexpected drops "+brokenDrops);
            else if(trellis){check(brokenDrops.contains(NS+"trellis=1"),"lost trellis "+brokenDrops);check(brokenDrops.contains(NS+"grapevine=1")==!strain.equals("NONE"),"wrong vine "+brokenDrops);}
            else {String fruit=strain.equals("ICE")?"ice_grape":strain.equals("GOLD")?"gold_grape":"grape";check(brokenDrops.stream().anyMatch(s->s.startsWith(NS+fruit+"=")),"lost fruit "+brokenDrops);}
        }
        getLogger().info("NATIVE_BREAK_PASS strain="+strain+" age="+age+" trellis="+trellis+" creative="+creative+" cancel="+prevent+" noDrops="+skipDrops+" drops="+brokenDrops+" packets="+packets.stream().map(p->p.getClass().getSimpleName()).toList());
        if(prevent)CraftEngineBlocks.remove(world.getBlockAt(8,y,8),null,false,false,false);
        if(!trellis)CraftEngineBlocks.remove(world.getBlockAt(8,y+1,8),null,false,false,false);
    }
    private void run(){
        var level=((CraftWorld)world).getHandle();var profile=new GameProfile(UUID.randomUUID(),"TavernSyncProbe");
        player=new ServerPlayer(level.getServer(),level,profile,ClientInformation.createDefault());
        var connection=new Connection(PacketFlow.SERVERBOUND){
            @Override public void send(Packet<?> p){packets.add(p);}
            @Override public void send(Packet<?> p,io.netty.channel.ChannelFutureListener l){packets.add(p);}
            @Override public void send(Packet<?> p,io.netty.channel.ChannelFutureListener l,boolean flush){packets.add(p);}
        };
        connection.channel=new EmbeddedChannel();
        player.connection=new ServerGamePacketListenerImpl(level.getServer(),connection,player,CommonListenerCookie.createInitial(profile,false));
        player.setPos(8.5,225,8.5);
        net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager.instance().addFakePlayer(player.getBukkitEntity());
        var regionData=io.papermc.paper.threadedregions.TickRegionScheduler.getCurrentRegionizedWorldData();regionData.addEntity(player);
        for(String strain:List.of("NONE","NORMAL","ICE","GOLD"))destroy(strain,3,true,false,false,false);
        for(String strain:List.of("NORMAL","ICE","GOLD")){destroy(strain,5,false,false,false,false);destroy(strain,4,false,false,false,false);}
        destroy("NORMAL",3,true,true,false,false);destroy("GOLD",3,true,false,true,false);destroy("ICE",3,true,false,false,true);
        shearSupport();planting();sounds();advancements();emptyBottleCollision();tapCollision();tapPlacement();sofaCollision();drinkReturns();
        int paintings=0;
        for(String name:List.of("bfxm","bmt","ch","cha","chen","dream","qxxy","rabbit"))for(String variant:List.of("ground","wall","ceiling")){
            var key=Key.of(NS+name+"_painting");var item=Item.byId(key);check(item!=null,"missing painting item "+key);
            var definition=CraftEngineFurniture.byId(key);check(definition!=null,"missing painting furniture "+key);
            var data=FurniturePersistentData.ofVariant(variant);data.setItem(item);
            var furniture=CraftEngineFurniture.place(new Location(world,4.5,225,4.5),definition,data,false);
            check(furniture!=null,"painting placement "+key+" "+variant);furniture.destroy();paintings++;
        }
        getLogger().info("PAINTING_PASS placements="+paintings);
        final int paintingCount=paintings;
        seedHiddenTaps();
        drinkFacing(false);
        regionData.removeEntity(player);
        Bukkit.getRegionScheduler().runDelayed(this,world,0,0,t->{try{
            regionData.addEntity(player);
            drinkFacing(true);
            var checkHiddenTaps=verifyHiddenTaps();
            regionData.removeEntity(player);
            Bukkit.getRegionScheduler().runDelayed(this,world,0,0,finish->{try{
            regionData.addEntity(player);checkHiddenTaps.run();regionData.removeEntity(player);
            var state=CraftEngineBlocks.byId(Key.of(NS+"grapevine_trellis")).defaultState();
            var context=ContextHolder.builder(DirectContextParameters.CUSTOM_BLOCK_STATE,state,DirectContextParameters.POSITION,new WorldPosition(BukkitAdaptor.adapt(world),8,223,8,0,0)).build();
            check(state.getDrops(context,BukkitAdaptor.adapt(world),null).isEmpty(),"stale drop retained");
            net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager.instance().removeFakePlayer(player.getBukkitEntity());
            connection.channel.close();getLogger().info("TAVERN_SYNC_PASS breaks="+breaks+" paintings="+paintingCount);
            }catch(Throwable error){getLogger().log(java.util.logging.Level.SEVERE,"TAVERN_SYNC_FAIL",error);}},2);
        }catch(Throwable error){getLogger().log(java.util.logging.Level.SEVERE,"TAVERN_SYNC_FAIL",error);}},3);
    }
}
