package net.kaleidoscope.lib.gameplayadapter;

import java.lang.reflect.Field;
import java.util.Map;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathTypeCache;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OilPathCacheTest {
    @Test void invalidatesPopulatedStorageAndAcceptsLazyStorage() throws Exception {
        var cache = new PathTypeCache();
        Field storage = PathTypeCache.class.getDeclaredField("pathTypes");
        storage.setAccessible(true);
        var entries = new PathType[]{PathType.WATER, PathType.BLOCKED};
        storage.set(cache, entries);
        LegacyOilRuntime.clearCache(cache);
        assertArrayEquals(new PathType[2], entries);
        storage.set(cache, null);
        assertDoesNotThrow(() -> LegacyOilRuntime.clearCache(cache));
        assertNull(storage.get(cache), "Keep the server's lazy allocation");
    }

    @Test void freshContextWithLazyStorageDoesNotBreakOrClearEveryQuery() throws Exception {
        Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        var unsafe = (sun.misc.Unsafe) unsafeField.get(null);
        var context = (PathfindingContext) unsafe.allocateInstance(PathfindingContext.class);
        var cache = new PathTypeCache();
        Field storage = PathTypeCache.class.getDeclaredField("pathTypes");
        storage.setAccessible(true);
        storage.set(cache, null);
        Field cacheField = PathfindingContext.class.getDeclaredField("cache");
        cacheField.setAccessible(true);
        cacheField.set(context, cache);
        Field oils = LegacyOilRuntime.class.getDeclaredField("oils");
        oils.setAccessible(true);
        Object prior = oils.get(null);
        oils.set(null, Map.of(new Object(), new Object()));
        try {
            assertDoesNotThrow(() -> LegacyOilRuntime.context(context, null));
            assertNull(storage.get(cache));
            var entries = new PathType[]{PathType.WATER};
            storage.set(cache, entries);
            LegacyOilRuntime.context(context, null);
            assertSame(PathType.WATER, entries[0], "An unchanged epoch must not flush every query");
            LegacyOilRuntime.enabled(true);
            LegacyOilRuntime.context(context, null);
            assertNull(entries[0], "Changing oil mode must still invalidate populated storage");
        } finally {
            oils.set(null, prior);
            LegacyOilRuntime.enabled(false);
            LegacyOilRuntime.drainCaches();
        }
    }
}
