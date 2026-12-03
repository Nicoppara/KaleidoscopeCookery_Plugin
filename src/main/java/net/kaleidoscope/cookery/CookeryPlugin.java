package net.kaleidoscope.cookery;

import net.kaleidoscope.cookery.api.CookeryCatalog;
import net.kaleidoscope.cookery.api.MillstoneAccess;
import net.kaleidoscope.cookery.config.MobLists;
import net.kaleidoscope.cookery.millstone.MillstoneAccessService;
import net.kaleidoscope.cookery.millstone.MillstoneAnimalPolicy;
import net.kaleidoscope.cookery.basin.BasinBehavior;
import net.kaleidoscope.cookery.basin.BasinTargets;
import net.kaleidoscope.cookery.chopping.ChoppingAssets;
import net.kaleidoscope.cookery.chopping.ChoppingBehavior;
import net.kaleidoscope.cookery.config.CookeryYaml;
import net.kaleidoscope.cookery.hint.HintService;
import net.kaleidoscope.cookery.menu.RecipeMenu;
import net.kaleidoscope.cookery.menu.RecipeMenuLayout;
import net.kaleidoscope.cookery.millstone.MillstoneAnimalClicks;
import net.kaleidoscope.cookery.millstone.MillstoneBehavior;
import net.kaleidoscope.cookery.millstone.MillstoneRecipes;
import net.kaleidoscope.cookery.millstone.MillstoneTicker;
import net.kaleidoscope.cookery.message.CookeryMessages;
import net.kaleidoscope.cookery.render.IngredientTicker;
import net.kaleidoscope.cookery.render.packet.ItemDisplaySet;
import net.kaleidoscope.cookery.stockpot.StockpotBehavior;
import net.kaleidoscope.cookery.stockpot.StockpotRecipes;
import net.kaleidoscope.cookery.stockpot.StockpotTargets;
import net.kaleidoscope.cookery.wok.PotBehavior;
import net.kaleidoscope.cookery.wok.WokCatalog;
import net.kaleidoscope.cookery.wok.WokRecipes;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviors;
import net.momirealms.craftengine.libraries.yaml.route.Route;
import net.momirealms.sparrow.reflection.SReflection;
import net.momirealms.sparrow.ui.SparrowUI;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;

public final class CookeryPlugin extends JavaPlugin implements Listener {
    private final StockpotTargets stockpotTargets = new StockpotTargets(this);
    private final BasinTargets basinTargets = new BasinTargets();
    private final IngredientTicker ingredients = new IngredientTicker(this);
    private final MillstoneAnimalClicks millstoneAnimals = new MillstoneAnimalClicks(this);
    private final MillstoneTicker millstones = new MillstoneTicker(this);
    private ChoppingAssets chopping;
    private HintService hints;
    private RecipeMenu wokMenu;
    private RecipeMenu stockpotMenu;
    private CookeryCatalog catalog;
    private MillstoneAccess millstoneAccess;
    private VanillaLeashRules leashRules;

