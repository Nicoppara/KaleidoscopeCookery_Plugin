package net.kaleidoscope.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.level.LightLayer;
import net.kaleidoscope.lib.api.client.OilSection;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.block.FluidStateModelSet;
import net.minecraft.world.level.material.Fluids;
import java.util.Map;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;

import java.util.ArrayList;

/** Immutable section-local geometry. The draw callback never reads the live level. */
final class OilMesh implements SubmitNodeCollector.CustomGeometryRenderer {
    private static final int[] TINT = {12618276, 14699306, 10361622};
    private static final BlockState[] LEVELS = new BlockState[16];
    static {
        for (int i = 0; i < LEVELS.length; i++)
            LEVELS[i] = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, i);
    }

    // CE uses water_still for canola and secret chili, lava_still for premium chili.
    // Keep the oil's height/flow calculation and tint even with the lava atlas sprites.
    record Renderers(FluidRenderer water, FluidRenderer premium) {
        static Renderers create(FluidStateModelSet models) {
            var water = models.get(Fluids.WATER.defaultFluidState());
            var lava = models.get(Fluids.LAVA.defaultFluidState());
            var premium = new FluidModel(water.layer(), lava.stillMaterial(), lava.flowingMaterial(),
                    null, water.tintSource());
            return new Renderers(new FluidRenderer(models), new FluidRenderer(new FluidStateModelSet(Map.of(), premium)));
        }
    }

    record Vertex(float x, float y, float z, int color, float u, float v, int light,
                          float nx, float ny, float nz) {}
    final java.util.List<Vertex> vertices;
    final int x, y, z;

    OilMesh(BlockAndTintGetter level, OilCache<OilMesh> cache, OilCache.Entry<OilMesh> entry, Renderers renderers) {
        x = entry.key.x() << 4;
        y = entry.key.y() << 4;
        z = entry.key.z() << 4;
        View view = new View(level, cache, entry.key, entry.cells);
        Builder builder = new Builder();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        FluidRenderer.Output output = layer -> builder;
        for (int i = entry.occupied.nextSetBit(0); i >= 0; i = entry.occupied.nextSetBit(i + 1)) {
            int value = entry.cells[i] - 1;
            view.kind = value >> 4;
            pos.set(x + (i & 15), y + (i >> 8), z + ((i >> 4) & 15));
            BlockState state = LEVELS[value & 15];
            // Vanilla's tessellator computes corner heights, hidden faces, light and
            // flow-aligned UVs on the animated still/flowing sprites of the block atlas.
            var renderer = view.kind == 2 ? renderers.premium : renderers.water;
            renderer.tesselate(view, pos, output, state, state.getFluidState());
        }
        vertices = java.util.List.copyOf(builder.vertices);
    }

    @Override public void render(PoseStack.Pose pose, VertexConsumer consumer) {
        for (int i = 0; i < vertices.size(); i++) {
            Vertex v = vertices.get(i);
            consumer.addVertex(pose, v.x, v.y, v.z).setColor(v.color).setUv(v.u, v.v)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(v.light).setNormal(pose, v.nx, v.ny, v.nz);
        }
    }

    /** Only the tessellator sees these states. Never install fluid in ClientLevel. */
    private static final class View implements BlockAndTintGetter {
        final BlockAndTintGetter level;
        final OilCache<OilMesh> cache;
        int kind;

        final OilCache.Key key;
        final byte[] cells;

        View(BlockAndTintGetter level, OilCache<OilMesh> cache, OilCache.Key key, byte[] cells) {
            this.level = level;
            this.cache = cache;
            this.key = key;
            this.cells = cells;
        }
        @Override public BlockState getBlockState(BlockPos pos) {
            int x = pos.getX(), y = pos.getY(), z = pos.getZ();
            int value = ((x >> 4) == key.x() && (y >> 4) == key.y() && (z >> 4) == key.z()
                    ? cells[OilSection.index(x, y, z)] : cache.cell(x, y, z)) - 1;
            if (value >= 0) return value >> 4 == kind ? LEVELS[value & 15] : Blocks.AIR.defaultBlockState();
            BlockState state = level.getBlockState(pos);
            // A real water block is not part of this oil surface.
            return state.getFluidState().isEmpty() || state.isSolid() ? state : Blocks.AIR.defaultBlockState();
        }
        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        @Override public int getBlockTint(BlockPos pos, ColorResolver resolver) { return TINT[kind]; }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return level.getBlockEntity(pos); }
        @Override public int getBrightness(LightLayer layer, BlockPos pos) { return level.getBrightness(layer, pos); }
        @Override public LevelLightEngine getLightEngine() { return level.getLightEngine(); }
        @Override public CardinalLighting cardinalLighting() { return level.cardinalLighting(); }
        @Override public int getHeight() { return level.getHeight(); }
        @Override public int getMinY() { return level.getMinY(); }
    }

    private static final class Builder implements VertexConsumer {
        final ArrayList<Vertex> vertices = new ArrayList<>();
        private float x, y, z, u, v;
        private int color, light;

        @Override public void addVertex(float x, float y, float z, int color, float u, float v,
                                        int overlay, int light, float nx, float ny, float nz) {
            vertices.add(new Vertex(x, y, z, color | 0xff000000, u, v, light, nx, ny, nz));
        }
        @Override public VertexConsumer addVertex(float x, float y, float z) {
            this.x = x; this.y = y; this.z = z; return this;
        }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return setColor(r << 16 | g << 8 | b); }
        @Override public VertexConsumer setColor(int argb) { color = argb; return this; }
        @Override public VertexConsumer setUv(float u, float v) { this.u = u; this.v = v; return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { light = u | v << 16; return this; }
        @Override public VertexConsumer setNormal(float nx, float ny, float nz) {
            addVertex(x, y, z, color, u, v, 0, light, nx, ny, nz); return this;
        }
        @Override public VertexConsumer setLineWidth(float width) { return this; }
    }
}
