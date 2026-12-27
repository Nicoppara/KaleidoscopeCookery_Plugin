package com.dirges.kaleidoscope.runtime.compat;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EntityClassResolverTest {
    @Test void cachedMissPreservesFallbackOrderAndRequiredErrors() {
        String missing = "test.missing.Entity";
        assertNull(EntityClassResolver.resolveOptional(missing));
        assertSame(String.class, EntityClassResolver.resolve(missing, "java.lang.String"));
        assertSame(Integer.class, EntityClassResolver.resolveOptional(missing, "java.lang.Integer", "java.lang.String"));
        assertThrows(IllegalStateException.class, () -> EntityClassResolver.resolve(missing));
    }
}
