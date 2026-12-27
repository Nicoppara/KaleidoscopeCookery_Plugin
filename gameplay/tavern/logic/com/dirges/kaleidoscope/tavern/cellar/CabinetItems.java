package com.dirges.kaleidoscope.tavern.cellar;

import com.dirges.kaleidoscope.runtime.plugin.RetainingSectionParser;
import com.dirges.kaleidoscope.tavern.mixology.DrinkBehavior;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.behavior.*;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.inventory.ItemStack;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

/** Native bottle semantics plus source item/tag selectors, compiled once per CE reload. */
public final class CabinetItems extends RetainingSectionParser implements AutoCloseable {
    public enum Kind {NONE,NORMAL,IRREGULAR}
    private record Selector(Key id,boolean tag) {
        boolean matches(Item item){return tag?item.hasPluginTag(id)||item.hasVanillaTag(id):item.id().equals(id);}
    }
    private record Profile(boolean bottlesOnly,boolean normalRequiresBlock,List<Selector> normal,List<Selector> irregular,List<Selector> blocked,Map<Key,Key> displays) { }
    private final KaleidoscopeTavernPlugin plugin;
    private final LoadingStage stage=new LoadingStage("tavern cabinet items");
    private final Map<Key,Profile> pending=new LinkedHashMap<>();
    private volatile Map<Key,Profile> profiles=Map.of();
    private volatile long version;
    private volatile boolean closed;
    private boolean failed;
    public CabinetItems(KaleidoscopeTavernPlugin plugin){this.plugin=plugin;}
    public long version(){return version;}
    public boolean active(){return !closed&&plugin.isEnabled();}
    @Override public void close(){closed=true;}
    @Override public Key type(){return Key.of("kaleidoscope_tavern:cabinet_items");}
    @Override public String[] sectionId(){return new String[]{type().asString()};}
    @Override public LoadingStage loadingStage(){return stage;}
    @Override public List<LoadingStage> dependencies(){return List.of(LoadingStages.ITEM);}
    @Override public int count(){return pending.size();}
    @Override public void preProcess(){pending.clear();clearIdToPath();failed=false;}
    @Override public void setErrorHandler(Consumer<ResourceException> handler){super.setErrorHandler(error->{failed=true;handler.accept(error);});}
    private static List<Selector> selectors(List<String> values){return values.stream().map(value->new Selector(Key.of(value.startsWith("#")?value.substring(1):value),value.startsWith("#"))).toList();}
    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection data) {

        var displays=new HashMap<Key,Key>();var section=data.getSection("display_items");
        if(section!=null)for(String item:section.keySet())displays.put(Key.of(item),section.getNonNullIdentifier(item));
        pending.put(id,new Profile(data.getBoolean("bottles_only",false),data.getBoolean("normal_requires_block",true),selectors(data.getStringList("normal")),selectors(data.getStringList("irregular")),selectors(data.getStringList("blocked")),Map.copyOf(displays)));
    }
    @Override public void postProcess(){if(!failed){profiles=Map.copyOf(pending);version++;}else plugin.getLogger().warning("Cabinet rules reload failed; keeping previous item rules.");}
    public Kind kind(Key profileId,ItemStack stack) {
        Profile profile=profiles.get(profileId);if(profile==null||!active()||CraftEngine.instance().isReloading()||stack==null||stack.isEmpty())return Kind.NONE;
        Item item=ItemStackUtils.wrap(stack);var behaviors=item.getBehavior().orElse(null);
        var placed=behaviors==null?null:behaviors.getFirst(BlockItem.class);
        var block=CraftEngineBlocks.byId(placed==null?item.id():placed.block());
        var drink=block==null?null:block.defaultState().behavior().getFirst(DrinkBehavior.class);
        if(profile.bottlesOnly&&(drink==null||!drink.bottled))return Kind.NONE;
        if(drink!=null&&drink.bottled&&profile.blocked.stream().anyMatch(rule->rule.matches(item)))return Kind.NONE;
        boolean blockLike=stack.getType().isBlock()||placed!=null||block!=null||behaviors!=null&&behaviors.getFirst(FurnitureItem.class)!=null;
        if(blockLike&&profile.irregular.stream().anyMatch(rule->rule.matches(item)))return Kind.IRREGULAR;
        if(drink!=null&&drink.bottled||(!profile.normalRequiresBlock||blockLike)&&profile.normal.stream().anyMatch(rule->rule.matches(item)))return Kind.NORMAL;
        return Kind.NONE;
    }
    public Key display(Key profile,Key item){var value=profiles.get(profile);return value==null?null:value.displays.get(item);}
    public boolean bottle(ItemStack stack) {
        if(stack==null||stack.isEmpty())return false;Item item=ItemStackUtils.wrap(stack);var behavior=item.getBehavior().orElse(null);
        var placed=behavior==null?null:behavior.getFirst(BlockItem.class);var block=CraftEngineBlocks.byId(placed==null?item.id():placed.block());
        var drink=block==null?null:block.defaultState().behavior().getFirst(DrinkBehavior.class);return drink!=null&&drink.bottled;
    }
}
