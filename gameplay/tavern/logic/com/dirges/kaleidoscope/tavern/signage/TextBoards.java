package com.dirges.kaleidoscope.tavern.signage;

import com.dirges.kaleidoscope.tavern.interior.BoardAnchors;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.util.PreparedPlayerOutput;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.entity.furniture.*;
import net.momirealms.craftengine.core.entity.furniture.behavior.*;
import net.momirealms.craftengine.core.entity.furniture.element.FurnitureElement;
import net.momirealms.craftengine.core.entity.furniture.hitbox.FurnitureHitBox;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.loot.LootContext;
import net.momirealms.craftengine.core.loot.entry.SingleItemLootEntryContainer;
import net.momirealms.craftengine.core.loot.function.LootFunctions;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.context.CommonConditions;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;

import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import java.time.Duration;
import java.util.*;
import java.util.function.Consumer;

/** Source board data and interactions, using CE elements and the standard vanilla dialog. */
public final class TextBoards implements AutoCloseable {
    private static final String PREFIX="kaleidoscope_tavern:";
    private static final Map<String,String> FLOWERS=flowers();
    private final KaleidoscopeTavernPlugin plugin;
    private volatile boolean closed;
    public TextBoards(KaleidoscopeTavernPlugin plugin){this.plugin=plugin;}
    private static Map<String,String> flowers(){
        var result=new HashMap<String,String>();
        for(String kind:List.of("allium","cornflower","peony","pink_petals","pitcher_plant","poppy","sunflower","torchflower","wither_rose"))result.put("minecraft:"+kind,kind);
        result.put("minecraft:short_grass","grass");result.put("minecraft:blue_orchid","orchid");result.put("minecraft:rose_bush","poppy");result.put("minecraft:dandelion","sunflower");result.put("minecraft:lilac","peony");
        for(String flower:List.of("azure_bluet","oxeye_daisy","lily_of_the_valley"))result.put("minecraft:"+flower,"azure_bluet");
        for(String color:List.of("red","orange","white","pink"))result.put("minecraft:"+color+"_tulip","tulip");return Map.copyOf(result);
    }
    public static String transformed(String item){String kind=FLOWERS.get(item);return kind==null?null:PREFIX+kind+"_sandwich_board";}
    public static Board board(Furniture furniture){return furniture.controller.get(Board.class,furniture.id().asString().equals(PREFIX+"chalkboard")?1:0);}
    private boolean active(){return !closed&&plugin.isEnabled()&&!CraftEngine.instance().isReloading();}
    public FurnitureBehaviorTemplate template(FurnitureDefinition definition){return new FurnitureBehaviorTemplate(definition){@Override public FurnitureController createController(Furniture furniture){return new Board(furniture);}};}
    public final class Board extends FurnitureController {
        private SignTextState data=SignTextState.EMPTY;
        private final boolean sandwich;
        private final BoardTextElement text;
        private final SignBodyDisplay body;
        private final BoardAnchors anchor;
        private boolean savedAnchor;
        private long revision;
        private boolean busy;
        Board(Furniture furniture){super(furniture);sandwich=furniture.id().value().endsWith("_sandwich_board");text=new BoardTextElement(furniture);body=sandwich?new SignBodyDisplay(furniture):null;anchor=sandwich?new BoardAnchors(plugin,furniture,this::output):null;}
        public boolean stageAnchor(){return true;}
        public boolean suppressFurnitureDrop(){return anchor != null && anchor.suppressFurnitureDrop();}
        private Item dropItem(){return anchor == null ? output() : anchor.furnitureDrop();}
        public void anchorRemoved(){savedAnchor=false;furniture.setUnsaved();}
        public SignTextState data(){return data;}
        private Entity entity(){return (Entity)furniture.metaDataEntity.platformEntity();}
        private Location location(){return ((BukkitFurniture)furniture).location();}
        private boolean owned(){return active()&&Bukkit.isOwnedByCurrentRegion(entity())&&furniture.isValid();}
        private boolean ready(Player player){return owned()&&Bukkit.isOwnedByCurrentRegion(player)&&Bukkit.getPlayer(player.getUniqueId())==player&&player.isValid()&&!player.isDead()&&player.getGameMode()!=GameMode.SPECTATOR&&player.getWorld()==location().getWorld()&&player.getLocation().distanceSquared(location())<=64;}
        private boolean permitted(Player player){return ready(player)&&com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,location())&&ready(player);}
        private boolean large(){var variant=furniture.currentVariant();return !sandwich&&variant!=null&&(variant.name().endsWith("left")||variant.name().endsWith("middle")||variant.name().endsWith("right"));}
        private int maximum(){return sandwich?320:large()?1500:350;}
        private Component editorTitle() {
            Item source = furniture.sourceItem();
            if (source != null && source.platformItem() instanceof ItemStack stack && stack.hasItemMeta()) {
                var meta = stack.getItemMeta();
                if (meta.hasDisplayName()) return meta.displayName();
                if (meta.hasItemName()) return meta.itemName();
            }
            return Component.text(sandwich ? "展板" : "黑板");
        }
        private String itemId(){Item source=furniture.sourceItem();return source!=null&&source.id()!=null?source.id().asString():furniture.id().asString();}
        private void rebuild(){text.rebuild(data,sandwich,large());if(body!=null)body.rebuild(itemId());}
        @Override public void gatherElements(Consumer<FurnitureElement> consumer){rebuild();if(body!=null)consumer.accept(body);consumer.accept(text);}
        @Override public void onLoad(){
            rebuild();
            if(anchor!=null&&(savedAnchor||anchor.installed())){
                long activation=plugin.activation(),generation=plugin.contentGeneration();
                net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(entity()).run(plugin,task->{
                    if(owned()&&plugin.activation()==activation&&plugin.contentGeneration()==generation)anchor.load(true);
                },null);
            }
        }
        @Override public void onUnload(){revision++;if(anchor!=null)anchor.unload();}
        @Override public void preRemove(net.momirealms.craftengine.core.entity.player.Player player){if(anchor!=null)anchor.remove();}
        @Override public void onVariantChange(FurnitureVariant previous){rebuild();}
        // The release branch of CE 26.12 calls this instead of onVariantChange.
        public void onVariantLoad(){rebuild();}
        @Override public void loadCustomData(CompoundTag tag){data=SignTextState.hasData(tag)?SignTextState.read(tag):SignTextState.read(furniture.sourceItem());savedAnchor=tag.getBoolean("physical_board",false);revision++;}
        @Override public void loadCustomDataFromItem(Item item){data=SignTextState.read(item);revision++;rebuild();}
        @Override public void saveCustomData(CompoundTag tag){data.save(tag);if(anchor!=null&&anchor.installed())tag.putBoolean("physical_board",true);else tag.remove("physical_board");}
        public Item output(){Item source=furniture.sourceItem();if(source==null)source=furniture.buildNewFurnitureItem();if(source==null)return null;Item result=source.copyWithCount(1);data.write(result);return result;}
        private boolean apply(SignTextState next,Item item){
            if(!owned())return false;SignTextState before=data;Item original=furniture.sourceItem();
            boolean firstText=!text.initialized();
            try{
                data=next;
                data.write(item);
                furniture.setSourceItem(item);
                rebuild();
                furniture.setUnsaved();
                revision++;
                if(firstText && text.initialized()){
                    // A blank chalkboard had no text entity for existing viewers.
                    for(var viewer:furniture.trackedBy())text.show(viewer);
                }else furniture.refreshElements();
                return true;
            }
            catch(RuntimeException|LinkageError error){data=before;furniture.setSourceItem(original);try{rebuild();furniture.refreshElements();}catch(RuntimeException|LinkageError rollback){error.addSuppressed(rollback);}throw error;}
        }
        private Item changeStyle(String id){
            Item result=Item.byId(Key.of(id));if(result==null)return null;result=result.copyWithCount(1);
            Item source=furniture.sourceItem();if(source!=null){var before=((ItemStack)source.platformItem()).getItemMeta().clone();var next=((ItemStack)result.platformItem()).getItemMeta();if(before.hasDisplayName())next.displayName(before.displayName());if(before.hasLore())next.lore(before.lore());var values=before.getPersistentDataContainer();for(var key:new HashSet<>(values.getKeys()))if(key.getNamespace().equals("craftengine"))values.remove(key);values.copyTo(next.getPersistentDataContainer(),true);((ItemStack)result.platformItem()).setItemMeta(next);}
            return result;
        }
        @Override public InteractionResult useOnFurniture(FurnitureHitBox box,InteractEntityContext context){
            if(context.getPlayer()==null)return InteractionResult.PASS;Player player=(Player)context.getPlayer().platformPlayer();
            Furniture anchor=sandwich?furniture:plugin.chalkboards().textAnchor(furniture);Board target=anchor==null?null:board(anchor);
            if(target==null||!target.permitted(player))return InteractionResult.FAIL;
            if(sandwich&&context.isSecondaryUseActive()&&this.anchor.installed()){
                var hand=context.getHand();EquipmentSlot slot=hand==net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND?EquipmentSlot.HAND:EquipmentSlot.OFF_HAND;
                var held=player.getInventory().getItem(slot);
                if(bucket(held))return forwardBucket(context);
                if(slot==EquipmentSlot.HAND&&held.isEmpty()&&bucket(player.getInventory().getItemInOffHand())){
                    var off=net.momirealms.craftengine.core.entity.player.InteractionHand.OFF_HAND;var hit=context.getClickLocation();
                    var event=new net.momirealms.craftengine.bukkit.api.event.FurnitureInteractEvent(player,(BukkitFurniture)furniture,off,new Location(player.getWorld(),hit.x,hit.y,hit.z),box);
                    if(!event.callEvent())return InteractionResult.FAIL;
                    return forwardBucket(new InteractEntityContext(context.getPlayer(),off,context.getHitResult(),context.getTarget()));
                }
            }
            return target.interact(player,context.getHand()==net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND?EquipmentSlot.HAND:EquipmentSlot.OFF_HAND);
        }
        private boolean bucket(ItemStack item){return item.getType()==Material.BUCKET||item.getType()==Material.WATER_BUCKET;}
        private InteractionResult forwardBucket(InteractEntityContext context){
            if(busy)return InteractionResult.FAIL;busy=true;
            try{var result=anchor.forwardBucket(context);return result==InteractionResult.PASS?InteractionResult.SUCCESS_AND_CANCEL:result;}finally{busy=false;}
        }
        private InteractionResult interact(Player player,EquipmentSlot hand){
            if(busy||!ready(player))return InteractionResult.FAIL;
            ItemStack held=player.getInventory().getItem(hand).clone();String style=sandwich?transformed(Items.id(held)):null;
            SignTextState next=data;Item output=null;String sound=null;
            if(style!=null&&!style.equals(itemId())){output=changeStyle(style);sound="minecraft:block.grass.place";}
            else {
                if(data.waxed()){sound(player,"minecraft:block.sign.waxed_interact_fail");return InteractionResult.SUCCESS_AND_CANCEL;}
                String material=held.getType().name();
                if(material.endsWith("_DYE"))next=data.dye(DyeColor.valueOf(material.substring(0,material.length()-4)).getWoolData());
                else if(held.getType()==Material.GLOW_INK_SAC)next=data.glow(true);
                else if(held.getType()==Material.INK_SAC)next=data.glow(false);
                else if(held.getType()==Material.HONEYCOMB)next=data.wax();
                if(!next.equals(data)){output=output();sound=material.endsWith("_DYE")?"minecraft:item.dye.use":held.getType()==Material.GLOW_INK_SAC?"minecraft:item.glow_ink_sac.use":held.getType()==Material.INK_SAC?"minecraft:item.ink_sac.use":"minecraft:item.honeycomb.wax_on";}
            }
            if(output==null){if(style!=null&&!style.equals(itemId()))return InteractionResult.FAIL;edit(player);return InteractionResult.SUCCESS_AND_CANCEL;}
            long version=revision;SignTextState changed=next;Item result=output;boolean wax=!data.waxed()&&next.waxed();String effect=sound;
            busy=true;try{
                ItemStack remaining=player.getGameMode()==GameMode.CREATIVE?held:held.asQuantity(held.getAmount()-1);
                if(PreparedPlayerOutput.replaceHand(player,hand,held,remaining,List.of(),plugin,()->ready(player)&&revision==version,()->ready(player)&&revision==version&&apply(changed,result))){sound(player,effect);if(wax)location().getWorld().spawnParticle(Particle.WAX_ON,location().clone().add(0,1,0),10,.5,.2,.5,.1);}
            }finally{busy=false;}
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        public InteractionResult interactBlock(Player player,EquipmentSlot hand){return permitted(player)?interact(player,hand):InteractionResult.FAIL;}
        private void sound(Player player,String sound){location().getWorld().playSound(location(),sound,SoundCategory.BLOCKS,1,1);}
        private void edit(Player player){
            long version=revision,generation=plugin.contentGeneration(),activation=plugin.activation();int limit=maximum();
            com.dirges.kaleidoscope.runtime.util.BoardEditors.open(plugin,player,editorTitle(),data.text(),data.alignment().name(),limit,(value,align)->{
                SignTextState.Alignment alignment;try{alignment=SignTextState.Alignment.valueOf(align);}catch(IllegalArgumentException bad){return;}
                net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin,task->{if(!active()||plugin.contentGeneration()!=generation||plugin.activation()!=activation||revision!=version||data.waxed()||!permitted(player)||busy)return;Item item=output();if(item!=null)apply(data.edit(value,alignment,limit),item);},null);
            });
        }
    }
    public static final class Drops extends SingleItemLootEntryContainer {
        public Drops(ConfigSection section){super(section.getNonNullIdentifier("item"),section.getList(ConfigKeys.of("condition(s)"),CommonConditions::fromConfig),section.getList("functions",LootFunctions::fromConfig),section.getInt("weight",1),section.getInt("quality"));}
        @Override protected void createItem(Consumer<Item> consumer,LootContext context){
            var furniture=context.getOptionalParameter(DirectContextParameters.FURNITURE);
            Board board=furniture.isEmpty()?null:board(furniture.get());
            if(board==null){super.createItem(consumer,context);return;}
            Item output=board.dropItem();
            if(output!=null)consumer.accept(output);
        }
    }
    @Override public void close(){closed=true;BoardAnchors.clear(plugin);}
}
