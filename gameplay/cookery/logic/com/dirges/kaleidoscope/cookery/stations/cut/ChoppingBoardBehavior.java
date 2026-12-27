package com.dirges.kaleidoscope.cookery.stations.cut;

import com.dirges.kaleidoscope.cookery.kitchen.KitchenExtension;
import com.dirges.kaleidoscope.cookery.kitchen.KaleidoscopeAdvancements;
import com.dirges.kaleidoscope.cookery.kitchen.ChoppingBoardKnives;
import com.dirges.kaleidoscope.cookery.stations.ChoppingBoardController;
import com.dirges.kaleidoscope.cookery.stations.QuickKnife;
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
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.sound.SoundSource;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import com.dirges.kaleidoscope.cookery.stations.display.Particles;
import com.dirges.kaleidoscope.cookery.interaction.Hands;
import com.dirges.kaleidoscope.cookery.interaction.InteractGuard;
import com.dirges.kaleidoscope.cookery.interaction.InventoryUtils;
import com.dirges.kaleidoscope.cookery.interaction.ItemMatcher;
import org.bukkit.Particle;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Objects;

public final class ChoppingBoardBehavior extends BukkitBlockBehavior implements EntityBlock {
    public static final BlockBehaviorFactory<ChoppingBoardBehavior> FACTORY = new Factory();

    public static final String DEFAULT_KNIFE_TAG = "#kaleidoscopecookery:kitchen_knife";
    private static final List<String> DEFAULT_KNIVES = List.of(DEFAULT_KNIFE_TAG);
    private static final String[] KNIVES = {"knives", "knife_items", "knife-items"};

    public ItemMatcher knives = ItemMatcher.of(DEFAULT_KNIVES);

    private static final float DEFAULT_VOLUME = 1.0f;
    private static final Key PLACE_SOUND = Key.of("minecraft:block.wood.place");
    private static final Key TAKE_SOUND = Key.of("minecraft:entity.item_frame.remove_item");

    private int controllerId;
    private Property<Direction> facingProperty;

    private ChoppingBoardBehavior(BlockDefinition blockDefinition) {
        super(blockDefinition);
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }

        World level = context.getLevel();
        BlockPos pos = context.getClickedPos();

        if (!InteractGuard.canInteract(player, level, pos)) {
            return InteractionResult.PASS;
        }

        CEWorld world = level.storageWorld();
        BlockEntity blockEntity = world.getBlockEntityAtIfLoaded(pos);
        if (blockEntity == null) {
            return InteractionResult.PASS;
        }
        ChoppingBoardController controller = blockEntity.controller.get(ChoppingBoardController.class, this.controllerId);
        if (controller == null) {
            return InteractionResult.PASS;
        }

        // 只处理主手那次调用 避免主副手各触发一次
        if (context.getHand() == InteractionHand.OFF_HAND) {
            return InteractionResult.PASS;
        }

        // 切菜的刀副手优先
        InteractionHand toolHand = Hands.toolHand(player, this::isKnife);
        Item toolItem = player.getItemInHand(toolHand);
        boolean knife = isKnife(toolItem);
        if (knife || controller.ready()) {
            if (controller.ready() && !InteractGuard.pickupAllowed(player, level, pos)) return InteractionResult.FAIL;
            InteractionResult cut = handleCut(context, controller, knife ? toolHand : InteractionHand.MAIN_HAND, knife);
            if (cut != InteractionResult.PASS) {
                return cut;
            }
        }

