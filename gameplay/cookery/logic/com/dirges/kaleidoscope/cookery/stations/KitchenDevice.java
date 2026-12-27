package com.dirges.kaleidoscope.cookery.stations;

import com.dirges.kaleidoscope.cookery.interaction.DropUtils;
import com.dirges.kaleidoscope.cookery.interaction.InteractGuard;
import com.dirges.kaleidoscope.cookery.interaction.InventoryUtils;
import com.dirges.kaleidoscope.cookery.interaction.RecipeUtils;
import com.dirges.kaleidoscope.cookery.stations.display.ItemDisplayPackets;
import com.dirges.kaleidoscope.cookery.stations.display.ItemDisplaySet;
import com.dirges.kaleidoscope.cookery.stations.display.TrackedPlayers;
import com.dirges.kaleidoscope.cookery.world.BlockEntityNbt;
import java.util.*;
import java.util.function.Consumer;
import com.dirges.kaleidoscope.cookery.ingredients.RecipeBinder;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.item.BukkitItemManager;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.entity.player.*;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.persistence.PersistentDataType;
import org.joml.Vector3f;
import org.joml.Quaternionf;

public final class KitchenDevice extends BlockEntityController implements BlockEntityElement, KitchenInlet.Target {
    static final String NS = "kaleidoscopecookery:";
    private static final String DATA = NS+"device";
    private final int[] completed;
    private BambooTrayContainer trayContainer;
    final String kind;
    private final Item[] slots = {Item.empty(),Item.empty(),Item.empty(),Item.empty()};
    private final int[] progress = new int[4];
    private final ItemDisplaySet displays;
    private volatile boolean built;
    BlockFace front = BlockFace.NORTH;
    boolean isolated, powered;
    UUID owner;
    private int authorizedFaces;
    private int count, age, clock;
    public static int skewerLimit(String id,boolean side) {
        return switch(id) {
            case "candied_golden_apple_skewer", "candied_apple_skewer", "candied_chorus_fruit_skewer" -> side?4:5;
            case "candied_glow_berry_skewer", "candied_sweet_berry_skewer", "candied_caterpillar_skewer" -> side?5:12;
            default -> 0;
        };
    }

    private boolean pickupAllowed(Player player) {
        return InteractGuard.pickupAllowed(player,blockEntity.world.world(),blockEntity.pos);
    }
    public KitchenDevice(BlockEntity entity, String kind) {
        super(entity);
        this.kind = kind;
        this.completed = "tray".equals(kind) ? new int[4] : null;
        displays = new ItemDisplaySet(switch(kind) {
            case "tray" -> 4;
            case "shelf" -> 18;
            default -> 1;
        });
        if ("shelf".equals(kind)) displays.previewFallback(17);
    }

    static boolean accessible(Block b) {
        var world=b.getWorld();
        int x=b.getX()>>4,z=b.getZ()>>4;
        return Bukkit.isOwnedByCurrentRegion(world,x,z) && world.isChunkLoaded(x,z);
    }
    static <T extends BlockEntityController> T at(Block b, Class<T> type) {
        if (!accessible(b)) return null;
        var entity = BukkitAdaptor.adapt(b.getWorld()).storageWorld()
                .getBlockEntityAtIfLoaded(new BlockPos(b.getX(),b.getY(),b.getZ()),false);
        return entity == null || !entity.isValid() ? null : entity.controller.get(type,0);
    }
    Block block() {
        var p = blockEntity.pos;
        return ((org.bukkit.World)blockEntity.world.world().platformWorld()).getBlockAt(p.x(),p.y(),p.z());
    }
    void preview(KitchenPreview view) {
        if ("pickle".equals(kind))for(var slot:slots)if(!slot.isEmpty())view.add(slot,slot.count(),progress[0]>0?100-progress[0]/36:-1);
        if ("shelf".equals(kind)) view.add(slots[0],count,-1);
        if ("tray".equals(kind)) for (int i=0;i<4;i++) {
            var value=slots[i];
            if (value.isEmpty()) continue;
            var rule = BambooTrayRules.recipe(value.id().asString());
            int percent = completed[i] != 0 ? 100 : rule == null ? -1 : progress[i] * 100 / rule.duration();
            view.add(value, value.count(), percent);
        }
    }
    void dirty() { blockEntity.world.blockEntityChanged(blockEntity.pos); }
    void changed() {
        dirty();
        rebuild(true);
        TrackedPlayers.forEach(blockEntity, displays::update);
    }
    private static Item item(String key) { return InventoryUtils.createOrEmpty(Key.of(key)); }

