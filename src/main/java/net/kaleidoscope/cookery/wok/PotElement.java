package net.kaleidoscope.cookery.wok;

import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundBundlePacketProxy;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import net.kaleidoscope.cookery.wok.render.ItemDisplayPackets;
import net.kaleidoscope.cookery.wok.render.ItemDisplaySet;
import net.kaleidoscope.cookery.wok.render.TrackedPlayers;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

public final class PotElement implements BlockEntityElement {
    private static final int SLOTS = PotController.MAX_INGREDIENTS;
    private static final int FRAME_TICKS = 3;
    private static final int FRAME_COUNT = 8;
    static final int STIR_TICKS = FRAME_TICKS * FRAME_COUNT;

    private record StirAnimation(float[] peaks, List<Player> recipients) {}

    private final PotController controller;
    private final WorldPosition basePos;
    private final IngredientHints hints;
    private final ItemDisplaySet display = new ItemDisplaySet(SLOTS);
    private final Item[] rendered = new Item[SLOTS];
    private final float[] randomAngles = new float[SLOTS];
    private StirAnimation animation;

    public PotElement(@NotNull PotController controller, @NotNull WorldPosition position) {
        this.controller = controller;
        this.basePos = position;
        this.hints = controller.plugin().createHints(controller);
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
        display.update(player);
        hints.update(player);
    }

    @Override
    public void show(@NotNull Player player) {
        display.show(player);
        hints.show(player);
    }

    @Override
    public void hide(@NotNull Player player) {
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
        this.randomAngles[index] = angle;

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

    public void refreshPackets() {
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
        // 一铲只取一次范围内观众，后续的帧由炒锅的 CE ticker 推进
        List<Player> recipients = TrackedPlayers.snapshotInRange(controller.blockEntity(), controller.animChunkRadius());
        if (recipients.isEmpty()) {
            return;
        }

        ThreadLocalRandom random = ThreadLocalRandom.current();
        float[] peaks = new float[ingredientCount];
        for (int i = 0; i < ingredientCount; i++) {
            peaks[i] = (i * 0.025f) + (0.3f + random.nextFloat() * 0.6f);
        }
        animation = new StirAnimation(peaks, recipients);
        sendStirFrame(animation, 1);
    }

    void advanceStirAnimation(int remaining) {
        StirAnimation current = animation;
        if (current == null || remaining % FRAME_TICKS != 0) {
            return;
        }
        int step = FRAME_COUNT + 1 - remaining / FRAME_TICKS;
        sendStirFrame(current, step);
        if (step == FRAME_COUNT) {
            animation = null;
        }
    }

    private void sendStirFrame(StirAnimation current, int step) {
        float[] peaks = current.peaks();
        List<Object> packets = new ArrayList<>(peaks.length);
        float xRot = (float) Math.toRadians(step == FRAME_COUNT ? -90 : -90 - (90 * step));
        for (int i = 0; i < peaks.length; i++) {
            float stackHeight = i * 0.025f;
            float y = getParabolaHeightForStep(step, stackHeight, peaks[i], peaks[i] - stackHeight);
            packets.add(ItemDisplayPackets.builder()
                    .translation(0, y, 0)
                    .leftRotation(new Quaternionf().rotateY(randomAngles[i]).rotateX(xRot))
                    .interpolation(FRAME_TICKS, 0)
                    .meta(display.id(i)));
        }
        Object bundle = ClientboundBundlePacketProxy.INSTANCE.newInstance(packets);
        List<Player> recipients = current.recipients();
        for (int i = 0; i < recipients.size(); i++) {
            recipients.get(i).sendPacket(bundle, false);
        }
    }

    private float getParabolaHeightForStep(int step, float baseH, float topH, float range) {
        return switch (step) {
            case 1, 7 -> baseH + range * 0.4375f;
            case 2, 6 -> baseH + range * 0.7500f;
            case 3, 5 -> baseH + range * 0.9375f;
            case 4 -> topH;
            default -> baseH;
        };
    }

}
