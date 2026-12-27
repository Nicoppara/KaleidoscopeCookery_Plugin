package net.kaleidoscope.lib.bukkit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.*;
import org.bukkit.command.*;
import org.junit.jupiter.api.Test;

class ModuleCommandCleanupTest {
    @Test void cleanupSupportsCommandMapsWhoseEntryIteratorCannotRemove() {
        Command ours=mock(Command.class),other=mock(Command.class);CommandMap commandMap=mock(CommandMap.class);
        var backing=new HashMap<String,Command>();backing.put("kcstatus",ours);backing.put("cookery:kcstatus",ours);backing.put("other:kcstatus",other);
        Map<String,Command> known=new AbstractMap<>() {
            public Set<Entry<String,Command>> entrySet(){return Collections.unmodifiableMap(backing).entrySet();}
            public Command remove(Object key){return backing.remove(key);}
        };
        assertThrows(UnsupportedOperationException.class,()->known.entrySet().removeIf(entry->entry.getValue()==ours));
        BukkitModuleContext.unregisterCommand(known,ours,commandMap);
        assertEquals(Map.of("other:kcstatus",other),backing);verify(ours).unregister(commandMap);
    }
}
