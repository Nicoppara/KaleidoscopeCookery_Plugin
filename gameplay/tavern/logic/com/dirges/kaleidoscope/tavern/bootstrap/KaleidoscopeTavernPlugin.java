package com.dirges.kaleidoscope.tavern.bootstrap;

import com.dirges.kaleidoscope.tavern.mixology.DrinkTooltips;
import com.dirges.kaleidoscope.tavern.mixology.PotionBalance;
import com.dirges.kaleidoscope.runtime.effect.TrackedLivingEffect.Visibility;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.block.entity.WorkstationController;
import com.dirges.kaleidoscope.tavern.cellar.PressingTubController;
import com.dirges.kaleidoscope.tavern.cellar.BarrelController;
import com.dirges.kaleidoscope.tavern.cellar.BrewingSettings;
import com.dirges.kaleidoscope.tavern.mixology.ShakerController;
import com.dirges.kaleidoscope.tavern.mixology.TapController;
import com.dirges.kaleidoscope.tavern.serving.TavernListener;
import com.dirges.kaleidoscope.tavern.mixology.ShakerListener;
import com.dirges.kaleidoscope.tavern.mixology.ShakerItemBehavior;
import com.dirges.kaleidoscope.tavern.mixology.VanillaBottleListener;
import com.dirges.kaleidoscope.tavern.serving.MolotovManager;
import com.dirges.kaleidoscope.tavern.serving.MolotovListener;
import com.dirges.kaleidoscope.tavern.drinking.TavernEffects;
import net.kaleidoscope.lib.api.client.TipsyMotion;
import net.kaleidoscope.lib.api.runtime.ModuleTasks;
import com.dirges.kaleidoscope.tavern.cellar.BarrelRecipes;
import com.dirges.kaleidoscope.tavern.cellar.BarrelFluids;
import com.dirges.kaleidoscope.tavern.mixology.CocktailIngredients;
import com.dirges.kaleidoscope.tavern.cellar.PressingRecipes;
import com.dirges.kaleidoscope.tavern.cellar.PressingTubBehavior;
import com.dirges.kaleidoscope.tavern.cellar.PressingTubEvents;
import com.dirges.kaleidoscope.tavern.serving.PressingTubDispenser;
import com.dirges.kaleidoscope.tavern.mixology.TapBehavior;
import com.dirges.kaleidoscope.tavern.mixology.TapSources;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import com.dirges.kaleidoscope.tavern.cellar.BarrelBehavior;
import com.dirges.kaleidoscope.tavern.cellar.BarrelEvents;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.util.Key;
import com.dirges.kaleidoscope.tavern.mixology.DrinkBehavior;
import com.dirges.kaleidoscope.tavern.mixology.DrinkEvents;
import com.dirges.kaleidoscope.tavern.mixology.DrinkItemBehavior;
import net.momirealms.craftengine.core.item.behavior.ItemBehaviors;
import net.momirealms.craftengine.core.block.entity.BlockEntity;

public final class KaleidoscopeTavernPlugin extends AddonPlugin {
    public KaleidoscopeTavernPlugin(net.kaleidoscope.lib.api.ModuleContext context) { super(context,"KaleidoscopeTavernPlugin"); }

    private final java.util.Set<com.dirges.kaleidoscope.tavern.interior.FurnitureConnection> connectionUpdates=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private TavernEffects effects;
    private volatile PotionBalance potionBalance = PotionBalance.DEFAULT;
    private volatile Visibility grassVisibility = new Visibility(true, false);
    public PotionBalance potionBalance() { return potionBalance; }
    private volatile BrewingSettings brewingSettings = BrewingSettings.DEFAULT;
    private volatile java.util.Set<String> disabledFeatures = java.util.Set.of();
    private volatile double reachPerLevel = 3, reachMaximum = -1;
    public BrewingSettings brewingSettings() { return brewingSettings; }
    public boolean feature(String name) { return !disabledFeatures.contains(name); }
    public double extraReach(int level) {
        double added = Math.max(0, level) * reachPerLevel;
        double configured = reachMaximum < 0 ? added : Math.min(added, reachMaximum);
        var active = effects;
        return active == null ? configured : Math.min(configured, active.maxExtraReach());
    }
    public boolean allowsBrewing(com.dirges.kaleidoscope.tavern.cellar.BarrelRecipe recipe) {
        return feature("barrel-brewing") && (recipe == null || !recipe.result().equals("kaleidoscope_tavern:molotov") || feature("molotov-brewing"));
    }

