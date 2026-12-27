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
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.*;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public final class TapMechanicsProbe extends JavaPlugin implements CommandExecutor, Listener {
    private static final String NS="kaleidoscope_tavern:";
    private World world;
    private ServerPlayer player;
    private Connection connection;
    private int cases;
    private boolean cancelCauldron;
    private Boolean originalInfiniteLava;
    private final List<net.minecraft.network.protocol.Packet<?>> packets=new ArrayList<>();
    private final BlockPos tap=new BlockPos(13,238,13), timed=new BlockPos(13,232,13), dripping=new BlockPos(13,226,13);
    @Override public void onEnable(){getCommand("tapmechanicsprobe").setExecutor(this);Bukkit.getPluginManager().registerEvents(this,this);}
    @EventHandler(priority=EventPriority.HIGHEST) public void cauldron(CauldronLevelChangeEvent event){if(cancelCauldron)event.setCancelled(true);}
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private ImmutableBlockState state(BlockPos pos){return CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()));}
    private BlockEntity entity(BlockPos pos){return BukkitAdaptor.adapt(world).storageWorld().getBlockEntityAtIfLoaded(pos,true);}
    private void vanilla(BlockPos pos,String data){CraftEngineBlocks.remove(world.getBlockAt(pos.x(),pos.y(),pos.z()),null,false,false,false);world.getBlockAt(pos.x(),pos.y(),pos.z()).setBlockData(Bukkit.createBlockData(data),false);}
    private BlockEntity place(BlockPos pos,String id){return place(pos,CraftEngineBlocks.byId(Key.of(NS+id)).defaultState());}
    private BlockEntity place(BlockPos pos,ImmutableBlockState state){
        vanilla(pos,"minecraft:air");check(CraftEngineBlocks.place(new Location(world,pos.x(),pos.y(),pos.z()),state,UpdateFlags.UPDATE_CLIENTS,false),"place "+pos);
        var storage=BukkitAdaptor.adapt(world).storageWorld();storage.setBlockStateAtIfLoaded(pos,state);return storage.getBlockEntityAtIfLoaded(pos,true);
    }
    private void use(BlockPos pos){
        player.setPos(pos.x()+.5,pos.y()+1,pos.z()+.5);player.getBukkitEntity().getInventory().setItemInMainHand(new ItemStack(Material.AIR));
        var hit=new net.momirealms.craftengine.core.world.BlockHitResult(new net.momirealms.craftengine.core.world.Vec3d(pos.x()+.5,pos.y()+.5,pos.z()+.5),Direction.UP,pos,false);
        state(pos).behavior().useOnBlock(new UseOnContext(BukkitAdaptor.adapt(player.getBukkitEntity()),net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND,hit),state(pos));
    }
    private boolean open(BlockPos pos){return state(pos).get(state(pos).<Boolean>getProperty("open"));}
    private void cycle(BlockPos pos){var state=state(pos);state.behavior().tick(BlockStateUtils.getBlockOwner(state.customBlockState().minecraftState()),new Object[]{state.customBlockState().minecraftState(),((CraftWorld)world).getHandle(),LocationUtils.toBlockPos(pos),((CraftWorld)world).getHandle().getRandom()});}
    private CompoundTag saved(BlockPos pos){var tag=new CompoundTag();entity(pos).saveCustomData(tag);return tag.getCompound("kaleidoscope_tavern:workstation");}
    private void bottle(BlockPos pos,String expected){
        check(state(pos)!=null&&state(pos).owner().value().id().asString().equals(NS+expected),"expected "+expected+" at "+pos+", actual="+state(pos));
        var data=saved(pos);check(data.getInt("input_count")==1,"filled bottle must contain exactly one item");
        var stored=ItemStack.deserializeBytes(Base64.getDecoder().decode(data.getString("input0")));
        check(stored.getAmount()==1,"filled item count");
        if(expected.equals("water_bottle"))check(((org.bukkit.inventory.meta.PotionMeta)stored.getItemMeta()).getBasePotionType()==org.bukkit.potion.PotionType.WATER,"water bottle contains wrong potion");
    }
    private BlockPos setup(BlockPos at,Direction face,String source,String destination){
        for(var direction:List.of(Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST))vanilla(at.relative(direction),"minecraft:air");
        vanilla(at,"minecraft:air");vanilla(at.below(),"minecraft:air");
        var origin=at.relative(face.opposite());vanilla(origin,source);
        if(destination.equals("bottle"))place(at.below(),"empty_bottle");else vanilla(at.below(),destination);
        var state=CraftEngineBlocks.byId(Key.of(NS+"tap")).defaultState();place(at,state.with(state.<Direction>getProperty("facing"),face));
        return origin;
    }
    private void placement(){
        var base=CraftEngineBlocks.byId(Key.of(NS+"tap")).defaultState();var support=new BlockPos(13,244,13);
        for(String source:List.of("minecraft:stone","minecraft:cauldron","minecraft:water_cauldron[level=1]","minecraft:lava_cauldron"))for(var face:Direction.values()){
            vanilla(support,source);vanilla(support.relative(face),"minecraft:air");
            var hit=new net.momirealms.craftengine.core.world.BlockHitResult(new net.momirealms.craftengine.core.world.Vec3d(13.5,244.5,13.5),face,support,false);
            var context=new BlockPlaceContext(BukkitAdaptor.adapt(world),BukkitAdaptor.adapt(player.getBukkitEntity()),net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND,Item.byId(Key.of(NS+"tap")),hit);
            var next=base.behavior().updateStateForPlacement(context,base);
            var wanted=face.axis().isVertical()?context.getHorizontalDirection().opposite():face;
            check(next!=null&&next.get(next.<Direction>getProperty("facing"))==wanted,"rejected cauldron/vertical placement "+source+" "+face);cases++;
        }
        var at=support.above();place(at,base);vanilla(support,"minecraft:air");
        var state=state(at);state.behavior().neighborChanged(BlockStateUtils.getBlockOwner(state.customBlockState().minecraftState()),new Object[]{state.customBlockState().minecraftState(),((CraftWorld)world).getHandle(),LocationUtils.toBlockPos(at),net.minecraft.world.level.block.Blocks.STONE,new net.minecraft.core.BlockPos(13,244,13),false});
        check(state(at)!=null,"mod tap must survive without a solid support");vanilla(at,"minecraft:air");cases++;
    }
    private void sources(){
        var outputs=new LinkedHashMap<String,String>();
        for(String source:List.of("minecraft:water_cauldron[level=1]","minecraft:water_cauldron[level=2]","minecraft:water_cauldron[level=3]","minecraft:oak_slab[type=bottom,waterlogged=true]","minecraft:oak_fence[waterlogged=true]","minecraft:oak_stairs[waterlogged=true]"))outputs.put(source,"water_bottle");
        outputs.put("minecraft:lava_cauldron","molotov");outputs.put("minecraft:beehive[honey_level=1]","honey_bottle");outputs.put("minecraft:bee_nest[honey_level=5]","honey_bottle");
        outputs.put("minecraft:dragon_head","dragon_breath_bottle");outputs.put("minecraft:dragon_wall_head[facing=north]","dragon_breath_bottle");outputs.put("minecraft:melon","watermelon_juice");
        for(var face:List.of(Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST))for(var entry:outputs.entrySet()){
            var origin=setup(tap,face,entry.getKey(),"bottle");var before=world.getBlockAt(origin.x(),origin.y(),origin.z()).getBlockData();
            use(tap);check(open(tap),"did not open "+entry);cycle(tap);check(!open(tap),"successful extraction did not auto-close "+entry);bottle(tap.below(),entry.getValue());
            var after=world.getBlockAt(origin.x(),origin.y(),origin.z()).getBlockData();
            if(before instanceof org.bukkit.block.data.type.Beehive hive)check(((org.bukkit.block.data.type.Beehive)after).getHoneyLevel()==hive.getHoneyLevel()-1,"honey must decrement exactly one");
            else check(after.equals(before),"source consumed unexpectedly "+entry);cases++;
        }
        for(String source:List.of("minecraft:stone","minecraft:water","minecraft:cauldron","minecraft:powder_snow_cauldron[level=3]","minecraft:oak_slab[waterlogged=false]","minecraft:beehive[honey_level=0]")){
            setup(tap,Direction.NORTH,source,"bottle");use(tap);cycle(tap);bottle(tap.below(),"empty_bottle");check(open(tap),"invalid source closed tap");cases++;
        }
        // The mod reads the waterlogged block itself, and does not search through arbitrary walls.
        setup(tap,Direction.NORTH,"minecraft:stone","bottle");vanilla(tap.offset(0,0,2),"minecraft:water");use(tap);cycle(tap);bottle(tap.below(),"empty_bottle");cases++;
        setup(tap,Direction.NORTH,"minecraft:melon","bottle");var empty=state(tap.below());place(tap.below(),empty.with(empty.<Boolean>getProperty("waterlogged"),true));
        use(tap);cycle(tap);bottle(tap.below(),"watermelon_juice");check(!state(tap.below()).get(state(tap.below()).<Boolean>getProperty("waterlogged")),"special sources must use the result default state");cases++;
        setup(tap,Direction.NORTH,"minecraft:water_cauldron[level=1]","minecraft:air");
        var dropped=world.dropItem(new Location(world,13.5,237.5,13.5),(ItemStack)Item.byId(Key.of(NS+"empty_bottle")).platformItem());
        use(tap);cycle(tap);check(state(tap.below())==null&&dropped.getItemStack().getAmount()==1,"non-barrel source accepted a dropped bottle");dropped.remove();cases++;
    }
    private void cauldrons(){
        for(String source:List.of("minecraft:water_cauldron[level=1]","minecraft:oak_slab[waterlogged=true]"))for(String target:List.of("minecraft:cauldron","minecraft:water_cauldron[level=1]","minecraft:water_cauldron[level=2]","minecraft:water_cauldron[level=3]","minecraft:lava_cauldron","minecraft:powder_snow_cauldron[level=2]")){
            var origin=setup(tap,Direction.NORTH,source,target);var before=world.getBlockAt(origin.x(),origin.y(),origin.z()).getBlockData();use(tap);cycle(tap);
            var actual=world.getBlockAt(13,237,13).getBlockData();
            if(target.equals("minecraft:cauldron")||target.startsWith("minecraft:water_cauldron"))check(actual.equals(Bukkit.createBlockData("minecraft:water_cauldron[level=3]")),"cauldron not filled "+source+" -> "+target+": "+actual);
            else check(actual.equals(Bukkit.createBlockData(target)),"wrong liquid replaced");
            check(world.getBlockAt(origin.x(),origin.y(),origin.z()).getBlockData().equals(before),"cauldron/contained source drained");cases++;
        }
        var plugin=net.kaleidoscope.lib.api.runtime.ModulePlugin.find("KaleidoscopeTavernPlugin");originalInfiniteLava=plugin.getConfig().getBoolean("infinite-lava-from-tap",true);
        try{for(boolean infinite:List.of(false,true)){
            plugin.getConfig().set("infinite-lava-from-tap",infinite);
            setup(tap,Direction.NORTH,"minecraft:lava_cauldron","minecraft:cauldron");use(tap);cycle(tap);
            check(world.getBlockAt(13,237,13).getType()==(infinite?Material.LAVA_CAULDRON:Material.CAULDRON),"infinite lava config ignored");cases++;
            setup(tap,Direction.NORTH,"minecraft:lava_cauldron","bottle");use(tap);cycle(tap);bottle(tap.below(),"molotov");cases++;
        }}finally{plugin.getConfig().set("infinite-lava-from-tap",originalInfiniteLava);originalInfiniteLava=null;}
        setup(tap,Direction.NORTH,"minecraft:water_cauldron[level=1]","minecraft:cauldron");cancelCauldron=true;
         try{use(tap);cycle(tap);check(world.getBlockAt(13,237,13).getType()==Material.CAULDRON,"cancelled cauldron changed");check(!open(tap),"cancelled fill did not close tap after its cycle");cases++;}finally{cancelCauldron=false;}
    }
    private void neighbor(BlockPos pos){var state=state(pos);state.behavior().neighborChanged(BlockStateUtils.getBlockOwner(state.customBlockState().minecraftState()),new Object[]{state.customBlockState().minecraftState(),((CraftWorld)world).getHandle(),LocationUtils.toBlockPos(pos),net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK,LocationUtils.toBlockPos(pos.above()),false});}
    private void later(long delay,Runnable action){Bukkit.getRegionScheduler().runDelayed(this,world,0,0,t->{var data=io.papermc.paper.threadedregions.TickRegionScheduler.getCurrentRegionizedWorldData();data.addEntity(player);try{action.run();}catch(Throwable error){fail(error);}finally{data.removeEntity(player);}},delay);}
    private long drips(BlockPos pos,net.minecraft.core.particles.ParticleType<?> type){
        return packets.stream().filter(p->p instanceof net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket).map(p->(net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket)p)
                .filter(p->p.getParticle().getType()==type&&Math.abs(p.getX()-(pos.x()+.5))<.01&&Math.abs(p.getY()-(pos.y()+.25))<.01&&Math.abs(p.getZ()-(pos.z()+.5))<.01).count();
    }
    private void upstreamTapTiming(){
        ((CraftWorld)world).getHandle().players().add(player);
        var origin=setup(dripping,Direction.NORTH,"minecraft:water_cauldron[level=1]","bottle");use(dripping);packets.clear();
        later(3,()->{
            countDrips(dripping,2,4,net.minecraft.core.particles.ParticleTypes.FALLING_DRIPSTONE_WATER,"tap did not start dripping");
            check(open(dripping),"valid extraction closed before its thirty-tick deadline");cases++;
            packets.clear();later(4,()->{
                countDrips(dripping,1,3,net.minecraft.core.particles.ParticleTypes.FALLING_DRIPSTONE_WATER,"tap did not finish its five-tick particle window");
                packets.clear();later(8,()->{
                    check(open(dripping)&&drips(dripping,net.minecraft.core.particles.ParticleTypes.FALLING_DRIPSTONE_WATER)==0,"liquid particles continued after the first five ticks");cases++;
                    packets.clear();later(20,()->{
                        check(!open(dripping),"successful thirty-tick extraction did not auto-close");bottle(dripping.below(),"water_bottle");
                        check(drips(dripping,net.minecraft.core.particles.ParticleTypes.FALLING_DRIPSTONE_WATER)==0,"liquid particles continued after the first five ticks");cases++;
                        check(world.getBlockAt(origin.x(),origin.y(),origin.z()).getBlockData().equals(Bukkit.createBlockData("minecraft:water_cauldron[level=1]")),"tap drained a cauldron source");cases++;
                        vanilla(dripping,"minecraft:air");vanilla(dripping.below(),"minecraft:air");
                        setup(dripping,Direction.NORTH,"minecraft:stone","minecraft:air");use(dripping);packets.clear();
                        later(3,()->{
                            check(open(dripping)&&drips(dripping,net.minecraft.core.particles.ParticleTypes.CLOUD)==1,"empty turn did not show its cloud particle");cases++;
                            packets.clear();later(5,()->{
                                check(!open(dripping),"empty turn did not auto-close on the sixth tick");
                                check(drips(dripping,net.minecraft.core.particles.ParticleTypes.CLOUD)>=1&&drips(dripping,net.minecraft.core.particles.ParticleTypes.CLOUD)<=2,"empty cloud timing changed");cases++;
                                check(drips(dripping,net.minecraft.core.particles.ParticleTypes.FALLING_DRIPSTONE_WATER)==0&&drips(dripping,net.minecraft.core.particles.ParticleTypes.FALLING_DRIPSTONE_LAVA)==0,"empty turn emitted liquid particles");cases++;
                                check(packets.stream().noneMatch(p->p instanceof net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket||p instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket text&&text.overlay()),"empty turn added a non-mod actionbar");cases++;
                                vanilla(dripping,"minecraft:air");vanilla(dripping.below(),"minecraft:air");timing();
                            });
                        });
                    });
                });
            });
        });
    }
    private void countDrips(BlockPos pos,int min,int max,net.minecraft.core.particles.ParticleType<?> type,String message){long count=drips(pos,type);check(count>=min&&count<=max,message+", actual="+count);cases++;}
    private void timing(){
        packets.clear();
        var origin=setup(timed,Direction.NORTH,"minecraft:water_cauldron[level=1]","bottle");use(timed);
        later(10,()->{
            check(open(timed),"tap closed before thirty ticks");bottle(timed.below(),"empty_bottle");
            vanilla(origin,"minecraft:melon");
            packets.clear();
            later(25,()->{
                check(!open(timed),"successful extraction did not close after thirty ticks");bottle(timed.below(),"watermelon_juice");cases++;
                check(drips(timed,net.minecraft.core.particles.ParticleTypes.FALLING_DRIPSTONE_WATER)==0,"liquid particles continued after the first five ticks");cases++;
                place(timed.below(),"empty_bottle");use(timed);check(open(timed),"manual-close setup did not open");use(timed);check(!open(timed),"manual close did not close tap");packets.clear();
                later(35,()->{
                    check(!open(timed),"manually closed tap reopened");bottle(timed.below(),"empty_bottle");cases++;
                    check(drips(timed,net.minecraft.core.particles.ParticleTypes.FALLING_DRIPSTONE_WATER)==0,"manual close did not stop dripping");cases++;
                    vanilla(origin,"minecraft:stone");use(timed);check(open(timed),"invalid source did not enter empty-turn state");
                    later(8,()->{
                        check(!open(timed),"empty-turn state did not close automatically");bottle(timed.below(),"empty_bottle");cases++;
                        vanilla(origin,"minecraft:water_cauldron[level=1]");later(35,()->{
                            check(!open(timed),"tap retried automatically after its empty turn");bottle(timed.below(),"empty_bottle");cases++;
                            use(timed);later(35,()->{check(!open(timed),"manual extraction did not auto-close");bottle(timed.below(),"water_bottle");cases++;place(timed.below(),"empty_bottle");redstone();});
                        });
                    });
                });
            });
        });
    }
    private void redstone(){
        var power=timed.above().relative(Direction.SOUTH);vanilla(power,"minecraft:redstone_block");neighbor(timed);
        check(open(timed),"upper redstone did not start tap");
        later(35,()->{
            bottle(timed.below(),"water_bottle");check(!open(timed),"powered extraction did not auto-close");cases++;
            place(timed.below(),"empty_bottle");use(timed);use(timed);neighbor(timed);check(!open(timed),"constant power reopened manually closed tap");cases++;
            vanilla(power,"minecraft:air");neighbor(timed);vanilla(power,"minecraft:redstone_block");neighbor(timed);
            later(35,()->{bottle(timed.below(),"water_bottle");check(!open(timed),"second redstone extraction did not auto-close");cases++;vanilla(power,"minecraft:air");getLogger().info("TAP_MECHANICS_PASS cases="+cases+" placement=true sources=true cauldrons=true thirty_tick_auto_close=true five_tick_particles=true empty_auto_close=true redstone=true");finish();});
        });
    }
    private void finish(){((CraftWorld)world).getHandle().players().remove(player);if(originalInfiniteLava!=null)net.kaleidoscope.lib.api.runtime.ModulePlugin.find("KaleidoscopeTavernPlugin").getConfig().set("infinite-lava-from-tap",originalInfiniteLava);net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager.instance().removeFakePlayer(player.getBukkitEntity());connection.channel.close();}
    private void fail(Throwable error){getLogger().log(java.util.logging.Level.SEVERE,"TAP_MECHANICS_FAIL",error);finish();}
    private void run(){
        var level=((CraftWorld)world).getHandle();var profile=new GameProfile(UUID.randomUUID(),"TapMechanicsProbe");player=new ServerPlayer(level.getServer(),level,profile,ClientInformation.createDefault());
        connection=new Connection(PacketFlow.SERVERBOUND){@Override public void send(net.minecraft.network.protocol.Packet<?> packet){packets.add(packet);}@Override public void send(net.minecraft.network.protocol.Packet<?> packet,io.netty.channel.ChannelFutureListener listener){packets.add(packet);}@Override public void send(net.minecraft.network.protocol.Packet<?> packet,io.netty.channel.ChannelFutureListener listener,boolean flush){packets.add(packet);}};connection.channel=new EmbeddedChannel();player.connection=new ServerGamePacketListenerImpl(level.getServer(),connection,player,CommonListenerCookie.createInitial(profile,false));
        var data=io.papermc.paper.threadedregions.TickRegionScheduler.getCurrentRegionizedWorldData();data.addEntity(player);net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager.instance().addFakePlayer(player.getBukkitEntity());
        try{vanilla(timed,"minecraft:air");vanilla(timed.below(),"minecraft:air");placement();sources();cauldrons();check(packets.stream().noneMatch(p->p instanceof net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket||p instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket text&&text.overlay()),"non-mod actionbar on ordinary/invalid tap source");cases++;upstreamTapTiming();}catch(Throwable error){fail(error);}finally{data.removeEntity(player);}
    }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){world=Bukkit.getWorlds().getFirst();world.getChunkAtAsync(0,0).thenAccept(chunk->Bukkit.getRegionScheduler().execute(this,world,0,0,()->{world.addPluginChunkTicket(0,0,this);Bukkit.getRegionScheduler().runDelayed(this,world,0,0,t->run(),10);}));return true;}
}
