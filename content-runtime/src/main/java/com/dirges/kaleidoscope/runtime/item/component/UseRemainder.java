package com.dirges.kaleidoscope.runtime.item.component;
import org.bukkit.inventory.ItemStack;
public record UseRemainder(ItemStack transformInto) {
    public UseRemainder{transformInto=transformInto.clone();}
    @Override public ItemStack transformInto(){return transformInto.clone();}
}