    public boolean allowsBottling(com.dirges.kaleidoscope.tavern.mixology.TapSources.Source source) {
        return feature("molotov-brewing") || !("kaleidoscope_tavern:molotov".equals(source.item())
                || "kaleidoscope_tavern:molotov".equals(source.block()));
    }

    private void readBrewingSettings() {
        var config = getConfig();
        try {
            var next = BrewingSettings.read(config::get);
            var balance = PotionBalance.read(config::get);
            var visibility = new Visibility(
                    PotionBalance.flag(config::get, "grass-stealth.show-armor", true),
                    PotionBalance.flag(config::get, "grass-stealth.show-held-items", false));
            double reach = config.getDouble("long-reach.per-level", 3);
            double max = config.getDouble("long-reach.maximum", -1);
            if (!Double.isFinite(reach) || reach < 0 || reach > 64 || !Double.isFinite(max)
                    || (max < 0 && max != -1) || max > 64) throw new IllegalArgumentException("Invalid long-reach limits");
            var disabled = new java.util.HashSet<String>();
            for (String key : java.util.List.of("barrel-brewing", "molotov-brewing", "ardent-heat-block-breaking", "projectile-shatter", "food-effects", "incense-particles", "rack-particles", "tap-particles", "furniture-seating", "wild-grape-worldgen")) {
                if (!config.getBoolean("features." + key, true)) disabled.add(key);
            }
            disabledFeatures = java.util.Set.copyOf(disabled);
            brewingSettings = next;
            potionBalance = balance;
            grassVisibility = visibility;
            if (effects != null) effects.grassVisibility(visibility);
            reachPerLevel = reach;
            reachMaximum = max;
        } catch (IllegalArgumentException invalid) {
            getLogger().warning("Keeping previous tavern settings. " + invalid.getMessage());
        }
    }

    private volatile float tipsyStrength = TipsyMotion.DEFAULT_STRENGTH;

    @Override public float tipsyStrength() { return tipsyStrength; }

    @Override public synchronized void reloadConfig() {
        super.reloadConfig();
        readBrewingSettings();
        refreshTipsySettings();
    }

    @Override protected void afterSettingsReload() { refreshReachSettings(); }

    private void refreshReachSettings() {
        if (effects != null) {
            if (drinkTooltips != null) drinkTooltips.refreshSettings();
            for (var player : org.bukkit.Bukkit.getOnlinePlayers()) {
                if (effects.has(player.getUniqueId(), "kaleidoscope_tavern:long_reach")) {
                    ModuleTasks.entity(player).run(this, task -> {
                        if (isEnabled() && effects != null) effects.refreshReach(player);
                    }, null);
                }
            }
        }
    }

