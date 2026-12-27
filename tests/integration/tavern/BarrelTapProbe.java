import java.util.*;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.momirealms.craftengine.bukkit.api.*;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.plugin.java.JavaPlugin;
import net.kaleidoscope.lib.api.client.StationPreview;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;

public class BarrelTapProbe extends JavaPlugin implements CommandExecutor, org.bukkit.event.Listener {
    private World world;private ServerPlayer player;private int tests;private Connection connection;
    private Boolean restoreDrops;
    private boolean noDrops;
    private final List<String> actionBars=new ArrayList<>();
    private final List<net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket> particles=new ArrayList<>();
    private static final String NS="kaleidoscope_tavern:";
    @Override public void onEnable(){getCommand("barreltapprobe").setExecutor(this);Bukkit.getPluginManager().registerEvents(this,this);}
    @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.HIGHEST,ignoreCancelled=true)
    public void breakEvent(org.bukkit.event.block.BlockBreakEvent event){if(noDrops)event.setDropItems(false);}
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private Item item(String name,int count){return Item.byId(Key.of(NS+name)).copyWithCount(count);}
    private net.momirealms.craftengine.core.block.entity.BlockEntity at(BlockPos pos){return BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(pos,true);}
    private ImmutableBlockState state(BlockPos pos){return CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()));}
    private net.momirealms.craftengine.core.block.entity.BlockEntity place(BlockPos pos,ImmutableBlockState state){
        CraftEngineBlocks.remove(world.getBlockAt(pos.x(),pos.y(),pos.z()),null,false,false,false);
        check(CraftEngineBlocks.place(new Location(world,pos.x(),pos.y(),pos.z()),state,UpdateFlags.UPDATE_CLIENTS,false),"place "+pos);
        var storage=BukkitAdaptor.adapt(world).storageWorld();storage.setBlockStateAtIfLoaded(pos,state);return storage.getBlockEntityAtIfLoaded(pos,true);
    }
    private void use(BlockPos pos){
        use(pos,new org.bukkit.inventory.ItemStack(Material.AIR));
    }
    private void use(BlockPos pos,org.bukkit.inventory.ItemStack held){
        player.setPos(pos.x()+.5,pos.y()+1,pos.z()+.5);player.getBukkitEntity().getInventory().setItemInMainHand(held);
        var hit=new net.momirealms.craftengine.core.world.BlockHitResult(new net.momirealms.craftengine.core.world.Vec3d(pos.x()+.5,pos.y()+.5,pos.z()+.5),Direction.UP,pos,false);
        var context=new net.momirealms.craftengine.core.world.context.UseOnContext(BukkitAdaptor.adapt(player.getBukkitEntity()),net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND,hit);
        var state=state(pos);state.behavior().useOnBlock(context,state);
    }
    private int output(BlockPos root){var tag=new CompoundTag();at(root).saveCustomData(tag);var data=tag.getCompound("kaleidoscope_tavern:workstation");return data.getInt("output_count")==0?0:org.bukkit.inventory.ItemStack.deserializeBytes(Base64.getDecoder().decode(data.getString("output0"))).getAmount();}
    private void cycle(BlockPos tap){var state=state(tap);state.behavior().tick(BlockStateUtils.getBlockOwner(state.customBlockState().minecraftState()),new Object[]{state.customBlockState().minecraftState(),((CraftWorld)world).getHandle(),LocationUtils.toBlockPos(tap),((CraftWorld)world).getHandle().getRandom()});}
    private void later(long delay,Runnable check){Bukkit.getRegionScheduler().runDelayed(this,world,0,0,t->{var region=io.papermc.paper.threadedregions.TickRegionScheduler.getCurrentRegionizedWorldData();region.addEntity(player);try{check.run();}catch(Throwable error){getLogger().log(java.util.logging.Level.SEVERE,"BARREL_TAP_FAIL",error);finish();}finally{region.removeEntity(player);}},delay);}
    private void finish(){((CraftWorld)world).getHandle().players().remove(player);if(restoreDrops!=null){boolean value=restoreDrops;restoreDrops=null;Bukkit.getGlobalRegionScheduler().execute(this,()->world.setGameRule(GameRule.DO_TILE_DROPS,value));}net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager.instance().removeFakePlayer(player.getBukkitEntity());connection.channel.close();}
    private void wine(BlockPos bottle){wine(bottle,3);}
    private void wine(BlockPos bottle,int quality){check(state(bottle)!=null&&state(bottle).owner().value().id().asString().equals(NS+"wine"),"wine bottle missing");var saved=new CompoundTag();at(bottle).saveCustomData(saved);var stored=org.bukkit.inventory.ItemStack.deserializeBytes(Base64.getDecoder().decode(saved.getCompound("kaleidoscope_tavern:workstation").getString("input0")));check(stored.getPersistentDataContainer().get(new NamespacedKey("kaleidoscope_tavern","brew_level"),org.bukkit.persistence.PersistentDataType.INTEGER)==quality,"bottled wine lost quality");}
    private void remove(BlockPos pos){CraftEngineBlocks.remove(world.getBlockAt(pos.x(),pos.y(),pos.z()),null,false,false,false);}
    private boolean open(BlockPos tap){var state=state(tap);return state.get(state.<Boolean>getProperty("open"));}
    private int droppedAt(BlockPos pos) {
        return Arrays.stream(world.getChunkAt(pos.x()>>4,pos.z()>>4).getEntities())
                .filter(e->e instanceof org.bukkit.entity.Item&&e.getLocation().distanceSquared(new Location(world,pos.x()+.5,pos.y()+.5,pos.z()+.5))<4)
                .mapToInt(e->((org.bukkit.entity.Item)e).getItemStack().getAmount()).sum();
    }
    private void clearDrops(BlockPos pos) {
        for(var e:world.getChunkAt(pos.x()>>4,pos.z()>>4).getEntities())
            if(e instanceof org.bukkit.entity.Item&&e.getLocation().distanceSquared(new Location(world,pos.x()+.5,pos.y()+.5,pos.z()+.5))<4)e.remove();
    }
    private void clearPlacementDrops(BlockPos root) {
        for(var entity:world.getChunkAt(root.x()>>4,root.z()>>4).getEntities())
            if(entity instanceof org.bukkit.entity.Item&&entity.getLocation().distanceSquared(new Location(world,root.x()+.5,root.y()+.5,root.z()+.5))<36)entity.remove();
    }
    private void workstationDrops(boolean enabled) {
        var pos=new BlockPos(4,250,4);
        try {
            for(String type:List.of("shaker","barrel")) {
                clearDrops(pos);
                var be=place(pos,CraftEngineBlocks.byId(Key.of(NS+type)).defaultState());
                var content=new CompoundTag();content.putInt("input_count",1);content.putInt("output_count",0);
                content.putString("input0",Base64.getEncoder().encodeToString(new org.bukkit.inventory.ItemStack(Material.APPLE,3).serializeAsBytes()));
                if(type.equals("shaker"))content.putBoolean("shaker_native",true);
                else {content.putInt("barrel_version",2);content.putInt("quality",0);content.putBoolean("open",true);}
                var tag=new CompoundTag();tag.put("kaleidoscope_tavern:workstation",content);be.loadCustomData(tag);remove(pos);
                check(droppedAt(pos)==(enabled?(type.equals("shaker")?1:3):0),type+" drop gamerule="+enabled+" count="+droppedAt(pos));tests++;
            }
        } finally {clearDrops(pos);}
    }
    private void verifyWorkstationDrops() {
        restoreDrops=world.getGameRuleValue(GameRule.DO_TILE_DROPS);
        Bukkit.getGlobalRegionScheduler().execute(this,()->{
            world.setGameRule(GameRule.DO_TILE_DROPS,false);
            later(2,()->{
                workstationDrops(false);
                Bukkit.getGlobalRegionScheduler().execute(this,()->{
                    world.setGameRule(GameRule.DO_TILE_DROPS,true);
                    later(2,()->{
                        workstationDrops(true);
                        for(boolean shell:List.of(false,true))for(int mode=0;mode<3;mode++)nativeBarrelBreak(shell,mode);
                        for(boolean creative:List.of(false,true))barrelIngredient(creative);
                        getLogger().info("BARREL_TAP_PASS cases="+(tests+7)+" native_schedule=true quality=true thirty_tick_auto_close=true empty_auto_close=true manual_close=true item_carrier=true occupied_result=true fresh_brew=true drop_rules=true");finish();
                    });
                });
            });
        });
    }
    private void nativeBarrelBreak(boolean shell,int mode) {
        var root=new BlockPos(4,250,4);clearDrops(root);
        var state=CraftEngineBlocks.byId(Key.of(NS+"barrel")).defaultState();
        var base=place(root,state.with(state.<String>getProperty("part"),"root_closed"));
        var part=CraftEngineBlocks.byId(Key.of(NS+"barrel_part")).defaultState();
        for(int y=0;y<3;y++)for(int z=-1;z<=1;z++)for(int x=-1;x<=1;x++)if(x!=0||y!=0||z!=0)
            place(root.offset(x,y,z),part.with(part.<String>getProperty("part"),"part_"+y+"_"+((z+1)*3+x+1)));
        var content=new CompoundTag();content.putInt("barrel_version",2);content.putBoolean("open",true);content.putInt("input_count",1);content.putInt("output_count",0);
        content.putString("input0",Base64.getEncoder().encodeToString(new org.bukkit.inventory.ItemStack(Material.APPLE,3).serializeAsBytes()));
        var data=new CompoundTag();data.put("kaleidoscope_tavern:workstation",content);base.loadCustomData(data);
        var target=shell?root.offset(0,1,-1):root;
        try {
            noDrops=mode==1;player.setGameMode(mode==2?net.minecraft.world.level.GameType.CREATIVE:net.minecraft.world.level.GameType.SURVIVAL);
            player.setPos(target.x()+.5,target.y()+1,target.z()+.5);
            check(player.gameMode.destroyBlock(new net.minecraft.core.BlockPos(target.x(),target.y(),target.z())),"native barrel break refused");
            check(state(root)==null,"barrel root survived breaking shell="+shell);
            check(droppedAt(root)==(mode==0?4:0),"native barrel drops shell="+shell+" mode="+mode+" count="+droppedAt(root));tests++;
        } finally {noDrops=false;player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);clearDrops(root);}
    }
    private void barrelIngredient(boolean creative) {
        var root=new BlockPos(4,250,4);clearDrops(root);
        var state=CraftEngineBlocks.byId(Key.of(NS+"barrel")).defaultState();
        var base=place(root,state.with(state.<String>getProperty("part"),"root_open"));
        var top=root.offset(0,2,0);var part=CraftEngineBlocks.byId(Key.of(NS+"barrel_part")).defaultState();
        place(top,part.with(part.<String>getProperty("part"),"part_2_4"));
        var content=new CompoundTag();content.putInt("barrel_version",2);content.putBoolean("open",true);content.putInt("fluid_amount",4000);content.putString("fluid",NS+"grape_juice");content.putInt("input_count",0);content.putInt("output_count",0);
        var data=new CompoundTag();data.put("kaleidoscope_tavern:workstation",content);base.loadCustomData(data);
        player.setGameMode(creative?net.minecraft.world.level.GameType.CREATIVE:net.minecraft.world.level.GameType.SURVIVAL);
        var list=((CraftWorld)world).getHandle().getServer().getPlayerList();var players=list.getPlayers();players.add(player);list.getPlayersByUUID().put(player.getUUID(),player);player.valid=true;
        try {
            use(top,new org.bukkit.inventory.ItemStack(Material.APPLE,20));
            check(player.getBukkitEntity().getInventory().getItemInMainHand().getAmount()==4,"barrel did not consume accepted ingredients creative="+creative);
            var saved=new CompoundTag();base.saveCustomData(saved);var stored=saved.getCompound("kaleidoscope_tavern:workstation");
            check(stored.getInt("input_count")==1&&org.bukkit.inventory.ItemStack.deserializeBytes(Base64.getDecoder().decode(stored.getString("input0"))).getAmount()==16,"barrel accepted more than one sixteen-item slot");tests++;
        } finally {players.remove(player);list.getPlayersByUUID().remove(player.getUUID(),player);player.valid=false;player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);remove(root);remove(top);clearDrops(root);}
    }
    private BlockPos[] scenario(Direction face,boolean manual){
        var root=new BlockPos(8,250,8);var barrel=CraftEngineBlocks.byId(Key.of(NS+"barrel")).defaultState();barrel=barrel.with(barrel.<String>getProperty("part"),"root_closed").with(barrel.<Direction>getProperty("facing"),face);
        var entity=place(root,barrel);
        var part=CraftEngineBlocks.byId(Key.of(NS+"barrel_part")).defaultState();
        for(int y=0;y<3;y++)for(int z=-1;z<=1;z++)for(int x=-1;x<=1;x++)if(x!=0||y!=0||z!=0)place(root.offset(x,y,z),part.with(part.<String>getProperty("part"),"part_"+y+"_"+((z+1)*3+x+1)));
        var data=new CompoundTag();data.putInt("barrel_version",2);data.putInt("quality",3);data.putInt("unit_time",2400);data.putInt("brew_time",2400);data.putBoolean("open",false);data.putString("recipe_id",NS+"barrel/wine");data.putInt("input_count",0);data.putInt("output_count",1);data.putString("output0",Base64.getEncoder().encodeToString(((org.bukkit.inventory.ItemStack)item("wine",4).platformItem()).serializeAsBytes()));
        var saved=new CompoundTag();saved.put("kaleidoscope_tavern:workstation",data);entity.loadCustomData(saved);
        var tap=root.offset(face.stepX()*2,1,face.stepZ()*2);var tapState=CraftEngineBlocks.byId(Key.of(NS+"tap")).defaultState();place(tap,tapState.with(tapState.<Direction>getProperty("facing"),face));
        var bottle=tap.below();place(bottle,CraftEngineBlocks.byId(Key.of(NS+"empty_bottle")).defaultState());
        use(tap);if(!manual)return new BlockPos[]{root,tap,bottle};cycle(tap);
        check(state(bottle)!=null&&state(bottle).owner().value().id().asString().equals(NS+"wine"),"wine not extracted facing="+face+" output="+output(root));
        check(output(root)==3,"wine count not charged once");
        tests++;
        CraftEngineBlocks.remove(world.getBlockAt(tap.x(),tap.y(),tap.z()),null,false,false,false);CraftEngineBlocks.remove(world.getBlockAt(bottle.x(),bottle.y(),bottle.z()),null,false,false,false);
        return new BlockPos[]{root,tap,bottle};
    }
    private static final class Preview implements StationPreview.Output {
        final List<String> details=new ArrayList<>();
        int items;
        int progress=-1;
        public void item(org.bukkit.inventory.ItemStack stack,int pct) {
            check(ItemStackUtils.wrap(stack).id().asString().equals(NS+"wine"),"wrong preview wine");
            items+=stack.getAmount();
        }
        public void detail(Material icon,String label,int pct) {
            details.add(label);
            if(icon==Material.CLOCK)progress=pct;
        }
    }
    private void preview(BlockPos pos,String title,int expected) {
        var controller=at(pos).controller.get(BlockEntityController.class,0);
        check(controller instanceof StationPreview,"preview unavailable at "+pos+" "+controller);
        var output=new Preview();
        var actual=((StationPreview)controller).preview(player.getBukkitEntity(),output);
        check(actual.contains(title),"preview title at "+pos+" "+actual);
        check(output.items==expected,"preview #"+output.items+" expected "+expected);
        check(output.details.size()==1&&output.progress>=0&&output.progress<=100,
                "preview details at "+pos+" "+output.details+" "+output.progress);
    }
    private void realPlacements(){
        var root=new BlockPos(8,245,8);
        for(var face:List.of(Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST)){
            remove(root);
            for(int y=-1;y<=3;y++)for(int z=-2;z<=2;z++)for(int x=-2;x<=2;x++){
                var pos=root.offset(x,y,z);remove(pos);world.getBlockAt(pos.x(),pos.y(),pos.z()).setType(y==-1?Material.STONE:Material.AIR,false);
            }
            clearPlacementDrops(root);
            player.setPos(8.5+face.stepX()*4,246,8.5+face.stepZ()*4);player.setYRot(switch(face){case NORTH->0;case EAST->90;case SOUTH->180;default->270;});
            placeItem(root.below(),Direction.UP,"barrel");
            check(state(root)!=null&&state(root).get(state(root).<Direction>getProperty("facing"))==face,"actual barrel placement facing "+face);
            use(root.offset(-1,2,-1));
            var data=new CompoundTag();data.putInt("barrel_version",2);data.putInt("quality",3);data.putInt("unit_time",2400);data.putInt("brew_time",2400);data.putBoolean("open",false);data.putString("recipe_id",NS+"barrel/wine");data.putInt("input_count",0);data.putInt("output_count",1);data.putString("output0",Base64.getEncoder().encodeToString(((org.bukkit.inventory.ItemStack)item("wine",4).platformItem()).serializeAsBytes()));
            var saved=new CompoundTag();saved.put("kaleidoscope_tavern:workstation",data);at(root).loadCustomData(saved);
            var front=root.offset(face.stepX(),1,face.stepZ());var tap=front.relative(face);
            placeItem(front,face,"tap");place(tap.below(),CraftEngineBlocks.byId(Key.of(NS+"empty_bottle")).defaultState());
            preview(root,"Lv.3",4);
            preview(front,"Lv.3",4);
            preview(tap,"龙头 · 已关闭",4);
            check(output(root)==4&&!open(tap),"HUD changed barrel or tap");
            use(tap);cycle(tap);
            preview(tap,"龙头 · 已关闭",3);
            wine(tap.below());check(output(root)==3,"real placed barrel front failed "+face);tests++;
            check(!open(tap),"successful extraction did not auto-close");
            remove(tap.below());clearPlacementDrops(root);actionBars.clear();use(tap);check(open(tap),"could not open real barrel without a carrier");
            check(actionBars.size()==1&&actionBars.getFirst().contains("message.kaleidoscope_tavern.barrel.tap_extract_empty_container"),"expected only the mod's manual missing-carrier tip, actual="+actionBars);tests++;actionBars.clear();
            check(output(root)==3,"missing carrier consumed wine");use(tap);check(!open(tap),"manual close failed");cycle(tap);check(output(root)==3,"manual close still extracted wine");tests++;
            remove(tap);remove(tap.below());
            var back=face.opposite();var attached=root.offset(back.stepX(),1,back.stepZ());var wrong=attached.relative(back);
            placeItem(attached,back,"tap");place(wrong.below(),CraftEngineBlocks.byId(Key.of(NS+"empty_bottle")).defaultState());actionBars.clear();use(wrong);
            check(open(wrong)&&output(root)==3,"back side must not supply wine "+face);
            check(actionBars.isEmpty(),"wrong-side connection displayed non-mod direction hints "+actionBars);tests++;
            remove(wrong);remove(wrong.below());remove(root);
        }
        getLogger().info("STATION_PREVIEW_PASS facings=4 root=true part=true tap=true readOnly=true remainder=true");
    }
    private void placeItem(BlockPos support,Direction face,String id){
        var item=item(id,1);player.getBukkitEntity().getInventory().setItemInMainHand((org.bukkit.inventory.ItemStack)item.platformItem());
        var hit=new net.momirealms.craftengine.core.world.BlockHitResult(new net.momirealms.craftengine.core.world.Vec3d(support.x()+.5+face.stepX()*.5,support.y()+.5+face.stepY()*.5,support.z()+.5+face.stepZ()*.5),face,support,false);
        item.getBehavior().orElseThrow().useOnBlock(new net.momirealms.craftengine.core.world.context.UseOnContext(BukkitAdaptor.adapt(player.getBukkitEntity()),net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND,hit));
    }
    private void run(){
        var level=((CraftWorld)world).getHandle();var profile=new GameProfile(UUID.randomUUID(),"BarrelTapProbe");player=new ServerPlayer(level.getServer(),level,profile,ClientInformation.createDefault());connection=new Connection(PacketFlow.SERVERBOUND){@Override public void send(net.minecraft.network.protocol.Packet<?> packet){capture(packet);}@Override public void send(net.minecraft.network.protocol.Packet<?> packet,io.netty.channel.ChannelFutureListener listener){capture(packet);}@Override public void send(net.minecraft.network.protocol.Packet<?> packet,io.netty.channel.ChannelFutureListener listener,boolean flush){capture(packet);}private void capture(net.minecraft.network.protocol.Packet<?> packet){if(packet instanceof net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket text)actionBars.add(text.text().getString());if(packet instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket text&&text.overlay())actionBars.add(text.content().getString());if(packet instanceof net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket particle)particles.add(particle);}};connection.channel=new EmbeddedChannel();player.connection=new ServerGamePacketListenerImpl(level.getServer(),connection,player,CommonListenerCookie.createInitial(profile,false));
        level.players().add(player);
        var data=io.papermc.paper.threadedregions.TickRegionScheduler.getCurrentRegionizedWorldData();data.addEntity(player);net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager.instance().addFakePlayer(player.getBukkitEntity());
        try{realPlacements();for(var face:List.of(Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST))scenario(face,true);
            var positions=scenario(Direction.NORTH,false);data.removeEntity(player);
            later(35,()->{
                var root=positions[0];var tap=positions[1];var bottle=positions[2];
                wine(bottle);check(output(root)==3&&!open(tap),"native scheduled extraction did not auto-close");remove(bottle);particles.clear();actionBars.clear();
                use(tap);check(open(tap),"missing-carrier turn did not open");
                check(actionBars.size()==1&&actionBars.getFirst().contains("message.kaleidoscope_tavern.barrel.tap_extract_empty_container"),"missing-carrier tip differs from the mod");tests++;actionBars.clear();
                later(8,()->{
                    check(!open(tap)&&output(root)==3,"empty-carrier turn did not close without consuming wine");tests++;
                    place(bottle,CraftEngineBlocks.byId(Key.of(NS+"empty_bottle")).defaultState());use(tap);
                    later(35,()->{
                        wine(bottle);check(output(root)==2&&!open(tap),"manually reopened tap did not bottle once and close");remove(bottle);
                        var empty=world.dropItem(new Location(world,bottle.x()+.85,bottle.y()+.5,bottle.z()+.85),(org.bukkit.inventory.ItemStack)item("empty_bottle",2).platformItem());empty.setGravity(false);empty.setVelocity(new org.bukkit.util.Vector());empty.setPickupDelay(32767);
                        use(tap);
                        later(35,()->{
                            wine(bottle);check(output(root)==1&&empty.isValid()&&empty.getItemStack().getAmount()==1&&!open(tap),"dropped bottle stack was not charged once in a closed cycle");
                            var remainder=empty.getItemStack().clone();empty.remove();
                            var last=world.dropItem(new Location(world,bottle.x()+.5,bottle.y()+.5,bottle.z()+.5),remainder);last.setVelocity(new org.bukkit.util.Vector());
                            use(tap);cycle(tap);
                            check(output(root)==0,"occupied bottle location blocked item output");
                            check(last.getItemStack().isEmpty(),"occupied result did not consume exactly the last empty bottle");
                            var output=Arrays.stream(world.getChunkAt(0,0).getEntities()).filter(e->e instanceof org.bukkit.entity.Item).map(e->(org.bukkit.entity.Item)e).filter(e->ItemStackUtils.wrap(e.getItemStack()).id().asString().equals(NS+"wine")&&e.getLocation().distanceSquared(new Location(world,bottle.x()+.5,bottle.y()+.5,bottle.z()+.5))<4).toList();
                            check(output.size()==1&&output.getFirst().getItemStack().getAmount()==1,"occupied result must drop exactly one wine item");
                            check(output.getFirst().getItemStack().getPersistentDataContainer().get(new NamespacedKey("kaleidoscope_tavern","brew_level"),org.bukkit.persistence.PersistentDataType.INTEGER)==3,"dropped wine quality lost");
                            output.forEach(org.bukkit.entity.Item::remove);if(last.isValid())last.remove();
                            remove(bottle);var fresh=new CompoundTag();fresh.putInt("barrel_version",2);fresh.putBoolean("open",false);fresh.putInt("quality",0);fresh.putInt("fluid_amount",4000);fresh.putString("fluid",NS+"grape_juice");fresh.putInt("input_count",0);fresh.putInt("output_count",0);var state=new CompoundTag();state.put("kaleidoscope_tavern:workstation",fresh);at(root).loadCustomData(state);
                            place(bottle,CraftEngineBlocks.byId(Key.of(NS+"empty_bottle")).defaultState());
                            later(180,()->{
                                use(tap);
                                later(35,()->{wine(bottle,1);check(output(root)==15&&!open(tap),"fresh batch did not auto-bottle once and close");verifyWorkstationDrops();});
                            });
                        });
                    });
                });
            });
        }catch(Throwable error){level.players().remove(player);data.removeEntity(player);net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager.instance().removeFakePlayer(player.getBukkitEntity());connection.channel.close();throw error;}
    }
    @Override public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args){world=Bukkit.getWorlds().getFirst();world.getChunkAtAsync(0,0).thenAccept(chunk->Bukkit.getRegionScheduler().execute(this,world,0,0,()->{world.addPluginChunkTicket(0,0,this);Bukkit.getRegionScheduler().runDelayed(this,world,0,0,t->{try{run();}catch(Throwable error){getLogger().log(java.util.logging.Level.SEVERE,"BARREL_TAP_FAIL",error);}},10);}));return true;}
}
