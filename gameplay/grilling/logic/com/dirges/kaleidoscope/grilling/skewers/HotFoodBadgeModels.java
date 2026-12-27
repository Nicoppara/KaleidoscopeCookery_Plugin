package com.dirges.kaleidoscope.grilling.skewers;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Decorate completed item definitions before CE validation, obfuscation, ZIP and hosting. */
public final class HotFoodBadgeModels {
    public static final String MODEL="kaleidoscope_grilling:item/ported/hot_food_badge",MARKER="kaleidoscope_grilling:hot_badge";
    public static final String PREDICATE="{PublicBukkitValues:{\""+MARKER+"\":1b}}";
    private static final Gson JSON=new Gson();
    private HotFoodBadgeModels(){ }
    public static JsonObject wrap(JsonObject source){
        // shortcut: vanilla cuboid submodels inherit item foil; isolating badge glint needs a client rendering path.
        if(!source.has("model")||!source.get("model").isJsonObject())throw new IllegalArgumentException("Invalid item model definition");
        if(decorated(source.getAsJsonObject("model")))return source;
        var result=source.deepCopy();var badge=new JsonObject();badge.addProperty("type","minecraft:model");badge.addProperty("model",MODEL);
        var empty=new JsonObject();empty.addProperty("type","minecraft:empty");
        var hot=new JsonObject();hot.addProperty("type","minecraft:condition");hot.addProperty("property","minecraft:component");hot.addProperty("predicate","minecraft:custom_data");hot.addProperty("value",PREDICATE);hot.add("on_true",badge);hot.add("on_false",empty);
        var gui=new JsonObject();gui.addProperty("type","minecraft:select");gui.addProperty("property","minecraft:display_context");var entry=new JsonObject();entry.addProperty("when","gui");entry.add("model",hot);var cases=new JsonArray();cases.add(entry);gui.add("cases",cases);gui.add("fallback",empty);
        var children=new JsonArray();children.add(result.get("model"));children.add(gui);var composite=new JsonObject();composite.addProperty("type","minecraft:composite");composite.add("models",children);result.add("model",composite);return result;
    }
    private static boolean decorated(JsonElement node){
        if(node.isJsonObject()){
            var object=node.getAsJsonObject();
            if(object.has("property")&&object.has("predicate")&&object.has("value")&&object.has("on_true")
                    &&(new JsonPrimitive("minecraft:component").equals(object.get("property"))||new JsonPrimitive("component").equals(object.get("property")))
                    &&(new JsonPrimitive("minecraft:custom_data").equals(object.get("predicate"))||new JsonPrimitive("custom_data").equals(object.get("predicate")))
                    &&new JsonPrimitive(PREDICATE).equals(object.get("value")))return true;
            for(var entry:object.entrySet())if(decorated(entry.getValue()))return true;
        }else if(node.isJsonArray())for(var child:node.getAsJsonArray())if(decorated(child))return true;
        return false;
    }
    public static void apply(Path root,Map<String,JsonObject> vanilla,Map<String,byte[]> assets)throws IOException{
        root=root.toRealPath();
        for(var entry:assets.entrySet()){Path file=root.resolve(entry.getKey()).normalize();if(!file.startsWith(root))throw new IOException("Invalid badge asset path");Files.createDirectories(file.getParent());if(!Files.exists(file))Files.write(file,entry.getValue());}
        for(var entry:vanilla.entrySet()){
            String[] id=entry.getKey().split(":",2);if(id.length!=2||!id[0].matches("[a-z0-9_.-]+")||!id[1].matches("[a-z0-9_./-]+")||id[1].contains(".."))throw new IOException("Invalid preset item model key");
            Path file=root.resolve("assets/"+id[0]+"/items/"+id[1]+".json").normalize();if(!file.startsWith(root))throw new IOException("Preset path escaped pack");if(!Files.exists(file)){Files.createDirectories(file.getParent());Files.writeString(file,JSON.toJson(entry.getValue()),StandardCharsets.UTF_8);}
        }
        try(var paths=Files.walk(root)){
            for(Path file:paths.filter(Files::isRegularFile).filter(path->path.toString().endsWith(".json")).toList()){
                Path relative=root.relativize(file);boolean item=false;for(int index=0;index+3<relative.getNameCount();index++)if(relative.getName(index).toString().equals("assets")&&relative.getName(index+2).toString().equals("items")){item=true;break;}if(!item)continue;
                try{String before=Files.readString(file,StandardCharsets.UTF_8);var original=JsonParser.parseString(before).getAsJsonObject();var updated=wrap(original);if(updated!=original)Files.writeString(file,JSON.toJson(updated),StandardCharsets.UTF_8);}
                catch(RuntimeException error){throw new IOException("Cannot decorate item model "+relative,error);}
            }
        }
    }
}
