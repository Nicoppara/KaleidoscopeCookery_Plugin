package com.dirges.kaleidoscope.runtime.item.component;
import java.util.*;
import org.bukkit.inventory.ItemStack;
public record ItemContainerContents(List<ItemStack> contents) {
    public ItemContainerContents{contents=contents.stream().map(ItemStack::clone).toList();}
    @Override public List<ItemStack> contents(){return contents.stream().map(ItemStack::clone).toList();}
    public static ItemContainerContents containerContents(List<ItemStack> items){return new ItemContainerContents(items);}
}
