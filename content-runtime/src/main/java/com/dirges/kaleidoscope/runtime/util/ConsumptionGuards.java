package com.dirges.kaleidoscope.runtime.util;

import net.momirealms.craftengine.core.plugin.context.*;
import net.momirealms.craftengine.core.registry.BuiltInRegistries;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.yaml.snakeyaml.*;
import org.yaml.snakeyaml.nodes.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** CE owns these consume functions, so disabling their Java provider still cancels player consumption. */
public final class ConsumptionGuards {
    private ConsumptionGuards(){ }
    public static void register(String namespace,String plugin){
        Key key=Key.of(namespace+":enabled");if(BuiltInRegistries.COMMON_CONDITION_TYPE.getValue(key)==null)CommonConditions.register(key,section->new Condition<Context>(){@Override public boolean test(Context context){return net.kaleidoscope.lib.api.runtime.ModulePlugin.enabled(plugin);}});
    }
    public static int apply(Path pack,Set<String> namespaces,String owner)throws IOException{
        Path root=pack.toRealPath(),folder=root.resolve("configuration");if(!Files.isDirectory(folder))return 0;int changed=0;List<Path> files;
        try(var paths=Files.walk(folder)){files=paths.filter(Files::isRegularFile).filter(path->path.toString().endsWith(".yml")||path.toString().endsWith(".yaml")).sorted().toList();}
        for(Path logical:files){Path file=logical.toRealPath();if(!file.startsWith(root))throw new IOException("Consumption configuration points outside pack");byte[] before=Files.readAllBytes(file);if(before.length>8_388_608)throw new IOException("Oversized consumption configuration");
            var options=new LoaderOptions();options.setProcessComments(true);options.setCodePointLimit(8_388_608);options.setAllowDuplicateKeys(false);var dump=new DumperOptions();dump.setProcessComments(true);var yaml=new Yaml(new org.yaml.snakeyaml.constructor.SafeConstructor(options),new org.yaml.snakeyaml.representer.Representer(dump),dump,options);
            try{
                Node tree=yaml.compose(new StringReader(new String(before,StandardCharsets.UTF_8)));if(!(tree instanceof MappingNode map))continue;validate(tree,new IdentityHashMap<>());if(!(at(map,"items") instanceof MappingNode items))continue;
                var replacements=new ArrayList<NodeTuple>(items.getValue());int count=0;
                for(int index=0;index<replacements.size();index++){
                    var entry=replacements.get(index);if(!(entry.getKeyNode() instanceof ScalarNode id)||id.getValue().indexOf(':')<=0||!namespaces.contains(id.getValue().substring(0,id.getValue().indexOf(':')))||!(entry.getValueNode() instanceof MappingNode item)||!consumable(item))continue;
                    Node original=at(item,"events");if(original!=null&&original.getTag().equals(Tag.NULL))original=null;if(original!=null&&!(original instanceof SequenceNode))throw new IOException("Invalid consume events; original retained: "+id.getValue());
                    var events=original==null?new ArrayList<Node>():new ArrayList<>(((SequenceNode)original).getValue());boolean found=false,modified=false;
                    for(int eventIndex=0;eventIndex<events.size();eventIndex++)if(events.get(eventIndex) instanceof MappingNode event){
                        boolean legacy=at(event,"on")==null&&"consume".equals(value(at(event,"true")));if(!legacy&&!"consume".equals(value(at(event,"on"))))continue;
                        if(legacy){var fields=new ArrayList<>(event.getValue());for(int field=0;field<fields.size();field++)if("true".equals(value(fields.get(field).getKeyNode())))fields.set(field,new NodeTuple(text("on"),fields.get(field).getValueNode()));event=copy(event,fields);}
                        found=true;Node functions=at(event,"functions");if(functions!=null&&functions.getTag().equals(Tag.NULL))functions=null;if(functions!=null&&!(functions instanceof SequenceNode))throw new IOException("Invalid consume functions; original retained: "+id.getValue());
                        SequenceNode next=guard(functions==null?list(List.of()):(SequenceNode)functions,owner+":enabled");if(legacy||next!=functions){events.set(eventIndex,with(event,"functions",next));modified=true;}
                    }
                    if(!found){events.add(mapping("on",text("consume"),"functions",guard(list(List.of()),owner+":enabled")));modified=true;}
                    if(modified){replacements.set(index,new NodeTuple(entry.getKeyNode(),with(item,"events",original instanceof SequenceNode sequence?sequence(sequence,events):list(events))));count++;}
                }
                if(count==0)continue;MappingNode nextItems=copy(items,replacements);var output=new StringWriter();yaml.serialize(with(map,"items",nextItems),output);CeYaml.load(output.toString());save(file,before,output.toString());changed+=count;
            }catch(org.yaml.snakeyaml.error.YAMLException|IllegalArgumentException failure){throw new IOException("Invalid CE consume configuration; original retained: "+file,failure);}
        }return changed;
    }
    private static boolean consumable(MappingNode item){Node data=at(item,"data"),components=at(data,"components");Node consume=at(components,"minecraft:consumable");if(consume==null)consume=at(components,"consumable");return consume!=null?!consume.getTag().equals(Tag.NULL):present(at(components,"minecraft:food"))||present(at(components,"food"));}
    private static boolean present(Node node){return node!=null&&!node.getTag().equals(Tag.NULL);}
    private static SequenceNode guard(SequenceNode functions,String condition){
        var values=functions.getValue();if(values.size()==1&&cancel(values.getFirst(),condition)||values.size()==2&&cancel(values.getFirst(),condition)&&run(values.get(1),condition))return functions;
        var rest=new ArrayList<Node>();var copies=new IdentityHashMap<Node,Node>();for(Node function:values)if(!cancel(function,condition))rest.add(detach(function,copies));
        var result=new ArrayList<Node>();result.add(mapping("type",text("cancel_event"),"conditions",list(List.of(mapping("type",text("!"+condition))))));
        if(!rest.isEmpty())result.add(mapping("type",text("run"),"conditions",list(List.of(mapping("type",text(condition)))),"functions",sequence(functions,rest)));return list(result);
    }
    private static boolean cancel(Node node,String condition){return node instanceof MappingNode map&&keys(map).equals(Set.of("type","conditions"))&&type(map,"cancel_event")&&condition(map,"!"+condition);}
    private static boolean run(Node node,String condition){return node instanceof MappingNode map&&keys(map).equals(Set.of("type","conditions","functions"))&&type(map,"run")&&condition(map,condition)&&at(map,"functions") instanceof SequenceNode;}
    private static boolean type(Node node,String type){String value=value(at(node,"type"));return type.equals(value)||("craftengine:"+type).equals(value);}
    private static boolean condition(Node node,String type){return at(node,"conditions") instanceof SequenceNode sequence&&sequence.getValue().size()==1&&sequence.getValue().getFirst() instanceof MappingNode condition&&keys(condition).equals(Set.of("type"))&&type.equals(value(at(condition,"type")));}
    private static Set<String> keys(MappingNode map){var keys=new HashSet<String>();for(var entry:map.getValue())keys.add(value(entry.getKeyNode()));return keys;}
    private static String value(Node node){return node instanceof ScalarNode scalar?scalar.getValue():null;}
    private static Node at(Node node,String key){
        if(node instanceof MappingNode map){for(var entry:map.getValue())if(key.equals(value(entry.getKeyNode())))return entry.getValueNode();for(var entry:map.getValue())if("<<".equals(value(entry.getKeyNode()))){var inherited=entry.getValueNode();if(inherited instanceof SequenceNode sequence){for(var source:sequence.getValue()){Node found=at(source,key);if(found!=null)return found;}}else{Node found=at(inherited,key);if(found!=null)return found;}}}return null;
    }
    private static void validate(Node node,IdentityHashMap<Node,Boolean> visited)throws IOException{
        if(visited.containsKey(node)){if(visited.get(node))throw new IOException("Recursive consume configuration; original retained");return;}visited.put(node,true);
        if(node instanceof MappingNode map){var keys=new HashSet<String>();for(var entry:map.getValue()){if(!(entry.getKeyNode() instanceof ScalarNode scalar))throw new IOException("CE consume mapping keys must be scalar");if(!keys.add(scalar.getValue()))throw new IOException("Duplicate consume mapping key; original retained");validate(entry.getValueNode(),visited);}}else if(node instanceof SequenceNode sequence)for(Node child:sequence.getValue())validate(child,visited);visited.put(node,false);
    }
    private static MappingNode with(MappingNode source,String key,Node value){var entries=new ArrayList<>(source.getValue());for(int index=0;index<entries.size();index++)if(key.equals(value(entries.get(index).getKeyNode()))){entries.set(index,new NodeTuple(entries.get(index).getKeyNode(),value));return copy(source,entries);}entries.add(new NodeTuple(text(key),value));return copy(source,entries);}
    private static MappingNode copy(MappingNode source,List<NodeTuple> entries){var tuples=new ArrayList<NodeTuple>();for(var entry:entries)tuples.add(new NodeTuple(detach(entry.getKeyNode(),new IdentityHashMap<>()),entry.getValueNode() instanceof ScalarNode?detach(entry.getValueNode(),new IdentityHashMap<>()):entry.getValueNode()));var node=new MappingNode(source.getTag(),tuples,source.getFlowStyle());comments(source,node);return node;}
    private static Node detach(Node source,IdentityHashMap<Node,Node> copies){
        Node old=copies.get(source);if(old!=null)return old;Node target;
        if(source instanceof ScalarNode scalar)target=new ScalarNode(scalar.getTag(),scalar.getValue(),null,null,scalar.getScalarStyle());
        else if(source instanceof SequenceNode sequence){var result=new SequenceNode(source.getTag(),new ArrayList<>(),sequence.getFlowStyle());copies.put(source,result);for(Node child:sequence.getValue())result.getValue().add(detach(child,copies));target=result;}
        else{var map=(MappingNode)source;var result=new MappingNode(source.getTag(),new ArrayList<>(),map.getFlowStyle());copies.put(source,result);for(var entry:map.getValue())result.getValue().add(new NodeTuple(detach(entry.getKeyNode(),copies),detach(entry.getValueNode(),copies)));target=result;}
        copies.put(source,target);comments(source,target);return target;
    }
    private static void comments(Node source,Node target){target.setBlockComments(source.getBlockComments());target.setInLineComments(source.getInLineComments());target.setEndComments(source.getEndComments());}
    private static ScalarNode text(String value){return new ScalarNode(Tag.STR,value,null,null,DumperOptions.ScalarStyle.PLAIN);}
    private static SequenceNode list(List<Node> values){return new SequenceNode(Tag.SEQ,values,DumperOptions.FlowStyle.BLOCK);}
    private static SequenceNode sequence(SequenceNode source,List<Node> values){var node=new SequenceNode(source.getTag(),values,source.getFlowStyle());node.setBlockComments(source.getBlockComments());node.setInLineComments(source.getInLineComments());node.setEndComments(source.getEndComments());return node;}
    private static MappingNode mapping(Object... fields){var values=new ArrayList<NodeTuple>();for(int index=0;index<fields.length;index+=2)values.add(new NodeTuple(text((String)fields[index]),(Node)fields[index+1]));return new MappingNode(Tag.MAP,values,DumperOptions.FlowStyle.BLOCK);}
    private static void save(Path file,byte[] original,String changed)throws IOException{
        String hash;try{hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(original)).substring(0,16);}catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
        Path backup=file.resolveSibling(file.getFileName()+".pre-consumption-guard-"+hash+".bak");if(Files.exists(backup)){if(!Arrays.equals(Files.readAllBytes(backup),original))throw new IOException("Conflicting consumption backup");}else Files.write(backup,original,StandardOpenOption.CREATE_NEW);
        Path temporary=Files.createTempFile(file.getParent(),"consume-guard-",".tmp");try{Files.writeString(temporary,changed);if(!Arrays.equals(Files.readAllBytes(file),original))throw new IOException("Consumption configuration changed during migration");try{Files.move(temporary,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException unsupported){Files.move(temporary,file,StandardCopyOption.REPLACE_EXISTING);}}finally{Files.deleteIfExists(temporary);}
    }
}
