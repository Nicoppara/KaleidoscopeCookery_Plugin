package net.kaleidoscope.cookery.wok;

import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.yaml.YamlDocument;
import net.momirealms.craftengine.libraries.yaml.route.Route;
import net.momirealms.sparrow.reflection.SReflection;
import net.kaleidoscope.cookery.api.CookeryCatalog;
import net.kaleidoscope.cookery.basin.BasinBehavior;
import net.kaleidoscope.cookery.basin.BasinTargets;
import net.kaleidoscope.cookery.chopping.ChoppingAssets;
import net.kaleidoscope.cookery.chopping.ChoppingBehavior;
import net.kaleidoscope.cookery.stockpot.StockpotBehavior;
import net.kaleidoscope.cookery.stockpot.StockpotTargets;
import net.kaleidoscope.cookery.stockpot.StockpotRecipes;
import net.kaleidoscope.cookery.render.CarrierNotice;
import net.kyori.adventure.text.Component;
import net.kaleidoscope.cookery.wok.render.ItemDisplaySet;
import net.momirealms.sparrow.ui.SparrowUI;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

public final class CookeryPlugin extends JavaPlugin implements Listener {
    public static final int INGREDIENT_MOTION_TICKS = 20;
    static final String NAMESPACE = "kaleidoscopecookery";
    static final Key POT = Key.of(NAMESPACE, "pot");
    static final Key OIL = Key.of(NAMESPACE, "oil");
    static final Key SHOVEL = Key.of(NAMESPACE, "kitchen_shovel_no_oil");
    static final Key OILED_SHOVEL = Key.of(NAMESPACE, "kitchen_shovel_has_oil");
    private WokRecipes rules;
    private ChoppingAssets chopping;
    private Map<String, String> chinese;
    private Map<String, String> english;
    private String languageMode;
    private WokMenuLayout menuLayout;
    private RecipeMenu recipeMenu;
    private RecipeMenu stockpotMenu;
    private StockpotRecipes stockpotRules;
    private WokMenuLayout stockpotLayout;
    private IngredientHints.Style hintStyle;
    private IngredientHints.Labels hintLabels;
    private final StockpotTargets stockpotTargets = new StockpotTargets(this);
    private final BasinTargets basinTargets = new BasinTargets();
    private final HintAudience hintAudience = new HintAudience();
    private HintFocus hintFocus;
    private final IngredientRotation ingredientRotation = new IngredientRotation(this);

    @Override
    public void onLoad() {
        var config = CookeryYaml.withDefaults(loadSetting("config.yml"), CookeryYaml.resource("config.yml"));
        Path legacy = dataPath("messages.yml");
        var legacyMessages = Files.notExists(legacy) ? Map.<String, String>of()
                : CookeryYaml.messages(CookeryYaml.load(legacy));
        chinese = loadLang("lang/zh_cn.yml", legacyMessages);
        english = loadLang("lang/en_us.yml", Map.of());
        languageMode = config.getStringOrDefault("zh_cn", Route.from("language"));
        rules = WokRecipes.load(config, loadSetting("wok-ingredients.yml"), loadSetting("wok-recipes.yml"));
        try {
            chopping = new ChoppingAssets(loadSetting("chopping-ingredients.yml"), dataPath("generated-chopping.zip"));
        } catch (IOException error) {
            throw new IllegalStateException("Cannot build chopping board resource assets", error);
        }
        BlockBehaviors.register(ChoppingAssets.BOARD, ChoppingBehavior.factory(this, chopping));
        BlockBehaviors.register(BasinBehavior.TYPE, BasinBehavior.factory(this, basinTargets));
        menuLayout = WokMenuLayout.load(loadSetting("wok-menu.yml"));
        stockpotRules = StockpotRecipes.load(loadSetting("stockpot-recipes.yml"));
        stockpotLayout = WokMenuLayout.load(loadSetting("stockpot-menu.yml"), true);
        hintStyle = IngredientHints.Style.load(config);
        if (config.getStringOrDefault("ce", Route.from("pot", "hints", "visibility")).equalsIgnoreCase("ray")) {
            hintFocus = new HintFocus(this);
        }
        hintLabels = IngredientHints.labels(hintStyle);
        SReflection.setAsmClassPrefix("KaleidoscopeCookery");
        BlockBehaviors.register(Key.of(NAMESPACE, "cooking_pot"),
                (block, section) -> new PotBehavior(this, block, section.path(), rules));
        BlockBehaviors.register(Key.of(NAMESPACE, "stockpot"), StockpotBehavior.factory(this, stockpotTargets, stockpotRules));
    }