    public boolean use(Player player) {
        var actor = (org.bukkit.entity.Player)player.platformPlayer();
        Item held = player.getItemInHand(InteractionHand.MAIN_HAND);
        boolean empty = held.isEmpty();
        switch (kind) {
            case "eggplant" -> {
                if(age<7 && !empty && held.id().equals(Key.of("minecraft:bone_meal"))){
                    InventoryUtils.shrinkHeld(player,held,1);
                    age=Math.min(7,age+java.util.concurrent.ThreadLocalRandom.current().nextInt(2,6));
                    changed();
                }
            }
            case "tree" -> {
                if (age == 5) {
                    if (!pickupAllowed(player)) return true;
                    age = 3;
                    changed();
                    InventoryUtils.give(player,item(NS+"fresh_tea_leaves"));
                } else if (!empty && held.id().equals(Key.of("minecraft:bone_meal"))) {
                    InventoryUtils.shrinkHeld(player,held,1);
                    age++;
                    changed();
                }
            }
            case "tray" -> { return useTray(player, 0); }
            case "pickle" -> {
                if(progress[0]>0){
                    actor.sendActionBar(net.kyori.adventure.text.Component.translatable(
                            "message.kaleidoscope_chinesefood.fermenting_remaining",
                            net.kyori.adventure.text.Component.text(progress[0]/20)));
                    return true;
                }
                if(actor.isSneaking()){
                    age=1-age;
                    if(age==0 && pickleResult()!=null){
                        progress[0]=3600;
                        actor.sendActionBar(net.kyori.adventure.text.Component.translatable(
                                "message.kaleidoscope_chinesefood.start_fermenting"));
                    }
                    actor.getWorld().playSound(block().getLocation(),age==1?"minecraft:block.barrel.open":"minecraft:block.barrel.close",1,1);
                    changed();
                } else if(age==1 && empty && pickupAllowed(player)){
                    for(int i=3;i>=0;i--)if(!slots[i].isEmpty()){
                        Item taken=slots[i];
                        slots[i]=Item.empty();
                        changed();
                        InventoryUtils.give(player,taken);
                        break;
                    }
                } else if(age==1 && !empty && PickleBatch.accepts(PickleBatch.ingredient(held))){
                    int available=Math.min(4,held.count()),left=available;
                    for(int pass=0;pass<2 && left>0;pass++)for(int i=0;i<4 && left>0;i++){
                        Item current=slots[i];
                        if(pass==0 ? current.isEmpty() || !current.isSimilar(held) : !current.isEmpty())continue;
                        int size=current.isEmpty()?0:current.count();
                        int put=Math.min(left,4-size);
                        if(put<=0)continue;
                        slots[i]=held.copyWithCount(size+put);
                        left-=put;
                    }
                    if(left<available){InventoryUtils.shrinkHeld(player,held,available-left);changed();}
                }
            }
            case "shelf" -> {
                if (!empty && (RecipeBinder.matches(held) || RecipeUtils.hasRecipe(ItemStackUtils.getBukkitStack(held)))) {
                    if (!pickupAllowed(player)) return true;
                    var page = ItemStackUtils.getBukkitStack(held);
                    if (RecipeBinder.matches(held)) page = RecipeBinder.selected(page);
                    if (page == null) return true;
                    var ids = page.getItemMeta().getPersistentDataContainer()
                            .getOrDefault(RecipeUtils.RECIPE_INGREDIENTS_KEY,PersistentDataType.STRING,"");
                    var wanted = new HashSet<>(Arrays.asList(ids.split(",")));
                    dispenseIfMatch(wanted);
                    if (!isolated) for (int step : new int[]{-1,1}) {
                        Block next = block();
                        for (int i=0;i<256;i++) {
                            next = next.getRelative(front.getModZ()*step,0,front.getModX()*step);
                            KitchenDevice other = at(next,KitchenDevice.class);
                            if (other == null || !"shelf".equals(other.kind) || other.isolated || other.front != front
                                    || !other.pickupAllowed(player)
                                    || !InteractGuard.canOpenContainer(player,other.blockEntity.world.world(),other.blockEntity.pos)) break;
                            other.dispenseIfMatch(wanted);
                        }
                    }
                    return true;
                }
                if (empty && count>0) {
                    if (!pickupAllowed(player)) return true;
                    if (!launch(actor.isSneaking()?count:1,false)) return true;
                } else if (!empty && count<256 && (count==0 || slots[0].isSimilar(held))) {
                    int n = Math.min(256-count,actor.isSneaking()?held.count():1);
                    slots[0] = held.copyWithCount(1);
                    InventoryUtils.shrinkHeld(player,held,n);
                    count += n;
                    changed();
                } else return true;
                var origin=block().getLocation().add(.5,.5,.5);
                origin.getWorld().playSound(origin,"minecraft:block.wood.hit",org.bukkit.SoundCategory.BLOCKS,1,1);
            }
            default -> { return false; }
        }
        return true;
    }

