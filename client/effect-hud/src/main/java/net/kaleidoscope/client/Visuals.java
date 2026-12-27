package net.kaleidoscope.client;

import java.nio.ByteBuffer;
import java.util.UUID;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;

public final class Visuals {
    private enum Kind { NUMB, PRESS, EAT, PAINT }
    private record Cue(Type<Cue> type,byte[] data) implements CustomPacketPayload {}
    private record State(UUID uuid,long start,int ticks,boolean off,Kind kind,net.minecraft.world.item.ItemStack tool) {}
    private static final Int2ObjectOpenHashMap<State> actions=new Int2ObjectOpenHashMap<>();
    private static long clock,numbUntil;
    private static Object world;
    private static int paintings;
    public static int paintings(){return paintings;}
    static void register(){
        bind("numb_crosshair/self_v1",Kind.NUMB);
        bind("oil_press_strike/v2",Kind.PRESS);
        bind("skewer_eating/v1",Kind.EAT);
        bind("painting_shapes/v1",Kind.PAINT);
        ClientPlayConnectionEvents.DISCONNECT.register((handler,client)->{reset(null);paintings=0;});
        ClientTickEvents.END_CLIENT_TICK.register(client->{
            if(world!=client.level) reset(client.level);
            if(client.level==null || client.isPaused()) return;
            clock++;
            if(!actions.isEmpty()) actions.int2ObjectEntrySet().removeIf(e->expired(e.getIntKey(),e.getValue()));
        });
    }
    private static void reset(Object next){
        world=next;
        actions.clear();
        numbUntil=0;
    }
    private static void bind(String path,Kind kind){
        var type=new CustomPacketPayload.Type<Cue>(Identifier.parse("dirges_kaleidoscope:"+path));
        StreamCodec<RegistryFriendlyByteBuf,Cue> codec=StreamCodec.of((b,c)->b.writeBytes(c.data),b->{
            if(b.readableBytes()>28){b.skipBytes(b.readableBytes());return new Cue(type,new byte[]{-1});}
            byte[] data=new byte[b.readableBytes()];
            b.readBytes(data);
            return new Cue(type,data);
        });
        PayloadTypeRegistry.clientboundPlay().register(type,codec);
        ClientPlayNetworking.registerGlobalReceiver(type,(cue,ctx)->receive(kind,cue.data));
    }
    private static void receive(Kind kind,byte[] data){
        if(kind==Kind.PAINT){if(data.length==1 && (data[0]&~63)==0) paintings=data[0];return;}
        var client=Minecraft.getInstance();
        if(client.level==null)return;
        if(world!=client.level) reset(client.level);
        if(data.length==0){
            if(kind==Kind.NUMB) numbUntil=0;
            return;
        }
        if(data.length!=switch(kind){case PRESS->28;case EAT->25;default->21;})return;
        var in=ByteBuffer.wrap(data);
        int id=in.getInt();
        var uuid=new UUID(in.getLong(),in.getLong());
        if(!(client.level.getEntity(id) instanceof Player actor) || !actor.getUUID().equals(uuid))return;
        switch(kind){

            case NUMB -> {if(actor==client.player)numbUntil=in.get()==1?clock+70:0;}
            case PRESS -> {
                in.getInt();
                boolean off=in.getInt()==-1;
                var tool=off?actor.getOffhandItem():actor.getMainHandItem();
                if(!tool.isEmpty())actions.put(id,new State(uuid,clock,Motion.PRESS_TICKS,off,kind,tool.copy()));
            }
            case EAT -> {
                int ticks=in.getInt();
                if(ticks>0 && ticks<=1200)actions.put(id,new State(uuid,clock,ticks,in.get()!=0,kind,net.minecraft.world.item.ItemStack.EMPTY));
                else if(ticks==0)actions.remove(id);
            }
            default -> {}
        }
    }
    private static boolean expired(int id,State state){
        var level=Minecraft.getInstance().level;
        if(clock-state.start>=state.ticks || level==null)return true;
        var actor=level.getEntity(id);
        return actor==null || !actor.getUUID().equals(state.uuid);
    }

    public static Strike strike(int id){
        if(actions.isEmpty())return null;
        var state=actions.get(id);
        if(state==null || state.kind!=Kind.PRESS || expired(id,state))return null;
        var client=Minecraft.getInstance();
        if(!(client.level.getEntity(id) instanceof Player player))return null;
        var held=state.off?player.getOffhandItem():player.getMainHandItem();
        if(!net.minecraft.world.item.ItemStack.isSameItem(held,state.tool))return null;
        float time=clock-state.start+client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        return new Strike(state.off,Motion.press(time));
    }
    public record Strike(boolean off,Motion.Press motion){
        public float arm(float rest){return motion.arm(rest);}
        public void transform(com.mojang.blaze3d.vertex.PoseStack pose,boolean first,boolean right){
            pose.translate(motion.x(first,right?1:-1),motion.y(first),motion.z(first));
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(motion.angle(first)));
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180));
            float scale=motion.scale();
            pose.scale(scale,scale,scale);
        }
    }

    public static boolean numb(){
        return clock<numbUntil && Minecraft.getInstance().options.getCameraType().isFirstPerson();
    }
    public static float pose(int id,boolean off,boolean eating){
        if(!eating || actions.isEmpty())return 0;
        var state=actions.get(id);
        if(state==null || state.kind!=Kind.EAT || state.off!=off || expired(id,state))return 0;
        float t=clock-state.start+Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        return Motion.bite(t,state.ticks)*.48f;
    }
}
