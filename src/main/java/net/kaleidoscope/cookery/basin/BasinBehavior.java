package net.kaleidoscope.cookery.basin;

import net.kaleidoscope.cookery.message.CookeryMessages;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.UseOnContext;

import org.bukkit.plugin.Plugin;

public final class BasinBehavior extends BukkitBlockBehavior implements EntityBlock {
    public static final Key ITEM = Key.of("kaleidoscopecookery:enamel_basin");
    public static final Key TYPE = Key.of("kaleidoscopecookery:cooking_enamel_basin");
    private final Plugin plugin;
    private final CookeryMessages messages;
    private final BasinTargets targets;
    private final Property<Direction> facing;
    private final int capacity;
    private final Key oil;
    private final Key shovel;
    private final Key oiledShovel;
    private int controllerId;

    private BasinBehavior(Plugin plugin, CookeryMessages messages, BasinTargets targets, BlockDefinition block, ConfigSection section) {
        super(block);
        this.plugin = plugin;
        this.messages = messages;
        this.targets = targets;
        facing = BlockBehaviorFactory.getProperty(section.path(), block, "facing", Direction.class);
        capacity = Math.max(1, section.getInt(new String[]{"max_oil", "max-oil"}, 16));
        oil = item(section, "oil", "oil_item", "oil-item");
        shovel = item(section, "kitchen_shovel_no_oil", "shovel_item", "shovel-item", "shovel_no_oil_item", "shovel-no-oil-item");
        oiledShovel = item(section, "kitchen_shovel_has_oil", "shovel_oil_model", "shovel-oil-model",
                "shovel_has_oil_item", "shovel-has-oil-item");
    }

    private static Key item(ConfigSection section, String fallback, String... keys) {
        return Key.of(section.getString(keys, "kaleidoscopecookery:" + fallback));
    }

    public static BlockBehaviorFactory<BasinBehavior> factory(Plugin plugin, CookeryMessages messages, BasinTargets targets) {
        return (block, section) -> new BasinBehavior(plugin, messages, targets, block, section);
    }

    @Override
    public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) {
        return true;
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        var player = context.getPlayer();
        if (!plugin.isEnabled() || player == null || context.getHand() != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        var entity = context.getLevel().storageWorld().getBlockEntityAtIfLoaded(context.getClickedPos());
        var basin = entity == null ? null : entity.controller.get(BasinController.class, controllerId);
        if (basin == null || !basin.canInteract((org.bukkit.entity.Player) player.platformPlayer())) {
            return InteractionResult.PASS;
        }
        basin.use(player, context.getItem(), context.isSecondaryUseActive());
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    @Override
    public void initControllerId(int id) {
        controllerId = id;
    }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return new BasinController(entity, plugin, messages, targets, entity.blockState.get(facing), capacity, oil, shovel, oiledShovel);
    }
}
