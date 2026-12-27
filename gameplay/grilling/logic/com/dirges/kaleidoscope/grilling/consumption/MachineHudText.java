package com.dirges.kaleidoscope.grilling.consumption;

import com.dirges.kaleidoscope.grilling.grill.GrillController;
import com.dirges.kaleidoscope.grilling.pantry.OilPotController;
import com.dirges.kaleidoscope.grilling.pantry.OilPressController;
import com.dirges.kaleidoscope.grilling.pantry.OilPressContainerApi;
import com.dirges.kaleidoscope.grilling.pantry.OilPotState;
import com.dirges.kaleidoscope.grilling.cookery.CookeryCompanionController;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.*;
import net.kyori.adventure.text.format.*;
import java.util.*;

/** The original machine values fit two independent vanilla boss-bar lines. */
public final class MachineHudText {
    public record Frame(Component first,Component second,float progress,BossBar.Color color){ }
    private static final Component SEPARATOR=Component.text("  •  ",NamedTextColor.DARK_GRAY);
    private MachineHudText(){ }
    private static Component text(String key) {
        return Component.translatable("hud.kaleidoscope_grilling." + key);
    }
    private static Component text(String key,Object... values){
        Component[] args = new Component[values.length];
        for (int i = 0; i < values.length; i++) {
            args[i] = values[i] instanceof Component c ? c : Component.text(String.valueOf(values[i]));
        }
        return Component.translatable("hud.kaleidoscope_grilling."+key,args);
    }
    private static Component line(Component value){return com.dirges.kaleidoscope.runtime.util.TextPresentation.noShadow(Component.empty().color(TextColor.color(0xf3e9d2))).append(value);}
    public static float fraction(int value,int maximum){return maximum<=0?0:Math.clamp(value/(float)maximum,0,1);}
    public static Frame press(OilPressController.HudData data,OilPressContainerApi.TransferResult target,int vatAmount,Component cake){
        Component first=text("ce.press",data.cakes(),data.progress());for(int i=0;i<Math.clamp(data.cakes(),0,4);i++)first=first.append(cake);
        String status=switch(target.status()){case NO_CONTAINER->"none";case FULL->vatAmount<0?"external_full":"full";case INCOMPATIBLE->"wrong";case REGION_UNAVAILABLE->"unknown";case SUCCESS->vatAmount<0?"external":"ready";};
        Component container=text("ce.container."+status,vatAmount/1000,target.handlerId()==null?"":target.handlerId().toString()).color(TextColor.color(target.success()?0xb8d8cd:0xe68b73));
        Component second=Component.empty().append(container).append(SEPARATOR).append(text("ce.output",data.cakes(),data.cakes()).color(TextColor.color(0xe0a83b))).append(SEPARATOR).append(text("ce.tools").color(TextColor.color(0x8d9697)));
        return new Frame(line(first),line(second),fraction(data.progress(),16),BossBar.Color.YELLOW);
    }
    public static Frame grill(GrillController.HudData data){
        int maximum=data.phase()<=2?800:400;Component first=data.phase()==2&&data.seasoned()?Component.translatable("message.kaleidoscope_grilling.grill_ready_to_take").color(TextColor.color(0xb8d8cd)):text("grill.title");if(data.count()>0)first=first.append(SEPARATOR).append(text("grill.timer",Math.min(data.ticks(),maximum),maximum));
        Component second=Component.empty().append(text("grill.flips",data.flips(),4).color(TextColor.color(data.flips()>=4?0xb8d8cd:0xe6b873))).append(SEPARATOR).append(text("grill.seasoning."+(data.seasoned()?"added":"none")).color(TextColor.color(data.seasoned()?0xe0a83b:0x8d9697)));
        return new Frame(line(first),line(second),data.count()==0?0:fraction(data.ticks(),maximum),BossBar.Color.RED);
    }
    public static Frame vat(String fluid,int amount){
        Component content=amount==0?text("vat.content.empty"):Component.translatable().key("block."+fluid.replace(':','.')).fallback(fluid).build();
        return new Frame(line(text("vat.title").append(SEPARATOR).append(content)),line(text("vat.capacity",amount/1000f,8).append(SEPARATOR).append(text("vat.accepts"))),fraction(amount,8000),fluid.equals("minecraft:water")?BossBar.Color.BLUE:fluid.equals("minecraft:lava")?BossBar.Color.RED:BossBar.Color.YELLOW);
    }
    public static Frame pot(OilPotController.HudData data){
        String state=data.type()==OilPotState.Type.FAT?(data.points()>0?"fat":"empty"):data.type().id;BossBar.Color color=switch(data.type()){case SECRET_CHILI,PREMIUM_CHILI->BossBar.Color.RED;case CANOLA->BossBar.Color.YELLOW;case FAT->BossBar.Color.WHITE;};
        return new Frame(line(text("oil_pot.title").append(SEPARATOR).append(Component.translatable("tooltip.kaleidoscope_grilling.oil_pot."+state,Component.text(data.points())))),line(text("oil_pot.capacity",data.points(),data.type().capacity(),data.type().capacity()-data.points())),fraction(data.points(),data.type().capacity()),color);
    }
    public static String cookingStatus(int stage,boolean heat,boolean hasOil,boolean seasoned,boolean integration){
        if(!heat)return "need_heat";if(!hasOil)return "need_oil";
        if(stage>=2)return !integration||seasoned?"take":"take_or_season";
        if(stage==1||seasoned)return "stir";return integration?"stir_or_season":"stir";
    }
    public static Frame cooking(CookeryCompanionController.HudData data){
        String status=cookingStatus(data.stage(),data.heat(),data.hasOil(),data.seasoned(),data.integration());
        Component oil=data.hasOil()?text("pot.oil."+(data.oil().isEmpty()?"fat":data.oil())):text("pot.oil.none");
        Component first=text("pot.title").append(SEPARATOR).append(text("pot.status",text("pot.state."+status)));
        Component ingredients=data.ingredients().isEmpty()?text("pot.ingredients.empty"):Component.join(net.kyori.adventure.text.JoinConfiguration.separator(Component.text(", ")),data.ingredients());
        Component second=text("pot.ingredients").append(Component.text(" ")).append(ingredients).append(SEPARATOR).append(text("pot.oil",oil)).append(SEPARATOR).append(text("pot.seasoning."+(!data.integration()?"disabled":data.seasoned()?"added":"none")));
        return new Frame(line(first),line(second),0,BossBar.Color.YELLOW);
    }
}
