package net.kaleidoscope.cookery.wok;

import net.kaleidoscope.cookery.hint.IngredientHints;
import net.kaleidoscope.cookery.render.CookeryEffect;
import net.kaleidoscope.cookery.render.TrackedPlayers;
import net.kaleidoscope.cookery.render.packet.ItemDisplayPackets;
import net.kaleidoscope.cookery.render.packet.ItemDisplaySet;
import net.momirealms.craftengine.bukkit.entity.data.DisplayData;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundBundlePacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundSetEntityDataPacketProxy;

import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

public final class PotElement implements BlockEntityElement {
    private static final CookeryEffect FLICK = new CookeryEffect("minecraft:block.lava.extinguish", .75f, 1.23f, CookeryEffect.Particles.INSTANCE.smoke(), 5, .14f, .38);
    private static final CookeryEffect LAND = new CookeryEffect("minecraft:block.lantern.place", .50f, .88f, CookeryEffect.Particles.INSTANCE.smoke(), 2, .12f, .28);
    private static final int SLOTS = PotController.MAX_INGREDIENTS;
    private static final int[] START = {0, 4, 5, 7, 10, 13, 16, 20};
    private static final int[] DURATION = {4, 1, 2, 3, 3, 3, 4, 4};
    private static final float[] HEIGHT = {0, 0, .22f, .68f, 1, .65f, .055f, 0};
    private static final float[] TRAVEL = {.12f, .12f, -.20f, -.23f, -.11f, .035f, .022f, 0};
    private static final int[] SPIN = {5, 5, -34, -97, -191, -251, -340, -360};
    static final int STIR_TICKS = 24;
    private static final Object STIR_DELAY = DisplayData.TransformationInterpolationDelay.createEntityData(0);
    private static final Object[] STIR_DURATIONS = Arrays.stream(DURATION)
            .mapToObj(DisplayData.TransformationInterpolationDuration::createEntityData).toArray();

    private record IngredientFrame(Object rotation, Object fixedPacket) {}

    private record StirAnimation(float[] peaks, List<Player> recipients) {}

    private final PotController controller;
    private final WorldPosition basePos;
    private final IngredientHints hints;
    private final WokPan pan;
    private final ItemDisplaySet display;
    private final Item[] rendered = new Item[SLOTS];
    private final float[] randomAngles = new float[SLOTS];
    private final IngredientFrame[][] ingredientFrames = new IngredientFrame[SLOTS][];
    private StirAnimation animation;
    private int nextFrame;

    PotElement(@NotNull PotController controller, @NotNull WorldPosition position, IngredientHints hints) {
        display = new ItemDisplaySet(controller.blockEntity(), SLOTS);
        this.controller = controller;
        this.basePos = position;
        this.hints = hints;
        this.pan = new WokPan(controller.blockEntity(), DURATION);
    }

    @Override
    public void activate() {
        refreshPackets();
        refreshHints();
    }

    @Override
    public void deactivate() {
        hints.deactivate();
        animation = null;
    }

    @Override
    public void update(@NotNull Player player) {
        pan.update(player);
        display.update(player);
        hints.update(player);
    }

    @Override
    public void show(@NotNull Player player) {
        pan.show(player);
        display.show(player);
        hints.show(player);
    }

    @Override
    public void hide(@NotNull Player player) {
        pan.hide(player);
        display.hide(player);
        hints.hide(player);
    }

    boolean refreshHints() {
        return hints.refresh();
    }

    void updateHints(Player player) {
        hints.update(player);
    }

    // 烧焦阶段只有一个成品，保留最新亮度供后进入区块的玩家读取
    void updateBurntBrightness(int brightness) {
        if (display.spawn(0) == null) {
            return;
        }
        int id = display.id(0);
        Object full = itemPose(0, rendered[0]).brightness(brightness).meta(id);
        Object delta = ItemDisplayPackets.builder().brightness(brightness).meta(id);
        display.updateMetadata(0, full, delta);
        if (display.hasViewers()) {
            TrackedPlayers.forEach(controller.blockEntity(), display::update);
        }
    }

    private void refreshSlotPacket(int index, Item item) {
        if (rendered[index] == item) {
            return;
        }
        rendered[index] = item;
        if (item == null) {
            display.clear(index);
            return;
        }

        Random random = new Random(controller.seed() + index);
        float angle = (float) Math.toRadians(index * 45 + random.nextFloat() * 90);
        if (randomAngles[index] != angle) {
            randomAngles[index] = angle;
            ingredientFrames[index] = null;
        }

        ItemDisplayPackets packets = itemPose(index, item);
        if (controller.stage() == PotStage.BURNT) {
            packets.brightness(burntBrightness(controller.currentTick(), controller.burntToCharcoalTime()));
        }
        display.setPackets(index, packets.spawn(display.id(index), display.uuid(index)), packets.meta(display.id(index)));
    }

