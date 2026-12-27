package com.dirges.kaleidoscope.grilling.skewers;

import java.lang.invoke.*;
import java.util.List;
import java.util.function.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Re-send only projected slots through vanilla's synchronizer/state counter, without inventory writes. */
final class NativeRecipeMenu {
    private static final MethodHandle HANDLE,MENU,SLOTS,SYNC,STACK,CARRIED,SEND_SLOT,SEND_CARRIED,ITEM;
    private static final Object PAPER;
    static{try{
        var lookup=MethodHandles.lookup();Class<?> craft=Class.forName("org.bukkit.craftbukkit.entity.CraftPlayer"),player=Class.forName("net.minecraft.server.level.ServerPlayer"),menu=Class.forName("net.minecraft.world.inventory.AbstractContainerMenu"),slot=Class.forName("net.minecraft.world.inventory.Slot"),stack=Class.forName("net.minecraft.world.item.ItemStack"),sync=Class.forName("net.minecraft.world.inventory.ContainerSynchronizer");
        HANDLE=lookup.unreflect(craft.getMethod("getHandle")).asType(MethodType.methodType(Object.class,Object.class));
        MENU=lookup.unreflectGetter(player.getField("containerMenu")).asType(MethodType.methodType(Object.class,Object.class));
        SLOTS=lookup.unreflectGetter(menu.getField("slots")).asType(MethodType.methodType(List.class,Object.class));
        var synchronizer=menu.getDeclaredField("synchronizer");synchronizer.setAccessible(true);SYNC=lookup.unreflectGetter(synchronizer).asType(MethodType.methodType(Object.class,Object.class));
        STACK=lookup.unreflect(slot.getMethod("getItem")).asType(MethodType.methodType(Object.class,Object.class));
        ITEM=lookup.unreflect(stack.getMethod("getItem")).asType(MethodType.methodType(Object.class,Object.class));PAPER=Class.forName("net.minecraft.world.item.Items").getField("PAPER").get(null);
        CARRIED=lookup.unreflect(menu.getMethod("getCarried")).asType(MethodType.methodType(Object.class,Object.class));
        SEND_SLOT=lookup.unreflect(sync.getMethod("sendSlotChange",menu,int.class,stack)).asType(MethodType.methodType(void.class,Object.class,Object.class,int.class,Object.class));
        SEND_CARRIED=lookup.unreflect(sync.getMethod("sendCarriedChange",menu,stack)).asType(MethodType.methodType(void.class,Object.class,Object.class,Object.class));
    }catch(ReflectiveOperationException error){throw new IllegalStateException("Unsupported native recipe menu synchronizer",error);}}
    private NativeRecipeMenu(){ }
    static void verify(){ }
    static boolean refresh(Player viewer,Predicate<ItemStack> animated,BooleanSupplier active){
        try{if(!active.getAsBoolean())return false;Object actor=HANDLE.invokeExact((Object)viewer),menu=MENU.invokeExact(actor);return refresh(menu,animated,()->{
            try{return active.getAsBoolean()&&(Object)HANDLE.invokeExact((Object)viewer)==actor&&(Object)MENU.invokeExact(actor)==menu;}catch(Throwable error){throw failure(error);}
        });}catch(Throwable error){throw failure(error);}
    }
    static boolean refresh(Object menu,Predicate<ItemStack> animated,BooleanSupplier current){
        try{
            if(!current.getAsBoolean())return false;Object sync=SYNC.invokeExact(menu);if(sync==null)return false;List<?> slots=(List<?>)SLOTS.invokeExact(menu);
            for(int index=0;index<slots.size();index++){
                if(!current.getAsBoolean())return false;Object stack=STACK.invokeExact(slots.get(index));
                if((Object)ITEM.invokeExact(stack)==PAPER&&animated.test(com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().mirrorItem(stack))){if(!current.getAsBoolean())return false;SEND_SLOT.invokeExact(sync,menu,index,stack);}
            }
            if(!current.getAsBoolean())return false;Object carried=CARRIED.invokeExact(menu);
            if((Object)ITEM.invokeExact(carried)==PAPER&&animated.test(com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().mirrorItem(carried))){if(!current.getAsBoolean())return false;SEND_CARRIED.invokeExact(sync,menu,carried);}
            return current.getAsBoolean();
        }catch(Throwable error){throw failure(error);}
    }
    private static RuntimeException failure(Throwable error){if(error instanceof Error fatal)throw fatal;return error instanceof RuntimeException runtime?runtime:new IllegalStateException("Cannot refresh animated recipe slots",error);}
}
