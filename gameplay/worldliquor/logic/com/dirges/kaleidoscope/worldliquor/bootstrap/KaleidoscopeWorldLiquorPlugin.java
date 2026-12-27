package com.dirges.kaleidoscope.worldliquor.bootstrap;

import com.dirges.kaleidoscope.tavern.drinking.TavernEffects;
import com.dirges.kaleidoscope.tavern.mixology.DrinkTooltipText;
import com.dirges.kaleidoscope.tavern.bootstrap.KaleidoscopeTavernPlugin;
import com.dirges.kaleidoscope.worldliquor.freezer.FreezerBehavior;
import com.dirges.kaleidoscope.worldliquor.freezer.FreezerEvents;
import com.dirges.kaleidoscope.worldliquor.freezer.FreezerNative;
import com.dirges.kaleidoscope.worldliquor.freezer.FreezerController;
import com.dirges.kaleidoscope.worldliquor.brewing.BarrelCommand;
import com.dirges.kaleidoscope.worldliquor.consumption.Beheading;
import com.dirges.kaleidoscope.worldliquor.consumption.WorldLiquorEffectManager;
import com.dirges.kaleidoscope.worldliquor.brewing.BrewAccelerator;
import com.dirges.kaleidoscope.worldliquor.rewards.LuckLoot;
import com.dirges.kaleidoscope.worldliquor.freezer.FreezerRecipes;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.stream.Stream;
import com.dirges.kaleidoscope.runtime.util.ConsumptionGuards;
import com.dirges.kaleidoscope.runtime.plugin.AddonPlugin;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.WorldEvents;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;

/**
 * Standalone CraftEngine addon plugin for Kaleidoscope World Liquor.
 * Depends on {@link KaleidoscopeTavernPlugin} via public extension APIs without shadowing Tavern files.
 */
public final class KaleidoscopeWorldLiquorPlugin extends AddonPlugin {
    public KaleidoscopeWorldLiquorPlugin(net.kaleidoscope.lib.api.ModuleContext context) { super(context,"KaleidoscopeWorldLiquorPlugin"); }

    public static final int COLOR_BROWN = 0x835432;
    public static final int COLOR_ORANGE = 0xF9801D;
    public static final int COLOR_LIGHT_BLUE = 0x3AB3DA;
    public static final int COLOR_PINK = 0xF38BAA;

    private static final Set<String> TWILIGHT_FOODS = Set.of(
            "kaleidoscope_twilight:liangshan_ice_cone",
            "kaleidoscope_twilight:kita_stuffed_crisp",
            "kaleidoscope_twilight:pochi_pudding",
            "kaleidoscope_twilight:magic_crispy_corner");

    private KaleidoscopeTavernPlugin tavern;
    private WorldLiquorEffectManager effects;
    private BrewAccelerator brewAccelerator;
    private final BarrelCommand barrel = new BarrelCommand(this);

    @Override protected boolean executeCommand(CommandSender sender, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("barrel")) {
            barrel.run(sender, Arrays.copyOfRange(args, 1, args.length));
            return true;
        }
        boolean handled = super.executeCommand(sender, label, args);
        if (args.length == 0 && sender.hasPermission(BarrelCommand.PERMISSION))
            sender.sendMessage("/" + label + " barrel <add|max>");
        return handled;
    }

    @Override protected List<String> completeCommand(CommandSender sender, String[] args) {
        if (sender.hasPermission(BarrelCommand.PERMISSION)) {
            if (args.length == 1 && "barrel".startsWith(args[0].toLowerCase(java.util.Locale.ROOT)))
                return Stream.concat(super.completeCommand(sender, args).stream(), Stream.of("barrel")).toList();
            if (args.length > 1 && args[0].equalsIgnoreCase("barrel"))
                return barrel.suggestions(sender, Arrays.copyOfRange(args, 1, args.length));
        }
        return super.completeCommand(sender, args);
    }
    private LuckLoot luckLoot;
    private Beheading beheading;
    private FreezerRecipes freezerRecipes;
    private FreezerNative freezerNative;

    @Override
    public String namespace() {
        return "kaleidoscope_world_liquor";
    }

    @Override
    public String commandName() {
        return "kswl";
    }

    @Override
    public WorldLiquorEffectManager effects() {
        return this.effects;
    }

    @Override protected void afterSettingsReload() { effects.reloadConfig(); }

    public KaleidoscopeTavernPlugin tavern() {
        return this.tavern;
    }

    public FreezerRecipes freezerRecipes() {
        return this.freezerRecipes;
    }

    public BrewAccelerator brewAccelerator() {
        return this.brewAccelerator;
    }

    @Override protected List<net.kaleidoscope.lib.api.recipe.RecipeMenuService.Entry> additionalRecipeEntries() {
        if (freezerRecipes == null) return List.of();
        return freezerRecipes.all().stream().map(r -> {
            var inputs = new ArrayList<Set<String>>();
            var bucket = tavern.barrelFluids().empty("minecraft:bucket", r.fluid(), r.amount());
            if ("minecraft:milk".equals(r.fluid()) && r.amount() == 1000) inputs.add(Set.of("minecraft:milk_bucket"));
            else if (bucket != null && bucket.amount() == r.amount()) inputs.add(Set.of(bucket.filled()));
            inputs.addAll(r.ingredients());
            var fluid = inputs.size() > r.ingredients().size() ? "注入液体 " + r.amount() + " mB"
                    : "注入 " + r.fluid() + " " + r.amount() + " mB";
            return recipeEntry(r.id(), "冰柜", inputs, r.carriers(), r.result(), r.count(),
                    List.of(fluid, "冷冻 " + r.ticks() + " 刻"));
        }).toList();
    }

    @Override public void onEnable() {
        super.onEnable();
        DollBehavior.register(this);
        manage(new com.dirges.kaleidoscope.runtime.item.FoodTooltips(this, effectProfiles(), java.util.Set.of(
                "kaleidoscope_world_liquor:cola",
                "kaleidoscope_world_liquor:tonic_water",
                "kaleidoscope_twilight:liangshan_ice_cone",
                "kaleidoscope_twilight:kita_stuffed_crisp",
                "kaleidoscope_twilight:pochi_pudding",
                "kaleidoscope_twilight:magic_crispy_corner")));
        com.dirges.kaleidoscope.runtime.util.ConsumptionGuards.register(namespace(),getName());
        this.tavern = net.kaleidoscope.lib.api.runtime.ModulePlugin.module(KaleidoscopeTavernPlugin.class);
        this.brewAccelerator = new BrewAccelerator(this);
        manage(tavern.registerBarrelUse(brewAccelerator::use));
        this.freezerRecipes = new FreezerRecipes(this);
        registerManagedParser(this.freezerRecipes);
        BlockBehaviors.register(Key.of("kaleidoscope_tavern:freezer"), (block, section) -> new FreezerBehavior(block, this));
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, new FreezerEvents());
        this.freezerNative = manage(new FreezerNative());
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(this, this.freezerNative);

        this.effects = manage(new WorldLiquorEffectManager(this));
        this.beheading = manage(new Beheading(this, this.effects));
        registerManagedParser(this.beheading);
        this.luckLoot = manage(new LuckLoot(this, this.effects));
        registerManagedParser(this.luckLoot);
        this.luckLoot.install();
        this.effects.start();
        context().registerCustomEffects(effects.supportedIds(),effects);
    }
    @Override protected String recipeCategoryTitle() { return "世界名酒配方"; }
    @Override protected org.bukkit.Material recipeIconMaterial() { return org.bukkit.Material.HONEY_BOTTLE; }
}