    private ItemDisplayPackets itemPose(int index, Item item) {
        return ItemDisplayPackets.at(basePos)
                .item(item)
                .scale(0.5f)
                .translation(0, index * 0.025f, 0)
                .rotation(randomAngles[index])
                .itemTransform((byte) 8);
    }

    void refreshPan() {
        if (pan.refresh(controller.oiled())) {
            TrackedPlayers.forEach(controller.blockEntity(), pan::update);
        }
    }

    public void refreshPackets() {
        pan.refresh(controller.oiled());
        List<Item> items = controller.displayItems();
        for (int i = 0; i < SLOTS; i++) {
            refreshSlotPacket(i, i < items.size() ? items.get(i) : null);
        }
    }

    public static int burntBrightness(int currentTick, int totalBurnTime) {
        int brightness = Math.max(0, 15 - Math.min(15, (totalBurnTime - currentTick) / 26));
        return (brightness << 4) | (brightness << 20);
    }

    void startStirAnimation() {
        int ingredientCount = controller.displayItems().size();
        if (ingredientCount == 0) {
            return;
        }
        // 一铲只取一次观众，空闲时不建立动画数据
        List<Player> recipients = TrackedPlayers.snapshotInRange(controller.blockEntity(), controller.animChunkRadius());
        if (recipients.isEmpty()) {
            return;
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        float[] peaks = new float[ingredientCount];
        for (int i = 0; i < ingredientCount; i++) {
            peaks[i] = .27f + random.nextFloat() * .29f;
        }
        for (int i = 0; i < ingredientCount; i++) {
            if (ingredientFrames[i] == null) {
                ingredientFrames[i] = prepareIngredientFrames(i);
            }
        }
        animation = new StirAnimation(peaks, recipients);
        nextFrame = 1;
        sendStirFrame(animation, 0);
    }

    private IngredientFrame[] prepareIngredientFrames(int slot) {
        var frames = new IngredientFrame[SPIN.length];
        // 首尾的高度和位移固定，直接复用原版元数据包
        for (int step = 0; step < frames.length; step++) {
            if (step == 1) {
                continue;
            }
            var angle = new Quaternionf().rotateY(randomAngles[slot])
                    .rotateX((float) Math.toRadians(-90 + SPIN[step]));
            Object rotation = DisplayData.LeftRotation.createEntityData(angle);
            Object fixed = HEIGHT[step] == 0
                    ? ingredientPacket(slot, step, pan.forwardX * TRAVEL[step], slot * .025f,
                            pan.forwardZ * TRAVEL[step], rotation)
                    : null;
            frames[step] = new IngredientFrame(rotation, fixed);
        }
        return frames;
    }

    private Object ingredientPacket(int slot, int step, float x, float y, float z, Object rotation) {
        Object translation = DisplayData.Translation.createEntityData(new Vector3f(x, y, z));
        return ClientboundSetEntityDataPacketProxy.INSTANCE.newInstance(display.id(slot),
                List.of(translation, rotation, STIR_DURATIONS[step], STIR_DELAY));
    }

    void advanceStirAnimation(int remaining) {
        StirAnimation current = animation;
        if (current == null || STIR_TICKS - remaining != START[nextFrame]) {
            return;
        }
        int step = nextFrame++;
        // 后撤后停一拍，沿用客户端上一帧，无需发送重复的变换
        if (step != 1) {
            sendStirFrame(current, step);
        }
        if (nextFrame == START.length) {
            animation = null;
        }
    }

    private void sendStirFrame(StirAnimation current, int step) {
        float[] peaks = current.peaks();
        List<Object> packets = new ArrayList<>(peaks.length + 3);
        Object body = pan.frame(step);
        if (body != null) {
            packets.add(body);
        }
        float moveX = pan.forwardX * TRAVEL[step];
        float moveZ = pan.forwardZ * TRAVEL[step];
        for (int i = 0; i < peaks.length; i++) {
            IngredientFrame frame = ingredientFrames[i][step];
            Object packet = frame.fixedPacket();
            if (packet == null) {
                float y = i * .025f + peaks[i] * HEIGHT[step];
                packet = ingredientPacket(i, step, moveX, y, moveZ, frame.rotation());
            }
            packets.add(packet);
        }
        if (step == 2) {
            FLICK.append(controller.blockEntity(), packets, moveX, moveZ);
        } else if (step == 7) {
            LAND.append(controller.blockEntity(), packets, moveX, moveZ);
        }
        Object bundle = ClientboundBundlePacketProxy.INSTANCE.newInstance(packets);
        List<Player> recipients = current.recipients();
        for (int i = 0; i < recipients.size(); i++) {
            Player player = recipients.get(i);
            if (pan.visibleTo(player)) {
                player.sendPacket(bundle, false);
            }
        }
    }
}
