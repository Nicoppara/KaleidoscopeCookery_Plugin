package com.dirges.kaleidoscope.grilling.skewers;

import com.dirges.kaleidoscope.runtime.util.Items;
import com.dirges.kaleidoscope.runtime.item.component.DataComponentTypes;
import com.dirges.kaleidoscope.runtime.item.component.Consumable;
import net.kyori.adventure.key.Key;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.*;

/** Own only the three fields changed by an external eating profile. */
final class ExternalEatingComponents {
    private static final NamespacedKey SNAPSHOT=key("external_eating_components"),VERSION=key("version"),ID=key("item"),MASK=key("mask"),
            ORIGINAL_TIME=key("original_time"),ORIGINAL_SOUND=key("original_sound"),ORIGINAL_PARTICLES=key("original_particles"),
            APPLIED_TIME=key("applied_time"),APPLIED_SOUND=key("applied_sound"),APPLIED_PARTICLES=key("applied_particles");
    private static final int TIME=1,SOUND=2,PARTICLES=4;
    private record Values(float seconds,String sound,boolean particles) {
        static Values of(Consumable value){return new Values(value.consumeSeconds(),value.sound().asString(),value.hasConsumeParticles());}
    }
    private record Saved(String id,int mask,Values original,Values applied) { }
    private static NamespacedKey key(String name){return new NamespacedKey("kaleidoscope_grilling",name);}

    static void record(ItemStack stack,Consumable before,Consumable after){
        String id=Items.id(stack);Values current=Values.of(before),next=Values.of(after);Saved saved=read(stack);
        if(saved==null||!saved.id.equals(id))saved=new Saved(id,0,current,current);
        int mask=saved.mask;float seconds=saved.original.seconds;String sound=saved.original.sound;boolean particles=saved.original.particles;
        if((mask&TIME)!=0&&Float.compare(current.seconds,saved.applied.seconds)!=0)mask&=~TIME;
        if((mask&SOUND)!=0&&!current.sound.equals(saved.applied.sound))mask&=~SOUND;
        if((mask&PARTICLES)!=0&&current.particles!=saved.applied.particles)mask&=~PARTICLES;
        if(Float.compare(current.seconds,next.seconds)!=0){if((mask&TIME)==0)seconds=current.seconds;mask|=TIME;}
        if(!current.sound.equals(next.sound)){if((mask&SOUND)==0)sound=current.sound;mask|=SOUND;}
        if(current.particles!=next.particles){if((mask&PARTICLES)==0)particles=current.particles;mask|=PARTICLES;}
        if(Float.compare(seconds,next.seconds)==0)mask&=~TIME;
        if(sound.equals(next.sound))mask&=~SOUND;
        if(particles==next.particles)mask&=~PARTICLES;
        if(mask==0){clear(stack);return;}
        write(stack,new Saved(id,mask,new Values(seconds,sound,particles),next));
    }

    static boolean restore(ItemStack stack){
        Saved saved=read(stack);if(saved==null)return false;
        Consumable current=com.dirges.kaleidoscope.runtime.item.component.Components.get(stack,DataComponentTypes.CONSUMABLE);
        if(saved.id.equals(Items.id(stack))&&current!=null){
            var next=current.toBuilder();boolean changed=false;
            if((saved.mask&TIME)!=0&&Float.compare(current.consumeSeconds(),saved.applied.seconds)==0){next.consumeSeconds(saved.original.seconds);changed=true;}
            if((saved.mask&SOUND)!=0&&current.sound().asString().equals(saved.applied.sound)){next.sound(Key.key(saved.original.sound));changed=true;}
            if((saved.mask&PARTICLES)!=0&&current.hasConsumeParticles()==saved.applied.particles){next.hasConsumeParticles(saved.original.particles);changed=true;}
            if(changed)com.dirges.kaleidoscope.runtime.item.component.Components.set(stack,DataComponentTypes.CONSUMABLE,next.build());
        }
        clear(stack);return true;
    }

    private static void clear(ItemStack stack){com.dirges.kaleidoscope.runtime.util.ItemData.edit(stack,data->data.remove(SNAPSHOT));}
    private static Saved read(ItemStack stack){
        var root=stack.getPersistentDataContainer();if(!root.has(SNAPSHOT))return null;
        var data=root.get(SNAPSHOT,PersistentDataType.TAG_CONTAINER);
        if(data==null||!Integer.valueOf(1).equals(data.get(VERSION,PersistentDataType.INTEGER)))throw new IllegalArgumentException("Unsupported external eating snapshot");
        String id=data.get(ID,PersistentDataType.STRING);Integer mask=data.get(MASK,PersistentDataType.INTEGER);
        if(id==null||id.length()>1024||NamespacedKey.fromString(id)==null||mask==null||mask<1||mask>7)throw new IllegalArgumentException("Invalid external eating snapshot identity or mask");
        return new Saved(id,mask,readValues(data,ORIGINAL_TIME,ORIGINAL_SOUND,ORIGINAL_PARTICLES),readValues(data,APPLIED_TIME,APPLIED_SOUND,APPLIED_PARTICLES));
    }
    private static Values readValues(PersistentDataContainer data,NamespacedKey time,NamespacedKey cue,NamespacedKey particle){
        Float seconds=data.get(time,PersistentDataType.FLOAT);String sound=data.get(cue,PersistentDataType.STRING);Byte particles=data.get(particle,PersistentDataType.BYTE);
        if(seconds==null||!Float.isFinite(seconds)||seconds<0||sound==null||sound.length()>1024||NamespacedKey.fromString(sound)==null||particles==null||particles<0||particles>1)throw new IllegalArgumentException("Invalid external eating snapshot fields");
        return new Values(seconds,sound,particles==1);
    }
    private static void write(ItemStack stack,Saved saved){
        com.dirges.kaleidoscope.runtime.util.ItemData.edit(stack,root->{
            var data=root.getAdapterContext().newPersistentDataContainer();data.set(VERSION,PersistentDataType.INTEGER,1);data.set(ID,PersistentDataType.STRING,saved.id);data.set(MASK,PersistentDataType.INTEGER,saved.mask);
            writeValues(data,saved.original,ORIGINAL_TIME,ORIGINAL_SOUND,ORIGINAL_PARTICLES);writeValues(data,saved.applied,APPLIED_TIME,APPLIED_SOUND,APPLIED_PARTICLES);root.set(SNAPSHOT,PersistentDataType.TAG_CONTAINER,data);
        });
    }
    private static void writeValues(PersistentDataContainer data,Values values,NamespacedKey time,NamespacedKey cue,NamespacedKey particle){
        data.set(time,PersistentDataType.FLOAT,values.seconds);data.set(cue,PersistentDataType.STRING,values.sound);data.set(particle,PersistentDataType.BYTE,(byte)(values.particles?1:0));
    }
    private ExternalEatingComponents(){ }
}
