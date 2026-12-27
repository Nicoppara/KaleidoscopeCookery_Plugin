package com.dirges.kaleidoscope.runtime.block.entity.render;

import java.util.*;
import net.kaleidoscope.lib.api.protection.ProtectionService;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.entity.furniture.*;
import net.momirealms.craftengine.core.entity.furniture.behavior.*;
import net.momirealms.craftengine.core.entity.furniture.element.FurnitureElement;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.entity.furniture.tick.FurnitureTicker;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.bukkit.plugin.Plugin;
import org.joml.*;

public abstract class StackFurniture extends FurnitureController {
    protected final List<ItemStack> inputs = new ArrayList<>();
    protected final ItemDisplaySlots display;
    private final Plugin owner;
    private final BlockPos origin;
    private boolean busy, taking, loaded;
    private int timer = java.util.concurrent.ThreadLocalRandom.current().nextInt(20);

    public static FurnitureBehaviorTemplate template(FurnitureDefinition def, java.util.function.Function<Furniture,StackFurniture> factory) {
        return new FurnitureBehaviorTemplate(def) {
            @Override public FurnitureController createController(Furniture f) { return factory.apply(f); }
        };
    }
    @Override public <T extends FurnitureController> FurnitureTicker<T> createFurnitureTicker() {
        return (CompatibleFurnitureTicker<T>) this::checkSupport;
    }
    protected StackFurniture(Furniture f, Plugin owner, int slots) {
        super(f);
        this.owner=owner;
        var p=f.position();
        // ItemDisplay samples light at its spawn cell, before model translation.
        // CE centers wall anchors on the block boundary. Bias toward the exposed
        // face so north/west displays sample air too. Ground centers stay put.
        var outward=new Vector3f(0,0,-.125f).rotate(rotation());
        origin=new BlockPos((int)java.lang.Math.floor(p.x+outward.x),
                (int)java.lang.Math.floor(p.y),(int)java.lang.Math.floor(p.z+outward.z));
        display=new ItemDisplaySlots(owner,origin,slots,0);
    }
    protected final Location location(){return ((BukkitFurniture)furniture).location();}
    protected final boolean wall(){return "wall".equals(furniture.currentVariant().name());}
    protected final Quaternionf rotation(){return new Quaternionf().rotateY((float)java.lang.Math.toRadians(180-furniture.position().yRot));}
    protected final Vector3f offset(){
        var p=furniture.position();
        var v=new Vector3f((float)(p.x-origin.x()-.5),(float)(p.y-origin.y()-.5),(float)(p.z-origin.z()-.5));
        if(wall())v.add(new Vector3f(0,0,-.5f).rotate(rotation()));
        else v.y+=.5f;
        return v;
    }
    protected abstract void render();
    protected abstract void interact(Player player,EquipmentSlot hand,ItemStack held);
    protected boolean supported(org.bukkit.block.Block block){return !block.isEmpty()&&!block.isLiquid();}
    private void checkSupport(){
        if(++timer<20)return;
        timer=0;
        if(!loaded||busy||!owner.isEnabled()||!furniture.isValid()||((BukkitFurniture)furniture).isMoving()
                ||net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading())return;
        var base=location();
        if(wall())base.subtract(base.getDirection().multiply(.1));
        else base.subtract(0,.1,0);
        if(base.isChunkLoaded()&&Bukkit.isOwnedByCurrentRegion(base)&&!supported(base.getBlock()))
            CraftEngineFurniture.remove(furniture,false,true);
    }
    @Override public void gatherElements(java.util.function.Consumer<FurnitureElement> out){out.accept(display);}
    @Override public void onLoad(){loaded=true;display.activate();render();}
    @Override public void onUnload(){loaded=false;display.deactivate();}
    @Override public void loadCustomDataFromItem(Item item){
        inputs.clear();
        inputs.add(((ItemStack)item.platformItem()).asOne());
        changed();
    }
    @Override public void saveCustomData(CompoundTag tag){
        if(!inputs.isEmpty())tag.putByteArray("stack_items",ItemStack.serializeItemsAsBytes(inputs));
    }
    @Override public void loadCustomData(CompoundTag tag){
        var data=tag.getByteArray("stack_items");
        if(data==null||data.length==0)return;
        var items=ItemStack.deserializeItemsFromBytes(data);
        if(items.length>12)throw new IllegalArgumentException("Oversized furniture stack");
        inputs.clear();
        for(var item:items)if(item!=null&&!item.isEmpty())inputs.add(item.asOne());
        if(loaded)render();
    }
    protected final void changed(){furniture.setUnsaved();if(loaded)render();}
    @Override public void postRemove(net.momirealms.craftengine.core.entity.player.Player actor){
        onUnload();
        if(taking||inputs.isEmpty())return;
        var drops=List.copyOf(inputs);
        inputs.clear();
        var pos=location();
        if(actor!=null&&((Player)actor.platformPlayer()).getGameMode()==GameMode.CREATIVE)return;
        if(Boolean.TRUE.equals(pos.getWorld().getGameRuleValue(GameRule.DO_TILE_DROPS)))
            for(var item:drops)pos.getWorld().dropItemNaturally(pos,item);
    }
    @Override public InteractionResult useOnFurniture(FurnitureHitBox box,InteractEntityContext ctx){return use(ctx);}
    @Override public InteractionResult useWithoutItem(InteractEntityContext ctx){return use(ctx);}
    private InteractionResult use(InteractEntityContext ctx){
        if(busy||!loaded||inputs.isEmpty()||!owner.isEnabled()||ctx.getPlayer()==null||!furniture.isValid())return InteractionResult.FAIL;
        var p=(Player)ctx.getPlayer().platformPlayer();
        if(!Bukkit.isOwnedByCurrentRegion(p)||!Bukkit.isOwnedByCurrentRegion(location())||p.getWorld()!=location().getWorld())return InteractionResult.FAIL;
        var hand=ctx.getHand()==net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND?EquipmentSlot.HAND:EquipmentSlot.OFF_HAND;
        busy=true;
        try{interact(p,hand,p.getInventory().getItem(hand).clone());return InteractionResult.SUCCESS_AND_CANCEL;}
        finally{busy=false;}
    }
    protected final boolean allow(Player p,EquipmentSlot hand,ItemStack held,Action action){
        var guard=Bukkit.getServicesManager().load(ProtectionService.class);
        return guard!=null&&guard.allowed(p,action,location())&&loaded&&owner.isEnabled()&&furniture.isValid()
                &&Bukkit.isOwnedByCurrentRegion(p)&&p.getWorld()==location().getWorld()&&held.equals(p.getInventory().getItem(hand));
    }
    protected final boolean take(Player p,EquipmentSlot hand,ItemStack held,ItemStack result){
        if(!allow(p,hand,held,Action.PICKUP))return false;
        var pos=location();
        if(inputs.size()==1){
            taking=true;
            try{if(!CraftEngineFurniture.remove(furniture,(net.momirealms.craftengine.core.entity.player.Player)null,false,false))return false;}
            finally{taking=false;}
            inputs.clear();
        }else{inputs.removeLast();changed();}
        if(held.isEmpty()&&p.getInventory().getItem(hand).isEmpty())p.getInventory().setItem(hand,result);
        else pos.getWorld().dropItemNaturally(pos,result);
        return true;
    }
    protected final void consume(Player p,EquipmentSlot hand,ItemStack held){
        if(p.getGameMode()!=GameMode.CREATIVE)p.getInventory().setItem(hand,held.asQuantity(held.getAmount()-1));
    }
}
