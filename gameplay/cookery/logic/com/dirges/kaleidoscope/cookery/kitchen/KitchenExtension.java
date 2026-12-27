package com.dirges.kaleidoscope.cookery.kitchen;

import com.dirges.kaleidoscope.cookery.stations.ChoppingBoardController;
import com.dirges.kaleidoscope.cookery.stations.PotController;
import com.dirges.kaleidoscope.cookery.stations.cut.ChoppingBoardRecipe;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStage;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.World;

/**
 * Optional kitchen integration. The kitchen owns the controller, inventory and recipe commits.
 * Returning null from an interaction leaves the normal kitchen action in charge.
 */
public abstract class KitchenExtension implements AutoCloseable {
    public enum Mutation { ADD, TAKE, LOAD }

    private static final KitchenExtension NONE = new KitchenExtension() {};
    private static final AtomicReference<KitchenExtension> REGISTERED = new AtomicReference<>(NONE);

    public static KitchenExtension active() {
        KitchenExtension current = REGISTERED.get();
        return current.enabled() ? current : NONE;
    }

    public final void register() {
        if (!REGISTERED.compareAndSet(NONE, this) && REGISTERED.get() != this) {
            throw new IllegalStateException("A kitchen extension is already active");
        }
    }

    @Override public final void close() { REGISTERED.compareAndSet(this, NONE); }
    protected boolean enabled() { return true; }

    public BlockEntityController wrap(BlockEntityController controller) { return controller; }
    public boolean guarded(BlockEntityController controller, Mutation mutation) { return false; }
    /** Only the copy prepared for drops can be changed. */
    public void beforeDrop(BlockEntityController controller, List<Item> drops) {}
    public void oilAdded(PotController pot, Item oil) {}
    public void reset(PotController pot) {}
    public Item prepared(BlockEntityController controller, Item dish) { return dish; }
    public Item serve(BlockEntityController controller, Item portion) { return portion; }
    public InteractionResult ingredientUse(BlockEntityController controller, Player user, InteractionHand hand,
                                           Item held, boolean heat) { return null; }
    public InteractionResult recipeUse(BlockEntityController controller, Player user, InteractionHand hand,
                                      Item held, boolean heat, Key blank, Key written) { return null; }
    public Key ingredient(Key id) { return id; }
    public List<Key> ingredients(List<Key> ids) { return ids; }
    /** Optional CE loading stage that publishes this extension's rules before kitchen recipes load. */
    public LoadingStage choppingStage() { return null; }
    public ChoppingBoardRecipe choppingRecipe(ChoppingBoardRecipe recipe) { return recipe; }
    public Key choppingSound(World world, Vec3d center, Key sound) { return sound; }
    /** The returned action runs only when the board has committed the final cut. */
    public Runnable captureChop(ChoppingBoardController board) { return null; }
}
