package com.dirges.kaleidoscope.grilling.skewers;

import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;
import java.util.*;

/** Ordered rules run on the caller's Folia region and must be safe for concurrent regions. */
public final class SkewerCompatApi {
    public enum Decision { PASS, ALLOW, DENY }
    @FunctionalInterface public interface IngredientRule { Decision test(ItemStack stack, @Nullable LivingEntity eater); }
    @FunctionalInterface public interface CookingRule { ItemStack cook(ItemStack raw); }
    public static final Key SKEWERABLE_INGREDIENTS = Key.of("kaleidoscope_grilling:skewerable_ingredients");
    public static final Key UNSKEWERABLE_INGREDIENTS = Key.of("kaleidoscope_grilling:unskewerable_ingredients");
    public static final Key RAW_SKEWERS = Key.of("kaleidoscope_grilling:raw_skewers");
    public static final Key GRILLED_SKEWERS = Key.of("kaleidoscope_grilling:grilled_skewers");
    private static final Map<Key, IngredientRule> INGREDIENT_RULES = new LinkedHashMap<>();
    private static final Map<Key, CookingRule> COOKING_RULES = new LinkedHashMap<>();
    private static volatile List<IngredientRule> ingredientRules = List.of();
    private static volatile List<CookingRule> cookingRules = List.of();
    private static volatile long cookingGeneration;
    private SkewerCompatApi() { }

    public static synchronized void registerIngredientRule(Key id, IngredientRule rule) {
        putOnce(INGREDIENT_RULES, id, rule);
        ingredientRules = List.copyOf(INGREDIENT_RULES.values());
    }
    /** Remove a provider rule during plugin disable; returns false when the provider was already gone. */
    public static synchronized boolean unregisterIngredientRule(Key id) {
        Objects.requireNonNull(id, "id");
        boolean removed=INGREDIENT_RULES.remove(id)!=null;
        if(removed) ingredientRules=List.copyOf(INGREDIENT_RULES.values());
        return removed;
    }

    public static synchronized void registerCookingRule(Key id, CookingRule rule) {
        putOnce(COOKING_RULES, id, rule);
        cookingRules = List.copyOf(COOKING_RULES.values());
        cookingGeneration++;
    }
    /** Remove a provider cooking rule and invalidate cached grill models. */
    public static synchronized boolean unregisterCookingRule(Key id) {
        Objects.requireNonNull(id, "id");
        boolean removed=COOKING_RULES.remove(id)!=null;
        if(removed){cookingRules=List.copyOf(COOKING_RULES.values());cookingGeneration++;}
        return removed;
    }

    public static boolean canSkewer(ItemStack stack, @Nullable LivingEntity eater) {
        return ingredientDecision(stack, eater) == Decision.ALLOW;
    }

    /** PASS leaves room for the server's existing extra-ingredient configuration. Rules receive a copy. */
    public static Decision ingredientDecision(ItemStack stack, @Nullable LivingEntity eater) {
        if (stack == null || stack.isEmpty()) return Decision.DENY;
        if (eater != null && !Bukkit.isOwnedByCurrentRegion(eater)) throw new IllegalStateException("Skewer rules require the eater's Folia region");
        var item = ItemStackUtils.wrap(stack);
        if (item.hasPluginTag(UNSKEWERABLE_INGREDIENTS)) return Decision.DENY;
        List<IngredientRule> rules = ingredientRules;
        if (!rules.isEmpty()) {
            ItemStack snapshot = stack.clone();
            for (IngredientRule rule : rules) {
                Decision decision = rule.test(snapshot, eater);
                if (decision != Decision.PASS) return decision == Decision.ALLOW ? Decision.ALLOW : Decision.DENY;
            }
        }
        return item.hasPluginTag(SKEWERABLE_INGREDIENTS) || SkewerFoodComponents.edible(stack) ? Decision.ALLOW : Decision.PASS;
    }

    /** First nonempty whole-skewer result wins; neither input nor the provider's template is modified. */
    public static ItemStack customCookedResult(ItemStack raw) {
        List<CookingRule> rules = cookingRules;
        if (raw == null || raw.isEmpty() || rules.isEmpty()) return ItemStack.empty();
        ItemStack snapshot = raw.clone();
        for (CookingRule rule : rules) {
            ItemStack result = rule.cook(snapshot);
            if (result != null && !result.isEmpty()) return result.clone();
        }
        return ItemStack.empty();
    }

    public static long cookingGeneration() { return cookingGeneration; }

    private static <T> void putOnce(Map<Key, T> rules, Key id, T rule) {
        Objects.requireNonNull(id, "id"); Objects.requireNonNull(rule, "rule");
        if (rules.putIfAbsent(id, rule) != null) throw new IllegalArgumentException("Duplicate skewer compatibility handler: " + id);
    }
}
