package com.dirges.kaleidoscope.tavern.signage;

import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import java.util.*;

/** The five original TextBlockEntity fields, shared by chalkboards and flower boards. */
public record SignTextState(String text,int color,Alignment alignment,boolean waxed,boolean glowing) {
    public enum Alignment {LEFT,CENTER,RIGHT;public static Alignment byId(int value){return value==0?LEFT:value==2?RIGHT:CENTER;}}
    public static final SignTextState EMPTY=new SignTextState("",0,Alignment.CENTER,false,false);
    public SignTextState{Objects.requireNonNull(text);Objects.requireNonNull(alignment);if(color<0||color>15)throw new IllegalArgumentException("Invalid board dye");}
    public SignTextState edit(String value,Alignment align,int maximum){if(waxed)throw new IllegalStateException("Board is waxed");if(value.length()>maximum)throw new IllegalArgumentException("Board text exceeds "+maximum);return new SignTextState(value,color,align,false,glowing);}
    public SignTextState dye(int value){return new SignTextState(text,value,alignment,waxed,glowing);}
    public SignTextState glow(boolean value){return new SignTextState(text,color,alignment,waxed,value);}
    public SignTextState wax(){return new SignTextState(text,color,alignment,true,glowing);}
    public static SignTextState read(CompoundTag tag){return new SignTextState(tag.getString("text",""),colorId(tag.getInt("color",0)),Alignment.byId(tag.getInt("text_alignment",1)),tag.getBoolean("is_waxed",false),tag.getBoolean("is_glowing",false));}
    public static boolean hasData(CompoundTag tag){return tag.containsKey("text") || tag.containsKey("color") || tag.containsKey("text_alignment")
            || tag.containsKey("is_waxed") || tag.containsKey("is_glowing");}
    public static SignTextState read(Item item){
        if(item==null)return EMPTY;
        Object text=value(item,"text"),color=value(item,"color"),align=value(item,"text_alignment");
        return new SignTextState(text instanceof String value?value:"",color instanceof Number value?colorId(value.intValue()):0,Alignment.byId(align instanceof Number value?value.intValue():1),flag(value(item,"is_waxed")),flag(value(item,"is_glowing")));
    }
    private static int colorId(int value){return value>=0&&value<=15?value:0;}
    private static Object value(Item item,String key){Object value=item.getTagAsJava(key);return value==null?item.getTagAsJava("BlockEntityTag",key):value;}
    private static boolean flag(Object value){return Boolean.TRUE.equals(value)||value instanceof Number number&&number.intValue()!=0;}
    public void save(CompoundTag tag){tag.putString("text",text);tag.putInt("color",color);tag.putInt("text_alignment",alignment.ordinal());tag.putBoolean("is_waxed",waxed);tag.putBoolean("is_glowing",glowing);}
    public void write(Item item){
        var values=Map.<String,Object>of("text",text,"color",color,"text_alignment",alignment.ordinal(),"is_waxed",waxed,"is_glowing",glowing);
        values.forEach((key,value)->{item.setTag(value,key);if(item.getTagAsJava("BlockEntityTag") instanceof Map<?,?>)item.setTag(value,"BlockEntityTag",key);});
    }
    public String miniMessage(int rgb,boolean bold){String literal=text.replace("\\","\\\\").replace("<","\\<");return "<color:#"+java.util.HexFormat.of().toHexDigits(rgb, 6)+">"+(bold?"<b>":"")+literal;}
    public SignTextState visibleText(String value){return new SignTextState(value,color,alignment,waxed,glowing);}
    public static int darken(int rgb){return (int)(((rgb>>16)&255)*.6)<<16|(int)(((rgb>>8)&255)*.6)<<8|(int)((rgb&255)*.6);}
}
