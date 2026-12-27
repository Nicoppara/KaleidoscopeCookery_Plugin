package com.dirges.kaleidoscope.end.excavation;

import com.dirges.kaleidoscope.end.platform.EndPlatform;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitFallableBlock;
import net.momirealms.craftengine.bukkit.plugin.injector.FallingBlockEntityGenerator;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.IntegerProperty;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.loot.LootContext;
import net.momirealms.craftengine.core.loot.LootTable;
import net.momirealms.craftengine.core.loot.function.LootFunctions;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.ConfigValue;
import net.momirealms.craftengine.core.plugin.context.number.NumberProvider;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.BlockGetterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelAccessorProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.FallingBlockProxy;
import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.GameEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class BrushableBlockBehavior extends BukkitBlockBehavior implements EntityBlock, BukkitFallableBlock {
    public static final String NS = "kaleidoscope_end:";
    public static final String TYPE = NS + "archaeology";

    public record LootPreview(String itemId, int minCount, int maxCount, int weight, double probability, String note) { }

    public final ModulePlugin plugin;
    public final EndPlatform platform;
    public final Material turnsInto;
    public final LootTable loot;
    private final boolean hasDustedProperty;
    private final boolean emptyPurpurLoot;
    private final List<LootPreview> lootPreviews;

    public BrushableBlockBehavior(BlockDefinition block, ConfigSection section, ModulePlugin plugin, EndPlatform platform) {
        super(block);
        this.plugin = plugin;
        this.platform = platform;
        this.turnsInto = Material.matchMaterial(section.getNonEmptyString("turns_into"));
        if (this.turnsInto != Material.END_STONE && this.turnsInto != Material.PURPUR_BLOCK && this.turnsInto != Material.DRAGON_EGG) {
            throw new IllegalArgumentException("Unknown archaeology substrate");
        }
        this.hasDustedProperty = block.<Integer>getProperty("dusted") instanceof IntegerProperty dusted && dusted.min == 0 && dusted.max == 3;
        if (!this.hasDustedProperty && !egg()) {
            throw new IllegalArgumentException("Archaeology requires dusted 0..3");
        }
        ConfigSection brushLoot = section.getNonNullSection("brush_loot");
        this.loot = LootTable.fromConfig(brushLoot);
        this.emptyPurpurLoot = this.turnsInto == Material.PURPUR_BLOCK
                && brushLoot.get("pools") instanceof List<?> pools
                && pools.isEmpty();
        this.lootPreviews = parseLootPreviews(brushLoot);
    }

    public boolean emptyPurpurLoot() {
        return this.emptyPurpurLoot;
    }

    public List<LootPreview> lootPreviews() {
        return this.lootPreviews;
    }

    public String blockId() {
        return this.blockDefinition.id().asString();
    }

    private static List<LootPreview> parseLootPreviews(ConfigSection brushLoot) {
        List<ConfigSection> pools = brushLoot.getList("pools", ConfigValue::getAsSection);
        if (pools.isEmpty()) {
            return List.of();
        }
        List<LootPreview> previews = new ArrayList<>();
        for (ConfigSection pool : pools) {
            List<ConfigSection> entries = pool.getList("entries", ConfigValue::getAsSection);
            int totalWeight = 0;
            for (ConfigSection entry : entries) {
                if ("item".equals(entry.getString("type", "item")) && entry.get("item") != null) {
                    totalWeight += Math.max(1, entry.getInt("weight", 1));
                }
            }
            if (totalWeight <= 0) {
                continue;
            }
            for (ConfigSection entry : entries) {
                if (!"item".equals(entry.getString("type", "item")) || entry.get("item") == null) {
                    continue;
                }
                String itemId = entry.getNonNullIdentifier("item").asString();
                int weight = Math.max(1, entry.getInt("weight", 1));
                int minCount = 1;
                int maxCount = 1;
                StringBuilder note = new StringBuilder();
                List<ConfigSection> functions = entry.getList("functions", ConfigValue::getAsSection);
                for (ConfigSection fn : functions) {
                    String fnType = fn.getString("type", "");
                    if ("set_count".equals(fnType)) {
                        ConfigValue countVal = fn.getValue("count");
                        if (countVal != null && (countVal.is(Map.class) || countVal.is(ConfigSection.class))) {
                            ConfigSection countSec = countVal.getAsSection();
                            minCount = Math.max(1, countSec.getInt("min", 1));
                            maxCount = Math.max(minCount, countSec.getInt("max", minCount));
                        } else if (countVal != null) {
                            minCount = Math.max(1, countVal.getAsInt());
                            maxCount = minCount;
                        }
                    } else if ((NS + "archaeology_enchantment").equals(fnType) && fn.get("enchantment") != null) {
                        String enchantId = fn.getNonNullIdentifier("enchantment").asString();
                        int minLv = 1;
                        int maxLv = 1;
                        ConfigValue lvVal = fn.getValue("level");
                        if (lvVal != null && (lvVal.is(Map.class) || lvVal.is(ConfigSection.class))) {
                            ConfigSection lvSec = lvVal.getAsSection();
                            minLv = Math.max(1, lvSec.getInt("min", 1));
                            maxLv = Math.max(minLv, lvSec.getInt("max", minLv));
                        } else if (lvVal != null) {
                            minLv = Math.max(1, lvVal.getAsInt());
                            maxLv = minLv;
                        }
                        if (!note.isEmpty()) {
                            note.append("，");
                        }
                        note.append("附魔 ").append(enchantLabel(enchantId));
                        note.append(minLv == maxLv ? " " + roman(minLv) : " " + roman(minLv) + "~" + roman(maxLv));
                    }
                }
                double probability = (double) weight / (double) totalWeight;
                previews.add(new LootPreview(itemId, minCount, maxCount, weight, probability, note.toString()));
            }
        }
        return List.copyOf(previews);
    }

    private static String enchantLabel(String id) {
        return switch (id) {
            case "minecraft:sharpness" -> "锋利";
            case "minecraft:protection" -> "保护";
            case "minecraft:unbreaking" -> "耐久";
            default -> id;
        };
    }

    private static String roman(int level) {
        return switch (level) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> Integer.toString(level);
        };
    }

    public static BrushableBlockBehavior from(ImmutableBlockState state) {
        return state == null ? null : state.behavior().getFirst(BrushableBlockBehavior.class);
    }

    public boolean hasDustedProperty() {
        return this.hasDustedProperty;
    }

    @Override
    public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        return this.hasDustedProperty ? state.with(state.<Integer>getProperty("dusted"), 0) : state;
    }

    @Override
    public void initControllerId(int id) {
    }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return new BrushableBlockController(entity, this);
    }

    public boolean egg() {
        return this.turnsInto == Material.DRAGON_EGG;
    }

    private void schedule(Object block, Object level, Object pos) {
        LevelAccessorProxy.INSTANCE.scheduleTick$0(level, pos, block, egg() ? 5 : 2);
    }

    @Override
    public void onPlace(Object block, Object[] args) {
        schedule(block, args[1], args[2]);
    }

    @Override
    public Object updateShape(Object block, Object[] args) {
        schedule(block, args[updateShape$level], args[updateShape$blockPos]);
        return args[0];
    }

    @Override
    public void tick(Object block, Object[] args) {
        BlockPos pos = LocationUtils.fromBlockPos(args[2]);
        World world = LevelProxy.INSTANCE.getWorld(args[1]);
        Location at = new Location(world, pos.x(), pos.y(), pos.z());
        if (!this.plugin.isEnabled() || !Bukkit.isOwnedByCurrentRegion(at)) {
            return;
        }
        BrushableBlockController controller = BrushableBlockController.at(at);
        if (controller != null && !egg()) {
            controller.decay();
        }
        ImmutableBlockState current = CraftEngineBlocks.getCustomBlockState(at.getBlock());
        if (from(current) != this || pos.y() < world.getMinHeight()) {
            return;
        }
        Object below = BlockGetterProxy.INSTANCE.getBlockState(args[1], LocationUtils.toBlockPos(pos.x(), pos.y() - 1, pos.z()));
        boolean free = FallingBlockProxy.INSTANCE.isFree(below);
        if (egg()) {
            free = free || at.clone().add(0, -1, 0).getBlock().isReplaceable();
        }
        if (!free) {
            return;
        }
        Object falling = FallingBlockEntityGenerator.fall(args[1], args[2], current.customBlockState().minecraftState());
        if (!egg()) {
            this.platform.disableFallingDrop(falling);
        }
    }

    @Override
    public void onBrokenAfterFall(Object block, Object[] args) {
        World world = LevelProxy.INSTANCE.getWorld(args[0]);
        Entity entity = EntityProxy.INSTANCE.getBukkitEntity(args[2]);
        if (Bukkit.isOwnedByCurrentRegion(entity)) {
            world.playEffect(entity.getLocation(), Effect.STEP_SOUND, this.turnsInto);
            world.sendGameEvent(entity, GameEvent.BLOCK_DESTROY, entity.getLocation().toVector());
        }
    }

    @Override
    public void attack(Object block, Object[] args) {
        if (!egg()) {
            return;
        }
        Entity entity = EntityProxy.INSTANCE.getBukkitEntity(args[3]);
        if (entity instanceof Player actor) {
            BlockPos pos = LocationUtils.fromBlockPos(args[2]);
            ArchaeologyEggTeleport.move(actor, new Location(LevelProxy.INSTANCE.getWorld(args[1]), pos.x(), pos.y(), pos.z()));
        }
    }

    public static void registerEnchantLoot() {
        LootFunctions.register(Key.of(NS + "archaeology_enchantment"), section -> {
            Key key = section.getNonNullIdentifier("enchantment");
            Enchantment enchantment = Registry.ENCHANTMENT.get(NamespacedKey.fromString(key.asString()));
            NumberProvider level = section.getNonNullNumber("level");
            if (enchantment == null) {
                return (Item item, LootContext context) -> item;
            }
            return (Item item, LootContext context) -> {
                ItemStack stack = ItemStackUtils.getBukkitStack(item);
                if (!(stack.getItemMeta() instanceof EnchantmentStorageMeta meta)) {
                    throw new IllegalArgumentException("Archaeology enchantment requires a stored-enchantment item");
                }
                int value = level.getInt(context);
                if (value < 1 || value > 255) {
                    throw new IllegalArgumentException("Invalid archaeology enchantment level");
                }
                meta.addStoredEnchant(enchantment, value, true);
                stack.setItemMeta(meta);
                return ItemStackUtils.wrap(stack);
            };
        });
    }
}
