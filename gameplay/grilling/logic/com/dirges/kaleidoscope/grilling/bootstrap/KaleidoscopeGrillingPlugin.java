package com.dirges.kaleidoscope.grilling.bootstrap;

import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.block.entity.WorkstationController;
import com.dirges.kaleidoscope.grilling.grill.GrillController;
import com.dirges.kaleidoscope.grilling.pantry.OilPressController;
import com.dirges.kaleidoscope.grilling.pantry.VatController;
import com.dirges.kaleidoscope.grilling.consumption.GrillingListener;
import com.dirges.kaleidoscope.grilling.skewers.SkewerEating;
import com.dirges.kaleidoscope.grilling.skewers.SkewerRecipes;
import com.dirges.kaleidoscope.grilling.pantry.SeasoningIngredients;
import com.dirges.kaleidoscope.grilling.pantry.SeasoningListener;
import com.dirges.kaleidoscope.grilling.pantry.SeasoningItemBehavior;
import com.dirges.kaleidoscope.grilling.pantry.OilPotBehavior;
import com.dirges.kaleidoscope.grilling.pantry.OilPotListener;
import com.dirges.kaleidoscope.grilling.oil.OilProfiles;
import com.dirges.kaleidoscope.grilling.cookery.CookeryIntegration;
import com.dirges.kaleidoscope.grilling.skewers.HotFoodConsumption;
import com.dirges.kaleidoscope.grilling.skewers.HotFoodMaintenance;
import com.dirges.kaleidoscope.grilling.skewers.SkewerPlateEating;
import com.dirges.kaleidoscope.grilling.skewers.SkewerPlateItemBehavior;
import com.dirges.kaleidoscope.grilling.skewers.SkewerPlateListener;
import com.dirges.kaleidoscope.grilling.skewers.SkewerPlateBehavior;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.item.behavior.ItemBehaviors;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.plugin.context.*;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import com.dirges.kaleidoscope.grilling.consumption.GrillingEffects;
import net.momirealms.craftengine.core.block.entity.BlockEntity;

public final class KaleidoscopeGrillingPlugin extends AddonPlugin implements java.util.function.Function<String, Object> {
    public KaleidoscopeGrillingPlugin(net.kaleidoscope.lib.api.ModuleContext context) { super(context,"KaleidoscopeGrillingPlugin"); }

    @Override public Object apply(String name) {
        if (!"clearHeavyMetalPoisoning".equals(name) || !isEnabled() || effects == null) return null;
        java.util.function.Consumer<org.bukkit.entity.LivingEntity> clear = effects::clearHeavyMetalPoisoning;
        return clear;
    }
    private com.dirges.kaleidoscope.grilling.milestones.WeddingCandy weddingCandy;
    public com.dirges.kaleidoscope.grilling.milestones.WeddingCandy weddingCandy(){return weddingCandy;}
    private com.dirges.kaleidoscope.grilling.milestones.GrillingAdvancements advancements;
    public com.dirges.kaleidoscope.grilling.milestones.GrillingAdvancements advancements(){return advancements;}
    private com.dirges.kaleidoscope.grilling.skewers.BookSupportPhysics bookSupport;
    public com.dirges.kaleidoscope.grilling.skewers.BookSupportPhysics bookSupport(){return bookSupport;}
    private GrillingEffects effects;

