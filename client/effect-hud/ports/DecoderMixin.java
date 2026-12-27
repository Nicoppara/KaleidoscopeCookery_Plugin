package net.kaleidoscope.client.mixin;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.List;
import net.kaleidoscope.client.PlayChannels;
import net.minecraft.network.PacketDecoder;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PacketDecoder.class)
abstract class DecoderMixin {
    @Unique private int kaleidoscope$start;
    @Unique private int kaleidoscope$count;

    @Inject(method="decode", at=@At("HEAD"))
    private void kaleidoscope$before(ChannelHandlerContext ctx, ByteBuf buf, List<Object> out, CallbackInfo ci) {
        kaleidoscope$start = buf.readerIndex();
        kaleidoscope$count = out.size();
    }

    // Vanilla discards bytes of unknown plugin messages. Read only the decoded frame, without
    // changing its reader index or retaining a pooled buffer on the game thread.
    @Inject(method="decode", at=@At("RETURN"))
    private void kaleidoscope$after(ChannelHandlerContext ctx, ByteBuf buf, List<Object> out, CallbackInfo ci) {
        if (out.size() <= kaleidoscope$count) return;
        Object packet = out.get(out.size()-1);
        if (packet instanceof ClientboundLoginPacket) PlayChannels.join(ctx.channel());
        if (packet instanceof ClientboundCustomPayloadPacket && PlayChannels.active(ctx.channel())) {
            PlayChannels.accept(ctx.channel(), buf.slice(kaleidoscope$start,buf.readerIndex()-kaleidoscope$start));
        }
    }
}
