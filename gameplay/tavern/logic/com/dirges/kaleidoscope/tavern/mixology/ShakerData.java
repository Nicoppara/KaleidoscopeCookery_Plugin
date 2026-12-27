package com.dirges.kaleidoscope.tavern.mixology;

import com.dirges.kaleidoscope.runtime.util.Items;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;
import com.dirges.kaleidoscope.runtime.item.component.Components;
import com.dirges.kaleidoscope.runtime.item.component.Consumable;
import com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes;
import com.dirges.kaleidoscope.runtime.item.component.ItemUseAnimation;

/** Full ingredient stacks and the undelivered result travel with the shaker item. */
public final class ShakerData {
    private static final NamespacedKey STORAGE = key("shaker_stacks"), RESULT = key("shaker_result");
    private static final int LIMIT = 2_097_152;
    private static final String LORE_MARKER="kaleidoscope_tavern:shaker_contents";
    public record Stamp(byte[] storage,byte[] result){
        public Stamp {if(storage!=null&&storage.length>LIMIT||result!=null&&result.length>LIMIT)throw new IllegalArgumentException("Shaker data is too large");storage=storage==null?null:storage.clone();result=result==null?null:result.clone();}
        public boolean same(Stamp other){return Arrays.equals(storage,other.storage)&&Arrays.equals(result,other.result);}
    }
    private ShakerData() { }
    private static NamespacedKey key(String key) { return new NamespacedKey("kaleidoscope_tavern", key); }
    public static boolean shaker(ItemStack item) { return Items.id(item).equals("kaleidoscope_tavern:shaker"); }
    public static Stamp stamp(ItemStack item){var data=item.getPersistentDataContainer();return new Stamp(data.get(STORAGE,PersistentDataType.BYTE_ARRAY),data.get(RESULT,PersistentDataType.BYTE_ARRAY));}
    public static List<ItemStack> ingredients(ItemStack shaker) {
        byte[] bytes = shaker.getPersistentDataContainer().get(STORAGE, PersistentDataType.BYTE_ARRAY);
        if (bytes == null) return List.of();
        if (bytes.length > LIMIT || bytes.length < 5) throw new IllegalArgumentException("Invalid shaker data size");
        var buffer = java.nio.ByteBuffer.wrap(bytes); buffer.get(); int count = buffer.getInt();
        if (count < 0 || count > 3) throw new IllegalArgumentException("Invalid shaker ingredient count");
        for (int i = 0; i < count; i++) {
            if (buffer.remaining() < 4) throw new IllegalArgumentException("Truncated shaker ingredient");
            int length = buffer.getInt();
            if (length < 0 || length > buffer.remaining()) throw new IllegalArgumentException("Invalid shaker ingredient length");
            buffer.position(buffer.position() + length);
        }
        if (buffer.hasRemaining()) throw new IllegalArgumentException("Unexpected shaker ingredient bytes");
        List<ItemStack> result = Arrays.stream(ItemStack.deserializeItemsFromBytes(bytes)).map(item -> {
            if (item == null || item.isEmpty()) throw new IllegalArgumentException("Empty shaker ingredient");
            return item.asOne();
        }).toList();
        return List.copyOf(result);
    }
    public static ItemStack result(ItemStack shaker) {
        byte[] data = shaker.getPersistentDataContainer().get(RESULT, PersistentDataType.BYTE_ARRAY);
        if (data == null) return null;
        if (data.length == 0 || data.length > LIMIT) throw new IllegalArgumentException("Invalid shaker result size");
        ItemStack result = ItemStack.deserializeBytes(data);
        if (result.isEmpty()) throw new IllegalArgumentException("Empty shaker result");
        return result.asOne();
    }
    public static void write(ItemStack shaker, List<ItemStack> ingredients, ItemStack result, CocktailIngredients definitions, int minimum) {
        if (ingredients.size() > 3 || ingredients.stream().anyMatch(item -> item == null || item.isEmpty())) throw new IllegalArgumentException("Invalid shaker inventory");
        byte[] storage = ItemStack.serializeItemsAsBytes(ingredients.stream().map(ItemStack::asOne).toList());
        byte[] output = result == null ? null : result.asOne().serializeAsBytes();
        if (storage.length > LIMIT || output != null && output.length > LIMIT) throw new IllegalArgumentException("Shaker data is too large");
        List<Component> lore=mergeLore(shaker.getItemMeta().lore(),lines(ingredients,result,definitions));
        shaker.editMeta(meta -> {
            var data = meta.getPersistentDataContainer();
            
            if (ingredients.isEmpty()) data.remove(STORAGE); else data.set(STORAGE, PersistentDataType.BYTE_ARRAY, storage);
            if (output == null) data.remove(RESULT); else data.set(RESULT, PersistentDataType.BYTE_ARRAY, output);
            meta.lore(lore);
        });
        updateUse(shaker, result == null && ingredients.size() >= minimum);
    }

    // A consumable on an empty cup lets the client predict shaking before placement is confirmed.
    static boolean updateUse(ItemStack shaker, boolean ready) {
        if (Components.has(shaker, DataComponentTypes.CONSUMABLE) == ready) return false;
        if (ready) {
            Components.set(shaker, DataComponentTypes.CONSUMABLE, Consumable.consumable()
                    .consumeSeconds(3600f).animation(ItemUseAnimation.NONE).hasConsumeParticles(false)
                    .sound(net.kyori.adventure.key.Key.key("minecraft:intentionally_empty")).build());
        } else {
            Components.unset(shaker, DataComponentTypes.CONSUMABLE);
        }
        return true;
    }

    public static boolean repairUse(ItemStack shaker, int minimum) {
        var data = shaker.getPersistentDataContainer();
        boolean ready = false;
        if (!data.has(RESULT) && data.has(STORAGE, PersistentDataType.BYTE_ARRAY)) {
            try {
                ready = ingredients(shaker).size() >= minimum;
            } catch (IllegalArgumentException invalid) {
                // Preserve malformed contents without enabling use.
            }
        }
        return updateUse(shaker, ready);
    }
    private static List<Component> lines(List<ItemStack> ingredients,ItemStack result,CocktailIngredients definitions){
        List<Component> lines=new ArrayList<>();
        if(result!=null)lines.add(line(com.dirges.kaleidoscope.runtime.util.ItemData.name(result),-1));
        else for(var ingredient:ingredients){var definition=definitions==null?null:definitions.get(Items.id(ingredient));lines.add(line(com.dirges.kaleidoscope.runtime.util.ItemData.name(ingredient),definition==null?-1:definition.color()));}
        return lines;
    }
    static Component line(Component name,int color){return Component.text("▶ ",NamedTextColor.GRAY).append(name.color(color<0?NamedTextColor.GRAY:net.kyori.adventure.text.format.TextColor.color(color))).decoration(TextDecoration.ITALIC,false).insertion(LORE_MARKER);}
    static List<Component> mergeLore(List<Component> current,List<Component> generated){
        var extra=current==null?new ArrayList<Component>():new ArrayList<>(current);
        extra.removeIf(line->LORE_MARKER.equals(line.insertion()));
        var result=new ArrayList<>(generated);result.addAll(extra);return List.copyOf(result);
    }
}