    private PickleBatch pickleResult(){
        var inputs=new ArrayList<String>();
        for(Item slot:slots)if(!slot.isEmpty()){
            if(slot.count()!=4)return null;
            inputs.add(PickleBatch.ingredient(slot));
        }
        return PickleBatch.match(inputs);
    }

    private void ferment(){
        if(progress[0]<=0)return;
        if(--progress[0]>0){if(progress[0]%20==0)dirty();return;}
        var result=pickleResult();
        if(result!=null){
            var output=item(result.id());
            if(!output.isEmpty()){
                Arrays.fill(slots,Item.empty());
                for(int i=0;i<result.stacks();i++)slots[i]=output.copyWithCount(4);
            }
        }
        changed();
    }

    @Override public Object inlet() {
        if (completed == null) return null;
        if (trayContainer == null) trayContainer = new BambooTrayContainer(this, slots, progress, completed);
        return trayContainer.handle;
    }
    @Override public boolean acceptsHopper(Item input) { return traySlot(input) >= 0; }
    @Override public boolean insertHopper(Item input) {
        int slot = traySlot(input);
        return slot >= 0 && stackTray(slot, input, 1) == 1;
    }

    private int traySlot(Item input) {
        if (completed == null || input.isEmpty()) return -1;
        for (int i=0; i<4; i++) {
            Item old = slots[i];
            if (old.isEmpty() || completed[i] == 0 && old.isSimilar(input) && old.count() < old.maxStackSize()) return i;
        }
        return -1;
    }

    boolean useTray(Player player, int slot) {
        Item held = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (!held.isEmpty()) {
            if (held.id().asString().equals(NS+"bamboo_tray")) return false;
            int moved = stackTray(slot, held, held.count());
            if (moved > 0) InventoryUtils.shrinkHeld(player, held, moved);
        } else if (!slots[slot].isEmpty() && pickupAllowed(player)) {
            Item stored = slots[slot];
            int moved = player.isSneaking() ? stored.count() : 1;
            Item taken = stored.copyWithCount(moved);
            if (moved == stored.count()) {
                slots[slot] = Item.empty();
                progress[slot] = completed[slot] = 0;
            } else slots[slot] = stored.copyWithCount(stored.count() - moved);
            changed();
            InventoryUtils.give(player, taken);
        }
        return true;
    }

