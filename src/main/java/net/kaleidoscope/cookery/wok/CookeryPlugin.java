package net.kaleidoscope.cookery.wok;

import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.sparrow.reflection.SReflection;
import net.kaleidoscope.cookery.api.CookeryCatalog;
import net.kyori.adventure.text.Component;
import net.kaleidoscope.cookery.wok.render.ItemDisplaySet;
import net.momirealms.sparrow.ui.SparrowUI;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.List;

public final class CookeryPlugin extends JavaPlugin implements Listener {
    static final String NAMESPACE = "kaleidoscopecookery";
    static final Key POT = Key.of(NAMESPACE, "pot");
    static final Key OIL = Key.of(NAMESPACE, "oil");
    static final Key SHOVEL = Key.of(NAMESPACE, "kitchen_shovel_no_oil");
    static final Key OILED_SHOVEL = Key.of(NAMESPACE, "kitchen_shovel_has_oil");
    private YamlConfiguration messages;
    private WokRecipes rules;
    private YamlConfiguration chinese;
    private YamlConfiguration english;
    private String languageMode;
    private WokMenuLayout menuLayout;
    private RecipeMenu recipeMenu;
    private IngredientHints.Style hintStyle;
    private IngredientHints.Labels hintLabels;
    private final HintAudience hintAudience = new HintAudience();
    private final IngredientRotation ingredientRotation = new IngredientRotation(this);

    @Override
    public void onLoad() {
        saveDefaultConfig();
        saveMissing("wok-ingredients.yml");
        saveMissing("wok-recipes.yml");
        saveMissing("wok-menu.yml");
        messages = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "messages.yml"));
        chinese = loadLang("lang/zh_cn.yml");
        english = loadLang("lang/en_us.yml");
        languageMode = getConfig().getString("language", "zh_cn");
        rules = WokRecipes.load(getConfig(), new File(getDataFolder(), "wok-ingredients.yml"),
                new File(getDataFolder(), "wok-recipes.yml"));
        menuLayout = WokMenuLayout.load(new File(getDataFolder(), "wok-menu.yml"));
        hintStyle = IngredientHints.Style.load(getConfig());
        hintLabels = IngredientHints.labels(hintStyle);
        SReflection.setAsmClassPrefix("KaleidoscopeCookery");
        BlockBehaviors.register(Key.of(NAMESPACE, "cooking_pot"),
                (block, section) -> new PotBehavior(this, block, section.path(), rules));
    }

    @Override
    public void onEnable() {
        SparrowUI.getInstance().setUp(this);
        recipeMenu = new RecipeMenu(this, rules, menuLayout, ingredientRotation);
        getServer().getServicesManager().register(CookeryCatalog.class, new WokCatalog(rules), this, ServicePriority.Normal);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(hintAudience, this);
    }

    @Override
    public void onDisable() {
        if (recipeMenu != null) {
            recipeMenu.close();
        }
        getServer().getServicesManager().unregisterAll(this);
        ingredientRotation.clear();
        hintAudience.clear();
        ItemDisplaySet.clearAll();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        ItemDisplaySet.forgetPlayer(event.getPlayer().getUniqueId());
    }

    void openRecipeMenu(Player player, PotController pot) {
        recipeMenu.open(player, pot);
    }

    IngredientHints createHints(PotController pot) {
        return new IngredientHints(pot, hintAudience, hintStyle, hintLabels, ingredientRotation);
    }

    void menuNotice(Player player, String key) {
        player.sendActionBar(Component.text(message(player, key)));
    }

    String message(Player player, String key) {
        YamlConfiguration language = switch (languageMode) {
            case "en_us" -> english;
            case "auto" -> player.locale().getLanguage().equals("zh") ? chinese : english;
            default -> chinese;
        };
        if (language == chinese && !chinese.isSet(key) && messages.isSet(key)) {
            return messages.getString(key);
        }
        return Objects.requireNonNullElse(language.getString(key), chinese.getString(key));
    }

    private YamlConfiguration loadLang(String path) {
        saveMissing(path);
        var file = YamlConfiguration.loadConfiguration(new File(getDataFolder(), path));
        file.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(
                Objects.requireNonNull(getResource(path)), StandardCharsets.UTF_8)));
        return file;
    }

    private void saveMissing(String name) {
        if (!new File(getDataFolder(), name).isFile()) {
            saveResource(name, false);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 0 || !(sender instanceof Player player)) {
            return false;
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
