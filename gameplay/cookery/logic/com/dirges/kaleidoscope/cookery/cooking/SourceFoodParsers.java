package com.dirges.kaleidoscope.cookery.cooking;

import java.nio.file.Path;
import java.util.*;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;

/** Shared source-pack recipe formats used by the gameplay modules. */
final class SourceFoodParsers {
    private static final String[] SECTIONS={"pot_exact_foods","stock_exact_foods","conditional_exact_foods","source_fuzzy_foods","source_proportional_foods"};
    static final List<LoadingStage> STAGES=Arrays.stream(SECTIONS).map(name->new LoadingStage("cookery "+name)).toList();
    static void register() {
        for(int i=0;i<SECTIONS.length;i++) CraftEngine.instance().packManager().registerConfigSectionParser(new Parser(i));
    }
    private static final class Parser extends IdSectionConfigParser {
        private final int index;
        private int count;
        private KitchenIngredients ingredients;
        Parser(int index){this.index=index;}
        public Key type(){return Key.of("kaleidoscopecookery:"+SECTIONS[index]);}
        public String[] sectionId(){return new String[]{SECTIONS[index]};}
        public LoadingStage loadingStage(){return STAGES.get(index);}
        public List<LoadingStage> dependencies(){return List.of(FoodRecipeManager.RECIPE_LOAD_BEGIN,FoodRecipeManager.POT_FLEX_FOODS,FoodRecipeManager.STOCK_FLEX_FOODS,
                    com.dirges.kaleidoscope.cookery.kitchen.ItemTags.ITEM_TAGS);}
        public int count(){return count;}
        public void preProcess(){count=0;clearIdToPath();ingredients=KitchenIngredients.current();}
        public void postProcess(){ingredients=null;}
        public void setErrorHandler(java.util.function.Consumer<ResourceException> handler){super.setErrorHandler(FoodRecipeManager.trackRecipeLoadErrors(handler));}
        protected void parseSection(Pack pack,Path path,Key id,ConfigSection section){
            // CE may continue scanning after an irreversible module activation failed.
            if(FoodRecipeRegistry.instance().isClosed() || !section.getBoolean("enabled",true))return;
            if(index==3){
                var recipes=section.getSection("recipes");
                if(recipes!=null)for(String key:recipes.keySet())parse(Key.of(key),recipes.getSection(key),false);
            } else parse(id,section,true);
        }
        private void parse(Key id,ConfigSection section,boolean exact){
            ApplianceType appliance=index==0?ApplianceType.POT:index==1?ApplianceType.STOCKPOT
                    :ApplianceType.valueOf(section.getString("cook","pot").toUpperCase(Locale.ROOT));
            var slots=section.getStringList("ingredients").stream().map(ingredients::choices).toList();
            // An unavailable optional dependency disables the entire recipe, never a single slot.
            if (slots.isEmpty() || slots.stream().anyMatch(List::isEmpty)) return;
            var inputs=slots.stream().map(List::getFirst).toList();
            var liquids=section.getStringList("liquid").stream().map(Key::of).toList();
            String container=section.getString("carrier","");
            Key carrier=container.isBlank()||container.equals("minecraft:air")?null:Key.of(container);
            Key result=section.getNonNullIdentifier("result");
            if (ingredients.choices(result.asString()).isEmpty()
                    || carrier != null && ingredients.choices(carrier.asString()).isEmpty()) return;
            int time=section.getInt("cooking_time",0),stirs=section.getInt("stir_fry_count",0);
            if(section.getInt("count",1)!=1&&!exact)throw new IllegalArgumentException("Fuzzy source recipes currently produce one proportional serving");
            if(exact) {
                var recipe = new ExactFoodRecipe(id,result,appliance,inputs,liquids,carrier,section.getInt("count",1),time,stirs,
                        slots.stream().map(Set::copyOf).toList());
                if (index == 4) FoodRecipeRegistry.instance().registerProportional(recipe);
                else FoodRecipeRegistry.instance().registerExact(recipe);
            } else {
                var weights=new LinkedHashMap<Key,Integer>(); inputs.forEach(key->weights.merge(key,1,Integer::sum));
                var recipe=FlexFoodRecipe.of(id,result,appliance,weights,liquids,carrier,true,true,time,stirs,true);
                FoodRecipeRegistry.instance().registerFlex(recipe);FoodRecipeRegistry.instance().registerMenuFlex(recipe);
            }
            if ("kaleidoscopecookery:clay_pot_milk_tea".equals(result.asString()))
                ExactFoodRecipe.TEA_BAGS.forEach(key->ApplianceFoodRegistry.instance().register(appliance,key));
            var allowed = new LinkedHashSet<Key>();
            slots.forEach(allowed::addAll);
            ApplianceFoodRegistry.instance().registerAll(appliance, allowed);
            count++;
        }
    }
}