    private int stackTray(int slot, Item input, int amount) {
        Item stored = slots[slot];
        if (!stored.isEmpty() && (completed[slot] != 0 || !stored.isSimilar(input))) return 0;
        int old = stored.isEmpty() ? 0 : stored.count();
        int moved = Math.min(amount, input.maxStackSize() - old);
        if (moved <= 0) return 0;
        if (old == 0) progress[slot] = completed[slot] = 0;
        slots[slot] = input.copyWithCount(old + moved);
        changed();
        return moved;
    }
    private void dispenseIfMatch(Set<String> wanted) {
        if (count>0 && wanted.contains(slots[0].id().asString())) eject();
    }
    private void eject() { launch(1,true); }

    private boolean launch(int requested, boolean automatic) {
        var source=block();
        if (removingShelf || count<=0 || requested<=0 || !accessible(source.getRelative(front))) return false;
        var world=source.getWorld();
        var center=source.getLocation().add(.5,.5,.5);
        var outlet=center.clone().add(front.getModX()*.65,-.05,front.getModZ()*.65);
        var motion=front.getDirection().multiply(.2).setY(.15);
        int amount=Math.min(requested,count);
        int limit=Math.max(1,slots[0].maxStackSize());
        // Debit once before spawning: item spawn listeners may re-enter the shelf.
        var stock=slots[0].copyWithCount(1);
        count-=amount;
        if(count==0)slots[0]=Item.empty();
        changed();
        for(int left=amount;left>0;left-=limit) {
            var stack=ItemStackUtils.getBukkitStack(stock.copyWithCount(Math.min(left,limit)));
            world.dropItem(outlet,stack,item->{
                item.setVelocity(motion);
                item.setPickupDelay(0);
            });
        }
        if (automatic) {
            world.playSound(center,"kaleidoscopecookery:block.kitchen_shelf",org.bukkit.SoundCategory.BLOCKS,1,1);
            world.spawnParticle(org.bukkit.Particle.POOF,outlet,6,.12,.08,.12,.01);
        }
        return true;
    }

    private void dispenseRow() {
        if (!powered || removingShelf) return;
        if (isolated) { eject(); return; }
        // BlockPos ordering on a horizontal row is increasing Z, then increasing X.
        var forward=front.getModZ()!=0 ? BlockFace.EAST : BlockFace.SOUTH;
        var row=new ArrayList<KitchenDevice>();
        var cursor=this;
        for(int i=0;i<256;i++) {
            cursor=cursor.adjacentShelf(forward.getOppositeFace());
            if(cursor==null)break;
            if(cursor.powered)return;
            row.add(cursor);
        }
        row.add(this);
        cursor=this;
        for(int i=0;i<256;i++) {
            cursor=cursor.adjacentShelf(forward);
            if(cursor==null)break;
            row.add(cursor);
        }
        for(var shelf:row) if(shelf.blockEntity.isValid())shelf.eject();
    }
    void authorize(org.bukkit.entity.Player actor){
        var b=block();
        var player=BukkitAdaptor.adapt(actor);
        for(var side:List.of(BlockFace.DOWN,BlockFace.UP,BlockFace.NORTH,BlockFace.SOUTH,BlockFace.WEST,BlockFace.EAST)){
            if(side==front)continue;
            var source=b.getRelative(side);
            if(accessible(source) && InteractGuard.canOpenContainer(player,blockEntity.world.world(),
                    new BlockPos(source.getX(),source.getY(),source.getZ()))) authorizedFaces|=1<<side.ordinal();
        }
    }
    private void refill(Block b) {
        int before=count;
        try { pullContainers(b); }
        finally {
            if (before!=count && blockEntity.isValid() && !removingShelf) changed();
        }
    }

