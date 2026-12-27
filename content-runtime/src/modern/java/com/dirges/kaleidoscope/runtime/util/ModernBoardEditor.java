package com.dirges.kaleidoscope.runtime.util;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.*;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.input.*;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.time.Duration;
import java.util.*;
import java.util.function.BiConsumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.entity.Player;

/** Loaded only on clients/servers with the native dialog protocol. */
public final class ModernBoardEditor implements BoardEditors.Editor {
    public ModernBoardEditor() { }
    public void open(Player player,Component title,String text,String alignment,int limit,BiConsumer<String,String> save){
        boolean centered=BoardEditors.FIXED_CENTER.equals(alignment);
        int end=Math.min(text.length(),limit);
        if(end>0 && Character.isHighSurrogate(text.charAt(end-1)))end--;
        var field=DialogInput.text("text",Component.text("文字")).width(300)
                .initial(text.substring(0,end)).maxLength(limit);
        var inputs=new ArrayList<DialogInput>();
        if(centered){
            inputs.add(field.build());
        }else{
            inputs.add(field.multiline(TextDialogInput.MultilineOptions.create(null,120)).build());
            var choices=List.of("LEFT","CENTER","RIGHT").stream().map(align->
                    SingleOptionDialogInput.OptionEntry.create(align,Component.text(switch(align){
                        case "LEFT"->"左对齐";case "CENTER"->"居中";default->"右对齐";
                    }),align.equals(alignment))).toList();
            inputs.add(DialogInput.singleOption("align",Component.text("对齐"),choices).build());
        }
        var action=DialogAction.customClick((response,audience)->{
            if(audience!=player)return;
            String value=response.getText("text");
            String align=centered?"CENTER":response.getText("align");
            if(value!=null&&value.length()<=limit&&align!=null&&List.of("LEFT","CENTER","RIGHT").contains(align))
                save.accept(value,align);
        },ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(2)).build());
        var base=DialogBase.builder(title).canCloseWithEscape(true).pause(false).inputs(inputs).build();
        var type=DialogType.confirmation(ActionButton.builder(Component.text("保存")).action(action).build(),ActionButton.builder(Component.text("取消")).build());
        player.showDialog(Dialog.create(factory->factory.empty().base(base).type(type)));
    }
}
