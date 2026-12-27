import java.util.*;
import java.lang.reflect.*;
import java.nio.file.*;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;

/** Recipe and menu regression probe for the isolated, local development server. No game mutations. */
public class RecipeReview extends JavaPlugin implements CommandExecutor {
    @Override public void onEnable(){getCommand("recipereview").setExecutor(this);}
    Object field(Object host, String n) throws Exception {
        Field f=host.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(host);
    }
    Object get(Object host, String n) throws Exception {return host.getClass().getMethod(n).invoke(host);}
    Class<?> type(String name) throws Exception {
        var plugin=Bukkit.getPluginManager().getPlugin("KaleidoscopeLib");
        var loaders=new LinkedHashSet<ClassLoader>();
        for(var listener:HandlerList.getRegisteredListeners(plugin)) {
            Class<?> impl=listener.getListener().getClass();
            if(impl.getName().contains("cookery"))loaders.add(impl.getClassLoader());
        }
        loaders.add(plugin.getClass().getClassLoader());
        for(var loader:loaders)try{return Class.forName("com.dirges.kaleidoscope.cookery.cooking."+name,false,loader);}catch(ClassNotFoundException ignored){}
        throw new ClassNotFoundException(name+" in "+loaders.size()+" module loaders");
    }
    @Override public boolean onCommand(CommandSender s,Command cmd,String label,String[] args){
        try{inspect();}catch(Throwable problem){getLogger().log(java.util.logging.Level.SEVERE,"RECIPE_REVIEW_FAIL",problem);}
        return true;
    }
    List<Key> keys(String value) {
        var ret=new ArrayList<Key>();
        for(String token:value.split(" ")){
            String[] parts=token.split("\\*");var key=Key.of(parts[0]);
            ret.addAll(Collections.nCopies(parts.length==2?Integer.parseInt(parts[1]):1,key));
        }
        return ret;
    }
    void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
    void checkOutput(String name, Object result, String expected) throws Exception {
        var outputs = new ArrayList<String>();
        for (Object out : (List<?>) get(result, "outputs"))
            outputs.add(get(out,"key")+"*"+get(out,"count"));
        if (!expected.equals(String.join(" ",outputs))) throw new AssertionError(name+" expected "+expected+"; got "+result);
        require(get(result,"matched").equals(!expected.isEmpty()), name+" matched");
    }
    void menus() throws Exception {
        var plugin=Bukkit.getPluginManager().getPlugin("KaleidoscopeLib");
        var categories=(Map<?,?>)field(field(plugin,"recipeMenus"),"categories");
        int seen=0, options=0, conversions=0;
        for(String module:List.of("chinesefood","end","nether","worldliquor")) {
            var registration=categories.get(module+":recipes");
            require(registration!=null, "Missing menu "+module);
            var category=(net.kaleidoscope.lib.api.recipe.RecipeMenuService.Category)field(registration,"category");
            var items=category.entries().apply(null);
            Set<String> ids=new HashSet<>();
            for(var item:items) {
                require(ids.add(item.id()),"duplicate menu key "+item.id());
                require(!item.id().contains(":optional/"),"inactive dependency in menu "+item.id());
                var display=item.icon().apply(null);
                var detail=item.preview().apply(null);
                require(display!=null && !display.isEmpty() && detail.result()!=null && !detail.result().isEmpty()
                        && detail.process()!=null && !detail.process().isEmpty(), "blank menu entry "+item.id());
                require(!detail.ingredients().isEmpty(),"no inputs for "+item.id());
                if(item.id().startsWith("kaleidoscope_chinesefood:freezer/")) conversions++;
                for(var slot:detail.ingredients()) {
                    for(var choice:slot) require(choice!=null&&!choice.isEmpty(),"empty choice "+item.id());
                    options+=slot.size();
                }
                if(item.id().equals("kaleidoscope_world_liquor:ice")) {
                    require(detail.ingredients().getFirst().getFirst().getType()==org.bukkit.Material.WATER_BUCKET
                            && detail.result().getAmount()==3,"ice preview did not use a water bucket");
                }
                if(item.id().endsWith("/chorus_pasta")) require(detail.ingredients().stream().anyMatch(
                        slot->slot.size()>=2),"no chorus alternatives");
                if(item.id().endsWith("pressing_tub/crimson_bucket"))
                    require(detail.ingredients().size()==8&&detail.containers().size()==1,"pressing batch menu");
                seen++;
            }
            getLogger().info("MENU_RENDER "+module+" "+items.size());
        }
        require(conversions==5,"freezer conversions "+conversions);
        require(seen==461,"menu entry count "+seen);
        getLogger().info("MENU_RENDER_PASS entries="+seen+" ingredientOptions="+options+" freezer="+conversions);
    }
    void inspect() throws Exception {
        Class<?> klass=type("FoodRecipeRegistry");
        Class<?> app=Class.forName("com.dirges.kaleidoscope.cookery.cooking.ApplianceType",false,klass.getClassLoader());
        Object registry=klass.getMethod("instance").invoke(null);
        var ext = Class.forName("com.dirges.kaleidoscope.cookery.kitchen.KitchenExtension",false,klass.getClassLoader());
        var ex = ext.getMethod("active").invoke(null);
        var mp = Class.forName("net.kaleidoscope.lib.api.runtime.ModulePlugin",false,klass.getClassLoader());
        var ce = mp.getMethod("enabled",String.class);
        var bare=klass.getMethod("findChoppingByInput",Key.class).invoke(registry,Key.of("minecraft:beef"));
        getLogger().info("RECIPE_EXTENSION "+ex.getClass().getName()+" active="+ce.invoke(null,"KaleidoscopeCookeryPlugin")+" beef="+bare);
        if(ex.getClass().getName().endsWith("CookeryIntegration")) {
           var parser=field(ex,"choppingOverrides");
           getLogger().info("RECIPE_OVERRIDE "+field(parser,"profiles"));
        }
        var entries=(List<?>)field(field(registry,"published"),"exactRecipes");
        if(entries.isEmpty())throw new IllegalStateException("Empty registry");
        List<String> lines=new ArrayList<>();
        for(var recipe:entries){
            lines.add(get(recipe,"id")+"\t"+get(recipe,"cook")+"\t"+get(recipe,"result")+"\t"+get(recipe,"ingredients")+"\t"+get(recipe,"liquids")+"\t"+get(recipe,"count")+"\t"+get(recipe,"cookingTime")+"\t"+get(recipe,"stirFryCount"));
        }
        Files.write(Path.of("recipe-review.tsv"),lines);
        Method plan=klass.getMethod("planFlex",app,List.class,Key.class,int.class,long.class);
        for(String sample:List.of(
            "beef4 POT - minecraft:beef*4",
            "douzhi3 STOCKPOT minecraft:water_bucket minecraft:melon_seeds*3",
            "douzhi1 STOCKPOT minecraft:water_bucket minecraft:torchflower_seeds",
            "croaker STOCKPOT kaleidoscope_chinesefood:yellow_croaker_bucket kaleidoscopecookery:lettuce*3",
            "croakerTofu STOCKPOT kaleidoscope_chinesefood:yellow_croaker_bucket kaleidoscopecookery:lettuce*2 kaleidoscopecookery:flour*2",
            "beef9 POT - minecraft:beef*9",
            "corn6 STOCKPOT minecraft:water_bucket minecraft:carrot*2 minecraft:porkchop*2 minecraft:bone*2",
            "cornID STOCKPOT minecraft:water_bucket culturaldelights:corn*2 minecraft:carrot*2 kaleidoscope_nether:ham*2 minecraft:bone*2",
            "cornLiteral STOCKPOT minecraft:water_bucket #c:crops/corn*2 minecraft:carrot*2 kaleidoscope_nether:ham*2 minecraft:bone*2",
            "ghast1 STOCKPOT minecraft:water_bucket minecraft:ghast_tear",
            "ghast9 STOCKPOT minecraft:water_bucket minecraft:ghast_tear*8 kaleidoscope_nether:star_dust",
            "seed POT - kaleidoscope_end:chorus_seed*3 kaleidoscopecookery:raw_noodles*3",
            "fruit POT - minecraft:chorus_fruit*3 kaleidoscopecookery:raw_noodles*3",
            "mixed POT - minecraft:chorus_fruit kaleidoscope_end:chorus_seed*2 kaleidoscopecookery:raw_noodles*3",
            "green POT - kaleidoscopecookery:raw_meatball*4 kaleidoscopecookery:green_chili*3",
            "red POT - kaleidoscopecookery:raw_meatball*4 kaleidoscopecookery:red_chili*3"
        )){
            var parts=sample.split(" ",4);
            var station=app.getField(parts[1]).get(null);
            var result=plan.invoke(registry,station,keys(parts[3]),parts[2].equals("-")?null:Key.of(parts[2]),1,887432L);
            getLogger().info("RECIPE_PLAN "+parts[0]+" "+result);
            String expected = switch(parts[0]){
                case "beef4" -> "minecraft:cooked_beef*4";
                case "beef9" -> "minecraft:cooked_beef*9";
                case "douzhi1","douzhi3" -> "kaleidoscope_chinesefood:douzhi*1";
                case "croaker" -> "kaleidoscope_chinesefood:yellow_croaker_soup*1";
                case "croakerTofu" -> "kaleidoscope_chinesefood:yellow_croaker_tofu_soup*1";
                case "corn6" -> "kaleidoscope_nether:corn_carrot_pork_rib_soup*1";
                case "ghast1" -> "";
                case "ghast9" -> "kaleidoscope_nether:forgetfulness_soup*1";
                case "seed","fruit","mixed" -> "kaleidoscope_end:chorus_pasta*1";
                case "green","red" -> "kaleidoscope_nether:braised_lion_head*1";
                default -> null;
            };
            if (expected != null) checkOutput(parts[0], result, expected);
            if (parts[0].startsWith("beef")) require(get(result,"cookingTicks").equals(200), "pot timer");
        }
        for(String id:List.of("minecraft:beef","minecraft:chicken","minecraft:rabbit","minecraft:cooked_chicken","minecraft:salmon","minecraft:chorus_flower","minecraft:chorus_fruit","kaleidoscope_chinesefood:yellow_croaker")){
            Object result=klass.getMethod("planChopping",Key.class).invoke(registry,Key.of(id));
            getLogger().info("RECIPE_CHOP "+id+" "+result);
            checkOutput(id, result, switch(id){
                case "minecraft:beef" -> "kaleidoscope_grilling:beef_chunks*2";
                case "minecraft:chicken","minecraft:rabbit" -> "kaleidoscopecookery:raw_cut_small_meats*3 minecraft:bone*1";
                case "minecraft:cooked_chicken" -> "kaleidoscopecookery:cooked_cut_small_meats*3 minecraft:bone*1";
                case "minecraft:salmon" -> "kaleidoscopecookery:sashimi*3";
                case "minecraft:chorus_flower" -> "kaleidoscope_end:chorus_petal*2";
                case "minecraft:chorus_fruit" -> "kaleidoscope_end:chorus_seed*2";
                case "kaleidoscope_chinesefood:yellow_croaker" -> "kaleidoscopecookery:sashimi*4";
                default -> throw new AssertionError(id);
            });
        }
        var flexible=(List<?>)field(field(registry,"published"),"proportional");
        var quick=org.bukkit.Registry.ENCHANTMENT.get(new org.bukkit.NamespacedKey("kaleidoscopecookery","quick_knife"));
        getLogger().info("RECIPE_FLEX "+flexible.size()+" knife="+quick);
        require(flexible.size()==93 && quick!=null && quick.getMaxLevel()==2 && entries.size()>=436, "recipe/knife count");
        for (String id:List.of("kaleidoscope_nether:giant_beast_croissant","kaleidoscope_nether:magma_sweet_and_sour_pork","kaleidoscope_nether:glowing_soup","kaleidoscope_nether:glowing_salad","kaleidoscope_nether:glowing_pudding","kaleidoscope_nether:glowing_kabob","kaleidoscope_nether:crimson_bucket","kaleidoscope_nether:warped_bucket","kaleidoscope_chinesefood:yellow_croaker_bucket","kaleidoscope_chinesefood:yellow_croaker_spawn_egg")){
            var item=net.momirealms.craftengine.bukkit.api.CraftEngineItems.byId(Key.of(id));
            require(item!=null && Key.of(id).equals(net.momirealms.craftengine.bukkit.api.CraftEngineItems.getCustomItemId(item.buildBukkitItem())), "invalid build "+id);
        }
        menus();
        getLogger().info("RECIPE_REVIEW_PASS exact="+entries.size());
    }
}
