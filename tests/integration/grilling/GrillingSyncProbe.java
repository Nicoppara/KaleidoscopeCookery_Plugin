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
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.entity.furniture.FurniturePersistentData;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public final class GrillingSyncProbe extends JavaPlugin implements CommandExecutor,Listener {
    private static final String NS="kaleidoscope_grilling:";
    private World world;private ServerPlayer player;private boolean cancel,noDrops,capture,originalDrops;
    private final List<Packet<?>> packets=new ArrayList<>();
    private final Map<UUID,ItemStack> drops=new LinkedHashMap<>();
    private final List<String> failures=new ArrayList<>();private int passed;
    private static final Map<String,Material> SOUND_MATERIALS=Map.ofEntries(Map.entry("grill",Material.LANTERN),Map.entry("oil_pot",Material.LANTERN),Map.entry("big_vat",Material.BRICKS),Map.entry("oil_press",Material.OAK_PLANKS),Map.entry("advanced_rack",Material.OAK_SLAB),Map.entry("canola_crop",Material.WHEAT),Map.entry("onion_crop",Material.WHEAT),Map.entry("sweet_potato_crop",Material.BEETROOTS),Map.entry("houttuynia_crop",Material.NETHER_WART),Map.entry("skewer_plate",Material.OAK_PRESSURE_PLATE));
    @Override public void onEnable(){getCommand("grillingsyncprobe").setExecutor(this);getServer().getPluginManager().registerEvents(this,this);}
    @EventHandler(priority=EventPriority.HIGH) public void breaking(BlockBreakEvent event){if(player!=null&&event.getPlayer().getUniqueId().equals(player.getUUID())){if(cancel)event.setCancelled(true);if(noDrops)event.setDropItems(false);}}
    @EventHandler public void drop(BlockDropItemEvent event){if(capture&&event.getPlayer().getUniqueId().equals(player.getUUID()))for(var item:event.getItems())drops.put(item.getUniqueId(),item.getItemStack().clone());}
    @EventHandler(ignoreCancelled=true) public void spawn(ItemSpawnEvent event){if(capture)drops.put(event.getEntity().getUniqueId(),event.getEntity().getItemStack().clone());}
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private void test(String name,Runnable action){try{action.run();passed++;}catch(Throwable error){failures.add(name+": "+error);getLogger().log(java.util.logging.Level.WARNING,"CASE_FAIL "+name,error);}finally{capture=false;cancel=false;noDrops=false;}}
    private ItemStack item(String name,int count){var value=Item.byId(Key.of(name.contains(":")?name:NS+name));check(value!=null,"missing item "+name);return (ItemStack)value.copyWithCount(count).platformItem();}
    private String id(ItemStack item){return ItemStackUtils.wrap(item).id().asString();}
    private int count(String name){return drops.values().stream().filter(item->id(item).equals(name.contains(":")?name:NS+name)).mapToInt(ItemStack::getAmount).sum();}
    private net.momirealms.craftengine.core.block.entity.BlockEntity place(String name,java.util.Map<String,Comparable<?>> values){
        var at=new Location(world,8,220,8);CraftEngineBlocks.remove(at.getBlock(),null,false,false,false);
        world.getBlockAt(8,219,8).setType(Material.FARMLAND,false);
        var state=CraftEngineBlocks.byId(Key.of(NS+name)).defaultState();
        for(var entry:values.entrySet())state=with(state,entry.getKey(),entry.getValue());
        check(CraftEngineBlocks.place(at,state,UpdateFlags.UPDATE_CLIENTS,false),"place "+name);
        var storage=BukkitAdaptor.adapt(world).storageWorld();var pos=new net.momirealms.craftengine.core.world.BlockPos(8,220,8);
        storage.setBlockStateAtIfLoaded(pos,state);return storage.getBlockEntityAtIfLoaded(pos,true);
    }
    @SuppressWarnings({"rawtypes","unchecked"}) private ImmutableBlockState with(ImmutableBlockState state,String property,Comparable value){return state.with(state.getProperty(property),value);}
    private void inventory(net.momirealms.craftengine.core.block.entity.BlockEntity entity,List<ItemStack> items,int phase){
        var data=new CompoundTag();data.putInt("input_count",items.size());data.putInt("output_count",0);data.putInt("phase",phase);data.putInt("grill_state_version",1);data.putBoolean("source_press",true);data.putInt("occupied_slots",(1<<items.size())-1);
        for(int i=0;i<items.size();i++)data.putString("input"+i,Base64.getEncoder().encodeToString(items.get(i).serializeAsBytes()));
        var tag=new CompoundTag();tag.put("kaleidoscope_grilling:workstation",data);entity.loadCustomData(tag);
    }
    private void destroy(boolean prevent,boolean skip,boolean creative,ItemStack tool){
        player.setPos(8.5,221,8.5);player.setGameMode(creative?GameType.CREATIVE:GameType.SURVIVAL);player.getBukkitEntity().getInventory().setItemInMainHand(tool);
        cancel=prevent;noDrops=skip;capture=true;drops.clear();packets.clear();
        boolean result=player.gameMode.destroyBlock(new net.minecraft.core.BlockPos(8,220,8));capture=false;cancel=false;noDrops=false;
        check(result!=prevent,"native break result");
        if(prevent)check(CraftEngineBlocks.isCustomBlock(world.getBlockAt(8,220,8)),"cancel removed block");
        if(skip||prevent)check(drops.isEmpty(),"forbidden drops "+drops.values().stream().map(i->id(i)+"="+i.getAmount()).toList());
    }
    private void sounds(){
        var user=new net.momirealms.craftengine.bukkit.plugin.user.BukkitServerPlayer(net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine.instance(),null){@Override public void sendPacket(Object packet,boolean immediate){packets.add((Packet<?>)packet);}};user.setPlayer(player.getBukkitEntity());
        int checked=0;
        for(var entry:CraftEngineBlocks.loadedBlocks().entrySet()){
            if(!entry.getKey().asString().startsWith(NS)||entry.getKey().asString().endsWith("_oil")||entry.getKey().asString().endsWith("snow_surface"))continue;
            var sounds=entry.getValue().defaultState().settings().sounds();
            var material=SOUND_MATERIALS.get(entry.getKey().value());var group=material==null?null:material.createBlockData().getSoundGroup();
            var expected=group==null?List.<Sound>of():List.of(group.getBreakSound(),group.getPlaceSound(),group.getHitSound(),group.getStepSound(),group.getFallSound());int index=0;
            for(var sound:List.of(sounds.breakSound(),sounds.placeSound(),sounds.hitSound(),sounds.stepSound(),sounds.fallSound())){
                packets.clear();user.playSound(new WorldPosition(BukkitAdaptor.adapt(world),8,220,8,0,0),sound,net.momirealms.craftengine.core.sound.SoundSource.BLOCK);
                check(packets.size()==1,"missing sound "+entry.getKey());
                var packet=(net.minecraft.network.protocol.game.ClientboundSoundPacket)packets.getFirst();
                String actual=packet.getSound().value().location().toString();check(!actual.contains("empty"),"silent block "+entry.getKey());
                if(group!=null)check(actual.equals(Registry.SOUNDS.getKey(expected.get(index)).toString()),"wrong material sound "+entry.getKey()+" "+index+" "+actual);index++;checked++;
            }
        }
        getLogger().info("GRILLING_SOUND_PASS count="+checked);
    }
    private void crops(){
        for(String crop:List.of("canola","onion","sweet_potato","houttuynia"))for(int age:List.of(0,7))for(int fortune:List.of(0,3)){
            String name=crop+"_crop";test(name+" age="+age+" fortune="+fortune,()->{
                place(name,Map.of("age",age));var tool=new ItemStack(Material.DIAMOND_HOE);if(fortune>0)tool.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.FORTUNE,fortune);
                destroy(false,false,false,tool);int number=count(crop.equals("canola")?"canola_seeds":crop);check(number>=(age==0?1:2),"crop yield "+number);
            });
            test(name+" cancellation",()->{place(name,Map.of("age",age));destroy(true,false,false,new ItemStack(Material.DIAMOND_HOE));});
            test(name+" noDrops",()->{place(name,Map.of("age",age));destroy(false,true,false,new ItemStack(Material.DIAMOND_HOE));});
        }
        for(boolean ripe:List.of(false,true))for(String toolName:List.of("hand","shears","silk"))test("pepper leaves ripe="+ripe+" tool="+toolName,()->{
            place("pepper_leaves",Map.of("has_pepper",ripe,"persistent",true));
            var tool=new ItemStack(toolName.equals("hand")?Material.STICK:toolName.equals("shears")?Material.SHEARS:Material.DIAMOND_HOE);
            if(toolName.equals("silk"))tool.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.SILK_TOUCH,1);
            destroy(false,false,false,tool);check(count("sichuan_pepper")== (ripe?1:0),"pepper fruit drop mismatch");
            check(count("pepper_leaves")== (toolName.equals("hand")?0:1),"shears/silk leaf drop mismatch");
        });
    }
    private void seasoningBottle(boolean creative, boolean expectDrop) {
        var origin=new Location(world, 9.5,220,8.5);
        world.getBlockAt(9,219,8).setType(Material.STONE,false);
        var data=FurniturePersistentData.ofVariant("ground");
        var bottle=Item.byId(Key.of(NS+"empty_seasoning_bottle"));
        data.setItem(bottle);
        var furniture=CraftEngineFurniture.place(origin,CraftEngineFurniture.byId(Key.of(NS+"seasoning_bottle")),data,false);
        check(furniture!=null,"seasoning bottle placement failed");
        try {
            // The furniture's stack is initialized by the player placement path, outside CE's raw spawn API.
            furniture.controller.loadCustomDataFromItem(bottle);
            var saved=new CompoundTag();
            furniture.controller.saveCustomData(saved);
            var stack=ItemStack.deserializeItemsFromBytes(saved.getByteArray("stack_items"));
            check(stack.length==1&&id(stack[0]).equals(NS+"empty_seasoning_bottle"),"seasoning stack not stored");
            player.setGameMode(creative?GameType.CREATIVE:GameType.SURVIVAL);
            drops.clear();capture=true;
            CraftEngineFurniture.remove(furniture,player.getBukkitEntity(),!creative,false);
            capture=false;
            check(!furniture.isValid(),"seasoning furniture removal failed");
            if(expectDrop)check(count("empty_seasoning_bottle")==1&&drops.size()==1,"seasoning bottle lost or duplicated: "+drops.values());
            else check(drops.isEmpty(),"unexpected seasoning drop: "+drops.values());
        } finally {
            capture=false;
            if(furniture.isValid())furniture.destroy();
            player.setGameMode(GameType.SURVIVAL);
        }
    }
    private void containers(){
        test("seasoning furniture survival",()->seasoningBottle(false,true));
        test("seasoning furniture creative",()->seasoningBottle(true,false));
        for(String name:List.of("oil_press","grill"))for(boolean suppress:List.of(false,true))test(name+" drops="+!suppress,()->{
            var entity=place(name,Map.of());String inside=name.equals("oil_press")?"oil_cake":"raw_beef_skewer";
            inventory(entity,List.of(item(inside,name.equals("oil_press")?4:1)),0);
            destroy(false,suppress,false,new ItemStack(Material.DIAMOND_AXE));
            if(!suppress){check(count(inside)==(name.equals("oil_press")?4:1),"contents lost "+drops.values());check(count(name)==1,"device lost");}
        });
        for(int phase:List.of(0,1,2,3))test("grill break phase="+phase,()->{
            var entity=place("grill",Map.of());inventory(entity,List.of(item("raw_beef_skewer",1)),phase);destroy(false,false,false,new ItemStack(Material.DIAMOND_AXE));
            String expected=phase==0?"raw_beef_skewer":phase==3?"dark_grilling":"mysterious_skewer";check(count(expected)==1,"wrong phase result "+drops.values());
        });
        for(String name:List.of("big_vat","oil_pot","advanced_rack"))for(boolean suppress:List.of(false,true))test(name+" portable drops="+!suppress,()->{
            var entity=place(name,Map.of());String base=name.equals("oil_pot")?"kaleidoscopecookery:oil_pot":name;var stack=item(base,1);stack.editMeta(meta->meta.displayName(net.kyori.adventure.text.Component.text("preserved")));
            if(name.equals("big_vat"))stack.editMeta(meta->{meta.getPersistentDataContainer().set(new NamespacedKey("kaleidoscope_grilling","vat_fluid"),org.bukkit.persistence.PersistentDataType.STRING,NS+"canola_oil");meta.getPersistentDataContainer().set(new NamespacedKey("kaleidoscope_grilling","vat_amount"),org.bukkit.persistence.PersistentDataType.INTEGER,3000);});
            entity.controller.loadCustomDataFromItem(ItemStackUtils.wrap(stack));
            destroy(false,suppress,false,new ItemStack(Material.DIAMOND_PICKAXE));
            if(!suppress){check(drops.size()==1,"portable drop count "+drops.values());var result=drops.values().iterator().next();check(result.getItemMeta().displayName().equals(stack.getItemMeta().displayName()),"lost name");if(name.equals("big_vat"))check(result.getPersistentDataContainer().get(new NamespacedKey("kaleidoscope_grilling","vat_amount"),org.bukkit.persistence.PersistentDataType.INTEGER)==3000,"lost vat fluid");}
        });
        for(boolean suppress:List.of(false,true))test("packed plate drops="+!suppress,()->{
            var entity=place("skewer_plate",Map.of());inventory(entity,List.of(item("raw_beef_skewer",1),item("raw_beef_skewer",1)),0);
            destroy(false,suppress,false,new ItemStack(Material.DIAMOND_AXE));
            if(!suppress){check(count("skewer_plate")==1,"packed plate missing");var packed=drops.values().stream().filter(i->id(i).equals(NS+"skewer_plate")).findFirst().orElseThrow();
                entity=place("skewer_plate",Map.of());entity.controller.loadCustomDataFromItem(ItemStackUtils.wrap(packed));var saved=new CompoundTag();entity.saveCustomData(saved);
                check(saved.getCompound("kaleidoscope_grilling:workstation").getInt("input_count")==2,"plate lost skewers across replacement");}
        });
    }
    private void interactionSounds(){
        var entity=place("grill",Map.of());player.setPos(8.5,221,8.5);player.setGameMode(GameType.SURVIVAL);
        player.valid=true;var playerList=((CraftWorld)world).getHandle().getServer().getPlayerList().getPlayers();playerList.add(player);
        try{
        player.getBukkitEntity().getInventory().setItemInMainHand(new ItemStack(Material.FLINT_AND_STEEL));packets.clear();
        var state=entity.blockState;var hit=new net.momirealms.craftengine.core.world.BlockHitResult(new net.momirealms.craftengine.core.world.Vec3d(8.5,220.2,8.5),net.momirealms.craftengine.core.util.Direction.UP,entity.pos,false);
        var context=new net.momirealms.craftengine.core.world.context.UseOnContext(BukkitAdaptor.adapt(player.getBukkitEntity()),net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND,hit);
        state.behavior().useOnBlock(context,state);
        check(packets.stream().filter(p->p instanceof net.minecraft.network.protocol.game.ClientboundSoundPacket).map(p->(net.minecraft.network.protocol.game.ClientboundSoundPacket)p).anyMatch(p->p.getSource()==net.minecraft.sounds.SoundSource.BLOCKS&&p.getSound().value().location().toString().equals("minecraft:item.flintandsteel.use")),"grill ignition must use the block sound slider: "+packets);
        }finally{playerList.remove(player);player.valid=false;}
    }
    private void run(boolean normal){
        var level=((CraftWorld)world).getHandle();var profile=new GameProfile(UUID.randomUUID(),"GrillingSyncProbe");player=new ServerPlayer(level.getServer(),level,profile,ClientInformation.createDefault());
        var connection=new Connection(PacketFlow.SERVERBOUND){@Override public void send(Packet<?> p){packets.add(p);}@Override public void send(Packet<?> p,io.netty.channel.ChannelFutureListener l){packets.add(p);}@Override public void send(Packet<?> p,io.netty.channel.ChannelFutureListener l,boolean flush){packets.add(p);}};connection.channel=new EmbeddedChannel();player.connection=new ServerGamePacketListenerImpl(level.getServer(),connection,player,CommonListenerCookie.createInitial(profile,false));
        player.setPos(8.5,221,8.5);var data=io.papermc.paper.threadedregions.TickRegionScheduler.getCurrentRegionizedWorldData();data.addEntity(player);level.players().add(player);net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager.instance().addFakePlayer(player.getBukkitEntity());
        try{if(normal){test("block sounds",this::sounds);crops();containers();test("interaction sounds",this::interactionSounds);}
            else {
                test("seasoning furniture gamerule=false",()->seasoningBottle(false,false));
                for(String name:List.of("oil_press","grill"))test(name+" gamerule=false",()->{
                    var entity=place(name,Map.of());inventory(entity,List.of(item(name.equals("oil_press")?"oil_cake":"raw_beef_skewer",1)),0);
                    destroy(false,false,false,new ItemStack(Material.DIAMOND_AXE));check(drops.isEmpty(),"gamerule=false produced contents");
            });
            }
        }
        finally{capture=false;cancel=false;noDrops=false;level.players().remove(player);data.removeEntity(player);net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager.instance().removeFakePlayer(player.getBukkitEntity());connection.channel.close();}
        if(normal)Bukkit.getGlobalRegionScheduler().execute(this,()->{world.setGameRule(GameRule.DO_TILE_DROPS,false);Bukkit.getRegionScheduler().runDelayed(this,world,0,0,t->run(false),2);});
        else Bukkit.getGlobalRegionScheduler().execute(this,()->{
            world.setGameRule(GameRule.DO_TILE_DROPS,originalDrops);
            // Generate a previously untouched chunk so the pepper feature path is exercised
            // through CraftEngine's injected biome-decoration loop, not only its helpers.
            int chunkX=java.util.concurrent.ThreadLocalRandom.current().nextInt(64,256),chunkZ=java.util.concurrent.ThreadLocalRandom.current().nextInt(64,256);
            world.getChunkAtAsync(chunkX,chunkZ).whenComplete((chunk,error)->Bukkit.getGlobalRegionScheduler().execute(this,()->{
                if(error!=null)failures.add("pepper worldgen: "+error);
                else getLogger().info("PEPPER_WORLDGEN_PASS chunk="+chunkX+","+chunkZ);
                if(failures.isEmpty())getLogger().info("GRILLING_SYNC_PASS cases="+passed+" pepper_worldgen=true");else getLogger().severe("GRILLING_SYNC_FAIL passed="+passed+" failures="+failures);
            }));
        });
    }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){world=Bukkit.getWorlds().getFirst();Bukkit.getGlobalRegionScheduler().execute(this,()->{
        originalDrops=Boolean.TRUE.equals(world.getGameRuleValue(GameRule.DO_TILE_DROPS));world.setGameRule(GameRule.DO_TILE_DROPS,true);
        world.getChunkAtAsync(0,0).thenAccept(chunk->Bukkit.getRegionScheduler().execute(this,world,0,0,()->{world.addPluginChunkTicket(0,0,this);Bukkit.getRegionScheduler().runDelayed(this,world,0,0,t->{try{run(true);}catch(Throwable failure){getLogger().log(java.util.logging.Level.SEVERE,"GRILLING_SYNC_FAIL",failure);}},10);}));
    });return true;}
}
