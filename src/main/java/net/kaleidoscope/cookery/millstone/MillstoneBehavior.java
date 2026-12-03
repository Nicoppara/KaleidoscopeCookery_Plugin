package net.kaleidoscope.cookery.millstone;

import net.kaleidoscope.cookery.message.CookeryMessages;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.FurnitureDefinition;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorFactory;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviorTemplate;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureController;
import net.momirealms.craftengine.core.util.Key;

public final class MillstoneBehavior extends FurnitureBehaviorTemplate {
    public static final Key TYPE = Key.of("kaleidoscopecookery:millstone");
    private final CookeryMessages messages;
    private final MillstoneTicker ticker;
    private final MillstoneAnimalClicks animalClicks;
    private final MillstoneAnimalPolicy animalPolicy;
    private final MillstoneRecipes recipes;

    private MillstoneBehavior(FurnitureDefinition definition, CookeryMessages messages, MillstoneTicker ticker,
                              MillstoneAnimalClicks animalClicks, MillstoneAnimalPolicy animalPolicy, MillstoneRecipes recipes) {
        super(definition);
        this.messages = messages;
        this.ticker = ticker;
        this.animalClicks = animalClicks;
        this.animalPolicy = animalPolicy;
        this.recipes = recipes;
    }

    public static FurnitureBehaviorFactory<MillstoneBehavior> factory(CookeryMessages messages, MillstoneTicker ticker,
                                                                      MillstoneAnimalClicks animalClicks, MillstoneAnimalPolicy animalPolicy, MillstoneRecipes recipes) {
        return (definition, config) -> new MillstoneBehavior(definition, messages, ticker, animalClicks, animalPolicy, recipes);
    }

    @Override
    public FurnitureController createController(Furniture furniture) {
        return new MillstoneController(furniture, messages, ticker, animalClicks, animalPolicy, recipes);
    }
}
