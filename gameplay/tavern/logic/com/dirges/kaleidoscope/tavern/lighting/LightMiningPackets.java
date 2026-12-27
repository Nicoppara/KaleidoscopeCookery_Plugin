package com.dirges.kaleidoscope.tavern.lighting;

import java.lang.invoke.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.Consumer;
import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.ints.IntList;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.util.FriendlyByteBuf;
import org.bukkit.Location;

/** Native packets and unframed buffer views; no world/entity state is read on a channel thread. */
final class LightMiningPackets {
    enum Raw { PASS,REPLACE,APPEND,RESTORE,LEAVE,REMOVED,HIDE }
    private final int rawBlock,rawSection,rawChunk,rawForget,rawSpawn,rawRemove,rawRespawn,rawConfiguration;
    final Class<?> block,section,spawn,removed,respawn,configuration,chunkData,forgotten;
    @SuppressWarnings("unchecked") LightMiningPackets(){
        var ids=(Map<String,Integer>)call("ids");rawBlock=id(ids,"block_update");rawSection=id(ids,"section_blocks_update");rawChunk=id(ids,"level_chunk_with_light");rawForget=id(ids,"forget_level_chunk");rawSpawn=id(ids,"add_entity");rawRemove=id(ids,"remove_entities");rawRespawn=id(ids,"respawn");rawConfiguration=id(ids,"start_configuration");
        var types=(Map<String,Class<?>>)call("types");block=types.get("block");section=types.get("section");spawn=types.get("spawn");removed=types.get("removed");respawn=types.get("respawn");configuration=types.get("configuration");chunkData=types.get("chunk");forgotten=types.get("forgotten");
    }
    private static Object call(String operation,Object... args){return com.dirges.kaleidoscope.runtime.util.NativeGameplay.bridge().packetOperation(operation,args);}
    private static int id(Map<String,Integer> ids,String name){var result=ids.get("minecraft:"+name);if(result==null)throw new IllegalStateException("Missing native play packet "+name);return result;}
    Object update(Object pos,Object state){return call("update",pos,state);}
    Object lighting(Location point){return call("lighting",point);}
    Object position(Object packet){return call("position",packet);}
    Object state(Object packet){return call("state",packet);}
    int spawnId(Object packet){return (int)call("spawn",packet);}
    boolean removes(Object packet,int id){return (boolean)call("removes",packet,id);}
    boolean sameChunk(Object packet,BlockPos point){return (boolean)call("chunk",packet,point.x()>>4,point.z()>>4);}
    void emit(Object packet,Consumer<Object> sink){call("emit",packet,sink);}
    // ByteBuf writes reach this handler before NMS/CE encoding; read a view and leave framing/remapping to the pipeline.
    Raw raw(ByteBuf packet,BlockPos point,int expected,Furniture furniture){
        if(!packet.isReadable())return Raw.PASS;var reader=new FriendlyByteBuf(packet.duplicate());int type=reader.readVarInt();
        if(type==rawRespawn||type==rawConfiguration)return Raw.LEAVE;
        if(type==rawBlock){var at=reader.readBlockPos();int state=reader.readVarInt();return point.equals(at)?state==expected?Raw.REPLACE:Raw.RESTORE:Raw.PASS;}
        if(type==rawSpawn)return furniture.hitboxByEntityId(reader.readVarInt())!=null?Raw.HIDE:Raw.PASS;
        if(type==rawRemove){int count=reader.readVarInt();if(count<0||count>reader.readableBytes())throw new IllegalArgumentException("Invalid entity removal count");for(int i=0;i<count;i++)if(reader.readVarInt()==furniture.metaDataEntityId)return Raw.REMOVED;return Raw.PASS;}
        if(type==rawChunk)return reader.readInt()==point.x()>>4&&reader.readInt()==point.z()>>4?Raw.RESTORE:Raw.PASS;
        if(type==rawForget)return reader.readLong()==((long)(point.x()>>4)&0xffffffffL|((long)(point.z()>>4)&0xffffffffL)<<32)?Raw.LEAVE:Raw.PASS;
        if(type==rawSection){
            if(reader.readLong()!=sectionAt(point))return Raw.PASS;
            int count=reader.readVarInt();if(count<0||count>reader.readableBytes())throw new IllegalArgumentException("Invalid section update count");int local=localAt(point);
            for(int i=0;i<count;i++){long entry=reader.readVarLong();if((entry&0xfff)==local)return entry>>>12==expected?Raw.APPEND:Raw.RESTORE;}
        }
        return Raw.PASS;
    }
    private static long sectionAt(BlockPos point){return ((long)(point.x()>>4)&0x3fffffL)<<42|((long)(point.z()>>4)&0x3fffffL)<<20|((long)(point.y()>>4)&0xfffffL);}
    private static int localAt(BlockPos point){return (point.x()&15)<<8|(point.z()&15)<<4|point.y()&15;}
    Object sectionState(Object packet,BlockPos point){return call("section",packet,point.x(),point.y(),point.z());}
}
