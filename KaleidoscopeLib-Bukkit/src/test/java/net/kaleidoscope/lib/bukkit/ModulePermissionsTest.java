package net.kaleidoscope.lib.bukkit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.nio.file.Path;
import java.util.*;
import net.kaleidoscope.lib.core.ModuleDescriptor;
import org.bukkit.Server;
import org.bukkit.permissions.*;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModulePermissionsTest {
    @TempDir Path directory;
    @Test void modulePermissionsAreRemovedOnCloseButForeignPermissionsAreRetained() {
        var host=mock(KaleidoscopeLibPlugin.class);var server=mock(Server.class);var manager=mock(PluginManager.class);
        when(host.getServer()).thenReturn(server);when(server.getPluginManager()).thenReturn(manager);
        when(host.contexts()).thenReturn(new HashMap<>());
        Map<String,Permission> permissions=new HashMap<>();
        when(manager.getPermission(anyString())).thenAnswer(call->permissions.get(call.getArgument(0)));
        doAnswer(call->{Permission permission=call.getArgument(0);permissions.put(permission.getName(),permission);return null;}).when(manager).addPermission(any(Permission.class));
        doAnswer(call->{Permission permission=call.getArgument(0);permissions.remove(permission.getName(),permission);return null;}).when(manager).removePermission(any(Permission.class));
        var existing=new Permission("external.keep",PermissionDefault.OP);permissions.put(existing.getName(),existing);
        var context=new BukkitModuleContext(host,new ModuleDescriptor("cookery","1",Set.of(),Set.of(),Set.of(),21,"1.21","26.3"),directory,new HashMap<>());
        context.registerPermission("cookery.recipe.browse",PermissionDefault.TRUE);
        context.registerPermission("external.keep",PermissionDefault.OP);
        assertThrows(IllegalArgumentException.class,()->context.registerPermission("external.keep",PermissionDefault.FALSE));
        context.close();
        assertFalse(permissions.containsKey("cookery.recipe.browse"));
        assertSame(existing,permissions.get("external.keep"));
    }
}
