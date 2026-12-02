package net.kaleidoscope.cookery.message;

import net.kaleidoscope.cookery.config.CookeryYaml;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.yaml.node.SectionNode;
import net.momirealms.craftengine.libraries.yaml.route.Route;

import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

public final class CookeryMessages {
    private final Map<String, String> chinese;
    private final Map<String, String> english;
    private final String languageMode;

    public CookeryMessages(JavaPlugin plugin, SectionNode config) {
        var legacy = plugin.getDataFolder().toPath().resolve("messages.yml");
        var previous = Files.notExists(legacy) ? Map.<String, String>of()
                : CookeryYaml.messages(CookeryYaml.load(legacy));
        chinese = load(plugin, "lang/zh_cn.yml", previous);
        english = load(plugin, "lang/en_us.yml", Map.of());
        languageMode = config.getStringOrDefault("zh_cn", Route.from("language"));
    }

    public void actionBar(Player player, String key) {
        player.sendActionBar(Component.text(text(player, key)));
    }

    public void carrier(net.momirealms.craftengine.core.entity.player.Player player, String key, Key carrier) {
        CarrierNotice.send(player, text((Player) player.platformPlayer(), key), carrier);
    }

    public String text(Player player, String key) {
        Map<String, String> language = switch (languageMode) {
            case "en_us" -> english;
            case "auto" -> player.locale().getLanguage().equals("zh") ? chinese : english;
            default -> chinese;
        };
        String message = language.get(key);
        return message == null ? chinese.get(key) : message;
    }

    private static Map<String, String> load(JavaPlugin plugin, String path, Map<String, String> legacy) {
        var messages = new HashMap<>(CookeryYaml.messages(CookeryYaml.resource(path)));
        messages.putAll(legacy);
        messages.putAll(CookeryYaml.messages(CookeryYaml.loadSetting(plugin, path)));
        return Map.copyOf(messages);
    }
}
