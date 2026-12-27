package com.dirges.kaleidoscope.runtime.plugin;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.kaleidoscope.lib.api.ModuleContext;

/** Reads plain module definitions; Lib selects the native registrar for the running server. */
public final class NativeDefinitions {
    private NativeDefinitions() { }
    public static void register(ModuleContext context) {
        var tags=read(context);tags.keySet().removeIf(path->path.contains("/advancement/"));
        context.nativeContent().registerResources(tags);
    }
    public static void advancements(ModuleContext context) {
        advancements(context, player -> {});
    }
    public static void advancements(ModuleContext context, java.util.function.Consumer<org.bukkit.entity.Player> ready) {
        var definitions=read(context);definitions.keySet().removeIf(path->!path.contains("/advancement/"));
        if(definitions.isEmpty())return;
        var api=context.advancements();
        if(!api.available()){context.logger().warning("UltimateAdvancementAPI is not enabled; module advancements are unavailable.");return;}
        boolean imported = Set.of("nether", "end", "worldliquor", "chinesefood").contains(context.id());
        var triggers = imported ? new ItemAdvancements(api, definitions) : null;
        if (triggers != null) context.registerListener(triggers);
        var session=new java.util.concurrent.atomic.AtomicReference<net.kaleidoscope.lib.api.advancement.AdvancementService.Session>();
        var stale=new java.util.concurrent.atomic.AtomicBoolean(true);
        context.own(()->{var old=session.getAndSet(null);if(old!=null)old.close();});
        Runnable refresh=()->{
            if(!context.active()||!context.craftEngine().ready())return;
            if(!stale.getAndSet(false))return;
            var old=session.getAndSet(null);if(old!=null)old.close();
            session.set(api.registerDefinitions(definitions.keySet().iterator().next().split("/")[0],definitions, player -> {
                if (triggers != null) triggers.ready(player);
                ready.accept(player);
            }));
            context.logger().info("Registered "+definitions.size()+" UltimateAdvancementAPI definitions.");
        };
        context.craftEngine().onReload(()->{stale.set(true);context.scheduler().global(refresh);});
        var pending=new java.util.concurrent.atomic.AtomicReference<net.kaleidoscope.lib.api.scheduler.TaskHandle>();
        pending.set(context.scheduler().globalRepeating(1,10,()->{if(!context.craftEngine().ready())return;pending.get().cancel();refresh.run();}));
    }
    private static LinkedHashMap<String,String> read(ModuleContext context) {
        try (var index=context.resource("native-content/index.txt")) {
            if(index==null)throw new IOException("Missing native content index");
            var definitions=new LinkedHashMap<String,String>();
            for(String path:new String(index.readAllBytes(),StandardCharsets.UTF_8).lines().toList()) {
                if(path.isBlank())continue;
                if(path.startsWith("/")||path.contains("..")||path.contains("\\")||!path.endsWith(".json"))throw new IOException("Invalid native content path: "+path);
                try(var input=context.resource("native-content/"+path)) {
                    if(input==null)throw new IOException("Missing native content: "+path);
                    if(definitions.putIfAbsent(path,new String(input.readAllBytes(),StandardCharsets.UTF_8))!=null)throw new IOException("Duplicate native content: "+path);
                }
            }
            return definitions;
        }catch(IOException failure){throw new IllegalStateException("Cannot read "+context.id()+" native definitions",failure);}
    }
}
