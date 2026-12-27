package net.kaleidoscope.lib.core;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.List;
import java.util.jar.*;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModuleClassLoaderTest {
    @TempDir Path directory;
    @Test void dependencyClassesAndBytecodeAreSharedButConfigurationsAreLocal() throws Exception {
        Path source=directory.resolve("Shared.java");
        Files.writeString(source,"package fixture; public final class Shared {}");
        assertEquals(0,ToolProvider.getSystemJavaCompiler().run(null,null,null,"-proc:none","-d",directory.toString(),source.toString()));
        Path dependency=directory.resolve("dependency.jar"),addon=directory.resolve("addon.jar");
        try(var jar=new JarOutputStream(Files.newOutputStream(dependency))) {
            entry(jar,"fixture/Shared.class",Files.readAllBytes(directory.resolve("fixture/Shared.class")));
            entry(jar,"config.yml","dependency".getBytes());
        }
        try(var jar=new JarOutputStream(Files.newOutputStream(addon))) {entry(jar,"config.yml","addon".getBytes());}
        try(var kitchen=new ModuleClassLoader(dependency.toUri().toURL(),getClass().getClassLoader(),List.of());
            var module=new ModuleClassLoader(addon.toUri().toURL(),getClass().getClassLoader(),List.of(kitchen));
            var unrelated=new ModuleClassLoader(addon.toUri().toURL(),getClass().getClassLoader(),List.of())) {
            assertSame(kitchen.loadClass("fixture.Shared"),module.loadClass("fixture.Shared"));
            assertNotNull(module.getResource("fixture/Shared.class"));
            assertEquals("addon",new String(module.getResourceAsStream("config.yml").readAllBytes()));
            assertThrows(ClassNotFoundException.class,()->unrelated.loadClass("fixture.Shared"));
        }
    }
    private static void entry(JarOutputStream jar,String name,byte[] content) throws Exception {
        jar.putNextEntry(new JarEntry(name));jar.write(content);jar.closeEntry();
    }
}
