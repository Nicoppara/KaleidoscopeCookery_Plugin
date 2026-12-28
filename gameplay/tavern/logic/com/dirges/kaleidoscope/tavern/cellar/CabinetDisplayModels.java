package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.block.entity.renderer.constant.ItemDisplayBlockEntityElementConfig;
import net.momirealms.craftengine.bukkit.entity.furniture.element.ItemDisplayFurnitureElementConfig;

import net.momirealms.craftengine.core.entity.furniture.element.ConditionalFurnitureElement;
import net.momirealms.craftengine.core.entity.display.Billboard;
import net.momirealms.craftengine.core.item.behavior.BlockItem;
import net.momirealms.craftengine.core.item.behavior.FurnitureItem;
import org.joml.Vector3f;
import org.bukkit.inventory.ItemStack;
import java.util.*;

final class CabinetDisplayModels {
    static final int SHELF_LIGHT = (12 << 20) | (12 << 4);
    record Part(Item item,CabinetDisplayPose pose) { }
    private record Model(Item item,List<Part> parts) { }
    private final KaleidoscopeTavernPlugin plugin;
    private final Key profile;
    private final Map<Key,Model> models=new HashMap<>();
    CabinetDisplayModels(KaleidoscopeTavernPlugin plugin,Key profile){this.plugin=plugin;this.profile=profile;}
    void clear(){models.clear();}
    Item get(ItemStack stack) {
        return model(stack).item;
    }
    List<Part> parts(ItemStack stack){return model(stack).parts;}
    private Model model(ItemStack stack){return models.computeIfAbsent(ItemStackUtils.wrap(stack).id(),this::resolve);}
    private static Model bottle(Key id, Item item) {
        if (item == null || !id.asString().equals("kaleidoscope_world_liquor:maotai")) return single(item);
        var pose = CabinetDisplayPose.identity();
        pose.rotation().rotationY((float) Math.PI);
        return new Model(item, List.of(new Part(item, pose)));
    }
    private static Model single(Item item){return new Model(item,item==null?List.of():List.of(new Part(item,CabinetDisplayPose.identity())));}
    private Model resolve(Key id) {
        Key override=plugin.cabinetItems().display(profile,id);if(override!=null)return bottle(id, Item.byId(override));
        String model=id.namespace().equals("kaleidoscope_tavern")?id.value():id.namespace()+"/"+id.value();
        Item helper=Item.byId(Key.of("show:kaleidoscope_tavern/drink/"+model+"/1"));if(helper!=null)return bottle(id, helper);
        Item item=Item.byId(id);if(item==null)return single(null);
        try {
            List<Part> placed=placed(item);
            return placed.isEmpty()?single(item):new Model(item,placed);
        }catch(IllegalArgumentException invalid){return single(item);}
    }
    private static List<Part> placed(Item item) {
        var behavior=item.getBehavior().orElse(null);if(behavior==null)return List.of();
        var blockItem=behavior.getFirst(BlockItem.class);
        var block=blockItem==null?null:CraftEngineBlocks.byId(blockItem.block());
        if(block!=null) {
            var renderers=block.defaultState().constantRenderers();
            if(renderers==null||renderers.length==0)return List.of();
            var parts=new ArrayList<Part>();
            for(var renderer:renderers) {
                if(!(renderer instanceof ItemDisplayBlockEntityElementConfig config)||config.hasCondition||config.tintSource!=null||config.billboard!=Billboard.FIXED||net.kaleidoscope.lib.api.runtime.ModulePlugin.module(KaleidoscopeTavernPlugin.class).context().craftEngine().renderHasOffset(config))return List.of();
                Item mesh=Item.byId(config.itemId);if(mesh==null)return List.of();
                parts.add(new Part(mesh,CabinetDisplayPose.placed(config.position,new Vector3f(.5f),config.translation,config.scale,
                        config.xRot,config.yRot,config.rotation,config.displayContext.id(),config.blockLight,config.skyLight)));
            }
            return List.copyOf(parts);
        }
        var furnitureItem=behavior.getFirst(FurnitureItem.class);
        var furniture=furnitureItem==null?null:CraftEngineFurniture.byId(furnitureItem.furniture());
        if(furniture==null)return List.of();
        var variant=furniture.getVariant("ground");if(variant==null)variant=furniture.anyVariant();
        var elements=variant.elementConfigs();if(elements.isEmpty())return List.of();
        var parts=new ArrayList<Part>();
        for(var element:elements) {
            if(!(element instanceof ItemDisplayFurnitureElementConfig config)||config.predicate!=ConditionalFurnitureElement.ALWAYS_VISIBLE||config.billboard!=Billboard.FIXED)return List.of();
            Item mesh=Item.byId(config.itemId);if(mesh==null)return List.of();
            parts.add(new Part(mesh,CabinetDisplayPose.placed(config.position,new Vector3f(0,.5f,0),config.translation,config.scale,
                    config.xRot,config.yRot,config.rotation,config.displayContext.id(),config.blockLight,config.skyLight)));
        }
        return List.copyOf(parts);
    }
}