    @Override
    public void onEnable() {
        SparrowUI.getInstance().setUp(this);
        recipeMenu = new RecipeMenu(this, rules.catalog(), menuLayout, ingredientRotation, "wok");
        stockpotMenu = new RecipeMenu(this, stockpotRules.catalog(), stockpotLayout, ingredientRotation, "stockpot");
        getServer().getServicesManager().register(CookeryCatalog.class, new WokCatalog(rules), this, ServicePriority.Normal);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(chopping, this);
        getServer().getPluginManager().registerEvents(hintFocus == null ? hintAudience : hintFocus, this);
        if (hintFocus != null) {
            hintFocus.start();
        }
        getServer().getPluginManager().registerEvents(stockpotTargets, this);
        getServer().getPluginManager().registerEvents(basinTargets, this);
    }

    @Override
    public void onDisable() {
        if (recipeMenu != null) {
            recipeMenu.close();
        }
        if (stockpotMenu != null) {
            stockpotMenu.close();
        }
        getServer().getServicesManager().unregisterAll(this);
        ingredientRotation.clear();
        hintAudience.clear();
        if (hintFocus != null) {
            hintFocus.stop();
        }
        stockpotTargets.clear();
        basinTargets.clear();
        ItemDisplaySet.clearAll();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        ItemDisplaySet.forgetPlayer(event.getPlayer().getUniqueId());
    }

    void openRecipeMenu(Player player, PotController pot) {
        recipeMenu.open(player, pot);
    }

    public void openStockpotMenu(Player player, RecipeStation pot) {
        stockpotMenu.open(player, pot);
    }

    public IngredientHints createHints(RecipeStation pot) {
        return new IngredientHints(this, pot, hintAudience, hintFocus, hintStyle, hintLabels, ingredientRotation);
    }

    public void startIngredientMotion(BooleanSupplier motion) {
        ingredientRotation.start(motion);
    }

    public void stopIngredientMotion(BooleanSupplier motion) {
        ingredientRotation.stop(motion);
    }

    public void carrierNotice(net.momirealms.craftengine.core.entity.player.Player player, String key, Key carrier) {
        CarrierNotice.send(player, message((Player) player.platformPlayer(), key), carrier);
    }

    public void menuNotice(Player player, String key) {
        player.sendActionBar(Component.text(message(player, key)));
    }

    String message(Player player, String key) {
        Map<String, String> language = switch (languageMode) {
            case "en_us" -> english;
            case "auto" -> player.locale().getLanguage().equals("zh") ? chinese : english;
            default -> chinese;
        };
        String message = language.get(key);
        return message == null ? chinese.get(key) : message;
    }

    private Map<String, String> loadLang(String path, Map<String, String> legacy) {
        var messages = new HashMap<>(CookeryYaml.messages(CookeryYaml.resource(path)));
        messages.putAll(legacy);
        messages.putAll(CookeryYaml.messages(loadSetting(path)));
        return Map.copyOf(messages);
    }

    private YamlDocument loadSetting(String name) {
        Path path = dataPath(name);
        if (Files.notExists(path)) {
            saveResource(name, false);
        }
        return CookeryYaml.load(path);
    }

    private Path dataPath(String name) {
        return getDataFolder().toPath().resolve(name);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 0 || !(sender instanceof Player player)) {
            return false;
        }
        if (command.getName().equals("kcboard")) {
            WokItems.give(player, WokItems.build(ChoppingAssets.BOARD, 1));
            WokItems.give(player, WokItems.build(ChoppingAssets.KNIFE, 1));
            for (Key sample : chopping.sampleItems()) {
                ItemStack stack = WokItems.build(sample, 1);
                if (!stack.isEmpty()) {
                    WokItems.give(player, stack);
                }
            }
            player.sendMessage(message(player, "chopping-kit"));
            return true;
        }
        List<ItemStack> kit = List.of(WokItems.build(POT, 1), WokItems.build(SHOVEL, 1), WokItems.build(OIL, 8),
                new ItemStack(Material.BEEF, 8), new ItemStack(Material.PORKCHOP, 8),
                new ItemStack(Material.POTATO, 8), new ItemStack(Material.BOWL, 8),
                new ItemStack(Material.MAGMA_BLOCK, 1), new ItemStack(Material.SUGAR, 8));
        if (kit.stream().anyMatch(ItemStack::isEmpty)) {
            player.sendMessage(message(player, "kit-unavailable"));
            return true;
        }
        kit.forEach(stack -> WokItems.give(player, stack));
        player.sendMessage(message(player, "kit"));
        return true;
    }
}
