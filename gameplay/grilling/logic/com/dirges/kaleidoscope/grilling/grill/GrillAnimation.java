package com.dirges.kaleidoscope.grilling.grill;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import org.joml.Matrix4f;

/** Hand-only projection; the complete original tree remains the GUI/world fallback. */
public final class GrillAnimation {
    public static final String MARKER="kaleidoscope_grilling:grill_action_pose";
    public static final String ACTIVE="kaleidoscope_grilling:grill_action_active";
    public static final List<String> KINDS=List.of("canola","secret_chili","premium_chili","season");
    private static final java.util.regex.Pattern NAMESPACE = java.util.regex.Pattern.compile("[a-z0-9_.-]+");
    private static final java.util.regex.Pattern PATH = java.util.regex.Pattern.compile("[a-z0-9_./-]+");

    private static boolean validKey(String[] id) {
        return id.length == 2 && NAMESPACE.matcher(id[0]).matches()
                && PATH.matcher(id[1]).matches() && !id[1].contains("..");
    }

    private static final Gson JSON=new Gson();
    private GrillAnimation(){ }
    public static int duration(String kind){if(!KINDS.contains(kind))throw new IllegalArgumentException("Unknown grill action");return kind.equals("season")?10:20;}
    private static int checkedDuration(String kind, int tick) {
        int duration = duration(kind);
        if (tick < 0 || tick >= duration) throw new IllegalArgumentException("Invalid action tick");
        return duration;
    }
    public static String frame(String kind, int tick) {
        checkedDuration(kind, tick);
        return kind + "/" + tick;
    }
    public static Matrix4f display(boolean seasoning,boolean first,boolean left){
        float side=left?-1:1;
        if(seasoning)return first?new Matrix4f().translate(0,5/16f,0).rotateXYZ(rad(-180),rad(side*60.25f),rad(side*-180)).scale(.72f)
                :new Matrix4f().translate(0,3/16f,2.75f/16).rotateXYZ(rad(29.5f),rad(side*45),0).scale(.5f);
        return first?new Matrix4f().translate(side*1.13f/16,3.2f/16,1.13f/16).rotateXYZ(0,rad(side*-90),rad(side*25)).scale(.68f)
                :new Matrix4f().translate(0,3/16f,1/16f).scale(.55f);
    }
    public static Matrix4f pose(String kind,int tick,boolean first,boolean left){
        int duration = checkedDuration(kind, tick);
        boolean seasoning=kind.equals("season");float side=left?-1:1,p=(float)tick/duration,wave=(float)Math.sin(p*Math.PI*2*(seasoning?2:1)),arc=(float)Math.sin(p*Math.PI);
        var delta=new Matrix4f();
        if(first){
            // shortcut: resting vanilla hand baseline; camera/equip/swing cancellation needs a client renderer.
            delta.translate(-side*.56f,.52f,.72f);
            if(seasoning)delta.translate(side*(.50f+wave*.08f),-.41f+arc*.10f,-.82f).rotateX(rad(-28+arc*42)).rotateY(rad(180+side*wave*18)).rotateZ(rad(side*(22+wave*25))).rotateZ(rad(180));
            else delta.translate(side*.52f+wave*.25f,-.48f,-.78f).rotateX(rad(-24)).rotateY(rad(180)).rotateZ(rad(side*(32+wave*34)));
        }else delta.rotateZ(rad(seasoning?180:side*wave*16));
        var display=display(seasoning,first,left);return new Matrix4f(display).invert().mul(delta).mul(display);
    }
    private static float rad(float degrees){return (float)Math.toRadians(degrees);}
    static JsonArray matrix(Matrix4f value){var result=new JsonArray();for(int row=0;row<4;row++)for(int column=0;column<4;column++)result.add(value.get(column,row));return result;}
    public static JsonObject wrap(JsonObject source,boolean seasoning){
        if(!source.has("model")||!source.get("model").isJsonObject())throw new IllegalArgumentException("Invalid action item model");
        if(source.has("kaleidoscope_grilling_action_version")&&source.get("kaleidoscope_grilling_action_version").getAsInt()==1)return source;
        var result=source.deepCopy();JsonObject original=result.getAsJsonObject("model"),selected=new JsonObject();selected.addProperty("type","minecraft:select");selected.addProperty("property","minecraft:display_context");selected.add("fallback",original);var cases=new JsonArray();
        for(String context:List.of("firstperson_righthand","firstperson_lefthand","thirdperson_righthand","thirdperson_lefthand")){
            JsonObject branch=original;boolean first=context.startsWith("first"),left=context.endsWith("lefthand");
            for(String kind:seasoning?List.of("season"):KINDS.subList(0,3))for(int tick=0;tick<duration(kind);tick++){
                var body=seasoning?original.deepCopy():new JsonObject();if(!seasoning){body.addProperty("type","minecraft:model");body.addProperty("model","kaleidoscope_grilling:item/"+kind+"_oil_brush");}
                var children=new JsonArray();children.add(body);var transformed=new JsonObject();transformed.addProperty("type","minecraft:composite");transformed.add("models",children);transformed.add("transformation",matrix(pose(kind,tick,first,left)));
                var condition=new JsonObject();condition.addProperty("type","minecraft:condition");condition.addProperty("property","minecraft:component");condition.addProperty("predicate","minecraft:custom_data");condition.addProperty("value","{PublicBukkitValues:{\""+MARKER+"\":\""+frame(kind,tick)+"\"}}");condition.add("on_true",transformed);condition.add("on_false",branch);branch=condition;
            }
            var entry=new JsonObject();entry.addProperty("when",context);entry.add("model",branch);cases.add(entry);
        }
        selected.add("cases",cases);var active=new JsonObject();active.addProperty("type","minecraft:condition");active.addProperty("property","minecraft:component");active.addProperty("predicate","minecraft:custom_data");active.addProperty("value","{PublicBukkitValues:{\""+ACTIVE+"\":1b}}");active.add("on_true",selected);active.add("on_false",original);result.add("model",active);result.addProperty("hand_animation_on_swap",false);result.addProperty("kaleidoscope_grilling_action_version",1);return result;
    }
    public static String companion(String key){String[] id=key.split(":",2);if(!validKey(id))throw new IllegalArgumentException("Invalid action model key");return "kaleidoscope_grilling:grill_action_models/"+id[0]+"/"+id[1];}
    public static Set<String> apply(Path root,Map<String,Boolean> models)throws IOException{
        var generated=new HashSet<String>();root=root.toRealPath();for(var entry:models.entrySet()){
            String[] id=entry.getKey().split(":",2);if(!validKey(id))throw new IOException("Invalid action model key");
            Path file=root.resolve("assets/"+id[0]+"/items/"+id[1]+".json").normalize();if(!file.startsWith(root))throw new IOException("Action model escaped pack");if(!Files.isRegularFile(file))continue;
            try{
                var original=JsonParser.parseString(Files.readString(file)).getAsJsonObject();var changed=wrap(original,entry.getValue());String path=companion(entry.getKey()).split(":",2)[1];Path target=root.resolve("assets/kaleidoscope_grilling/items/"+path+".json");
                Files.createDirectories(target.getParent());String output=JSON.toJson(changed);if(!Files.isRegularFile(target)||!Files.readString(target).equals(output))Files.writeString(target,output);generated.add(entry.getKey());
            }
            catch(RuntimeException failure){throw new IOException("Cannot prepare grill action model "+file,failure);}
        }return Set.copyOf(generated);
    }
}
