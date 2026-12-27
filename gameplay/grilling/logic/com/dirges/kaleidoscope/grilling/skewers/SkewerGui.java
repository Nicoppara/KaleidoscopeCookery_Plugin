package com.dirges.kaleidoscope.grilling.skewers;

import java.util.*;

/** Source hand-drawn masks; use the unused first-slot face indices, keeping the 352-color ABI. */
public final class SkewerGui {
    private static final int[] SAMPLE_CELLS = {5, 6, 9, 10};
    public static final int COLOR_OFFSET=96;
    private SkewerGui(){ }
    public static int state(List<String> ingredients,int[] variants,int visibleIngredients){
        if(ingredients.size()>3||visibleIngredients<0||visibleIngredients>3||variants.length>3)throw new IllegalArgumentException("Invalid skewer GUI variants");
        int bits=0;
        for(int slot=0;slot<3;slot++){
            int value=slot<variants.length?variants[slot]:0,bit;
            if (value < 0 || value > 9) throw new IllegalArgumentException("Invalid skewer GUI variants");
            if(value>=4)bit=(value-4)/3;
            else{
                int hash=31*(slot+1)+value;
                if(slot<ingredients.size()){
                    String id=ingredients.get(slot);if(id.startsWith("kaleidoscopecookery:"))id="kaleidoscope_cookery:"+id.substring(id.indexOf(':')+1);
                    hash=31*hash+id.hashCode();
                }
                hash^=hash>>>16;hash*=0x7FEB352D;hash^=hash>>>15;bit=hash&1;
            }
            bits|=bit<<slot;
        }
        return visibleIngredients*8+bits;
    }
    public static List<Integer> colors(List<Integer> source,int ingredients){
        if(source.size()!=352||ingredients<0||ingredients>3)throw new IllegalArgumentException("Invalid skewer GUI colors");
        var colors=new ArrayList<>(source);
        for(int slot=0;slot<ingredients;slot++){
            int r=0,g=0,b=0;
            for(int cell : SAMPLE_CELLS){int rgb=source.get(slot*128+cell);r+=rgb>>>16&255;g+=rgb>>>8&255;b+=rgb&255;}
            int base=(r/4)<<16|(g/4)<<8|b/4;
            for(int tone=0;tone<5;tone++)colors.set(COLOR_OFFSET+slot*5+tone,tone(base,tone));
        }
        return List.copyOf(colors);
    }
    public static int tone(int rgb,int tone){
        if(rgb<0||rgb>0xFFFFFF||tone<0||tone>4)throw new IllegalArgumentException("Invalid skewer GUI tone");
        int r=rgb>>>16&255,g=rgb>>>8&255,b=rgb&255;
        if(tone<2){float factor=tone==0?.56f:.76f;r=Math.round(r*factor);g=Math.round(g*factor);b=Math.round(b*factor);}
        else if(tone>2){float amount=tone==3?.18f:.36f;r=Math.round(r+(255-r)*amount);g=Math.round(g+(255-g)*amount);b=Math.round(b+(255-b)*amount);}
        return r<<16|g<<8|b;
    }
}
