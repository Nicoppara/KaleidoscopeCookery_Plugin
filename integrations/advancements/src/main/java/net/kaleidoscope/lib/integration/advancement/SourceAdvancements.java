package net.kaleidoscope.lib.integration.advancement;

import com.google.gson.*;
import java.util.*;
import java.util.function.Function;
import net.kaleidoscope.lib.api.advancement.AdvancementService;
import org.bukkit.inventory.ItemStack;

/** Converts module criteria/rewards into UAA tasks, preserving AND groups and OR alternatives. */
final class SourceAdvancements {
    record Rewards(int experience,List<String> recipes) { }
    record Plan(List<AdvancementService.Node> nodes,Map<String,Map<String,List<Integer>>> criteria,Map<String,Rewards> rewards,Set<String> invisible) {
        boolean hasDisplay(){return nodes.stream().anyMatch(node->!invisible.contains(node.id()));}
    }
    static Plan parse(String namespace,Map<String,String> definitions,Function<String,ItemStack> icons) {
        var documents=new TreeMap<String,JsonObject>();
        String prefix=namespace+"/advancement/";
        for(var entry:definitions.entrySet()) {
            if(!entry.getKey().startsWith(prefix)||!entry.getKey().endsWith(".json"))throw new IllegalArgumentException("Foreign advancement definition: "+entry.getKey());
            documents.put(entry.getKey().substring(prefix.length(),entry.getKey().length()-5),JsonParser.parseString(entry.getValue()).getAsJsonObject());
        }
        var parents=new HashMap<String,String>();boolean needsRoot=false;
        for(var entry:documents.entrySet()) {
            var doc=entry.getValue();String parent=doc.has("parent")?doc.get("parent").getAsString():null;
            if(parent!=null&&parent.startsWith(namespace+":"))parents.put(entry.getKey(),parent.substring(namespace.length()+1));
            else if(parent!=null){parents.put(entry.getKey(),"root");needsRoot=true;}
        }
        if(needsRoot&&!documents.containsKey("root"))documents.put("root",JsonParser.parseString("{\"criteria\":{\"event\":{}}}").getAsJsonObject());
        var order=new ArrayList<String>();var visiting=new HashSet<String>();var done=new HashSet<String>();
        for(String id:documents.keySet())visit(id,documents,parents,visiting,done,order);
        var invisible=new HashSet<String>();
        documents.forEach((id,doc)->{if(!doc.has("display"))invisible.add(id);});
        var layout=layout(order,parents,invisible);
        var nodes=new ArrayList<AdvancementService.Node>();var criteria=new HashMap<String,Map<String,List<Integer>>>();var rewards=new HashMap<String,Rewards>();
        for(String id:order) {
            var doc=documents.get(id);var keys=doc.getAsJsonObject("criteria");
            var groups=new ArrayList<List<String>>();
            if(doc.has("requirements"))for(var value:doc.getAsJsonArray("requirements")){var group=new ArrayList<String>();for(var member:value.getAsJsonArray())group.add(member.getAsString());groups.add(List.copyOf(group));}
            else for(String key:keys.keySet())groups.add(List.of(key));
            if(groups.isEmpty())throw new IllegalArgumentException("Empty advancement requirements: "+id);
            var indices=new HashMap<String,List<Integer>>();
            for(int index=0;index<groups.size();index++)for(String key:groups.get(index)){
                if(!keys.has(key))throw new IllegalArgumentException("Unknown criterion: "+id+"/"+key);
                indices.computeIfAbsent(key,ignored->new ArrayList<>()).add(index);
            }
            indices.replaceAll((key,value)->List.copyOf(value));criteria.put(id,Map.copyOf(indices));
            var display=doc.has("display")?doc.getAsJsonObject("display"):null;
            String icon="minecraft:paper";
            if(display!=null&&display.has("icon")){var value=display.getAsJsonObject("icon");icon=value.has("id")?value.get("id").getAsString():"minecraft:paper";if(value.has("components")&&value.getAsJsonObject("components").has("minecraft:item_model"))icon=value.getAsJsonObject("components").get("minecraft:item_model").getAsString();}
            String parent=parents.get(id);var point=layout.getOrDefault(id,new Point(0,0));
            var title=display==null?null:display.get("title");var description=display==null?null:display.get("description");
            nodes.add(new AdvancementService.Node(id,parent,icons.apply(icon),text(title,id),text(description,""),translation(title),translation(description),
                display!=null&&display.has("frame")?AdvancementService.Frame.valueOf(display.get("frame").getAsString().toUpperCase(Locale.ROOT)):AdvancementService.Frame.TASK,
                display!=null&&(!display.has("show_toast")||display.get("show_toast").getAsBoolean()),display!=null&&display.has("announce_to_chat")&&display.get("announce_to_chat").getAsBoolean(),
                display==null||display.has("hidden")&&display.get("hidden").getAsBoolean(),groups.size(),point.x(),point.y()));
            var reward=doc.has("rewards")?doc.getAsJsonObject("rewards"):new JsonObject();var recipes=new ArrayList<String>();
            if(reward.has("recipes"))for(var recipe:reward.getAsJsonArray("recipes"))recipes.add(recipe.getAsString());
            rewards.put(id,new Rewards(reward.has("experience")?reward.get("experience").getAsInt():0,List.copyOf(recipes)));
        }
        return new Plan(List.copyOf(nodes),Map.copyOf(criteria),Map.copyOf(rewards),Set.copyOf(invisible));
    }
    private record Point(float x,float y) { }
    private static Map<String,Point> layout(List<String> order,Map<String,String> parents,Set<String> invisible){
        var children=new LinkedHashMap<String,List<String>>();var roots=new ArrayList<String>();
        for(String id:order){
            if(invisible.contains(id))continue;
            children.computeIfAbsent(id,key->new ArrayList<>());
            String parent=parents.get(id);while(parent!=null&&invisible.contains(parent))parent=parents.get(parent);
            if(parent==null)roots.add(id);else children.computeIfAbsent(parent,key->new ArrayList<>()).add(id);
        }
        var points=new HashMap<String,Point>();float[] row={0};
        for(String root:roots)place(root,0,children,points,row);
        return points;
    }
    private static void place(String id,int depth,Map<String,List<String>> children,Map<String,Point> points,float[] row){
        var branches=children.get(id);float y;
        if(branches.isEmpty())y=row[0]++;
        else {for(String child:branches)place(child,depth+1,children,points,row);y=(points.get(branches.getFirst()).y()+points.get(branches.getLast()).y())/2;}
        points.put(id,new Point(depth,y));
    }
    private static String translation(JsonElement value){return value!=null&&value.isJsonObject()&&value.getAsJsonObject().has("translate")?value.getAsJsonObject().get("translate").getAsString():null;}
    private static String text(JsonElement value,String fallback){if(value==null)return fallback;if(value.isJsonPrimitive())return value.getAsString();var object=value.getAsJsonObject();return object.has("text")?object.get("text").getAsString():translation(value)==null?fallback:translation(value);}
    private static void visit(String id,Map<String,JsonObject> docs,Map<String,String> parents,Set<String> visiting,Set<String> done,List<String> result){
        if(done.contains(id))return;if(!docs.containsKey(id)||!visiting.add(id))throw new IllegalArgumentException("Missing or cyclic advancement parent: "+id);
        String parent=parents.get(id);if(parent!=null)visit(parent,docs,parents,visiting,done,result);visiting.remove(id);done.add(id);result.add(id);
    }
}
