package com.dirges.kaleidoscope.cookery.bootstrap;

import com.dirges.kaleidoscope.cookery.ingredients.EntityPropertiesCondition;
import com.dirges.kaleidoscope.cookery.dining.ReturnCarrierFunction;
import com.dirges.kaleidoscope.cookery.ingredients.WearingCondition;
import net.momirealms.craftengine.core.plugin.context.CommonConditionType;
import net.momirealms.craftengine.core.util.Key;

// 条件注册 供战利品
public final class Conditions {
    private static final Key WEARING_ID = Key.of("kaleidoscopecookery:wearing");
    private static final Key ENTITY_PROPERTIES_ID = Key.of("kaleidoscopecookery:entity_properties");
    private static final Key RETURN_CARRIER_ID = Key.of("kaleidoscopecookery:return_carrier");

    private static volatile CommonConditionType<?> wearing;
    private static volatile CommonConditionType<?> canEatDish;
    private static volatile CommonConditionType<?> entityProperties;
    private static volatile Object returnCarrier;

    private Conditions() {}

    public static void register() {
        if (canEatDish == null) {
            canEatDish = RegistryUtils.registerCondition(Key.of("kaleidoscopecookery:can_eat_dish"),
                    section -> new com.dirges.kaleidoscope.cookery.dining.DishAccessCondition());
        }
        if (wearing == null) {
            wearing = RegistryUtils.registerCondition(WEARING_ID, WearingCondition.factory());
        }
        if (entityProperties == null) {
            entityProperties = RegistryUtils.registerCondition(ENTITY_PROPERTIES_ID, EntityPropertiesCondition.factory());
        }
        if (returnCarrier == null) {
            RegistryUtils.registerFunction(Key.of("kaleidoscopecookery:dish_bite_effects"),
                    com.dirges.kaleidoscope.cookery.dining.DishBiteFunction.factory());
            returnCarrier = RegistryUtils.registerFunction(RETURN_CARRIER_ID, ReturnCarrierFunction.factory());
        }
    }
}
