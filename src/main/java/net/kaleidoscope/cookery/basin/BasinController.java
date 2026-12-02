package net.kaleidoscope.cookery.basin;

import net.kaleidoscope.cookery.render.CookeryEffects;
import net.kaleidoscope.cookery.render.LiquidVolume;
import net.kaleidoscope.cookery.wok.CookeryPlugin;
import net.kaleidoscope.cookery.wok.WokDrops;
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
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.SupportTypeProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Interaction;

import java.util.function.Consumer;

final class BasinController extends BlockEntityController {
    private static final String DATA_KEY = "kaleidoscopecookery:cooking_enamel_basin";
    private static final Key LARD = Key.of("kaleidoscopecookery:display/enamel_basin/lard");
    private static final Key STICK = Key.minecraft("stick");
    private static final InteractionHand MAIN = InteractionHand.MAIN_HAND;
    private static final InteractionHand OFF = InteractionHand.OFF_HAND;
    private static final int LIQUID_TICKS = 5;

    private final CookeryPlugin plugin;
    private final BasinTargets targets;
    private final BasinLid lid;
    private final LiquidVolume volume;
    private final int capacity;
    private final Key oil;
    private final Key shovel;
    private final Key oiledShovel;
    private final SleepingBlockEntityTicker<BasinController> ticker =
            new SleepingBlockEntityTicker<>((world, pos, state, basin) -> basin.tick());
    private int oilCount;
    private int liquidTicks;
    private boolean closed = true;
    private boolean side;
    private Interaction lidHit;
    private Item liquidModel;

    BasinController(BlockEntity entity, CookeryPlugin plugin, BasinTargets targets, Direction facing,
                    int capacity, Key oil, Key shovel, Key oiledShovel) {
        super(entity);
        this.plugin = plugin;
        this.targets = targets;
        this.capacity = capacity;
        this.oil = oil;
        this.shovel = shovel;
        this.oiledShovel = oiledShovel;
        this.lid = new BasinLid(entity, facing);
        this.volume = new LiquidVolume(entity, 1.04f / 16, 3.21f / 16);
        ticker.sleep();
    }

    boolean canInteract(org.bukkit.entity.Player player) {
        var pos = blockEntity.pos;
        var location = new Location((World) blockEntity.world.world().platformWorld(), pos.x(), pos.y(), pos.z());
        return plugin.isEnabled() && blockEntity.isValid()
                && BukkitCraftEngine.instance().antiGriefProvider().test(player, Flag.INTERACT, location);
    }

    void use(Player player, Item main, boolean sneaking) {
        if (lid.moving()) {
            return;
        }
        Item off = player.getItemInHand(OFF);
        Key offId = off.isEmpty() ? null : off.id();
        boolean useOff = offId != null && (offId.equals(STICK) || offId.equals(oil)
                || offId.equals(shovel) || offId.equals(oiledShovel));
        Item held = useOff ? off : main;
        InteractionHand hand = useOff ? OFF : MAIN;
        Key id = useOff ? offId : held.isEmpty() ? null : held.id();
        boolean plainShovel = shovel.equals(id);
        boolean wetShovel = oiledShovel.equals(id)
                || plainShovel && held.itemModel().orElse("").equals(oiledShovel.asString());
        if (STICK.equals(id) || plainShovel && !wetShovel && sneaking) {
            act(player, hand, CookeryEffects.BASIN_TAP);
        } else if (closed) {
            toggle(player);
        } else if (oil.equals(id)) {
            int added = Math.min(capacity - oilCount, held.count());
            if (added == 0) {
                tell(player, "basin-full");
                return;
            }
            if (!player.canInstabuild()) {
                if (held.count() == added) {
                    player.setItemInHand(hand, Item.empty());
                } else {
                    held.shrink(added);
                }
            }
            oilChanged(added);
            act(player, hand, CookeryEffects.BASIN_OIL_IN);
        } else if (plainShovel || wetShovel) {
            exchangeShovel(player, held, hand, !wetShovel);
        } else if (sneaking && main.isEmpty()) {
            if (oilCount == 0) {
                tell(player, "basin-empty");
                return;
            }
            Item stack = Item.byId(oil);
            if (stack == null || stack.isEmpty()) {
                return;
            }
            player.giveItem(stack, false);
            oilChanged(-1);
            act(player, MAIN, CookeryEffects.BASIN_OIL_OUT);
        } else {
            toggle(player);
        }
    }

    private void exchangeShovel(Player player, Item held, InteractionHand hand, boolean dipping) {
        if (dipping ? oilCount == 0 : oilCount == capacity) {
            tell(player, dipping ? "basin-empty" : "basin-full");
            return;
        }
        // 先换原版物品栈，再变更盆内油量
        Item template = Item.byId(dipping ? oiledShovel : shovel);
        if (template == null || template.isEmpty()) {
            return;
        }
        // CraftEngine 合并原版组件，保留已有耐久和自定义名称
        player.setItemInHand(hand, held.mergeCopy(template));
        oilChanged(dipping ? -1 : 1);
        act(player, hand, dipping ? CookeryEffects.BASIN_OIL_OUT : CookeryEffects.BASIN_OIL_IN);
    }

