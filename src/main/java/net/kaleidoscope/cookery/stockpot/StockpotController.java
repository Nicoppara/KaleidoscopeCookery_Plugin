package net.kaleidoscope.cookery.stockpot;

import net.kaleidoscope.cookery.wok.BlockStates;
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
    private Interaction mouthHit;
    private Interaction lidHit;
    private boolean closing;

    StockpotController(BlockEntity entity, StockpotTargets targets, Property<Boolean> lidProperty, Direction facing) {
        super(entity);
        this.targets = targets;
        this.lidProperty = lidProperty;
        surface = new StockpotSurface(entity);
        lid = new StockpotLid(entity, facing);
        lid.restore(closed());
        ticker.sleep();
    }

    boolean useTarget(Player player, boolean hittingLid) {
        if (!blockEntity.isValid() || lid.moving()) {
            return true;
        }
        boolean closed = closed();
        if (!hittingLid && !closed) {
            Item held = player.getItemInHand(InteractionHand.MAIN_HAND);
            return !held.isEmpty() && useBucket(player, held);
        }
        if (!surface.animating() && canInteract((org.bukkit.entity.Player) player.platformPlayer())) {
            if (closed) {
                lid.open();
                setClosed(false);
            } else {
                removeLidTarget();
                closing = true;
                lid.close();
            }
            ticker.wakeUp();
            player.swingHand(InteractionHand.MAIN_HAND);
        }
        return true;
    }

    private boolean closed() {
        return blockEntity.blockState.get(lidProperty);
    }

    private void setClosed(boolean closed) {
        BlockStates.sync(blockEntity, BlockStates.with(blockEntity.blockState, lidProperty, closed));
        blockEntity.updateConstantRenderers();
        blockEntity.world.blockEntityChanged(blockEntity.pos);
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
            if (closing) {
                closing = false;
                setClosed(true);
                lid.finishClose();
            } else {
                lidHit = targets.add(lid.targetLocation(true), this, true);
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
        mouthHit = targets.add(lid.targetLocation(false), this, false);
        if (!closed()) {
            lidHit = targets.add(lid.targetLocation(true), this, true);
        }
    }

    private void removeLidTarget() {
        if (lidHit != null) {
            targets.remove(lidHit);
            lidHit = null;
        }
    }

    void removeTargets() {
        removeLidTarget();
        if (mouthHit != null) {
            targets.remove(mouthHit);
            mouthHit = null;
        }
    }

    @Override
    public void onUnload() {
        ticker.sleep();
        surface.deactivate();
        closing = false;
        lid.restore(closed());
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
        if (liquid != null) {
            tag.putString("stockpot_liquid", liquid.name);
        }
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        liquid = switch (tag.getString("stockpot_liquid", "")) {
            case "water" -> Liquid.WATER;
            case "lava" -> Liquid.LAVA;
            default -> null;
        };
        // CE 恢复区块时可能先建立展示，再调用控制器的 onLoad
        surface.restore(liquid);
        lid.restore(closed());
    }
}
