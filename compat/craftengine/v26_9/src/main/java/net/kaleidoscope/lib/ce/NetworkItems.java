package net.kaleidoscope.lib.ce;

import java.lang.instrument.Instrumentation;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import net.kaleidoscope.lib.api.craftengine.NetworkItemProjection;
import net.momirealms.craftengine.bukkit.item.ModernNetworkItemHandler;
import net.momirealms.craftengine.core.item.*;
import net.momirealms.craftengine.core.item.network.*;
import net.momirealms.craftengine.core.item.network.encrypt.ItemCrypto;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.nbt.*;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.agent.ByteBuddyAgent;
import net.momirealms.craftengine.libraries.bytebuddy.agent.builder.*;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.*;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.loading.ClassLoadingStrategy;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.bytecode.assign.Assigner;
import org.bukkit.plugin.Plugin;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** CE 26.9's typed s2c pipeline, including encrypted restoration of every projected component. */
final class NetworkItems {
    record Entry(String id,int priority,NetworkItemProjection projection,Plugin host){ }
    private static volatile List<Entry> entries=List.of();
    private static Instrumentation agent;
    private static ResettableClassFileTransformer transformer;
    private static Class<?> dispatch;
    static boolean renderHasOffset(Object renderer){return false;}
    static ClassFileLocator dispatchLocator(ClassLoader loader){return new ClassFileLocator.Compound(ClassFileLocator.ForClassLoader.of(loader),ClassFileLocator.ForClassLoader.ofBootLoader());}
    static synchronized AutoCloseable register(Plugin host,String id,int priority,NetworkItemProjection projection){
        if(entries.stream().anyMatch(entry->entry.id.equals(id)))throw new IllegalArgumentException("Duplicate network projection: "+id);
        if(transformer==null)install();
        Entry entry=new Entry(id,priority,projection,host);var next=new ArrayList<>(entries);next.add(entry);next.sort(Comparator.comparingInt(Entry::priority).thenComparing(Entry::id));entries=List.copyOf(next);
        var closed=new java.util.concurrent.atomic.AtomicBoolean();
        return ()->{if(!closed.compareAndSet(false,true))return;synchronized(NetworkItems.class){
            var kept=new ArrayList<>(entries);kept.remove(entry);entries=List.copyOf(kept);
            if(entries.isEmpty())uninstall();
        }};
    }
    private static void install(){
        try{
            ClassLoader loader=ModernNetworkItemHandler.class.getClassLoader();String name=LegacyNetworkDispatch.class.getName();
            try{dispatch=Class.forName(name,false,loader);}catch(ClassNotFoundException absent){
                var locator=dispatchLocator(NetworkItems.class.getClassLoader());
                dispatch=new ByteBuddy().redefine(TypePool.Default.of(locator).describe(name).resolve(),locator).make().load(loader,ClassLoadingStrategy.Default.INJECTION).getLoaded();
            }
            agent = net.kaleidoscope.lib.api.runtime.SharedInstrumentation.require(ByteBuddyAgent.class);
            var failure=new AtomicReference<Throwable>();var applied=new java.util.concurrent.atomic.AtomicBoolean();
            transformer=new AgentBuilder.Default().disableClassFormatChanges().with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)
                .with(new AgentBuilder.Listener.Adapter(){
                    public void onError(String name,ClassLoader loader,net.momirealms.craftengine.libraries.bytebuddy.utility.JavaModule module,boolean loaded,Throwable error){failure.compareAndSet(null,error);}
                    public void onTransformation(net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription type,ClassLoader loader,net.momirealms.craftengine.libraries.bytebuddy.utility.JavaModule module,boolean loaded,DynamicType value){applied.set(true);}
                }).type(is(ModernNetworkItemHandler.class)).transform((builder,type,cl,module,domain)->builder.visit(Advice.to(ProjectionAdvice.class).on(named("s2c").and(takesArguments(Item.class,net.momirealms.craftengine.core.entity.player.Player.class,ItemPacketSource.class))))).installOn(agent);
            if(failure.get()!=null||!applied.get())throw new IllegalStateException("CE 26.9 network pipeline hook failed",failure.get());
            bind(NetworkItems::project);
        }catch(RuntimeException|LinkageError error){
            try{uninstall();}catch(RuntimeException cleanup){error.addSuppressed(cleanup);}
            throw new IllegalStateException("Cannot bind CE 26.9 network pipeline",error);
        }
    }
    private static void uninstall(){
        if(dispatch!=null)bind(null);
        if(transformer!=null){
            if(!transformer.reset(agent,AgentBuilder.RedefinitionStrategy.RETRANSFORMATION))throw new IllegalStateException("Cannot restore CE 26.9 network pipeline");
            transformer=null;
        }
    }
    private static void bind(BiFunction<String,Object[],Object> value){try{dispatch.getField("callback").set(null,value);}catch(ReflectiveOperationException error){throw new IllegalStateException(error);}}
    static Object project(String phase,Object[] values){
        if(phase.equals("enter")){
            var frame=new Frame((Item)values[0],(net.momirealms.craftengine.core.entity.player.Player)values[1],(ItemPacketSource)values[2],entries);
            frame.run(true);return new Object[]{frame.item,frame};
        }
        Frame frame=(Frame)values[0];if(frame==null)return values[1];
        @SuppressWarnings("unchecked") var result=(Optional<Item>)values[1];frame.item=result.orElse(frame.item);frame.run(false);
        if(!frame.changed)return result;
        if(frame.source.requireNetworkTag&&!frame.saved.isEmpty()){
            var current=frame.item.getComponentAsSparrowTag(Key.minecraft("custom_data"));CompoundTag custom=current instanceof CompoundTag tag?tag.copy():new CompoundTag();
            CompoundTag restore=ItemCrypto.decrypt(custom.get(NetworkItemHandler.NETWORK_ITEM_TAG));if(restore==null)restore=new CompoundTag();
            for(var entry:frame.saved.entrySet())restore.put(entry.getKey(),entry.getValue());
            custom.put(NetworkItemHandler.NETWORK_ITEM_TAG,ItemCrypto.encrypt(restore));frame.item.setSparrowTagComponent(Key.minecraft("custom_data"),custom);
        }
        return Optional.of(frame.item);
    }
    static final class Frame implements NetworkItemProjection.Snapshot {
        final Item original;final net.momirealms.craftengine.core.entity.player.Player player;final ItemPacketSource source;final List<Entry> pipeline;
        final Map<String,CompoundTag> saved=new LinkedHashMap<>();Item item;boolean changed;
        Frame(Item original,net.momirealms.craftengine.core.entity.player.Player player,ItemPacketSource source,List<Entry> pipeline){this.original=original.copy();this.item=original.copy();this.player=player;this.source=source;this.pipeline=pipeline;}
        public Object source(){return source;}
        public void saveComponent(String name){saved.computeIfAbsent(Key.of(name).asString(),key->{Key type=Key.of(name);Tag value=original.getComponentAsSparrowTag(type);return value==null?NetworkItemHandler.pack(NetworkItemHandler.Operation.REMOVE):NetworkItemHandler.pack(NetworkItemHandler.Operation.ADD,value.copy());});}
        public void saveComponentPatch(String name){saved.computeIfAbsent(Key.of(name).asString(),key->{
            Key type=Key.of(name);
            if(!original.hasComponent(type))return NetworkItemHandler.pack(NetworkItemHandler.Operation.REMOVE);
            if(!original.hasNonDefaultComponent(type))return NetworkItemHandler.pack(NetworkItemHandler.Operation.RESET);
            return NetworkItemHandler.pack(NetworkItemHandler.Operation.ADD,original.getComponentAsSparrowTag(type).copy());
        });}
        void run(boolean before){
            for(Entry entry:pipeline)if((entry.priority<0)==before){
                Item checkpoint=item;var previous=new LinkedHashMap<>(saved);var context=NetworkItemBuildContext.of(player,item.copy());
                try{if(entry.projection.apply(context,this)){item=context.item();changed=true;}else{item=checkpoint;saved.clear();saved.putAll(previous);}}
                catch(RuntimeException|LinkageError error){item=checkpoint;saved.clear();saved.putAll(previous);entry.host.getLogger().log(java.util.logging.Level.WARNING,"Network item projection failed: "+entry.id,error);}
            }
        }
    }
    public static class ProjectionAdvice {
        @Advice.OnMethodEnter public static Object enter(@Advice.Argument(value=0,readOnly=false,typing=Assigner.Typing.DYNAMIC) Object item,@Advice.Argument(1) Object player,@Advice.Argument(2) Object source){Object[] data=LegacyNetworkDispatch.enter(item,player,source);if(data==null)return null;item=data[0];return data[1];}
        @Advice.OnMethodExit public static void exit(@Advice.Enter Object frame,@Advice.Return(readOnly=false,typing=Assigner.Typing.DYNAMIC) Object result){result=LegacyNetworkDispatch.exit(frame,result);}
    }
}
