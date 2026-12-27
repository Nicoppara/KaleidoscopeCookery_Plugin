package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.grilling.bootstrap.KaleidoscopeGrillingPlugin;
import com.dirges.kaleidoscope.runtime.util.Items;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import java.util.*;

public final class SkewerData {
    private static final NamespacedKey STACKS = key("ingredient_stacks");
    private static final NamespacedKey COOKED_STACKS = key("cooked_ingredient_stacks");
    private static final NamespacedKey CREATOR = key("creator_name");
    private static final NamespacedKey CREATOR_UUID = key("creator_uuid");
    private static final NamespacedKey COOKED = key("cooked");
    private static final NamespacedKey VARIANTS = key("model_variants");
    private static final NamespacedKey FAILED_SOURCE = key("failed_skewer_source");
    private static final Set<String> SECRET = Set.of("kaleidoscope_grilling:raw_secret_skewer", "kaleidoscope_grilling:secret_skewer");
    private SkewerData() { }
    private static NamespacedKey key(String name) { return new NamespacedKey("kaleidoscope_grilling", name); }
    public static boolean secret(ItemStack stack) { return secretId(Items.id(stack)); }
    public static boolean secretId(String id) { return SECRET.contains(id); }
    public static boolean failed(ItemStack stack){String id=Items.id(stack);return id.equals("kaleidoscope_grilling:mysterious_skewer")||id.equals("kaleidoscope_grilling:dark_grilling");}
    public static boolean visualData(ItemStack stack){return stack!=null&&!stack.isEmpty()&&(stack.getPersistentDataContainer().has(STACKS)||stack.getPersistentDataContainer().has(FAILED_SOURCE));}
    public static String failedSource(ItemStack stack){return stack.getPersistentDataContainer().getOrDefault(FAILED_SOURCE,PersistentDataType.STRING,"custom");}
    public static boolean cooked(ItemStack stack) { return stack.getPersistentDataContainer().getOrDefault(COOKED, PersistentDataType.BYTE,
            Items.id(stack).equals("kaleidoscope_grilling:secret_skewer") ? (byte) 1 : (byte) 0) != 0; }
    public static String creator(ItemStack stack) { return stack.getPersistentDataContainer().getOrDefault(CREATOR, PersistentDataType.STRING, ""); }
    public static ItemStack rawCopy(ItemStack recorded, Player creator,KaleidoscopeGrillingPlugin plugin) {
        ItemStack raw = Items.create("kaleidoscope_grilling:raw_secret_skewer", 1);
        if (raw == null) return null;
        ItemStack described = recorded.asOne(); updateFood(described);
        List<Component> previousLore = recorded.getItemMeta().lore(), generated = described.getItemMeta().lore();
        List<Component> customLore = previousLore == null ? List.of() : previousLore;
        if (generated != null && customLore.size() >= generated.size() && customLore.subList(0, generated.size()).equals(generated))
            customLore = List.copyOf(customLore.subList(generated.size(), customLore.size()));
        var copy = ItemStackUtils.wrap(recorded.asOne()).customId(net.momirealms.craftengine.core.util.Key.of("kaleidoscope_grilling:raw_secret_skewer"));
        var rawTemplate = ItemStackUtils.wrap(raw);
        for (String component : List.of("minecraft:item_model", "minecraft:item_name")) {
            Object value = rawTemplate.getExactComponent(component);
            if (value != null) copy.setExactComponent(component, value);
        }
        ItemStack output = (ItemStack) copy.platformItem();
        output.editMeta(meta -> { meta.getPersistentDataContainer().remove(COOKED); meta.getPersistentDataContainer().remove(COOKED_STACKS); });
        write(output, raw(recorded), creator,plugin);
        if (!customLore.isEmpty()) {
            var lore = new ArrayList<>(Objects.requireNonNull(output.getItemMeta().lore())); lore.addAll(customLore);
            output.editMeta(meta -> meta.lore(lore));
        }
        return output;
    }

