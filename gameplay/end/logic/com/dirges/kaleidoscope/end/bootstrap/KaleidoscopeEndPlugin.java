package com.dirges.kaleidoscope.end.bootstrap;

import com.dirges.kaleidoscope.end.platform.EndPlatform;
import com.dirges.kaleidoscope.end.excavation.ArchaeologyAcquisition;
import com.dirges.kaleidoscope.end.excavation.BrushableBlockBehavior;
import com.dirges.kaleidoscope.end.excavation.ArchaeologyTreasure;
import com.dirges.kaleidoscope.end.gardening.ChorusFlowerHarvest;
import com.dirges.kaleidoscope.end.excavation.DragonEggShellBehavior;
import com.dirges.kaleidoscope.end.excavation.DragonEggShellEvents;
import com.dirges.kaleidoscope.end.gardening.DreamBerryBehavior;
import com.dirges.kaleidoscope.end.gardening.EnderMintBehavior;
import com.dirges.kaleidoscope.end.gardening.EnderMintSickleListener;
import com.dirges.kaleidoscope.end.consumption.EndEffects;
import com.dirges.kaleidoscope.end.consumption.VoidCombatSettings;
import com.dirges.kaleidoscope.end.gardening.EndermiteBreeding;
import com.dirges.kaleidoscope.end.supplies.DragonBreathBucketBehavior;
import com.dirges.kaleidoscope.end.supplies.DragonDustBehavior;
import com.dirges.kaleidoscope.end.supplies.DragonToothSickleAnvilListener;
import com.dirges.kaleidoscope.end.supplies.VoidEnchantmentEffects;
import com.dirges.kaleidoscope.end.supplies.VoidLunchBagBehavior;
import com.dirges.kaleidoscope.end.supplies.VoidBagStorage;
import com.dirges.kaleidoscope.end.supplies.VoidLunchBagEating;
import com.dirges.kaleidoscope.end.supplies.VoidLunchBagListener;
import com.dirges.kaleidoscope.runtime.block.GuardedBlockItemBehavior;
import com.dirges.kaleidoscope.runtime.item.WalkingEnchantmentEffects;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import com.dirges.kaleidoscope.runtime.world.SourceFeatureDecoration;
import com.dirges.kaleidoscope.runtime.world.SourceFeatureDecoration.Profile;
import com.dirges.kaleidoscope.runtime.world.TreasureTargetRegistry;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.behavior.ItemBehaviors;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.NamespacedKey;

import java.util.List;
import java.util.Set;

public final class KaleidoscopeEndPlugin extends AddonPlugin {
    public KaleidoscopeEndPlugin(net.kaleidoscope.lib.api.ModuleContext context) { super(context,"KaleidoscopeEndPlugin"); }

    private EndPlatform platform;
    private EndEffects effects;
    private EndPlatform.ArchaeologyBrushHook archaeology;

    @Override
    public String namespace() {
        return "kaleidoscope_end";
    }

    @Override
    public String commandName() {
        return "kse";
    }

    @Override
    public EndEffects effects() {
        return this.effects;
    }

    public EndPlatform platform() {
        return this.platform;
    }


    @Override
    public void onEnable() {
        super.onEnable();
        manage(new com.dirges.kaleidoscope.runtime.item.FoodTooltips(this, effectProfiles(), java.util.Set.of()));
        com.dirges.kaleidoscope.runtime.util.ConsumptionGuards.register(namespace(),getName());
        var equipment = com.dirges.kaleidoscope.runtime.recipe.LootEquipment.acquire(this);
        context().own(() -> com.dirges.kaleidoscope.runtime.recipe.LootEquipment.release(this));
        com.dirges.kaleidoscope.runtime.recipe.LootRuleFactory.register(namespace(), this::isEnabled, equipment);
        if (!isEnabled()) return;
        this.platform = EndPlatform.load();
        registerFoodsAndWorld();
        registerArchaeologyAndBlocks();
        registerCombatAndEffects();
        registerNativeConsumption((actor,food)->effectProfiles().apply(actor,com.dirges.kaleidoscope.runtime.util.Items.id(food),1,effects));
    }

    private void registerFoodsAndWorld() {

        SourceFeatureDecoration plantDecoration = manage(new SourceFeatureDecoration(getClass().getClassLoader(), List.of(
                new Profile("kaleidoscope_end:suspicious_end_stone_buried", "UNDERGROUND_ORES", 0),
                new Profile("kaleidoscope_end:suspicious_end_stone_large", "UNDERGROUND_ORES", 1),
                new Profile("kaleidoscope_end:suspicious_end_stone_small", "UNDERGROUND_ORES", 2),
                new Profile("kaleidoscope_end:dream_berry", "UNDERGROUND_DECORATION", 0),
                new Profile("kaleidoscope_end:ender_mint", "VEGETAL_DECORATION", 0)
        )));
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, plantDecoration);

