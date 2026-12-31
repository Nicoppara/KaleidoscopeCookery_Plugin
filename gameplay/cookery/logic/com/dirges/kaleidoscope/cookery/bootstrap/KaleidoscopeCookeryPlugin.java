package com.dirges.kaleidoscope.cookery.bootstrap;

import com.dirges.kaleidoscope.cookery.stations.steam.SteamerFallingBlockListener;
import com.dirges.kaleidoscope.cookery.stations.steam.SteamerTransientBlockListener;
import com.dirges.kaleidoscope.cookery.interaction.CustomBlockPlaceProtectionListener;
import com.dirges.kaleidoscope.cookery.interaction.DisplayTrackingListener;
import com.dirges.kaleidoscope.cookery.stations.milling.MillstoneAnimalListener;
import com.dirges.kaleidoscope.cookery.stations.milling.MillstoneDamageListener;
import com.dirges.kaleidoscope.cookery.stations.milling.MillstonePlaceListener;
import com.dirges.kaleidoscope.cookery.furnishing.TrashCanLandListener;
import com.dirges.kaleidoscope.cookery.furnishing.TrashCanListener;
import com.dirges.kaleidoscope.cookery.furnishing.ScarecrowTrampleListener;
import com.dirges.kaleidoscope.cookery.harvest.PaddyTillListener;
import com.dirges.kaleidoscope.cookery.furnishing.TrashCanRespawnListener;
import com.dirges.kaleidoscope.cookery.stations.steam.SteamerBehavior;
import com.dirges.kaleidoscope.cookery.stations.FruitBasketController;
import com.dirges.kaleidoscope.cookery.stations.MillstoneController;
import com.dirges.kaleidoscope.cookery.stations.ScarecrowController;
import com.dirges.kaleidoscope.cookery.stations.TrashCanController;
import com.dirges.kaleidoscope.cookery.stations.display.ItemDisplaySet;
import com.dirges.kaleidoscope.cookery.furnishing.FruitBasketCatGoal;
import com.dirges.kaleidoscope.cookery.furnishing.FruitBasketCatListener;
import com.dirges.kaleidoscope.cookery.dining.SkewerTemptGoal;
import com.dirges.kaleidoscope.cookery.ingredients.CaterpillarListener;
import com.dirges.kaleidoscope.cookery.ingredients.BaoziThrowListener;
import com.dirges.kaleidoscope.cookery.dining.DishCarrierListener;
import com.dirges.kaleidoscope.cookery.lunchbag.LunchBagListener;
import com.dirges.kaleidoscope.cookery.kitchen.BlockTags;
import com.dirges.kaleidoscope.cookery.kitchen.ItemTags;
import com.dirges.kaleidoscope.cookery.kitchen.MillstoneAnimals;
import com.dirges.kaleidoscope.cookery.cooking.DishCarriers;
import com.dirges.kaleidoscope.cookery.cooking.FoodGroups;
import com.dirges.kaleidoscope.cookery.cooking.FoodRecipeManager;
import com.dirges.kaleidoscope.cookery.menus.RecipeMenuConfig;
import com.dirges.kaleidoscope.cookery.menus.input.AnvilTextPrompt;
import com.dirges.kaleidoscope.cookery.ingredients.ItemIcons;
import com.dirges.kaleidoscope.cookery.world.BlockEntityNbt;
import com.dirges.kaleidoscope.cookery.messages.ConsoleMessages;
import com.dirges.kaleidoscope.cookery.interaction.FoliaUtil;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.UUIDUtils;

import java.util.UUID;
import com.dirges.kaleidoscope.cookery.interaction.PlacementGuard;
import com.dirges.kaleidoscope.cookery.interaction.UniverseSpigotUtil;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import com.dirges.kaleidoscope.cookery.milestones.AdvancementTracker;
import com.dirges.kaleidoscope.cookery.milestones.AdvancementPlacementListener;
import com.dirges.kaleidoscope.cookery.milestones.AdvancementGameplayListener;

public final class KaleidoscopeCookeryPlugin extends com.dirges.kaleidoscope.runtime.plugin.EffectModule {

    // 各 region 线程都会读 onEnable 的写入靠 volatile 保证可见
    private static volatile KaleidoscopeCookeryPlugin instance;
    private Runnable unregisterExpansion;
    private volatile AdvancementTracker advancementTracker;
    private BaoziThrowListener baoziThrows;
    private SteamerTransientBlockListener steamerTransients;

