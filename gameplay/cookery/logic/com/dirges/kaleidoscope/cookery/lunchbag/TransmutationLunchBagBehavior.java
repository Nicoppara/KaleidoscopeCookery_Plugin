package com.dirges.kaleidoscope.cookery.lunchbag;

import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.behavior.ItemBehavior;
import net.momirealms.craftengine.core.item.behavior.ItemBehaviorFactory;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.ItemUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

// 嬗变饭袋 右键换成进食态由原版播放进食动画
public class TransmutationLunchBagBehavior extends ItemBehavior {
    public static final ItemBehaviorFactory<TransmutationLunchBagBehavior> FACTORY = new Factory();


    @Override
    public InteractionResult use(World world, @Nullable Player player, InteractionHand hand) {
        if (player == null) {
            return InteractionResult.PASS;
        }
        Item bag = player.getItemInHand(hand);
        if (!LunchBagContents.isLunchBag(bag)) {
            return InteractionResult.PASS;
        }
        if (bag.count() != 1) return InteractionResult.FAIL;
        boolean full = ((org.bukkit.entity.Player) player.platformPlayer()).getFoodLevel() >= 20;
        for (Item stored : LunchBagContents.read(bag)) {
            if (!LunchBagContents.canAdd(stored)) continue;
            boolean drink = LunchBagContents.potion(stored);
            if (full && !drink) continue;
            return LunchBagEating.begin(player, hand, bag, drink)
                    ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.FAIL;
        }
        return InteractionResult.FAIL;
    }

    // 指向方块时 CE 不会调 use 只调 useOnBlock 行为一致
    // 方块本身可交互(如箱子)且玩家没潜行时 CE 在这之前就 return 了 不会误吃
    @Override
    public InteractionResult useOnBlock(UseOnContext context) {
        var state = context.getLevel().storageWorld().getBlockStateAtIfLoaded(context.getClickedPos());
        if (state != null && state.behavior().getFirst(com.dirges.kaleidoscope.cookery.furnishing.FruitBasketBehavior.class) != null)
            return InteractionResult.PASS;
        return use(context.getLevel(), context.getPlayer(), context.getHand());
    }

    private static class Factory implements ItemBehaviorFactory<TransmutationLunchBagBehavior> {
        @Override
        public TransmutationLunchBagBehavior create(Pack pack, Path path, Key key, ConfigSection section) {
            return new TransmutationLunchBagBehavior();
        }
    }
}
