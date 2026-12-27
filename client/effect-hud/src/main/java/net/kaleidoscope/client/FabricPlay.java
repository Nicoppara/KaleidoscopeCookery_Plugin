package net.kaleidoscope.client;

import java.util.Arrays;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.kaleidoscope.lib.api.client.ClientProtocol;
import net.kaleidoscope.lib.api.client.OilSection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

record FabricPlay(byte[] frame) implements CustomPacketPayload {
    private static final Type<FabricPlay> ID = new Type<>(Identifier.parse(ClientProtocol.FULL));
    @Override public Type<FabricPlay> type() { return ID; }

    static void register() {
        StreamCodec<RegistryFriendlyByteBuf, FabricPlay> codec = StreamCodec.of(
                (buf, msg) -> buf.writeBytes(msg.frame), buf -> {
                    if (buf.readableBytes() > 32766) {
                        buf.skipBytes(buf.readableBytes());
                        return new FabricPlay(new byte[0]);
                    }
                    byte[] frame = new byte[buf.readableBytes()];
                    buf.readBytes(frame);
                    return new FabricPlay(frame);
                });
        PayloadTypeRegistry.clientboundPlay().register(ID, codec);
        PayloadTypeRegistry.serverboundPlay().register(ID, codec);
        ClientPlayNetworking.registerGlobalReceiver(ID, (msg, ctx) -> {
            if (OilSection.CHANNEL.equals(ClientProtocol.type(msg.frame))) {
                var section = OilSection.decode(Arrays.copyOfRange(msg.frame, 1, msg.frame.length));
                if (section != null) OilRenderer.receive(ctx.client().level, section);
            } else PlayMessages.receive(msg.frame);
        });
    }

    static boolean canSend(String name) { return ClientPlayNetworking.canSend(ID); }
    static void send(String name, byte[] data) {
        ClientPlayNetworking.send(new FabricPlay(ClientProtocol.encode(name, data)));
    }
}