    public void onEnable() {
        instance = this;
        activation++;
        foodEffects=new com.dirges.kaleidoscope.runtime.effect.EffectProfiles(this);
        net.momirealms.craftengine.core.plugin.CraftEngine.instance().packManager().registerConfigSectionParser(foodEffects);
        foodTooltips=new com.dirges.kaleidoscope.runtime.item.FoodTooltips(this, foodEffects, java.util.Set.of(
                "kaleidoscopecookery:candied_glow_berry_skewer",
                "kaleidoscopecookery:caterpillar_skewer"));
        effectHud=new com.dirges.kaleidoscope.runtime.effect.EffectHud(this);
        kitchenEffects=com.dirges.kaleidoscope.runtime.effect.CookeryEffects.register(this,this::recordAdvancementEvent);
        context.registerListener(new org.bukkit.event.Listener(){
            @org.bukkit.event.EventHandler public void register(org.bukkit.event.player.PlayerRegisterChannelEvent e){effectHud.channelChanged(e.getPlayer(),e.getChannel());}
            @org.bukkit.event.EventHandler public void unregister(org.bukkit.event.player.PlayerUnregisterChannelEvent e){effectHud.channelChanged(e.getPlayer(),e.getChannel());}
        });
        warmUpShutdownClasses();
        saveDefaultConfig();
        ConsoleMessages.load(this);
        RecipeMenuConfig.load();
        ItemIcons.generate();
        context.messages().defaults(java.util.Map.of("recipe.denied", "<red>你没有权限使用该指令，缺少 {permission}"));
        com.dirges.kaleidoscope.cookery.menus.SharedKitchenMenus.register(context);

        FoodRecipeManager.registerParsers();
        MillstoneAnimals.registerParser();
        ItemTags.registerParser();
        FoodGroups.registerParser();
        DishCarriers.registerParser();
        BlockTags.registerParser();
        context.registerListener(new com.dirges.kaleidoscope.cookery.stations.QuickKnife());
        context.registerListener(new com.dirges.kaleidoscope.cookery.stations.ContentsRepairGuard());
        context.registerListener(new DishCarrierListener());
        context.registerListener(new com.dirges.kaleidoscope.cookery.ingredients.HamSlicesCraft());
        context.registerListener(new com.dirges.kaleidoscope.cookery.stations.KitchenEvents());
        binder = new com.dirges.kaleidoscope.cookery.ingredients.RecipeBinder(owner());
        context.registerListener(binder);
        preview = new com.dirges.kaleidoscope.cookery.stations.KitchenPreview.Channel(owner());
        context.registerListener(preview);
        context.registerListener(new CaterpillarListener());
        baoziThrows = new BaoziThrowListener(owner());
        context.registerListener(baoziThrows);
        context.registerListener(new MillstoneDamageListener());
        context.registerListener(new MillstoneAnimalListener());
        context.registerListener(new MillstonePlaceListener());
        context.registerListener(new SteamerFallingBlockListener());
        steamerTransients = new SteamerTransientBlockListener(this);
        context.registerListener(new CustomBlockPlaceProtectionListener());
        context.registerListener(new FruitBasketCatListener(owner()));
        context.registerListener(SkewerTemptGoal.listener(owner()));
        context.registerListener(new TrashCanListener());
        if (UniverseSpigotUtil.isUniverseSpigot()) {
            context.registerListener(new TrashCanLandListener());
        }
        context.registerListener(new ScarecrowTrampleListener());
        context.registerListener(new PaddyTillListener());
        context.registerListener(new DisplayTrackingListener());
        context.registerListener(new LunchBagListener());
        context.registerListener(new CraftEngineRegistryCheckListener(this));
        TrashCanRespawnListener.register(this);
        context.registerListener(new AnvilTextPrompt());
        LootFormulas.register();
        Conditions.register();
        BlockBehaviors.register();
        com.dirges.kaleidoscope.cookery.furnishing.DiningFurniture.register(this);
        ItemBehaviors.register();
        FurnitureBehaviors.register();
        context.registerListener(new AdvancementPlacementListener());
        context.registerListener(new AdvancementGameplayListener());
        setupAdvancements();
        setupPlaceholders();

        getLogger().info(ConsoleMessages.t("plugin.enabled"));
    }

