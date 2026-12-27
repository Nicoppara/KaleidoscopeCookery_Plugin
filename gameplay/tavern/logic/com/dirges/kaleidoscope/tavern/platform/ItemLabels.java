package com.dirges.kaleidoscope.tavern.platform;

import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import com.dirges.kaleidoscope.tavern.lighting.StringLightRules;
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes;
import com.dirges.kaleidoscope.runtime.item.component.ItemUseAnimation;
import org.yaml.snakeyaml.*;
import org.yaml.snakeyaml.nodes.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.ZipInputStream;

/** Missing labels/use components are repaired without replacing quality, contents or renamed items. */
public final class ItemLabels implements Listener {
    private static final Set<String> JUICE = Set.of("grape_bucket","ice_grape_bucket","gold_grape_bucket","green_grape_bucket","sweet_berries_bucket","glow_berries_bucket");
    private static final Map<Object,ItemStack> TEMPLATES = new java.util.concurrent.ConcurrentHashMap<>();
    private final KaleidoscopeTavernPlugin plugin;
    private final long activation;
    public ItemLabels(KaleidoscopeTavernPlugin plugin){this.plugin=plugin;activation=plugin.activation();}
    private boolean active(){return plugin.isEnabled()&&plugin.activation()==activation;}
    private static boolean owned(String id){return id.startsWith("kaleidoscope_tavern:")||id.startsWith("show:kaleidoscope_tavern/");}
    private static boolean juice(String id){return id.startsWith("kaleidoscope_tavern:")&&JUICE.contains(id.substring(id.indexOf(':')+1));}
    private static boolean candidate(ItemStack item){return item!=null&&!item.isEmpty()&&(item.getType()==Material.PAPER||item.getType()==Material.APPLE);}
    private ItemStack prepare(ItemStack original){
        if(!candidate(original))return null;
        var definition=CraftEngineItems.byItemStack(original);if(definition==null||!owned(definition.id().asString()))return null;
        if(original.getType()!=Material.PAPER)return null;
        var template=TEMPLATES.computeIfAbsent(definition,unused->definition.buildBukkitItem());
        ItemStack result=original.clone();var meta=result.getItemMeta();boolean changed=false;
        if(!meta.hasItemName()&&!meta.hasDisplayName()&&template.getItemMeta().hasItemName()){meta.itemName(template.getItemMeta().itemName());changed=true;}
        if(juice(definition.id().asString())&&!meta.hasLore()&&template.getItemMeta().hasLore()){meta.lore(template.getItemMeta().lore());changed=true;}
        if(changed)result.setItemMeta(meta);
        if(StringLightRules.light(definition.id().asString())&&!com.dirges.kaleidoscope.runtime.item.component.Components.has(original,DataComponentTypes.EQUIPPABLE)){
            var equipment=com.dirges.kaleidoscope.runtime.item.component.Components.get(template,DataComponentTypes.EQUIPPABLE);
            if(equipment!=null){com.dirges.kaleidoscope.runtime.item.component.Components.set(result,DataComponentTypes.EQUIPPABLE,equipment);changed=true;}
        }
        var expected=com.dirges.kaleidoscope.runtime.item.component.Components.get(template,DataComponentTypes.CONSUMABLE);var current=com.dirges.kaleidoscope.runtime.item.component.Components.get(original,DataComponentTypes.CONSUMABLE);
        if (definition.id().asString().equals("kaleidoscope_tavern:shaker")) {
            changed |= com.dirges.kaleidoscope.tavern.mixology.ShakerData.repairUse(result, plugin.brewingSettings().shaker().minimumIngredients());
        }
        boolean bucket=juice(definition.id().asString());
        if(expected!=null&&expected.animation()==ItemUseAnimation.DRINK&&expected.consumeSeconds()==1.6f){
            if(current==null&&bucket){com.dirges.kaleidoscope.runtime.item.component.Components.set(result,DataComponentTypes.CONSUMABLE,expected);changed=true;}
            else if(current!=null&&current.animation()==ItemUseAnimation.DRINK&&current.consumeSeconds()==1.6f){
                var next=current.toBuilder();boolean update=false;
                if(current.sound().asString().equals("minecraft:entity.generic.eat")&&!current.sound().equals(expected.sound())){next.sound(expected.sound());update=true;}
                if(current.hasConsumeParticles()&&!expected.hasConsumeParticles()){next.hasConsumeParticles(false);update=true;}
                if(update){com.dirges.kaleidoscope.runtime.item.component.Components.set(result,DataComponentTypes.CONSUMABLE,next.build());changed=true;}
            }
            if(bucket){
                var remainder=com.dirges.kaleidoscope.runtime.item.component.Components.get(template,DataComponentTypes.USE_REMAINDER);
                if(!com.dirges.kaleidoscope.runtime.item.component.Components.has(original,DataComponentTypes.USE_REMAINDER)&&remainder!=null){com.dirges.kaleidoscope.runtime.item.component.Components.set(result,DataComponentTypes.USE_REMAINDER,remainder);changed=true;}
                if(original.getMaxStackSize()==64&&original.getAmount()<=16&&template.getMaxStackSize()==16){com.dirges.kaleidoscope.runtime.item.component.Components.set(result,DataComponentTypes.MAX_STACK_SIZE,16);changed=true;}
            }
        }
        return changed?result:null;
    }
    private void slot(Player player,int slot){
        if(!active()||!Bukkit.isOwnedByCurrentRegion(player)||slot<0||slot>=player.getInventory().getSize())return;
        ItemStack current=player.getInventory().getItem(slot);if(!candidate(current))return;
        ItemStack original=current.clone(),fixed=prepare(original);if(fixed==null)return;
        if(active()&&Objects.equals(player.getInventory().getItem(slot),original))player.getInventory().setItem(slot,fixed);
    }
    private void scan(Player player){if(!active()||!Bukkit.isOwnedByCurrentRegion(player))return;for(int i=0;i<player.getInventory().getSize();i++)slot(player,i);}
    public void start(){TEMPLATES.clear();net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);for(Player player:Bukkit.getOnlinePlayers())net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin,task->scan(player),null);}
    @EventHandler public void join(PlayerJoinEvent event){net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(event.getPlayer()).run(plugin,task->scan(event.getPlayer()),null);}
    @EventHandler public void reload(net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent event){TEMPLATES.clear();for(Player player:Bukkit.getOnlinePlayers())net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(plugin,task->scan(player),null);}
    @EventHandler(priority=EventPriority.MONITOR) public void changed(PlayerInventorySlotChangeEvent event){
        if(!active())return;var item=event.getNewItemStack();if(!candidate(item))return;var definition=CraftEngineItems.byItemStack(item);if(definition==null||!owned(definition.id().asString()))return;
        int slot=event.getSlot();net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(event.getPlayer()).run(plugin,task->slot(event.getPlayer(),slot),null);
    }
    static Yaml yaml(){var loader=new LoaderOptions();loader.setProcessComments(true);var dumper=new DumperOptions();dumper.setProcessComments(true);return new Yaml(new org.yaml.snakeyaml.constructor.SafeConstructor(loader),new org.yaml.snakeyaml.representer.Representer(dumper),dumper,loader);}
    static Node load(Yaml yaml,String value)throws IOException{try{return yaml.compose(new StringReader(value));}catch(org.yaml.snakeyaml.error.YAMLException error){throw new IOException("Invalid item configuration; original retained",error);}}
    static Node child(Node parent,String name)throws IOException{if(!(parent instanceof MappingNode map))return null;Node found=null;for(NodeTuple pair:map.getValue())if(pair.getKeyNode() instanceof ScalarNode key&&key.getValue().equals(name)){if(found!=null)throw new IOException("Duplicate item configuration key: "+name);found=pair.getValueNode();}return found;}
    static MappingNode copy(MappingNode node){var copy=new MappingNode(node.getTag(),new ArrayList<>(node.getValue()),node.getFlowStyle());copy.setBlockComments(node.getBlockComments());copy.setInLineComments(node.getInLineComments());copy.setEndComments(node.getEndComments());return copy;}
    static void put(MappingNode map,String name,Node value){var entries=map.getValue();for(int i=0;i<entries.size();i++)if(entries.get(i).getKeyNode() instanceof ScalarNode key&&key.getValue().equals(name)){entries.set(i,new NodeTuple(key,value));return;}entries.add(new NodeTuple(new ScalarNode(Tag.STR,name,null,null,DumperOptions.ScalarStyle.PLAIN),value));}
}