    private static List<ItemStack> read(ItemStack stack, NamespacedKey key) {
        byte[] data = stack.getPersistentDataContainer().get(key, PersistentDataType.BYTE_ARRAY);
        if (data == null) return List.of();
        if (data.length > 2_097_152) throw new IllegalArgumentException("Skewer ingredient data is too large");
        // Validate the array count before deserializing: the native format allocates from this header.
        if (data.length < 5) throw new IllegalArgumentException("Invalid skewer ingredient header");
        var buffer = java.nio.ByteBuffer.wrap(data);
        buffer.get();
        int count = buffer.getInt();
        if (count < 0 || count > 3) throw new IllegalArgumentException("Invalid skewer ingredient count");
        for (int i = 0; i < count; i++) {
            if (buffer.remaining() < 4) throw new IllegalArgumentException("Truncated skewer ingredient");
            int length = buffer.getInt();
            if (length < 0 || length > buffer.remaining()) throw new IllegalArgumentException("Invalid skewer ingredient length");
            buffer.position(buffer.position() + length);
        }
        if (buffer.hasRemaining()) throw new IllegalArgumentException("Unexpected skewer ingredient data");
        return Arrays.stream(ItemStack.deserializeItemsFromBytes(data)).filter(item -> item != null && !item.isEmpty()).map(ItemStack::asOne).toList();
    }
    public static List<ItemStack> raw(ItemStack stack) {
        return read(stack, STACKS);
    }
    public static List<ItemStack> effective(ItemStack stack) {
        List<ItemStack> values = cooked(stack) ? read(stack, COOKED_STACKS) : List.of();
        return values.isEmpty() ? raw(stack) : values;
    }
    public record VisualIngredients(List<ItemStack> ingredients,boolean hasCooked) { }
    public static VisualIngredients visualIngredients(ItemStack stack,int stage){var cooked=read(stack,COOKED_STACKS);return new VisualIngredients((stage>=4||cooked(stack))&&!cooked.isEmpty()?cooked:raw(stack),!cooked.isEmpty());}
    public static int[] variants(ItemStack stack){int[] values=stack.getPersistentDataContainer().get(VARIANTS,PersistentDataType.INTEGER_ARRAY);if(values==null)return new int[0];if(values.length>3||Arrays.stream(values).anyMatch(value->value<0||value>9))throw new IllegalArgumentException("Invalid skewer variants");return values;}
    public static void threadingVariants(ItemStack from,ItemStack to,int count) {
        if(count<1||count>3)throw new IllegalArgumentException("Invalid skewer ingredient count");int[] old=variants(from),next=new int[count];
        for(int i=0;i<count;i++)next[i]=i<old.length?old[i]:4+java.util.concurrent.ThreadLocalRandom.current().nextInt(6);
        to.editMeta(meta->meta.getPersistentDataContainer().set(VARIANTS,PersistentDataType.INTEGER_ARRAY,next));
    }
    public static void ensureCooked(ItemStack stack,KaleidoscopeGrillingPlugin plugin) {
        if(!secret(stack)||!read(stack,COOKED_STACKS).isEmpty())return;
        var cooked=raw(stack).stream().map(plugin.skewers()::smoke).toList();if(cooked.isEmpty())return;byte[] encoded=ItemStack.serializeItemsAsBytes(cooked);
        if(encoded.length>2_097_152)throw new IllegalArgumentException("Cooked skewer data is too large");stack.editMeta(meta->meta.getPersistentDataContainer().set(COOKED_STACKS,PersistentDataType.BYTE_ARRAY,encoded));
    }
    public static void write(ItemStack stack, List<ItemStack> ingredients, Player creator,KaleidoscopeGrillingPlugin plugin) {
        if (ingredients.isEmpty() || ingredients.size() > 3) throw new IllegalArgumentException("A skewer holds 1..3 ingredients");
        byte[] serialized = ItemStack.serializeItemsAsBytes(ingredients.stream().map(ItemStack::asOne).toList());
        if (serialized.length > 2_097_152) throw new IllegalArgumentException("Skewer ingredient data is too large");
        stack.editMeta(meta -> {
            var data = meta.getPersistentDataContainer();
            data.set(STACKS, PersistentDataType.BYTE_ARRAY, serialized);
            if (creator != null) {
                data.set(CREATOR, PersistentDataType.STRING, creator.getName());
                data.set(CREATOR_UUID, PersistentDataType.STRING, creator.getUniqueId().toString());
            }
        });
        updateFood(stack);
        plugin.skewerVisuals().apply(stack);
    }
    public static void copy(ItemStack from, ItemStack to, boolean cook, KaleidoscopeGrillingPlugin plugin) {
        var generated = to.getItemMeta().getPersistentDataContainer();
        com.dirges.kaleidoscope.runtime.util.ItemData.edit(to,data -> from.getPersistentDataContainer().copyTo(data, false));
        if(failed(to))com.dirges.kaleidoscope.runtime.util.ItemData.edit(to,data->data.set(FAILED_SOURCE,PersistentDataType.STRING,secret(from)?"custom":Items.id(from)));
        // Optional malformed visual data must not prevent returning the real food when a grill breaks.
        try{int[] variants=variants(from);if(variants.length>0)to.editMeta(meta->meta.getPersistentDataContainer().set(VARIANTS,PersistentDataType.INTEGER_ARRAY,variants));}catch(IllegalArgumentException invalid){ }
        List<ItemStack> ingredients = raw(from);
        if (ingredients.isEmpty() && plugin.skewers().raw(Items.id(from))) ingredients = plugin.skewers().display(Items.id(from));
        if (!ingredients.isEmpty()) write(to, ingredients, null,plugin);
        to.editMeta(meta -> {
            for (NamespacedKey key : List.of(CREATOR, CREATOR_UUID)) {
                String value = from.getPersistentDataContainer().get(key, PersistentDataType.STRING);
                if (value != null) meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, value);
            }
        });
        if (cook && secret(to)) {
            var existing=read(from,COOKED_STACKS);List<ItemStack> cookedIngredients = existing.isEmpty()?ingredients.stream().map(plugin.skewers()::smoke).toList():existing;
            byte[] serialized = ItemStack.serializeItemsAsBytes(cookedIngredients);
            if(serialized.length>2_097_152)throw new IllegalArgumentException("Cooked skewer data is too large");
            to.editMeta(meta -> {
                meta.getPersistentDataContainer().set(COOKED, PersistentDataType.BYTE, (byte) 1);
                meta.getPersistentDataContainer().set(COOKED_STACKS, PersistentDataType.BYTE_ARRAY, serialized);
            });
        }
        // Source cooking merges generated result data over inherited raw data.
        if (!generated.isEmpty()) com.dirges.kaleidoscope.runtime.util.ItemData.edit(to,data -> generated.copyTo(data, true));
        updateFood(to);
        plugin.skewerVisuals().apply(to);
    }
    public static void updateFood(ItemStack stack) {
        if (!secret(stack)) return;
        List<ItemStack> raw = raw(stack);
        boolean duplicate = false;
        for (int i = 1; i < raw.size(); i++) for (int j = 0; j < i; j++) if (raw.get(i).isSimilar(raw.get(j))) duplicate = true;
        var food = SkewerFoodValues.combine(effective(stack), SkewerFoodComponents::food, duplicate, cooked(stack));
        var wrapped = ItemStackUtils.wrap(stack);
        wrapped.setJavaComponent("minecraft:food", Map.of("nutrition", food.nutrition(), "saturation", food.saturation(), "can_always_eat", true));
        stack.setItemMeta(((ItemStack) wrapped.platformItem()).getItemMeta());
        List<Component> lore = new ArrayList<>();
        for (ItemStack ingredient : raw) lore.add(Component.text("- ", NamedTextColor.GRAY).append(com.dirges.kaleidoscope.runtime.util.ItemData.name(ingredient)).decoration(TextDecoration.ITALIC, false));
        String creator = stack.getPersistentDataContainer().getOrDefault(CREATOR, PersistentDataType.STRING, "某个人");
        lore.add(Component.text("由 " + creator + " 亲手穿成的串", NamedTextColor.DARK_GRAY).decorate(TextDecoration.ITALIC));
        lore.add(Component.text(cooked(stack) ? "熟串" : "生串", cooked(stack) ? NamedTextColor.GOLD : NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false));
        if (duplicate) lore.add(Component.text("食材重复，营养有所降低", NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false));
        stack.editMeta(meta -> meta.lore(lore));
    }
    public static void stripMergeIgnored(ItemStack stack) {
        String creator = stack.getPersistentDataContainer().has(CREATOR, PersistentDataType.STRING) ? stack.getPersistentDataContainer().get(CREATOR, PersistentDataType.STRING) : "某个人";
        int authorLine = secret(stack) ? raw(stack).size() : -1;
        Component expected = Component.text("由 " + creator + " 亲手穿成的串", NamedTextColor.DARK_GRAY).decorate(TextDecoration.ITALIC);
        stack.editMeta(meta -> {
            var lore = meta.lore();
            if (lore != null && authorLine >= 0 && authorLine < lore.size() && lore.get(authorLine).equals(expected)) {
                lore = new ArrayList<>(lore); lore.remove(authorLine); meta.lore(lore);
            }
            meta.getPersistentDataContainer().remove(CREATOR); meta.getPersistentDataContainer().remove(CREATOR_UUID);
        });
    }
}
