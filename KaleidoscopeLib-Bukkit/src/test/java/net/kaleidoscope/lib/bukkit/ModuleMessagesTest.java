package net.kaleidoscope.lib.bukkit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.nio.file.*;
import java.util.Map;
import net.kaleidoscope.lib.api.scheduler.ModuleScheduler;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModuleMessagesTest {
    @TempDir Path directory;
    private String text(Component component) { return PlainTextComponentSerializer.plainText().serialize(component); }
    @Test void dynamicArgumentsAreLiteralAndBadReloadRetainsLastSnapshot() throws Exception {
        ModuleMessages messages = new ModuleMessages(directory, mock(ModuleScheduler.class), () -> true);
        messages.defaults(Map.of("hello", "<gold>你好 {player}"));
        assertEquals("你好 <red>Bob", text(messages.component("hello", Map.of("player", "<red>Bob"))));
        Files.writeString(directory.resolve("messages.yml"), "hello: 123\n");
        assertThrows(IllegalArgumentException.class, messages::reload);
        assertEquals("你好 Amy", text(messages.component("hello", Map.of("player", "Amy"))));
    }
    @Test void moduleDefaultsPreserveCustomTextAndActionsValidateBeforePublish() throws Exception {
        Files.writeString(directory.resolve("messages.yml"), "hello: '<green>Custom {player}'\n");
        ModuleMessages messages = new ModuleMessages(directory, mock(ModuleScheduler.class), () -> true);
        messages.defaults(Map.of("hello", "Default", "added", "Added"));
        assertEquals("Custom Amy", text(messages.component("hello", Map.of("player", "Amy"))));
        assertTrue(Files.readString(directory.resolve("messages.yml")).contains("Added"));
        Files.writeString(directory.resolve("messages.yml"), "hello:\n  - type: unknown\n    text: bad\n");
        assertThrows(IllegalArgumentException.class, messages::reload);
        assertEquals("Custom Amy", text(messages.component("hello", Map.of("player", "Amy"))));
    }
}