    private void pullContainers(Block b) {
        if (owner==null || count>=256) return;
        var actor = Bukkit.getPlayer(owner);
        boolean online=actor!=null && Bukkit.isOwnedByCurrentRegion(actor);
        var player=online?BukkitAdaptor.adapt(actor):null;
        if(online && !InteractGuard.canOpenContainer(player,blockEntity.world.world(),blockEntity.pos)) {
            if(authorizedFaces!=0){authorizedFaces=0;dirty();}
            return;
        }
        for(var side:List.of(BlockFace.DOWN,BlockFace.UP,BlockFace.NORTH,BlockFace.SOUTH,BlockFace.WEST,BlockFace.EAST)){
            if(side==front)continue;
            Block source=b.getRelative(side);
            if(!accessible(source))continue;
            int bit=1<<side.ordinal();
            if(!online && (authorizedFaces&bit)==0)continue;
            if(!(source.getState(false) instanceof org.bukkit.block.Container container) || container.isLocked())continue;
            if(online){
                boolean allowed=InteractGuard.canOpenContainer(player,blockEntity.world.world(),new BlockPos(source.getX(),source.getY(),source.getZ()));
                int mask=allowed?authorizedFaces|bit:authorizedFaces&~bit;
                if(mask!=authorizedFaces){authorizedFaces=mask;dirty();}
            }
            if((authorizedFaces&bit)==0)continue;
            var inv = KitchenTransfer.inventory(container);
            for (int i=0;i<inv.getSize();i++) {
                var stack=inv.getItem(i);
                if (stack==null || stack.isEmpty() || !ShelfSource.canExtract(inv.getType(),side,i,stack.getType())) continue;
                var candidate=BukkitItemManager.instance().wrap(stack);
                if (count>0 && !slots[0].isSimilar(candidate)) continue;
                var sample=candidate.copyWithCount(1);
                int n = Math.min(16,Math.min(256-count,stack.getAmount()));
                if(!KitchenTransfer.movable(source,inv,i,stack.clone(),n,b,false))continue;
                if(at(b,KitchenDevice.class)!=this || count+n>256 || (count>0 && !slots[0].isSimilar(sample)))return;
                inv.setItem(i,n==stack.getAmount()?null:stack.asQuantity(stack.getAmount()-n));
                slots[0]=sample;
                count+=n;
                if(count>=256)return;
            }
        }
    }
    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState state) {
        if("tree".equals(kind) || "eggplant".equals(kind))return null;
        return createTickerHelper((w,pos,s,controller)->tick());
    }
    public void signal(boolean next){
        if(next==powered)return;
        powered=next;
        dirty();
        if(next && dispenseDelay==0)dispenseDelay=4;
    }
    private int refillDelay, dispenseDelay;
    @Override public void onLoad(){clock=0;refillDelay=0;removingShelf=false;}
    private void tick() {
        clock++;
        if ("shelf".equals(kind)) {
            if(dispenseDelay>0 && --dispenseDelay==0)dispenseRow();
            if(clock==1){
                refreshShelf(true);
                var b=block();
                signal(b.isBlockPowered() || b.isBlockIndirectlyPowered());
                refillDelay=Math.floorMod(-b.getWorld().getGameTime()-blockEntity.pos.hashCode(),83);
            }
            if(refillDelay--==0){
                refillDelay=82;
                // Adjacent chunks can unload or become accessible without a block event.
                int edge = (front.getModZ()!=0 ? blockEntity.pos.x() : blockEntity.pos.z()) & 15;
                if (edge==0 || edge==15) refreshShelf(false);
                if(owner!=null && count<256)refill(block());
            }
        } else if ("pickle".equals(kind)) ferment();
        else if (completed != null) {
            if (clock == 1) {
                var pos = blockEntity.pos;
                refillDelay = Math.floorMod(-block().getWorld().getGameTime()-pos.x()-pos.y()-pos.z(), BambooTrayRules.STEP);
            }
            if (refillDelay-- == 0) {
                refillDelay = BambooTrayRules.STEP - 1;
                processTray();
            }
        }
    }
    static boolean supported(Block anchor) {
        for(var face:List.of(BlockFace.UP,BlockFace.DOWN,BlockFace.EAST,BlockFace.WEST,BlockFace.NORTH,BlockFace.SOUTH)) {
            Block neighbour=anchor.getRelative(face);
            if (!accessible(neighbour) || neighbour.getType().isSolid()) return true;
        }
        return false;
    }
    private static boolean tree(Block b){
        var device=at(b,KitchenDevice.class);
        return device!=null && "tree".equals(device.kind);
    }
    public void randomGrowth(){
        if("eggplant".equals(kind)){
            if(age>=7)return;
            var crop=block();
            if(crop.getLightLevel()<9)return;
            var soil=crop.getRelative(BlockFace.DOWN).getBlockData();
            if(soil instanceof org.bukkit.block.data.type.Farmland farm &&
                    java.util.concurrent.ThreadLocalRandom.current().nextInt(farm.getMoisture()>0?7:13)==0){
                age++;
                changed();
            }
            return;
        }
        if(age>=5)return;
        var b=block();
        if(b.getRelative(BlockFace.UP).getLightLevel()<9)return;
        boolean x=tree(b.getRelative(BlockFace.EAST))||tree(b.getRelative(BlockFace.WEST));
        boolean z=tree(b.getRelative(BlockFace.NORTH))||tree(b.getRelative(BlockFace.SOUTH));
        if(java.util.concurrent.ThreadLocalRandom.current().nextInt(x!=z?4:5)==0){age++;changed();}
    }
    private static boolean exposed(Block b){
        int top=b.getWorld().getHighestBlockYAt(b.getX(),b.getZ());
        for(int y=b.getY()+1;y<=top;y++){
            var above=b.getWorld().getBlockAt(b.getX(),y,b.getZ());
            var type=above.getType();
            if(type.isAir() || type==org.bukkit.Material.GLASS || type==org.bukkit.Material.GLASS_PANE)continue;
            var other=at(above,KitchenDevice.class);
            if(other==null || !"tray".equals(other.kind))return false;
        }
        return true;
    }
    private static boolean waterDrip(Block b){
        for(int i=1;i<=11 && b.getY()+i<b.getWorld().getMaxHeight()-2;i++){
            var above=b.getRelative(BlockFace.UP,i);
            if(above.getType().isAir())continue;
            if(!(above.getBlockData() instanceof org.bukkit.block.data.type.PointedDripstone tip)
                    || tip.getVerticalDirection()!=BlockFace.DOWN || tip.getThickness()!=org.bukkit.block.data.type.PointedDripstone.Thickness.TIP
                    || tip.isWaterlogged())return false;
            for(int j=1;j<=11 && above.getY()<b.getWorld().getMaxHeight()-2;j++){
                above=above.getRelative(BlockFace.UP);
                if(above.getType()!=org.bukkit.Material.POINTED_DRIPSTONE){
                    var water=above.getRelative(BlockFace.UP);
                    return above.getType().isSolid() && (water.getType()==org.bukkit.Material.WATER
                            || water.getBlockData() instanceof org.bukkit.block.data.Waterlogged wet && wet.isWaterlogged());
                }
            }
            return false;
        }
        return false;
    }
    private void processTray() {
        boolean active = false;
        for (int i=0; i<4; i++) {
            if (slots[i].isEmpty()) {
                progress[i] = completed[i] = 0;
            } else if (progress[i] != 0 || BambooTrayRules.recipe(slots[i].id().asString()) != null) active = true;
        }
        if (!active) return;
        Block b = block();
        boolean wet = TrayWeather.rainingAt(blockEntity.world.world().minecraftWorld(), b) || waterDrip(b);
        if (!wet && (b.getWorld().hasStorm() || !exposed(b))) return;
        int direction = wet ? BambooTrayRules.WETTING : BambooTrayRules.DRYING;
        boolean refresh = false, modified = false;
        for (int i=0; i<4; i++) {
            if (slots[i].isEmpty() || completed[i] == direction) continue;
            var rule = BambooTrayRules.recipe(slots[i].id().asString());
            int next = BambooTrayRules.next(progress[i], completed[i], direction, rule);
            if (next == 0) {
                if (progress[i] != 0) { progress[i] = 0; modified = true; }
                continue;
            }
            if (next >= rule.duration()) {
                var output = item(rule.result());
                if (output.isEmpty()) continue;
                slots[i] = output.copyWithCount(Math.min(slots[i].count(), output.maxStackSize()));
                completed[i] = direction;
                refresh = true;
            } else completed[i] = 0;
            progress[i] = next;
            modified = true;
        }
        if (refresh) changed();
        else if (modified) dirty();
    }

    @Override public void saveCustomData(CompoundTag root) {
        var tag=BlockEntityNbt.newData();
        tag.put("slots",BlockEntityNbt.saveSlots(slots));
        for(int i=0;i<4;i++) tag.putInt("t"+i,progress[i]);
        if (completed != null) for (int i=0; i<4; i++) if (!slots[i].isEmpty()) tag.putInt("done"+i, completed[i]);
        tag.putInt("faces",authorizedFaces);
        tag.putInt("count",count);
        tag.putInt("age",age);
        tag.putString("front",front.name());
        tag.putInt("solo",isolated?1:0);
        tag.putInt("power",powered?1:0);
        if(owner!=null) tag.putString("owner",owner.toString());
        root.put(DATA,tag);
    }
    @Override public void loadCustomData(CompoundTag root) {
        if(!root.containsKey(DATA)) return;
        var tag=root.getCompound(DATA);
        BlockEntityNbt.loadSlots(tag.getList("slots"),BlockEntityNbt.dataVersion(tag),slots);
        for(int i=0;i<4;i++) progress[i]=tag.getInt("t"+i,0);
        if (completed != null) for (int i=0; i<4; i++) {
            completed[i] = slots[i].isEmpty() ? 0 : Math.clamp(tag.getInt("done"+i, 0), 0, 2);
            progress[i] = slots[i].isEmpty() ? 0 : Math.clamp(progress[i], 0, 1800);
        }
        authorizedFaces=tag.getInt("faces",0);
        count=slots[0].isEmpty()?0:Math.clamp(tag.getInt("count",0),0,256);
        age=Math.clamp(tag.getInt("age",0),0,"eggplant".equals(kind)?7:"pickle".equals(kind)?1:5);
        front=BlockFace.valueOf(tag.getString("front","NORTH"));
        isolated=tag.getInt("solo",0)!=0;
        powered=tag.getInt("power",0)!=0;
        if(tag.containsKey("owner")) owner=UUID.fromString(tag.getString("owner",""));
        built=false;
    }
    @Override public void onRemove() {
        if ("shelf".equals(kind)) {
            removingShelf = true;
        }
        if ("eggplant".equals(kind) && age==7) {
            age=0;
            DropUtils.dropOnRemove(blockEntity,item("kaleidoscope_chinesefood:eggplant"));
        }
        if ("shelf".equals(kind)) {
            while(count>0) {
                int n=Math.min(count,Math.max(1,slots[0].maxStackSize()));
                count-=n;
                DropUtils.dropOnRemove(blockEntity,slots[0].copyWithCount(n));
            }
            refreshShelf(true);
        } else if ("tray".equals(kind) || "pickle".equals(kind)) {
            for(int i=0;i<4;i++) {
                var old=slots[i];
                slots[i]=Item.empty();
                if (!old.isEmpty()) DropUtils.dropOnRemove(blockEntity,old);
            }
        }
    }

    private void display(int i,Item value,float x,float y,float z,float width,float height,Quaternionf rotation) {
        if (value.isEmpty()) { displays.clear(i); return; }
        var p=blockEntity.pos;
        var center=new WorldPosition(blockEntity.world.world(),p.x()+.5,p.y()+.5,p.z()+.5);
        var builder=ItemDisplayPackets.builder().item(value).translation(x,y,z).scale(width,height,width)
                .leftRotation(rotation).itemTransform((byte)8);
        displays.setPackets(i,ItemDisplayPackets.at(center).spawn(displays.id(i),displays.uuid(i)),builder.meta(displays.id(i)));
    }
    private ShelfPart shelfPart = ShelfPart.SINGLE;
    private ShelfPart shownPart;
    private boolean removingShelf;

    private KitchenDevice adjacentShelf(BlockFace side) {
        var next = at(block().getRelative(side), KitchenDevice.class);
        return next != null && "shelf".equals(next.kind) && !next.removingShelf
                && !next.isolated && next.front == front ? next : null;
    }

    // Called on the region thread. The render callbacks only read the cached part.
    void refreshShelf(boolean notifyNeighbours) {
        if (!"shelf".equals(kind) || isolated) return;
        var rightFace = ShelfPart.right(front);
        var left = adjacentShelf(rightFace.getOppositeFace());
        var right = adjacentShelf(rightFace);
        var part = ShelfPart.select(left != null, right != null);
        if (!removingShelf && part != shelfPart) {
            shelfPart = part;
            renderShelf();
            TrackedPlayers.forEach(blockEntity, displays::update);
        }
        if (notifyNeighbours) {
            if (left != null) left.refreshShelf(false);
            if (right != null) right.refreshShelf(false);
        }
    }

    private int shownShelfItems;
    private int shownCount=-1;

    private void renderCount(boolean reset) {
        if(!reset && shownCount==count)return;
        shownCount=count;
        if(count==0){displays.clear(17);return;}
        ShelfCount.render(displays,blockEntity.pos,front,count);
    }
    private BlockFace shownFront;
    private void renderShelf() {
        var rotation = new Quaternionf().rotateY((float)Math.atan2(-front.getModX(),-front.getModZ()));
        boolean reset = !built || shownFront != front;
        if (reset || shownPart != shelfPart) {
            shownPart = shelfPart;
            display(0,item(shelfPart.model),0,0,0,1,1,rotation);
            shownFront = front;
        }
        int visible = slots[0].isEmpty() ? 0 : Math.min(16, count);
        for (int i = visible; i < shownShelfItems; i++) displays.clear(i+1);
        int start = reset ? 0 : Math.min(visible, shownShelfItems);
        if (start < visible) {
            var sample = slots[0].copyWithCount(1);
            var model = KitchenPreview.clientModel(sample);
            if (!model.isBlank()) sample.itemModel(model);
            var tilt = new Quaternionf(rotation).rotateX((float)Math.PI/4);
            for (int i = start; i < visible; i++) {
                var offset = new Vector3f(i%2==0 ? -.25f : .25f, i<8 ? .2f : -.3f,
                        .3f - (i%8/2)*.2f).rotate(rotation);
                display(i+1,sample,offset.x,offset.y,offset.z,.5f,.5f,tilt);
            }
        }
        shownShelfItems = visible;
        renderCount(reset);
    }

    private void rebuild(boolean broadcast) {
        switch(kind) {
            case "tray" -> {
                for(int i=0;i<4;i++) display(i,slots[i],(i%2==0?-.21f:.21f),-.36f,(i<2?-.21f:.21f),
                        .35f,.35f,new Quaternionf().rotateX(-1.5707963f));
            }
            case "eggplant" -> display(0,item("show:chinese_eggplant_"+age),0,0,0,1,1,new Quaternionf());
            case "tree" -> display(0,item("show:tea_tree_"+age),0,0,0,1,1,new Quaternionf());
            case "pickle" -> display(0,item("show:chinese_jar_"+(age==1?"open":"close")),0,0,0,1,1,new Quaternionf());
            case "shelf" -> renderShelf();
        }
        built=true;
    }
    BlockEntity entity(){return blockEntity;}
    @Override public boolean hasElement(){return true;}
    @Override public void gatherElements(Consumer<BlockEntityElement> out){out.accept(this);}
    @Override public void show(Player player){if(!built) rebuild(false); displays.show(player);}
    @Override public void hide(Player player){displays.hide(player);}
    @Override public void update(Player player){if(!built) rebuild(false); displays.update(player);}
}
