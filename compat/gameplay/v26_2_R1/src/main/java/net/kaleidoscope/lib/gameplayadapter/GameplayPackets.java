package net.kaleidoscope.lib.gameplayadapter;

import java.util.*;
import java.util.function.Consumer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.bukkit.Location;

/** Transport snapshots only; never reads an entity or world from a channel callback. */
final class GameplayPackets {
    static Object call(String operation,Object[] a){return switch(operation){
        case "dedicated_head_supported" -> true;
        case "dedicated_head" -> dedicatedHead((int)a[0],(int)a[1],(int)a[2],(String)a[3]);
        case "types" -> Map.of("block",ClientboundBlockUpdatePacket.class,"section",ClientboundSectionBlocksUpdatePacket.class,"spawn",ClientboundAddEntityPacket.class,"removed",ClientboundRemoveEntitiesPacket.class,"respawn",ClientboundRespawnPacket.class,"configuration",ClientboundStartConfigurationPacket.class,"chunk",ClientboundLevelChunkWithLightPacket.class,"forgotten",ClientboundForgetLevelChunkPacket.class);
        case "ids" -> ids();
        case "update" -> new ClientboundBlockUpdatePacket((BlockPos)a[0],(net.minecraft.world.level.block.state.BlockState)a[1]);
        case "lighting" -> lighting((Location)a[0]);
        case "position" -> ((ClientboundBlockUpdatePacket)a[0]).getPos();
        case "state" -> ((ClientboundBlockUpdatePacket)a[0]).getBlockState();
        case "spawn" -> ((ClientboundAddEntityPacket)a[0]).getId();
        case "removes" -> ((ClientboundRemoveEntitiesPacket)a[0]).getEntityIds().contains((int)a[1]);
        case "chunk" -> sameChunk(a[0],(int)a[1],(int)a[2]);
        case "section" -> section((ClientboundSectionBlocksUpdatePacket)a[0],(int)a[1],(int)a[2],(int)a[3]);
        case "emit" -> {emit((Packet<?>)a[0],(Consumer<Object>)a[1]);yield null;}
        case "entity_position" -> position((int)a[0],(double)a[1],(double)a[2],(double)a[3]);
        case "gold_parameters" -> {var team=new net.minecraft.world.scores.PlayerTeam(new net.minecraft.world.scores.Scoreboard(),(String)a[0]);team.setColor(java.util.Optional.of(net.minecraft.world.scores.TeamColor.YELLOW));yield ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(team,true).getParameters();}
        default -> throw new IllegalArgumentException("Unknown gameplay packet operation: "+operation);
    };}
    private static Object[] dedicatedHead(int x,int y,int z,String facing) {
        var pos=new BlockPos(x,y,z);
        var direction=net.minecraft.core.Direction.valueOf(facing.toUpperCase(Locale.ROOT));
        var state=net.minecraft.world.level.block.Blocks.PLAYER_WALL_HEAD.defaultBlockState()
            .setValue(net.minecraft.world.level.block.WallSkullBlock.FACING,direction);
        var id=UUID.fromString("b74f1e6a-7fc1-4dac-a1e0-45133c340a92");
        long hi=id.getMostSignificantBits(),lo=id.getLeastSignificantBits();
        var raw=new net.minecraft.nbt.CompoundTag();
        raw.putIntArray("id",new int[]{(int)(hi>>>32),(int)hi,(int)(lo>>>32),(int)lo});
        raw.putString("name","KaleidoCarrier");
        raw.putString("texture","kaleidoscope_tavern:entity/tap_carrier");
        var codec=net.minecraft.world.item.component.ResolvableProfile.CODEC;
        var ops=net.minecraft.nbt.NbtOps.INSTANCE;
        var data=new net.minecraft.nbt.CompoundTag();
        data.put("profile",codec.encodeStart(ops,codec.parse(ops,raw).getOrThrow()).getOrThrow());
        return new Object[]{new ClientboundBlockUpdatePacket(pos,state),
            new ClientboundBlockEntityDataPacket(pos,new net.minecraft.world.level.block.entity.SkullBlockEntity(pos,state).getType(),data)};
    }
    private static Map<String,Integer> ids(){var result=new HashMap<String,Integer>();GameProtocols.CLIENTBOUND_TEMPLATE.details().listPackets((type,id)->result.put(type.id().toString(),id));return Map.copyOf(result);}
    private static boolean sameChunk(Object packet,int x,int z){
        if(packet instanceof ClientboundLevelChunkWithLightPacket chunk)return chunk.getX()==x&&chunk.getZ()==z;
        if(packet instanceof ClientboundForgetLevelChunkPacket forgotten){var at=forgotten.pos();return at.x()==x&&at.z()==z;}
        return false;
    }
    private static Object section(ClientboundSectionBlocksUpdatePacket packet,int x,int y,int z){
        Object[] found={null};packet.runUpdates((at,state)->{if(at.getX()==x&&at.getY()==y&&at.getZ()==z)found[0]=state;});return found[0];
    }
    private static Object lighting(Location at){var level=((org.bukkit.craftbukkit.CraftWorld)at.getWorld()).getHandle();return new ClientboundLightUpdatePacket(new ChunkPos(at.getBlockX()>>4,at.getBlockZ()>>4),level.getLightEngine(),null,null);}
    private static void emit(Packet<?> packet,Consumer<Object> sink){
        if(!(packet instanceof BundlePacket<?>)){sink.accept(packet);return;}
        var protocol=GameProtocols.CLIENTBOUND_TEMPLATE.bind(net.minecraft.network.RegistryFriendlyByteBuf.decorator(net.minecraft.core.RegistryAccess.EMPTY));
        var delimiters=new ArrayList<Object>();protocol.bundlerInfo().unbundlePacket(new ClientboundBundlePacket(List.of()),delimiters::add);
        if(delimiters.size()!=2||delimiters.get(0)!=delimiters.get(1))throw new IllegalStateException("Invalid native bundle delimiters");
        sink.accept(delimiters.get(0));flat(packet,sink);sink.accept(delimiters.get(1));
    }
    private static void flat(Packet<?> packet,Consumer<Object> sink){if(packet instanceof BundlePacket<?> bundle)for(var part:bundle.subPackets())flat(part,sink);else sink.accept(packet);}
    private static Object position(int id,double x,double y,double z){return new ClientboundEntityPositionSyncPacket(id,new net.minecraft.world.entity.PositionMoveRotation(new net.minecraft.world.phys.Vec3(x,y,z),net.minecraft.world.phys.Vec3.ZERO,0,0),false);}
}
