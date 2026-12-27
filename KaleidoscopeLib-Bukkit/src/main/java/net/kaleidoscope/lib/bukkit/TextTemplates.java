package net.kaleidoscope.lib.bukkit;

import java.util.*;
import java.util.regex.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

/** Dynamic strings are literal components, never re-parsed as MiniMessage markup. */
final class TextTemplates {
    private static final Pattern ARGUMENT = Pattern.compile("\\{([a-zA-Z0-9_.-]+)}");
    private TextTemplates() { }
    static Component render(String source, Map<String, ?> arguments) {
        Matcher matcher = ARGUMENT.matcher(source); StringBuilder converted = new StringBuilder();
        List<TagResolver> resolvers = new ArrayList<>(); int index = 0;
        while (matcher.find()) {
            Object value = arguments.get(matcher.group(1));
            if (value == null) { matcher.appendReplacement(converted, Matcher.quoteReplacement(matcher.group())); continue; }
            String tag = "karg" + index++;
            Component component = value instanceof Component c ? c : Component.text(String.valueOf(value));
            resolvers.add(Placeholder.component(tag, component));
            matcher.appendReplacement(converted, "<" + tag + ">");
        }
        matcher.appendTail(converted);
        return MiniMessage.miniMessage().deserialize(converted.toString(), TagResolver.resolver(resolvers));
    }
}