    public void onDisable() {
        if(foodEffects!=null)net.momirealms.craftengine.core.plugin.CraftEngine.instance().packManager().unregisterConfigSectionParser(foodEffects);
        try(var hud=effectHud;var effects=kitchenEffects;var tips=foodTooltips){} finally {foodTooltips=null;effectHud=null;kitchenEffects=null;}
        com.dirges.kaleidoscope.cookery.stations.LanternLinks.clear();
        if (preview != null) preview.close();
        if (binder != null) binder.close();
        if (instance != this) return;
        com.dirges.kaleidoscope.cookery.editor.RecipeEditService.close();
        com.dirges.kaleidoscope.cookery.cooking.RecipeLoadRecovery.close();
        com.dirges.kaleidoscope.cookery.cooking.FoodRecipeRegistry.instance().close();
        if (steamerTransients != null) steamerTransients.close();
        if (baoziThrows != null) baoziThrows.close();
        closeAdvancements();
        FoliaUtil.shutdown();
        // 关服时把还在垃圾桶里的玩家放出来 还原模式与头盔
        TrashCanController.releaseAll();
        ScarecrowController.clearIndex();
        MillstoneController.clearAll();
        SteamerBehavior.clearAll();
        FruitBasketCatGoal.clearAll();
        FruitBasketController.clearIndex();
        ItemDisplaySet.clearAll();
        com.dirges.kaleidoscope.runtime.block.entity.render.ItemDisplaySlots.close(this);
        AnvilTextPrompt.clearAll();
        PlacementGuard.clear();
        unregisterPlaceholders();
        instance = null;
    }

    private void warmUpShutdownClasses() {
        UUIDUtils.uuidToIntArray(new UUID(0L, 0L));
        BlockEntityNbt.itemTag(Item.empty());
    }


    // Isolate the optional PlaceholderAPI superclass until the dependency is enabled.
    private static final class Placeholders {
        static Runnable register(KaleidoscopeCookeryPlugin plugin) {
            var expansion = new com.dirges.kaleidoscope.cookery.messages.KaleidoscopeCookeryExpansion(plugin);
            return expansion.register() ? expansion::unregister : null;
        }
    }

    private void setupPlaceholders() {
        if (!getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) return;
        try {
            unregisterExpansion = Placeholders.register(this);
            if (unregisterExpansion != null) {
                getLogger().info("Registered PlaceholderAPI expansion: kaleidoscopecookery");
            } else {
                getLogger().warning("PlaceholderAPI expansion registration returned false.");
            }
        } catch (RuntimeException | LinkageError e) {
            getLogger().warning("Failed to register PlaceholderAPI expansion: " + e.getMessage());
        }
    }

    private void setupAdvancements() {
        if (advancementTracker != null || !getConfig().getBoolean("advancements.enabled", true)
                || !context.advancements().available()) return;
        advancementTracker = new com.dirges.kaleidoscope.cookery.milestones.UltimateAdvancementIntegration(this);
    }

    public void reloadAdvancements() {
        if (!getConfig().getBoolean("advancements.enabled", true)) {
            closeAdvancements();
            return;
        }
        setupAdvancements();
        if (advancementTracker != null) {
            try {
                advancementTracker.reload();
            } catch (RuntimeException | LinkageError exception) {
                getLogger().log(java.util.logging.Level.WARNING, "森罗厨房成就注册失败", exception);
                closeAdvancements();
            }
        }
    }

    public void recordAdvancementEvent(org.bukkit.entity.Player player, String event) {
        AdvancementTracker tracker = advancementTracker;
        if (tracker != null) tracker.recordEvent(player, event);
    }

    private void closeAdvancements() {
        AdvancementTracker tracker = advancementTracker;
        advancementTracker = null;
        if (tracker != null) {
            try { tracker.close(); }
            catch (RuntimeException | LinkageError exception) {
                getLogger().warning("关闭成就集成失败：" + exception.getMessage());
            }
        }
    }

    private void unregisterPlaceholders() {
        var unregister = unregisterExpansion;
        unregisterExpansion = null;
        if (unregister == null) return;
        try {
            unregister.run();
        } catch (RuntimeException | LinkageError e) {
            getLogger().warning("Failed to unregister PlaceholderAPI expansion: " + e.getMessage());
        }
    }

    public static KaleidoscopeCookeryPlugin instance() {
        return instance;
    }

