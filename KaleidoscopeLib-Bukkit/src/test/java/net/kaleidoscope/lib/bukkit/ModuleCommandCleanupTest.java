package net.kaleidoscope.lib.bukkit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.*;
import org.bukkit.command.*;
import org.junit.jupiter.api.Test;

class ModuleCommandCleanupTest {
    private static Command command(String name, String... aliases) {
        return new Command(name, "", "/" + name, List.of(aliases)) {
            @Override public boolean execute(CommandSender sender, String label, String[] args) { return true; }
        };
    }

    @Test void aliasConflictStillRegistersTheModuleAndKeepsTheOtherCommand() {
        var map = new SimpleCommandMap(mock(org.bukkit.Server.class), new HashMap<>());
        Command other = command("ksliquor"), ours = command("kswl", "ksliquor");
        map.register("other", other);
        BukkitModuleContext.registerWithFallback(map, "worldliquor", ours, java.util.logging.Logger.getAnonymousLogger());
        assertSame(other, map.getCommand("ksliquor"));
        assertSame(ours, map.getCommand("kswl"));
        assertSame(ours, map.getCommand("worldliquor:kswl"));
        BukkitModuleContext.unregisterCommand(map.getKnownCommands(), ours, map);
        assertSame(other, map.getCommand("ksliquor"));
        assertNull(map.getCommand("worldliquor:kswl"));
    }

    @Test void occupiedPrimaryAndNamespaceGetAnIndependentFallback() {
        var map = new SimpleCommandMap(mock(org.bukkit.Server.class), new HashMap<>());
        Command other = command("kswl"), ours = command("kswl", "ksliquor");
        map.register("worldliquor", other);
        BukkitModuleContext.registerWithFallback(map, "worldliquor", ours, java.util.logging.Logger.getAnonymousLogger());
        assertSame(other, map.getCommand("kswl"));
        assertSame(other, map.getCommand("worldliquor:kswl"));
        assertSame(ours, map.getCommand("worldliquor_2:kswl"));
        assertSame(ours, map.getCommand("ksliquor"));
    }

    @Test void cleanupSupportsCommandMapsWhoseEntryIteratorCannotRemove() {
        Command ours=mock(Command.class),other=mock(Command.class);CommandMap commandMap=mock(CommandMap.class);
        var backing=new HashMap<String,Command>();backing.put("ksc",ours);backing.put("cookery:ksc",ours);backing.put("other:ksc",other);
        Map<String,Command> known=new AbstractMap<>() {
            public Set<Entry<String,Command>> entrySet(){return Collections.unmodifiableMap(backing).entrySet();}
            public Command remove(Object key){return backing.remove(key);}
        };
        assertThrows(UnsupportedOperationException.class,()->known.entrySet().removeIf(entry->entry.getValue()==ours));
        BukkitModuleContext.unregisterCommand(known,ours,commandMap);
        assertEquals(Map.of("other:ksc",other),backing);verify(ours).unregister(commandMap);
    }
}
