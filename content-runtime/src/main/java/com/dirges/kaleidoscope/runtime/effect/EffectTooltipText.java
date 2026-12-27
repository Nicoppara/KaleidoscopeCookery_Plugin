package com.dirges.kaleidoscope.runtime.effect;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.*;
import java.util.*;

/** Shared vanilla-style status names, durations and attribute lines. */
public final class EffectTooltipText {
    public record Bonus(String name,double amount,int operation){ }
    public record Effect(String id,int ticks,int amplifier,boolean harmful,List<Bonus> bonuses,double probability){
        public Effect(String id,int ticks,int amplifier,boolean harmful,List<Bonus> bonuses){
            this(id,ticks,amplifier,harmful,bonuses,1);
        }
    }
    private EffectTooltipText(){ }
    private static final Properties NAMES = new Properties();
    static {
        try (var stream = EffectTooltipText.class.getResourceAsStream("names.properties")) {
            if (stream != null) NAMES.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    static Component name(String id) {
        String key = "effect." + id.replace(':', '.');
        String fallback = NAMES.getProperty(key);
        return fallback == null ? Component.translatable(key) : Component.translatable(key).fallback(fallback);
    }
    private static Component plain(Component value){return value.decoration(TextDecoration.ITALIC,false);}
    public static List<Component> effects(List<Effect> effects){
        var lines=new ArrayList<Component>();var bonuses=new ArrayList<Bonus>();
        for(var effect:effects){
            Component name=name(effect.id);
            if(effect.amplifier>0)name=Component.translatable("potion.withAmplifier",name,Component.translatable("potion.potency."+effect.amplifier));
            if(effect.ticks>20)name=Component.translatable("potion.withDuration",name,Component.text(duration(effect.ticks)));
            if(effect.probability<1){
                var percent=new DecimalFormat("0.##%",DecimalFormatSymbols.getInstance(Locale.ROOT));
                name=name.append(Component.text(" ("+percent.format(effect.probability)+")"));
            }
            lines.add(plain(name.color(effect.harmful?NamedTextColor.RED:NamedTextColor.BLUE)));bonuses.addAll(effect.bonuses);
        }
        if(!bonuses.isEmpty()){
            lines.add(Component.empty());lines.add(plain(Component.translatable("potion.whenDrank").color(NamedTextColor.DARK_PURPLE)));
            var format=new DecimalFormat("#.##",DecimalFormatSymbols.getInstance(Locale.ROOT));
            for(var bonus:bonuses)if(bonus.amount!=0){
                double amount=Math.abs(bonus.amount)*(bonus.operation==0?1:100);
                lines.add(plain(Component.translatable("attribute.modifier."+(bonus.amount>0?"plus.":"take.")+bonus.operation,
                        Component.text(format.format(amount)),Component.translatable(bonus.name)).color(bonus.amount>0?NamedTextColor.BLUE:NamedTextColor.RED)));
            }
        }
        return List.copyOf(lines);
    }
    public static String duration(int ticks){int seconds=ticks/20;return seconds/60+":"+String.format(Locale.ROOT,"%02d",seconds%60);}
}