    void closeFromLid(Player player) {
        if (!closed && !lid.moving()) {
            toggle(player);
        }
    }

    private void toggle(Player player) {
        removeTarget();
        closed = !closed;
        if (!closed) {
            side = hasLandingSpace();
            showOil();
        }
        lid.move(closed, side);
        ticker.wakeUp();
        changed();
        act(player, MAIN, CookeryEffects.BASIN_TAP);
    }

    private boolean hasLandingSpace() {
        var pos = blockEntity.pos;
        int x = pos.x() + lid.rightX;
        int z = pos.z() + lid.rightZ;
        if (blockEntity.world.getChunkAtIfLoaded(x >> 4, z >> 4) == null) {
            return false;
        }
        Object world = blockEntity.world.world().minecraftWorld();
        var blocks = BlockGetterProxy.INSTANCE;
        var states = BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE;
        Object sidePos = BlockPosProxy.INSTANCE.newInstance(x, pos.y(), z);
        if (!states.isAir(blocks.getBlockState(world, sidePos))) {
            return false;
        }
        Object supportPos = BlockPosProxy.INSTANCE.newInstance(x, pos.y() - 1, z);
        return states.isFaceSturdy(blocks.getBlockState(world, supportPos), world,
                supportPos, DirectionProxy.UP, SupportTypeProxy.FULL);
    }

    private void oilChanged(int difference) {
        oilCount += difference;
        changed();
        if (!volume.present()) {
            volume.set(liquidModel(), 0);
            volume.flush();
            liquidTicks = 2;
            ticker.wakeUp();
        } else if (oilCount == 0) {
            volume.resize(0, LIQUID_TICKS);
            volume.flush();
            liquidTicks = LIQUID_TICKS + 1;
            ticker.wakeUp();
        } else {
            liquidTicks = 0;
            volume.resize(level(), LIQUID_TICKS);
            volume.flush();
        }
    }

    private Item liquidModel() {
        if (liquidModel == null) {
            liquidModel = Item.byId(LARD);
        }
        return liquidModel;
    }

    private float level() {
        return oilCount == 0 ? 0 : .17f + .83f * oilCount / capacity;
    }

    private void showOil() {
        if (oilCount > 0) {
            volume.set(liquidModel(), level());
            volume.flush();
        }
    }

    private void tick() {
        if (lid.advance()) {
            if (closed) {
                liquidTicks = 0;
                volume.clear();
                volume.flush();
            } else if (side) {
                lidHit = targets.add(lid.targetLocation(), this);
            }
            CookeryEffects.BASIN_REST.play(blockEntity);
        }
        if (liquidTicks > 0 && --liquidTicks == 0) {
            if (oilCount == 0) {
                volume.clear();
            } else {
                volume.resize(level(), LIQUID_TICKS);
            }
            volume.flush();
        }
        if (liquidTicks == 0 && !lid.moving()) {
            ticker.sleep();
        }
    }

    private void removeTarget() {
        if (lidHit != null) {
            targets.remove(lidHit);
            lidHit = null;
        }
    }

    private void act(Player player, InteractionHand hand, CookeryEffects effect) {
        effect.play(blockEntity);
        player.swingHand(hand);
    }

    private void tell(Player player, String key) {
        plugin.menuNotice((org.bukkit.entity.Player) player.platformPlayer(), key);
    }

    private void changed() {
        blockEntity.world.blockEntityChanged(blockEntity.pos);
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
    public void gatherElements(Consumer<BlockEntityElement> out) {
        out.accept(volume);
        out.accept(lid);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        side = !closed && hasLandingSpace();
        lid.restore(closed, side);
        if (!closed) {
            showOil();
            if (side) {
                lidHit = targets.add(lid.targetLocation(), this);
            }
        }
    }

    @Override
    public void onUnload() {
        ticker.sleep();
        liquidTicks = 0;
        removeTarget();
        volume.clear();
        super.onUnload();
    }

    @Override
    public void onRemove() {
        ticker.sleep();
        removeTarget();
        if (oilCount > 0) {
            Item stack = Item.byId(oil);
            if (stack != null && !stack.isEmpty()) {
                var pos = blockEntity.pos;
                Object world = blockEntity.world.world().minecraftWorld();
                int remaining = oilCount;
                int limit = stack.maxStackSize();
                while (remaining > 0) {
                    int amount = Math.min(remaining, limit);
                    stack.count(amount);
                    WokDrops.spawn(world, pos.x() + .5, pos.y() + .2, pos.z() + .5, stack);
                    remaining -= amount;
                }
            }
        }
        super.onRemove();
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        CompoundTag data = new CompoundTag();
        data.putInt("oil_count", oilCount);
        data.putBoolean("closed", closed);
        tag.put(DATA_KEY, data);
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        // 复用旧盆的载入字段，无需重写世界存档
        CompoundTag data = tag.getCompound(DATA_KEY);
        if (data != null) {
            oilCount = Math.clamp(data.getInt("oil_count", 0), 0, capacity);
            closed = data.getBoolean("closed", true);
        }
    }
}
