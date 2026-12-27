package com.dirges.kaleidoscope.grilling.rack;

import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes;
import com.dirges.kaleidoscope.runtime.item.component.ItemContainerContents;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;

public final class AdvancedRackData {
    public static final String ID="kaleidoscope_grilling:advanced_rack";
    private static final NamespacedKey FILTERS=new NamespacedKey("kaleidoscope_grilling","rack_filters");
    private static final NamespacedKey VERSION=new NamespacedKey("kaleidoscope_grilling","rack_version");
    private static final NamespacedKey LORE_LINES=new NamespacedKey("kaleidoscope_grilling","rack_lore_lines");
    public record Contents(List<ItemStack> items,List<ItemStack> filters) {
        public Contents {items=copy(items);filters=copy(filters);if(items.size()!=RackSlotPolicy.SIZE||filters.size()!=RackSlotPolicy.SIZE||filters.stream().anyMatch(item->item.getAmount()>1))throw new IllegalArgumentException("Invalid rack contents");}
    }
    private AdvancedRackData(){ }
    private static List<ItemStack> copy(List<ItemStack> items){return items.stream().map(item->item==null||item.isEmpty()?ItemStack.empty():item.clone()).toList();}
    public static Contents empty(){return new Contents(Collections.nCopies(9,ItemStack.empty()),Collections.nCopies(9,ItemStack.empty()));}
    public static Contents read(ItemStack stack) {
        if(!Items.id(stack).equals(ID)||stack.getAmount()!=1)throw new IllegalArgumentException("Expected one rack");
        var data=stack.getPersistentDataContainer();
        if(!data.has(VERSION)){if(com.dirges.kaleidoscope.runtime.item.component.Components.has(stack,DataComponentTypes.CONTAINER))throw new IllegalArgumentException("Rack container has no version");return empty();}
        if(!Integer.valueOf(1).equals(data.get(VERSION,PersistentDataType.INTEGER)))throw new IllegalArgumentException("Unknown rack item version");
        var stored=com.dirges.kaleidoscope.runtime.item.component.Components.get(stack,DataComponentTypes.CONTAINER);byte[] bytes=data.get(FILTERS,PersistentDataType.BYTE_ARRAY);
        if(stored==null||bytes==null||bytes.length>2_097_152||stack.serializeAsBytes().length>2_097_152)throw new IllegalArgumentException("Invalid packed rack data");
        var items=new ArrayList<>(stored.contents());if(items.size()>9)throw new IllegalArgumentException("Too many rack cells");while(items.size()<9)items.add(ItemStack.empty());
        return new Contents(items,Arrays.asList(ItemStack.deserializeItemsFromBytes(bytes)));
    }
    public static ItemStack write(ItemStack base,Contents contents) {
        ItemStack result=base.asOne();com.dirges.kaleidoscope.runtime.item.component.Components.set(result,DataComponentTypes.CONTAINER,ItemContainerContents.containerContents(contents.items));
        byte[] filters=ItemStack.serializeItemsAsBytes(contents.filters);
        result.editMeta(meta->{meta.getPersistentDataContainer().set(VERSION,PersistentDataType.INTEGER,1);meta.getPersistentDataContainer().set(FILTERS,PersistentDataType.BYTE_ARRAY,filters);
            var lore=new ArrayList<Component>();var previous=meta.lore();int start=-1;int oldLines=meta.getPersistentDataContainer().getOrDefault(LORE_LINES,PersistentDataType.INTEGER,0);
            if(previous!=null&&oldLines>0&&oldLines<=10)for(int i=0;i+oldLines<=previous.size();i++)if(previous.get(i) instanceof net.kyori.adventure.text.TranslatableComponent line&&line.key().equals("tooltip.kaleidoscope_grilling.advanced_rack.saved_contents")){start=i;break;}
            if(previous!=null){if(start<0)lore.addAll(previous);else{lore.addAll(previous.subList(0,start));lore.addAll(previous.subList(start+oldLines,previous.size()));}}
            int customLines=lore.size();
            boolean any=false;for(int i=0;i<9;i++)if(!contents.items.get(i).isEmpty()||!contents.filters.get(i).isEmpty())any=true;
            if(any){lore.add(Component.translatable("tooltip.kaleidoscope_grilling.advanced_rack.saved_contents").color(NamedTextColor.GRAY));
                for(int i=0;i<9;i++){var item=contents.items.get(i);var shown=item.isEmpty()?contents.filters.get(i):item;if(!shown.isEmpty())lore.add(Component.text("- ",NamedTextColor.DARK_GRAY).append(com.dirges.kaleidoscope.runtime.util.ItemData.name(shown)).append(Component.text(" x "+item.getAmount())));}}
            meta.getPersistentDataContainer().set(LORE_LINES,PersistentDataType.INTEGER,lore.size()-customLines);
            meta.lore(lore.stream().map(line->line.decoration(TextDecoration.ITALIC,false)).toList());});
        if(result.serializeAsBytes().length>2_097_152)throw new IllegalArgumentException("Packed rack data is too large");return result;
    }
}
