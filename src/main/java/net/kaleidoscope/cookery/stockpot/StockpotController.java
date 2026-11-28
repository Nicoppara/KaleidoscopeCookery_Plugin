package net.kaleidoscope.cookery.stockpot;

import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.block.entity.tick.SleepingBlockEntityTicker;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Interaction;

import java.util.function.Consumer;

final class StockpotController extends BlockEntityController {
    private static final Key BUCKET = Key.minecraft("bucket");
    private static final String LID_OPEN = "stockpot_lid_open";
    private static final double BODY_TARGET_Y = .065;
    private static final float BODY_TARGET_WIDTH = 1.02f;
    private static final float CLOSED_TARGET_HEIGHT = .575f;
    private static final float OPEN_TARGET_HEIGHT = .43f;

    enum Liquid {
        WATER("water"), LAVA("lava");

        final String name;
        final Key bucket;
        final Key model;

        Liquid(String name) {
            this.name = name;
            bucket = Key.minecraft(name + "_bucket");
            model = Key.of("kaleidoscopecookery", "display/stockpot/" + name);
        }
    }

    private final StockpotSurface surface;
    private final StockpotLid lid;
    private final StockpotTargets targets;
    private final Property<Boolean> lidProperty;
    private final SleepingBlockEntityTicker<StockpotController> ticker =
            new SleepingBlockEntityTicker<>((world, pos, state, controller) -> controller.tick());
    private Liquid liquid;
    private Interaction bodyHit;
    private Interaction lidFrontHit;
    private Interaction lidBackHit;
    private boolean closed;

    StockpotController(BlockEntity entity, StockpotTargets targets, Property<Boolean> lidProperty, Direction facing) {
        super(entity);
        this.targets = targets;
        this.lidProperty = lidProperty;
        surface = new StockpotSurface(entity);
        lid = new StockpotLid(entity, facing);
        closed = entity.blockState.get(lidProperty);
        lid.restore(closed);
        ticker.sleep();
    }

    boolean useTarget(Player player, boolean hittingLid) {
        if (!blockEntity.isValid() || lid.moving()) {
            return true;
        }
        if (!hittingLid && !closed) {
            Item held = player.getItemInHand(InteractionHand.MAIN_HAND);
            return !held.isEmpty() && useBucket(player, held);
        }
        if (!surface.animating() && canInteract((org.bukkit.entity.Player) player.platformPlayer())) {
            closed = !closed;
            removeLidTargets();
            lid.move(closed);
            blockEntity.world.blockEntityChanged(blockEntity.pos);
            ticker.wakeUp();
            player.swingHand(InteractionHand.MAIN_HAND);
        }
        return true;
    }

    private boolean useBucket(Player player, Item held) {
        var hand = InteractionHand.MAIN_HAND;
        Key item = held.id();
        boolean taking = BUCKET.equals(item);
        Liquid filling = Liquid.WATER.bucket.equals(item) ? Liquid.WATER : Liquid.LAVA.bucket.equals(item) ? Liquid.LAVA : null;
        if (!taking && filling == null) {
            return false;
        }
        // 在任何扣物或发包前处理权限和同一口锅的过渡冷却
        if (surface.animating() || (taking ? liquid == null : liquid != null)
                || !canInteract((org.bukkit.entity.Player) player.platformPlayer())) {
            return true;
        }
        Liquid newLiquid = taking ? null : filling;
        if (!player.canInstabuild()) {
            Item replacement = Item.byId(taking ? liquid.bucket : BUCKET);
            if (held.count() == 1) {
                player.setItemInHand(hand, replacement);
            } else {
                held.shrink(1);
                player.giveItem(replacement, false);
            }
        }
        liquid = newLiquid;
        blockEntity.world.blockEntityChanged(blockEntity.pos);
        surface.change(liquid);
        if (surface.animating()) {
            ticker.wakeUp();
        }
        player.swingHand(hand);
        return true;
    }

    private void tick() {
        if (surface.animating()) {
            surface.advance();
        }
        if (lid.advance()) {
            bodyHit.setInteractionHeight(bodyTargetHeight());
            if (!closed) {
                addLidTargets();
            }
        }
        if (!surface.animating() && !lid.moving()) {
            ticker.sleep();
        }
    }

    private boolean canInteract(org.bukkit.entity.Player player) {
        return BukkitCraftEngine.instance().antiGriefProvider().test(player, Flag.INTERACT, location());
    }

    private Location location() {
        var pos = blockEntity.pos;
        return new Location((World) blockEntity.world.world().platformWorld(), pos.x(), pos.y(), pos.z());
    }

    @Override
    public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState state) {
        return createTickerHelper(ticker);
    }

    @Override
    public boolean hasElement() {
        return true;
    }

    @Override
    public void gatherElements(Consumer<BlockEntityElement> elements) {
        elements.accept(surface);
        elements.accept(lid);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        // 交互箱略宽于原版载体，保留锅底的一条方块选择区域供挖掘
        bodyHit = targets.add(location().add(.5, BODY_TARGET_Y, .5), this, false, BODY_TARGET_WIDTH, bodyTargetHeight());
        if (!closed) {
            addLidTargets();
        }
    }

    private float bodyTargetHeight() {
        return closed ? CLOSED_TARGET_HEIGHT : OPEN_TARGET_HEIGHT;
    }

    private void addLidTargets() {
        // 原版 Interaction 的水平截面是正方形，用两段贴住斜放的盖板
        lidFrontHit = targets.add(lid.targetLocation(false), this, true, .50f, .96f);
        lidBackHit = targets.add(lid.targetLocation(true), this, true, .51f, .89f);
    }

    private void removeLidTargets() {
        if (lidFrontHit != null) {
            targets.remove(lidFrontHit);
            targets.remove(lidBackHit);
            lidFrontHit = null;
            lidBackHit = null;
        }
    }

    void removeTargets() {
        removeLidTargets();
        if (bodyHit != null) {
            targets.remove(bodyHit);
            bodyHit = null;
        }
    }

    @Override
    public void onUnload() {
        ticker.sleep();
        surface.deactivate();
        lid.restore(closed);
        removeTargets();
        super.onUnload();
    }

    @Override
    public void onRemove() {
        ticker.sleep();
        surface.deactivate();
        removeTargets();
        super.onRemove();
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        tag.putBoolean(LID_OPEN, !closed);
        if (liquid != null) {
            tag.putString("stockpot_liquid", liquid.name);
        }
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        // 旧存档的开合状态存于 CE 方块属性
        closed = !tag.getBoolean(LID_OPEN, !blockEntity.blockState.get(lidProperty));
        liquid = switch (tag.getString("stockpot_liquid", "")) {
            case "water" -> Liquid.WATER;
            case "lava" -> Liquid.LAVA;
            default -> null;
        };
        // CE 恢复区块时可能先建立展示，再调用控制器的 onLoad
        surface.restore(liquid);
        lid.restore(closed);
    }
}
