package com.dirges.kaleidoscope.grilling.rack;

import com.dirges.kaleidoscope.runtime.plugin.RetainingSectionParser;
import com.dirges.kaleidoscope.grilling.pantry.OilPotData;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.inventory.ItemStack;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

public final class AdvancedRackItems extends RetainingSectionParser {
    private static final Set<String> SEASONINGS=Set.of("kaleidoscope_grilling:empty_seasoning_bottle","kaleidoscope_grilling:pending_seasoning","kaleidoscope_grilling:special_seasoning");
    private record Selector(Key id,boolean tag){boolean matches(Item item){return tag?item.hasPluginTag(id)||item.hasVanillaTag(id):id.equals(item.id());}}
    private record Profile(List<Selector> seasonings,List<Selector> tools) { }
    private final AddonPlugin plugin;
    private final LoadingStage stage=new LoadingStage("grilling rack items");
    private Profile pending;
    private volatile Profile profile;
    private boolean failed;
    public AdvancedRackItems(AddonPlugin plugin){this.plugin=plugin;}
    @Override public Key type(){return Key.of("kaleidoscope_grilling:rack_items");}
    @Override public String[] sectionId(){return new String[]{type().asString()};}
    @Override public LoadingStage loadingStage(){return stage;}
    @Override public List<LoadingStage> dependencies(){return List.of(LoadingStages.ITEM);}
    @Override public int count(){return pending==null?0:1;}
    @Override public void preProcess(){pending=null;failed=false;clearIdToPath();}
    @Override public void setErrorHandler(Consumer<ResourceException> handler){super.setErrorHandler(error->{failed=true;handler.accept(error);});}
    private static List<Selector> selectors(List<String> values){return values.stream().map(id->new Selector(Key.of(id.startsWith("#")?id.substring(1):id),id.startsWith("#"))).toList();}
    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection data){if(pending!=null)throw new IllegalArgumentException("Only one rack item profile is supported");pending=new Profile(selectors(data.getStringList("seasonings")),selectors(data.getStringList("tools")));}
    @Override public void postProcess(){if(!failed&&pending!=null)profile=pending;else plugin.getLogger().warning("Rack item reload failed; retaining previous rules.");}
    public boolean accepts(int slot,ItemStack stack) {
        Profile value=profile;if(value==null||stack==null||stack.isEmpty())return false;
        Item item=ItemStackUtils.wrap(stack);return RackSlotPolicy.accepts(slot,value.seasonings.stream().anyMatch(rule->rule.matches(item)),value.tools.stream().anyMatch(rule->rule.matches(item)));
    }
    private static boolean seasoning(ItemStack item){return SEASONINGS.contains(Items.id(item));}
    private static String logicalId(ItemStack item){String id=Items.id(item);return id.equals("kaleidoscopecookery:kitchen_shovel_has_oil")?"kaleidoscopecookery:kitchen_shovel_no_oil":id;}
    private static boolean tool(ItemStack item){
        boolean damageable=com.dirges.kaleidoscope.runtime.item.component.Components.has(item,com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes.MAX_DAMAGE)&&!com.dirges.kaleidoscope.runtime.item.component.Components.has(item,com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes.UNBREAKABLE);
        Integer damage=com.dirges.kaleidoscope.runtime.item.component.Components.get(item,com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes.DAMAGE);
        return damageable&&(item.getMaxStackSize()==1||damage!=null&&damage>0);
    }
    public static boolean sameCategory(ItemStack first,ItemStack second) {
        boolean oilA=OilPotData.pot(first),oilB=OilPotData.pot(second);
        return RackSlotPolicy.category(oilA,oilB,seasoning(first),seasoning(second),tool(first),tool(second),oilA&&oilB||logicalId(first).equals(logicalId(second)),first.isSimilar(second));
    }
}
