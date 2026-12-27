package net.kaleidoscope.lib.nms.v26_4;

import java.util.Map;
import net.kaleidoscope.lib.gameplayadapter.Adapter;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.WaterFluid;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UnifiedFluidTest {
    @Test void registerAndBindOil() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var adapter = new Adapter();
        assertEquals("v26_4", adapter.revision());
        Class.forName("net.kaleidoscope.lib.playeradapter.Adapter");
        Class.forName("net.kaleidoscope.lib.nms.v26_4.DamageRegistry");
        var fluids = FluidRegistry.register("kaleidoscope_grilling", () -> {
            var pair = adapter.createOilFluids();
            assertSame(pair.get("source"), pair.get("flowing"));
            return Map.of("canola_oil", pair.get("source"));
        });
        var oil = (WaterFluid) fluids.get("canola_oil");
        BlockState[] levels = Blocks.WATER.getStateDefinition().getPossibleStates().toArray(BlockState[]::new);
        adapter.bindOilFluids(oil, oil, Items.PAPER, levels);
        assertTrue(oil.getSource().isSource());
        assertTrue(oil.getSource().is(FluidTags.SWIMMABLE));
        assertTrue(oil.getSource().is(FluidTags.ENTITY_FLOATABLE));
        assertFalse(oil.getSource().is(FluidTags.WATER));
        assertSame(levels[0], oil.getSource().createLegacyBlock());
        assertSame(levels[8], oil.getFlowing(8).createLegacyBlock());
        assertTrue(oil.getFlowing(8).isFalling());
        for (int amount = 1; amount < 8; amount++) {
            var state = oil.getFlowing(amount);
            assertFalse(state.isSource());
            assertSame(levels[8 - amount], state.createLegacyBlock());
        }
    }
}
