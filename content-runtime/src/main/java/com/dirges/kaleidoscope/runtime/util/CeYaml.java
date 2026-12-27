package com.dirges.kaleidoscope.runtime.util;

import org.bukkit.configuration.file.YamlConfiguration;
import org.yaml.snakeyaml.*;
import org.yaml.snakeyaml.nodes.*;
import java.io.*;
import java.util.*;

/** CE mapping keys are strings; Bukkit's YAML 1.1 constructor otherwise turns nested `on` into true. */
public final class CeYaml {
    private CeYaml(){ }
    public static YamlConfiguration load(String text)throws IOException{
        var result=new YamlConfiguration();result.options().parseComments(true);
        try{
            var loader=new LoaderOptions();loader.setCodePointLimit(8_388_608);
            var yaml=new Yaml(new org.yaml.snakeyaml.constructor.SafeConstructor(loader));Node root=yaml.compose(new StringReader(text));
            var edits=new ArrayList<Edit>();if(root!=null)keys(root,new IdentityHashMap<>(),edits);
            // Preserve comments/formatting and quote only ambiguous mapping keys. Serializing the entire
            // large item catalog before loading it again stalled Folia's global region during startup.
            var output=new StringBuilder(text);
            edits.sort(Comparator.comparingInt(Edit::start).reversed());
            for(var edit:edits)output.replace(text.offsetByCodePoints(0,edit.start),text.offsetByCodePoints(0,edit.end),edit.value);
            result.loadFromString(output.toString());return result;
        }catch(org.yaml.snakeyaml.error.YAMLException|org.bukkit.configuration.InvalidConfigurationException|IllegalArgumentException error){throw new IOException("Invalid CE configuration; original retained",error);}
    }
    private record Edit(int start,int end,String value) { }
    private static void keys(Node node,IdentityHashMap<Node,Boolean> visited,List<Edit> edits)throws IOException{
        if(visited.containsKey(node)){if(visited.get(node))throw new IOException("Recursive CE configuration; original retained");return;}visited.put(node,true);
        if(node instanceof MappingNode map){
            var entries=map.getValue();for(int i=0;i<entries.size();i++){
                var entry=entries.get(i);if(!(entry.getKeyNode() instanceof ScalarNode old))throw new IOException("CE mapping key must be a scalar");
                if(!old.getTag().equals(Tag.STR)&&!old.getTag().equals(Tag.MERGE)){
                    edits.add(new Edit(old.getStartMark().getIndex(),old.getEndMark().getIndex(),"\""+old.getValue().replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n")+"\""));
                }
                keys(entry.getValueNode(),visited,edits);
            }
        }else if(node instanceof SequenceNode list)for(Node item:list.getValue())keys(item,visited,edits);
        visited.put(node,false);
    }
}