    @Override public synchronized void reloadConfig() {
        super.reloadConfig();
        if(effects!=null)effects.configure(getConfig());
    }
    private com.dirges.kaleidoscope.grilling.milestones.KnifeSources knifeSources;
    private com.dirges.kaleidoscope.grilling.orchard.GrassSeedDrops grassSeedDrops;
    public com.dirges.kaleidoscope.grilling.milestones.KnifeSources knifeSources(){return knifeSources;}
    private com.dirges.kaleidoscope.grilling.generation.FortressWartReplacement fortressWart;
    private com.dirges.kaleidoscope.grilling.oil.NativeOilWorld worldOils;
    private final com.dirges.kaleidoscope.grilling.oil.OilViewSync oilViews = new com.dirges.kaleidoscope.grilling.oil.OilViewSync(this);
    public com.dirges.kaleidoscope.grilling.oil.OilViewSync oilViews(){return oilViews;}
    public boolean worldOilsReady(){return worldOils!=null&&worldOils.ready();}
    public boolean worldOilsRecovering(){return worldOils!=null&&worldOils.recovering();}
    private com.dirges.kaleidoscope.grilling.oil.NativeOilParticles oilParticles;
    public com.dirges.kaleidoscope.grilling.oil.NativeOilParticles oilParticles(){return oilParticles;}
    private SkewerRecipes skewers;
    private SkewerEating skewerEating;
    private volatile com.dirges.kaleidoscope.grilling.skewers.SkewerBookTooltips bookTooltips;
    private com.dirges.kaleidoscope.grilling.consumption.GrillingFoodTooltips foodTooltips;
    public com.dirges.kaleidoscope.grilling.skewers.SkewerBookTooltips bookTooltips(){return bookTooltips;}
    public com.dirges.kaleidoscope.grilling.skewers.HotFoodBadgeClock itemClock(net.momirealms.craftengine.core.entity.player.Player player){return hotFoodStorage==null?null:hotFoodStorage.itemClock(player);}
    private com.dirges.kaleidoscope.runtime.block.NativeShapeUnload shapeUnload;
    public SkewerEating skewerEating(){return skewerEating;}
    private com.dirges.kaleidoscope.grilling.grill.GrillAmbience grillAmbience;
    public com.dirges.kaleidoscope.grilling.grill.GrillAmbience grillAmbience(){return grillAmbience;}
    private com.dirges.kaleidoscope.grilling.skewers.SkewerVisuals skewerVisuals;
    public com.dirges.kaleidoscope.grilling.skewers.SkewerVisuals skewerVisuals(){return skewerVisuals;}
    private com.dirges.kaleidoscope.grilling.cookery.ColdHouttuyniaRecipe coldHouttuynia;
    private SeasoningIngredients seasonings;
    private OilProfiles oils;
    private com.dirges.kaleidoscope.grilling.pantry.VatFluids vatFluids;
    public com.dirges.kaleidoscope.grilling.pantry.VatFluids vatFluids() { return vatFluids; }
    private CookeryIntegration cookery;
    private HotFoodConsumption hotFood;
    private com.dirges.kaleidoscope.grilling.pantry.SeasoningUse seasoningUse;
    public com.dirges.kaleidoscope.grilling.pantry.SeasoningUse seasoningUse(){return seasoningUse;}
    private com.dirges.kaleidoscope.grilling.grill.GrillActions grillActions;
    public com.dirges.kaleidoscope.grilling.grill.GrillActions grillActions(){return grillActions;}
    private net.kaleidoscope.lib.api.inventory.DeliveryQueue foodReturns;
    public net.kaleidoscope.lib.api.inventory.DeliveryQueue foodReturns(){return foodReturns;}
    private volatile HotFoodMaintenance hotFoodStorage;
    private com.dirges.kaleidoscope.grilling.grill.GrillingShapes grillingShapes;
    private com.dirges.kaleidoscope.grilling.generation.PepperWorldgen pepperWorldgen;
    private com.dirges.kaleidoscope.grilling.orchard.PlantNeighborhoods plantNeighborhoods;
    public com.dirges.kaleidoscope.grilling.orchard.PlantNeighborhoods plantNeighborhoods(){return plantNeighborhoods;}
    private com.dirges.kaleidoscope.grilling.orchard.NativeTreeCapture.Guard treeCaptures;
    public com.dirges.kaleidoscope.grilling.orchard.NativeTreeCapture.Guard treeCaptures(){return treeCaptures;}
    private SkewerPlateEating plateEating;
    private com.dirges.kaleidoscope.grilling.consumption.SweetPotatoPowder sweetPotatoPowder;
    private com.dirges.kaleidoscope.grilling.consumption.GrillingItemFinishBridge itemFinish;
    private com.dirges.kaleidoscope.grilling.skewers.NativeSkewerBookRemainder bookRemainders;
    private final java.util.function.Function<Object,Object> bookRemainderHandler=stack->com.dirges.kaleidoscope.grilling.skewers.SkewerBookRecipe.nativeRemainder(this,stack);
    public java.util.function.Function<Object,Object> skewerBookRemainderHandler(){return bookRemainderHandler;}
    private com.dirges.kaleidoscope.grilling.rack.AdvancedRackItems rackItems;
    private com.dirges.kaleidoscope.grilling.rack.AdvancedRackShortcuts rackShortcuts;
    public com.dirges.kaleidoscope.grilling.rack.AdvancedRackItems rackItems(){return rackItems;}
    public com.dirges.kaleidoscope.grilling.rack.AdvancedRackShortcuts rackShortcuts(){return rackShortcuts;}
    public java.util.function.BiFunction<org.bukkit.entity.LivingEntity, Object, Object> itemFinishHandler() {
        return plateEating==null||seasoningUse==null||sweetPotatoPowder==null||!isEnabled()?null:(actor,stack)->{
            Object result=sweetPotatoPowder.finishNative(actor,stack);
            if(result==null)result=seasoningUse.finishNative(actor,stack);
            return result==null?plateEating.finish(actor,stack):result;
        };
    }
    public boolean cookeryTable(net.momirealms.craftengine.core.block.ImmutableBlockState state) { return cookery != null && cookery.table(state); }
    public java.util.function.BiFunction<String, Object[], Object> hotFoodUseHandler() { return hotFood == null || !isEnabled() ? null : hotFood::handle; }
    public OilProfiles oils() { return oils; }
    public SeasoningIngredients seasonings() { return seasonings; }
    public SkewerRecipes skewers() { return skewers; }
    public GrillingEffects effects() { return effects; }
    public Runnable dragonHealthSave(org.bukkit.entity.LivingEntity entity){return effects==null?null:effects.prepareHealthSave(entity);}
    public com.dirges.kaleidoscope.grilling.consumption.MachineHud machineHud(){return hotFoodStorage==null?null:hotFoodStorage.machineHud();}
    @Override protected boolean executeCommand(org.bukkit.command.CommandSender sender,String label,String[] args){
        if(args.length>0&&args[0].equalsIgnoreCase("grill")){
            if(args.length!=2||!args[1].equalsIgnoreCase("unlock")&&!args[1].equalsIgnoreCase("unlockall")){sender.sendMessage("/"+label+" grill unlock|unlockall");return true;}
            if(args[1].equalsIgnoreCase("unlockall")){
                if(!sender.hasPermission("kaleidoscope_grilling.admin")){sender.sendMessage("你没有执行此命令的权限");return true;}
                com.dirges.kaleidoscope.grilling.grill.GrillAutomationApi.forceUnlockAll().thenAccept(count->{if(!isEnabled())return;var message=net.kyori.adventure.text.Component.translatable("command.kaleidoscope_grilling.grill.unlock_all",net.kyori.adventure.text.Component.text(count));if(sender instanceof org.bukkit.entity.Player player)net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(this,task->player.sendMessage(message),null);else sender.sendMessage("已解除 "+count+" 个烧烤架的自动化占用");});return true;
            }
            if(!(sender instanceof org.bukkit.entity.Player player)){sender.sendMessage("该命令需要玩家执行");return true;}
            net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(this,task->{var hit=player.rayTraceBlocks(6,org.bukkit.FluidCollisionMode.NEVER);var block=hit==null?null:hit.getHitBlock();String key="not_found";
                if(block!=null){var at=block.getLocation();var origin=player.getLocation();var original=com.dirges.kaleidoscope.grilling.pantry.OilPressApi.controller(at,GrillController.class);var snapshot=com.dirges.kaleidoscope.grilling.grill.GrillAutomationApi.snapshot(at);if(snapshot!=null&&com.dirges.kaleidoscope.runtime.util.ProtectionAccess.instance().test(player,net.kaleidoscope.lib.api.protection.ProtectionService.Action.INTERACT,at)&&org.bukkit.Bukkit.isOwnedByCurrentRegion(player)&&player.isValid()&&origin.equals(player.getLocation())&&com.dirges.kaleidoscope.grilling.pantry.OilPressApi.controller(at,GrillController.class)==original)key=com.dirges.kaleidoscope.grilling.grill.GrillAutomationApi.forceUnlock(at)?"unlocked":"not_locked";}
                player.sendActionBar(net.kyori.adventure.text.Component.translatable("command.kaleidoscope_grilling.grill."+key));
            },null);return true;
        }
        if(args.length>0&&args[0].equalsIgnoreCase("hud")){
            if(!(sender instanceof org.bukkit.entity.Player player)){sender.sendMessage("该命令需要玩家执行");return true;}
            if(args.length!=2||!args[1].equalsIgnoreCase("on")&&!args[1].equalsIgnoreCase("off")){sender.sendMessage("/"+label+" hud <on|off>");return true;}
            boolean enabled=args[1].equalsIgnoreCase("on");net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(this,task->{var hud=machineHud();if(hud!=null){hud.enabled(player,enabled);player.sendMessage(net.kyori.adventure.text.Component.translatable("hud.kaleidoscope_grilling.ce."+(enabled?"enabled":"disabled")));}},null);return true;
        }
        boolean result=super.executeCommand(sender,label,args);if(args.length==0)sender.sendMessage("/"+label+" hud <on|off>");return result;
    }
    @Override protected java.util.List<String> completeCommand(org.bukkit.command.CommandSender sender,String[] args){
        if(args.length==1)return java.util.stream.Stream.concat(super.completeCommand(sender,args).stream(),java.util.stream.Stream.of("hud","grill")).filter(value->value.startsWith(args[0])).distinct().toList();
        if(args.length==2&&args[0].equalsIgnoreCase("grill"))return java.util.List.of("unlock","unlockall").stream().filter(value->value.startsWith(args[1])).toList();
        if(args.length==2&&args[0].equalsIgnoreCase("hud"))return java.util.List.of("on","off").stream().filter(value->value.startsWith(args[1])).toList();return super.completeCommand(sender,args);
    }
    @Override protected void additionalStatus(org.bukkit.command.CommandSender sender) {
        sender.sendMessage("麻木已接状态/时长/图标；原版客户端的24像素准星环移尚未还原，按部分支持统计");
        if(worldOils!=null)sender.sendMessage("油液原生状态就绪="+worldOils.ready()+", 推动/运动/坠落/物品浮力/呼吸/游泳状态/寻路处理就绪="+worldOils.entityPhysicsReady()+"；下潜输入/玩家预测仍未完成");
        if(pepperWorldgen!=null)sender.sendMessage("花椒森林生成配置="+pepperWorldgen.profileCount()+", 原生植被阶段就绪="+pepperWorldgen.generationReady());
    }
    @Override public void onLoad() {
        super.onLoad();
        net.momirealms.craftengine.core.plugin.config.template.argument.TemplateArguments.register(Key.of("kaleidoscope_grilling:tavern_enabled"),section->(node,arguments)->net.kaleidoscope.lib.api.runtime.ModulePlugin.enabled("KaleidoscopeTavernPlugin"));
        // AIR makes the kitchen's conditional parser skip this recipe without stopping other recipes.
        net.momirealms.craftengine.core.plugin.config.template.argument.TemplateArguments.register(Key.of("kaleidoscope_grilling:tavern_vinegar"),section->(node,arguments)->net.kaleidoscope.lib.api.runtime.ModulePlugin.enabled("KaleidoscopeTavernPlugin")?"kaleidoscope_tavern:vinegar|kaleidoscope_grilling:vinegar_ingredient":"minecraft:air");
        com.dirges.kaleidoscope.runtime.util.ConsumptionGuards.register(namespace(),getName());
        com.dirges.kaleidoscope.grilling.pantry.ClearSeasoningCrafting.register(this);
    }
    public void prepareNativeContent() {
        worldOils=new com.dirges.kaleidoscope.grilling.oil.NativeOilWorld(com.dirges.kaleidoscope.grilling.oil.NativeOilRegistry.register(context()));
    }
    public String namespace() { return "kaleidoscope_grilling"; }
    public String commandName() { return "kg"; }
    @Override protected java.util.Set<String> additionalStations() {
        return java.util.Set.of("threading");
    }

