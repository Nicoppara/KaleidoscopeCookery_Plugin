package com.dirges.kaleidoscope.runtime.util;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kaleidoscope.lib.api.runtime.ModulePlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;

/** Old clients edit literal text in chat; 1.21.6+ keep the native multiline dialog. */
public final class BoardEditors implements Listener,AutoCloseable {
    // Couplet and scroll text always has a single input. Only boards have selectable alignment.
    static final String FIXED_CENTER = "FIXED_CENTER";
    public interface Editor {void open(Player player,Component title,String text,String alignment,int limit,BiConsumer<String,String> save);}
    private record Pending(Player player,String text,String alignment,int limit,long expires,BiConsumer<String,String> save) { }
    private static final Map<ModulePlugin,BoardEditors> EDITORS=new WeakHashMap<>();
    private final ModulePlugin plugin;
    private final Map<UUID,Pending> pending=new java.util.concurrent.ConcurrentHashMap<>();
    private final Editor modern;
    private BoardEditors(ModulePlugin plugin){
        this.plugin=plugin;plugin.context().registerListener(this);plugin.context().own(this);
        String revision=NativeGameplay.bridge().revision();
        if(Set.of("v1_21_R2","v1_21_R3","v1_21_R4").contains(revision))modern=null;
        else try{modern=(Editor)Class.forName("com.dirges.kaleidoscope.runtime.util.ModernBoardEditor").getConstructor().newInstance();}
        catch(ReflectiveOperationException failure){throw new IllegalStateException("Missing compiled dialog adapter",failure);}
    }
    public static void openCentered(ModulePlugin plugin,Player player,Component title,String text,int limit,Consumer<String> save){
        open(plugin,player,title,text,FIXED_CENTER,limit,(value,ignored)->save.accept(value));
    }
    static List<String> commands(String alignment) {
        return FIXED_CENTER.equals(alignment) ? List.of("save","cancel") : List.of("left","center","right","save","cancel");
    }
    public static void open(ModulePlugin plugin,Player player,Component title,String text,String alignment,int limit,BiConsumer<String,String> save){
        BoardEditors editor;synchronized(EDITORS){editor=EDITORS.computeIfAbsent(plugin,BoardEditors::new);}editor.open(player,title,text,alignment,limit,save);
    }
    private void open(Player player,Component title,String text,String alignment,int limit,BiConsumer<String,String> save){
        if(modern!=null){modern.open(player,title,text,alignment,limit,save);return;}
        pending.put(player.getUniqueId(),new Pending(player,text,alignment,limit,System.nanoTime()+120_000_000_000L,save));
        player.sendMessage(title);
        player.sendMessage(Component.text(FIXED_CENTER.equals(alignment)
                ? "在聊天中输入单行文字，两分钟内保存。"
                : "在聊天中输入完整文字，使用 \\n 换行。两分钟内保存。"));
        player.sendMessage(Component.text("当前："+text));
        for(String command:commands(alignment))player.sendMessage(Component.text("["+command+"]").clickEvent(ClickEvent.runCommand("/boardedit "+command)));
    }
    private Pending current(Player player){var value=pending.get(player.getUniqueId());if(value!=null&&(value.player!=player||System.nanoTime()-value.expires>0)){pending.remove(player.getUniqueId(),value);return null;}return value;}
    @EventHandler(priority=EventPriority.LOWEST) public void chat(AsyncChatEvent event){
        var value=current(event.getPlayer());if(value==null)return;event.setCancelled(true);String input=PlainTextComponentSerializer.plainText().serialize(event.message());
        String text=FIXED_CENTER.equals(value.alignment)?input:input.replace("\\n","\n");
        plugin.context().scheduler().entity(value.player,()->{
            if(current(value.player)!=value)return;if(text.length()>value.limit){value.player.sendMessage(Component.text("文字最多 "+value.limit+" 字符"));return;}
            pending.put(value.player.getUniqueId(),new Pending(value.player,text,value.alignment,value.limit,value.expires,value.save));value.player.sendMessage(Component.text("已暂存。点击 [save] 保存，或继续输入完整文字。"));
        },null);
    }
    @EventHandler(priority=EventPriority.LOWEST) public void command(PlayerCommandPreprocessEvent event){
        var value=current(event.getPlayer());if(value==null||!event.getMessage().toLowerCase(Locale.ROOT).startsWith("/boardedit "))return;
        event.setCancelled(true);String action=event.getMessage().substring(11).trim().toUpperCase(Locale.ROOT);
        if(action.equals("CANCEL")){pending.remove(value.player.getUniqueId(),value);return;}
        if(action.equals("SAVE")){if(pending.remove(value.player.getUniqueId(),value))value.save.accept(value.text,value.alignment);return;}
        if(!FIXED_CENTER.equals(value.alignment)&&Set.of("LEFT","CENTER","RIGHT").contains(action)){pending.put(value.player.getUniqueId(),new Pending(value.player,value.text,action,value.limit,value.expires,value.save));value.player.sendMessage(Component.text("对齐："+action));}
    }
    @EventHandler public void quit(PlayerQuitEvent event){pending.remove(event.getPlayer().getUniqueId());}
    public void close(){pending.clear();HandlerList.unregisterAll(this);synchronized(EDITORS){EDITORS.remove(plugin,this);}}
}