    private void refreshTipsySettings() {
        var configured = getConfig().get("tipsy-sway-strength", TipsyMotion.DEFAULT_STRENGTH);
        if (!(configured instanceof Number number) || !TipsyMotion.validStrength(number.doubleValue())) {
            getLogger().warning("tipsy-sway-strength must be between 0 and 5. Keeping " + tipsyStrength);
            return;
        }
        if (tipsyStrength == number.floatValue()) return;
        tipsyStrength = number.floatValue();
        if (effects == null) return;
        for (var player : org.bukkit.Bukkit.getOnlinePlayers()) {
            if (effects.has(player.getUniqueId(), TipsyMotion.EFFECT) && clientCamera(player)) {
                ModuleTasks.entity(player).run(this, task -> refreshEffectHud(player), null);
            }
        }
    }
    private com.dirges.kaleidoscope.tavern.signage.Chalkboards chalkboards;
    private com.dirges.kaleidoscope.tavern.signage.TextBoards textBoards;
    public com.dirges.kaleidoscope.tavern.signage.Chalkboards chalkboards(){return chalkboards;}
    private com.dirges.kaleidoscope.tavern.lighting.WornStringLights wornLights;
    private com.dirges.kaleidoscope.tavern.lighting.StringLightMining lightMining;
    public boolean mineStringLight(org.bukkit.entity.Player player,net.momirealms.craftengine.core.entity.furniture.Furniture furniture,boolean afterBreak){return !isEnabled()||lightMining==null||lightMining.function(player,furniture,afterBreak);}
    private com.dirges.kaleidoscope.runtime.block.NativeShapeUnload shapeUnload;
    private BarrelRecipes barrelRecipes;
    private BarrelFluids barrelFluids;
    private CocktailIngredients cocktailIngredients;
    private DrinkTooltips drinkTooltips;
    private ShakerListener shakerListener;
    private com.dirges.kaleidoscope.tavern.serving.BottleDispenser bottleDispenser;
    private PressingTubDispenser pressingTubDispenser;
    private com.dirges.kaleidoscope.tavern.mixology.ShakerOverlay shakerOverlay;
    private com.dirges.kaleidoscope.tavern.mixology.DrinkReturns drinkReturns;
    public com.dirges.kaleidoscope.tavern.mixology.DrinkReturns drinkReturns(){return drinkReturns;}
    private net.kaleidoscope.lib.api.inventory.DeliveryQueue foodReturns;
    public net.kaleidoscope.lib.api.inventory.DeliveryQueue foodReturns(){return foodReturns;}
    private com.dirges.kaleidoscope.tavern.mixology.NpcDrinkConsumption npcDrinks;
    private PressingRecipes pressingRecipes;
    private TapSources tapSources;
    private com.dirges.kaleidoscope.tavern.interior.StorageBlockShapes cabinetNative;
    private com.dirges.kaleidoscope.tavern.interior.PaintingClientShapes paintingClientShapes;
    private com.dirges.kaleidoscope.tavern.interior.PaintingShapes paintingShapes;
    public boolean lightShapesReady(){return cabinetNative!=null&&cabinetNative.lightStates()>0;}
    private com.dirges.kaleidoscope.tavern.cellar.CircularRackParticles circularRackParticles;
    private com.dirges.kaleidoscope.tavern.interior.IncenseParticles incenseParticles;
    private com.dirges.kaleidoscope.tavern.interior.IncenseFurniture incenseFurniture;
    public com.dirges.kaleidoscope.tavern.interior.IncenseParticles incenseParticles(){return incenseParticles;}
    public com.dirges.kaleidoscope.tavern.cellar.CircularRackParticles circularRackParticles(){return circularRackParticles;}
    private com.dirges.kaleidoscope.tavern.interior.StoolSeats stoolSeats;
    private com.dirges.kaleidoscope.tavern.interior.SeatFurniture seatFurniture;
    private com.dirges.kaleidoscope.tavern.interior.StoolNative stoolNative;
    private com.dirges.kaleidoscope.tavern.cellar.CabinetItems cabinetItems;
    public com.dirges.kaleidoscope.tavern.cellar.CabinetItems cabinetItems(){return cabinetItems;}
    private volatile MolotovManager molotovs;
    private com.dirges.kaleidoscope.tavern.vineyard.GrapeShapes grapeShapes;
    private com.dirges.kaleidoscope.tavern.vineyard.WildVineWorldgen grapeWorldgen;
    public MolotovManager molotovs() { return molotovs; }
    public java.util.function.Consumer<org.bukkit.entity.Projectile> molotovHitHandler() { return isEnabled() && molotovs != null ? molotovs::nativeHit : null; }
    public TapSources tapSources() { return tapSources; }
    public PressingRecipes pressingRecipes() { return pressingRecipes; }
    public CocktailIngredients cocktailIngredients() { return cocktailIngredients; }
    public BarrelRecipes barrelRecipes() { return barrelRecipes; }
    public BarrelFluids barrelFluids() { return barrelFluids; }
    public TavernEffects effects() { return effects; }
    public String namespace() { return "kaleidoscope_tavern"; }
    public String commandName() { return "kt"; }
    @Override public void onLoad() {
        super.onLoad();
        com.dirges.kaleidoscope.runtime.util.ConsumptionGuards.register(namespace(),getName());
    }
    @Override protected void registerCommands() {
        registerCommand(commandName(),"酒馆配方与管理",java.util.List.of("ktavern"),new io.papermc.paper.command.brigadier.BasicCommand() {
            @Override public void execute(io.papermc.paper.command.brigadier.CommandSourceStack source,String[] args) {executeCommand(source.getSender(),commandName(),args);}
            @Override public java.util.Collection<String> suggest(io.papermc.paper.command.brigadier.CommandSourceStack source,String[] args) {return completeCommand(source.getSender(),args);}
        });
    }
    @Override protected java.util.Set<String> additionalStations() { return java.util.Set.of("barrel", "pressing_tub"); }
    @Override protected void additionalStatus(org.bukkit.command.CommandSender sender) {
        long drinks = net.momirealms.craftengine.bukkit.api.CraftEngineBlocks.loadedBlocks().values().stream()
                .filter(block -> block.defaultState().behavior().getFirst(DrinkBehavior.class) != null).count();
        sender.sendMessage("CE酒桶配方=" + barrelRecipes.all().size() + ", 压汁桶配方=" + pressingRecipes.all().size() + ", 已加载饮品/容器方块=" + drinks);
        if (grapeWorldgen != null) sender.sendMessage("葡萄自然生成配置=" + grapeWorldgen.profileCount() + ", 原生树记录=" + grapeWorldgen.boundTreeCount() + ", 就绪=" + grapeWorldgen.generationReady());
        if (cabinetNative != null) sender.sendMessage("灯串原生轮廓绑定="+cabinetNative.lightStates()+"状态；持续挖掘就绪="+(lightMining!=null&&lightMining.ready()));
    }
    @Override protected java.util.List<String> additionalRecipeDescriptions(String station) {
        var descriptions = new java.util.ArrayList<String>();
        if (pressingRecipes != null && (station.equals("all") || station.equals("pressing_tub"))) descriptions.addAll(pressingRecipes.all().stream()
                .map(recipe -> "pressing_tub: " + String.join("/", recipe.ingredients()) + " ×1 → " + recipe.fluid() + " " + recipe.amount() + " mB；跳踩压汁，满1000 mB后用容器取出").toList());
        if (barrelRecipes != null && (station.equals("all") || station.equals("barrel"))) descriptions.addAll(barrelRecipes.all().stream().map(recipe -> "barrel: " + recipe.fluid() + " 4000 mB + "
                + String.join(" + ", recipe.ingredients().stream().map(group -> String.join("/", group)).toList())
                + " → " + recipe.result() + " ×最少一槽数量（纯液体为16）；出酒容器=" + String.join("/", recipe.carriers())).toList());
        return java.util.List.copyOf(descriptions);
    }
    public WorkstationController createController(BlockEntity entity, String station) {
        return switch (station) {
            case "pressing_tub" -> new PressingTubController(entity, this);
            case "barrel" -> new BarrelController(entity, this);
            case "shaker" -> new ShakerController(entity, this);
            case "tap" -> new TapController(entity, this);
            default -> new WorkstationController(entity, this, station);
        };
    }

