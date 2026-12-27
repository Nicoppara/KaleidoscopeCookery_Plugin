package com.dirges.kaleidoscope.runtime.plugin;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
class ManualContentPackTest {
    @TempDir Path root;
    @Test void missingPackIsReportedWithoutCreatingAnything()throws Exception {
        var absent=root.resolve("pack");assertThrows(IllegalStateException.class,()->ManualContentPack.require(absent));assertFalse(Files.exists(absent));
    }
    @Test void existingPackIsOnlyChecked()throws Exception {
        Files.writeString(root.resolve("pack.yml"),"namespace: custom\n");Files.createDirectory(root.resolve("configuration"));
        var file=root.resolve("configuration/custom.yml");Files.writeString(file,"# preserve my config\n");ManualContentPack.require(root);
        assertEquals("# preserve my config\n",Files.readString(file));try(var files=Files.walk(root)){assertEquals(4,files.count());}
    }
}
