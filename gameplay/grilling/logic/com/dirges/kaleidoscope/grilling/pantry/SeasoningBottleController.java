package com.dirges.kaleidoscope.grilling.pantry;

import com.dirges.kaleidoscope.runtime.block.entity.render.StackFurniture;
import net.kaleidoscope.lib.api.protection.ProtectionService.Action;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.joml.Vector3f;
import java.util.*;

public final class SeasoningBottleController extends StackFurniture {
    private final KaleidoscopeGrillingPlugin plugin;
    private static final float[][][] OFFSETS = {{{0, 0}}, {{4, 3}, {-3, -1}}, {{4, 4}, {-3, 3}, {3, -3.75f}}, {{4, 5}, {-3, 4}, {3.5f, -3.25f}, {-4.25f, -3.25f}}};

    public SeasoningBottleController(Furniture furniture,KaleidoscopeGrillingPlugin plugin){
        super(furniture,plugin,4);
        this.plugin=plugin;
    }
    @Override protected boolean supported(org.bukkit.block.Block block){
        return block.getBlockData().isFaceSturdy(org.bukkit.block.BlockFace.UP,org.bukkit.block.BlockSupport.FULL);
    }
    @Override protected void interact(Player player,EquipmentSlot hand,ItemStack held){
        var origin=location();
        if(held.isEmpty()){
            ItemStack result=inputs.getLast().asOne();
            var values=SeasoningData.ingredients(result);
            if(Items.id(result).equals("kaleidoscope_grilling:empty_seasoning_bottle")&&plugin.seasonings().hasBase(values)){
                result=SeasoningData.pending(result,plugin);
                if(result==null)return;
                SeasoningData.ingredients(result,values);
            }
            SeasoningData.refresh(result,plugin);
            if(!take(player,hand,held,result))return;
            origin.getWorld().playSound(origin,"kaleidoscope_grilling:seasoning_bottle_place",SoundCategory.BLOCKS,1,1);
            if(!values.isEmpty()&&!plugin.seasonings().hasBase(values))
                player.sendMessage(Component.translatable("message.kaleidoscope_grilling.missing_base_seasoning"));
            return;
        }
        if(SeasoningData.bottle(held)){
            if(inputs.size()>=4||!allow(player,hand,held,Action.PLACE))return;
            SeasoningData.ingredients(held);
            consume(player,hand,held);
            inputs.add(held.asOne());
            changed();
            origin.getWorld().playSound(origin,"kaleidoscope_grilling:seasoning_bottle_stack",SoundCategory.BLOCKS,1,1);
            return;
        }
        if(!allow(player,hand,held,Action.INTERACT))return;
        var top=inputs.getLast();
        var result=SeasoningData.append(top,Items.id(held),plugin);
        if(result==null){
            String key=SeasoningData.ingredients(top).size()>=SeasoningModifiers.CAPACITY
                ?"message.kaleidoscope_grilling.bottle_full":"message.kaleidoscope_grilling.invalid_seasoning";
            player.sendActionBar(Component.translatable(key));
            return;
        }
        consume(player,hand,held);
        inputs.set(inputs.size()-1,result);
        changed();
        plugin.advancements().seasoningAdded(player,SeasoningData.ingredients(result));
        var center=origin.add(0,.7,0);
        center.getWorld().playSound(center,"kaleidoscope_grilling:action_success",SoundCategory.BLOCKS,.65f,1);
        center.getWorld().spawnParticle(Particle.END_ROD,center,5,.12,.12,.12,.01);
    }
    @Override protected void render(){
        List<ItemDisplaySlots.Draw> frame=new ArrayList<>();
        var rotation=rotation();
        for (int index = 0; index < inputs.size(); index++) {
            ItemStack stack = inputs.get(index).asOne(); SeasoningData.refresh(stack, plugin);
            Vector3f offset = new Vector3f(OFFSETS[inputs.size() - 1][index][0] / 16, 0, OFFSETS[inputs.size() - 1][index][1] / 16).rotate(rotation).add(offset());
            frame.add(new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(ItemStackUtils.wrap(stack), new Vector3f(1), rotation, (byte) 0, -1), offset));
        }
        display.publish(frame);
    }
}
