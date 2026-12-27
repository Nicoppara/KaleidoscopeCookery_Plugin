package net.kaleidoscope.lib.nms.v26_3;

import java.lang.reflect.Field;
import java.util.*;
import java.util.function.Supplier;
import it.unimi.dsi.fastutil.objects.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.world.level.material.*;
import org.bukkit.Bukkit;

/** Exact-version field access; only new holders and detached index snapshots are published. */
final class NativeRegistries {
    private NativeRegistries() { }
    static Field field(Class<?> type,String name){try{var field=type.getDeclaredField(name);field.setAccessible(true);return field;}catch(ReflectiveOperationException failure){throw new IllegalStateException(failure);}}
    static Object read(Field field,Object owner){try{return field.get(owner);}catch(IllegalAccessException failure){throw new IllegalStateException(failure);}}
    static void write(Field field,Object owner,Object value){try{field.set(owner,value);}catch(IllegalAccessException failure){throw new IllegalStateException(failure);}}
    static final class Snapshot<T> {
        final MappedRegistry<T> registry;
        final Map<Field,Object> before=new LinkedHashMap<>();
        final ObjectList<Holder.Reference<T>> ids;
        final Reference2IntMap<T> numbers;
        final Map<ResourceKey<T>,Holder.Reference<T>> keys;
        final Map<net.minecraft.resources.Identifier,Holder.Reference<T>> names;
        final Map<T,Holder.Reference<T>> values;
        final Map<ResourceKey<T>,RegistrationInfo> infos;
        @SuppressWarnings("unchecked") Snapshot(MappedRegistry<T> registry){
            this.registry=registry;if(!Boolean.TRUE.equals(read(field(MappedRegistry.class,"frozen"),registry)))throw new IllegalStateException("Registry must be frozen");
            for(String name:List.of("byId","toId","byKey","byLocation","byValue","registrationInfos","componentLookup")){var field=field(MappedRegistry.class,name);before.put(field,read(field,registry));}
            ids=new ObjectArrayList<>((ObjectList<Holder.Reference<T>>)value("byId"));numbers=new Reference2IntOpenHashMap<>((Reference2IntMap<T>)value("toId"));numbers.defaultReturnValue(-1);
            keys=new HashMap<>((Map<ResourceKey<T>,Holder.Reference<T>>)value("byKey"));names=new HashMap<>((Map<net.minecraft.resources.Identifier,Holder.Reference<T>>)value("byLocation"));
            values=new IdentityHashMap<>((Map<T,Holder.Reference<T>>)value("byValue"));infos=new IdentityHashMap<>((Map<ResourceKey<T>,RegistrationInfo>)value("registrationInfos"));
        }
        Object value(String name){return before.entrySet().stream().filter(e->e.getKey().getName().equals(name)).findFirst().orElseThrow().getValue();}
        void add(net.minecraft.resources.Identifier name,T value,Holder.Reference<T> holder){
            var key=ResourceKey.create(registry.key(),name);if(names.containsKey(name)||values.containsKey(value))throw new IllegalArgumentException("Duplicate native registry value: "+name);
            if(holder==null)holder=Holder.Reference.createStandAlone(registry,key);
            else write(field(Holder.Reference.class,"key"),holder,key);
            write(field(Holder.Reference.class,"value"),holder,value);write(field(Holder.Reference.class,"tags"),holder,Set.of());holder.bindComponents(net.minecraft.core.component.DataComponentMap.EMPTY);
            numbers.put(value,ids.size());ids.add(holder);keys.put(key,holder);names.put(name,holder);values.put(value,holder);infos.put(key,RegistrationInfo.BUILT_IN);
        }
        void commit(){
            for(var entry:before.entrySet())if(read(entry.getKey(),registry)!=entry.getValue())throw new IllegalStateException("Registry changed during preparation");
            write(field(MappedRegistry.class,"toId"),registry,numbers);write(field(MappedRegistry.class,"byValue"),registry,values);write(field(MappedRegistry.class,"registrationInfos"),registry,infos);
            write(field(MappedRegistry.class,"byId"),registry,ids);write(field(MappedRegistry.class,"componentLookup"),registry,new net.minecraft.core.component.DataComponentLookup<>(ids));
            write(field(MappedRegistry.class,"byKey"),registry,keys);write(field(MappedRegistry.class,"byLocation"),registry,names);java.lang.invoke.VarHandle.fullFence();
        }
        void rollback(){before.forEach((field,value)->write(field,registry,value));java.lang.invoke.VarHandle.fullFence();}
    }
}
