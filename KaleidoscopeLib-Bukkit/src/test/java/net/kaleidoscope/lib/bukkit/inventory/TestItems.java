package net.kaleidoscope.lib.bukkit.inventory;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.inventory.*;
import org.mockito.MockedStatic;

/** Bukkit-free items: tests exercise allocation/commit rules without an ItemFactory. */
public final class TestItems {
    private TestItems() { }
    public static ItemStack item(Material type,int amount){return new PlainItem(type,amount);}
    public static void emptyStacks(MockedStatic<Bukkit> bukkit){
        var unsafe=mock(UnsafeValues.class);when(unsafe.createEmptyStack()).thenAnswer(call->item(Material.AIR,0));bukkit.when(Bukkit::getUnsafe).thenReturn(unsafe);
    }
    public static List<ItemStack> empty(){var slots=new ArrayList<ItemStack>();for(int i=0;i<41;i++)slots.add(null);return slots;}
    public static PlayerInventory inventory(List<ItemStack> slots){
        var inventory=mock(PlayerInventory.class);
        when(inventory.getItem(anyInt())).thenAnswer(call->slots.get(call.getArgument(0)));
        doAnswer(call->{slots.set(call.getArgument(0),call.getArgument(1));return null;}).when(inventory).setItem(anyInt(),nullable(ItemStack.class));
        return inventory;
    }
    private static final class PlainItem extends ItemStack {
        private final Material type;
        private int amount;
        PlainItem(Material type,int amount){super();this.type=type;this.amount=amount;}
        @Override public Material getType(){return type;}
        @Override public int getAmount(){return amount;}
        @Override public void setAmount(int value){amount=value;}
        @Override public ItemStack asQuantity(int value){return new PlainItem(type,value);}
        @Override public boolean isEmpty(){return amount<=0||type==Material.AIR||type==Material.CAVE_AIR||type==Material.VOID_AIR;}
        @Override public ItemStack clone(){return new PlainItem(getType(),getAmount());}
        @Override public int getMaxStackSize(){return 64;}
        @Override public boolean isSimilar(ItemStack other){return other!=null&&getType()==other.getType();}
        @Override public boolean equals(Object other){return other instanceof ItemStack item&&isSimilar(item)&&getAmount()==item.getAmount();}
        @Override public int hashCode(){return Objects.hash(getType(),getAmount());}
    }
}
