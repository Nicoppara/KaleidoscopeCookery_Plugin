package com.dirges.kaleidoscope.cookery.dining;

import com.dirges.kaleidoscope.cookery.interaction.InteractGuard;
import com.dirges.kaleidoscope.cookery.interaction.InventoryUtils;
import com.dirges.kaleidoscope.cookery.stations.KitchenDevice;
import com.dirges.kaleidoscope.cookery.bootstrap.KaleidoscopeCookeryPlugin;
import com.dirges.kaleidoscope.runtime.block.entity.render.*;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.momirealms.craftengine.bukkit.item.behavior.FurnitureItemBehavior;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.behavior.*;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.joml.Vector3f;
import java.util.List;

public final class SkewerItemBehavior extends ItemBehavior implements FurnitureItem {
    public static final ItemBehaviorFactory<SkewerItemBehavior> FACTORY = (pack,path,id,section)->
            new SkewerItemBehavior(FurnitureItemBehavior.FACTORY.create(pack,path,id,section));
    private final FurnitureItemBehavior placement;
    private SkewerItemBehavior(FurnitureItemBehavior placement){this.placement=placement;}
    @Override public Key furniture(){return placement.furniture();}
    @Override public InteractionResult useOnBlock(UseOnContext ctx){
        var player=ctx.getPlayer();
        if(player==null||!player.isSecondaryUseActive())return InteractionResult.PASS;
        var face=ctx.getClickedFace();
        if(face.stepY()<0)return InteractionResult.FAIL;
        var pos=ctx.getClickedPos();
        var to=new BlockPos(pos.x()+face.stepX(),pos.y()+face.stepY(),pos.z()+face.stepZ());
        if(!InteractGuard.canPlace(player,ctx.getLevel(),to)||!InteractGuard.canInteract(player,ctx.getLevel(),pos))
            return InteractionResult.FAIL;
        return placement.place(ctx);
    }

    public static final class Group extends StackFurniture {
        public Group(Furniture furniture){super(furniture,KaleidoscopeCookeryPlugin.instance(),1);}
        @Override protected void interact(Player player,EquipmentSlot hand,ItemStack held){
            if(hand!=EquipmentSlot.HAND)return;
            var id=ItemStackUtils.wrap(inputs.getFirst()).id();
            if(!held.isEmpty()&&ItemStackUtils.wrap(held).id().equals(id)){
                if(inputs.size()>=KitchenDevice.skewerLimit(id.value(),wall())||!allow(player,hand,held,Action.PLACE))return;
                consume(player,hand,held);
                inputs.add(held.asOne());
                changed();
            }else take(player,hand,held,inputs.getLast());
        }
        @Override protected void render(){
            if(inputs.isEmpty())return;
            var id=ItemStackUtils.wrap(inputs.getFirst()).id().value();
            var model=InventoryUtils.createOrEmpty(Key.of("show:"+id+(wall()?"_side_":"_upright_")+inputs.size()));
            // Side models have the stick at +Z. Undo ItemDisplay's half turn
            // without rotating the wall anchor into the supporting block.
            var orientation=rotation();
            if(wall())orientation.rotateY((float)Math.PI);
            display.publish(List.of(new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(
                    model,new Vector3f(1),orientation,(byte)0,-1),offset())));
        }
    }
}