    @Override
    public void onLoad() {
        var configured = CookeryYaml.loadSetting(this, "config.yml");
        var oldHints = configured.getSectionOrNull(Route.from("pot", "hints"));
        if (oldHints != null) {
            // 旧配置的提示选项继续生效，新位置的显式值优先
            var current = configured.getSectionOrNull(Route.from("hints"));
            if (current == null) {
                configured.setSubNode("hints", oldHints.representValue());
            } else {
                CookeryYaml.withDefaults(current, oldHints);
            }
        }
        var defaults = CookeryYaml.resource("config.yml");
        var referenceRoute = Route.from("vanilla-mob-reference");
        var reference = defaults.getValue(referenceRoute);
        boolean refreshReference = !reference.equals(configured.getValue(referenceRoute));
        boolean migrateMobs = configured.getValue(Route.from("vanilla-leash")) == null
                || configured.getValue(Route.from("millstone-animals")) == null;
        boolean updatedAnimalDefaults = MillstoneAnimalPolicy.updateOldDefaults(configured.getSectionOrNull(Route.from("millstone-animals")));
        if (refreshReference) configured.setSubNode("vanilla-mob-reference", reference);
        var config = CookeryYaml.withDefaults(configured, defaults);
        if (migrateMobs || refreshReference || updatedAnimalDefaults) {
            try {
                configured.save(getDataFolder().toPath().resolve("config.yml"));
            } catch (IOException error) {
                getLogger().warning("Could not write mob settings to config.yml: " + error.getMessage());
            }
        }
        var millstonePolicy = MillstoneAnimalPolicy.load(CookeryYaml.section(config, "millstone-animals"));
        millstoneAccess = new MillstoneAccessService(millstonePolicy);
        var vanillaLeash = CookeryYaml.section(config, "vanilla-leash");
        if (vanillaLeash.getBooleanOrDefault(false, Route.from("override"))) {
            leashRules = new VanillaLeashRules(MobLists.load(vanillaLeash));
        }
        var messages = new CookeryMessages(this, config);
        var wok = WokRecipes.load(config, CookeryYaml.loadSetting(this, "wok-ingredients.yml"),
                CookeryYaml.loadSetting(this, "wok-recipes.yml"));
        try {
            chopping = new ChoppingAssets(CookeryYaml.loadSetting(this, "chopping-ingredients.yml"),
                    getDataFolder().toPath().resolve("generated-chopping.zip"));
        } catch (IOException error) {
            throw new IllegalStateException("Cannot build chopping board resource assets", error);
        }
        BlockBehaviors.register(ChoppingAssets.BOARD, ChoppingBehavior.factory(this, chopping));
        BlockBehaviors.register(BasinBehavior.TYPE, BasinBehavior.factory(this, messages, basinTargets));
        var wokLayout = RecipeMenuLayout.load(CookeryYaml.loadSetting(this, "wok-menu.yml"));
        var stockpot = StockpotRecipes.load(CookeryYaml.loadSetting(this, "stockpot-recipes.yml"));
        var stockpotLayout = RecipeMenuLayout.load(CookeryYaml.loadSetting(this, "stockpot-menu.yml"), true);
        hints = new HintService(this, CookeryYaml.section(config, "hints"), ingredients);
        SReflection.setAsmClassPrefix("KaleidoscopeCookery");
        FurnitureBehaviors.register(MillstoneBehavior.TYPE, MillstoneBehavior.factory(messages, millstones, millstoneAnimals, millstonePolicy,
                MillstoneRecipes.load(CookeryYaml.loadSetting(this, "millstone-recipes.yml"))));
        wokMenu = new RecipeMenu(this, messages, wok.catalog(), wokLayout, ingredients, "wok");
        stockpotMenu = new RecipeMenu(this, messages, stockpot.catalog(), stockpotLayout, ingredients, "stockpot");
        catalog = new WokCatalog(wok);
        BlockBehaviors.register(PotBehavior.TYPE, PotBehavior.factory(this, messages, wokMenu, hints, wok));
        BlockBehaviors.register(StockpotBehavior.TYPE,
                StockpotBehavior.factory(this, messages, stockpotMenu, hints, ingredients, stockpotTargets, stockpot));
    }

    @Override
    public void onEnable() {
        SparrowUI.getInstance().setUp(this);
        getServer().getServicesManager().register(CookeryCatalog.class, catalog, this, ServicePriority.Normal);
        getServer().getServicesManager().register(MillstoneAccess.class, millstoneAccess, this, ServicePriority.Normal);
        var listeners = getServer().getPluginManager();
        if (leashRules != null) listeners.registerEvents(leashRules, this);
        listeners.registerEvents(this, this);
        listeners.registerEvents(chopping, this);
        hints.start();
        listeners.registerEvents(stockpotTargets, this);
        listeners.registerEvents(basinTargets, this);
        listeners.registerEvents(millstones, this);
        millstoneAnimals.start();
    }

    @Override
    public void onDisable() {
        if (wokMenu != null) {
            wokMenu.close();
        }
        if (stockpotMenu != null) {
            stockpotMenu.close();
        }
        getServer().getServicesManager().unregisterAll(this);
        ingredients.clear();
        millstoneAnimals.close();
        millstones.clear();
        if (hints != null) {
            hints.stop();
        }
        stockpotTargets.clear();
        basinTargets.clear();
        ItemDisplaySet.clearAll();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        ItemDisplaySet.forgetPlayer(event.getPlayer().getUniqueId());
    }
}
