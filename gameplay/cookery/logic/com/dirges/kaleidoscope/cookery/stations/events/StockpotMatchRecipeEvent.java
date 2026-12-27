package com.dirges.kaleidoscope.cookery.stations.events;

import com.dirges.kaleidoscope.cookery.cooking.FlexFoodRecipe;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Location;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Fired while a stockpot resolves the recipe for its current ingredients.
 *
 * <p>{@link Pre} runs before the built-in registry lookup and {@link Post} after it. A listener may set an
 * {@link #output()} recipe to replace the result KC would use; leaving it null keeps the built-in behaviour.
 * In {@link Post} a null {@link Post#rawOutput()} means the registry matched nothing, so a bridge for another
 * cooking plugin can look for a recipe there without taking priority over KC's own recipes.
 *
 * <p>The event runs on the stockpot's owning region thread and is fired whenever the pot starts cooking,
 * including after a content reload. Keep the listener cheap.
 */
public abstract class StockpotMatchRecipeEvent extends Event {
    private final Location location;
    private final List<Key> ingredients;
    private final Key soupBase;
    private @Nullable FlexFoodRecipe output;
    private int portions = 1;

    protected StockpotMatchRecipeEvent(Location location, List<Key> ingredients, Key soupBase) {
        this.location = location;
        this.ingredients = List.copyOf(ingredients);
        this.soupBase = soupBase;
    }

    /**
     * @return the stockpot block
     */
    public Location location() {
        return this.location;
    }

    /**
     * @return the ingredient item ids currently in the pot, in insertion order
     */
    public List<Key> ingredients() {
        return this.ingredients;
    }

    /**
     * @return the id of the soup base placed in the pot
     */
    public Key soupBase() {
        return this.soupBase;
    }

    /**
     * @return the recipe a listener supplied, or null to keep KC's own match
     */
    @Nullable
    public FlexFoodRecipe output() {
        return this.output;
    }

    /**
     * @return how many servings the supplied recipe produces, at least 1
     */
    public int portions() {
        return this.portions;
    }

    /**
     * Replaces the KC result with a recipe from the listener.
     *
     * @param output the recipe to use, or null to keep KC's own match
     */
    public void setOutput(@Nullable FlexFoodRecipe output) {
        setOutput(output, 1);
    }

    /**
     * Replaces the KC result with a recipe from the listener.
     *
     * @param output the recipe to use, or null to keep KC's own match
     * @param portions servings to produce, at least 1
     */
    public void setOutput(@Nullable FlexFoodRecipe output, int portions) {
        if (output == null) {
            this.output = null;
            this.portions = 1;
            return;
        }
        if (portions < 1) {
            throw new IllegalArgumentException("portions must be at least 1");
        }
        this.output = output;
        this.portions = portions;
    }

    /**
     * Fired before the stockpot looks up KC's own recipes.
     */
    public static class Pre extends StockpotMatchRecipeEvent {
        private static final HandlerList HANDLER_LIST = new HandlerList();

        public Pre(Location location, List<Key> ingredients, Key soupBase) {
            super(location, ingredients, soupBase);
        }

        @Override
        public HandlerList getHandlers() {
            return HANDLER_LIST;
        }

        public static HandlerList getHandlerList() {
            return HANDLER_LIST;
        }
    }

    /**
     * Fired after the stockpot looked up KC's own recipes.
     */
    public static class Post extends StockpotMatchRecipeEvent {
        private static final HandlerList HANDLER_LIST = new HandlerList();
        private final @Nullable Key rawOutput;

        public Post(Location location, List<Key> ingredients, Key soupBase, @Nullable Key rawOutput) {
            super(location, ingredients, soupBase);
            this.rawOutput = rawOutput;
        }

        /**
         * @return the recipe id KC matched, or null when KC matched nothing
         */
        @Nullable
        public Key rawOutput() {
            return this.rawOutput;
        }

        @Override
        public HandlerList getHandlers() {
            return HANDLER_LIST;
        }

        public static HandlerList getHandlerList() {
            return HANDLER_LIST;
        }
    }
}
