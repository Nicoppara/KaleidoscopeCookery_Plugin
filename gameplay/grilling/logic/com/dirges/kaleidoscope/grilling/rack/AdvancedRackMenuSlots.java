package com.dirges.kaleidoscope.grilling.rack;

import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.FixedValue;
import net.momirealms.craftengine.proxy.minecraft.world.inventory.AbstractContainerMenuProxy;
import java.lang.reflect.*;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** Protect display-only slots at the native layer as well as the Bukkit event boundary. */
public final class AdvancedRackMenuSlots {
    private record Binding(Constructor<?> constructor,Field container,Field index,Field x,Field y,Method source){ }
    private static final class Native {private static final Binding BINDING=bind();}
    private static Binding bind(){try{
        Class<?> slot=Class.forName("net.minecraft.world.inventory.Slot"),container=Class.forName("net.minecraft.world.Container"),player=Class.forName("net.minecraft.world.entity.player.Player"),item=Class.forName("net.minecraft.world.item.ItemStack");
        String name="com.dirges.kaleidoscope.grilling.menu.ReadOnlyRackSlot";Class<?> readonly;
        try{readonly=Class.forName(name,false,slot.getClassLoader());}catch(ClassNotFoundException absent){readonly=create(slot,player,item,item.getField("EMPTY").get(null),name).load(slot.getClassLoader(),com.dirges.kaleidoscope.runtime.util.BridgeBytecode.SERVER).getLoaded();}
        return new Binding(readonly.getConstructor(container,int.class,int.class,int.class),slot.getField("container"),slot.getField("index"),slot.getField("x"),slot.getField("y"),slot.getMethod("getContainerSlot"));
    }catch(ReflectiveOperationException error){throw new ExceptionInInitializerError(error);}}
    static DynamicType.Unloaded<?> create(Class<?> slot,Class<?> player,Class<?> item,Object empty,String name){return new ByteBuddy().subclass(slot).name(name)
            .method(named("mayPlace").and(takesArguments(item)).or(named("mayPickup").and(takesArguments(player)))).intercept(FixedValue.value(false))
            .method(named("isFake").and(takesArguments(0))).intercept(FixedValue.value(true))
            .method(named("safeClone").and(takesArguments(player))).intercept(FixedValue.reference(empty)).make();}
    private AdvancedRackMenuSlots(){ }
    public static void protect(Object menu){
        var slots=AbstractContainerMenuProxy.INSTANCE.getSlots(menu);if(slots.size()!=RackMenuSlots.SIZE+36)throw new IllegalStateException("Unexpected rack menu slot count");
        var nativeSlot=Native.BINDING;
        try{for(int raw=0;raw<RackMenuSlots.SIZE;raw++)if(RackMenuSlots.readonly(raw)){
            Object old=slots.get(raw),guarded=nativeSlot.constructor.newInstance(nativeSlot.container.get(old),(int)nativeSlot.source.invoke(old),nativeSlot.x.getInt(old),nativeSlot.y.getInt(old));nativeSlot.index.setInt(guarded,nativeSlot.index.getInt(old));slots.set(raw,guarded);
        }}catch(ReflectiveOperationException error){throw new IllegalStateException("Cannot protect rack preview slots",error);}
    }
}
