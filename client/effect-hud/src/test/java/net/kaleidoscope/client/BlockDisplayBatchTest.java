package net.kaleidoscope.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BlockDisplayBatchTest {
    @Test void onlyConfiguredModelFamilies() {
        for (String model : new String[]{"show:chopping_board", "show:rice_crop_5_lower", "show:table_oak_single",
                "show:kaleidoscope_tavern/barrel_closed", "show:kaleidoscope_tavern/pendant_lamp/a/top",
                "show:kaleidoscope_end/ender_mint/0", "show:kaleidoscope_nether/poisonous_fruit/7",
                "show:kaleidoscope_world_liquor/visual/brew/oak_bar_cabinet/left",
                "kaleidoscope_grilling:big_vat", "kaleidoscope_grilling:skewer_plate_base",
                "kaleidoscope_world_liquor:bar_stool_red"})
            assertTrue(BlockDisplayModels.matches(Identifier.parse(model)), model);
        for (String model : new String[]{"show:kaleidoscope_grilling/world_oil/canola_oil/0",
                "minecraft:paper", "another:table_oak_single", "show:unrelated", "show:kaleidoscope_tavern_other/drink"})
            assertFalse(BlockDisplayModels.matches(Identifier.parse(model)), model);
        assertFalse(BlockDisplayModels.matches(null));
    }

    @Test void trellisAndRuntimeModels() {
        for (String kind : new String[]{"trellis", "grapevine_trellis", "gold_grapevine_trellis", "ice_grapevine_trellis"}) {
            for (String shape : new String[]{"single", "north_south", "east_west", "six_direction",
                    "cross_north_south", "cross_east_west", "cross_up_down"}) {
                var path = "show:kaleidoscope_tavern/plant/" + kind + "/" + shape;
                assertTrue(BlockDisplayModels.matches(Identifier.parse(path)), path);
            }
        }
        for (String path : new String[]{"kaleidoscope_tavern/plant/ice_grapevine_trellis/single_stage2",
                "kaleidoscope_tavern/plant/gold_grape_crop/stage5", "kaleidoscope_grilling/grill_flat_lit",
                "kaleidoscope_grilling/oil_press/0", "kaleidoscope_tavern/drink/tea", "stove_lava",
                "new_millstone_stone", "new_millstone_stick2", "kitchen_shelf_right", "chinese_jar_open", "tea_tree_3"}) {
            assertTrue(BlockDisplayModels.matches(Identifier.parse("show:" + path)), path);
        }
    }

    @Test void capturesRealItemLayersAndRejectsFoil() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var item = new ItemStackRenderState();
        item.setAnimated();
        var layer = item.newLayer();
        var point = new Vector3f();
        var info = new BakedQuad.MaterialInfo(null, null, null, 0, true, 0);
        var quad = new BakedQuad(point, point, point, point, 0, 0, 0, 0, Direction.UP, info);
        layer.prepareQuadList().add(quad);
        layer.prepareQuadList().add(quad);
        layer.tintLayers().add(0xff112233);
        var stack = new PoseStack();
        stack.translate(2, 3, 4);
        var capture = new BlockDisplayBatch.Capture();
        item.submit(stack, capture, 0, 0, 0);
        assertTrue(capture.getSubmitsPerOrder().isEmpty());
        assertEquals(1, capture.parts.size());
        var part = capture.parts.getFirst();
        assertArrayEquals(new int[]{0xff112233, 0xff112233}, part.colors());
        assertEquals(2, part.quads().length);
        assertEquals(1.5f, part.transform().m30(), 0.001f);
        assertFalse(capture.unsupported);
        layer.setFoilType(ItemStackRenderState.FoilType.STANDARD);
        item.submit(stack, capture, 0, 0, 0);
        assertTrue(capture.unsupported);
    }
}
