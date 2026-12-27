package com.dirges.kaleidoscope.runtime.recipe;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import com.dirges.kaleidoscope.runtime.combat.ProjectileAttribution;
import com.dirges.kaleidoscope.runtime.compat.WorldGameRules;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.entity.Entity;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.loot.LootContext;
import net.momirealms.craftengine.core.loot.function.AbstractLootConditionalFunction;
import net.momirealms.craftengine.core.loot.function.LootFunctions;
import net.momirealms.craftengine.core.plugin.context.CommonConditions;
import net.momirealms.craftengine.core.plugin.context.Condition;
import net.momirealms.craftengine.core.plugin.context.Context;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Projectile;
import org.bukkit.inventory.ItemStack;

/**
 * Shared CraftEngine loot predicates and functions across MC 1.21.1-26.3.
 */
public final class LootRuleFactory {
    private static final Set<String> VANILLA_FISH = Set.of(
            "minecraft:cod", "minecraft:salmon", "minecraft:tropical_fish", "minecraft:pufferfish");
    private static volatile MethodHandle canDropHandle;
    private static volatile boolean canDropTakesLevel;

    private LootRuleFactory() { }

    private static void ensureCanDrop() {
        if (canDropHandle != null) {
            return;
        }
        try {
            Class<?> living = Class.forName("net.minecraft.world.entity.LivingEntity");
            Class<?> level = Class.forName("net.minecraft.server.level.ServerLevel");
            MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(living, MethodHandles.lookup());
            try {
                canDropHandle = lookup.findVirtual(living, "shouldDropLoot", MethodType.methodType(boolean.class, level))
                        .asType(MethodType.methodType(boolean.class, Object.class, Object.class));
                canDropTakesLevel = true;
            } catch (NoSuchMethodException legacy1211) {
                canDropHandle = lookup.findVirtual(living, "shouldDropLoot", MethodType.methodType(boolean.class))
                        .asType(MethodType.methodType(boolean.class, Object.class));
                canDropTakesLevel = false;
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Native material loot eligibility changed", error);
        }
    }

    private static boolean canDrop(Context context) {
        if (!(context instanceof LootContext loot) || !WorldGameRules.mobDrops((World) loot.world().platformWorld())) {
            return false;
        }
        Entity target = context.getOptionalParameter(DirectContextParameters.THIS_ENTITY).orElse(null);
        if (target == null || !(target.platformEntity() instanceof LivingEntity living) || !Bukkit.isOwnedByCurrentRegion(living)) {
            return false;
        }
        ensureCanDrop();
        try {
            if (canDropTakesLevel) {
                return (boolean) canDropHandle.invokeExact(target.minecraftEntity(), loot.world().minecraftWorld());
            }
            return (boolean) canDropHandle.invokeExact(target.minecraftEntity());
        } catch (Throwable error) {
            throw new IllegalStateException("Cannot evaluate native material loot eligibility", error);
        }
    }

    private static LivingEntity actor(Context context, boolean block) {
        Entity entity = block
                ? context.getOptionalParameter(DirectContextParameters.PLAYER).orElse(null)
                : context.getOptionalParameter(DirectContextParameters.ENTITY).orElse(null);
        if (entity == null) {
            return null;
        }
        Object platform = entity.platformEntity();
        if (platform instanceof LivingEntity living) {
            return living;
        }
        if (!block && platform instanceof Projectile projectile) {
            return ProjectileAttribution.foreignOwner(projectile);
        }
        return null;
    }

    private static int looting(Context context, LootEquipment equipment) {
        LootEquipment.Gear value = equipment.read(actor(context, false));
        return value == null ? 0 : value.looting();
    }

    private static int fortune(Context context) {
        return context.getOptionalParameter(DirectContextParameters.ITEM_IN_HAND)
                .flatMap(item -> item.getEnchantment(Key.of("minecraft:fortune")))
                .map(value -> value.level())
                .orElse(0);
    }

    public static void register(String namespace, BooleanSupplier enabled, LootEquipment equipment) {
        Key id = Key.of(namespace + ":source_loot");
        CommonConditions.register(id, section -> {
            String kind = section.getNonEmptyString("kind");
            Set<String> ids = Set.copyOf(section.getStringList("items"));
            String scope = section.getString("scope", "entity");
            int min = section.getInt("min_looting");
            if (!Set.of("active", "mob_drops", "block_drops", "equipment", "tool", "on_fire", "caught_fish").contains(kind)
                    || !Set.of("block", "entity").contains(scope) || min < 0) {
                throw new IllegalArgumentException("Invalid source loot predicate");
            }
            if ("equipment".equals(kind) && ids.isEmpty()) {
                throw new IllegalArgumentException("Source equipment predicate requires items");
            }
            return new Condition<Context>() {
                @Override
                public boolean test(Context context) {
                    if (!enabled.getAsBoolean()) {
                        return false;
                    }
                    return switch (kind) {
                        case "active" -> true;
                        case "caught_fish" -> {
                            Entity target = context.getOptionalParameter(DirectContextParameters.THIS_ENTITY).orElse(null);
                            yield target != null
                                    && target.platformEntity() instanceof org.bukkit.entity.Item caught
                                    && Bukkit.isOwnedByCurrentRegion(caught)
                                    && VANILLA_FISH.contains(Items.id(caught.getItemStack()));
                        }
                        case "mob_drops" -> canDrop(context);
                        case "block_drops" -> context instanceof LootContext loot
                                && WorldGameRules.blockDrops((World) loot.world().platformWorld());
                        case "equipment" -> {
                            LootEquipment.Gear value = equipment.read(actor(context, "block".equals(scope)));
                            yield value != null && ids.contains("block".equals(scope) ? value.head() : value.hand());
                        }
                        case "tool" -> {
                            if (context.getOptionalParameter(DirectContextParameters.THIS_ENTITY).isPresent()) {
                                yield false;
                            }
                            Optional<Item> item = context.getOptionalParameter(DirectContextParameters.ITEM_IN_HAND);
                            yield item.isPresent()
                                    && (ids.isEmpty() || ids.contains(item.get().id().asString()))
                                    && item.get().getEnchantment(Key.of("minecraft:looting"))
                                            .map(value -> value.level()).orElse(0) >= min;
                        }
                        case "on_fire" -> {
                            Entity target = context.getOptionalParameter(DirectContextParameters.THIS_ENTITY).orElse(null);
                            yield target != null
                                    && target.platformEntity() instanceof LivingEntity living
                                    && Bukkit.isOwnedByCurrentRegion(living)
                                    && living.getFireTicks() > 0;
                        }
                        default -> throw new IllegalArgumentException("Unknown source loot predicate " + kind);
                    };
                }
            };
        });
        LootFunctions.register(id, section -> {
            String operation = section.getNonEmptyString("operation");
            double min = section.getDouble("min");
            double max = section.getDouble("max");
            if (!Set.of("looting", "fortune", "smelt", "damage", "enchant").contains(operation)
                    || !Double.isFinite(min) || !Double.isFinite(max)
                    || min < 0.0 || max < min || max > 64.0 || ("damage".equals(operation) && max > 1.0)) {
                throw new IllegalArgumentException("Invalid source loot operation/range");
            }
            Key result = section.getValue("result") == null ? null : section.getNonNullIdentifier("result");
            if ("smelt".equals(operation) && result == null) {
                throw new IllegalArgumentException("Missing source smelting result");
            }
            List<Condition<LootContext>> conditions = section.getList("conditions", CommonConditions::<LootContext>fromConfig);
            List<Enchantment> enchantments = "enchant".equals(operation)
                    ? Registry.ENCHANTMENT.stream().toList()
                    : List.of();
            ConcurrentHashMap<Key, List<Enchantment>> eligible = new ConcurrentHashMap<>();
            return new AbstractLootConditionalFunction(conditions) {
                @Override
                protected Item applyInternal(Item item, LootContext context) {
                    return switch (operation) {
                        case "looting" -> {
                            int level = looting(context, equipment);
                            if (level > 0) {
                                item.count(item.count() + Math.round((float) (min + (max - min) * context.random().nextFloat()) * level));
                            }
                            yield item;
                        }
                        case "fortune" -> {
                            int level = fortune(context);
                            if (level > 0) {
                                item.count(item.count() + context.random().nextInt((int) max * level + 1));
                            }
                            yield item;
                        }
                        case "smelt" -> {
                            ItemStack cooked = Items.create(result.asString(), item.count());
                            yield cooked == null ? item : ItemStackUtils.wrap(cooked);
                        }
                        case "damage" -> {
                            int durability = item.maxDamage();
                            if (durability > 0) {
                                item.damage((int) Math.floor((1.0 - (min + (max - min) * context.random().nextFloat())) * durability));
                            }
                            yield item;
                        }
                        case "enchant" -> {
                            ItemStack stack = ItemStackUtils.getBukkitStack(item);
                            List<Enchantment> choices = eligible.computeIfAbsent(
                                    item.id(), key -> enchantments.stream().filter(value -> value.canEnchantItem(stack)).toList());
                            if (choices.isEmpty()) {
                                yield item;
                            }
                            Enchantment enchantment = choices.get(context.random().nextInt(choices.size()));
                            int low = enchantment.getStartLevel();
                            int high = enchantment.getMaxLevel();
                            stack.addUnsafeEnchantment(enchantment, low + context.random().nextInt(high - low + 1));
                            yield ItemStackUtils.wrap(stack);
                        }
                        default -> throw new IllegalArgumentException("Unknown source loot operation " + operation);
                    };
                }
            };
        });
    }
}
