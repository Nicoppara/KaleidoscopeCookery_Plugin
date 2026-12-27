package com.dirges.kaleidoscope.runtime.block.entity.render;

import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureController;
import net.momirealms.craftengine.core.entity.furniture.tick.FurnitureTicker;

/** CE 26.12 dispatches tick() directly. Earlier releases pass both objects to the same owner. */
@FunctionalInterface
public interface CompatibleFurnitureTicker<T extends FurnitureController> extends FurnitureTicker<T> {
    void tick();

    @Override
    default void tick(Furniture furniture, T controller) {
        tick();
    }
}