        // 取放食材只认主手
        Item mainItem = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (player.isSneaking() && !controller.isEmpty()) {
            if (!InteractGuard.pickupAllowed(player, level, pos)) return InteractionResult.FAIL;
            return handleTakeBack(context, controller);
        }
        return handlePlaceRaw(context, controller, mainItem);
    }

    private boolean isKnife(Item item) {
        if (item.isEmpty()) {
            return false;
        }
        return ChoppingBoardKnives.instance().isKnife(item) || this.knives.matches(item);
    }

    // 处理切菜逻辑
    private InteractionResult handleCut(UseOnContext context, ChoppingBoardController controller, InteractionHand hand, boolean knife) {
        Player player = context.getPlayer();
        World level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Vec3d center = Vec3d.atCenterOf(pos);

        int levelOfKnife = knife ? QuickKnife.level((ItemStack) player.getItemInHand(hand).platformItem()) : 0;
        ChoppingBoardController.CutResult result = controller.cut(levelOfKnife, player, (ItemStack) player.getItemInHand(hand).platformItem());
        if (result == ChoppingBoardController.CutResult.NOTHING) {
            return InteractionResult.PASS;
        }
        KaleidoscopeAdvancements.recordEvent(player, "use_chopping_board");
        Objects.requireNonNull(player).swingHand(hand);

        // 扣菜刀耐久
        if (knife && !player.canInstabuild() && java.util.concurrent.ThreadLocalRandom.current().nextInt(4) == 0) {
            damageHeldKnife((org.bukkit.entity.Player) player.platformPlayer(), hand);
        }
        if (result == ChoppingBoardController.CutResult.FINISHED) {
            playSound(level, center, PLACE_SOUND, 2.0f + (float) Math.random() * 0.2f);
        } else {
            spawnCutParticles(level.storageWorld(), pos);
            playSound(level, center, PLACE_SOUND, 1.5f + (float) Math.random() * 0.4f);
        }
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    // 拿回砧板上的原料
    private InteractionResult handleTakeBack(UseOnContext context, ChoppingBoardController controller) {
        Player player = context.getPlayer();
        World level = context.getLevel();
        Vec3d center = Vec3d.atCenterOf(context.getClickedPos());

        Item taken = controller.takeBack();
        if (!taken.isEmpty()) {
            InventoryUtils.giveOrHold(player, InteractionHand.MAIN_HAND, taken);
            Objects.requireNonNull(player).swingHand(InteractionHand.MAIN_HAND);
            playSound(level, center, TAKE_SOUND, 1.2f + (float) Math.random() * 0.2f);
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        return InteractionResult.PASS;
    }

    // 放置原料
    private InteractionResult handlePlaceRaw(UseOnContext context, ChoppingBoardController controller, Item itemInHand) {
        if (itemInHand.isEmpty() || !controller.isEmpty() || !controller.canChop(itemInHand)) {
            return InteractionResult.PASS;
        }
        if (controller.place(itemInHand)) {
            Player player = context.getPlayer();
            InventoryUtils.shrinkHeld(player, itemInHand, 1);
            Objects.requireNonNull(player).swingHand(InteractionHand.MAIN_HAND);
            playSound(context.getLevel(), Vec3d.atCenterOf(context.getClickedPos()), PLACE_SOUND, 1.2f);
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        return InteractionResult.PASS;
    }

    private void playSound(World world, Vec3d pos, Key sound, float pitch) {
        world.playSound(pos, KitchenExtension.active().choppingSound(world, pos, sound), DEFAULT_VOLUME, pitch, SoundSource.BLOCK);
    }

    // 菜刀扣 1 点耐久
    private void damageHeldKnife(org.bukkit.entity.Player bukkitPlayer, InteractionHand hand) {
        EquipmentSlot slot = hand == InteractionHand.OFF_HAND ? EquipmentSlot.OFF_HAND : EquipmentSlot.HAND;
        ItemStack stack = bukkitPlayer.getInventory().getItem(slot);
        if (stack.getType().getMaxDurability() <= 0) {
            return;
        }
        bukkitPlayer.getInventory().setItem(slot, stack.damage(1, bukkitPlayer));
    }

    // 剁菜时的粒子
    private void spawnCutParticles(CEWorld world, BlockPos pos) {
        double x = pos.x() + 0.25 + Math.random() / 2;
        double y = pos.y() + 0.25;
        double z = pos.z() + 0.25 + Math.random() / 2;
        Particles.emit(world, Particle.CRIT, x, y, z, 2, 0, 0, 0, 0.1, null);
    }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity blockEntity) {
        return new ChoppingBoardController(blockEntity, this);
    }

    @Override
    public void initControllerId(int id) {
        this.controllerId = id;
    }

    public int getControllerId() {
        return this.controllerId;
    }

    public Property<Direction> getFacingProperty() {
        return facingProperty;
    }

    private static class Factory implements BlockBehaviorFactory<ChoppingBoardBehavior> {
        @Override
        public ChoppingBoardBehavior create(BlockDefinition block, ConfigSection section) {
            ChoppingBoardBehavior behavior = new ChoppingBoardBehavior(block);
            behavior.facingProperty = BlockBehaviorFactory.getProperty(section.path(), block, "facing", Direction.class);
            behavior.knives = ItemMatcher.fromConfig(section, DEFAULT_KNIVES, KNIVES);
            return behavior;
        }
    }
}
