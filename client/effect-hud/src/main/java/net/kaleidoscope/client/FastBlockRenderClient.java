package net.kaleidoscope.client;

import net.kaleidoscope.lib.api.client.OilSection;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.kaleidoscope.lib.api.client.FastBlockRender;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

final class FastBlockRenderClient {
    private static final class Capability implements CustomPacketPayload {
        static final Type<Capability> TYPE = new Type<>(Identifier.parse(FastBlockRender.CHANNEL));
        static final StreamCodec<RegistryFriendlyByteBuf, Capability> CODEC = StreamCodec.unit(new Capability());
        private Capability() { }
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    private record OilPacket(OilSection section) implements CustomPacketPayload {
        static final Type<OilPacket> TYPE = new Type<>(Identifier.parse(OilSection.CHANNEL));
        static final StreamCodec<RegistryFriendlyByteBuf, OilPacket> CODEC = StreamCodec.of(
                (buf, packet) -> { throw new UnsupportedOperationException("Clientbound only"); },
                buf -> {
                    if (buf.readableBytes() > OilSection.MAX_BYTES) {
                        buf.skipBytes(buf.readableBytes());
                        return new OilPacket(null);
                    }
                    byte[] bytes = new byte[buf.readableBytes()];
                    buf.readBytes(bytes);
                    return new OilPacket(OilSection.decode(bytes));
                });
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private FastBlockRenderClient() { }
    static void register() {
        PayloadTypeRegistry.clientboundPlay().register(Capability.TYPE, Capability.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(Capability.TYPE, (payload, context) -> { });
        PayloadTypeRegistry.clientboundPlay().register(OilPacket.TYPE, OilPacket.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(OilPacket.TYPE, (payload, context) -> {
            if (payload.section != null) OilRenderer.receive(context.client().level, payload.section);
        });
        OilRenderer.register();
        BlockDisplayBatch.register();
    }
}