    @Override protected java.util.List<net.kaleidoscope.lib.api.recipe.RecipeMenuService.Entry> additionalRecipeEntries() {
        var entries = new java.util.ArrayList<net.kaleidoscope.lib.api.recipe.RecipeMenuService.Entry>();
        if (barrelFluids == null) return entries;
        if (pressingRecipes != null) for (var recipe : pressingRecipes.all()) {
            var bucket = barrelFluids.empty("minecraft:bucket", recipe.fluid(), 1000);
            String result = bucket == null ? recipe.fluid() : bucket.filled();
            entries.add(recipeEntry(result + "/pressing", "压榨桶", java.util.List.of(recipe.ingredients()),
                    java.util.Set.of("minecraft:bucket"), result, 1,
                    java.util.List.of("跳踩果料，每份压出 " + recipe.amount() + " mB", "满 1000 mB 后用空桶取出")));
        }
        if (barrelRecipes != null) for (var recipe : barrelRecipes.all()) {
            var bucket = barrelFluids.empty("minecraft:bucket", recipe.fluid(), 1000);
            String liquid = bucket == null ? recipe.fluid() : bucket.filled();
            var ingredients = new java.util.ArrayList<java.util.Set<String>>();
            int capacity = brewingSettings.barrel().capacityMb();
            int amount = bucket == null ? 1000 : bucket.amount();
            // Display custom capacities using the same filled vessels the barrel accepts.
            if (amount > 0 && capacity % amount == 0 && capacity / amount <= 64) {
                for (int i = 0; i < capacity / amount; i++) ingredients.add(java.util.Set.of(liquid));
            } else {
                ingredients.add(java.util.Set.of(liquid));
            }
            ingredients.addAll(recipe.ingredients());
            entries.add(recipeEntry(recipe.id(), "发酵桶酿酒", ingredients, recipe.carriers(), recipe.result(), 1,
                    java.util.List.of("加入 " + capacity + " mB 液体和配料", "合上盖子发酵，用龙头取酒",
                            "出酒量按最少一槽配料计算", "纯液体可出 16 份")));
        }
        return entries;
    }