    @Override protected java.util.List<String> additionalRecipeDescriptions(String station) {
        if (skewers == null || !(station.equals("all") || station.equals("threading"))) return java.util.List.of();
        return skewers.recipes().stream()
                .filter(recipe -> recipe.ingredients().stream().noneMatch(java.util.Set::isEmpty))
                .map(recipe -> "穿串（按顺序） " + String.join(" → ", recipe.ingredients().stream()
                        .map(group -> String.join(" / ", group.stream().sorted().toList())).toList())
                        + " ⇒ " + recipe.result())
                .toList();
    }

    @Override protected java.util.List<net.kaleidoscope.lib.api.recipe.RecipeMenuService.Entry> additionalRecipeEntries() {
        if (skewers == null) return java.util.List.of();
        return skewers.recipes().stream()
                .filter(recipe -> recipe.ingredients().stream().noneMatch(java.util.Set::isEmpty))
                .map(recipe -> recipeEntry(recipe.raw() + "/threading", "穿串", recipe.ingredients(),
                        java.util.Set.of("minecraft:stick"), recipe.result(), 1,
                        java.util.List.of("副手拿木棍，主手按格子顺序穿料")))
                .toList();
    }

    @Override protected void registerCommands(){
        registerCommand(commandName(),"烟火配方与管理",java.util.List.of("kgrilling"),new io.papermc.paper.command.brigadier.BasicCommand(){
            @Override public void execute(io.papermc.paper.command.brigadier.CommandSourceStack source,String[] args){executeCommand(source.getSender(),commandName(),args);}
            @Override public java.util.Collection<String> suggest(io.papermc.paper.command.brigadier.CommandSourceStack source,String[] args){return completeCommand(source.getSender(),args);}
        });
        registerCommand("kgrack","选择附近高级厨具架的仓格并借还物品",new io.papermc.paper.command.brigadier.BasicCommand(){
            @Override public void execute(io.papermc.paper.command.brigadier.CommandSourceStack source,String[] args){if(source.getSender() instanceof org.bukkit.entity.Player player&&rackShortcuts!=null)rackShortcuts.openNearest(player);else source.getSender().sendMessage("该命令需要玩家执行");}
        });
    }
    public WorkstationController createController(BlockEntity entity, String station) {
        return switch (station) {
            case "grill" -> new GrillController(entity, this);
            case "oil_press" -> new OilPressController(entity, this);
            case "big_vat" -> new VatController(entity, this);
            default -> new WorkstationController(entity, this, station);
        };
    }
    @Override
    public void onEnable() {
        super.onEnable();
        ItemBehaviors.register(Key.of("kaleidoscope_grilling:placed_device"), (pack,path,id,section) ->
                new com.dirges.kaleidoscope.runtime.block.GuardedBlockItemBehavior(id,section.getNonNullIdentifier("block")));
        grassSeedDrops=new com.dirges.kaleidoscope.grilling.orchard.GrassSeedDrops();net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,grassSeedDrops);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,new com.dirges.kaleidoscope.grilling.cookery.CookeryVinegar(this));
        sweetPotatoPowder=new com.dirges.kaleidoscope.grilling.consumption.SweetPotatoPowder(this);net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,sweetPotatoPowder);
        knifeSources=new com.dirges.kaleidoscope.grilling.milestones.KnifeSources(this);
        fortressWart=new com.dirges.kaleidoscope.grilling.generation.FortressWartReplacement(this);
        oilParticles=new com.dirges.kaleidoscope.grilling.oil.NativeOilParticles(this);net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,oilParticles);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,oilViews);
        worldOils.installEntityPhysics(getClass().getClassLoader());
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,worldOils);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,new com.dirges.kaleidoscope.grilling.oil.OilDispenser(this));
        BlockBehaviors.register(Key.of("kaleidoscope_grilling:world_oil"),(block,section)->{
            Key bucket=section.getNonNullIdentifier("bucket");return new com.dirges.kaleidoscope.grilling.oil.NativeOilBlockBehavior(block,bucket,this,worldOils.pair(block.id().value()));
        });
        ItemBehaviors.register(Key.of("kaleidoscope_grilling:world_oil_bucket"),(pack,path,id,section)->new com.dirges.kaleidoscope.grilling.oil.NativeOilBucketBehavior(section.getNonNullIdentifier("block"),this::worldOilsReady,worldOils));
        ItemBehaviors.register(Key.of("kaleidoscope_grilling:oil_residue"),(pack,path,id,section)->new com.dirges.kaleidoscope.grilling.pantry.OilResidueBehavior(()->isEnabled()&&!CraftEngine.instance().isReloading()));
        effects = new GrillingEffects(this);
        effects.start();
        context().registerCustomEffects(effects.supportedIds(), effects);
        advancements=new com.dirges.kaleidoscope.grilling.milestones.GrillingAdvancements(this);CraftEngine.instance().packManager().registerConfigSectionParser(advancements);
        weddingCandy=new com.dirges.kaleidoscope.grilling.milestones.WeddingCandy(this);CraftEngine.instance().packManager().registerConfigSectionParser(weddingCandy);
        rackShortcuts=new com.dirges.kaleidoscope.grilling.rack.AdvancedRackShortcuts(this);net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,rackShortcuts);
        rackItems=new com.dirges.kaleidoscope.grilling.rack.AdvancedRackItems(this);CraftEngine.instance().packManager().registerConfigSectionParser(rackItems);
        BlockBehaviors.register(Key.of("kaleidoscope_grilling:advanced_rack"),(block,section)->new com.dirges.kaleidoscope.grilling.rack.AdvancedRackBehavior(block,this));
        ItemBehaviors.register(Key.of("kaleidoscope_grilling:advanced_rack"),(pack,path,id,section)->new com.dirges.kaleidoscope.grilling.rack.AdvancedRackItemBehavior(this));
        grillAmbience=new com.dirges.kaleidoscope.grilling.grill.GrillAmbience(this);net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,grillAmbience);
        BlockBehaviors.register(Key.of("kaleidoscope_grilling:grill"),(block,section)->new com.dirges.kaleidoscope.grilling.grill.GrillBehavior(block,this,section));
        grillingShapes=new com.dirges.kaleidoscope.grilling.grill.GrillingShapes();net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,grillingShapes);
        shapeUnload=new com.dirges.kaleidoscope.runtime.block.NativeShapeUnload(grillingShapes::close,worldOils::unload);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,new com.dirges.kaleidoscope.grilling.rack.AdvancedRackListener(this));
        pepperWorldgen=new com.dirges.kaleidoscope.grilling.generation.PepperWorldgen(this,fortressWart::decoration);
        CraftEngine.instance().packManager().registerConfigSectionParser(pepperWorldgen);net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,pepperWorldgen);pepperWorldgen.install();
        plantNeighborhoods=new com.dirges.kaleidoscope.grilling.orchard.PlantNeighborhoods(this);
        bookSupport=new com.dirges.kaleidoscope.grilling.skewers.BookSupportPhysics(this);net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,bookSupport);
        treeCaptures=new com.dirges.kaleidoscope.grilling.orchard.NativeTreeCapture.Guard(this);net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,treeCaptures);
        BlockBehaviors.register(Key.of("kaleidoscope_grilling:crop"),(block,section)->new com.dirges.kaleidoscope.grilling.orchard.GrillingCropBehavior(block,section,this));
        BlockBehaviors.register(Key.of("kaleidoscope_grilling:pepper_sapling"), (block,section)->new com.dirges.kaleidoscope.grilling.orchard.PepperSaplingBehavior(block,section,this));
        BlockBehaviors.register(Key.of("kaleidoscope_grilling:pepper_log"), (block,section)->new com.dirges.kaleidoscope.grilling.orchard.PepperLogPlacement(block));
        BlockBehaviors.register(Key.of("kaleidoscope_grilling:pepper_leaves"), (block,section)->new com.dirges.kaleidoscope.grilling.orchard.PepperLeavesBehavior(block,this));
        net.momirealms.craftengine.core.loot.function.LootFunctions.register(Key.of("kaleidoscope_grilling:grass_seed"),
                section -> new com.dirges.kaleidoscope.grilling.orchard.GrassSeedLoot(section.getFloat("chance", .125f)));
        skewers = new SkewerRecipes(this);
        skewerVisuals=new com.dirges.kaleidoscope.grilling.skewers.SkewerVisuals(this);CraftEngine.instance().packManager().registerConfigSectionParser(skewerVisuals);
        coldHouttuynia = new com.dirges.kaleidoscope.grilling.cookery.ColdHouttuyniaRecipe(this);
        com.dirges.kaleidoscope.grilling.skewers.SkewerBookRecipe.register(this);
        com.dirges.kaleidoscope.grilling.skewers.SkewerBookBehavior.register(this);
        seasonings = new SeasoningIngredients(this);
        oils = new OilProfiles(this);
        vatFluids = new com.dirges.kaleidoscope.grilling.pantry.VatFluids(this);
        CraftEngine.instance().packManager().registerConfigSectionParser(vatFluids);
        BlockBehaviors.register(Key.of("kaleidoscope_grilling:oil_appliance"), (block, section) -> new com.dirges.kaleidoscope.grilling.pantry.OilApplianceBehavior(block, this, section.getNonEmptyString("station")));
        ItemBehaviors.register(Key.of("kaleidoscope_grilling:oil_appliance"), (pack, path, id, section) -> new com.dirges.kaleidoscope.grilling.pantry.OilApplianceItemBehavior(section.getNonNullIdentifier("block"), this));
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,new com.dirges.kaleidoscope.grilling.pantry.OilApplianceListener(this));
        CraftEngine.instance().packManager().registerConfigSectionParser(skewers);
        CraftEngine.instance().packManager().registerConfigSectionParser(seasonings);
        CraftEngine.instance().packManager().registerConfigSectionParser(oils);
        BlockBehaviors.register(Key.of("kaleidoscope_grilling:oil_pot"), (block, section) -> new OilPotBehavior(block, this));
        BlockBehaviors.register(Key.of("kaleidoscope_grilling:skewer_plate"), (block, section) -> new SkewerPlateBehavior(block, this));
        ItemBehaviors.register(Key.of("kaleidoscope_grilling:skewer_plate"), (pack, path, id, section) -> new SkewerPlateItemBehavior(this, section.getBoolean("packed", true)));
        net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviors.register(Key.of("kaleidoscope_grilling:seasoning_bottle"),
                (def, section) -> com.dirges.kaleidoscope.runtime.block.entity.render.StackFurniture.template(def,
                        f -> new com.dirges.kaleidoscope.grilling.pantry.SeasoningBottleController(f,this)));
        ItemBehaviors.register(Key.of("kaleidoscope_grilling:seasoning_bottle"), (pack, path, id, section) -> new SeasoningItemBehavior(net.momirealms.craftengine.bukkit.item.behavior.FurnitureItemBehavior.FACTORY.create(pack,path,id,section), section.getBoolean("pending", false)));
        var seasoningListener = new SeasoningListener(this);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,seasoningListener);
        var oilListener = new OilPotListener(this);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,oilListener);
        for (var player : getServer().getOnlinePlayers()) net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(this, task -> oilListener.hydrate(player), null);
        for (var player : getServer().getOnlinePlayers()) net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(this, task -> seasoningListener.hydrate(player), null);
        foodReturns=context().inventories().deliveryQueue("pending-food-containers-v1.tsv",net.kaleidoscope.lib.api.inventory.InventoryService.DeliveryMode.BATCH);
        GrillingListener listener = new GrillingListener(this);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,listener);
        skewerEating=new SkewerEating(this,listener);net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,skewerEating);CraftEngine.instance().packManager().registerConfigSectionParser(skewerEating);
        bookTooltips=new com.dirges.kaleidoscope.grilling.skewers.SkewerBookTooltips(this);
        foodTooltips=new com.dirges.kaleidoscope.grilling.consumption.GrillingFoodTooltips(this);
        seasoningUse=new com.dirges.kaleidoscope.grilling.pantry.SeasoningUse(this);
        hotFood = new HotFoodConsumption(this, listener::foodEffects);
        registerNativeConsumption(hotFood::nonPlayerFinished, listener::foodEffects);
        hotFood.install();
        grillActions=new com.dirges.kaleidoscope.grilling.grill.GrillActions(this);
        hotFoodStorage = new HotFoodMaintenance(this); hotFoodStorage.install();
        plateEating = new SkewerPlateEating(this, hotFood);
        itemFinish = new com.dirges.kaleidoscope.grilling.consumption.GrillingItemFinishBridge(this);
        bookRemainders=new com.dirges.kaleidoscope.grilling.skewers.NativeSkewerBookRemainder(
                stack -> isEnabled() ? bookRemainderHandler.apply(stack) : null);
        var plateListener = new SkewerPlateListener(this); net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this,plateListener);
        for (var player : getServer().getOnlinePlayers()) net.kaleidoscope.lib.api.runtime.ModuleTasks.entity(player).run(this, task -> plateListener.hydrate(player), null);
        // cookery is a hard dependency. The host publishes enabled flags only after
        // every activation callback in this batch has registered its CE parsers.
        cookery = new CookeryIntegration(this);
        cookery.activate();
        if (!effects.cursedSkewerSupported()) getLogger().warning("Grilling native damage registration is missing; ordinary_skewer consumption is blocked.");
    }

    @Override public void onDisable() {
        try (var effectSystems=effects;var knifeDrops=knifeSources;var seeds=grassSeedDrops;var fortress=fortressWart;var unload=shapeUnload;var nativeOilWorld=worldOils;var kitchen=cookery;var nativeFood=hotFood;
             var storage=hotFoodStorage;var seasoningSounds=seasoningUse;var actions=grillActions;var nativeItems=itemFinish;var nativeBook=bookRemainders;var cold=coldHouttuynia;var shapes=grillingShapes;
             var forest=pepperWorldgen;var shortcuts=rackShortcuts;var ambience=grillAmbience;var oilDisplay=oilParticles;var oilUpdates=oilViews;var bites=skewerEating;var plantReads=plantNeighborhoods;var treeProposals=treeCaptures;var candyEvent=weddingCandy;var nativeProgress=advancements;var bookPhysics=bookSupport;var recipePreviews=bookTooltips;var foodHints=foodTooltips) {
            // Closing every registered scope must continue if an earlier native reset fails.
        } finally {try{try{com.dirges.kaleidoscope.grilling.grill.GrillAutomationApi.clearTracking();}finally{com.dirges.kaleidoscope.grilling.pantry.OilPotController.clearPlacements();}}finally{super.onDisable();}}
    }
}
