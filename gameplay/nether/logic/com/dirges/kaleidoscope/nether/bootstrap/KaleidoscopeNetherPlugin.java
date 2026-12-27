package com.dirges.kaleidoscope.nether.bootstrap;

import com.dirges.kaleidoscope.nether.platform.NetherPlatform;
import com.dirges.kaleidoscope.nether.gardening.SoulCropSickleListener;
import com.dirges.kaleidoscope.nether.gardening.NetherVineBehavior;
import com.dirges.kaleidoscope.nether.gardening.SoulCropBehavior;
import com.dirges.kaleidoscope.nether.consumption.NetherEffects;
import com.dirges.kaleidoscope.nether.equipment.BlazeHeartBehavior;
import com.dirges.kaleidoscope.nether.equipment.BootAnvilListener;
import com.dirges.kaleidoscope.nether.equipment.GhastPendantListener;
import com.dirges.kaleidoscope.nether.consumption.NetherFoodListener;
import com.dirges.kaleidoscope.nether.consumption.PoisonPotionListener;
import com.dirges.kaleidoscope.nether.equipment.StarDustListener;
import com.dirges.kaleidoscope.nether.equipment.BootUpgradeRecipes;
import com.dirges.kaleidoscope.nether.equipment.StarDustRecipes;
import com.dirges.kaleidoscope.runtime.block.GuardedBlockItemBehavior;
import com.dirges.kaleidoscope.runtime.combat.ArmorDamageHooks;
import com.dirges.kaleidoscope.runtime.compat.ItemComponentAccess;
import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.item.WalkingEnchantmentEffects;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.recipe.ConditionalRecipeRegistrar;
import com.dirges.kaleidoscope.runtime.world.SourceFeatureDecoration;
import com.dirges.kaleidoscope.runtime.world.SourceFeatureDecoration.Profile;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.behavior.ItemBehaviors;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.core.item.recipe.predicate.DataComponentPredicate;
import net.momirealms.craftengine.core.item.recipe.predicate.DataComponentPredicates;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class KaleidoscopeNetherPlugin extends AddonPlugin {
    public KaleidoscopeNetherPlugin(net.kaleidoscope.lib.api.ModuleContext context) { super(context,"KaleidoscopeNetherPlugin"); }

    private NetherPlatform platform;
    private StarDustRecipes stars;
    private BootUpgradeRecipes bootUpgrades;
    private NetherFoodListener foods;
    private PoisonPotionListener potions;
    private NetherEffects effects;
    private final ThreadLocal<ArrayDeque<Boolean>> blowgunScopes = new ThreadLocal<>();

    @Override
    public String namespace() {
        return "kaleidoscope_nether";
    }

    @Override
    public String commandName() {
        return "ksn";
    }

    @Override
    public NetherEffects effects() {
        return this.effects;
    }

    public StarDustRecipes stars() {
        return this.stars;
    }


    @Override
    public void reloadConfig() {
        super.reloadConfig();
        if (effects != null) effects.reloadWarped(this);
        if (this.foods != null) {
            this.foods.reload();
        }
    }

    private AutoCloseable blowgunScope(Object rawStack) {
        ArrayDeque<Boolean> values = this.blowgunScopes.get();
        if (values == null) {
            values = new ArrayDeque<>();
            this.blowgunScopes.set(values);
        }
        boolean isBlowgun = Items.id(net.momirealms.craftengine.bukkit.util.ItemStackUtils.asCraftMirror(rawStack))
                .equals("kaleidoscope_nether:blowgun");
        values.push(isBlowgun);
        return () -> {
            ArrayDeque<Boolean> active = this.blowgunScopes.get();
            if (active != null && !active.isEmpty()) {
                active.pop();
                if (active.isEmpty()) {
                    this.blowgunScopes.remove();
                }
            }
        };
    }

    private Float blowgunPower(int ticks) {
        ArrayDeque<Boolean> active = this.blowgunScopes.get();
        return active != null && !active.isEmpty() && active.peek() ? Math.max(0, Math.min(ticks, 5)) / 5f : null;
    }

    private DataComponentPredicate createBasePotionPredicate(Key targetKey) {
        var nativePredicate = context().craftEngine().basePotionPredicate(targetKey.asString());
        if (nativePredicate.isPresent()) return (DataComponentPredicate) nativePredicate.get();
        return new DataComponentPredicate() {
            @Override
            public boolean test(Item item) {
                Object value = item.getComponentAsJava(DataComponentKeys.POTION_CONTENTS);
                if (value instanceof String text) {
                    return Key.of(text).equals(targetKey);
                }
                if (value instanceof Map<?, ?> map && map.get("potion") instanceof String text) {
                    return Key.of(text).equals(targetKey);
                }
                if (item.platformItem() instanceof ItemStack stack) {
                    Key id = ItemComponentAccess.potionId(stack);
                    return id != null && id.equals(targetKey);
                }
                return false;
            }

            @Override
            public void apply(Item item) {
                item.setJavaComponent(DataComponentKeys.POTION_CONTENTS, Map.of("potion", targetKey.asString()));
            }
        };
    }

    @Override
    public void onEnable() {
        super.onEnable();
        manage(new com.dirges.kaleidoscope.runtime.item.FoodTooltips(this, effectProfiles(), java.util.Set.of(
                "kaleidoscope_nether:nether_caterpillar")));
        com.dirges.kaleidoscope.runtime.util.ConsumptionGuards.register(namespace(),getName());
        var equipment = com.dirges.kaleidoscope.runtime.recipe.LootEquipment.acquire(this);
        context().own(() -> com.dirges.kaleidoscope.runtime.recipe.LootEquipment.release(this));
        com.dirges.kaleidoscope.runtime.recipe.LootRuleFactory.register(namespace(), this::isEnabled, equipment);
        if (!isEnabled()) return;
        this.platform = NetherPlatform.load();
        registerWorldContent();
        registerCombatAndEffects();
        registerRecipesAndFoods();
    }

    private void registerWorldContent() {
        SourceFeatureDecoration plantDecoration = manage(new SourceFeatureDecoration(getClass().getClassLoader(), List.of(
                new Profile("kaleidoscope_nether:poisonous_fruit", "UNDERGROUND_DECORATION", 0),
                new Profile("kaleidoscope_nether:twisting_cave_vines", "VEGETAL_DECORATION", 0),
                new Profile("kaleidoscope_nether:weeping_cave_vines", "VEGETAL_DECORATION", 1)
        )));
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, plantDecoration);

        for (NetherVineBehavior.Profile profile : List.of(NetherVineBehavior.TWISTING, NetherVineBehavior.WEEPING)) {
            for (String id : List.of(profile.head(), profile.body())) {
                BlockBehaviors.register(Key.of(id), (block, section) -> new NetherVineBehavior(block, id.equals(profile.head()), profile));
                registerBlockShape(id,
                        state -> profile == NetherVineBehavior.TWISTING ? new double[][]{{4, 0, 4, 12, 16, 12}} : new double[][]{{0, 0, 0, 16, 16, 16}},
                        false);
            }
            ItemBehaviors.register(Key.of(profile.head()), (pack, path, id, section) ->
                    new GuardedBlockItemBehavior(Key.of(profile.fruit()), Key.of(profile.head())));
        }


        for (String id : List.of(SoulCropBehavior.POISON, SoulCropBehavior.PEPPER)) {
            BlockBehaviors.register(Key.of(id), (block, config) -> new SoulCropBehavior(block, config, this));
            registerBlockShape(id,
                    state -> new double[][]{{0, 0, 0, 16, (state.get(state.<Integer>getProperty("age")) + 1) * 2, 16}},
                    false);
        }
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, new SoulCropSickleListener());
    }

    private void registerCombatAndEffects() {
        this.effects = manage(new NetherEffects(this, this.platform));
        DataComponentPredicates.register(Key.of("kaleidoscope_nether:base_potion"),
                section -> createBasePotionPredicate(section.getNonNullIdentifier("potion")));

        WalkingEnchantmentEffects walker = manage(new WalkingEnchantmentEffects(
                this, new NamespacedKey("kaleidoscope_nether", "lava_walker"), WalkingEnchantmentEffects.Mode.LAVA));
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, walker);

        manage(this.blowgunScopes::remove);
        manage(this.platform.installBlowgunHooks(this::blowgunScope, this::blowgunPower));

        this.potions = manage(new PoisonPotionListener(this, this.platform));
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, this.potions);
        this.potions.start();

        BlazeHeartBehavior heart = manage(new BlazeHeartBehavior(this.platform));
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, heart);
        ItemBehaviors.register(Key.of(BlazeHeartBehavior.ID), (pack, path, id, section) -> heart);
        NetherPlatform.ActiveHook heartHooks = manage(this.platform.installBlazeHeartHooks(
                heart::tick, heart::hit, heart::skipEntityHit, heart::hasActiveProjectiles));
        heart.onActiveChanged(heartHooks::syncActive);

        GhastPendantListener pendant = manage(new GhastPendantListener(this));
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, pendant);
        pendant.start();

        // Crimson armor reduction registered at priority 10 (ahead of End Void armor bypass at priority 20).
        ArmorDamageHooks.instance().register(this, ArmorDamageHooks.Stage.ARMOR, 10, this.effects::armor);
        ArmorDamageHooks.instance().setActive(this, ArmorDamageHooks.Stage.ARMOR, false);
        NetherPlatform.ActiveHook speedHook = manage(this.platform.installSpeedHook(this.effects::nativeSpeed, this.effects::speedNeeded));
        this.effects.onSpeedUsersChanged(speedHook::syncActive);
        this.effects.start();
        context().registerCustomEffects(effects.supportedIds(),effects);
    }

    private void registerRecipesAndFoods() {
        // Soul pepper burn merged into unified ConsumptionService (eliminates SoulPepperHook ByteBuddy transformer).
        registerNativeConsumption( (actor, food) -> {
            if (Items.id(food).equals(SoulCropBehavior.PEPPER)
                    && Bukkit.isOwnedByCurrentRegion(actor)
                    && actor.isValid()
                    && !actor.isDead()) {
                actor.damage(4.0, DamageSource.builder(DamageType.MAGIC).build());
            }

            if (this.potions != null) this.potions.consumed(actor, food);
            effectProfiles().apply(actor,Items.id(food),1,effects);
            if (this.foods != null) this.foods.committed(actor, food);
        });

        this.stars = new StarDustRecipes(this);
        registerManagedParser(this.stars);
        ConditionalRecipeRegistrar conditionalCrafting = manage(
                new ConditionalRecipeRegistrar(Key.of("kaleidoscope_nether:conditional_crafting"), "nether conditional crafting"));
        registerManagedParser(conditionalCrafting);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, conditionalCrafting);

        this.bootUpgrades = new BootUpgradeRecipes();
        registerManagedParser(this.bootUpgrades);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, new BootAnvilListener(this.bootUpgrades));
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, new StarDustListener(this));


        this.foods = new NetherFoodListener(this, this.platform);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, this.foods);
        ItemBehaviors.register(Key.of("kaleidoscope_nether:everlasting_food"), (pack, path, item, section) -> this.foods);
    }
    @Override protected String recipeCategoryTitle() { return "下界配方"; }
    @Override protected org.bukkit.Material recipeIconMaterial() { return org.bukkit.Material.NETHERRACK; }
}
