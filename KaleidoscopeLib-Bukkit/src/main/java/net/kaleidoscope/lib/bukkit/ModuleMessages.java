package net.kaleidoscope.lib.bukkit;

import java.nio.file.*;
import java.io.IOException;
import java.time.Duration;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.kaleidoscope.lib.api.message.MessageService;
import net.kaleidoscope.lib.api.scheduler.ModuleScheduler;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.Player;

final class ModuleMessages implements MessageService {
    private record Action(String type, String text, String subtitle, float volume, float pitch, int stay) { }
    private final Path file;
    private final ModuleScheduler scheduler;
    private final BooleanSupplier active;
    private Map<String, Object> defaults = Map.of();
    private volatile Map<String, List<Action>> published = Map.of();
    ModuleMessages(Path directory, ModuleScheduler scheduler, BooleanSupplier active) {
        file = directory.resolve("messages.yml"); this.scheduler = scheduler; this.active = active;
    }
    @Override public synchronized void defaults(Map<String, ?> values) {
        Map<String, Object> next = new LinkedHashMap<>(defaults);
        values.forEach((key, value) -> next.put(key, Objects.requireNonNull(value)));
        Map<String, Object> old = defaults; defaults = Map.copyOf(next);
        try { reload(); } catch (RuntimeException error) { defaults = old; throw error; }
    }
    @Override public synchronized void reload() {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            if (Files.exists(file)) yaml.load(file.toFile());
            boolean changed = !Files.exists(file);
            for (var entry : defaults.entrySet()) if (!yaml.contains(entry.getKey())) { yaml.set(entry.getKey(), entry.getValue()); changed = true; }
            Map<String, List<Action>> next = new LinkedHashMap<>();
            for (String key : yaml.getKeys(true)) if (!yaml.isConfigurationSection(key)) next.put(key, parse(yaml.get(key), key));
            if (changed) { Files.createDirectories(file.getParent()); yaml.save(file.toFile()); }
            published = Map.copyOf(next);
        } catch (IOException | InvalidConfigurationException error) { throw new IllegalArgumentException("Cannot reload " + file, error); }
    }
    private static List<Action> parse(Object value, String key) {
        if (value instanceof String text) { TextTemplates.render(text, Map.of()); return List.of(new Action("chat", text, "", 1, 1, 70)); }
        if (!(value instanceof List<?> list)) throw new IllegalArgumentException("Message " + key + " must be text or actions");
        List<Action> actions = new ArrayList<>();
        for (Object entry : list) {
            if (!(entry instanceof Map<?, ?> map)) throw new IllegalArgumentException("Invalid message action: " + key);
            String type = Objects.toString(map.get("type"), "chat");
            if (!Set.of("chat", "actionbar", "title", "sound").contains(type)) throw new IllegalArgumentException("Unknown message action: " + type);
            String text = Objects.toString(map.get(type.equals("sound") ? "sound" : type.equals("title") ? "title" : "text"), "");
            String subtitle = Objects.toString(map.get("subtitle"), "");
            if (!type.equals("sound")) { TextTemplates.render(text, Map.of()); TextTemplates.render(subtitle, Map.of()); }
            float volume = number(map.get("volume"), 1, 0, 16), pitch = number(map.get("pitch"), 1, 0, 2);
            int stay = (int)number(map.get("stay"), 70, 0, 12000);
            actions.add(new Action(type, text, subtitle, volume, pitch, stay));
        }
        return List.copyOf(actions);
    }
    private static float number(Object value, float fallback, float min, float max) {
        float number = value == null ? fallback : Float.parseFloat(value.toString());
        if (!Float.isFinite(number) || number < min || number > max) throw new IllegalArgumentException("Invalid message numeric setting");
        return number;
    }
    @Override public Component component(String key, Map<String, ?> args) {
        for (Action action : published.getOrDefault(key, List.of(new Action("chat", key, "", 1, 1, 70))))
            if (Set.of("chat", "actionbar", "title").contains(action.type())) return TextTemplates.render(action.text(), args);
        return Component.empty();
    }
    @Override public void send(CommandSender recipient, String key, Map<String, ?> args) {
        Map<String, ?> values = Map.copyOf(args);
        List<Action> actions = published.getOrDefault(key, List.of(new Action("chat", key, "", 1, 1, 70)));
        Runnable send = () -> {
            if (!active.getAsBoolean()) return;
            for (Action action : actions) switch (action.type()) {
                case "chat" -> recipient.sendMessage(TextTemplates.render(action.text(), values));
                case "actionbar" -> { if (recipient instanceof Player p) p.sendActionBar(TextTemplates.render(action.text(), values)); }
                case "title" -> { if (recipient instanceof Player p) p.showTitle(Title.title(TextTemplates.render(action.text(), values),
                        TextTemplates.render(action.subtitle(), values), Title.Times.times(Duration.ofMillis(500), Duration.ofMillis(action.stay() * 50L), Duration.ofMillis(1000)))); }
                case "sound" -> { if (recipient instanceof Player p) p.playSound(p.getLocation(), action.text(), action.volume(), action.pitch()); }
            }
        };
        if (recipient instanceof Player p) scheduler.entity(p, send, null); else scheduler.global(send);
    }
}
