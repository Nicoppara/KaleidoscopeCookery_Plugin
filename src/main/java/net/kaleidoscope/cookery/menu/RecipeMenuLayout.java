package net.kaleidoscope.cookery.menu;

import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.yaml.node.SectionNode;
import net.momirealms.craftengine.libraries.yaml.route.Route;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public record RecipeMenuLayout(int rows, String title, List<Integer> recipes, List<Integer> ingredients,
                     int resultSlot, Style recipeStyle, Style ingredientStyle, Style resultStyle,
                     Map<String, Widget> controls, List<Widget> extras, Detail carrier, Detail liquid) {
    enum Sender { PLAYER, OP, CONSOLE }
    record Action(Sender sender, String command) {}
    record Style(Key item, String name, List<String> lore, boolean hideTooltip, List<Action> commands) {}
    record Widget(List<Integer> slots, Style style) {}
    record Detail(int slot, Style style) {}

    public static RecipeMenuLayout load(SectionNode yaml) {
        return load(yaml, false);
    }

    public static RecipeMenuLayout load(SectionNode yaml, boolean hasLiquid) {
        Object configuredRows = yaml.getValue(Route.from("rows"));
        int rows = configuredRows instanceof Number number ? number.intValue() : 0;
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
            throw invalid(ingredients.route().toString(), "provide 9 ingredient slots");
        }
        int first = resultArea.getFirst();
        int last = resultArea.getLast();
        int center = resultArea.size() == 1 || result.getSequenceOrNull(Route.from("slots")) != null ? first
                : ((first / 9 + last / 9) / 2) * 9 + (first % 9 + last % 9) / 2;
        Set<Integer> used = new HashSet<>();
        reserve(used, recipeSlots, recipes);
        reserve(used, ingredientSlots, ingredients);
        reserve(used, resultArea, result);
        Map<String, Widget> controls = new LinkedHashMap<>();
        var controlsSection = section(yaml, "controls");
        for (String key : List.of("previous", "next", "page", "confirm", "clear")) {
            if (key.equals("page") && !controlsSection.contains(Route.from(key))) {
                continue;
            }
            var button = section(controlsSection, key);
            var widget = widget(button, rows);
            reserve(used, widget.slots(), button);
            controls.put(key, widget);
        }
        List<Widget> extras = new ArrayList<>();
        SectionNode extraSection = yaml.getSectionOrNull(Route.from("widgets"));
        if (extraSection != null) {
            for (Object rawKey : extraSection.value().keySet()) {
                String key = rawKey.toString();
                var entry = section(extraSection, key);
                var widget = widget(entry, rows);
                reserve(used, widget.slots(), entry);
                extras.add(widget);
            }
        }
        Detail carrier = detail(yaml, "carrier", rows, used, center % 9 > 0 ? center - 1 : -1);
        Detail liquid = hasLiquid ? detail(yaml, "liquid", rows, used, center % 9 < 8 ? center + 1 : -1) : null;
        return new RecipeMenuLayout(rows, yaml.getStringOrDefault("炒锅食谱", Route.from("title")), recipeSlots, ingredientSlots,
                center, style(recipes), style(ingredients), style(result), Map.copyOf(controls), List.copyOf(extras), carrier, liquid);
    }

    private static Detail detail(SectionNode yaml, String name, int rows, Set<Integer> used, int fallback) {
        var section = yaml.getSectionOrNull(Route.from(name));
        if (section == null) {
            return fallback >= 0 && used.add(fallback)
                    ? new Detail(fallback, new Style(null, "<white><name>", null, false, List.of())) : null;
        }
        List<Integer> slots = slots(section, rows);
        if (slots.size() != 1) {
            throw invalid(section.route().toString(), "expected a single slot");
        }
        reserve(used, slots, section);
        return new Detail(slots.getFirst(), style(section));
    }

    private static Widget widget(SectionNode section, int rows) {
        Style style = style(section);
        if (style.item() == null) {
            throw invalid(section.route().toString(), "item is required");
        }
        return new Widget(slots(section, rows), style);
    }

    private static Style style(SectionNode section) {
        String item = section.getString(Route.from("item"));
        List<Action> commands = new ArrayList<>();
        for (Map<?, ?> command : section.getMapList(Route.from("commands"))) {
            Object value = command.get("command");
            if (!(value instanceof String line) || line.isBlank() || line.indexOf('\n') >= 0 || line.indexOf('\r') >= 0) {
                throw invalid(section.route().toString(), "invalid command");
            }
            Object sender = command.get("as");
            commands.add(new Action(sender == null ? Sender.PLAYER : Sender.valueOf(sender.toString().toUpperCase(Locale.ROOT)),
                    line.startsWith("/") ? line.substring(1) : line));
        }
        return new Style(item == null ? null : Key.of(item), section.getString(Route.from("name")),
                section.getSequenceOrNull(Route.from("lore")) != null ? List.copyOf(section.getStringList(Route.from("lore"))) : null,
                section.getBooleanOrDefault(section.route().equals(Route.from("widgets", "divider")), Route.from("hide-tooltip")), List.copyOf(commands));
    }

    private static List<Integer> slots(SectionNode section, int rows) {
        if (section.getSequenceOrNull(Route.from("slot")) != null) {
            return List.of(point(section.getValue(Route.from("slot")), rows, section));
        }
        var explicitSlots = section.getSequenceOrNull(Route.from("slots"));
        if (explicitSlots != null) {
            List<Integer> result = new ArrayList<>();
            for (Object value : explicitSlots.getValues()) {
                result.add(point(value, rows, section));
            }
            if (!result.isEmpty()) {
                return List.copyOf(result);
            }
        }
        int first = point(section.getValue(Route.from("from")), rows, section);
        int last = point(section.getValue(Route.from("to")), rows, section);
        if (first % 9 > last % 9 || first / 9 > last / 9) {
            throw invalid(section.route().toString(), "from must be above and left of to");
        }
        List<Integer> result = new ArrayList<>();
        for (int y = first / 9; y <= last / 9; y++) {
            for (int x = first % 9; x <= last % 9; x++) {
                result.add(y * 9 + x);
            }
        }
        return List.copyOf(result);
    }

    private static int point(Object input, int rows, SectionNode section) {
        if (input instanceof List<?> point && point.size() == 2 && point.get(0) instanceof Integer x
                && point.get(1) instanceof Integer y && x >= 0 && x < 9 && y >= 0 && y < rows) {
            return y * 9 + x;
        }
        throw invalid(section.route().toString(), "expected [x, y] inside the menu");
    }

    private static void reserve(Set<Integer> used, List<Integer> slots, SectionNode section) {
        for (int slot : slots) {
            if (!used.add(slot)) {
                throw invalid(section.route().toString(), "overlapping slot [" + slot % 9 + ", " + slot / 9 + "]");
            }
        }
    }

    private static SectionNode section(SectionNode parent, String key) {
        var section = parent.getSectionOrNull(Route.from(key));
        if (section == null) {
            throw invalid(parent.route().add(key).toString(), "missing mapping");
        }
        return section;
    }

    private static IllegalArgumentException invalid(String path, String problem) {
        return new IllegalArgumentException("wok-menu.yml " + path + ": " + problem);
    }
}
