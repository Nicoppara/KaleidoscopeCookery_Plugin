package net.kaleidoscope.lib.api.message;

import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;

/** Module-owned messages.yml. Reload failure leaves the published snapshot unchanged. */
public interface MessageService {
    void defaults(Map<String, ?> defaults);
    void reload();
    Component component(String key, Map<String, ?> arguments);
    default Component component(String key) { return component(key, Map.of()); }
    default String text(String key, Map<String, ?> arguments) {
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(component(key, arguments));
    }
    void send(CommandSender recipient, String key, Map<String, ?> arguments);
    default void send(CommandSender recipient, String key) { send(recipient, key, Map.of()); }
}
