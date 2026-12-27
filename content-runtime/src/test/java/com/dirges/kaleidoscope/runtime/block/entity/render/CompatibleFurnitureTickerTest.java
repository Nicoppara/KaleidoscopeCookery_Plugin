package com.dirges.kaleidoscope.runtime.block.entity.render;

import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureController;
import net.momirealms.craftengine.core.entity.furniture.tick.FurnitureTicker;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CompatibleFurnitureTickerTest {
    @Test void bothSignaturesTickTheBoundControllerOnce() {
        var calls = new AtomicInteger();
        CompatibleFurnitureTicker<FurnitureController> ticker = calls::incrementAndGet;
        FurnitureTicker<FurnitureController> legacy = ticker;
        legacy.tick(null, null);
        assertEquals(1, calls.get());
        ticker.tick();
        assertEquals(2, calls.get());
    }
}
