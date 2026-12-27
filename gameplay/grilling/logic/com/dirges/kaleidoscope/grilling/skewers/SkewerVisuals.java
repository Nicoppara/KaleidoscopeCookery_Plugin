package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.runtime.plugin.RetainingSectionParser;
import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.inventory.ItemStack;
import org.bukkit.NamespacedKey;
import org.bukkit.Color;
import org.bukkit.persistence.PersistentDataType;
import com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes;
import com.dirges.kaleidoscope.runtime.item.component.CustomModelData;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

/** CE owns model selection; renderers request an immutable public visual only when their input changes. */
public final class SkewerVisuals extends RetainingSectionParser {
    private record View(Map<String,List<Key>> fixed,Key generated,Map<String,int[]> palettes,Map<String,Key> composed,Map<String,Integer> sources,String revision) { }
    private record Data(int shape,int source,List<Integer> colors) { }
    public record PlateData(List<Float> floats,List<String> strings,List<Integer> colors,String revision) { }
    private static final NamespacedKey REVISION=new NamespacedKey("kaleidoscope_grilling","visual_revision");
    private static final String PLATE_REVISION="plate-2:";
    private final KaleidoscopeGrillingPlugin plugin;
    private final LoadingStage stage=new LoadingStage("grilling skewer visuals");
    private View pending;
    private volatile View view;
    private boolean failed,reported;
    private static final int[] FALLBACK=new int[16];
    static {Arrays.fill(FALLBACK,SkewerColorGrid.FALLBACK);}
    public SkewerVisuals(KaleidoscopeGrillingPlugin plugin){this.plugin=plugin;}
    @Override public Key type(){return Key.of("kaleidoscope_grilling:skewer_visuals");}
    @Override public String[] sectionId(){return new String[]{type().asString()};}
    @Override public LoadingStage loadingStage(){return stage;}
    @Override public List<LoadingStage> dependencies(){return List.of(LoadingStages.ITEM);}
    @Override public int count(){return pending==null?0:1;}
    @Override public void preProcess(){pending=null;failed=false;clearIdToPath();}
    @Override public void setErrorHandler(Consumer<ResourceException> handler){super.setErrorHandler(error->{failed=true;handler.accept(error);});}
    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection data) {
        if(pending!=null)throw new IllegalArgumentException("Duplicate skewer visual profile");
        var fixed=new HashMap<String,List<Key>>();var models=data.getNonNullSection("fixed");
        for(String item:models.keySet()){Key.of(item);var values=models.getStringList(item).stream().map(Key::of).toList();if(values.size()!=6)throw new IllegalArgumentException("Fixed skewers require six stages");fixed.put(item,values);}
        var palettes=new HashMap<String,int[]>();var colors=data.getNonNullSection("palettes");
        for(String item:colors.keySet()){Key.of(item);var values=colors.getList(item,value->value.getAsInt());if(values.size()!=16||values.stream().anyMatch(color->color<0||color>0xFFFFFF))throw new IllegalArgumentException("Skewer sprite requires sixteen RGB cells");palettes.put(item,values.stream().mapToInt(Integer::intValue).toArray());}
        Key generated=data.getNonNullIdentifier("generated");var composed=new HashMap<String,Key>();var sources=new HashMap<String,Integer>();
        var compositions=data.getSection("composed");if(compositions!=null)for(String item:compositions.keySet()){Key.of(item);composed.put(item,compositions.getNonNullIdentifier(item));}
        else {composed.put("kaleidoscope_grilling:secret_skewer",generated);composed.put("kaleidoscope_grilling:raw_secret_skewer",generated);}
        var failures=data.getSection("failed_sources");if(failures!=null)for(String item:failures.keySet()){Key.of(item);int value=failures.getInt(item);if(value<1||value>31)throw new IllegalArgumentException("Invalid failed skewer source");sources.put(item,value);}
        pending=new View(Map.copyOf(fixed),generated,Map.copyOf(palettes),Map.copyOf(composed),Map.copyOf(sources),revision(data));
    }
    private static String revision(ConfigSection data){try{return "held-2:"+HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(data.toValue().value().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException error){throw new IllegalStateException(error);}}
    private static String cache(View view,long generation){return view.revision+"@"+generation;}
    @Override public void postProcess(){if(!failed&&pending!=null)view=pending;else plugin.getLogger().warning("Skewer visual reload failed; retaining previous source models and palettes.");}
    public boolean refresh(ItemStack stack){
        View current=view;if(current==null||stack==null||stack.isEmpty())return false;
        boolean plate=com.dirges.kaleidoscope.runtime.item.component.Components.has(stack,DataComponentTypes.CONTAINER)&&SkewerPlateData.plate(stack);
        if(!plate&&!SkewerData.visualData(stack))return false;
        String token=cache(current,plugin.contentGeneration()),expected=plate?PLATE_REVISION+token:token;
        if(expected.equals(stack.getPersistentDataContainer().get(REVISION,PersistentDataType.STRING)))return false;
        if(!plate)return apply(stack);
        try{var updated=SkewerPlateData.write(stack,SkewerPlateData.read(stack,plugin),plugin);stack.setItemMeta(updated.getItemMeta());}
        catch(IllegalArgumentException invalid){report(invalid);com.dirges.kaleidoscope.runtime.util.ItemData.edit(stack,data->data.set(REVISION,PersistentDataType.STRING,expected));}
        return true;
    }
    public PlateData plateData(List<ItemStack> stacks,long generation) {
        if(stacks.size()>SkewerPlateModel.CAPACITY)throw new IllegalArgumentException("Too many plated skewers");
        View current=view;var parts=new ArrayList<Data>(stacks.size());
        for(var stack:stacks){
            Data part=new Data(0,0,List.of());
            if(current!=null&&current.composed.containsKey(Items.id(stack)))try{part=metadata(current,stack,SkewerData.secret(stack)&&SkewerData.cooked(stack)?4:0);}catch(IllegalArgumentException invalid){report(invalid);}
            parts.add(part);
        }
        return new PlateData(SkewerPlateModel.modelFloats(parts.stream().map(Data::source).toList()),SkewerPlateModel.modelStrings(stacks.stream().map(Items::id).toList(),parts.stream().map(Data::shape).toList()),SkewerPlateModel.modelColors(parts.stream().map(Data::colors).toList()),current==null?"":PLATE_REVISION+cache(current,generation));
    }
    public void markPlate(ItemStack stack,PlateData data){com.dirges.kaleidoscope.runtime.util.ItemData.edit(stack,tags->tags.set(REVISION,PersistentDataType.STRING,data.revision));}
    public boolean apply(ItemStack stack) {
        View current=view;if(current==null||!current.composed.containsKey(Items.id(stack)))return false;
        String token=cache(current,plugin.contentGeneration());
        try {
            var data=metadata(current,stack,SkewerData.secret(stack)&&SkewerData.cooked(stack)?4:0);
            var definition=Item.byId(Key.of(Items.id(stack)));
            if(definition!=null){
                var expected=com.dirges.kaleidoscope.runtime.item.component.Components.get(((ItemStack)definition.platformItem()),DataComponentTypes.CONSUMABLE);var previous=com.dirges.kaleidoscope.runtime.item.component.Components.get(stack,DataComponentTypes.CONSUMABLE);
                if(expected!=null&&(previous==null||previous.consumeSeconds()==1.25f||previous.consumeSeconds()==1.6f))com.dirges.kaleidoscope.runtime.item.component.Components.set(stack,DataComponentTypes.CONSUMABLE,previous==null?expected:previous.toBuilder().consumeSeconds(expected.consumeSeconds()).build());
            }
            if(SkewerData.secret(stack)&&com.dirges.kaleidoscope.runtime.item.component.Components.get(stack,DataComponentTypes.FOOD)==null){var described=stack.clone();SkewerData.updateFood(described);com.dirges.kaleidoscope.runtime.item.component.Components.set(stack,DataComponentTypes.FOOD,com.dirges.kaleidoscope.runtime.item.component.Components.get(described,DataComponentTypes.FOOD));}
            var previous=com.dirges.kaleidoscope.runtime.item.component.Components.get(stack,DataComponentTypes.CUSTOM_MODEL_DATA);var builder=CustomModelData.customModelData();
            builder.addFloats(SkewerModelState.prefix(previous==null?List.of():previous.floats(),List.of((float)data.shape,(float)data.source)));
            if(previous!=null){builder.addFlags(previous.flags());builder.addStrings(previous.strings());}
            var colors=previous==null?List.<Color>of():previous.colors();
            builder.addColors(data.colors.isEmpty()?colors:SkewerModelState.prefix(colors,data.colors.stream().map(Color::fromRGB).toList()));
            com.dirges.kaleidoscope.runtime.item.component.Components.set(stack,DataComponentTypes.CUSTOM_MODEL_DATA,builder.build());
        }catch(IllegalArgumentException invalid){report(invalid);}
        // Cache malformed legacy visuals too; real food data stays intact and a pack reload retries them.
        com.dirges.kaleidoscope.runtime.util.ItemData.edit(stack,data->data.set(REVISION,PersistentDataType.STRING,token));return true;
    }
    private void report(IllegalArgumentException invalid){if(!reported){reported=true;plugin.getLogger().log(java.util.logging.Level.WARNING,"Invalid skewer visual data; retaining the original food",invalid);}}
    public Item display(ItemStack stack){return display(stack,SkewerData.secret(stack)&&SkewerData.cooked(stack)?2:0,0);}
    public Item recipeIcon(ItemStack stack){
        try{
            if(!SkewerData.secret(stack)){String id=Items.id(stack);return id.startsWith("kaleidoscope_grilling:")?Item.byId(Key.of("show:kaleidoscope_grilling/recipe_icon/"+id.split(":",2)[1])):null;}
            View current=view;if(current==null||SkewerData.raw(stack).isEmpty())return null;
            var icon=Item.byId(Key.of("show:kaleidoscope_grilling/recipe_icon/custom"));if(icon==null)return null;
            var data=metadata(current,stack,SkewerData.cooked(stack)?4:0);
            com.dirges.kaleidoscope.runtime.item.component.Components.nativeValue(icon.minecraftItem(),"minecraft:custom_model_data",Map.of("floats",List.of((float)data.shape,(float)data.source),"colors",data.colors));return icon;
        }catch(IllegalArgumentException invalid){report(invalid);return null;}
    }
    public Item display(ItemStack stack,int phase,int flips) {
        try{return build(stack,phase,flips);}catch(IllegalArgumentException invalid){
            report(invalid);
            return Item.byId(Key.of(Items.id(stack)));
        }
    }
    private Item build(ItemStack stack,int phase,int flips) {
        View current=view;if(current==null)return Item.byId(Key.of(Items.id(stack)));int stage=SkewerModelState.stage(phase,flips);String id=Items.id(stack);
        if(!current.composed.containsKey(id)) {
            String modelId=id;if(phase==2){
                ItemStack custom=com.dirges.kaleidoscope.grilling.skewers.SkewerCompatApi.customCookedResult(stack);
                if(!custom.isEmpty())return net.momirealms.craftengine.bukkit.util.ItemStackUtils.wrap(custom);
                String cooked=plugin.skewers().cookedResult(id);if(!cooked.isEmpty())modelId=cooked;
            }
            var models=current.fixed.get(modelId);if(models!=null)return Item.byId(models.get(phase==2?0:stage));
            return Item.byId(Key.of(modelId));
        }
        var data=metadata(current,stack,stage);Item item=Item.byId(current.composed.get(id));if(item==null)return null;
        com.dirges.kaleidoscope.runtime.item.component.Components.nativeValue(item.minecraftItem(),"minecraft:custom_model_data",Map.of("floats",List.of((float)data.shape,(float)data.source),"colors",data.colors));
        return item;
    }
    private Data metadata(View current,ItemStack stack,int stage) {
        var data=SkewerData.visualIngredients(stack,stage);var ingredients=data.ingredients();String id=Items.id(stack);
        int shape=SkewerModelState.state(id,ingredients.size(),SkewerData.variants(stack));
        if(SkewerData.failed(stack))return new Data(shape,current.sources.getOrDefault(SkewerData.failedSource(stack),0),List.of());
        var palettes=ingredients.stream().map(ingredient->current.palettes.getOrDefault(Items.id(ingredient),FALLBACK)).toList();
        // The second float selects a failure source only on failed items; assembled items use it for GUI masks.
        int gui=SkewerGui.state(SkewerData.raw(stack).stream().map(Items::id).toList(),SkewerData.variants(stack),ingredients.size());
        return new Data(shape,gui,SkewerGui.colors(SkewerColorGrid.colors(palettes,stage,data.hasCooked()),ingredients.size()));
    }
}
