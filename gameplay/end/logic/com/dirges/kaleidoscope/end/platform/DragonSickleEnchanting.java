package com.dirges.kaleidoscope.end.platform;

import com.destroystokyo.paper.event.inventory.PrepareResultEvent;
import com.dirges.kaleidoscope.runtime.compat.MinecraftIdentifiers;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringUtil;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.enchantments.CraftEnchantment;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.enchantments.EnchantmentOffer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.inventory.InventoryView;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.WeakHashMap;

/**
 * Multi-version (1.21.1-26.3) enchanting table and anvil support for kaleidoscope_end:dragon_tooth_sickle
 * so it accepts kaleidoscope_cookery:sweep alongside standard sword enchantments.
 */
final class DragonSickleEnchanting implements Listener, AutoCloseable {
    static final String SICKLE_ID = "kaleidoscope_end:dragon_tooth_sickle";
    static final String REPAIR_INGREDIENT_ID = "kaleidoscope_end:dragon_tooth";
    private static final String VOID_CONCH_ID = "kaleidoscope_end:void_conch";

    private static final ResourceKey<Enchantment> SWEEP = createSweepKey();
    private static final StackWalker STACK = StackWalker.getInstance();
    private static final MethodHandle ITEM_HOLDER_HANDLE = resolveItemHolderHandle();
    private static final MethodHandle ENCHANTMENT_INSTANCE_ENCHANTMENT = resolveEnchantmentInstanceEnchantment();
    private static final MethodHandle ENCHANTMENT_INSTANCE_LEVEL = resolveEnchantmentInstanceLevel();
    private static final MethodHandle REGISTRY_LOOKUP = resolveRegistryLookup();
    private static final MethodHandle REGISTRY_GET_KEY = resolveRegistryGetKey();
    private static final MethodHandle REGISTRY_GET_TAG = resolveRegistryGetTag();
    private static final Field ENCHANT_SLOTS_FIELD = resolveEnchantSlotsField();
    private static final Field BYPASS_LEVEL_FIELD = resolveBypassField();

    private final Map<AnvilMenu, Preview> offered = Collections.synchronizedMap(new WeakHashMap<>());

    DragonSickleEnchanting(ModulePlugin plugin) {
        net.kaleidoscope.lib.api.runtime.ModulePlugin.listen(plugin,this);
    }

    @SuppressWarnings("unchecked")
    private static ResourceKey<Enchantment> createSweepKey() {
        try {
            Object id = MinecraftIdentifiers.of("kaleidoscope_cookery", "sweep");
            Method create = ResourceKey.class.getMethod("create", ResourceKey.class, MinecraftIdentifiers.nativeClass());
            return (ResourceKey<Enchantment>) create.invoke(null, Registries.ENCHANTMENT, id);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot create sweep enchantment ResourceKey", error);
        }
    }

