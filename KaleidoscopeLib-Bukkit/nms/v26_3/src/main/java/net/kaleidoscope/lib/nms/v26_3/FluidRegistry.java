package net.kaleidoscope.lib.nms.v26_3;

import static net.kaleidoscope.lib.nms.v26_3.NativeFields.*;
import java.util.*;
import java.util.function.Supplier;
import it.unimi.dsi.fastutil.objects.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.world.level.material.*;

/** Builds detached entries and publishes new index snapshots without mutating any existing holder. */
final class FluidRegistry {
    private FluidRegistry() { }
    @SuppressWarnings("unchecked")
    static synchronized Map<String,Object> register(String namespace,Supplier<Map<String,Object>> factory) {
        if(!namespace.matches("[a-z0-9_.-]+")||namespace.equals("minecraft"))throw new IllegalArgumentException("Invalid fluid namespace");
        var registry=(MappedRegistry<Fluid>)BuiltInRegistries.FLUID;
        var frozen=field(MappedRegistry.class,"frozen");
        var intrusive=field(MappedRegistry.class,"unregisteredIntrusiveHolders");
        if(!Boolean.TRUE.equals(read(frozen,registry))||read(intrusive,registry)!=null)throw new IllegalStateException("Native fluid registry is not frozen");
        Map<Fluid,Holder.Reference<Fluid>> created=new IdentityHashMap<>();
        Map<String,Object> definitions;
        // Fluid constructors request intrusive holders but do not touch the live registry's indexes.
        write(intrusive,registry,created);write(frozen,registry,false);
        try { definitions=Map.copyOf(factory.get()); }
        finally { write(frozen,registry,true);write(intrusive,registry,null); }
        if(definitions.isEmpty()||definitions.size()!=created.size())throw new IllegalArgumentException("Fluid factory must return every constructed fluid exactly once");
        var ids=new ObjectArrayList<Holder.Reference<Fluid>>((ObjectList<Holder.Reference<Fluid>>)read(field(MappedRegistry.class,"byId"),registry));
        var numeric=new Reference2IntOpenHashMap<Fluid>((Reference2IntMap<Fluid>)read(field(MappedRegistry.class,"toId"),registry));numeric.defaultReturnValue(-1);
        var keys=new HashMap<ResourceKey<Fluid>,Holder.Reference<Fluid>>((Map<ResourceKey<Fluid>,Holder.Reference<Fluid>>)read(field(MappedRegistry.class,"byKey"),registry));
        var locations=new HashMap<Identifier,Holder.Reference<Fluid>>((Map<Identifier,Holder.Reference<Fluid>>)read(field(MappedRegistry.class,"byLocation"),registry));
        var values=new IdentityHashMap<Fluid,Holder.Reference<Fluid>>((Map<Fluid,Holder.Reference<Fluid>>)read(field(MappedRegistry.class,"byValue"),registry));
        var infos=new IdentityHashMap<ResourceKey<Fluid>,RegistrationInfo>((Map<ResourceKey<Fluid>,RegistrationInfo>)read(field(MappedRegistry.class,"registrationInfos"),registry));
        var states=new IdMapper<FluidState>();Fluid.FLUID_STATE_REGISTRY.forEach(states::add);
        Set<Fluid> unique=Collections.newSetFromMap(new IdentityHashMap<>());
        for(String name:new TreeSet<>(definitions.keySet())) {
            if(!name.matches("[a-z0-9/._-]+"))throw new IllegalArgumentException("Invalid fluid key: "+name);
            if(!(definitions.get(name) instanceof Fluid fluid)||!unique.add(fluid))throw new IllegalArgumentException("Duplicate or invalid fluid factory value");
            var id=Identifier.fromNamespaceAndPath(namespace,name);var key=ResourceKey.create(Registries.FLUID,id);
            if(locations.containsKey(id))throw new IllegalArgumentException("Native fluid already registered: "+id);
            var holder=created.get(fluid);if(holder==null)throw new IllegalArgumentException("Fluid was not constructed inside the factory");
            try { var bind=Holder.Reference.class.getDeclaredMethod("bindKey",ResourceKey.class);bind.setAccessible(true);bind.invoke(holder,key); }
            catch(ReflectiveOperationException error){throw new IllegalStateException(error);}
            write(field(Holder.Reference.class,"tags"),holder,Set.of());holder.bindComponents(DataComponentMap.EMPTY);
            ids.add(holder);numeric.put(fluid,ids.size()-1);keys.put(key,holder);locations.put(id,holder);values.put(fluid,holder);infos.put(key,RegistrationInfo.BUILT_IN);
            for(var state:fluid.getStateDefinition().getPossibleStates()) {
                ((ca.spottedleaf.moonrise.patches.fluid.FluidFluidState)state).moonrise$initCaches();states.add(state);
            }
        }
        // Existing IDs remain stable while their immutable snapshots are replaced.
        write(field(IdMapper.class,"tToId"),Fluid.FLUID_STATE_REGISTRY,read(field(IdMapper.class,"tToId"),states));
        write(field(IdMapper.class,"idToT"),Fluid.FLUID_STATE_REGISTRY,read(field(IdMapper.class,"idToT"),states));
        write(field(IdMapper.class,"nextId"),Fluid.FLUID_STATE_REGISTRY,read(field(IdMapper.class,"nextId"),states));
        write(field(MappedRegistry.class,"toId"),registry,numeric);write(field(MappedRegistry.class,"byValue"),registry,values);
        write(field(MappedRegistry.class,"registrationInfos"),registry,infos);write(field(MappedRegistry.class,"byId"),registry,ids);
        write(field(MappedRegistry.class,"componentLookup"),registry,new DataComponentLookup<>(ids));
        write(field(MappedRegistry.class,"byKey"),registry,keys);write(field(MappedRegistry.class,"byLocation"),registry,locations);
        java.lang.invoke.VarHandle.fullFence();
        return definitions;
    }
}
