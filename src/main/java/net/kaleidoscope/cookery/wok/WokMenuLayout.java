package net.kaleidoscope.cookery.wok;

import net.momirealms.craftengine.core.util.Key;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

record WokMenuLayout(int rows, String title, List<Integer> recipes, List<Integer> ingredients,
                     int resultSlot, Style recipeStyle, Style ingredientStyle, Style resultStyle,
                     Map<String, Widget> controls, List<Widget> extras) {
    enum Sender { PLAYER, OP, CONSOLE }
    record Action(Sender sender, String command) {}
    record Style(Key item, String name, List<String> lore, boolean hideTooltip, List<Action> commands) {}
    record Widget(List<Integer> slots, Style style) {}

    static WokMenuLayout load(File file) {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (IOException | InvalidConfigurationException error) {
            throw new IllegalArgumentException("Cannot read " + file, error);
        }
        int rows = yaml.getInt("rows");
        if (rows < 1 || rows > 6) {
            throw invalid("rows", "expected 1–6");
        }
        var recipes = section(yaml, "recipes");
        var ingredients = section(yaml, "ingredients");
        var result = section(yaml, "result");
        List<Integer> recipeSlots = slots(recipes, rows);
        List<Integer> ingredientSlots = slots(ingredients, rows);
        List<Integer> resultArea = slots(result, rows);
        if (ingredientSlots.size() < 9) {
            throw invalid(ingredients.getCurrentPath(), "provide 9 ingredient slots");
        }
        int first = resultArea.getFirst();
        int last = resultArea.getLast();
        int center = resultArea.size() == 1 || result.isList("slots") ? first
                : ((first / 9 + last / 9) / 2) * 9 + (first % 9 + last % 9) / 2;
        Set<Integer> used = new HashSet<>();
        reserve(used, recipeSlots, recipes);
        reserve(used, ingredientSlots, ingredients);
        reserve(used, resultArea, result);
        Map<String, Widget> controls = new LinkedHashMap<>();
        var controlsSection = section(yaml, "controls");
        for (String key : List.of("previous", "next", "page", "confirm", "clear")) {
            if (key.equals("page") && !controlsSection.contains(key)) {
                continue;
            }
            var button = section(controlsSection, key);
            var widget = widget(button, rows);
            reserve(used, widget.slots(), button);
            controls.put(key, widget);
        }
        List<Widget> extras = new ArrayList<>();
        ConfigurationSection extraSection = yaml.getConfigurationSection("widgets");
        if (extraSection != null) {
            for (String key : extraSection.getKeys(false)) {
                var entry = section(extraSection, key);
                var widget = widget(entry, rows);
                reserve(used, widget.slots(), entry);
                extras.add(widget);
            }
        }
        return new WokMenuLayout(rows, yaml.getString("title", "炒锅食谱"), recipeSlots, ingredientSlots,
                center, style(recipes), style(ingredients), style(result), Map.copyOf(controls), List.copyOf(extras));
    }

    private static Widget widget(ConfigurationSection section, int rows) {
        Style style = style(section);
        if (style.item() == null) {
            throw invalid(section.getCurrentPath(), "item is required");
        }
        return new Widget(slots(section, rows), style);
    }

    private static Style style(ConfigurationSection section) {
        String item = section.getString("item");
        List<Action> commands = new ArrayList<>();
        for (Map<?, ?> command : section.getMapList("commands")) {
            Object value = command.get("command");
            if (!(value instanceof String line) || line.isBlank() || line.indexOf('\n') >= 0 || line.indexOf('\r') >= 0) {
                throw invalid(section.getCurrentPath(), "invalid command");
            }
            Object sender = command.get("as");
            commands.add(new Action(sender == null ? Sender.PLAYER : Sender.valueOf(sender.toString().toUpperCase(Locale.ROOT)),
                    line.startsWith("/") ? line.substring(1) : line));
        }
        return new Style(item == null ? null : Key.of(item), section.getString("name"),
                section.isList("lore") ? List.copyOf(section.getStringList("lore")) : null,
                section.getBoolean("hide-tooltip", "widgets.divider".equals(section.getCurrentPath())), List.copyOf(commands));
    }

    private static List<Integer> slots(ConfigurationSection section, int rows) {
        if (section.isList("slot")) {
            return List.of(point(section.getList("slot"), rows, section));
        }
        if (section.isList("slots")) {
            List<Integer> result = new ArrayList<>();
            for (Object value : section.getList("slots")) {
                result.add(point(value, rows, section));
            }
            if (!result.isEmpty()) {
                return List.copyOf(result);
            }
        }
        int first = point(section.getList("from"), rows, section);
        int last = point(section.getList("to"), rows, section);
        if (first % 9 > last % 9 || first / 9 > last / 9) {
            throw invalid(section.getCurrentPath(), "from must be above and left of to");
        }
        List<Integer> result = new ArrayList<>();
        for (int y = first / 9; y <= last / 9; y++) {
            for (int x = first % 9; x <= last % 9; x++) {
                result.add(y * 9 + x);
            }
        }
        return List.copyOf(result);
    }

    private static int point(Object input, int rows, ConfigurationSection section) {
        if (input instanceof List<?> point && point.size() == 2 && point.get(0) instanceof Integer x
                && point.get(1) instanceof Integer y && x >= 0 && x < 9 && y >= 0 && y < rows) {
            return y * 9 + x;
        }
        throw invalid(section.getCurrentPath(), "expected [x, y] inside the menu");
    }

    private static void reserve(Set<Integer> used, List<Integer> slots, ConfigurationSection section) {
        for (int slot : slots) {
            if (!used.add(slot)) {
                throw invalid(section.getCurrentPath(), "overlapping slot [" + slot % 9 + ", " + slot / 9 + "]");
            }
        }
    }

    private static ConfigurationSection section(ConfigurationSection parent, String key) {
        var section = parent.getConfigurationSection(key);
        if (section == null) {
            throw invalid(parent.getCurrentPath() + "/" + key, "missing mapping");
        }
        return section;
    }

    private static IllegalArgumentException invalid(String path, String problem) {
        return new IllegalArgumentException("wok-menu.yml " + path + ": " + problem);
    }
}
