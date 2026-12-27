package com.dirges.kaleidoscope.grilling.skewers;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import java.util.*;

/** Source bar and icon, carried by vanilla bitmap-font action bars; one immutable icon snapshot per use. */
public final class SkewerEatingHud {
    public static final int WIDTH=102,MINIMUM=25,BAR_ADVANCE=103;
    private static final Key FONT=Key.key("kaleidoscope_grilling:skewer_eating_hud");
    public record Frame(int fill,boolean ready,int iconOffset){ }
    public record Layer(String ready,String pending,int tint){ }
    public record Definition(List<String> ready,List<String> pending,Map<Integer,List<Layer>> custom){
        public static Definition parse(ConfigSection section){
            if(section==null)return new Definition(List.of(),List.of(),Map.of());
            var ready=List.copyOf(section.getStringList("ready"));var pending=List.copyOf(section.getStringList("pending"));
            if(ready.size()!=pending.size()||ready.size()!=0&&ready.size()!=1&&ready.size()!=5)throw new IllegalArgumentException("HUD icons need one or five paired frames");
            ready.forEach(SkewerEatingHud::validateGlyph);pending.forEach(SkewerEatingHud::validateGlyph);
            var custom=new HashMap<Integer,List<Layer>>();var layouts=section.getSection("custom");
            if(layouts!=null)for(String key:layouts.keySet()){
                int state=Integer.parseInt(key);if(state<8||state>31)throw new IllegalArgumentException("Invalid HUD mask state");
                var layers=new ArrayList<Layer>();var entries=layouts.getNonNullSection(key);
                for(String entry:entries.keySet()){
                    var value=entries.getNonNullSection(entry);int tint=value.getInt("tint",-1);if(tint< -1||tint>14)throw new IllegalArgumentException("Invalid HUD tint");
                    String r=value.getNonNullString("ready"),p=value.getNonNullString("pending");validateGlyph(r);validateGlyph(p);layers.add(new Layer(r,p,tint));
                }
                if(layers.isEmpty()||layers.size()>16)throw new IllegalArgumentException("Invalid HUD mask layers");custom.put(state,List.copyOf(layers));
            }
            return new Definition(ready,pending,Map.copyOf(custom));
        }
    }
    private static final String[] SPACES = new String[513];
    static {
        for (int i = 0; i < SPACES.length; i++) SPACES[i] = Character.toString(0xf000 + i);
    }
    private static final List<Component> DEFAULT_READY = List.of(Component.text("\ue200" + space(-17)));
    private static final List<Component> DEFAULT_PENDING = List.of(Component.text("\ue201" + space(-17)));
    private final List<Component> ready,pending;
    public Component icon(long gameTime){return ready.get((int)Math.floorMod(gameTime/4,ready.size()));}
    public int frames(){return ready.size();}
    public SkewerEatingHud(Definition definition,int state,List<Integer> colors){
        List<Layer> layers=definition.custom.get(state);
        if(layers!=null&&colors.size()==15){
            var r=Component.empty();var p=Component.empty();
            for(var layer:layers){int rgb=layer.tint<0?0xffffff:colors.get(layer.tint);String tint="kaleidoscope_grilling:skewer/"+Integer.toHexString(rgb);
                r=r.append(Component.text(layer.ready).color(TextColor.color(rgb)).insertion(tint));
                p=p.append(Component.text(layer.pending).color(TextColor.color(layer.tint<0?0xffffff:dim(rgb))).insertion(tint));}
            ready=List.of(r);pending=List.of(p);
        }else if(!definition.ready.isEmpty()){
            ready=definition.ready.stream().map(value->(Component)Component.text(value)).toList();pending=definition.pending.stream().map(value->(Component)Component.text(value)).toList();
        }else{
            ready = DEFAULT_READY;
            pending = DEFAULT_PENDING;
        }
    }
    private static void validateGlyph(String value){if(value.length()!=2||value.charAt(0)<0xe200||value.charAt(0)>=0xf000||value.charAt(1)<0xf000||value.charAt(1)>0xf200)throw new IllegalArgumentException("Invalid HUD glyph and return advance");}
    public static String space(int advance){if(advance< -256||advance>256)throw new IllegalArgumentException("Invalid HUD space");return SPACES[advance + 256];}
    public static int dim(int rgb){return Math.round((rgb>>>16&255)*.36f)<<16|Math.round((rgb>>>8&255)*.36f)<<8|Math.round((rgb&255)*.36f);}
    public static Frame frame(int elapsed,int duration){
        if(duration<=0)throw new IllegalArgumentException("Invalid eating duration");
        float progress=Math.clamp(elapsed/(float)duration,0,1);return new Frame(Math.clamp(Math.round(WIDTH*progress),0,WIDTH),elapsed>=MINIMUM,Math.round(WIDTH*MINIMUM/(float)duration)-8);
    }
    public Component render(int elapsed,int duration,long gameTime){
        // This is the visible fallback for stock clients; the companion presents this frame in its own layer.
        var frame=frame(elapsed,duration);var icons=frame.ready?ready:pending;var icon=icons.get((int)Math.floorMod(gameTime/4,icons.size()));
        return com.dirges.kaleidoscope.runtime.util.TextPresentation.noShadow(Component.text(space(100)+Character.toString((frame.ready?0xe080:0xe000)+frame.fill)+space(frame.iconOffset-BAR_ADVANCE))
                .append(icon).append(Component.text(space(BAR_ADVANCE-frame.iconOffset)))
                .font(FONT).color(NamedTextColor.WHITE));
    }
}
