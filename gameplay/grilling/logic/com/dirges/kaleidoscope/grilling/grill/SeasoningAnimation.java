package com.dirges.kaleidoscope.grilling.grill;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import org.joml.Matrix4f;

/** Native use_duration drives all 80 authored tick samples; no inventory frame writes. */
public final class SeasoningAnimation {
    public static final int DURATION=80;
    private static final Gson JSON=new Gson();
    private SeasoningAnimation(){ }
    private static final class Frames {
        static final Matrix4f[][] POSES = new Matrix4f[2][DURATION];
        static {
            for (int hand = 0; hand < POSES.length; hand++) {
                var display = GrillAnimation.display(true, true, hand == 1);
                var inverse = new Matrix4f(display).invert();
                for (int tick = 0; tick < DURATION; tick++) {
                    POSES[hand][tick] = new Matrix4f(inverse).mul(delta(tick, hand == 1)).mul(display);
                }
            }
        }
    }

    public static Matrix4f pose(int tick,boolean left){
        if(tick<0||tick>=DURATION)throw new IllegalArgumentException("Invalid seasoning use tick");
        return new Matrix4f(Frames.POSES[left ? 1 : 0][tick]);
    }

    private static Matrix4f delta(int tick, boolean left) {
        float side=left?-1:1,wave=(float)Math.sin(tick*1.8f);
        // shortcut: the resource model compensates the resting hand baseline; custom arms and render partial ticks need client support.
        return new Matrix4f().translate(-side*.56f,.52f,.72f).translate(side*(.50f+wave*.08f),-.31f,-.82f)
                .rotateX(rad(14)).rotateY(rad(180+side*wave*18)).rotateZ(rad(side*(22+wave*25)));
    }
    private static float rad(float value){return (float)Math.toRadians(value);}
    public static JsonObject wrap(JsonObject source){
        if(source.has("kaleidoscope_grilling_seasoning_shake_version"))return source;
        var result=source.deepCopy();var original=result.getAsJsonObject("model");if(original==null)throw new IllegalArgumentException("Missing seasoning model");
        var contexts=new JsonObject();contexts.addProperty("type","minecraft:select");contexts.addProperty("property","minecraft:display_context");contexts.add("fallback",original);var cases=new JsonArray();
        for(boolean left:new boolean[]{false,true}){
            var frames=new JsonObject();frames.addProperty("type","minecraft:range_dispatch");frames.addProperty("property","minecraft:use_duration");frames.addProperty("remaining",false);frames.add("fallback",original);var entries=new JsonArray();
            for(int tick=0;tick<DURATION;tick++){var child=new JsonObject();child.addProperty("type","minecraft:composite");var body=new JsonArray();body.add(original);child.add("models",body);child.add("transformation",GrillAnimation.matrix(pose(tick,left)));var frame=new JsonObject();frame.addProperty("threshold",tick);frame.add("model",child);entries.add(frame);}frames.add("entries",entries);
            var dominant=new JsonObject();dominant.addProperty("type","minecraft:select");dominant.addProperty("property","minecraft:main_hand");dominant.add("fallback",original);var hands=new JsonArray();var hand=new JsonObject();hand.addProperty("when",left?"left":"right");hand.add("model",frames);hands.add(hand);dominant.add("cases",hands);
            var context=new JsonObject();context.addProperty("when",left?"firstperson_lefthand":"firstperson_righthand");context.add("model",dominant);cases.add(context);
        }
        contexts.add("cases",cases);var using=new JsonObject();using.addProperty("type","minecraft:condition");using.addProperty("property","minecraft:using_item");using.add("on_true",contexts);using.add("on_false",original);result.add("model",using);result.addProperty("kaleidoscope_grilling_seasoning_shake_version",1);return result;
    }
    public static void apply(Path root,String key)throws IOException{
        GrillAnimation.companion(key);root=root.toRealPath();String[] id=key.split(":",2);Path file=root.resolve("assets/"+id[0]+"/items/"+id[1]+".json");if(!Files.isRegularFile(file))return;
        var original=JsonParser.parseString(Files.readString(file)).getAsJsonObject();var updated=wrap(original);if(updated!=original)Files.writeString(file,JSON.toJson(updated));
    }
}
