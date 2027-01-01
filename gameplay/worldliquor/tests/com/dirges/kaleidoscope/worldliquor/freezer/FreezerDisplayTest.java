package com.dirges.kaleidoscope.worldliquor.freezer;

import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.*;

class FreezerDisplayTest {
    @Test void selectsSingleDrinkModels() {
        assertEquals("show:kaleidoscope_tavern/drink/kaleidoscope_world_liquor/maotai/1",
                FreezerContents.drinkModel(Key.of("kaleidoscope_world_liquor:maotai")).asString());
        assertEquals("show:kaleidoscope_tavern/drink/wine/1",
                FreezerContents.drinkModel(Key.of("kaleidoscope_tavern:wine")).asString());
        assertNull(FreezerContents.drinkModel(Key.of("minecraft:apple")));
    }

    private static Item item() {
        return (Item) Proxy.newProxyInstance(Item.class.getClassLoader(), new Class<?>[]{Item.class},
                (proxy, method, args) -> { throw new AssertionError(method); });
    }

    @Test void bottleStandsOnFloorAndMissingModelUsesOriginal() {
        var original = item();
        var bottle = item();
        var scatter = new FreezerDisplayLayout.Scatter(.1f, -.1f, .3f);
        for (var facing : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            var draw = FreezerContents.drawInput(scatter.place(true, 0, facing), original, bottle);
            assertSame(bottle, draw.appearance().item());
            assertEquals(0, draw.appearance().context());
            assertEquals(1f, draw.appearance().rotation().transformUnitPositiveY(new org.joml.Vector3f()).y, .0001f);
            assertEquals(.25f, draw.translation().y + .5f - draw.appearance().scale().y / 2, .0001f);
            var fallback = FreezerContents.drawInput(scatter.place(false, 0, facing), original, null);
            assertSame(original, fallback.appearance().item());
            assertEquals(8, fallback.appearance().context());
            assertEquals(0f, fallback.appearance().rotation().transformUnitPositiveY(new org.joml.Vector3f()).y, .0001f);
        }
    }

    @Test void fullFluidRaisesInputs() {
        var scatter = new FreezerDisplayLayout.Scatter(0, 0, 0);
        for (boolean block : new boolean[]{true, false})
            assertEquals(.675f, scatter.place(block, 1000, Direction.NORTH).y() + .5f, .0001f);
    }
}