    private static Field resolveEnchantSlotsField() {
        try {
            Field field = EnchantmentMenu.class.getDeclaredField("enchantSlots");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private static MethodHandle resolveItemHolderHandle() {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        for (String name : new String[] {"typeHolder", "getItemHolder"}) {
            try {
                return lookup.unreflect(ItemStack.class.getMethod(name));
            } catch (NoSuchMethodException ignored) {
                // try next
            } catch (IllegalAccessException error) {
                throw new IllegalStateException("Cannot unreflect ItemStack holder accessor", error);
            }
        }
        throw new IllegalStateException("Cannot resolve ItemStack item holder accessor");
    }

    private static MethodHandle resolveEnchantmentInstanceEnchantment() {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        try {
            return lookup.unreflect(EnchantmentInstance.class.getMethod("enchantment"));
        } catch (NoSuchMethodException legacyField) {
            try {
                return lookup.unreflectGetter(EnchantmentInstance.class.getField("enchantment"));
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Cannot resolve EnchantmentInstance.enchantment", error);
            }
        } catch (IllegalAccessException error) {
            throw new IllegalStateException("Cannot unreflect EnchantmentInstance.enchantment", error);
        }
    }

    private static MethodHandle resolveEnchantmentInstanceLevel() {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        try {
            return lookup.unreflect(EnchantmentInstance.class.getMethod("level"));
        } catch (NoSuchMethodException legacyField) {
            try {
                return lookup.unreflectGetter(EnchantmentInstance.class.getField("level"));
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Cannot resolve EnchantmentInstance.level", error);
            }
        } catch (IllegalAccessException error) {
            throw new IllegalStateException("Cannot unreflect EnchantmentInstance.level", error);
        }
    }

    private static MethodHandle resolveRegistryLookup() {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        for (String name : new String[] {"lookupOrThrow", "registryOrThrow"}) {
            try {
                Method method = RegistryAccess.class.getMethod(name, ResourceKey.class);
                if (Registry.class.isAssignableFrom(method.getReturnType())) {
                    return lookup.unreflect(method);
                }
            } catch (NoSuchMethodException ignored) {
                // try next
            } catch (IllegalAccessException error) {
                throw new IllegalStateException("Cannot unreflect RegistryAccess." + name, error);
            }
        }
        throw new IllegalStateException("Cannot resolve RegistryAccess.lookupOrThrow/registryOrThrow");
    }

    private static MethodHandle resolveRegistryGetKey() {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        for (String name : new String[] {"get", "getHolder"}) {
            try {
                Method method = Registry.class.getMethod(name, ResourceKey.class);
                if (Optional.class.isAssignableFrom(method.getReturnType())) {
                    return lookup.unreflect(method);
                }
            } catch (NoSuchMethodException ignored) {
                // try next
            } catch (IllegalAccessException error) {
                throw new IllegalStateException("Cannot unreflect Registry." + name, error);
            }
        }
        throw new IllegalStateException("Cannot resolve Registry.get/getHolder(ResourceKey)");
    }

    private static MethodHandle resolveRegistryGetTag() {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        for (String name : new String[] {"get", "getTag"}) {
            try {
                Method method = Registry.class.getMethod(name, TagKey.class);
                if (Optional.class.isAssignableFrom(method.getReturnType())) {
                    return lookup.unreflect(method);
                }
            } catch (NoSuchMethodException ignored) {
                // try next
            } catch (IllegalAccessException error) {
                throw new IllegalStateException("Cannot unreflect Registry." + name, error);
            }
        }
        throw new IllegalStateException("Cannot resolve Registry.get/getTag(TagKey)");
    }

    @SuppressWarnings("unchecked")
    private static Registry<Enchantment> enchantmentRegistry(RegistryAccess access) {
        try {
            return (Registry<Enchantment>) REGISTRY_LOOKUP.invoke(access, Registries.ENCHANTMENT);
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot resolve enchantment registry", error);
        }
    }

    @SuppressWarnings("unchecked")
    private static Holder.Reference<Enchantment> lookupEnchantment(Registry<Enchantment> registry, ResourceKey<Enchantment> key) {
        try {
            Optional<Holder.Reference<Enchantment>> found = (Optional<Holder.Reference<Enchantment>>) REGISTRY_GET_KEY.invoke(registry, key);
            return found.orElse(null);
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot look up enchantment holder " + key, error);
        }
    }

    @SuppressWarnings("unchecked")
    private static HolderSet.Named<Enchantment> lookupTag(Registry<Enchantment> registry, TagKey<Enchantment> tag) {
        try {
            Optional<HolderSet.Named<Enchantment>> found = (Optional<HolderSet.Named<Enchantment>>) REGISTRY_GET_TAG.invoke(registry, tag);
            return found.orElse(null);
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot look up enchantment tag " + tag, error);
        }
    }

    @SuppressWarnings("unchecked")
    private static Holder<Enchantment> enchantmentOf(EnchantmentInstance instance) {
        try {
            return (Holder<Enchantment>) ENCHANTMENT_INSTANCE_ENCHANTMENT.invoke(instance);
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot read EnchantmentInstance enchantment", error);
        }
    }

    private static int levelOf(EnchantmentInstance instance) {
        try {
            return (int) ENCHANTMENT_INSTANCE_LEVEL.invoke(instance);
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot read EnchantmentInstance level", error);
        }
    }

    @SuppressWarnings("unchecked")
    private static Holder<Item> itemHolder(ItemStack stack) {
        try {
            return (Holder<Item>) ITEM_HOLDER_HANDLE.invoke(stack);
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot read ItemStack holder", error);
        }
    }

    private static boolean isSickle(org.bukkit.inventory.ItemStack stack) {
        return SICKLE_ID.equals(Items.id(stack));
    }

    private static String ceIdentity(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        Key id = CraftEngineItems.getCustomItemId(ItemStackUtils.asCraftMirror(stack));
        return id == null ? null : id.asString();
    }

    private static EnchantmentMenu enchantMenu(Player player, InventoryView view) {
        if (!(player instanceof CraftPlayer craft) || !Bukkit.isOwnedByCurrentRegion(player)
                || !player.isValid() || player.isDead()) {
            return null;
        }
        return craft.getHandle().containerMenu instanceof EnchantmentMenu menu && menu.getBukkitView() == view ? menu : null;
    }

    private static boolean hasVoidConchFuel(EnchantmentMenu menu) {
        if (ENCHANT_SLOTS_FIELD == null) {
            return false;
        }
        try {
            Container slots = (Container) ENCHANT_SLOTS_FIELD.get(menu);
            return VOID_CONCH_ID.equals(Items.id(ItemStackUtils.asCraftMirror(slots.getItem(1))));
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    private static RegistryAccess access(Player player) {
        return ((net.minecraft.world.entity.Entity) ((CraftPlayer) player).getHandle()).level().registryAccess();
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void prepareEnchant(PrepareItemEnchantEvent event) {
        if (!isSickle(event.getItem())) {
            return;
        }
        EnchantmentMenu menu = enchantMenu(event.getEnchanter(), event.getView());
        if (menu == null || hasVoidConchFuel(menu)) {
            return;
        }
        ItemStack nativeStack = ((ItemStack) ItemStackUtils.unwrap(event.getItem())).copy();
        Projection projected = Projection.create(access(event.getEnchanter()), nativeStack);
        if (projected == null) {
            return;
        }
        EnchantmentOffer[] offers = event.getOffers();
        for (int slot = 0; slot < offers.length; slot++) {
            int cost = menu.costs[slot];
            Roll roll = projected.roll(menu.getEnchantmentSeed(), slot, cost);
            EnchantmentInstance clue = roll.clue();
            offers[slot] = clue == null ? null : new EnchantmentOffer(
                    CraftEnchantment.minecraftHolderToBukkit(enchantmentOf(clue)), levelOf(clue), cost);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void applyEnchant(EnchantItemEvent event) {
        if (!isSickle(event.getItem())) {
            return;
        }
        EnchantmentMenu menu = enchantMenu(event.getEnchanter(), event.getView());
        int slot = event.whichButton();
        if (menu == null || slot < 0 || slot >= menu.costs.length) {
            return;
        }
        ItemStack nativeStack = ((ItemStack) ItemStackUtils.unwrap(event.getItem())).copy();
        Projection projected = Projection.create(access(event.getEnchanter()), nativeStack);
        if (projected == null) {
            return;
        }
        Roll roll = projected.roll(menu.getEnchantmentSeed(), slot, menu.costs[slot]);
        if (hasVoidConchFuel(menu)) {
            // Preserve Void Conch double-enchant + void enchantment output, and add rolled sweep if present.
            Map<org.bukkit.enchantments.Enchantment, Integer> result = event.getEnchantsToAdd();
            for (EnchantmentInstance choice : roll.enchantments()) {
                if (enchantmentOf(choice).is(SWEEP)) {
                    org.bukkit.enchantments.Enchantment bukkitSweep = CraftEnchantment.minecraftHolderToBukkit(enchantmentOf(choice));
                    result.merge(bukkitSweep, levelOf(choice), Math::max);
                }
            }
            return;
        }
        if (roll.enchantments().isEmpty()) {
            event.setCancelled(true);
            return;
        }
        Map<org.bukkit.enchantments.Enchantment, Integer> result = event.getEnchantsToAdd();
        result.clear();
        for (EnchantmentInstance choice : roll.enchantments()) {
            result.put(CraftEnchantment.minecraftHolderToBukkit(enchantmentOf(choice)), levelOf(choice));
        }
    }

    private enum Phase { NATIVE_PREPARE, FINAL_RESULT, OTHER }

    private static Phase phase() {
        return STACK.walk(frames -> frames.filter(f -> f.getClassName().equals("org.bukkit.craftbukkit.event.CraftEventFactory"))
                .map(f -> switch (f.getMethodName()) {
                    case "callPrepareAnvilEvent" -> Phase.NATIVE_PREPARE;
                    case "callPrepareResultEvent" -> Phase.FINAL_RESULT;
                    default -> Phase.OTHER;
                }).filter(p -> p != Phase.OTHER).findFirst().orElse(Phase.OTHER));
    }

    private static AnvilMenu anvilMenu(PrepareResultEvent event) {
        if (!(event.getView().getPlayer() instanceof CraftPlayer craft) || !Bukkit.isOwnedByCurrentRegion(craft)
                || !craft.isValid() || craft.isDead()) {
            return null;
        }
        return craft.getHandle().containerMenu instanceof AnvilMenu menu && menu.getBukkitView() == event.getView() ? menu : null;
    }

    private static ItemStack anvilResult(PrepareAnvilEvent event) {
        return event.getResult() == null ? ItemStack.EMPTY : ((ItemStack) ItemStackUtils.unwrap(event.getResult())).copy();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void prepareAnvil(PrepareAnvilEvent event) {
        AnvilMenu menu = anvilMenu(event);
        if (menu == null) {
            return;
        }
        ItemStack left = menu.getSlot(0).getItem();
        ItemStack right = menu.getSlot(1).getItem();
        if (left.isEmpty() || right.isEmpty()) {
            this.offered.remove(menu);
            return;
        }
        String leftId = ceIdentity(left);
        String rightId = ceIdentity(right);
        if (!SICKLE_ID.equals(leftId) && !SICKLE_ID.equals(rightId)) {
            this.offered.remove(menu);
            return;
        }
        // Leave dragon_tooth material repair to DragonToothSickleAnvilListener.
        if (SICKLE_ID.equals(leftId) && REPAIR_INGREDIENT_ID.equals(rightId)) {
            this.offered.remove(menu);
            return;
        }

        Phase phase = phase();
        if (phase == Phase.FINAL_RESULT) {
            Preview preview = this.offered.remove(menu);
            if (preview != null) {
                if (preview.approved() && preview.matches(left, right, menu.itemName)
                        && !preview.plan().item().isEmpty()
                        && ItemStack.matches(preview.plan().item(), anvilResult(event))
                        && menu.getCost() == -1) {
                    menu.cost.set(preview.plan().price());
                }
                return;
            }
        } else if (phase == Phase.NATIVE_PREPARE) {
            this.offered.remove(menu);
        } else {
            return;
        }
        ServerPlayer player = ((CraftPlayer) event.getView().getPlayer()).getHandle();
        Plan plan = planAnvil(left, leftId, right, rightId, menu.itemName, menu.maximumRepairCost,
                bypassEnchantmentLevelRestriction(menu), player.hasInfiniteMaterials());
        if (plan == null) {
            return;
        }
        menu.cost.set(plan.price());
        menu.repairItemCountCost = 0;
        event.setResult(plan.item().isEmpty() ? null : ItemStackUtils.getBukkitStack(plan.item()).clone());
        if (phase == Phase.NATIVE_PREPARE) {
            this.offered.put(menu, new Preview(left.copy(), right.copy(), menu.itemName, plan, false));
        }
    }

    // Paper exposes this option on some builds. Plain server mappings omit the field.
    private static Field resolveBypassField() {
        try {
            return AnvilMenu.class.getField("bypassEnchantmentLevelRestriction");
        } catch (NoSuchFieldException | SecurityException ignored) {
            return null;
        }
    }

    private static boolean bypassEnchantmentLevelRestriction(AnvilMenu menu) {
        if (BYPASS_LEVEL_FIELD == null) return false;
        try {
            return BYPASS_LEVEL_FIELD.getBoolean(menu);
        } catch (IllegalAccessException ignored) {
            return false;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void respectOtherAnvilListeners(PrepareAnvilEvent event) {
        AnvilMenu menu = anvilMenu(event);
        if (menu == null) {
            return;
        }
        Preview preview = this.offered.get(menu);
        if (preview == null || phase() != Phase.NATIVE_PREPARE) {
            return;
        }
        if (menu.getCost() == preview.plan().price() && menu.repairItemCountCost == 0
                && ItemStack.matches(preview.plan().item(), anvilResult(event))
                && preview.matches(menu.getSlot(0).getItem(), menu.getSlot(1).getItem(), menu.itemName)) {
            this.offered.put(menu, new Preview(preview.left(), preview.right(), preview.name(), preview.plan(), true));
        }
    }

    private static Plan planAnvil(ItemStack left, String leftId, ItemStack right, String rightId, String rename,
                                  int maxCost, boolean bypassMaxLevel, boolean creative) {
        if (left.isEmpty() || right.isEmpty()) {
            return null;
        }
        boolean leftSickle = SICKLE_ID.equals(leftId);
        boolean rightSickle = SICKLE_ID.equals(rightId);
        boolean book = right.has(DataComponents.STORED_ENCHANTMENTS);
        boolean sameCarrier = ItemStack.isSameItem(left, right);
        if (!book && sameCarrier && (leftSickle || rightSickle) && !Objects.equals(leftId, rightId)) {
            return Plan.DENIED;
        }
        if (!leftSickle || !EnchantmentHelper.canStoreEnchantments(left)) {
            return null;
        }
        if (!book && (!rightSickle || !left.isDamageableItem())) {
            return null;
        }
        ItemEnchantments incoming = EnchantmentHelper.getEnchantmentsForCrafting(right);
        boolean hasSweep = incoming.keySet().stream().anyMatch(key -> key.is(SWEEP));
        if (!hasSweep) {
            // Let vanilla anvil handle standard sword-only enchantments & combinations when sweep is not involved.
            return null;
        }

        ItemStack out = left.copy();
        int changes = 0;
        if (!book) {
            int max = out.getMaxDamage();
            long remaining = (long) left.getMaxDamage() - left.getDamageValue()
                    + right.getMaxDamage() - right.getDamageValue() + (long) max * 12 / 100;
            int combined = (int) Math.clamp((long) max - remaining, 0, Integer.MAX_VALUE);
            if (combined < out.getDamageValue()) {
                out.setDamageValue(combined);
                changes += 2;
            }
        }

        ItemEnchantments.Mutable combined = new ItemEnchantments.Mutable(EnchantmentHelper.getEnchantmentsForCrafting(left));
        boolean accepted = false;
        boolean rejected = false;
        for (it.unimi.dsi.fastutil.objects.Object2IntMap.Entry<Holder<Enchantment>> entry : incoming.entrySet()) {
            Holder<Enchantment> enchant = entry.getKey();
            Enchantment trait = enchant.value();
            int existing = combined.getLevel(enchant);
            int next = existing == entry.getIntValue() ? existing + 1 : Math.max(existing, entry.getIntValue());
            boolean allowed = creative || enchant.is(SWEEP) || trait.canEnchant(left);
            for (Holder<Enchantment> prior : combined.keySet()) {
                if (!prior.equals(enchant) && !Enchantment.areCompatible(enchant, prior)) {
                    allowed = false;
                    changes++;
                }
            }
            if (!allowed) {
                rejected = true;
                continue;
            }
            accepted = true;
            if (!bypassMaxLevel) {
                next = Math.min(next, trait.getMaxLevel());
            }
            combined.set(enchant, next);
            int cost = trait.getAnvilCost();
            changes += (book ? Math.max(1, cost / 2) : cost) * next;
            if (left.getCount() > 1) {
                changes = 40;
            }
        }
        if (rejected && !accepted) {
            return Plan.DENIED;
        }
        if (changes == 0) {
            return null;
        }
        if (!StringUtil.isBlank(rename)) {
            if (!rename.equals(left.getHoverName().getString())) {
                out.set(DataComponents.CUSTOM_NAME, Component.literal(rename));
                changes++;
            }
        } else if (left.has(DataComponents.CUSTOM_NAME)) {
            out.remove(DataComponents.CUSTOM_NAME);
            changes++;
        }
        int pastLeft = left.getOrDefault(DataComponents.REPAIR_COST, 0);
        int pastRight = right.getOrDefault(DataComponents.REPAIR_COST, 0);
        int price = (int) Math.clamp((long) pastLeft + pastRight + changes, 0, Integer.MAX_VALUE);
        if (!creative && price >= maxCost) {
            return new Plan(ItemStack.EMPTY, price);
        }
        out.set(DataComponents.REPAIR_COST, AnvilMenu.calculateIncreasedRepairCost(Math.max(pastLeft, pastRight)));
        EnchantmentHelper.setEnchantments(out, combined.toImmutable());
        return new Plan(out, price);
    }

    private record Preview(ItemStack left, ItemStack right, String name, Plan plan, boolean approved) {
        boolean matches(ItemStack a, ItemStack b, String currentName) {
            return Objects.equals(this.name, currentName) && ItemStack.matches(this.left, a) && ItemStack.matches(this.right, b);
        }
    }

    private record Plan(ItemStack item, int price) {
        private static final Plan DENIED = new Plan(ItemStack.EMPTY, -1);
    }

    private record Roll(List<EnchantmentInstance> enchantments, EnchantmentInstance clue) {
        static final Roll NONE = new Roll(List.of(), null);
    }

    private record Projection(HolderSet<Enchantment> group, Holder<Enchantment> registered,
                              Holder<Enchantment> virtual, ItemStack stack) {
        static Projection create(RegistryAccess access, ItemStack item) {
            Registry<Enchantment> enchants = enchantmentRegistry(access);
            Holder.Reference<Enchantment> original = lookupEnchantment(enchants, SWEEP);
            HolderSet.Named<Enchantment> group = lookupTag(enchants, EnchantmentTags.IN_ENCHANTING_TABLE);
            if (original == null || group == null || !group.contains(original)) {
                return null;
            }
            Enchantment source = original.value();
            HolderSet.Direct<Item> holder = HolderSet.direct(itemHolder(item));
            Enchantment.EnchantmentDefinition def = source.definition();
            Enchantment.EnchantmentDefinition adapted = Enchantment.definition(holder, holder, def.weight(), def.maxLevel(),
                    def.minCost(), def.maxCost(), def.anvilCost(), def.slots().toArray(EquipmentSlotGroup[]::new));
            Holder<Enchantment> virtual = Holder.direct(new Enchantment(source.description(), adapted, source.exclusiveSet(), source.effects()));
            return new Projection(group, original, virtual, item);
        }

        Roll roll(int seed, int slot, int levelCost) {
            if (levelCost <= 0) {
                return Roll.NONE;
            }
            RandomSource random = RandomSource.create((long) (seed + slot));
            List<EnchantmentInstance> selected = EnchantmentHelper.selectEnchantment(random, this.stack, levelCost,
                    this.group.stream().map(v -> v.equals(this.registered) ? this.virtual : v));
            if (selected.isEmpty()) {
                return Roll.NONE;
            }
            int clueIndex = random.nextInt(selected.size());
            List<EnchantmentInstance> stored = selected.stream().map(v -> enchantmentOf(v) == this.virtual
                    ? new EnchantmentInstance(this.registered, levelOf(v)) : v).toList();
            return new Roll(stored, stored.get(clueIndex));
        }
    }

    @Override
    public void close() {
        HandlerList.unregisterAll(this);
        this.offered.clear();
    }
}