        EndermiteBreeding endermites = manage(new EndermiteBreeding(this, this.platform));
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, endermites);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, new ChorusFlowerHarvest());
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, new EnderMintSickleListener());
    }

    private void registerArchaeologyAndBlocks() {
        BrushableBlockBehavior.registerEnchantLoot();
        BlockBehaviors.register(Key.of(BrushableBlockBehavior.TYPE),
                (block, section) -> new BrushableBlockBehavior(block, section, this, this.platform));
        for (String name : List.of("suspicious_end_stone", "suspicious_purpur_block", "suspicious_dragon_egg")) {
            Key id = Key.of("kaleidoscope_end:" + name);
            ItemBehaviors.register(id, (pack, path, item, section) -> new GuardedBlockItemBehavior(item, id) {
                @Override
                protected ImmutableBlockState updateBlockStateProperties(ImmutableBlockState state, Item stack) {
                    return state;
                }
            });
        }
        registerBlockShape("kaleidoscope_end:suspicious_dragon_egg",
                state -> new double[][]{{1, 0, 1, 15, 16, 15}}, true);

        this.archaeology = manage(this.platform.installArchaeologyHook(this));
        TreasureTargetRegistry.instance().register(this,
                (world, chunk) -> this.archaeology != null ? ArchaeologyTreasure.scan(world, chunk) : List.of());
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, new ArchaeologyAcquisition(this));

        DragonBreathBucketBehavior breathBucket = manage(new DragonBreathBucketBehavior(
                () -> getConfig().getBoolean("disable-bucket-placement.dragon_breath_bucket", false)));
        ItemBehaviors.register(Key.of(DragonBreathBucketBehavior.ID), (pack, path, id, config) -> breathBucket);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, breathBucket);
        manage(this.platform.installDragonBreathBucketHook(breathBucket::collect));

        for (String id : List.of(DreamBerryBehavior.HEAD, DreamBerryBehavior.BODY)) {
            BlockBehaviors.register(Key.of(id), (block, section) -> new DreamBerryBehavior(block, id.equals(DreamBerryBehavior.HEAD)));
            registerBlockShape(id, state -> new double[][]{{1, 0, 1, 15, 16, 15}}, false);
        }
        ItemBehaviors.register(Key.of(DreamBerryBehavior.FRUIT),
                (pack, path, id, section) -> new GuardedBlockItemBehavior(id, Key.of(DreamBerryBehavior.HEAD)));

        DragonDustBehavior dragonDust = new DragonDustBehavior(this, this.platform);
        ItemBehaviors.register(Key.of(DragonDustBehavior.ID), (pack, path, id, config) -> dragonDust);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, dragonDust);

        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, new DragonToothSickleAnvilListener());
        manage(this.platform.installDragonToothSickleEnchanting(this));

        VoidLunchBagEating voidLunchBagEating = new VoidLunchBagEating(this, this.platform);
        VoidLunchBagBehavior voidLunchBagBehavior = new VoidLunchBagBehavior(voidLunchBagEating);
        ItemBehaviors.register(VoidBagStorage.ID_KEY, (pack, path, id, config) -> voidLunchBagBehavior);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, new VoidLunchBagListener(this.platform, voidLunchBagEating));

        BlockBehaviors.register(Key.of(EnderMintBehavior.ID), EnderMintBehavior::new);
        registerBlockShape(EnderMintBehavior.ID,
                state -> new double[][]{{0, 0, 0, 16, (state.get(state.<Integer>getProperty("age")) + 1) * 2, 16}}, false);
        BlockBehaviors.register(Key.of(DragonEggShellBehavior.ID),
                (block, config) -> new DragonEggShellBehavior(block, this, this.platform));
        registerBlockShape(DragonEggShellBehavior.ID, state -> new double[][]{{1, 0, 1, 15, 11, 15}}, true);
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, new DragonEggShellEvents());
    }

    private void registerCombatAndEffects() {
        VoidCombatSettings combat = new VoidCombatSettings();
        registerManagedParser(combat);
        this.effects = manage(new EndEffects(this, this.platform, combat));
        VoidEnchantmentEffects enchantments = manage(new VoidEnchantmentEffects(this, combat));
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, enchantments);

        WalkingEnchantmentEffects walker = manage(new WalkingEnchantmentEffects(
                this, new NamespacedKey("kaleidoscope_end", "void_walker"), WalkingEnchantmentEffects.Mode.VOID));
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, walker);

        manage(this.platform.installConchHook());

        EndPlatform.ActiveHook dreamHooks = manage(this.platform.installDreamHooks(
                this.effects, this.effects.dreamPlayers(), this.effects::dreamNeeded));
        this.effects.onDreamUsersChanged(dreamHooks::syncActive);
        this.effects.start();
        context().registerCustomEffects(effects.supportedIds(),effects);
    }
    @Override protected String recipeCategoryTitle() { return "末地配方"; }
    @Override protected org.bukkit.Material recipeIconMaterial() { return org.bukkit.Material.END_STONE; }
}