    private com.dirges.kaleidoscope.cookery.ingredients.RecipeBinder binder;
    private com.dirges.kaleidoscope.cookery.stations.KitchenPreview.Channel preview;
    private final net.kaleidoscope.lib.api.ModuleContext context;
    private volatile org.bukkit.configuration.file.YamlConfiguration config;
    private com.dirges.kaleidoscope.runtime.item.FoodTooltips foodTooltips;
    private com.dirges.kaleidoscope.runtime.effect.EffectProfiles foodEffects;
    public void applyFoodEffects(org.bukkit.entity.Player actor,String id){
        foodEffects.apply(actor,id,1,kitchenEffects);
    }
    private volatile long activation;
    private com.dirges.kaleidoscope.runtime.effect.CookeryEffects kitchenEffects;
    private com.dirges.kaleidoscope.runtime.effect.EffectHud effectHud;
    @Override public String namespace(){return "kaleidoscopecookery";}
    @Override public long activation(){return activation;}
    @Override public void refreshEffectHud(org.bukkit.entity.Player player){if(effectHud!=null)effectHud.update(player,kitchenEffects,null);}
    @Override public void heartbeatEffectHud(org.bukkit.entity.Player player){if(effectHud!=null)effectHud.heartbeat(player,kitchenEffects,null);}
    @Override public void clearEffectHud(org.bukkit.entity.Player player){if(effectHud!=null)effectHud.remove(player);}
    public java.util.function.Function<org.bukkit.entity.LivingEntity,java.util.Map<String,Integer>> effectDurations(){
        return kitchenEffects==null?null:kitchenEffects::durations;
    }
    public java.util.function.BiConsumer<org.bukkit.entity.LivingEntity,java.util.Map<String,Integer>> boostNewEffects(){
        return kitchenEffects==null?null:kitchenEffects::boostNew;
    }
    public KaleidoscopeCookeryPlugin(net.kaleidoscope.lib.api.ModuleContext context) { super(context,"KaleidoscopeCookeryPlugin",context.moduleVersion()); this.context = context; }
    public net.kaleidoscope.lib.api.ModuleContext context() { return context; }
    public org.bukkit.plugin.Plugin owner() { return context.owner(); }
    public org.bukkit.Server getServer() { return owner().getServer(); }
    public String version() { return context.moduleVersion(); }
    public java.util.logging.Logger getLogger() { return context.logger(); }
    public java.io.File getDataFolder() { return context.dataDirectory().toFile(); }
    public java.io.InputStream getResource(String path) { return context.resource(path); }
    public ClassLoader getClassLoader() { return getClass().getClassLoader(); }
    public org.bukkit.configuration.file.YamlConfiguration getConfig() { if (config == null) reloadConfig(); return config; }
    public void reloadSettings() {
        kitchenEffects.reloadSettings(this::reloadConfig);
        ConsoleMessages.load(this);
        reloadAdvancements();
    }

    public void reloadConfig() {
        try {
            var next = new org.bukkit.configuration.file.YamlConfiguration();
            var path = context.dataDirectory().resolve("config.yml");
            if (java.nio.file.Files.exists(path)) next.load(path.toFile());
            try {
                var rules=com.dirges.kaleidoscope.runtime.effect.SatiatedShield.read(next);
                if(kitchenEffects!=null) kitchenEffects.configureShield(rules);
            } catch (IllegalArgumentException invalid) {
                getLogger().warning(invalid.getMessage()+"，饱腹代偿继续沿用上一组有效设置。");
            }
            config = next;
        } catch (java.io.IOException | org.bukkit.configuration.InvalidConfigurationException e) { throw new IllegalStateException("Cannot load kitchen config", e); }
    }
    public void saveDefaultConfig() {
        importLegacyData();
        var path = context.dataDirectory().resolve("config.yml");
        if (!java.nio.file.Files.exists(path)) try (var stream = getResource("config.yml")) {
            if (stream != null) java.nio.file.Files.copy(stream, path);
        } catch (java.io.IOException e) { throw new IllegalStateException("Cannot save kitchen config", e); }
        reloadConfig();
        if(!config.contains("satiated_shield") && java.nio.file.Files.isRegularFile(path)) {
            try(var stream=getResource("config.yml")){
                if(stream==null)return;
                String defaults=new String(stream.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
                int start=defaults.indexOf("# 饱腹代偿");
                if(start<0)return;
                String merged=java.nio.file.Files.readString(path)+"\n\n"+defaults.substring(start);
                var checked=new org.bukkit.configuration.file.YamlConfiguration();
                checked.loadFromString(merged);
                java.nio.file.Files.writeString(path,"\n\n"+defaults.substring(start),java.nio.file.StandardOpenOption.APPEND);
                config=checked;
            }catch(java.io.IOException|org.bukkit.configuration.InvalidConfigurationException ex){
                getLogger().warning("无法追加饱腹代偿配置，使用默认值。"+ex.getMessage());
            }
        }
    }
}
