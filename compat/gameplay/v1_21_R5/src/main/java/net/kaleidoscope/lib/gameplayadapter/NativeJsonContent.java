package net.kaleidoscope.lib.gameplayadapter;

import com.google.gson.*;

import java.util.*;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.item.enchantment.Enchantment;
import org.bukkit.craftbukkit.v1_21_R5.CraftRegistry;
import org.bukkit.craftbukkit.v1_21_R5.CraftServer;
import net.kaleidoscope.lib.api.nativebridge.NativeBridge.PreparedMutation;

import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.tags.*;
import org.bukkit.plugin.Plugin;

/** Merges tag membership without invoking a server resource reload. */
final class NativeJsonContent {
    private NativeJsonContent() { }
    static PreparedMutation prepare(Plugin plugin,String namespace,Map<String,String> definitions) {
        var enchantments=new LinkedHashMap<net.minecraft.resources.ResourceLocation,JsonObject>();
        var songs=new LinkedHashMap<net.minecraft.resources.ResourceLocation,JsonObject>();
        var tags=new LinkedHashMap<String,Map<net.minecraft.resources.ResourceLocation,JsonObject>>();
        for(var entry:new TreeMap<>(definitions).entrySet()) {
            String path=entry.getKey();String[] parts=path.split("/",3);
            if(parts.length!=3||!path.endsWith(".json")||path.contains("..")||!parts[0].equals(namespace)&&!parts[0].equals("minecraft"))throw new IllegalArgumentException("Invalid native tag: "+path);
            var json=JsonParser.parseString(entry.getValue()).getAsJsonObject();
            if(!parts[1].equals("tags")) {
                if(!parts[0].equals(namespace)||parts[0].equals("minecraft"))
                    throw new IllegalArgumentException("Foreign registry entry: "+path);
                var name=net.minecraft.resources.ResourceLocation.parse(namespace+":"+parts[2].substring(0,parts[2].length()-5));
                switch(parts[1]) {
                    case "enchantment" -> enchantments.put(name,json);
                    case "jukebox_song" -> songs.put(name,json);
                    default -> throw new IllegalArgumentException("Unsupported resource: "+path);
                }
                continue;
            }
            int slash=parts[2].indexOf('/');if(slash<1)throw new IllegalArgumentException("Invalid native tag: "+path);
            String type=parts[2].substring(0,slash);
            var id=net.minecraft.resources.ResourceLocation.parse(parts[0]+":"+parts[2].substring(slash+1,parts[2].length()-5));
            if(parts[0].equals("minecraft")&&json.has("replace")&&json.get("replace").getAsBoolean())throw new IllegalArgumentException("Cannot replace vanilla tag: "+id);
            tags.computeIfAbsent(type,ignored->new LinkedHashMap<>()).put(id,json);
        }
        var mutations=new ArrayList<PreparedMutation>();
        var enchantmentTags=tags.remove("enchantment");
        for(var entry:tags.entrySet())mutations.add(switch(entry.getKey()) {
            case "block" -> tagMutation(org.bukkit.craftbukkit.v1_21_R5.CraftRegistry.getMinecraftRegistry(Registries.BLOCK),entry.getValue());
            case "item" -> tagMutation(org.bukkit.craftbukkit.v1_21_R5.CraftRegistry.getMinecraftRegistry(Registries.ITEM),entry.getValue());
            case "damage_type" -> tagMutation(org.bukkit.craftbukkit.v1_21_R5.CraftRegistry.getMinecraftRegistry(Registries.DAMAGE_TYPE),entry.getValue());
            default -> throw new IllegalArgumentException("Unsupported native tag registry: "+entry.getKey());
        });
        return new PreparedMutation() {
            final Deque<PreparedMutation> applied=new ArrayDeque<>();
            void apply(PreparedMutation mutation) throws Exception {
                applied.push(mutation);
                mutation.commit();
            }
            public void commit() throws Exception {
                for(var mutation:mutations) apply(mutation);
                // Item tags must be bound before the enchantment codec resolves supported_items.
                if(!enchantments.isEmpty() || !songs.isEmpty()) {
                    var access=((CraftServer)plugin.getServer()).getServer().registryAccess();
                    var ops=RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE,access);
                    if(!enchantments.isEmpty()) apply(prepareEnchantments(enchantments,ops));
                    if(!songs.isEmpty()) {
                        var snapshot=new NativeRegistries.Snapshot<>((MappedRegistry<JukeboxSong>)CraftRegistry.getMinecraftRegistry(Registries.JUKEBOX_SONG));
                        songs.forEach((id,json)->snapshot.add(id,JukeboxSong.DIRECT_CODEC.parse(ops,json)
                            .getOrThrow(message->new IllegalArgumentException(id+": "+message)),null));
                        apply(publish(snapshot));
                    }
                }
                if(enchantmentTags!=null) apply(tagMutation(CraftRegistry.getMinecraftRegistry(Registries.ENCHANTMENT),enchantmentTags));
            }
            public void rollback() throws Exception {
                Exception failure=null;
                while(!applied.isEmpty()) try { applied.pop().rollback(); }
                catch(Exception e){ if(failure==null) failure=e; else failure.addSuppressed(e); }
                if(failure!=null) throw failure;
            }
        };
    }

    private static PreparedMutation publish(NativeRegistries.Snapshot<?> snapshot) {
        return new PreparedMutation() {
            public void commit(){snapshot.commit();}
            public void rollback(){snapshot.rollback();}
        };
    }

    static PreparedMutation prepareEnchantments(Map<net.minecraft.resources.ResourceLocation,JsonObject> entries,RegistryOps<JsonElement> ops) {
        var registry=(MappedRegistry<Enchantment>)CraftRegistry.getMinecraftRegistry(Registries.ENCHANTMENT);
        var snapshot=new NativeRegistries.Snapshot<>(registry);
        // Mutual exclusions can point forward, so allocate all holders before binding values.
        var holders=new HashMap<net.minecraft.resources.ResourceLocation,Holder.Reference<Enchantment>>();
        for(var id:entries.keySet())
            holders.put(id,Holder.Reference.createStandAlone(registry,ResourceKey.create(registry.key(),id)));
        entries.forEach((id,source)->{
            var json=source.deepCopy();
            var excluded=json.get("exclusive_set");
            if(excluded!=null && excluded.isJsonArray()) json.remove("exclusive_set");
            var value=Enchantment.DIRECT_CODEC.parse(ops,json)
                .getOrThrow(message->new IllegalArgumentException(id+": "+message));
            if(excluded!=null && excluded.isJsonArray()) {
                var refs=new ArrayList<Holder<Enchantment>>();
                for(var target:excluded.getAsJsonArray()) {
                    var key=net.minecraft.resources.ResourceLocation.parse(target.getAsString());
                    var holder=holders.getOrDefault(key,snapshot.names.get(key));
                    if(holder==null) throw new IllegalArgumentException(id+" excludes unknown enchantment "+key);
                    refs.add(holder);
                }
                value=new Enchantment(value.description(),value.definition(),HolderSet.direct(refs),value.effects());
            }
            snapshot.add(id,value,holders.get(id));
        });
        return publish(snapshot);
    }

    private static <T> PreparedMutation tagMutation(Registry<T> registry,Map<net.minecraft.resources.ResourceLocation,JsonObject> definitions) {
        var before=new LinkedHashMap<TagKey<T>,List<Holder<T>>>();
        registry.getTags().forEach(tag->before.put(tag.key(),tag.stream().toList()));
        var after=new LinkedHashMap<>(before);var visiting=new HashSet<net.minecraft.resources.ResourceLocation>();var resolved=new HashSet<net.minecraft.resources.ResourceLocation>();
        for(var id:definitions.keySet())resolve(registry,id,definitions,before,after,visiting,resolved);
        return new PreparedMutation(){public void commit(){applyTags(registry,after);}public void rollback(){applyTags(registry,before);}};
    }
    private static <T> List<Holder<T>> resolve(Registry<T> registry,net.minecraft.resources.ResourceLocation id,Map<net.minecraft.resources.ResourceLocation,JsonObject> definitions,Map<TagKey<T>,List<Holder<T>>> before,Map<TagKey<T>,List<Holder<T>>> after,Set<net.minecraft.resources.ResourceLocation> visiting,Set<net.minecraft.resources.ResourceLocation> resolved) {
        var key=TagKey.create(registry.key(),id);var definition=definitions.get(id);
        if(definition==null||resolved.contains(id))return after.get(key);
        if(!visiting.add(id))throw new IllegalArgumentException("Cyclic native tag: "+id);
        var members=new LinkedHashSet<Holder<T>>();
        if(!definition.has("replace")||!definition.get("replace").getAsBoolean())members.addAll(before.getOrDefault(key,List.of()));
        for(var value:definition.getAsJsonArray("values")) {
            String target=value.isJsonPrimitive()?value.getAsString():value.getAsJsonObject().get("id").getAsString();
            boolean required=value.isJsonPrimitive()||!value.getAsJsonObject().has("required")||value.getAsJsonObject().get("required").getAsBoolean();
            if(target.startsWith("#")) {
                var included=resolve(registry,net.minecraft.resources.ResourceLocation.parse(target.substring(1)),definitions,before,after,visiting,resolved);
                if(included==null&&required)throw new IllegalArgumentException("Missing required native tag: "+target);
                if(included!=null)members.addAll(included);
            }else {
                var holder=registry.get(ResourceKey.create(registry.key(),net.minecraft.resources.ResourceLocation.parse(target)));
                if(holder.isEmpty()&&required)throw new IllegalArgumentException("Missing required native tag member: "+target);
                holder.ifPresent(members::add);
            }
        }
        visiting.remove(id);resolved.add(id);var result=List.copyOf(members);after.put(key,result);return result;
    }
    private static <T> void applyTags(Registry<T> registry,Map<TagKey<T>,List<Holder<T>>> tags) { ((MappedRegistry<T>)registry).prepareTagReload(new TagLoader.LoadResult<>(registry.key(),tags)).apply(); }
}
