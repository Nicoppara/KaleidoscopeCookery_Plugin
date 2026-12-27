package com.dirges.kaleidoscope.runtime.util;

import net.momirealms.craftengine.libraries.bytebuddy.dynamic.ClassFileLocator;

/** Plugin resource isolation does not expose JDK class files through the addon loader. */
public final class BridgeBytecode {
    // Match CraftEngine AgentBridge. Keep Byte Buddy's loaded type initializers for generated slots.
    public static final net.momirealms.craftengine.libraries.bytebuddy.dynamic.loading.ClassLoadingStrategy<ClassLoader> SERVER =
            (loader, types) -> {
                var loaded = new java.util.LinkedHashMap<net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription,Class<?>>();
                for(var entry:types.entrySet()){
                    var type=entry.getKey();
                    loaded.put(type,define(loader,type.getName(),entry.getValue()));
                }
                return loaded;
            };

    private static synchronized Class<?> define(ClassLoader loader,String name,byte[] bytes){
        if(!name.startsWith("com.dirges.kaleidoscope.") && !name.startsWith("net.kaleidoscope.lib.gameplayadapter."))
            throw new IllegalArgumentException("Unexpected bridge "+name);
        try{return Class.forName(name,false,loader);}
        catch(ClassNotFoundException missing){
            try{
                var define=net.momirealms.craftengine.core.util.ReflectionUtils.LOOKUP.findVirtual(
                        ClassLoader.class,"defineClass",java.lang.invoke.MethodType.methodType(
                                Class.class,String.class,byte[].class,int.class,int.class));
                return (Class<?>)define.invoke(loader,name,bytes,0,bytes.length);
            }catch(Throwable error){throw new IllegalStateException("Cannot load server bridge "+name,error);}
        }
    }
    private BridgeBytecode(){ }
    public static ClassFileLocator locator(ClassLoader plugin){return new ClassFileLocator.Compound(ClassFileLocator.ForClassLoader.of(plugin),ClassFileLocator.ForClassLoader.ofBootLoader(),ClassFileLocator.ForClassLoader.ofPlatformLoader());}
}
