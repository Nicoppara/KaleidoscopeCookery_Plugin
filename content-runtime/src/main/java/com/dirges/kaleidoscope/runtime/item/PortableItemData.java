package com.dirges.kaleidoscope.runtime.item;

import com.dirges.kaleidoscope.runtime.util.NativeGameplay;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.ItemBuildContext;
import net.momirealms.craftengine.core.item.processor.ItemProcessors;
import net.momirealms.craftengine.core.util.Key;
import org.yaml.snakeyaml.*;
import org.yaml.snakeyaml.nodes.*;

/** Explicit CE processors retain components that the older CE native factory otherwise skips. */
public final class PortableItemData {
    private static final String COMPONENTS="kaleidoscope_lib:components",REMAINDER="kaleidoscope_lib:remainder";
    private static boolean registered;
    private PortableItemData(){ }
    public static synchronized void register(){
        if(registered)return;
        ItemProcessors.register(Key.of(COMPONENTS),value->{var fields=new LinkedHashMap<>(value.getAsMap());return context->apply(context,fields);});
        ItemProcessors.register(Key.of(REMAINDER),value->{var fields=value.getAsSection();String id=fields.getNonNullString("id");int count=fields.getInt("count",1);if(count<1)throw new IllegalArgumentException("Invalid remainder count");return context->{
            Item remainder=Item.byId(Key.of(id));if(remainder==null||remainder.isEmpty())throw new IllegalStateException("Missing remainder "+id);
            var bridge=NativeGameplay.bridge();var target=bridge.mirrorItem(context.item().minecraftItem());var stack=bridge.copyItem(remainder.minecraftItem());stack.setAmount(count);bridge.component(target,"minecraft:use_remainder",bridge.encodeItem(stack));
        };});registered=true;
    }
    static void apply(ItemBuildContext context,Map<String,Object> fields){
        var bridge=NativeGameplay.bridge();var stack=bridge.mirrorItem(context.item().minecraftItem());
        // Old food owns eat_seconds/remainder; apply its base before the independent newer fields.
        if(fields.containsKey("minecraft:food"))bridge.component(stack,"minecraft:food",fields.get("minecraft:food"));
        else if(fields.containsKey("food"))bridge.component(stack,"minecraft:food",fields.get("food"));
        fields.forEach((key,value)->{if(!key.equals("food")&&!key.equals("minecraft:food"))bridge.component(stack,key.indexOf(':')<0?"minecraft:"+key:key,value);});
    }
    public static void prepare(Path directory,String namespace)throws IOException{rewrite(directory,namespace,false);}
    public static void restore(Path directory,String namespace)throws IOException{rewrite(directory,namespace,true);}
    private static void rewrite(Path directory,String namespace,boolean restore)throws IOException{
        register();Path root=directory.toRealPath();Path config=root.resolve("configuration");if(!Files.isDirectory(config))return;
        try(var files=Files.walk(config)){
            for(Path path:files.filter(Files::isRegularFile).filter(p->p.toString().endsWith(".yml")).toList()){
                Path file=path.toRealPath();if(!file.startsWith(root))throw new IOException("Item configuration escaped pack");
                byte[] before=Files.readAllBytes(file);var loader=new LoaderOptions();loader.setProcessComments(true);loader.setAllowDuplicateKeys(false);
                var dumper=new DumperOptions();dumper.setProcessComments(true);var yaml=new Yaml(new org.yaml.snakeyaml.constructor.SafeConstructor(loader),new org.yaml.snakeyaml.representer.Representer(dumper),dumper,loader);
                Node tree=yaml.compose(new StringReader(new String(before,StandardCharsets.UTF_8)));
                String revision=NativeGameplay.bridge().revision();
                Set<String> unsupported=revision.equals("v1_21_R2")?Set.of("consumable","custom_model_data"):Set.of("v1_21_R3","v1_21_R4","v1_21_R5","v1_21_R6").contains(revision)?Set.of("consumable"):Set.of();
                if(!adapt(tree,namespace,restore,unsupported,false))continue;
                var output=new StringWriter();yaml.serialize(tree,output);byte[] after=output.toString().getBytes(StandardCharsets.UTF_8);
                String hash;try{hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(before)).substring(0,16);}catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
                Path backup=file.resolveSibling(file.getFileName()+".pre-portable-components-"+hash+".bak");
                if(Files.exists(backup)){if(!Arrays.equals(before,Files.readAllBytes(backup)))throw new IOException("Conflicting component backup");}else Files.write(backup,before,StandardOpenOption.CREATE_NEW);
                Path temp=Files.createTempFile(file.getParent(),"portable-components-",".tmp");try{Files.write(temp,after);if(!Arrays.equals(before,Files.readAllBytes(file)))throw new IOException("Item configuration changed during migration");Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(temp);}
            }
        }
    }
    static boolean adapt(Node root,String namespace)throws IOException{return adapt(root,namespace,false);}
    static boolean adapt(Node root,String namespace,boolean restore)throws IOException{return adapt(root,namespace,restore,Set.of("consumable","use_remainder","equippable","custom_model_data"),true);}
    static boolean adapt(Node root,String namespace,boolean restore,Set<String> unsupported,boolean legacyRemainder)throws IOException{
        Node items=child(root,"items");if(!(items instanceof MappingNode mapping))return false;boolean changed=false;
        for(var entry:mapping.getValue())if(entry.getKeyNode() instanceof ScalarNode id&&id.getValue().startsWith(namespace+":")){
            Node value=child(entry.getValueNode(),"data");if(!(value instanceof MappingNode data))continue;
            for(String field:List.of("components","use_remainder")){
                String portable=field.equals("components")?COMPONENTS:REMAINDER;String key=restore?portable:field,target=restore?field:portable;
                Node source=child(data,key);if(source==null)continue;Node existing=child(data,target);
                if(field.equals("components")){
                    if(!(source instanceof MappingNode sourceMap)||existing!=null&&!(existing instanceof MappingNode))throw new IOException("Invalid item component map");
                    var moved=new ArrayList<NodeTuple>();var retained=new ArrayList<NodeTuple>();
                    for(var pair:sourceMap.getValue()){
                        if(!(pair.getKeyNode() instanceof ScalarNode name))throw new IOException("Invalid component key");
                        String component=name.getValue();boolean transfer=restore||unsupported.contains(component.startsWith("minecraft:")?component.substring(10):component);
                        (transfer?moved:retained).add(pair);
                    }
                    if(moved.isEmpty())continue;
                    var merged=new ArrayList<NodeTuple>();if(existing instanceof MappingNode prior)merged.addAll(prior.getValue());
                    for(var pair:moved){String component=((ScalarNode)pair.getKeyNode()).getValue();if(merged.stream().anyMatch(p->p.getKeyNode() instanceof ScalarNode name&&name.getValue().equals(component)))throw new IOException("Conflicting component "+component);merged.add(pair);}
                    data.getValue().removeIf(p->p.getKeyNode() instanceof ScalarNode name&&(name.getValue().equals(key)||name.getValue().equals(target)));
                    if(!retained.isEmpty())data.getValue().add(new NodeTuple(new ScalarNode(Tag.STR,key,null,null,DumperOptions.ScalarStyle.PLAIN),new MappingNode(Tag.MAP,retained,DumperOptions.FlowStyle.BLOCK)));
                    data.getValue().add(new NodeTuple(new ScalarNode(Tag.STR,target,null,null,DumperOptions.ScalarStyle.PLAIN),new MappingNode(Tag.MAP,merged,DumperOptions.FlowStyle.BLOCK)));changed=true;continue;
                }
                if(!restore&&!legacyRemainder)continue;
                if(existing!=null)throw new IOException("Both native and portable "+key+" are configured for "+id.getValue());
                var fields=data.getValue();for(int i=0;i<fields.size();i++)if(fields.get(i).getKeyNode() instanceof ScalarNode name&&name.getValue().equals(key)){
                    var renamed=new ScalarNode(Tag.STR,target,null,null,DumperOptions.ScalarStyle.PLAIN);renamed.setBlockComments(name.getBlockComments());renamed.setInLineComments(name.getInLineComments());fields.set(i,new NodeTuple(renamed,source));changed=true;break;
                }
            }
        }return changed;
    }
    private static Node child(Node node,String key)throws IOException{if(!(node instanceof MappingNode map))return null;Node result=null;for(var field:map.getValue())if(field.getKeyNode() instanceof ScalarNode name&&name.getValue().equals(key)){if(result!=null)throw new IOException("Duplicate item data key: "+key);result=field.getValueNode();}return result;}
}