    @Override
    public void onEnable() {

        super.onEnable();
        readBrewingSettings();
        net.momirealms.craftengine.core.loot.entry.LootEntryContainers.register(Key.of("kaleidoscope_tavern:sofa_item"),com.dirges.kaleidoscope.tavern.interior.SofaDrops::new);
        net.momirealms.craftengine.core.plugin.context.CommonConditions.register(Key.of("kaleidoscope_tavern:barrel_root"),section->new net.momirealms.craftengine.core.plugin.context.Condition<net.momirealms.craftengine.core.plugin.context.Context>(){
            @Override public boolean test(net.momirealms.craftengine.core.plugin.context.Context context){return context.getOptionalParameter(net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters.CUSTOM_BLOCK_STATE).map(BarrelBehavior::root).orElse(false);}
        });
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,new com.dirges.kaleidoscope.tavern.serving.TavernRecipeDiscovery(this));
        new com.dirges.kaleidoscope.tavern.platform.ItemLabels(this).start();
        chalkboards=new com.dirges.kaleidoscope.tavern.signage.Chalkboards(this);
        textBoards=new com.dirges.kaleidoscope.tavern.signage.TextBoards(this);
        net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviors.register(Key.of("kaleidoscope_tavern:text_board"),(definition,section)->textBoards.template(definition));
        net.momirealms.craftengine.core.loot.entry.LootEntryContainers.register(Key.of("kaleidoscope_tavern:text_board"),com.dirges.kaleidoscope.tavern.signage.TextBoards.Drops::new);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:board_anchor"),(block,section)->new com.dirges.kaleidoscope.tavern.interior.BoardAnchorBehavior(block));
        net.momirealms.craftengine.core.loot.entry.LootEntryContainers.register(Key.of("kaleidoscope_tavern:board_anchor"),com.dirges.kaleidoscope.tavern.interior.SignAnchorLoot::new);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,new com.dirges.kaleidoscope.tavern.interior.BoardAnchorEvents());
        net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviors.register(Key.of("kaleidoscope_tavern:chalkboard"),(definition,section)->chalkboards.template(definition));
        net.momirealms.craftengine.core.loot.entry.LootEntryContainers.register(Key.of("kaleidoscope_tavern:chalkboard_group"),com.dirges.kaleidoscope.tavern.signage.Chalkboards.Drops::new);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,chalkboards);
        cabinetItems=new com.dirges.kaleidoscope.tavern.cellar.CabinetItems(this);CraftEngine.instance().packManager().registerConfigSectionParser(cabinetItems);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:bar_cabinet"),(block,section)->new com.dirges.kaleidoscope.tavern.cellar.BarCabinetBehavior(block,this,section));
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:cellar_cabinet"),(block,section)->new com.dirges.kaleidoscope.tavern.cellar.CellarCabinetBehavior(block,this,section));
        circularRackParticles=new com.dirges.kaleidoscope.tavern.cellar.CircularRackParticles(this);net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,circularRackParticles);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:bottle_rack"),(block,section)->new com.dirges.kaleidoscope.tavern.cellar.BottleRackBehavior(block,this,section));
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:glassware_holder"),(block,section)->new com.dirges.kaleidoscope.tavern.cellar.GlasswareHolderBehavior(block,this));
        cabinetNative=new com.dirges.kaleidoscope.tavern.interior.StorageBlockShapes();net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,cabinetNative);
        stoolSeats=new com.dirges.kaleidoscope.tavern.interior.StoolSeats(this);net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,stoolSeats);
        seatFurniture=new com.dirges.kaleidoscope.tavern.interior.SeatFurniture(this,stoolSeats);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,seatFurniture);
        net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviors.register(Key.of("kaleidoscope_tavern:seat_furniture"),seatFurniture::template);
        incenseParticles=new com.dirges.kaleidoscope.tavern.interior.IncenseParticles(this);net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,incenseParticles);
        incenseFurniture=new com.dirges.kaleidoscope.tavern.interior.IncenseFurniture(this);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,incenseFurniture);
        net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviors.register(Key.of("kaleidoscope_tavern:incense"),incenseFurniture::template);
        com.dirges.kaleidoscope.tavern.interior.IncenseController.validate();
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:stool"),(block,section)->new com.dirges.kaleidoscope.tavern.interior.StoolBehavior(block,stoolSeats,section));
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:sofa"),(block,section)->{var sofa=new com.dirges.kaleidoscope.tavern.interior.SofaBehavior(block,stoolSeats,section);connectionUpdates.add(sofa.connectionUpdates());return sofa;});
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:bar_counter"),(block,section)->{var counter=new com.dirges.kaleidoscope.tavern.interior.BarCounterBehavior(block,this);connectionUpdates.add(counter);return counter;});
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:stepladder"),com.dirges.kaleidoscope.tavern.interior.StepladderBehavior::new);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:table"),(block,section)->{var table=new com.dirges.kaleidoscope.tavern.interior.TableBehavior(block,this);connectionUpdates.add(table);return table;});
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,new org.bukkit.event.Listener(){
            @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.MONITOR)
            public void reload(net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent event){connectionUpdates.removeIf(com.dirges.kaleidoscope.tavern.interior.FurnitureConnection::discardOnReload);}
        });
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:pendant_lamp"),com.dirges.kaleidoscope.tavern.interior.PendantLampBehavior::new);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:incense"),(block,section)->new com.dirges.kaleidoscope.tavern.interior.IncenseBehavior(block,this,section));
        stoolNative=new com.dirges.kaleidoscope.tavern.interior.StoolNative();net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,stoolNative);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:trellis"), (block,section)->new com.dirges.kaleidoscope.tavern.vineyard.TrellisBehavior(block,section,this));
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:grape_crop"), (block,section)->new com.dirges.kaleidoscope.tavern.vineyard.GrapeCropBehavior(block,section,this));
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:wild_grapevine"), (block,section)->new com.dirges.kaleidoscope.tavern.vineyard.WildGrapevineBehavior(block,section,this));
        net.momirealms.craftengine.core.loot.entry.LootEntryContainers.register(Key.of("kaleidoscope_tavern:grape_data"),com.dirges.kaleidoscope.tavern.vineyard.GrapeDrops::new);
        grapeShapes = new com.dirges.kaleidoscope.tavern.vineyard.GrapeShapes();
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,grapeShapes);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:source_painting"), com.dirges.kaleidoscope.tavern.interior.PaintingPlacement::new);
        paintingShapes = new com.dirges.kaleidoscope.tavern.interior.PaintingShapes();
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,paintingShapes);
        paintingClientShapes = new com.dirges.kaleidoscope.tavern.interior.PaintingClientShapes(this);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,paintingClientShapes);
        shapeUnload=new com.dirges.kaleidoscope.runtime.block.NativeShapeUnload(()->{if(lightMining!=null)lightMining.suspend();},cabinetNative::close,stoolNative::close,grapeShapes::close,paintingShapes::close);
        grapeWorldgen = new com.dirges.kaleidoscope.tavern.vineyard.WildVineWorldgen(this);
        CraftEngine.instance().packManager().registerConfigSectionParser(grapeWorldgen);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,grapeWorldgen);
        grapeWorldgen.install();
        com.dirges.kaleidoscope.tavern.lighting.StringLightsFurniture.register(this);
        ItemBehaviors.register(Key.of("kaleidoscope_tavern:sandwich_board"),(pack,path,id,section)->new com.dirges.kaleidoscope.tavern.signage.SandwichBoardItemBehavior(this,net.momirealms.craftengine.bukkit.item.behavior.FurnitureItemBehavior.FACTORY.create(pack,path,id,section)));
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,new com.dirges.kaleidoscope.tavern.lighting.StringLightsEvents());
        lightMining=new com.dirges.kaleidoscope.tavern.lighting.StringLightMining(this);
        wornLights=new com.dirges.kaleidoscope.tavern.lighting.WornStringLights(this);wornLights.start();
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:barrel"), (block, section) -> new BarrelBehavior(block, this));
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:drink"), (block, section) -> new DrinkBehavior(block, this, section.getInt("max_count", 1), section.getBoolean("bottled", false),
                section.getString("stored_item", ""), section.getBoolean("populate_default", true), section.getBoolean("collision_furniture", true)));
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:pressing_tub"), (block, section) -> new PressingTubBehavior(block, this));
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:tap"), (block, section) -> new TapBehavior(block, this));
        com.dirges.kaleidoscope.tavern.mixology.TapCollision.install(this);
        com.dirges.kaleidoscope.tavern.mixology.DrinkFurniture.install(this);
        com.dirges.kaleidoscope.tavern.mixology.DedicatedTapHead.install(this);
        ItemBehaviors.register(Key.of("kaleidoscope_tavern:drink"), (pack, path, id, section) -> new DrinkItemBehavior(section.getNonNullIdentifier("block"), section.getBoolean("drinkable", true)));
        ItemBehaviors.register(Key.of("kaleidoscope_tavern:shaker"), (pack, path, id, section) -> new ShakerItemBehavior(section.getNonNullIdentifier("block"), this));
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,new BarrelEvents());
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,new DrinkEvents(this));
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,new VanillaBottleListener(this));
        bottleDispenser=new com.dirges.kaleidoscope.tavern.serving.BottleDispenser(this);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,new PressingTubEvents());
        pressingTubDispenser = new PressingTubDispenser(this);
        effects = new TavernEffects(this);
        effects.grassVisibility(grassVisibility);
        effects.start();
        context().registerCustomEffects(effects.supportedIds(), effects);
        barrelRecipes = new BarrelRecipes(this);
        barrelFluids = new BarrelFluids(this);
        cocktailIngredients = new CocktailIngredients(this);
        pressingRecipes = new PressingRecipes(this);
        tapSources = new TapSources(this);
        CraftEngine.instance().packManager().registerConfigSectionParser(barrelRecipes);
        CraftEngine.instance().packManager().registerConfigSectionParser(barrelFluids);
        CraftEngine.instance().packManager().registerConfigSectionParser(cocktailIngredients);
        CraftEngine.instance().packManager().registerConfigSectionParser(pressingRecipes);
        CraftEngine.instance().packManager().registerConfigSectionParser(tapSources);
        drinkTooltips=new DrinkTooltips(this);
        shakerListener = new ShakerListener(this);
        drinkReturns = new com.dirges.kaleidoscope.tavern.mixology.DrinkReturns(this);
        foodReturns = context().inventories().deliveryQueue("pending-food-containers-v1.tsv",net.kaleidoscope.lib.api.inventory.InventoryService.DeliveryMode.BATCH);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,shakerListener);
        shakerOverlay=new com.dirges.kaleidoscope.tavern.mixology.ShakerOverlay(this);shakerOverlay.start();
        TavernListener listener = new TavernListener(this);
        registerNativeConsumption(listener::consume, listener::consume, listener::canConsume);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, listener);
        npcDrinks=new com.dirges.kaleidoscope.tavern.mixology.NpcDrinkConsumption(this, shakerListener);npcDrinks.install();
        molotovs = new MolotovManager(this);
        molotovs.start();
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,new MolotovListener(this));
    }

    @Override public void onDisable() {
        try (var unload=shapeUnload;var nativeCabinets=cabinetNative;var nativeStools=stoolNative;var nativePaintings=paintingShapes;var seats=stoolSeats;var rackParticles=circularRackParticles;
             var clientPaintings=paintingClientShapes;var effectSystems=effects;var npcDrinkBridge=npcDrinks;var shaker=shakerListener;var bottleActions=bottleDispenser;var pressingActions=pressingTubDispenser;var shakerHud=shakerOverlay;var projectiles=molotovs;var vines=grapeShapes;var worldgen=grapeWorldgen;
             var items=cabinetItems;var worn=wornLights;var chalk=chalkboards;var tips=drinkTooltips;var mining=lightMining;var incense=incenseParticles;var furnitureIncense=incenseFurniture;var furnitureSeats=seatFurniture;var text=textBoards) {
            try{connectionUpdates.forEach(behavior->behavior.clearPending(false));}finally{connectionUpdates.clear();}
            // Every scope must close even when an earlier native reset fails.
        } finally {try{com.dirges.kaleidoscope.tavern.mixology.DrinkFurniture.closeAll();com.dirges.kaleidoscope.tavern.mixology.DedicatedTapHead.closeAll();com.dirges.kaleidoscope.tavern.mixology.TapCollision.closeAll();com.dirges.kaleidoscope.tavern.lighting.StringLightsController.clearPendingDrops();com.dirges.kaleidoscope.tavern.vineyard.GrapeData.clearPendingDrops();}finally{super.onDisable();}}
    }

    @FunctionalInterface public interface BarrelUse {
        boolean use(org.bukkit.entity.Player player, BarrelController barrel, org.bukkit.Location clicked);
    }
    private volatile BarrelUse barrelUse;
    public AutoCloseable registerBarrelUse(BarrelUse handler) {
        barrelUse=java.util.Objects.requireNonNull(handler);
        return () -> { if(barrelUse==handler) barrelUse=null; };
    }
    public boolean useExtension(org.bukkit.entity.Player player, BarrelController barrel, org.bukkit.Location at) {
        var handler=barrelUse;
        return handler!=null && handler.use(player,barrel,at);
    }
}
