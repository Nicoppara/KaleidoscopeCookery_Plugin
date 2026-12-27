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
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.core.world.BlockHitResult;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.world.Container;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.persistence.PersistentDataType;

/** Destructive only in the dedicated disposable test chunk. Use in an isolated test world. */
public final class PantryProbe extends JavaPlugin implements CommandExecutor {
    private static final String NS = "kaleidoscope_chinesefood:";
    private final List<Packet<?>> packets = new ArrayList<>();
    private World world;
    private ServerPlayer player;
    private int cases;

    @Override public void onEnable(){ getCommand("pantryprobe").setExecutor(this); }
    @Override public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        world = Bukkit.getWorlds().getFirst();
        world.getChunkAtAsync(0,0).thenAccept(chunk -> Bukkit.getRegionScheduler().execute(this,world,0,0,() -> {
            world.addPluginChunkTicket(0,0,this);
            Bukkit.getRegionScheduler().runDelayed(this,world,0,0,task -> {
                try { run(); } catch(Throwable e) { fail(e); }
            }, 8);
        }));
        return true;
    }
    private void check(boolean value, String label) {
        if(!value) throw new AssertionError(label);
        cases++;
    }
    private void fail(Throwable e) { getLogger().log(java.util.logging.Level.SEVERE, "PANTRY_FAIL", e); }
    private UseOnContext click(int x, int y, int z) {
        return new UseOnContext(BukkitAdaptor.adapt(player.getBukkitEntity()),InteractionHand.MAIN_HAND,
                new BlockHitResult(new Vec3d(x+.5,y+1,z+.5),Direction.UP,new BlockPos(x,y,z),false));
    }
    private void place(int x, int y, int z, String id) {
        var item=Item.byId(Key.of(id)).copyWithCount(1);
        player.getBukkitEntity().getInventory().setItemInMainHand((ItemStack)item.platformItem());
        item.getBehavior().orElseThrow().useOnBlock(click(x,y-1,z));
        var state=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(x,y,z));
        check(state!=null && state.owner().value().id().asString().equals(id), "not placed: "+id);
    }
    private BlockEntityController controller(int x, int y, int z) {
        var storage=BukkitAdaptor.adapt(world).storageWorld();
        var entity=storage.getBlockEntityAtIfLoaded(new BlockPos(x,y,z),true);
        check(entity!=null, "missing controller at "+x+","+y+","+z);
        return entity.controller.get(BlockEntityController.class,0);
    }
    private void assertItem(Container container, int i, String expected, int n) {
        var item=container.getItem(i);
        check(item.count()==n && item.id().asString().equals(expected), "slot "+i+" expected "+expected+" x"+n+" got "+item);
    }
    private void use(int x, int y, int z, ItemStack held) {
        player.getBukkitEntity().getInventory().setItemInMainHand(held);
        var state=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(x,y,z));
        state.behavior().useOnBlock(click(x,y,z), state);
    }
    private int diningDrops(String id) {
        return world.getNearbyEntitiesByType(org.bukkit.entity.Item.class,new Location(world,7.5,245.5,5.5),2.8)
                .stream().map(org.bukkit.entity.Item::getItemStack)
                .filter(s->net.momirealms.craftengine.bukkit.util.ItemStackUtils.wrap(s).id().asString().equals(id))
                .mapToInt(ItemStack::getAmount).sum();
    }

    private ImmutableBlockState bench(int x) {
        return CraftEngineBlocks.getCustomBlockState(world.getBlockAt(x,245,5));
    }

    private void dining() {
        String prefix="kaleidoscopecookery:";
        var actor=player.getBukkitEntity();
        for (int x=4;x<12;x++) for (int z=3;z<8;z++) {
            var at=world.getBlockAt(x,245,z);
            if (CraftEngineBlocks.isCustomBlock(at)) CraftEngineBlocks.remove(at,null,false,false,false);
            world.getBlockAt(x,244,z).setType(Material.STONE,false);
            at.setType(Material.AIR,false);
        }
        for (String kind : List.of("", "stripped_bamboo_")) {
            var table=prefix+kind+"eight_immortals_table";
            boolean bamboo=!kind.isEmpty();
            var chair=prefix+kind+(bamboo?"bench":"long_bench");
            for (int dir=0;dir<4;dir++) {
                player.setYRot(dir*90);
                place(7,245,5,table);
                var corners=new org.bukkit.block.Block[4];
                for (int x=6;x<=8;x++) for(int z=4;z<=6;z++) {
                    var tile=world.getBlockAt(x,245,z);
                    var state=CraftEngineBlocks.getCustomBlockState(tile);
                    if (state==null) continue;
                    check(state.owner().value().id().asString().equals(table),"unexpected table");
                    int part=state.get(state.<Integer>getProperty("corner"));
                    check(corners[part]==null,"duplicate table corner");
                    corners[part]=tile;
                }
                check(Arrays.stream(corners).allMatch(Objects::nonNull),"missing table corner "+dir);
                check(corners[0].equals(world.getBlockAt(7,245,5)),"invalid anchor");
                int before=diningDrops(table);
                check(CraftEngineBlocks.remove(corners[dir],null,false,true,false),"remove table");
                for(var part:corners)check(!CraftEngineBlocks.isCustomBlock(part),"orphan table "+part);
                check(diningDrops(table)-before==1,"table drops for "+dir+" "+(diningDrops(table)-before));
                corners[3].setType(Material.STONE,false);
                var stack=Item.byId(Key.of(table)).copyWithCount(1);
                actor.getInventory().setItemInMainHand((ItemStack)stack.platformItem());
                stack.getBehavior().orElseThrow().useOnBlock(click(7,244,5));
                check(bench(7)==null && corners[3].getType()==Material.STONE,"blocked space overwritten");
                check(actor.getInventory().getItemInMainHand().getAmount()==1,"blocked table charged");
                corners[3].setType(Material.AIR,false);
            }
            player.setYRot(0);
            place(6,245,5,chair);
            place(7,245,5,chair);
            place(8,245,5,chair);
            for(int x=6;x<=8;x++) {
                var state=bench(x);
                check(state.get(state.<Integer>getProperty("position"))==9-x,"bench connection "+x);
            }
            if (bamboo) {
                player.setShiftKeyDown(true);
                place(9,245,5,chair);
                player.setShiftKeyDown(false);
                check(bench(9).get(bench(9).<Boolean>getProperty("locked")), "bench not locked");
                check(bench(8).get(bench(8).<Integer>getProperty("position"))==1, "locked bench linked");
                CraftEngineBlocks.remove(world.getBlockAt(9,245,5),null,false,false,false);
            }
            use(7,245,5,ItemStack.empty());
            var seat=actor.getVehicle();
            check(seat instanceof org.bukkit.entity.ItemDisplay && seat.getPassengers().size()==1,"bench passenger");
            check(CraftEngineBlocks.remove(world.getBlockAt(7,245,5),null,false,false,false),"bench removal");
            check(!seat.isValid() && actor.getVehicle()==null,"orphan bench passenger");
            for(int x:new int[]{6,8}) {
                var state=bench(x);
                check(state.get(state.<Integer>getProperty("position"))==0,"bench not split");
                CraftEngineBlocks.remove(world.getBlockAt(x,245,5),null,false,false,false);
            }
            player.setPos(8.5,246,10.5);
        }
        getLogger().info("DINING_PASS tablePlacements=8 cornerDrops=8 blocked=8 benches=2 sit=true lock=true");
    }
    private void bedPlace(int x,int z) { bedPlace(x,z,true); }
    private void bedPlace(int x,int z,boolean straw) {
        var actor=player.getBukkitEntity();
        player.setYRot(0);
        for (int dz=0;dz<=1;dz++) {
            world.getBlockAt(x,244,z+dz).setType(Material.STONE,false);
            world.getBlockAt(x,245,z+dz).setType(Material.AIR,false);
            world.getBlockAt(x,246,z+dz).setType(Material.AIR,false);
        }
        var stack=straw ? (ItemStack)Item.byId(Key.of(NS+"straw_bed")).copyWithCount(2).platformItem()
                : new ItemStack(Material.BROWN_BED);
        if(straw) check(stack.getMaxStackSize()==16,"straw bed stack limit");
        actor.getInventory().setItemInMainHand(stack);
        var hit=new net.minecraft.world.phys.BlockHitResult(new net.minecraft.world.phys.Vec3(x+.5,245,z+.5),
                net.minecraft.core.Direction.UP,new net.minecraft.core.BlockPos(x,244,z),false);
        // The disconnected test player never receives CE network ticks. Simulate a fresh input frame.
        var user=BukkitAdaptor.adapt(actor);
        user.updateLastSuccessfulInteractionTick(user.gameTicks() - 1);
        var result=player.gameMode.useItemOn(player,player.level(),player.getMainHandItem(),
                net.minecraft.world.InteractionHand.MAIN_HAND,hit);
        for(int dz=0;dz<=1;dz++) {
            var at=world.getBlockAt(x,245,z+dz);
            check(at.getType()==Material.BROWN_BED,"native bed not placed: "+result+" at "+at);
        }
        check(actor.getInventory().getItemInMainHand().getAmount()==(straw ? 1 : 0),"bed amount");
    }

    private void bed(int dropsCount) {
        var actor=player.getBukkitEntity();
        player.setPos(7.5,245,7.5);
        bedPlace(7,4);
        afterBedPlacement(() -> {
            int drops=diningDrops(NS+"straw_bed");
            actor.getInventory().setItemInMainHand(ItemStack.empty());
            check(player.gameMode.destroyBlock(new net.minecraft.core.BlockPos(7,245,4)),"break straw bed");
            check(diningDrops(NS+"straw_bed")-drops==1,"broken bed drop count "+(diningDrops(NS+"straw_bed")-drops));
            bedPlace(7,4);
            afterBedPlacement(() -> {
                sleepOnBed();
                // Replace the bed twice before deferred consumption runs. A new straw bed must survive.
                player.setPos(7.5,245,7.5);
                bedPlace(7,4);
                afterBedPlacement(() -> {
                    sleepOnBed();
                    player.setPos(7.5,245,7.5);
                    bedPlace(7,4,false);
                    actor.getInventory().setItemInMainHand(ItemStack.empty());
                    check(actor.sleep(world.getBlockAt(7,245,5).getLocation(),true),"normal brown bed sleep");
                    actor.wakeup(true);
                    afterBedPlacement(false, () -> {
                        player.setPos(7.5,245,7.5);
                        bedPlace(7,4);
                        afterBedPlacement(() -> {
                            sleepOnBed();
                            player.setPos(8.5,246,10.5);
                            lanterns(dropsCount);
                        });
                    });
                });
            });
        });
    }

    private void sleepOnBed() {
        var actor=player.getBukkitEntity();
        var head=world.getBlockAt(7,245,5);
        var old=player.getRespawnConfig();
        actor.getInventory().setItemInMainHand(ItemStack.empty());
        check(actor.sleep(head.getLocation(),true),"unable to sleep on straw bed");
        check(actor.isSleeping(),"straw bed sleep status");
        check(Objects.equals(old,player.getRespawnConfig()),"straw bed set respawn");
        actor.wakeup(true);
        check(!actor.isSleeping() && Objects.equals(old,player.getRespawnConfig()),"respawn changed after wake");
    }

    private void afterBedPlacement(Runnable action) { afterBedPlacement(true,action); }
    private void afterBedPlacement(boolean straw,Runnable action) {
        Bukkit.getRegionScheduler().runDelayed(this,world,0,0,task -> {
            var regionData=io.papermc.paper.threadedregions.TickRegionScheduler.getCurrentRegionizedWorldData();
            regionData.addEntity(player);
            try {
                Long pair=null;
                for(int dz=0;dz<=1;dz++) {
                    var at=world.getBlockAt(7,245,4+dz);
                    var mark=new NamespacedKey("kaleidoscope_chinesefood","straw_bed/7/245/"+(4+dz));
                    var id=at.getChunk().getPersistentDataContainer().get(mark,PersistentDataType.LONG);
                    check(at.getType()==Material.BROWN_BED,"replacement bed missing "+dz);
                    check(straw ? id!=null && (dz==0 || id.equals(pair)) : id==null,"wrong bed marker "+dz);
                    pair=id;
                }
                action.run();
            } catch(Throwable error){fail(error);}
            finally {regionData.removeEntity(player);}
        },4);
    }
    private void bowls() throws Exception {
        var source=world.getBlockAt(9,244,8);
        source.setType(Material.BARREL,false);
        var inv=((org.bukkit.block.Barrel)source.getState(false)).getInventory();
        inv.setItem(1,new ItemStack(Material.BOWL,5));
        place(9,245,8,NS+"bowl_stack");
        var stand=controller(9,245,8);
        var rack=(Container)stand;
        check(rack.containerSize()==1 && rack.maxStackSize()==3, "stand capacity");
        check(!rack.canPlaceItem(0,Item.byId(Key.of("minecraft:diamond"))),"non-bowl insertion");
        var tick=stand.getClass().getDeclaredMethod("tick");tick.setAccessible(true);
        var rules=Bukkit.getServicesManager().load(net.kaleidoscope.lib.api.protection.ProtectionService.class);
        getLogger().info("BOWL_INPUT live="+rack.canPlaceItem(0,Item.byId(Key.of("minecraft:bowl")))+" source="+source.getType()+
                " inv="+inv.getType()+" item="+inv.getItem(1)+" equal="+inv.equals(((org.bukkit.block.Barrel)source.getState(false)).getInventory())+
                " protection="+rules.automationAllowed(source.getLocation())+"/"+rules.automationAllowed(source.getLocation().add(0,1,0)));
        var moved=new int[1];
        var cancel=new Listener(){
            @EventHandler public void move(org.bukkit.event.inventory.InventoryMoveItemEvent event) {
                if(inv.equals(event.getSource())) {moved[0]++;event.setCancelled(true);}
            }
        };
        Bukkit.getPluginManager().registerEvents(cancel,this);
        try {
            tick.invoke(stand);
            var cooldown=stand.getClass().getDeclaredField("cooldown");cooldown.setAccessible(true);
            var inspect=stand.getClass().getDeclaredField("inspect");inspect.setAccessible(true);
            getLogger().info("BOWL_CHECK cooldown="+cooldown.get(stand)+" inspect="+inspect.get(stand)+" events="+moved[0]);
            check(moved[0]==1 && rack.isEmpty() && inv.getItem(1).getAmount()==5,"cancelled pull lost or copied bowls");
        } finally {HandlerList.unregisterAll(cancel);}
        var signal=stand.getClass().getDeclaredMethod("signal");signal.setAccessible(true);
        for(int n=1;n<=3;n++) {
            for(int k=0;k<10;k++)tick.invoke(stand);
            check(rack.getItem(0).count()==n-1,"early pull "+n);
            tick.invoke(stand);
            assertItem(rack,0,"minecraft:bowl",n);
            check(inv.getItem(1).getAmount()==5-n,"stand source count");
            check(signal.invoke(stand).equals(n*5), "stand comparator "+n);
            var state=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(9,245,8));
            check(state.get(state.<Integer>getProperty("bowl_count"))==n,"stand model count "+n);
        }
        use(9,245,8,ItemStack.empty());assertItem(rack,0,"minecraft:bowl",2);
        use(9,245,8,new ItemStack(Material.BOWL,2));assertItem(rack,0,"minecraft:bowl",3);
        check(player.getBukkitEntity().getInventory().getItemInMainHand().getAmount()==1,"manual debit");
        player.setShiftKeyDown(true);
        use(9,245,8,ItemStack.empty());
        player.setShiftKeyDown(false);
        var state=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(9,245,8));
        check(state.get(state.<Boolean>getProperty("is_wooden")), "wood switch");
        assertItem(rack,0,"minecraft:bowl",3);
        getLogger().info("BOWL_STAND_PASS cooldown=10 signal=15 cancel=true");
    }
    private void dolls() {
        String prefix = "kaleidoscope_world_liquor:doll_";
        for (int i=0;i<6;i++) {
            check(CraftEngineItems.byId(Key.of(prefix+i))!=null,"missing doll "+i);
            check(CraftEngineBlocks.byId(Key.of(prefix+i))!=null,"missing doll block "+i);
        }
        place(10,245,8,prefix+4);
        place(11,245,8,prefix+0);
        var actor=player.getBukkitEntity();
        var inv=actor.getInventory();
        inv.clear();
        actor.removePotionEffect(org.bukkit.potion.PotionEffectType.LUCK);
        var pudding = Item.byId(Key.of("kaleidoscope_twilight:pochi_pudding")).copyWithCount(2);
        var stack=(ItemStack)pudding.platformItem();
        use(11,245,8,stack);
        check(inv.getItemInMainHand().getAmount()==2 && !actor.hasPotionEffect(org.bukkit.potion.PotionEffectType.LUCK),"wrong doll accepted pudding");
        use(10,245,8,stack);
        check(inv.getItemInMainHand().getAmount()==1 && inv.contains(Material.BOWL,1),"pudding or bowl count");
        var luck=actor.getPotionEffect(org.bukkit.potion.PotionEffectType.LUCK);
        check(luck!=null && luck.getDuration()==2652 && luck.getAmplifier()==0,"pudding luck");
        use(10,245,8,inv.getItemInMainHand().clone());
        check(inv.getItemInMainHand().getAmount()==1 && !inv.contains(Material.BOWL,2),"same-position cooldown");
        use(11,245,8,ItemStack.empty());
        getLogger().info("DOLL_PASS count=6 luck=2652 bowl=1 cooldown=true");
    }
    private org.bukkit.entity.ItemDisplay displayAt(int x, int y, int z) {
        var displays = world.getNearbyEntitiesByType(org.bukkit.entity.ItemDisplay.class, new Location(world,x+.5,y+.5,z+.5),.45);
        check(displays.size()==1, "expected one lantern at "+x+" got "+displays.size());
        return displays.iterator().next();
    }
    private void lanterns(int drops) {
        String lamp=NS+"kongming_lantern";
        var actor=player.getBukkitEntity();
        var inv=actor.getInventory();
        place(7,245,8,lamp);
        var cancel=new Listener(){
            @EventHandler public void spawned(org.bukkit.event.entity.EntitySpawnEvent event) {
                if(event.getEntity() instanceof org.bukkit.entity.ItemDisplay) event.setCancelled(true);
            }
        };
        Bukkit.getPluginManager().registerEvents(cancel,this);
        try {
            use(7,245,8,new ItemStack(Material.FIRE_CHARGE,2));
            check(CraftEngineBlocks.isCustomBlock(world.getBlockAt(7,245,8)) && inv.getItemInMainHand().getAmount()==2,"failed spawn charged or removed lamp");
        } finally {HandlerList.unregisterAll(cancel);}
        use(7,245,8,new ItemStack(Material.FIRE_CHARGE,2));
        check(!CraftEngineBlocks.isCustomBlock(world.getBlockAt(7,245,8)) && inv.getItemInMainHand().getAmount()==1,"ignition cost");
        var up=displayAt(7,245,8);
        check(up.getBrightness()!=null && up.getBrightness().getBlockLight()==15, "lamp brightness");
        place(8,245,8,lamp);
        use(8,245,8,new ItemStack(Material.FLINT_AND_STEEL));
        check(((org.bukkit.inventory.meta.Damageable)inv.getItemInMainHand().getItemMeta()).getDamage()==1,"flint wear");
        var blocked=displayAt(8,245,8);
        world.getBlockAt(8,246,8).setType(Material.STONE,false);
        place(12,245,8,lamp);
        player.setGameMode(GameType.CREATIVE);
        use(12,245,8,new ItemStack(Material.FIRE_CHARGE,2));
        check(inv.getItemInMainHand().getAmount()==2,"creative cost");
        player.setGameMode(GameType.SURVIVAL);
        var wet=displayAt(12,245,8);
        world.getBlockAt(12,245,8).setType(Material.WATER,false);
        var source=world.getBlockAt(5,245,10);
        source.setType(Material.DISPENSER,false);
        var data=(org.bukkit.block.data.Directional)source.getBlockData();
        data.setFacing(org.bukkit.block.BlockFace.EAST);
        source.setBlockData(data,false);
        var dispenser=(org.bukkit.block.Dispenser)source.getState(false);
        var storage=dispenser.getInventory();
        storage.clear();
        storage.setItem(0,(ItemStack)Item.byId(Key.of(lamp)).copyWithCount(2).platformItem());
        var veto=new Listener(){
            @EventHandler public void dispense(BlockDispenseEvent event) {
                if(source.equals(event.getBlock())) event.setCancelled(true);
            }
        };
        Bukkit.getPluginManager().registerEvents(veto,this);
        try {
            dispenser.dispense();
            check(storage.getItem(0)!=null && storage.getItem(0).getAmount()==2,"cancelled dispense cost");
        } finally {HandlerList.unregisterAll(veto);}
        dispenser.dispense();
        check(storage.getItem(0)!=null && storage.getItem(0).getAmount()==1, "dispenser count");
        var launched=displayAt(6,245,10);
        Bukkit.getRegionScheduler().runDelayed(this,world,0,0,task -> {
            try {
                check(world.getBlockAt(7,245,4).getType().isAir() && world.getBlockAt(7,245,5).getType().isAir(),"straw bed not consumed");
                getLogger().info("STRAW_BED_PASS nativePlace=true stack=16 breakDrops=1 wakeConsumed=true spawnUnchanged=true replacement=true ordinaryBed=true");
                check(up.isValid() && up.getY()>246.5,"not ascending");
                check(!blocked.isValid() && world.getBlockAt(8,246,8).getType()==Material.STONE,"ceiling collision");
                check(!wet.isValid(),"water collision");
                check(launched.isValid() && launched.getX()>8 && launched.getY()>246.5,"dispenser trajectory");
                getLogger().info("LANTERN_PASS y="+up.getY()+" forward="+launched.getX()+" ceiling=true water=true cancel=true");
                getLogger().info("PANTRY_PASS cases="+cases+" storage=36+54 save=true reset=true conversion=5 drops="+drops);
            } catch(Throwable error){fail(error);}
            finally {
                for (var entity : List.of(up,blocked,wet,launched)) if(entity.isValid())entity.remove();
                world.getBlockAt(12,245,8).setType(Material.AIR);
                source.setType(Material.AIR);
                world.removePluginChunkTicket(0,0,this);
            }
        },24);
    }
    @SuppressWarnings("unchecked")
    private boolean menuClick(int slot, boolean right) throws Exception {
        var holder=player.getBukkitEntity().getOpenInventory().getTopInventory().getHolder();
        var field=holder.getClass().getDeclaredField("actions");
        field.setAccessible(true);
        var actions=(Map<Integer,java.util.function.Consumer<net.kaleidoscope.lib.api.gui.GuiWindow.Click>>)field.get(holder);
        var handler=actions.get(slot);
        if(handler==null)return false;
        handler.accept(new net.kaleidoscope.lib.api.gui.GuiWindow.Click(player.getBukkitEntity(),
                right?org.bukkit.event.inventory.ClickType.RIGHT:org.bukkit.event.inventory.ClickType.LEFT));
        return true;
    }
    private void kitchenMenu() throws Exception {
        var actor=player.getBukkitEntity();
        var grant=actor.addAttachment(this,"kaleidoscopecookery.recipe.browse",true);
        try {
            var lib=Bukkit.getPluginManager().getPlugin("KaleidoscopeLib");
            var loader=HandlerList.getRegisteredListeners(lib).stream().map(r->r.getListener().getClass())
                    .filter(c->c.getName().startsWith("com.dirges.kaleidoscope.cookery.")).findFirst().orElseThrow()
                    .getClassLoader();
            var menus=Class.forName("com.dirges.kaleidoscope.cookery.menus.SharedKitchenMenus",false,loader);
            var appliance=Class.forName("com.dirges.kaleidoscope.cookery.cooking.ApplianceType",false,loader);
            menus.getMethod("openList",org.bukkit.entity.Player.class,appliance,boolean.class)
                    .invoke(null,actor,appliance.getField("POT").get(null),false);
            boolean steak=false, pasta=false;
            int pages=0;
            for(;pages<40;) {
                var menu=actor.getOpenInventory().getTopInventory();
                check(menu.getSize()==45,"unexpected menu size "+menu.getSize());
                pages++;
                for(int i=0;i<20;i++) {
                    int slot=(i/5)*9+i%5;
                    var icon=menu.getItem(slot);
                    if(icon==null||icon.isEmpty())continue;
                    if(!steak && icon.getType()==Material.COOKED_BEEF) {
                        check(menuClick(slot,false),"steak entry not clickable");
                        for(int count=1;count<=9;count++) {
                            var served=menu.getItem(7);
                            check(served.getType()==Material.COOKED_BEEF&&served.getAmount()==count,"steak count "+count);
                            for(int ix=0;ix<9;ix++) {
                                var ingredient=menu.getItem(15+ix/3*9+ix%3);
                                check(ix<count ? ingredient!=null&&ingredient.getType()==Material.BEEF
                                        : ingredient==null||ingredient.isEmpty(),"steak input "+ix+"/"+count);
                            }
                            if(count<9)check(menuClick(43,false),"cannot switch steak variant");
                        }
                        check(menuClick(43,true)&&menu.getItem(7).getAmount()==8,"previous serving size");
                        steak=true;
                    }
                    if(!pasta && Key.of("kaleidoscope_end:chorus_pasta").equals(CraftEngineItems.getCustomItemId(icon))) {
                        check(menuClick(slot,false),"pasta entry");
                        var initial=menu.getItem(15);
                        check(menuClick(15,false),"ingredient cycle");
                        check(!initial.isSimilar(menu.getItem(15)),"ingredient did not change");
                        check(menuClick(15,true)&&initial.isSimilar(menu.getItem(15)),"ingredient did not restore");
                        pasta=true;
                    }
                }
                if(!menuClick(40,false))break;
            }
            check(steak&&pasta&&pages<40,"incomplete kitchen menu steak="+steak+" pasta="+pasta+" pages="+pages);
            getLogger().info("KITCHEN_MENU_PASS pages="+pages+" steak=1..9 pasta=true reverseSelection=true");
        } finally {
            actor.closeInventory();
            actor.removeAttachment(grant);
        }
    }

    private void run() throws Exception {
        var level=((CraftWorld)world).getHandle();var profile=new GameProfile(UUID.randomUUID(),"PantryProbe");
        player=new ServerPlayer(level.getServer(),level,profile,ClientInformation.createDefault());
        var connection=new Connection(PacketFlow.SERVERBOUND){
            @Override public void send(Packet<?> p){packets.add(p);}
            @Override public void send(Packet<?> p,io.netty.channel.ChannelFutureListener l){packets.add(p);}
            @Override public void send(Packet<?> p,io.netty.channel.ChannelFutureListener l,boolean flush){packets.add(p);}
        };
        connection.channel=new EmbeddedChannel();
        player.connection=new ServerGamePacketListenerImpl(level.getServer(),connection,player,CommonListenerCookie.createInitial(profile,false));
        player.setPos(8.5,246,10.5);
        net.momirealms.craftengine.bukkit.plugin.network.BukkitNetworkManager.instance().addFakePlayer(player.getBukkitEntity());
        var regionData=io.papermc.paper.threadedregions.TickRegionScheduler.getCurrentRegionizedWorldData();regionData.addEntity(player);
        try {
            player.setGameMode(GameType.SURVIVAL);
            kitchenMenu();
            for(int x=3;x<=12;x++) for(int y=244;y<=247;y++) {
                var block=world.getBlockAt(x,y,8);
                if(CraftEngineBlocks.isCustomBlock(block)) CraftEngineBlocks.remove(block,null,false,false,false);
                block.setType(y==244?Material.STONE:Material.AIR,false);
            }
            int x=3;
            for(String suffix:List.of("_green","_light_blue","_orange","_yellow","_pink","")){
                place(x,245,8,NS+"freezer"+suffix);
                var high=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(x,246,8));
                check(high!=null && high.owner().value().id().asString().equals(NS+"freezer"+suffix),"wrong upper half "+suffix);
                x++;
            }
            var hi=controller(8,246,8);
            var lo=controller(8,245,8);
            var top=(Container)hi;
            var bottom=(Container)lo;
            check(top.containerSize()==36 && bottom.containerSize()==54,"capacities");
            var open=player.getBukkitEntity().openInventory(((InventoryHolder) hi).getInventory());
            check(open!=null && open.getTopInventory().getSize()==36, "native open");
            open.close();
            top.setItem(0,Item.byId(Key.of("minecraft:water_bucket")));
            top.setItem(2,Item.byId(Key.of("kaleidoscopecookery:mantou")).copyWithCount(5));
            top.setItem(3,Item.byId(Key.of("minecraft:ice")));
            top.setItem(35,Item.byId(Key.of("minecraft:diamond")).copyWithCount(3));
            bottom.setItem(53,Item.byId(Key.of("minecraft:ice")).copyWithCount(4));
            bottom.setItem(0,Item.byId(Key.of("minecraft:packed_ice")));
            bottom.setItem(1,Item.byId(Key.of("minecraft:water_bucket")));
            var tea=Item.byId(Key.of("smc:ice_tea"));
            var key=new NamespacedKey("kaleidoscope_tavern","brew_level");
            var teaStack=(ItemStack)tea.platformItem();
            teaStack.editPersistentDataContainer(data -> data.set(key,PersistentDataType.INTEGER,5));
            top.setItem(1,net.momirealms.craftengine.bukkit.util.ItemStackUtils.wrap(teaStack));
            var upper=hi.getClass().getDeclaredMethod("tick");upper.setAccessible(true);
            for(int i=0;i<900;i++){ upper.invoke(hi); upper.invoke(lo); }
            var tag=new CompoundTag();hi.saveCustomData(tag);
            top.clearContent();
            hi.loadCustomData(tag);
            assertItem(top,35,"minecraft:diamond",3);
            var rollback=top.removeItem(2,1);
            check(rollback.count()==1,"extraction");
            top.setItem(2,Item.byId(Key.of("kaleidoscopecookery:mantou")).copyWithCount(2));
            for(int i=0;i<300;i++){ upper.invoke(hi); upper.invoke(lo); }
            assertItem(top,0,"minecraft:water_bucket",1);
            upper.invoke(hi);
            assertItem(top,0,"minecraft:powder_snow_bucket",1);
            assertItem(top,1,"kaleidoscope_world_liquor:cool_tea",1);
            check(((ItemStack)top.getItem(1).platformItem()).getPersistentDataContainer().getOrDefault(key,PersistentDataType.INTEGER,-1)==5,"tea level");
            assertItem(top,2,"kaleidoscopecookery:mantou",2);
            for(int i=0;i<910;i++) upper.invoke(hi);
            assertItem(top,2,"kaleidoscope_twilight:frozen_bun",2);
            assertItem(top,3,"minecraft:ice",1);
            for(int i=0;i<631;i++) upper.invoke(lo);
            assertItem(bottom,53,"minecraft:packed_ice",4);
            assertItem(bottom,0,"minecraft:blue_ice",1);
            assertItem(bottom,1,"minecraft:water_bucket",1);
            for(int i=0;i<1831;i++) upper.invoke(lo);
            assertItem(bottom,53,"minecraft:blue_ice",4);
            bottom.setItem(2,Item.byId(Key.of("minecraft:diamond")).copyWithCount(4));
            int beforeGems=world.getNearbyEntitiesByType(org.bukkit.entity.Item.class,new Location(world,8.5,246,8.5),3)
                    .stream().filter(drop->drop.getItemStack().getType()==Material.DIAMOND).mapToInt(drop->drop.getItemStack().getAmount()).sum();
            check(CraftEngineBlocks.remove(world.getBlockAt(8,246,8),null,false,true,false),"remove top");
            check(!CraftEngineBlocks.isCustomBlock(world.getBlockAt(8,245,8)), "orphan bottom");
            var gems=world.getNearbyEntitiesByType(org.bukkit.entity.Item.class,new Location(world,8.5,246,8.5),3)
                    .stream().filter(drop->drop.getItemStack().getType()==Material.DIAMOND).mapToInt(drop->drop.getItemStack().getAmount()).sum();
            gems-=beforeGems;
            check(gems==7,"both halves must drop once, got "+gems);
            check(CraftEngineBlocks.remove(world.getBlockAt(7,245,8),null,false,true,false),"remove lower");
            check(!CraftEngineBlocks.isCustomBlock(world.getBlockAt(7,246,8)), "orphan top");
            bowls();
            dolls();
            dining();
            bed(gems);
        } finally {
            regionData.removeEntity(player);
        }
    }
}
