package net.kaleidoscope.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Display;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.*;

/** Use the existing CE metadata stream for model selection, rotation and state changes.
 * The normal entity visibility test still handles distance, frustum and occlusion. */
public final class BlockDisplayBatch {
    private static final RenderStateDataKey<Map<RenderType, List<Draw>>> FRAME = RenderStateDataKey.create();
    private static final Map<Display.ItemDisplay, Cached> CACHE = new IdentityHashMap<>();
    private static Map<RenderType, List<Draw>> pending = new LinkedHashMap<>();
    private static ClientLevel level;
    private static Object modelSet;
    private static boolean warned;
    private static long frameId;

    record Part(RenderType type, Matrix4f transform, int overlay, BakedQuad[] quads, int[] colors) {}
    private record Draw(Part part, Vec3 pos, int light) {}
    private static final class Cached {
        final Display.ItemDisplay.ItemRenderState item;
        final Display.RenderState state;
        final float yaw, pitch;
        final Draw[] draws;
        long lastFrame = -1;

        Cached(Display.ItemDisplay display, List<Part> parts) {
            item = display.itemRenderState();
            state = display.renderState();
            yaw = display.getYRot();
            pitch = display.getXRot();
            draws = new Draw[parts.size()];
            for (int i = 0; i < parts.size(); i++) draws[i] = new Draw(parts.get(i), display.position(), -1);
        }

        boolean current(Display.ItemDisplay display) {
            return item == display.itemRenderState() && state == display.renderState()
                    && yaw == display.getYRot() && pitch == display.getXRot();
        }
    }

    private BlockDisplayBatch() {}

    // Let Minecraft resolve resource-pack selects, composite layers, fixed transforms
    // and tint sources once. Any unsupported layer falls back as a whole display.
    static final class Capture extends SubmitNodeStorage {
        final List<Part> parts = new ArrayList<>();
        boolean unsupported;

        @Override public void submitItem(PoseStack stack, ItemDisplayContext context, int light, int overlay,
                                         int outline, int[] tints, List<BakedQuad> quads, ItemStackRenderState.FoilType foil) {
            if (foil != ItemStackRenderState.FoilType.NONE || outline != 0) {
                unsupported = true;
                return;
            }
            Map<RenderType, List<BakedQuad>> groups = new LinkedHashMap<>();
            for (var quad : quads)
                groups.computeIfAbsent(quad.materialInfo().itemRenderType(), ignored -> new ArrayList<>()).add(quad);
            var transform = new Matrix4f(stack.last().pose());
            groups.forEach((type, group) -> {
                var colors = new int[group.size()];
                for (int i = 0; i < group.size(); ++i) {
                    var material = group.get(i).materialInfo();
                    int tint = material.tintIndex();
                    colors[i] = material.isTinted() && tint >= 0 && tint < tints.length ? tints[tint] : -1;
                }
                parts.add(new Part(type, transform, overlay, group.toArray(BakedQuad[]::new), colors));
            });
        }
    }

    private static List<Part> bake(Display.ItemDisplay display) {
        var dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        if (!(dispatcher.getRenderer(display) instanceof DisplayRenderer.ItemDisplayRenderer renderer)) return List.of();
        var state = renderer.createRenderState();
        renderer.extractRenderState(display, state, 1f);
        // Vanilla also flags ordinary animated atlas sprites (lit stoves, grills)
        // as animated. Their UVs stay fixed. Capture rejects foil and non-quad draws.
        if (state.item.isEmpty() || state.outlineColor != 0 || state.nameTag != null)
            return List.of();
        var capture = new Capture();
        renderer.submit(state, new PoseStack(), capture, new CameraRenderState());
        if (capture.unsupported || !capture.getSubmitsPerOrder().isEmpty()) return List.of();
        return List.copyOf(capture.parts);
    }

    public static boolean collect(Display.ItemDisplay display) {
        var item = display.itemRenderState();
        var state = display.renderState();
        if (item == null || state == null || state.billboardConstraints() != Display.BillboardConstraints.FIXED)
            return false;
        Cached cached = CACHE.get(display);
        if ((cached == null || cached.item != item)
                && !BlockDisplayModels.matches(item.itemStack().get(DataComponents.ITEM_MODEL))) {
            if (cached != null) CACHE.remove(display);
            return false;
        }
        if (display.isInvisible() || display.isCurrentlyGlowing() || display.hasCustomName()
                || display.isPassenger() || display.isOnFire()) return false;
        var client = Minecraft.getInstance();
        if (display.level() != client.level) return false;
        var models = client.getModelManager().getFluidStateModelSet();
        if (level != client.level || models != modelSet) {
            clear();
            level = client.level;
            modelSet = models;
            cached = null;
        }

        if (cached == null || !cached.current(display)) {
            if (display.calculateInterpolationProgress(0) < 1) return false;
            List<Part> parts;
            try {
                parts = bake(display);
            } catch (RuntimeException e) {
                if (!warned) LogUtils.getLogger().warn("Using normal display rendering for {}",
                        item.itemStack().get(DataComponents.ITEM_MODEL), e);
                warned = true;
                parts = List.of();
            }
            cached = new Cached(display, parts);
            CACHE.put(display, cached);
        }
        if (cached.draws.length == 0) return false;
        // F3+B repeats the same visibility query when extracting debug gizmos.
        if (cached.lastFrame == frameId) return true;
        cached.lastFrame = frameId;
        int light = client.getEntityRenderDispatcher().getPackedLightCoords(display, 1f);
        Vec3 pos = display.position();
        for (int i = 0; i < cached.draws.length; i++) {
            Draw draw = cached.draws[i];
            if (draw.light != light || draw.pos != pos)
                draw = cached.draws[i] = new Draw(draw.part, pos, light);
            pending.computeIfAbsent(draw.part.type, ignored -> new ArrayList<>()).add(draw);
        }
        return true;
    }

    private static void draw(List<Draw> batch, Vec3 camera, PoseStack.Pose root, VertexConsumer consumer) {
        var pose = new PoseStack.Pose();
        var instance = new QuadInstance();
        for (int i = 0; i < batch.size(); ++i) {
            Draw draw = batch.get(i);
            Part part = draw.part;
            pose.set(root);
            pose.translate((float)(draw.pos.x - camera.x), (float)(draw.pos.y - camera.y), (float)(draw.pos.z - camera.z));
            pose.mulPose(part.transform);
            instance.setLightCoords(draw.light);
            instance.setOverlayCoords(part.overlay);
            for (int q = 0; q < part.quads.length; ++q) {
                instance.setColor(part.colors[q]);
                consumer.putBakedQuad(pose, part.quads[q], instance);
            }
        }
    }

    private static void clear() {
        if (!CACHE.isEmpty()) CACHE.clear();
        pending.clear();
        level = null;
        modelSet = null;
        warned = false;
    }

    static void register() {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof Display.ItemDisplay display) CACHE.remove(display);
        });
        LevelExtractionEvents.END_EXTRACTION.register(context -> {
            frameId++;
            if (context.level() != level) { clear(); return; }
            if (pending.isEmpty()) return;
            // The render thread only receives immutable snapshots, never live entities.
            context.levelState().setData(FRAME, pending);
            pending = new LinkedHashMap<>();
        });
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
            var frame = context.levelState().getData(FRAME);
            if (frame == null) return;
            var camera = context.levelState().cameraRenderState.pos;
            frame.forEach((type, batch) -> context.submitNodeCollector().submitCustomGeometry(
                    context.poseStack(), type, (pose, consumer) -> draw(batch, camera, pose, consumer)));
        });
    }
}
