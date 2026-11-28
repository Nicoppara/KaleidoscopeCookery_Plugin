package net.kaleidoscope.cookery.wok;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;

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

    private final PotController controller;
    private final WorldPosition basePos;
    private final IngredientHints hints;
    private final ItemDisplaySet display = new ItemDisplaySet(SLOTS);
    private final Item[] rendered = new Item[SLOTS];
    private final float[] randomAngles = new float[SLOTS];
    private final List<BukkitTask> animationTasks = new ArrayList<>();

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
        cancelAnimationTasks();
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

    public void playStirFryAnimation() {
        int ingredientCount = controller.displayItems().size();
        if (ingredientCount == 0) {
            return;
        }
        cancelAnimationTasks();

        // 动画开始时快照一次接收者 整段 8 帧复用 远处玩家不渲染动画就不发
        List<Player> recipients = TrackedPlayers.snapshotInRange(controller.blockEntity(), controller.animChunkRadius());

        if (recipients.isEmpty()) return;

        ThreadLocalRandom random = ThreadLocalRandom.current();
        float[] jumpH = new float[ingredientCount];
        for (int i = 0; i < ingredientCount; i++) jumpH[i] = (i * 0.025f) + (0.3f + random.nextFloat() * 0.6f);
        int stepDuration = 3;

        for (int step = 1; step <= 8; step++) {
            final int currentStep = step;
            long delay = step == 1 ? 0 : stepDuration * (step - 1L);
            Runnable phaseRunnable = () -> {
                List<Object> packetList = new ArrayList<>();
                for (int i = 0; i < ingredientCount; i++) {
                    float stackHeight = i * 0.025f;
                    float h = getParabolaHeightForStep(currentStep, stackHeight, jumpH[i], jumpH[i] - stackHeight);
                    float xRot = currentStep == 8 ? -90 : -90 - (90 * currentStep);
                    Object metaPacket = ItemDisplayPackets.builder()
                            .translation(0, h, 0)
                            .leftRotation(new Quaternionf().rotateY(this.randomAngles[i]).rotateX((float) Math.toRadians(xRot)))
                            .interpolation(stepDuration, 0)
                            .meta(display.id(i));
                    packetList.add(metaPacket);
                }
                Object bundle = ClientboundBundlePacketProxy.INSTANCE.newInstance(packetList);
                recipients.forEach(p -> p.sendPacket(bundle, false));
            };
            if (delay == 0) phaseRunnable.run();
            else animationTasks.add(Bukkit.getScheduler().runTaskLater(controller.plugin(), phaseRunnable, delay));
        }
        animationTasks.add(Bukkit.getScheduler().runTaskLater(controller.plugin(), animationTasks::clear, stepDuration * 8L));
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

    private void cancelAnimationTasks() {
        animationTasks.forEach(task -> {
            if (task != null && !task.isCancelled()) task.cancel();
        });
        animationTasks.clear();
    }
}
