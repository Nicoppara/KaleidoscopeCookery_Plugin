package net.kaleidoscope.client;

import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.PacketEncoder;
import net.kaleidoscope.lib.api.client.*;

public final class PlayChannels {
    private static volatile Channel connection;
    private static final Set<String> server=new HashSet<>();

    public static boolean active(Channel channel) { return connection==channel; }
    public static void join(Channel channel) {
        connection=channel;
        channel.closeFuture().addListener(future->Minecraft.getInstance().execute(()->{
            if (active(channel)) { connection=null; reset(); }
        }));
        Minecraft.getInstance().execute(()->{
            if (!active(channel)) return;
            reset();
            write("minecraft:register",ClientProtocol.BASIC.getBytes(StandardCharsets.UTF_8));
        });
    }
    private static void reset(){
        server.clear();
        EffectHudClient.clear(Minecraft.getInstance());
        Visuals.clear();
        KitchenPreviewHud.clear();
    }
    public static boolean canSend(String name){return connection!=null && server.contains(ClientProtocol.BASIC);}
    // The play protocol index is taken from each client's GameProtocols registration table.
    // Only the payload is pre-encoded. Vanilla still handles framing and compression.
    static void send(String name,byte[] data){
        write(ClientProtocol.BASIC,ClientProtocol.encode(name,data));
    }
    private static void write(String name,byte[] data){
        Channel ch=connection;
        if(ch==null || !ch.isActive()) return;
        ch.eventLoop().execute(()->{
            if(!active(ch)||!ch.isActive()) return;
            var encoder=ch.pipeline().context(PacketEncoder.class);
            if(encoder==null) return;
            var frame=ch.alloc().buffer(data.length+name.length()+2);
            frame.writeByte(PLAY_PAYLOAD_ID);
            frame.writeByte(name.length());
            frame.writeCharSequence(name,StandardCharsets.US_ASCII);
            frame.writeBytes(data);
            encoder.writeAndFlush(frame);
        });
    }
    public static void accept(Channel ch,ByteBuf frame){
        if(frame.readableBytes()<2 || frame.readableBytes()>32896) return;
        while(frame.isReadable() && frame.readByte()<0) {}
        if(!frame.isReadable())return;
        int length=frame.readUnsignedByte();
        if(length>100 || frame.readableBytes()<length)return;
        String name=frame.readCharSequence(length,StandardCharsets.US_ASCII).toString();
        if(!ClientProtocol.BASIC.equals(name)&&!name.equals("minecraft:register")&&!name.equals("minecraft:unregister"))return;
        byte[] data=new byte[frame.readableBytes()];
        frame.readBytes(data);
        Minecraft.getInstance().execute(()->{
            if(!active(ch))return;
            if(ClientProtocol.BASIC.equals(name)) {
                PlayMessages.receive(data);
            } else {
                for(String key:new String(data,StandardCharsets.UTF_8).split("\0")){
                    if(ClientProtocol.BASIC.equals(key)){
                        if(name.equals("minecraft:register")) server.add(key);
                        else server.remove(key);
                    }
                }
            }
        });
    }
}
