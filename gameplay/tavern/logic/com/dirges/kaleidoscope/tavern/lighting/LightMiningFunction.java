package com.dirges.kaleidoscope.tavern.lighting;

import java.lang.reflect.*;
import net.momirealms.craftengine.core.plugin.context.*;
import net.momirealms.craftengine.core.plugin.context.function.Function;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.registry.*;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.ResourceKey;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** The registered CE function resolves the current plugin instance across loader lifetimes. */
public final class LightMiningFunction implements Function<Context> {
    public static final String ID="kaleidoscope_tavern:mine_light";
    private static final ClassValue<Method> BEGIN=new ClassValue<>(){@Override protected Method computeValue(Class<?> type){try{return type.getMethod("mineStringLight",Player.class,net.momirealms.craftengine.core.entity.furniture.Furniture.class,boolean.class);}catch(NoSuchMethodException error){throw new IllegalStateException("Missing lamp mining entry point",error);}}};
    private final String owner;
    private LightMiningFunction(String owner){this.owner=owner;}
    @Override public void run(Context context){
        var event=context.getOptionalParameter(DirectContextParameters.EVENT);if(event.isEmpty()||event.get().isCancelled())return;
        var player=context.getOptionalParameter(DirectContextParameters.PLAYER);var furniture=context.getOptionalParameter(DirectContextParameters.FURNITURE);if(player.isEmpty()||furniture.isEmpty())return;
        var plugin=net.kaleidoscope.lib.api.runtime.ModulePlugin.find(owner);if(plugin==null||!plugin.isEnabled()){event.get().setCancelled(true);return;}
        try{if(Boolean.TRUE.equals(BEGIN.get(plugin.getClass()).invoke(plugin,(Player)player.get().platformPlayer(),furniture.get(),context.getOptionalParameter(DirectContextParameters.HIT_TIMES).isEmpty())))event.get().setCancelled(true);}
        catch(InvocationTargetException error){event.get().setCancelled(true);if(error.getCause() instanceof RuntimeException cause)throw cause;throw new IllegalStateException("Lamp mining entry failed",error.getCause());}
        catch(ReflectiveOperationException error){event.get().setCancelled(true);throw new IllegalStateException("Cannot invoke lamp mining entry",error);}
        catch(RuntimeException|LinkageError error){event.get().setCancelled(true);throw error;}
    }
    @SuppressWarnings("unchecked") public static void register(String owner){
        var id=Key.of(ID);if(BuiltInRegistries.COMMON_FUNCTION_TYPE.getValue(id)!=null)return;
        for(var type:LightMiningFunction.class.getDeclaredClasses()){type.getDeclaredConstructors();type.getDeclaredMethods();}
        var function=new CommonFunctionType<LightMiningFunction>(id,section->new LightMiningFunction(owner));
        ((WritableRegistry<CommonFunctionType<? extends Function<Context>>>)BuiltInRegistries.COMMON_FUNCTION_TYPE).register(ResourceKey.create(Registries.COMMON_FUNCTION_TYPE.location(),id),function);
    }
}
