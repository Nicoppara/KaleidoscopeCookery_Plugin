package net.kaleidoscope.client;

import net.kaleidoscope.lib.api.client.OilSection;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.FluidStateModelSet;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.Display;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

public final class OilRenderer {
    private static final RenderStateDataKey<List<OilMesh>> FRAME = RenderStateDataKey.create();
    private static final OilCache<OilMesh> CACHE = new OilCache<>();
    private static final Set<String> NAMES = Set.of("block.kaleidoscope_grilling.canola_oil",
            "block.kaleidoscope_grilling.secret_chili_oil", "block.kaleidoscope_grilling.premium_chili_oil");
    private static ClientLevel world;
    private static FluidStateModelSet models;
    private static OilMesh.Renderers renderer;
    private static boolean failed;

    private OilRenderer() {}

    private static void switchWorld(ClientLevel level) {
        if (world == level) return;
        CACHE.clear();
        world = level;
        models = null;
        renderer = null;
        failed = false;
    }

    static void receive(ClientLevel level, OilSection section) {
        switchWorld(level);
        if (level != null && level.hasChunk(section.x(), section.z())
                && level.isInsideBuildHeight(section.y() * 16)) CACHE.accept(section);
    }

    public static void blockChanged(ClientLevel level, BlockPos pos) {
        if (world == level) CACHE.blockChanged(pos.getX(), pos.getY(), pos.getZ());
    }

    public static void lightChanged(ClientChunkCache chunks, int x, int y, int z) {
        var client = Minecraft.getInstance();
        if (!client.isSameThread()) {
            client.execute(() -> lightChanged(chunks, x, y, z));
            return;
        }
        if (world != null && world.getChunkSource() == chunks) CACHE.lightChanged(x, y, z);
    }

    private static boolean oilName(Component name) {
        if (name == null) return false;
        if (name.getContents() instanceof TranslatableContents key && NAMES.contains(key.getKey())) return true;
        for (var child : name.getSiblings()) if (oilName(child)) return true;
        return false;
    }

    public static boolean replaces(Display.ItemDisplay display) {
        if (CACHE.empty() || display.level() != world) return false;
        var state = display.itemRenderState();
        int x = display.getBlockX(), y = display.getBlockY(), z = display.getBlockZ();
        if (state == null) return false;
        var entry = CACHE.get(x >> 4, y >> 4, z >> 4);
        if (entry == null || entry.cells[OilSection.index(x, y, z)] == 0) return false;
        var item = state.itemStack();
        var model = item.get(DataComponents.ITEM_MODEL);
        boolean helper = model != null && model.getNamespace().equals("show")
                && model.getPath().startsWith("kaleidoscope_grilling/world_oil/");
        if (!helper && !(item.is(Items.PAPER) && oilName(item.get(DataComponents.ITEM_NAME)))) return false;

        // Entity visibility is extracted before END_EXTRACTION. Build a dirty section
        // here too so the very first frame never draws both the old slab and the oil.
        return entry.mesh != null || mesh(entry) != null;
    }

    private static void refreshModels() {
        var current = Minecraft.getInstance().getModelManager().getFluidStateModelSet();
        if (models != current) {
            models = current;
            renderer = null;
            CACHE.invalidateAll();
            failed = false;
        }
    }

    private static OilMesh mesh(OilCache.Entry<OilMesh> entry) {
        if (entry.mesh != null) return entry.mesh;
        if (failed) return null;
        try {
            if (renderer == null) {
                refreshModels();
                renderer = OilMesh.Renderers.create(models);
            }
            entry.mesh = new OilMesh(world, CACHE, entry, renderer);
            return entry.mesh;
        } catch (RuntimeException error) {
            failed = true;
            CACHE.invalidateAll();
            LogUtils.getLogger().warn("Oil mesh unavailable, keeping CraftEngine item displays", error);
            return null;
        }
    }

    static void register() {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> switchWorld(null));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            switchWorld(client.level);
            CACHE.advance();
        });
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
            if (level == world) CACHE.chunk(chunk.getPos().x(), chunk.getPos().z(), true);
        });
        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> {
            if (level == world) CACHE.chunk(chunk.getPos().x(), chunk.getPos().z(), false);
        });

        LevelExtractionEvents.END_EXTRACTION.register(context -> {
            if (world != context.level() || CACHE.empty()) return;
            refreshModels();
            if (failed) return;
            var camera = context.levelState().cameraRenderState;
            ArrayList<OilMesh> draws = null;
            for (var entry : CACHE.entries()) {
                if (camera.cullFrustum != null && !camera.cullFrustum.isVisible(entry.bounds)) continue;
                var geometry = mesh(entry);
                if (geometry == null) return;
                if (draws == null) draws = new ArrayList<>(Math.min(CACHE.entries().size(), 16));
                draws.add(geometry);
            }
            if (draws == null) return;
            if (draws.size() > 1) {
                Vec3 pos = camera.pos;
                draws.sort(Comparator.comparingDouble((OilMesh m) ->
                        pos.distanceToSqr(m.x + 8, m.y + 8, m.z + 8)).reversed());
            }
            // Ownership passes to this frame only. No live cache or entity is captured.
            context.levelState().setData(FRAME, draws);
        });

        LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
            var draws = context.levelState().getData(FRAME);
            if (draws == null || draws.isEmpty()) return;
            var camera = context.levelState().cameraRenderState.pos;
            var stack = context.poseStack();
            var layer = RenderTypes.entityTranslucentCullItemTarget(TextureAtlas.LOCATION_BLOCKS);
            for (int i = 0; i < draws.size(); i++) {
                OilMesh draw = draws.get(i);
                stack.pushPose();
                stack.translate(draw.x - camera.x, draw.y - camera.y, draw.z - camera.z);
                context.submitNodeCollector().submitCustomGeometry(stack, layer, draw);
                stack.popPose();
            }
        });
    }
}
