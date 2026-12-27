package net.kaleidoscope.client;

import net.kaleidoscope.lib.api.client.OilSection;
import net.minecraft.SharedConstants;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.client.renderer.block.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.Test;

import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class OilMeshTest {
    static class Sprite extends TextureAtlasSprite {
        Sprite(int x) { super(TextureAtlas.LOCATION_BLOCKS, MissingTextureAtlasSprite.create(), 32, 16, x, 0, 0); }
    }

    @Test void vanillaTessellationUsesOilTintFlowSpritesAndSharedEdges() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var air = new BlockAndTintGetter() {
            public BlockState getBlockState(BlockPos pos) { return Blocks.AIR.defaultBlockState(); }
            public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
            public BlockEntity getBlockEntity(BlockPos pos) { return null; }
            public LevelLightEngine getLightEngine() { throw new AssertionError(); }
            public int getBrightness(LightLayer layer, BlockPos pos) { return 15; }
            public int getMinY() { return -64; }
            public int getHeight() { return 384; }
            public CardinalLighting cardinalLighting() { return CardinalLighting.DEFAULT; }
            public int getBlockTint(BlockPos pos, ColorResolver resolver) { throw new AssertionError(); }
        };
        try (Sprite still = new Sprite(0); Sprite flow = new Sprite(16)) {
            var model = new FluidModel(null, new Material.Baked(still, true), new Material.Baked(flow, true),
                    null, BlockTintSources.water());
            var lava = new FluidModel(null, new Material.Baked(flow, true), new Material.Baked(still, true),
                    null, null);
            var renderer = OilMesh.Renderers.create(new FluidStateModelSet(Map.of(Fluids.LAVA, lava), model));
            var cache = new OilCache<OilMesh>();
            var key = new OilCache.Key(-1, 0, 0);
            int[] colors = {12618276, 14699306, 10361622};
            for (int kind = 0; kind < 3; kind++) {
                float previous = 1;
                for (int level = 0; level < 16; level++) {
                    byte code = (byte)(1 + 16 * kind + level);
                    var packet = OilSection.decode(OilSection.encode(-1, 0, 0, Map.of(15, code)));
                    cache.accept(packet);
                    var mesh = new OilMesh(air, cache, cache.get(key), renderer);
                    int tint = 0xff000000 | colors[kind];
                    if (level == 0) {
                        var surface = mesh.vertices.stream().filter(v -> v.y() > 0.1 && v.color() == tint);
                        assertTrue(surface.anyMatch(kind == 2 ? v -> v.u() > 0.5f : v -> v.u() < 0.5f));
                    }
                    assertTrue(mesh.vertices.stream().anyMatch(v -> v.color() == tint));
                    float height = top(mesh, 15);
                    if (level < 8) assertTrue(height < previous && height > 0);
                    else assertTrue(height > 0.6f, "falling stream should be full");
                    previous = height;
                }
            }
            var source = OilSection.decode(OilSection.encode(-1, 0, 0, Map.of(15, (byte)1)));
            cache.accept(source);
            var alone = new OilMesh(air, cache, cache.get(key), renderer);
            assertTrue(alone.vertices.size() >= 20);
            assertTrue(alone.vertices.stream().anyMatch(v -> v.u() < 0.5 && v.y() > 0.1));
            assertTrue(alone.vertices.stream().anyMatch(v -> v.color() == (0xff000000 | 12618276)));
            var lower = OilSection.decode(OilSection.encode(0, 0, 0, Map.of(0, (byte)7)));
            cache.accept(lower);
            var left = new OilMesh(air, cache, cache.get(key), renderer);
            var right = new OilMesh(air, cache, cache.get(0, 0, 0), renderer);
            assertTrue(left.vertices.size() < alone.vertices.size(), "shared side should be culled");
            assertTrue(left.vertices.stream().filter(v -> v.y() > 0.1).allMatch(v -> v.u() >= 0.5), "flow sprite on sloped surface");
            float edge = top(left, 16);
            assertEquals(edge, top(right, 0), 0.0001f);
            assertTrue(top(left, 15) > edge && edge > top(right, 1));
        }
    }

    static float top(OilMesh mesh, int x) {
        return (float)mesh.vertices.stream().filter(v -> v.x() == x).mapToDouble(OilMesh.Vertex::y).max().orElseThrow();
    }
}
