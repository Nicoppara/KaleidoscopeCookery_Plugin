package com.dirges.kaleidoscope.cookery.cooking;

import net.momirealms.craftengine.core.util.Key;

import java.util.Collection;


// 蒸笼/烤架等的可放入食材白名单 只有登记过的食材才允许放入该厨具
@SuppressWarnings("unused")
public final class ApplianceFoodRegistry {
    private static final ApplianceFoodRegistry INSTANCE = new ApplianceFoodRegistry();
    private ApplianceFoodRegistry() {
    }

    public static ApplianceFoodRegistry instance() {
        return INSTANCE;
    }

    public void register(ApplianceType type, Key key) {
        FoodRecipeRegistry.instance().registerAllowed(type, key);
    }

    public void register(ApplianceType type, String key) {
        register(type, Key.of(key));
    }

    /**
     * Registers many ingredients in one atomic update. Prefer this over repeated {@link #register} calls when a
     * plugin reconciles a large allow-list: each single call copies the recipe state.
     *
     * @param type the appliance
     * @param keys the ingredient item ids; null entries are skipped
     */
    public void registerAll(ApplianceType type, Collection<Key> keys) {
        FoodRecipeRegistry.instance().registerAllowedAll(type, keys);
    }

    // 白名单从各配方 perfect 反推 调味品与等效替身反推不到 但都必须能下锅
    public boolean isAllowed(ApplianceType type, Key key) {
        return FoodRecipeRegistry.instance().isAllowed(type, key);
    }

    public boolean isAllowed(ApplianceType type, String key) {
        return isAllowed(type, Key.of(key));
    }

    // UI 删除精准配方时同步摘掉白名单 否则原料要等到下次配置重载才禁得掉
    public void unregister(ApplianceType type, Key key) {
        FoodRecipeRegistry.instance().unregisterAllowed(type, key);
    }

    /**
     * Removes many ingredients in one atomic update.
     *
     * @param type the appliance
     * @param keys the ingredient item ids; null entries are skipped
     */
    public void unregisterAll(ApplianceType type, Collection<Key> keys) {
        FoodRecipeRegistry.instance().unregisterAllowedAll(type, keys);
    }

    public void clear(ApplianceType type) {
        FoodRecipeRegistry.instance().clearAllowed(type);
    }
}
